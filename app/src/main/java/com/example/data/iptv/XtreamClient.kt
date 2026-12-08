package com.example.data.iptv

import android.util.JsonReader
import android.util.JsonToken
import com.example.data.db.EpgProgramEntity
import com.example.data.db.MediaItemEntity
import com.example.data.db.PlaylistEntity
import com.example.data.db.SearchNormalizer
import com.example.data.net.HttpClients
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class XtreamAccountInfo(
    val status: String,
    val expDate: String,
    val createdAt: String,
    val maxConnections: Int,
    val activeConnections: Int,
    val allowedFormats: List<String>
)

data class SeriesEpisode(
    val id: String,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val title: String,
    val containerExt: String,
    val plot: String = "",
    val duration: String = "",
    val streamUrl: String = ""
)

data class SeriesDetail(
    val title: String,
    val plot: String,
    val cast: String,
    val director: String,
    val genre: String,
    val rating: String,
    val year: String,
    val coverUrl: String,
    val backdropUrl: String,
    val seasons: Map<Int, List<SeriesEpisode>>
)

data class VodDetail(
    val title: String,
    val plot: String,
    val cast: String,
    val director: String,
    val genre: String,
    val rating: String,
    val year: String,
    val duration: String,
    val backdropUrl: String,
    val containerExt: String
)

object XtreamClient {

    suspend fun authenticate(
        baseHost: String,
        username: String,
        password: String,
        customHeaders: Map<String, String> = emptyMap()
    ): XtreamAccountInfo = withContext(Dispatchers.IO) {
        val base = HttpClients.normalizeBaseUrl(baseHost)
        val url = "$base/player_api.php?username=${enc(username)}&password=${enc(password)}"
        val body = executeString(url, customHeaders)
        val root = JSONObject(body)
        val userInfo = root.optJSONObject("user_info")
            ?: throw IOException("Geçersiz Xtream sunucu yanıtı (user_info yok).")
        val auth = userInfo.optInt("auth", 0)
        if (auth == 0) {
            throw IOException("Xtream kimlik doğrulaması reddedildi (kullanıcı adı/parola hatalı).")
        }
        val formatsArr = userInfo.optJSONArray("allowed_output_formats")
        val formats = mutableListOf<String>()
        if (formatsArr != null) {
            for (i in 0 until formatsArr.length()) {
                formatsArr.optString(i).takeIf { it.isNotBlank() }?.let { formats.add(it) }
            }
        }
        XtreamAccountInfo(
            status = userInfo.optString("status", "Active"),
            expDate = userInfo.optString("exp_date", ""),
            createdAt = userInfo.optString("created_at", ""),
            maxConnections = userInfo.optString("max_connections", "1").toIntOrNull() ?: 1,
            activeConnections = userInfo.optString("active_cons", "0").toIntOrNull() ?: 0,
            allowedFormats = formats
        )
    }

    /**
     * Streams Xtream live/VOD/series JSON directly via android.util.JsonReader
     * into 1,000-row batches without buffering large JSON strings in heap.
     */
    suspend fun streamCatalog(
        playlistId: String,
        baseHost: String,
        username: String,
        password: String,
        customHeaders: Map<String, String> = emptyMap(),
        onBatch: suspend (List<MediaItemEntity>) -> Unit,
        onProgress: suspend (ImportProgress) -> Unit
    ): Triple<Int, Int, Int> = withContext(Dispatchers.IO) {
        val startedAt = System.currentTimeMillis()
        val base = HttpClients.normalizeBaseUrl(baseHost)

        onProgress(ImportProgress("Kategoriler alınıyor…", 0, 5, 0))
        val liveCats = fetchCategories("$base/player_api.php?username=${enc(username)}&password=${enc(password)}&action=get_live_categories", customHeaders)
        val vodCats = fetchCategories("$base/player_api.php?username=${enc(username)}&password=${enc(password)}&action=get_vod_categories", customHeaders)
        val seriesCats = fetchCategories("$base/player_api.php?username=${enc(username)}&password=${enc(password)}&action=get_series_categories", customHeaders)

        var totalProcessed = 0

        onProgress(ImportProgress("Canlı TV akışları işleniyor…", totalProcessed, 12, System.currentTimeMillis() - startedAt))
        val liveCount = streamArrayEndpoint(
            url = "$base/player_api.php?username=${enc(username)}&password=${enc(password)}&action=get_live_streams",
            headers = customHeaders,
            batchSize = 1000,
            parseItem = { reader, order ->
                parseLiveItem(reader, playlistId, base, username, password, liveCats, order)
            },
            onBatch = { batch ->
                totalProcessed += batch.size
                onBatch(batch)
                onProgress(
                    ImportProgress(
                        stage = "Canlı TV kaydediliyor ($totalProcessed)…",
                        itemsProcessed = totalProcessed,
                        percent = (15 + (totalProcessed / 600)).coerceAtMost(45),
                        elapsedMs = System.currentTimeMillis() - startedAt,
                        liveCount = totalProcessed
                    )
                )
            }
        )

        onProgress(ImportProgress("Filmler (VOD) işleniyor…", totalProcessed, 48, System.currentTimeMillis() - startedAt, liveCount = liveCount))
        var vodProgressCount = 0
        val vodCount = streamArrayEndpoint(
            url = "$base/player_api.php?username=${enc(username)}&password=${enc(password)}&action=get_vod_streams",
            headers = customHeaders,
            batchSize = 1000,
            parseItem = { reader, order ->
                parseVodItem(reader, playlistId, base, username, password, vodCats, order)
            },
            onBatch = { batch ->
                totalProcessed += batch.size
                vodProgressCount += batch.size
                onBatch(batch)
                onProgress(
                    ImportProgress(
                        stage = "Filmler kaydediliyor ($vodProgressCount)…",
                        itemsProcessed = totalProcessed,
                        percent = (50 + (vodProgressCount / 1500)).coerceAtMost(78),
                        elapsedMs = System.currentTimeMillis() - startedAt,
                        liveCount = liveCount,
                        vodCount = vodProgressCount
                    )
                )
            }
        )

        onProgress(ImportProgress("Diziler işleniyor…", totalProcessed, 80, System.currentTimeMillis() - startedAt, liveCount = liveCount, vodCount = vodCount))
        var seriesProgressCount = 0
        val seriesCount = streamArrayEndpoint(
            url = "$base/player_api.php?username=${enc(username)}&password=${enc(password)}&action=get_series",
            headers = customHeaders,
            batchSize = 1000,
            parseItem = { reader, order ->
                parseSeriesItem(reader, playlistId, seriesCats, order)
            },
            onBatch = { batch ->
                totalProcessed += batch.size
                seriesProgressCount += batch.size
                onBatch(batch)
                onProgress(
                    ImportProgress(
                        stage = "Diziler kaydediliyor ($seriesProgressCount)…",
                        itemsProcessed = totalProcessed,
                        percent = (82 + (seriesProgressCount / 1000)).coerceAtMost(98),
                        elapsedMs = System.currentTimeMillis() - startedAt,
                        liveCount = liveCount,
                        vodCount = vodCount,
                        seriesCount = seriesProgressCount
                    )
                )
            }
        )

        onProgress(
            ImportProgress(
                stage = "Katalog doğrulandı ve tamamlandı",
                itemsProcessed = totalProcessed,
                percent = 100,
                elapsedMs = System.currentTimeMillis() - startedAt,
                liveCount = liveCount,
                vodCount = vodCount,
                seriesCount = seriesCount
            )
        )

        Triple(liveCount, vodCount, seriesCount)
    }

    suspend fun fetchSeriesDetail(
        playlist: PlaylistEntity,
        seriesId: String
    ): SeriesDetail = withContext(Dispatchers.IO) {
        val base = HttpClients.normalizeBaseUrl(playlist.url)
        val url = "$base/player_api.php?username=${enc(playlist.username)}&password=${enc(playlist.password)}&action=get_series_info&series_id=${enc(seriesId)}"
        val headers = HttpClients.parseHeadersMap(playlist.customHeadersJson)
        val root = JSONObject(executeString(url, headers))
        val info = root.optJSONObject("info") ?: JSONObject()
        val episodesObj = root.optJSONObject("episodes") ?: JSONObject()
        val seasonsMap = sortedMapOf<Int, MutableList<SeriesEpisode>>()

        val keys = episodesObj.keys()
        while (keys.hasNext()) {
            val seasonKey = keys.next()
            val seasonNum = seasonKey.toIntOrNull() ?: 1
            val epArray = episodesObj.optJSONArray(seasonKey) ?: continue
            val list = seasonsMap.getOrPut(seasonNum) { mutableListOf() }
            for (i in 0 until epArray.length()) {
                val ep = epArray.optJSONObject(i) ?: continue
                val id = ep.optString("id")
                val ext = ep.optString("container_extension", "mp4").ifBlank { "mp4" }
                val epInfo = ep.optJSONObject("info")
                list.add(
                    SeriesEpisode(
                        id = id,
                        seasonNumber = seasonNum,
                        episodeNumber = ep.optInt("episode_num", i + 1),
                        title = ep.optString("title", "Bölüm ${i + 1}"),
                        containerExt = ext,
                        plot = epInfo?.optString("plot", "").orEmpty(),
                        duration = epInfo?.optString("duration", "").orEmpty(),
                        streamUrl = buildEpisodeUrl(base, playlist.username, playlist.password, id, ext)
                    )
                )
            }
        }

        val backdrops = info.optJSONArray("backdrop_path")
        val backdrop = if (backdrops != null && backdrops.length() > 0) backdrops.optString(0) else ""
        SeriesDetail(
            title = info.optString("name", ""),
            plot = info.optString("plot", ""),
            cast = info.optString("cast", ""),
            director = info.optString("director", ""),
            genre = info.optString("genre", ""),
            rating = info.optString("rating", ""),
            year = info.optString("releaseDate", "").take(4),
            coverUrl = info.optString("cover", ""),
            backdropUrl = backdrop,
            seasons = seasonsMap
        )
    }

    suspend fun fetchVodDetail(
        playlist: PlaylistEntity,
        vodId: String
    ): VodDetail? = withContext(Dispatchers.IO) {
        try {
            val base = HttpClients.normalizeBaseUrl(playlist.url)
            val url = "$base/player_api.php?username=${enc(playlist.username)}&password=${enc(playlist.password)}&action=get_vod_info&vod_id=${enc(vodId)}"
            val headers = HttpClients.parseHeadersMap(playlist.customHeadersJson)
            val root = JSONObject(executeString(url, headers))
            val info = root.optJSONObject("info") ?: return@withContext null
            val movieData = root.optJSONObject("movie_data")
            val backdrops = info.optJSONArray("backdrop_path")
            val backdrop = if (backdrops != null && backdrops.length() > 0) backdrops.optString(0) else info.optString("movie_image", "")
            VodDetail(
                title = info.optString("name", movieData?.optString("name", "").orEmpty()),
                plot = info.optString("plot", info.optString("description", "")),
                cast = info.optString("cast", info.optString("actors", "")),
                director = info.optString("director", ""),
                genre = info.optString("genre", ""),
                rating = info.optString("rating", ""),
                year = info.optString("releasedate", "").take(4),
                duration = info.optString("duration", ""),
                backdropUrl = backdrop,
                containerExt = movieData?.optString("container_extension", "mp4").orEmpty()
            )
        } catch (_: Throwable) {
            null
        }
    }

    suspend fun fetchShortEpg(
        playlist: PlaylistEntity,
        streamId: String,
        channelKey: String
    ): List<EpgProgramEntity> = withContext(Dispatchers.IO) {
        try {
            val base = HttpClients.normalizeBaseUrl(playlist.url)
            val url = "$base/player_api.php?username=${enc(playlist.username)}&password=${enc(playlist.password)}&action=get_simple_data_table&stream_id=${enc(streamId)}"
            val headers = HttpClients.parseHeadersMap(playlist.customHeadersJson)
            val root = JSONObject(executeString(url, headers))
            val arr = root.optJSONArray("epg_listings") ?: return@withContext emptyList()
            val out = ArrayList<EpgProgramEntity>(arr.length())
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val startSec = item.optString("start_timestamp").toLongOrNull() ?: 0L
                val stopSec = item.optString("stop_timestamp").toLongOrNull() ?: 0L
                if (startSec <= 0L || stopSec <= startSec) continue
                out.add(
                    EpgProgramEntity(
                        playlistId = playlist.id,
                        channelKey = channelKey,
                        title = decodeMaybeBase64(item.optString("title", "")),
                        description = decodeMaybeBase64(item.optString("description", "")),
                        startEpochMs = startSec * 1000L,
                        endEpochMs = stopSec * 1000L,
                        hasArchive = item.optInt("has_archive", 0) == 1
                    )
                )
            }
            out
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun buildLiveUrl(base: String, user: String, pass: String, streamId: String, ext: String = "ts"): String =
        "${HttpClients.normalizeBaseUrl(base)}/live/${enc(user)}/${enc(pass)}/$streamId.$ext"

    fun buildVodUrl(base: String, user: String, pass: String, streamId: String, ext: String = "mp4"): String =
        "${HttpClients.normalizeBaseUrl(base)}/movie/${enc(user)}/${enc(pass)}/$streamId.${ext.ifBlank { "mp4" }}"

    fun buildEpisodeUrl(base: String, user: String, pass: String, episodeId: String, ext: String = "mp4"): String =
        "${HttpClients.normalizeBaseUrl(base)}/series/${enc(user)}/${enc(pass)}/$episodeId.${ext.ifBlank { "mp4" }}"

    fun buildCatchupUrl(
        playlist: PlaylistEntity,
        streamId: String,
        startEpochMs: Long,
        durationMinutes: Int
    ): String {
        val base = HttpClients.normalizeBaseUrl(playlist.url)
        val fmt = SimpleDateFormat("yyyy-MM-dd:HH-mm", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val startStr = fmt.format(Date(startEpochMs))
        val dur = durationMinutes.coerceAtLeast(15)
        return "$base/timeshift/${enc(playlist.username)}/${enc(playlist.password)}/$dur/$startStr/$streamId.ts"
    }

    fun buildXmltvUrl(playlist: PlaylistEntity): String {
        val base = HttpClients.normalizeBaseUrl(playlist.url)
        return "$base/xmltv.php?username=${enc(playlist.username)}&password=${enc(playlist.password)}"
    }

    private suspend fun fetchCategories(url: String, headers: Map<String, String>): Map<String, String> {
        return try {
            val map = HashMap<String, String>()
            val req = buildRequest(url, headers)
            HttpClients.apiClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return map
                val body = resp.body ?: return map
                JsonReader(body.charStream()).use { reader ->
                    reader.isLenient = true
                    if (reader.peek() != JsonToken.BEGIN_ARRAY) return map
                    reader.beginArray()
                    while (reader.hasNext()) {
                        if (reader.peek() != JsonToken.BEGIN_OBJECT) {
                            reader.skipValue()
                            continue
                        }
                        var catId = ""
                        var catName = ""
                        reader.beginObject()
                        while (reader.hasNext()) {
                            when (reader.nextName()) {
                                "category_id" -> catId = readStringSafe(reader)
                                "category_name" -> catName = readStringSafe(reader)
                                else -> reader.skipValue()
                            }
                        }
                        reader.endObject()
                        if (catId.isNotEmpty() && catName.isNotEmpty()) map[catId] = catName
                    }
                    reader.endArray()
                }
            }
            map
        } catch (_: Throwable) {
            emptyMap()
        }
    }

    private suspend fun streamArrayEndpoint(
        url: String,
        headers: Map<String, String>,
        batchSize: Int,
        parseItem: (JsonReader, Int) -> MediaItemEntity?,
        onBatch: suspend (List<MediaItemEntity>) -> Unit
    ): Int {
        val req = buildRequest(url, headers)
        var count = 0
        val batch = ArrayList<MediaItemEntity>(batchSize)
        try {
            HttpClients.apiClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return 0
                val body = resp.body ?: return 0
                JsonReader(body.charStream()).use { reader ->
                    reader.isLenient = true
                    if (reader.peek() != JsonToken.BEGIN_ARRAY) return 0
                    reader.beginArray()
                    while (reader.hasNext()) {
                        currentCoroutineContext().ensureActive()
                        if (reader.peek() != JsonToken.BEGIN_OBJECT) {
                            reader.skipValue()
                            continue
                        }
                        count++
                        val item = parseItem(reader, count)
                        if (item != null) {
                            batch.add(item)
                            if (batch.size >= batchSize) {
                                onBatch(batch.toList())
                                batch.clear()
                            }
                        }
                    }
                    reader.endArray()
                }
            }
        } catch (_: Throwable) {
            // Preserve partial items already read if endpoint optional (e.g., empty VOD/series)
        }
        if (batch.isNotEmpty()) {
            onBatch(batch.toList())
            batch.clear()
        }
        return count
    }

    private fun parseLiveItem(
        reader: JsonReader,
        playlistId: String,
        base: String,
        user: String,
        pass: String,
        categories: Map<String, String>,
        sortOrder: Int
    ): MediaItemEntity? {
        var streamId = ""
        var name = ""
        var catId = ""
        var icon = ""
        var epgId = ""
        var tvArchive = false
        var archiveDur = 0
        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "stream_id" -> streamId = readStringSafe(reader)
                "name" -> name = readStringSafe(reader)
                "category_id" -> catId = readStringSafe(reader)
                "stream_icon" -> icon = readStringSafe(reader)
                "epg_channel_id" -> epgId = readStringSafe(reader)
                "tv_archive" -> tvArchive = readStringSafe(reader) == "1"
                "tv_archive_duration" -> archiveDur = readStringSafe(reader).toIntOrNull() ?: 0
                else -> reader.skipValue()
            }
        }
        reader.endObject()
        if (streamId.isBlank()) return null
        val displayName = name.ifBlank { "Kanal $streamId" }
        val catName = categories[catId] ?: "Genel"
        return MediaItemEntity(
            playlistId = playlistId,
            kind = "live",
            itemId = streamId,
            name = displayName,
            normalizedName = SearchNormalizer.normalize(displayName),
            categoryId = catId,
            categoryName = catName,
            logoUrl = icon,
            streamUrl = buildLiveUrl(base, user, pass, streamId, "ts"),
            epgChannelId = epgId.ifBlank { streamId },
            tvArchive = tvArchive,
            tvArchiveDuration = archiveDur,
            sortOrder = sortOrder
        )
    }

    private fun parseVodItem(
        reader: JsonReader,
        playlistId: String,
        base: String,
        user: String,
        pass: String,
        categories: Map<String, String>,
        sortOrder: Int
    ): MediaItemEntity? {
        var streamId = ""
        var name = ""
        var catId = ""
        var icon = ""
        var ext = "mp4"
        var rating = ""
        var year = ""
        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "stream_id" -> streamId = readStringSafe(reader)
                "name" -> name = readStringSafe(reader)
                "category_id" -> catId = readStringSafe(reader)
                "stream_icon" -> icon = readStringSafe(reader)
                "container_extension" -> ext = readStringSafe(reader).ifBlank { "mp4" }
                "rating" -> rating = readStringSafe(reader)
                "year" -> year = readStringSafe(reader)
                else -> reader.skipValue()
            }
        }
        reader.endObject()
        if (streamId.isBlank()) return null
        val displayName = name.ifBlank { "Film $streamId" }
        val catName = categories[catId] ?: "Filmler"
        return MediaItemEntity(
            playlistId = playlistId,
            kind = "vod",
            itemId = streamId,
            name = displayName,
            normalizedName = SearchNormalizer.normalize(displayName),
            categoryId = catId,
            categoryName = catName,
            logoUrl = icon,
            streamUrl = buildVodUrl(base, user, pass, streamId, ext),
            containerExt = ext,
            rating = rating,
            year = year,
            sortOrder = sortOrder
        )
    }

    private fun parseSeriesItem(
        reader: JsonReader,
        playlistId: String,
        categories: Map<String, String>,
        sortOrder: Int
    ): MediaItemEntity? {
        var seriesId = ""
        var name = ""
        var catId = ""
        var cover = ""
        var rating = ""
        var year = ""
        var plot = ""
        var genre = ""
        var cast = ""
        var director = ""
        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "series_id" -> seriesId = readStringSafe(reader)
                "name" -> name = readStringSafe(reader)
                "category_id" -> catId = readStringSafe(reader)
                "cover" -> cover = readStringSafe(reader)
                "rating" -> rating = readStringSafe(reader)
                "releaseDate" -> year = readStringSafe(reader).take(4)
                "plot" -> plot = readStringSafe(reader)
                "genre" -> genre = readStringSafe(reader)
                "cast" -> cast = readStringSafe(reader)
                "director" -> director = readStringSafe(reader)
                else -> reader.skipValue()
            }
        }
        reader.endObject()
        if (seriesId.isBlank()) return null
        val displayName = name.ifBlank { "Dizi $seriesId" }
        val catName = categories[catId] ?: "Diziler"
        return MediaItemEntity(
            playlistId = playlistId,
            kind = "series",
            itemId = seriesId,
            name = displayName,
            normalizedName = SearchNormalizer.normalize(displayName),
            categoryId = catId,
            categoryName = catName,
            logoUrl = cover,
            rating = rating,
            year = year,
            plot = plot,
            genre = genre,
            castText = cast,
            director = director,
            sortOrder = sortOrder
        )
    }

    private fun readStringSafe(reader: JsonReader): String {
        return when (reader.peek()) {
            JsonToken.NULL -> {
                reader.nextNull()
                ""
            }
            JsonToken.STRING -> reader.nextString()
            JsonToken.NUMBER -> reader.nextString()
            JsonToken.BOOLEAN -> reader.nextBoolean().toString()
            else -> {
                reader.skipValue()
                ""
            }
        }
    }

    private fun buildRequest(url: String, headers: Map<String, String>): Request {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", headers["User-Agent"] ?: HttpClients.DEFAULT_UA)
        headers.forEach { (k, v) ->
            if (!k.equals("User-Agent", ignoreCase = true)) builder.header(k, v)
        }
        return builder.build()
    }

    private fun executeString(url: String, headers: Map<String, String>): String {
        HttpClients.apiClient.newCall(buildRequest(url, headers)).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IOException("HTTP ${resp.code}: ${resp.message}")
            }
            return resp.body?.string().orEmpty()
        }
    }

    private fun decodeMaybeBase64(value: String): String {
        if (value.isBlank()) return ""
        return try {
            val decoded = android.util.Base64.decode(value, android.util.Base64.DEFAULT)
            val str = String(decoded, Charsets.UTF_8)
            if (str.any { it.code in 0..8 }) value else str
        } catch (_: Throwable) {
            value
        }
    }

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")
}
