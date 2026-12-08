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
        onProgress(ImportProgress("Xtream hesabı doğrulanıyor…", 0, 2, 0))
        val info = try {
            XtreamClient.authenticate(normHost, username.trim(), password.trim(), customHeaders)
        } catch (primaryErr: Throwable) {
            if (activeBinding != null && activeBinding.autoResolve) {
                onProgress(ImportProgress("DNS yanıt vermedi — Firebase rehberinden güncel DNS aranıyor…", 0, 2, 0))
                val healed = FirebaseDnsClient.resolveBoundXtreamDns(
                    binding = activeBinding,
                    currentHost = normHost,
                    username = username.trim(),
                    password = password.trim(),
                    customHeaders = customHeaders
                )
                normHost = HttpClients.normalizeBaseUrl(healed.resolvedHost)
                finalBinding = healed.updatedBinding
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
                customHeaders = customHeaders,
                onBatch = { batch -> db.mediaItemDao().insertBatch(batch) },
                onProgress = onProgress
            )

            // Atomic commit: swap staging rows into final playlistId so interrupted imports never wipe working data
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
                customHeadersJson = HttpClients.encodeHeadersMap(customHeaders),
                liveCount = live,
                vodCount = vod,
                seriesCount = series,
                epgUrl = epgUrl,
                lastUpdatedAt = System.currentTimeMillis(),
                sortOrder = existing?.sortOrder ?: 0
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
        val normUrl = HttpClients.normalizeBaseUrl(url)
        val playlistId = existingId ?: "pl_${UUID.randomUUID().toString().take(12)}"
        val existing = existingId?.let { db.playlistDao().getById(it) }
        val tempId = "${playlistId}_staging"

        try {
            onProgress(ImportProgress("M3U indiriliyor…", 0, 5, 0))
            db.mediaItemDao().deleteByPlaylist(tempId)

            val reqBuilder = Request.Builder()
                .url(normUrl)
                .header("User-Agent", customHeaders["User-Agent"] ?: HttpClients.DEFAULT_UA)
            customHeaders.forEach { (k, v) -> if (!k.equals("User-Agent", true)) reqBuilder.header(k, v) }

            val parseResult = HttpClients.apiClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) throw IOException("M3U indirilemedi (HTTP ${resp.code})")
                val body = resp.body ?: throw IOException("Boş M3U yanıtı.")
                M3uStreamingParser.parseStream(
                    playlistId = tempId,
                    inputStream = body.byteStream(),
                    contentLengthBytes = body.contentLength(),
                    onBatch = { batch -> db.mediaItemDao().insertBatch(batch) },
                    onProgress = onProgress
                )
            }

            val finalPlaylist = PlaylistEntity(
                id = playlistId,
                name = name.ifBlank { "M3U Liste" },
                source = "m3u_url",
                url = normUrl,
                backupHostsJson = HttpClients.encodeStringList(backupHosts),
                serverCodeSourcesJson = existing?.serverCodeSourcesJson ?: "[]",
                customHeadersJson = HttpClients.encodeHeadersMap(customHeaders),
                liveCount = parseResult.liveCount,
                vodCount = parseResult.vodCount,
                seriesCount = parseResult.seriesCount,
                epgUrl = epgUrl.ifBlank { parseResult.detectedEpgUrl },
                lastUpdatedAt = System.currentTimeMillis(),
                sortOrder = existing?.sortOrder ?: 0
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
            val finalPlaylist = PlaylistEntity(
                id = playlistId,
                name = name.ifBlank { "Yerel M3U" },
                source = "m3u_file",
                url = uri.toString(),
                liveCount = result.liveCount,
                vodCount = result.vodCount,
                seriesCount = result.seriesCount,
                epgUrl = result.detectedEpgUrl,
                lastUpdatedAt = System.currentTimeMillis()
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
        onProgress: suspend (ImportProgress) -> Unit
    ): Pair<PlaylistEntity, StalkerSession> = withContext(Dispatchers.IO) {
        val started = System.currentTimeMillis()
        val existing = existingId?.let { db.playlistDao().getById(it) }
        val activeBinding = serverCodeBinding ?: ServerCodeBinding.fromJson(existing?.serverCodeSourcesJson)
        var effectivePortal = HttpClients.normalizeBaseUrl(portal)
        var finalBinding = activeBinding
        onProgress(ImportProgress("MAG portal el sıkışması yapılıyor…", 0, 5, 0))
        val session = try {
            StalkerClient.handshake(effectivePortal, mac, profile)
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
                status = "Active",
                backupHostsJson = HttpClients.encodeStringList(backupPortals),
                serverCodeSourcesJson = finalBinding?.toJson() ?: existing?.serverCodeSourcesJson ?: "[]",
                liveCount = liveCount,
                vodCount = existing?.vodCount ?: 0,
                seriesCount = existing?.seriesCount ?: 0,
                lastUpdatedAt = System.currentTimeMillis(),
                sortOrder = existing?.sortOrder ?: 0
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

