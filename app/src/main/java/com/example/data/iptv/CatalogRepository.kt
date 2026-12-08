package com.example.data.iptv

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.example.data.db.AppDatabase
import com.example.data.db.MediaItemEntity
import com.example.data.db.PlaylistEntity
import com.example.data.diagnostics.FlightRecorder
import com.example.data.net.HttpClients
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.Request
import java.io.IOException
import java.util.UUID

class CatalogRepository(
    private val context: Context,
    private val db: AppDatabase,
    private val flightRecorder: FlightRecorder
) {
    val epgRepository = EpgRepository(db.epgDao())

    private val _lastRefreshDiff = MutableStateFlow<RefreshDiffReport?>(null)
    val lastRefreshDiff: StateFlow<RefreshDiffReport?> = _lastRefreshDiff.asStateFlow()

    fun clearRefreshDiff() {
        _lastRefreshDiff.value = null
    }

    suspend fun updatePlaylistMetadata(playlist: PlaylistEntity) = withContext(Dispatchers.IO) {
        db.playlistDao().upsert(playlist)
    }

    suspend fun addOrRefreshXtream(
        existingId: String? = null,
        name: String,
        host: String,
        username: String,
        password: String,
        backupHosts: List<String> = emptyList(),
        customHeaders: Map<String, String> = emptyMap(),
        epgUrl: String = "",
        serverCodeBinding: ServerCodeBinding? = null,
        onProgress: suspend (ImportProgress) -> Unit
    ): PlaylistEntity = withContext(Dispatchers.IO) {
        val started = System.currentTimeMillis()
        val existing = existingId?.let { db.playlistDao().getById(it) }
        val activeBinding = serverCodeBinding ?: ServerCodeBinding.fromJson(existing?.serverCodeSourcesJson)
        var normHost = HttpClients.normalizeBaseUrl(host)
        var finalBinding = activeBinding
        val effectiveHeaders = LinkedHashMap(customHeaders)
        val panelUa = activeBinding?.effectiveUserAgent().orEmpty()
        if (panelUa.isNotBlank() && effectiveHeaders.keys.none { it.equals("User-Agent", ignoreCase = true) }) {
            effectiveHeaders["User-Agent"] = panelUa
        }
        onProgress(ImportProgress("Xtream hesabı doğrulanıyor…", 0, 2, 0))
        val info = try {
            XtreamClient.authenticate(normHost, username.trim(), password.trim(), effectiveHeaders)
        } catch (primaryErr: Throwable) {
            if (activeBinding != null && activeBinding.autoResolve) {
                onProgress(ImportProgress("DNS yanıt vermedi — Firebase rehberinden güncel DNS aranıyor…", 0, 2, 0))
                val healed = FirebaseDnsClient.resolveBoundXtreamDns(
                    binding = activeBinding,
                    currentHost = normHost,
                    username = username.trim(),
                    password = password.trim(),
                    customHeaders = effectiveHeaders
                )
                normHost = HttpClients.normalizeBaseUrl(healed.resolvedHost)
                finalBinding = healed.updatedBinding
                val healedUa = finalBinding.effectiveUserAgent()
                if (healedUa.isNotBlank() && effectiveHeaders.keys.none { it.equals("User-Agent", ignoreCase = true) }) {
                    effectiveHeaders["User-Agent"] = healedUa
                }
                if (healed.swapped) {
                    flightRecorder.log(
                        category = "catalog",
                        eventName = "DNS_AUTO_SWAP",
                        message = "Xtream DNS otomatik güncellendi: ${activeBinding.panelName} -> $normHost"
                    )
                }
                healed.accountInfo
            } else {
                throw primaryErr
            }
        }

        val playlistId = existingId ?: "pl_${UUID.randomUUID().toString().take(12)}"
        val tempId = "${playlistId}_staging"

        try {
            db.mediaItemDao().deleteByPlaylist(tempId)
            val (live, vod, series) = XtreamClient.streamCatalog(
                playlistId = tempId,
                baseHost = normHost,
                username = username.trim(),
                password = password.trim(),
                customHeaders = effectiveHeaders,
                onBatch = { batch -> db.mediaItemDao().insertBatch(batch) },
                onProgress = onProgress
            )

            // Atomic commit: swap staging rows into final playlistId so interrupted imports never wipe working data
            val nextSortOrder = existing?.sortOrder ?: (db.playlistDao().maxSortOrder() + 1)
            val finalPlaylist = PlaylistEntity(
                id = playlistId,
                name = name.ifBlank { finalBinding?.panelName ?: normHost.substringAfter("://").substringBefore("/") },
                source = "xtream",
                url = normHost,
                username = username.trim(),
                password = password.trim(),
                expDate = info.expDate,
                createdAtRaw = info.createdAt,
                maxConnections = info.maxConnections,
                activeConnections = info.activeConnections,
                status = info.status,
                backupHostsJson = HttpClients.encodeStringList(backupHosts),
                serverCodeSourcesJson = finalBinding?.toJson() ?: existing?.serverCodeSourcesJson ?: "[]",
                customHeadersJson = HttpClients.encodeHeadersMap(effectiveHeaders),
                liveCount = live,
                vodCount = vod,
                seriesCount = series,
                epgUrl = epgUrl,
                lastUpdatedAt = System.currentTimeMillis(),
                sortOrder = nextSortOrder
            )

            val diff = commitStagingToFinal(tempId, finalPlaylist, isRefresh = existing != null)
            diff?.let { _lastRefreshDiff.value = it }
            flightRecorder.log(
                category = "catalog",
                eventName = "XTREAM_IMPORT_OK",
                message = "Xtream içe aktarıldı: $live canlı, $vod film, $series dizi (${System.currentTimeMillis() - started} ms)",
                details = mapOf("playlistId" to playlistId, "total" to (live + vod + series))
            )
            finalPlaylist
        } catch (t: Throwable) {
            db.mediaItemDao().deleteByPlaylist(tempId)
            flightRecorder.log("catalog", "XTREAM_IMPORT_FAIL", t.message.orEmpty(), "ERROR")
            throw t
        }
    }

    suspend fun addOrRefreshM3uUrl(
        existingId: String? = null,
        name: String,
        url: String,
        backupHosts: List<String> = emptyList(),
        customHeaders: Map<String, String> = emptyMap(),
        epgUrl: String = "",
        onProgress: suspend (ImportProgress) -> Unit
    ): PlaylistEntity = withContext(Dispatchers.IO) {
        val started = System.currentTimeMillis()
        val normUrl = HttpClients.normalizeBaseUrl(ServerCodeResolver.sanitizeM3uUrl(url))
        val playlistId = existingId ?: "pl_${UUID.randomUUID().toString().take(12)}"
        val existing = existingId?.let { db.playlistDao().getById(it) }
        val tempId = "${playlistId}_staging"

        try {
            onProgress(ImportProgress("M3U indiriliyor…", 0, 5, 0))
            db.mediaItemDao().deleteByPlaylist(tempId)

            val (resolvedUrl, parseResult) = downloadAndParseM3uResilient(
                primaryUrl = normUrl,
                backupHosts = backupHosts,
                customHeaders = customHeaders,
                tempId = tempId,
                onProgress = onProgress
            )

            val nextSortOrder = existing?.sortOrder ?: (db.playlistDao().maxSortOrder() + 1)
            val finalPlaylist = PlaylistEntity(
                id = playlistId,
                name = name.ifBlank { "M3U Liste" },
                source = "m3u_url",
                url = resolvedUrl,
                backupHostsJson = HttpClients.encodeStringList(backupHosts),
                serverCodeSourcesJson = existing?.serverCodeSourcesJson ?: "[]",
                customHeadersJson = HttpClients.encodeHeadersMap(customHeaders),
                liveCount = parseResult.liveCount,
                vodCount = parseResult.vodCount,
                seriesCount = parseResult.seriesCount,
                epgUrl = epgUrl.ifBlank { parseResult.detectedEpgUrl },
                lastUpdatedAt = System.currentTimeMillis(),
                sortOrder = nextSortOrder
            )
            val diff = commitStagingToFinal(tempId, finalPlaylist, isRefresh = existing != null)
            diff?.let { _lastRefreshDiff.value = it }
            flightRecorder.log(
                category = "catalog",
                eventName = "M3U_URL_IMPORT_OK",
                message = "M3U URL içe aktarıldı: ${parseResult.liveCount} canlı, ${parseResult.vodCount} film, ${parseResult.seriesCount} dizi (${System.currentTimeMillis() - started} ms)"
            )
            finalPlaylist
        } catch (t: Throwable) {
            db.mediaItemDao().deleteByPlaylist(tempId)
            flightRecorder.log("catalog", "M3U_URL_IMPORT_FAIL", t.message.orEmpty(), "ERROR")
            throw t
        }
    }

    /**
     * Resilient M3U downloader designed to bypass Cloudflare HTTP 520 / 521 / 522 / 524,
     * WAF 403/406 rejections, gzip/chunked framing mismatches, and heavy m3u_plus timeouts:
     * 1. Forces HTTP/1.1 + Accept-Encoding: identity on primary attempts
     * 2. Rotates standard IPTV player & browser User-Agents
     * 3. Falls back to lighter type=m3u (if get.php m3u_plus 520s), http/https scheme swap, and backup hosts
     */
    private suspend fun downloadAndParseM3uResilient(
        primaryUrl: String,
        backupHosts: List<String>,
        customHeaders: Map<String, String>,
        tempId: String,
        onProgress: suspend (ImportProgress) -> Unit
    ): Pair<String, M3uParseResult> {
        val candidateUrls = buildM3uCandidateUrls(primaryUrl, backupHosts)
        val userCustomUa = customHeaders.entries.firstOrNull { it.key.equals("User-Agent", true) }?.value?.trim().orEmpty()

        data class FetchProfile(
            val label: String,
            val userAgent: String,
            val useHttp1: Boolean,
            val forceIdentity: Boolean,
            val closeConn: Boolean,
            val browserAccept: Boolean
        )

        val profiles = buildList {
            if (userCustomUa.isNotBlank()) {
                add(FetchProfile("Özel UA (HTTP/1.1)", userCustomUa, useHttp1 = true, forceIdentity = true, closeConn = false, browserAccept = false))
            }
            add(FetchProfile("IPTVSmarters (HTTP/1.1)", HttpClients.M3U_FALLBACK_UAS[0], useHttp1 = true, forceIdentity = true, closeConn = false, browserAccept = false))
            add(FetchProfile("VLC (HTTP/1.1)", HttpClients.M3U_FALLBACK_UAS[1], useHttp1 = true, forceIdentity = true, closeConn = true, browserAccept = false))
            add(FetchProfile("Tarayıcı", HttpClients.M3U_FALLBACK_UAS[2], useHttp1 = false, forceIdentity = false, closeConn = false, browserAccept = true))
        }

        val retryableCodes = setOf(403, 406, 429, 500, 502, 503, 504, 520, 521, 522, 523, 524, 525, 526)
        var lastHttpCode: Int? = null
        var lastError: Throwable? = null

        for ((urlIdx, targetUrl) in candidateUrls.withIndex()) {
            // Try all profiles on the primary URL; on secondary fallback URLs try the top 2 fastest profiles
            val activeProfiles = if (urlIdx == 0) profiles else profiles.take(2)
            for ((profIdx, profile) in activeProfiles.withIndex()) {
                if (urlIdx > 0 || profIdx > 0) {
                    val reason = lastHttpCode?.let { "HTTP $it" } ?: "bağlantı"
                    onProgress(ImportProgress("M3U yeniden deneniyor ($reason → ${profile.label})…", 0, 5, 0))
                    kotlinx.coroutines.delay(if (profIdx == 0) 400L else 700L)
                }

                db.mediaItemDao().deleteByPlaylist(tempId)
                val reqBuilder = Request.Builder()
                    .url(targetUrl)
                    .header("User-Agent", profile.userAgent)
                    .header(
                        "Accept",
                        if (profile.browserAccept) "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8" else "*/*"
                    )
                if (profile.forceIdentity) {
                    reqBuilder.header("Accept-Encoding", "identity")
                }
                if (profile.closeConn) {
                    reqBuilder.header("Connection", "close")
                }
                if (profile.browserAccept) {
                    reqBuilder.header("Accept-Language", "tr-TR,tr;q=0.9,en-US;q=0.8,en;q=0.7")
                }
                customHeaders.forEach { (k, v) ->
                    if (!k.equals("User-Agent", true)) reqBuilder.header(k, v)
                }

                val client = if (profile.useHttp1) HttpClients.m3uHttp1Client else HttpClients.m3uDownloadClient
                try {
                    val result = client.newCall(reqBuilder.build()).execute().use { resp ->
                        if (!resp.isSuccessful) {
                            lastHttpCode = resp.code
                            flightRecorder.log(
                                "catalog",
                                "M3U_HTTP_RETRY",
                                "HTTP ${resp.code} (${profile.label}) — alternatif profil denenecek",
                                "WARN"
                            )
                            if (resp.code in retryableCodes) return@use null
                            throw IOException("M3U indirilemedi (HTTP ${resp.code})")
                        }
                        val body = resp.body ?: throw IOException("Boş M3U yanıtı.")
                        val contentType = resp.header("Content-Type").orEmpty().lowercase()
                        val parsed = M3uStreamingParser.parseStream(
                            playlistId = tempId,
                            inputStream = body.byteStream(),
                            contentLengthBytes = body.contentLength(),
                            onBatch = { batch -> db.mediaItemDao().insertBatch(batch) },
                            onProgress = onProgress
                        )
                        val total = parsed.liveCount + parsed.vodCount + parsed.seriesCount
                        if (total == 0 && contentType.contains("text/html")) {
                            lastError = IOException("Sunucu M3U yerine HTML koruma sayfası döndürdü.")
                            return@use null
                        }
                        parsed
                    }
                    if (result != null) {
                        val total = result.liveCount + result.vodCount + result.seriesCount
                        if (total > 0) {
                            return targetUrl to result
                        }
                        lastError = IOException("M3U listesi boş veya geçerli kanal bulunamadı.")
                    }
                } catch (ce: kotlinx.coroutines.CancellationException) {
                    throw ce
                } catch (io: Throwable) {
                    lastError = io
                    // Non-retryable HTTP 401/404 fails immediately without burning extra retries
                    if (lastHttpCode in setOf(401, 404)) throw io
                }
            }
        }

        val isXtreamCompatible = ServerCodeResolver.extractXtreamFromM3uUrl(primaryUrl) != null
        val msg = when (val code = lastHttpCode) {
            520, 521, 522, 524 -> {
                if (isXtreamCompatible) {
                    "M3U indirilemedi (HTTP $code — sunucu/Cloudflare kaynak hatası). Bu bağlantı Xtream uyumlu; Xtream hesabı olarak eklemeyi deneyin."
                } else {
                    "M3U indirilemedi (HTTP $code — sunucu/Cloudflare kaynak hatası). Sunucu büyük M3U dosyasını zaman aşımına uğratıyor veya bağlantıyı reddediyor olabilir."
                }
            }
            null -> lastError?.message ?: "M3U indirilemedi."
            else -> {
                if (isXtreamCompatible) {
                    "M3U indirilemedi (HTTP $code). Bu bağlantı Xtream uyumlu; Xtream hesabı olarak eklemeyi deneyin."
                } else {
                    "M3U indirilemedi (HTTP $code)"
                }
            }
        }
        throw IOException(msg, lastError)
    }

    companion object {
        internal fun buildM3uCandidateUrls(primaryUrl: String, backupHosts: List<String>): List<String> {
            val out = LinkedHashSet<String>()
            val clean = HttpClients.normalizeBaseUrl(ServerCodeResolver.sanitizeM3uUrl(primaryUrl))
            if (clean.isBlank()) return emptyList()
            out.add(clean)

            // Fallback 1: get.php?type=m3u_plus -> lighter type=m3u (often avoids PHP/Cloudflare 520 on huge panels)
            if (clean.contains("type=m3u_plus", ignoreCase = true)) {
                out.add(clean.replace(Regex("type=m3u_plus", RegexOption.IGNORE_CASE), "type=m3u"))
            }

            // Fallback 2: https <-> http scheme swap for Cloudflare/origin 520 TLS mismatches
            if (clean.startsWith("https://", ignoreCase = true)) {
                out.add("http://" + clean.substring(8))
            }

            // Fallback 3: User-supplied backup hosts preserving path & query
            backupHosts.forEach { backup ->
                val normBackup = HttpClients.normalizeBaseUrl(backup)
                if (normBackup.isNotBlank()) {
                    out.add(HttpClients.replaceHostPreservingPath(clean, normBackup))
                }
            }
            return out.toList()
        }
    }

    suspend fun importM3uFile(
        name: String,
        uri: Uri,
        onProgress: suspend (ImportProgress) -> Unit
    ): PlaylistEntity = withContext(Dispatchers.IO) {
        val playlistId = "pl_${UUID.randomUUID().toString().take(12)}"
        val tempId = "${playlistId}_staging"
        try {
            db.mediaItemDao().deleteByPlaylist(tempId)
            val stream = context.contentResolver.openInputStream(uri)
                ?: throw IOException("M3U dosyası açılamadı.")
            val result = stream.use { input ->
                M3uStreamingParser.parseStream(
                    playlistId = tempId,
                    inputStream = input,
                    onBatch = { batch -> db.mediaItemDao().insertBatch(batch) },
                    onProgress = onProgress
                )
            }
            val nextSortOrder = db.playlistDao().maxSortOrder() + 1
            val finalPlaylist = PlaylistEntity(
                id = playlistId,
                name = name.ifBlank { "Yerel M3U" },
                source = "m3u_file",
                url = uri.toString(),
                liveCount = result.liveCount,
                vodCount = result.vodCount,
                seriesCount = result.seriesCount,
                epgUrl = result.detectedEpgUrl,
                lastUpdatedAt = System.currentTimeMillis(),
                sortOrder = nextSortOrder
            )
            commitStagingToFinal(tempId, finalPlaylist, isRefresh = false)
            flightRecorder.log("catalog", "M3U_FILE_IMPORT_OK", "Yerel M3U içe aktarıldı: ${result.liveCount + result.vodCount + result.seriesCount} öğe")
            finalPlaylist
        } catch (t: Throwable) {
            db.mediaItemDao().deleteByPlaylist(tempId)
            throw t
        }
    }

    /**
     * Live-first MAG / Stalker import: live channels are committed immediately,
     * and caller may launch enrichStalkerVodAndSeries() in background.
     */
    suspend fun addOrRefreshStalkerLiveFirst(
        existingId: String? = null,
        name: String,
        portal: String,
        mac: String,
        profile: String = "MAG254",
        backupPortals: List<String> = emptyList(),
        serverCodeBinding: ServerCodeBinding? = null,
        discoveryScope: MagDiscoveryScope = MagDiscoveryScope.FALLBACK,
        onProgress: suspend (ImportProgress) -> Unit
    ): Pair<PlaylistEntity, StalkerSession> = withContext(Dispatchers.IO) {
        val started = System.currentTimeMillis()
        val existing = existingId?.let { db.playlistDao().getById(it) }
        val activeBinding = serverCodeBinding ?: ServerCodeBinding.fromJson(existing?.serverCodeSourcesJson)
        var effectivePortal = HttpClients.normalizeBaseUrl(portal)
        var finalBinding = activeBinding
        val panelUa = activeBinding?.effectiveUserAgent().orEmpty()
        onProgress(ImportProgress("MAG portal keşfi ve el sıkışması başlatılıyor…", 0, 5, 0))
        val session = try {
            StalkerClient.handshake(
                portalInput = effectivePortal,
                macInput = mac,
                preferredProfile = profile,
                discoveryScope = discoveryScope,
                customUserAgent = panelUa,
                onStatus = { stage ->
                    onProgress(ImportProgress(stage, 0, 12, System.currentTimeMillis() - started))
                }
            )
        } catch (primaryErr: Throwable) {
            if (activeBinding != null && activeBinding.autoResolve) {
                onProgress(ImportProgress("MAG portal yanıt vermedi — Firebase güncel DNS aranıyor…", 0, 5, 0))
                val healed = FirebaseDnsClient.resolveBoundStbDns(
                    binding = activeBinding,
                    currentPortal = effectivePortal,
                    currentResolvedEndpoint = existing?.stalkerResolvedPortal.orEmpty(),
                    mac = mac,
                    profile = profile
                )
                effectivePortal = HttpClients.normalizeBaseUrl(healed.resolvedPortalBase)
                finalBinding = healed.updatedBinding
                if (healed.swapped) {
                    flightRecorder.log(
                        category = "catalog",
                        eventName = "DNS_AUTO_SWAP",
                        message = "MAG/STB DNS otomatik güncellendi: ${activeBinding.panelName} -> $effectivePortal"
                    )
                }
                healed.session
            } else {
                throw primaryErr
            }
        }

        if (session.accountStatus.equals("Blocked", ignoreCase = true)) {
            throw IOException("MAG hesabı portal tarafından engellenmiş veya devre dışı bırakılmış.")
        }

        val playlistId = existingId ?: "pl_${UUID.randomUUID().toString().take(12)}"
        val tempId = "${playlistId}_staging"

        try {
            db.mediaItemDao().deleteByPlaylist(tempId)
            val liveCount = StalkerClient.importLiveChannels(
                playlistId = tempId,
                session = session,
                onBatch = { batch -> db.mediaItemDao().insertBatch(batch) },
                onProgress = onProgress
            )
            if (liveCount <= 0) {
                throw IOException("MAG portalından hiç canlı kanal alınamadı (0 kanal). MAC adresi pasif, süresi dolmuş veya portal uyumsuz olabilir.")
            }
            val nextSortOrder = existing?.sortOrder ?: (db.playlistDao().maxSortOrder() + 1)
            val effectiveUa = finalBinding?.effectiveUserAgent().orEmpty()
            val savedHeaders = if (effectiveUa.isNotBlank()) {
                HttpClients.encodeHeadersMap(mapOf("User-Agent" to effectiveUa))
            } else {
                existing?.customHeadersJson ?: "{}"
            }
            val finalPlaylist = PlaylistEntity(
                id = playlistId,
                name = name.ifBlank { finalBinding?.panelName ?: "MAG ${mac.takeLast(5)}" },
                source = "stalker",
                url = effectivePortal,
                stalkerPortal = effectivePortal,
                stalkerMac = mac.trim().uppercase(),
                stalkerProfile = session.profile,
                stalkerResolvedPortal = session.portalEndpoint,
                expDate = session.expDate,
                createdAtRaw = session.createdAt,
                maxConnections = session.maxConnections,
                activeConnections = session.activeConnections,
                status = session.accountStatus.ifBlank { "Active" },
                backupHostsJson = HttpClients.encodeStringList(backupPortals),
                serverCodeSourcesJson = finalBinding?.toJson() ?: existing?.serverCodeSourcesJson ?: "[]",
                customHeadersJson = savedHeaders,
                liveCount = liveCount,
                vodCount = existing?.vodCount ?: 0,
                seriesCount = existing?.seriesCount ?: 0,
                lastUpdatedAt = System.currentTimeMillis(),
                sortOrder = nextSortOrder
            )
            val diff = commitStagingToFinal(tempId, finalPlaylist, isRefresh = existing != null)
            diff?.let { _lastRefreshDiff.value = it }
            flightRecorder.log(
                category = "catalog",
                eventName = "STALKER_LIVE_IMPORT_OK",
                message = "MAG canlı katalog hazır: $liveCount kanal (${System.currentTimeMillis() - started} ms)"
            )
            finalPlaylist to session
        } catch (t: Throwable) {
            db.mediaItemDao().deleteByPlaylist(tempId)
            flightRecorder.log("catalog", "STALKER_IMPORT_FAIL", t.message.orEmpty(), "ERROR")
            throw t
        }
    }

    /**
     * Background VOD & Series enrichment for MAG/Stalker portals.
     * Attempts Xtream bulk API fast-path if a sample live stream exposes Xtream credentials;
     * otherwise falls back to standard Stalker get_ordered_list pagination.
     */
    suspend fun enrichStalkerVodAndSeries(playlistId: String, session: StalkerSession) =
        withContext(Dispatchers.IO) {
            runCatching {
                val fastCreds = detectXtreamFastPathCredentials(playlistId)
                val counts = if (fastCreds != null) {
                    runCatching {
                        val (_, vod, series) = XtreamClient.streamCatalog(
                            playlistId = playlistId,
                            baseHost = fastCreds.first,
                            username = fastCreds.second,
                            password = fastCreds.third,
                            customHeaders = session.headers,
                            onBatch = { batch ->
                                val vodSeriesOnly = batch.filter { it.kind == "vod" || it.kind == "series" }
                                if (vodSeriesOnly.isNotEmpty()) db.mediaItemDao().insertBatch(vodSeriesOnly)
                            },
                            onProgress = {}
                        )
                        flightRecorder.log("catalog", "STALKER_XTREAM_FASTPATH", "MAG -> Xtream hızlı yol: $vod film, $series dizi")
                        vod to series
                    }.getOrNull()
                } else null

                val (vod, series) = counts ?: StalkerClient.importVodAndSeriesBackground(
                    playlistId = playlistId,
                    session = session,
                    onBatch = { batch -> db.mediaItemDao().insertBatch(batch) }
                )
                val current = db.playlistDao().getById(playlistId) ?: return@runCatching
                db.playlistDao().updateCounts(playlistId, current.liveCount, vod, series, System.currentTimeMillis())
                flightRecorder.log("catalog", "STALKER_BG_ENRICH_OK", "MAG arka plan zenginleştirme: $vod film, $series dizi")
            }
        }

    private suspend fun detectXtreamFastPathCredentials(playlistId: String): Triple<String, String, String>? {
        val sample = db.mediaItemDao().getItems(playlistId, "live", limit = 25).firstOrNull {
            it.streamUrl.contains("/live/", ignoreCase = true)
        } ?: return null
        val regex = Regex("""^(https?://[^/]+)/live/([^/]+)/([^/]+)/""", RegexOption.IGNORE_CASE)
        val match = regex.find(sample.streamUrl) ?: return null
        val (host, user, pass) = match.destructured
        return if (host.isNotBlank() && user.isNotBlank() && pass.isNotBlank()) Triple(host, user, pass) else null
    }

    suspend fun deletePlaylist(playlistId: String) = withContext(Dispatchers.IO) {
        db.withTransaction {
            db.mediaItemDao().deleteByPlaylist(playlistId)
            db.epgDao().deleteByPlaylist(playlistId)
            db.libraryStateDao().deleteByPlaylist(playlistId)
            db.engineMemoDao().deleteByPlaylist(playlistId)
            db.channelOverrideDao().deleteByPlaylist(playlistId)
            db.playlistDao().deleteById(playlistId)
        }
    }

    private suspend fun commitStagingToFinal(
        tempId: String,
        finalPlaylist: PlaylistEntity,
        isRefresh: Boolean
    ): RefreshDiffReport? {
        val now = System.currentTimeMillis()
        val prevKeys = if (isRefresh) db.mediaItemDao().getAllKeysForPlaylist(finalPlaylist.id).toSet() else emptySet()
        val stagedKeys = if (isRefresh) db.mediaItemDao().getAllKeysForPlaylist(tempId).toSet() else emptySet()
        val diff = if (isRefresh) {
            RefreshDiffReport.compute(finalPlaylist.id, finalPlaylist.name, prevKeys, stagedKeys, now)
        } else null

        db.withTransaction {
            db.mediaItemDao().deleteByPlaylist(finalPlaylist.id)
            // Move staged rows to final playlistId cleanly inside a single transaction
            db.openHelper.writableDatabase.execSQL(
                "UPDATE media_items SET playlistId = ? WHERE playlistId = ?",
                arrayOf<Any>(finalPlaylist.id, tempId)
            )
            // Stamp addedAtMs on newly added items so UI can show the 72h "YENİ" badge
            if (diff != null && diff.addedKeys.isNotEmpty() && diff.addedKeys.size <= 5000) {
                val sql = db.openHelper.writableDatabase
                for (key in diff.addedKeys) {
                    val parts = key.split(":", limit = 2)
                    if (parts.size == 2) {
                        sql.execSQL(
                            "UPDATE media_items SET addedAtMs = ? WHERE playlistId = ? AND kind = ? AND itemId = ?",
                            arrayOf<Any>(now, finalPlaylist.id, parts[0], parts[1])
                        )
                    }
                }
            }
            db.playlistDao().upsert(finalPlaylist)
        }
        return diff
    }
}

