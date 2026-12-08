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

data class StalkerSession(
    val portalEndpoint: String,
    val token: String,
    val mac: String,
    val profile: String,
    val expDate: String,
    val createdAt: String,
    val headers: Map<String, String>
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
        preferredProfile: String = "MAG254"
    ): StalkerSession = withContext(Dispatchers.IO) {
        val mac = macInput.trim().uppercase()
        val candidates = candidateEndpoints(portalInput)
        val profiles = listOf(preferredProfile, if (preferredProfile == "MAG254") "MAG320" else "MAG254").distinct()
        var lastError: Throwable? = null

        for (endpoint in candidates) {
            for (profile in profiles) {
                try {
                    val baseHeaders = buildStalkerHeaders(endpoint, mac, "", profile)
                    val hsUrl = "$endpoint?type=stb&action=handshake&token=&JsHttpRequest=1-xml"
                    val hsJson = JSONObject(getJson(hsUrl, baseHeaders))
                    val token = hsJson.optJSONObject("js")?.optString("token").orEmpty()
                    if (token.isBlank()) continue

                    val authHeaders = buildStalkerHeaders(endpoint, mac, token, profile)
                    // Activate profile
                    runCatching {
                        getJson("$endpoint?type=stb&action=get_profile&hd=1&ver=ImageDescription&num_banks=2&stb_type=$profile&JsHttpRequest=1-xml", authHeaders)
                    }
                    // Fetch account expiry/creation metadata
                    var expDate = ""
                    var createdAt = ""
                    runCatching {
                        val accJson = JSONObject(getJson("$endpoint?type=account_info&action=get_main_info&JsHttpRequest=1-xml", authHeaders))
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

    private fun getJson(url: String, headers: Map<String, String>): String {
        val reqBuilder = Request.Builder().url(url)
        headers.forEach { (k, v) -> reqBuilder.header(k, v) }
        HttpClients.apiClient.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("MAG HTTP ${resp.code}")
            return resp.body?.string().orEmpty()
        }
    }
}
