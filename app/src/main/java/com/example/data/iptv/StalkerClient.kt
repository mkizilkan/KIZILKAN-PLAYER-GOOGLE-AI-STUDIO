package com.example.data.iptv

import com.example.data.db.MediaItemEntity
import com.example.data.db.PlaylistEntity
import com.example.data.db.SearchNormalizer
import com.example.data.net.HttpClients
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

import okhttp3.OkHttpClient

data class StalkerSession(
    val portalEndpoint: String,
    val token: String,
    val mac: String,
    val profile: String,
    val expDate: String,
    val createdAt: String,
    val headers: Map<String, String>
)

enum class MagAccountStatus(val key: String, val label: String) {
    VALID("valid", "Geçerli"),
    PROBABLE("probable", "Muhtemel"),
    UNVERIFIED("unverified", "Doğrulanmadı"),
    EXPIRED("expired", "Süresi Doldu"),
    BLOCKED("blocked", "Engelli"),
    PROTECTED("protected", "Korumalı / 429"),
    NO_PORTAL("no-portal", "Portal Yok"),
    ERROR("error", "Hata")
}

data class MagVerifyOutcome(
    val status: MagAccountStatus,
    val endpoint: String,
    val mac: String,
    val profile: String = "MAG254",
    val expDate: String = "",
    val liveCategories: Int = 0,
    val vodCategories: Int = 0,
    val seriesCategories: Int = 0,
    val sampleLiveUrl: String = "",
    val sampleHeaders: Map<String, String> = emptyMap(),
    val protection: MagProtectionSignal? = null,
    val detail: String = ""
)

data class ResolvedPlaybackTarget(
    val url: String,
    val headers: Map<String, String>
)

/**
 * Native MAG / Stalker Ministra client.
 * Implements MAG254/MAG320 profile negotiation, session caching, live-first import,
 * background VOD/Series pagination, and create_link header propagation.
 */
object StalkerClient {
    private val sessionCache = ConcurrentHashMap<String, StalkerSession>()

    private fun userAgentForProfile(profile: String): String = when (profile.uppercase()) {
        "MAG320", "MAG322" -> "Mozilla/5.0 (QtEmbedded; U; Linux; C) AppleWebKit/533.3 (KHTML, like Gecko) MAG322 stbapp ver: 2 rev: 250 Safari/533.3"
        else -> "Mozilla/5.0 (QtEmbedded; U; Linux; C) AppleWebKit/533.3 (KHTML, like Gecko) MAG200 stbapp ver: 2 rev: 250 Safari/533.3"
    }

    fun buildStalkerHeaders(portalEndpoint: String, mac: String, token: String, profile: String): Map<String, String> {
        val cookie = "mac=${URLEncoder.encode(mac.uppercase(), "UTF-8")}; stb_lang=en; timezone=Europe/Istanbul"
        val map = linkedMapOf(
            "User-Agent" to userAgentForProfile(profile),
            "X-User-Agent" to "Model: ${profile.uppercase()}; Link: WiFi",
            "Cookie" to cookie,
            "Referer" to portalEndpoint.substringBefore("portal.php").substringBefore("server/load.php")
        )
        if (token.isNotBlank()) {
            map["Authorization"] = "Bearer $token"
        }
        return map
    }

    suspend fun handshake(
        portalInput: String,
        macInput: String,
        preferredProfile: String = "MAG254",
        discoveryScope: MagDiscoveryScope = MagDiscoveryScope.FALLBACK,
        budgetProfile: MagBudgetProfile = MagBudgetProfile.BALANCED,
        client: OkHttpClient = HttpClients.apiClient,
        onStatus: (suspend (String) -> Unit)? = null
    ): StalkerSession = withContext(Dispatchers.IO) {
        val mac = macInput.trim().uppercase()
        val normalized = HttpClients.normalizeBaseUrl(portalInput)
        runCatching { MagHostFailover.ensureLivePin(normalized) }

        val candidates = linkedSetOf<String>()
        // If already a direct .php endpoint, try it immediately first
        if (normalized.contains(".php", ignoreCase = true)) {
            candidates.add(normalized)
        } else {
            onStatus?.invoke("MAG port ve yol keşfi yapılıyor…")
            val report = runCatching {
                MagPortalDiscovery.discoverHost(
                    rawPortalInput = normalized,
                    scope = discoveryScope,
                    budgetProfile = budgetProfile,
                    client = client,
                    onProgress = { p -> onStatus?.invoke("${p.host}: ${p.stage}") }
                )
            }.getOrNull()
            report?.bestPortal?.endpoint?.takeIf { it.isNotBlank() }?.let { candidates.add(it) }
            report?.candidates
                ?.filter { it.kind != MagCandidateKind.PROTECTED }
                ?.sortedByDescending { it.score }
                ?.forEach { candidates.add(it.endpoint) }
        }
        // Always include legacy/family fallback endpoints if passive discovery yielded empty or failed handshake
        candidateEndpoints(normalized).forEach { candidates.add(it) }

        val profiles = listOf(preferredProfile, if (preferredProfile == "MAG254") "MAG320" else "MAG254").distinct()
        var lastError: Throwable? = null

        for (endpoint in candidates) {
            for (profile in profiles) {
                try {
                    onStatus?.invoke("MAG el sıkışması ($profile): $endpoint")
                    val baseHeaders = buildStalkerHeaders(endpoint, mac, "", profile)
                    val hsUrl = "$endpoint?type=stb&action=handshake&token=&JsHttpRequest=1-xml"
                    val hsJson = JSONObject(getJson(hsUrl, baseHeaders, client))
                    val token = hsJson.optJSONObject("js")?.optString("token").orEmpty()
                    if (token.isBlank()) continue

                    val authHeaders = buildStalkerHeaders(endpoint, mac, token, profile)
                    runCatching {
                        getJson("$endpoint?type=stb&action=get_profile&hd=1&ver=ImageDescription&num_banks=2&stb_type=$profile&JsHttpRequest=1-xml", authHeaders, client)
                    }
                    var expDate = ""
                    var createdAt = ""
                    runCatching {
                        val accJson = JSONObject(getJson("$endpoint?type=account_info&action=get_main_info&JsHttpRequest=1-xml", authHeaders, client))
                        val js = accJson.optJSONObject("js")
                        expDate = js?.optString("phone", "").orEmpty().ifBlank { js?.optString("end_date", "").orEmpty() }
                        createdAt = js?.optString("created", "").orEmpty()
                    }
                    val session = StalkerSession(
                        portalEndpoint = endpoint,
                        token = token,
                        mac = mac,
                        profile = profile,
                        expDate = expDate,
                        createdAt = createdAt,
                        headers = authHeaders
                    )
                    sessionCache["$endpoint|$mac"] = session
                    return@withContext session
                } catch (t: Throwable) {
                    lastError = t
                }
            }
        }
        throw IOException("MAG portal bağlantısı kurulamadı: ${lastError?.message ?: "Yanıt yok"}")
    }

    /**
     * Rich 8-state MAG account verification used by Bulk MAG scanning.
     * Classifies VALID / PROBABLE / UNVERIFIED / EXPIRED / BLOCKED / PROTECTED / NO_PORTAL / ERROR,
     * collects Live/VOD/Series category previews, and optionally resolves 1 sample live URL for FrameProbe.
     */
    suspend fun verifyAccountRich(
        endpoint: String,
        macInput: String,
        preferredProfile: String = "MAG254",
        client: OkHttpClient = HttpClients.probeClient,
        rateGate: MagHostRateGate? = null,
        fetchCategoryPreview: Boolean = true,
        resolveSampleLiveUrl: Boolean = false
    ): MagVerifyOutcome = withContext(Dispatchers.IO) {
        val mac = macInput.trim().uppercase()
        rateGate?.protectionFor(endpoint)?.let { prot ->
            return@withContext MagVerifyOutcome(
                status = MagAccountStatus.PROTECTED,
                endpoint = endpoint,
                mac = mac,
                profile = preferredProfile,
                protection = prot,
                detail = prot.detail
            )
        }

        val profiles = listOf(preferredProfile, if (preferredProfile == "MAG254") "MAG320" else "MAG254").distinct()
        var lastError = ""
        for (profile in profiles) {
            rateGate?.awaitPermit(endpoint)
            val baseHeaders = buildStalkerHeaders(endpoint, mac, "", profile)
            val hsUrl = "$endpoint?type=stb&action=handshake&token=&JsHttpRequest=1-xml"
            val hsResp = fetchRawWithProtection(hsUrl, baseHeaders, client, rateGate)
            if (hsResp.protection != null) {
                return@withContext MagVerifyOutcome(
                    status = MagAccountStatus.PROTECTED,
                    endpoint = endpoint,
                    mac = mac,
                    profile = profile,
                    protection = hsResp.protection,
                    detail = hsResp.protection.detail
                )
            }
            if (hsResp.httpCode == 404 || hsResp.httpCode == 410) {
                return@withContext MagVerifyOutcome(
                    status = MagAccountStatus.NO_PORTAL,
                    endpoint = endpoint,
                    mac = mac,
                    profile = profile,
                    detail = "API yolu bulunamadı (HTTP ${hsResp.httpCode})"
                )
            }
            if (hsResp.httpCode !in 200..299 || hsResp.body.isBlank()) {
                lastError = hsResp.error.ifBlank { "HTTP ${hsResp.httpCode}" }
                continue
            }

            val token = runCatching {
                JSONObject(hsResp.body).optJSONObject("js")?.optString("token").orEmpty()
            }.getOrDefault("")
            if (token.isBlank()) {
                lastError = "Handshake token boş"
                continue
            }

            val authHeaders = buildStalkerHeaders(endpoint, mac, token, profile)
            rateGate?.awaitPermit(endpoint)
            val profResp = fetchRawWithProtection(
                "$endpoint?type=stb&action=get_profile&hd=1&ver=ImageDescription&num_banks=2&stb_type=$profile&JsHttpRequest=1-xml",
                authHeaders,
                client,
                rateGate
            )
            if (profResp.protection != null) {
                return@withContext MagVerifyOutcome(
                    status = MagAccountStatus.PROTECTED,
                    endpoint = endpoint,
                    mac = mac,
                    profile = profile,
                    protection = profResp.protection,
                    detail = profResp.protection.detail
                )
            }
            val profJs = runCatching { JSONObject(profResp.body).optJSONObject("js") }.getOrNull()
            val profId = profJs?.optString("id", "").orEmpty()
            val blocked = profJs?.optInt("blocked", 0) == 1 ||
                profJs?.optString("blocked", "") == "1" ||
                profResp.body.contains("\"status\":0", true)
            if (blocked) {
                return@withContext MagVerifyOutcome(
                    status = MagAccountStatus.BLOCKED,
                    endpoint = endpoint,
                    mac = mac,
                    profile = profile,
                    detail = "Hesap engelli/devre dışı"
                )
            }

            rateGate?.awaitPermit(endpoint)
            val accResp = fetchRawWithProtection(
                "$endpoint?type=account_info&action=get_main_info&JsHttpRequest=1-xml",
                authHeaders,
                client,
                rateGate
            )
            val accJs = runCatching { JSONObject(accResp.body).optJSONObject("js") }.getOrNull()
            val expDate = accJs?.optString("phone", "").orEmpty()
                .ifBlank { accJs?.optString("end_date", "").orEmpty() }
                .ifBlank { profJs?.optString("expire_billing_date", "").orEmpty() }
                .trim()

            if (isDateClearlyExpired(expDate)) {
                return@withContext MagVerifyOutcome(
                    status = MagAccountStatus.EXPIRED,
                    endpoint = endpoint,
                    mac = mac,
                    profile = profile,
                    expDate = expDate,
                    detail = "Bitiş tarihi geçmiş ($expDate)"
                )
            }

            var liveCats = 0
            var vodCats = 0
            var seriesCats = 0
            var sampleUrl = ""

            if (fetchCategoryPreview) {
                runCatching {
                    val g = fetchRawWithProtection("$endpoint?type=itv&action=get_genres&JsHttpRequest=1-xml", authHeaders, client, rateGate)
                    liveCats = JSONObject(g.body).optJSONArray("js")?.length() ?: 0
                }
                runCatching {
                    val v = fetchRawWithProtection("$endpoint?type=vod&action=get_categories&JsHttpRequest=1-xml", authHeaders, client, rateGate)
                    vodCats = JSONObject(v.body).optJSONArray("js")?.length() ?: 0
                }
                runCatching {
                    val s = fetchRawWithProtection("$endpoint?type=series&action=get_categories&JsHttpRequest=1-xml", authHeaders, client, rateGate)
                    seriesCats = JSONObject(s.body).optJSONArray("js")?.length() ?: 0
                }
            }

            if (resolveSampleLiveUrl && liveCats > 0) {
                runCatching {
                    val chResp = fetchRawWithProtection("$endpoint?type=itv&action=get_ordered_list&p=1&JsHttpRequest=1-xml", authHeaders, client, rateGate)
                    val firstCh = JSONObject(chResp.body).optJSONObject("js")?.optJSONArray("data")?.optJSONObject(0)
                    val cmd = firstCh?.optString("cmd", "").orEmpty()
                    if (cmd.isNotBlank()) {
                        val createUrl = "$endpoint?type=itv&action=create_link&cmd=${URLEncoder.encode(cmd, "UTF-8")}&JsHttpRequest=1-xml"
                        val linkResp = fetchRawWithProtection(createUrl, authHeaders, client, rateGate)
                        val rawCmd = JSONObject(linkResp.body).optJSONObject("js")?.optString("cmd").orEmpty()
                        sampleUrl = extractDirectUrlFromCmd(rawCmd).ifBlank { extractDirectUrlFromCmd(cmd) }
                    }
                }
            }

            val totalCats = liveCats + vodCats + seriesCats
            val finalStatus = when {
                totalCats > 0 -> MagAccountStatus.VALID
                profId.isNotBlank() || expDate.isNotBlank() -> MagAccountStatus.PROBABLE
                else -> MagAccountStatus.UNVERIFIED
            }
            val detailText = when (finalStatus) {
                MagAccountStatus.VALID -> "Aktif ($liveCats Canlı / $vodCats Film / $seriesCats Dizi)"
                MagAccountStatus.PROBABLE -> "Profil yanıtı var; kategori doğrulaması sınırlı"
                else -> "Token alındı ancak profil/kategori doğrulanamadı"
            }
            return@withContext MagVerifyOutcome(
                status = finalStatus,
                endpoint = endpoint,
                mac = mac,
                profile = profile,
                expDate = expDate,
                liveCategories = liveCats,
                vodCategories = vodCats,
                seriesCategories = seriesCats,
                sampleLiveUrl = sampleUrl,
                sampleHeaders = authHeaders,
                detail = detailText
            )
        }

        MagVerifyOutcome(
            status = if (lastError.contains("timeout", true)) MagAccountStatus.UNVERIFIED else MagAccountStatus.ERROR,
            endpoint = endpoint,
            mac = mac,
            profile = preferredProfile,
            detail = lastError.ifBlank { "MAC doğrulanamadı" }
        )
    }

    private data class RawFetchResult(
        val httpCode: Int = 0,
        val body: String = "",
        val protection: MagProtectionSignal? = null,
        val error: String = ""
    )

    private suspend fun fetchRawWithProtection(
        url: String,
        headers: Map<String, String>,
        client: OkHttpClient,
        rateGate: MagHostRateGate?
    ): RawFetchResult {
        val (effectiveUrl, hostHeader) = MagHostFailover.applyPinToHttpRequest(url)
        val reqBuilder = Request.Builder().url(effectiveUrl)
        headers.forEach { (k, v) -> reqBuilder.header(k, v) }
        if (!hostHeader.isNullOrBlank()) reqBuilder.header("Host", hostHeader)
        return try {
            client.newCall(reqBuilder.build()).execute().use { resp ->
                val hMap = linkedMapOf<String, String>()
                resp.headers.names().forEach { n -> resp.header(n)?.let { hMap[n] = it } }
                val body = resp.body?.string().orEmpty()
                val prot = MagResponseFingerprinter.observeProtection(resp.code, hMap, body)
                if (prot != null) {
                    rateGate?.recordProtection(url, prot)
                    return RawFetchResult(resp.code, body, prot, prot.detail)
                }
                if (resp.code in 200..399) rateGate?.recordSuccess(url)
                RawFetchResult(resp.code, body)
            }
        } catch (t: Throwable) {
            RawFetchResult(error = t.message ?: t.javaClass.simpleName)
        }
    }

    private fun isDateClearlyExpired(raw: String): Boolean {
        if (raw.isBlank()) return false
        val cleaned = raw.trim()
        // Parse YYYY-MM-DD or Unix epoch seconds
        val epoch = cleaned.toLongOrNull()
        if (epoch != null && epoch > 1_000_000_000L) {
            return epoch * 1000L < System.currentTimeMillis()
        }
        val isoMatch = Regex("""(\d{4})-(\d{2})-(\d{2})""").find(cleaned)
        if (isoMatch != null) {
            val y = isoMatch.groupValues[1].toIntOrNull() ?: return false
            val m = isoMatch.groupValues[2].toIntOrNull() ?: return false
            val d = isoMatch.groupValues[3].toIntOrNull() ?: return false
            val cal = java.util.Calendar.getInstance()
            cal.set(y, (m - 1).coerceIn(0, 11), d.coerceIn(1, 31), 23, 59, 59)
            return cal.timeInMillis < System.currentTimeMillis()
        }
        return false
    }

    suspend fun getOrCreateSession(playlist: PlaylistEntity): StalkerSession {
        val endpoint = playlist.stalkerResolvedPortal.ifBlank { playlist.stalkerPortal }
        val mac = playlist.stalkerMac.uppercase()
        sessionCache["$endpoint|$mac"]?.let { return it }
        return handshake(endpoint, mac, playlist.stalkerProfile.ifBlank { "MAG254" })
    }

    /**
     * Live-first import: fetches live genres and all live channels immediately.
     */
    suspend fun importLiveChannels(
        playlistId: String,
        session: StalkerSession,
        onBatch: suspend (List<MediaItemEntity>) -> Unit,
        onProgress: suspend (ImportProgress) -> Unit
    ): Int = withContext(Dispatchers.IO) {
        val startedAt = System.currentTimeMillis()
        onProgress(ImportProgress("MAG canlı kategorileri alınıyor…", 0, 15, 0))
        val genres = mutableMapOf<String, String>()
        runCatching {
            val gRoot = JSONObject(getJson("${session.portalEndpoint}?type=itv&action=get_genres&JsHttpRequest=1-xml", session.headers))
            val arr = gRoot.optJSONArray("js") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                genres[obj.optString("id")] = obj.optString("title", "Genel")
            }
        }

        onProgress(ImportProgress("MAG canlı kanallar alınıyor…", 0, 40, System.currentTimeMillis() - startedAt))
        val chRoot = JSONObject(getJson("${session.portalEndpoint}?type=itv&action=get_all_channels&JsHttpRequest=1-xml", session.headers))
        val dataArr = chRoot.optJSONObject("js")?.optJSONArray("data")
            ?: chRoot.optJSONArray("js")
            ?: JSONArray()

        val batch = ArrayList<MediaItemEntity>(1000)
        var total = 0
        for (i in 0 until dataArr.length()) {
            currentCoroutineContext().ensureActive()
            val obj = dataArr.optJSONObject(i) ?: continue
            val id = obj.optString("id").ifBlank { (i + 1).toString() }
            val name = obj.optString("name", "Kanal ${i + 1}")
            val genreId = obj.optString("tv_genre_id", "")
            val catName = genres[genreId] ?: "Genel"
            val cmd = obj.optString("cmd", "")
            val logo = obj.optString("logo", "")
            val archive = obj.optInt("enable_tv_archive", 0) == 1 || obj.optInt("tv_archive", 0) == 1
            val archiveDur = obj.optInt("tv_archive_duration", 0)
            total++
            batch.add(
                MediaItemEntity(
                    playlistId = playlistId,
                    kind = "live",
                    itemId = id,
                    name = name,
                    normalizedName = SearchNormalizer.normalize(name),
                    categoryId = genreId,
                    categoryName = catName,
                    logoUrl = resolvePortalAsset(session.portalEndpoint, logo),
                    streamUrl = extractDirectUrlFromCmd(cmd),
                    streamCmd = cmd,
                    epgChannelId = id,
                    tvArchive = archive,
                    tvArchiveDuration = archiveDur,
                    sortOrder = total
                )
            )
            if (batch.size >= 1000) {
                onBatch(batch.toList())
                batch.clear()
                onProgress(
                    ImportProgress(
                        stage = "MAG canlı kanallar kaydediliyor ($total)…",
                        itemsProcessed = total,
                        percent = (45 + ((i * 50) / dataArr.length().coerceAtLeast(1))).coerceAtMost(96),
                        elapsedMs = System.currentTimeMillis() - startedAt,
                        liveCount = total
                    )
                )
            }
        }
        if (batch.isNotEmpty()) {
            onBatch(batch.toList())
            batch.clear()
        }
        onProgress(
            ImportProgress(
                stage = "MAG canlı kanallar hazır ($total)",
                itemsProcessed = total,
                percent = 100,
                elapsedMs = System.currentTimeMillis() - startedAt,
                liveCount = total
            )
        )
        total
    }

    /**
     * Background VOD & Series enrichment for MAG/Stalker portals.
     */
    suspend fun importVodAndSeriesBackground(
        playlistId: String,
        session: StalkerSession,
        maxPagesPerType: Int = 25,
        onBatch: suspend (List<MediaItemEntity>) -> Unit
    ): Pair<Int, Int> = withContext(Dispatchers.IO) {
        val vodCount = fetchOrderedKind(playlistId, session, "vod", "vod", maxPagesPerType, onBatch)
        val seriesCount = fetchOrderedKind(playlistId, session, "series", "series", maxPagesPerType, onBatch)
        vodCount to seriesCount
    }

    private suspend fun fetchOrderedKind(
        playlistId: String,
        session: StalkerSession,
        portalType: String,
        kind: String,
        maxPages: Int,
        onBatch: suspend (List<MediaItemEntity>) -> Unit
    ): Int {
        val catMap = mutableMapOf<String, String>()
        runCatching {
            val cRoot = JSONObject(getJson("${session.portalEndpoint}?type=$portalType&action=get_categories&JsHttpRequest=1-xml", session.headers))
            val arr = cRoot.optJSONArray("js") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                catMap[obj.optString("id")] = obj.optString("title", if (kind == "vod") "Filmler" else "Diziler")
            }
        }

        var total = 0
        val batch = ArrayList<MediaItemEntity>(500)
        for (page in 1..maxPages) {
            currentCoroutineContext().ensureActive()
            val body = runCatching {
                getJson("${session.portalEndpoint}?type=$portalType&action=get_ordered_list&p=$page&JsHttpRequest=1-xml", session.headers)
            }.getOrNull() ?: break
            val js = JSONObject(body).optJSONObject("js") ?: break
            val data = js.optJSONArray("data") ?: break
            if (data.length() == 0) break

            for (i in 0 until data.length()) {
                val obj = data.optJSONObject(i) ?: continue
                val id = obj.optString("id").ifBlank { "${kind}_${page}_$i" }
                val name = obj.optString("name", "$kind $id")
                val catId = obj.optString("category_id", "")
                val cmd = obj.optString("cmd", "")
                val logo = obj.optString("screenshot_uri", obj.optString("logo", ""))
                total++
                batch.add(
                    MediaItemEntity(
                        playlistId = playlistId,
                        kind = kind,
                        itemId = id,
                        name = name,
                        normalizedName = SearchNormalizer.normalize(name),
                        categoryId = catId,
                        categoryName = catMap[catId] ?: if (kind == "vod") "Filmler" else "Diziler",
                        logoUrl = resolvePortalAsset(session.portalEndpoint, logo),
                        streamUrl = extractDirectUrlFromCmd(cmd),
                        streamCmd = cmd,
                        year = obj.optString("year", ""),
                        rating = obj.optString("rating_imdb", ""),
                        plot = obj.optString("description", ""),
                        director = obj.optString("director", ""),
                        castText = obj.optString("actors", ""),
                        sortOrder = total
                    )
                )
            }
            if (batch.size >= 500) {
                onBatch(batch.toList())
                batch.clear()
            }
            val totalItems = js.optInt("total_items", 0)
            val maxPageItems = js.optInt("max_page_items", 14).coerceAtLeast(1)
            if (totalItems > 0 && page * maxPageItems >= totalItems) break
        }
        if (batch.isNotEmpty()) {
            onBatch(batch.toList())
            batch.clear()
        }
        return total
    }

    /**
     * Resolves a Stalker stream command via create_link and carries portal headers
     * (User-Agent, Referer, Cookie) to Media3 / LibMPV / CastBridgeServer.
     */
    suspend fun resolveStreamLink(
        playlist: PlaylistEntity,
        cmd: String,
        kind: String
    ): ResolvedPlaybackTarget = withContext(Dispatchers.IO) {
        val session = getOrCreateSession(playlist)
        val portalType = when (kind) {
            "vod" -> "vod"
            "series" -> "vod"
            else -> "itv"
        }
        val cleanCmd = cmd.trim()
        val linkUrl = "${session.portalEndpoint}?type=$portalType&action=create_link&cmd=${URLEncoder.encode(cleanCmd, "UTF-8")}&JsHttpRequest=1-xml"
        val resolved = runCatching {
            val root = JSONObject(getJson(linkUrl, session.headers))
            val raw = root.optJSONObject("js")?.optString("cmd").orEmpty()
            extractDirectUrlFromCmd(raw)
        }.getOrDefault("")

        val finalUrl = resolved.ifBlank { extractDirectUrlFromCmd(cleanCmd) }
        if (finalUrl.isBlank()) {
            throw IOException("MAG create_link geçerli yayın adresi döndürmedi.")
        }
        ResolvedPlaybackTarget(url = finalUrl, headers = session.headers)
    }

    private fun candidateEndpoints(rawPortal: String): List<String> {
        val norm = HttpClients.normalizeBaseUrl(rawPortal)
        if (norm.contains("portal.php") || norm.contains("load.php")) {
            return listOf(norm)
        }
        val base = norm.removeSuffix("/c")
        return listOf(
            "$base/portal.php",
            "$base/stalker_portal/server/load.php",
            "$base/c/portal.php",
            "$base/server/load.php"
        ).distinct()
    }

    private fun extractDirectUrlFromCmd(cmd: String): String {
        val trimmed = cmd.trim()
        if (trimmed.isEmpty()) return ""
        val httpIdx = trimmed.indexOf("http://", ignoreCase = true)
            .takeIf { it >= 0 }
            ?: trimmed.indexOf("https://", ignoreCase = true)
        return if (httpIdx >= 0) trimmed.substring(httpIdx).trim() else ""
    }

    private fun resolvePortalAsset(portalEndpoint: String, logo: String): String {
        val trimmed = logo.trim()
        if (trimmed.isEmpty()) return ""
        if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) return trimmed
        val origin = portalEndpoint.substringBefore("/portal.php").substringBefore("/server/load.php")
        return if (trimmed.startsWith("/")) "$origin$trimmed" else "$origin/$trimmed"
    }

    private fun getJson(url: String, headers: Map<String, String>, client: OkHttpClient = HttpClients.apiClient): String {
        val (effectiveUrl, hostHeader) = MagHostFailover.applyPinToHttpRequest(url)
        val reqBuilder = Request.Builder().url(effectiveUrl)
        headers.forEach { (k, v) -> reqBuilder.header(k, v) }
        if (!hostHeader.isNullOrBlank()) reqBuilder.header("Host", hostHeader)
        client.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("MAG HTTP ${resp.code}")
            return resp.body?.string().orEmpty()
        }
    }
}
