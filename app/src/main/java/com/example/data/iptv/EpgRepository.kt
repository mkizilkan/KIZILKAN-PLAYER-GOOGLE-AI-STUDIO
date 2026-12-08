package com.example.data.iptv

import android.util.Xml
import com.example.data.db.EpgDao
import com.example.data.db.EpgProgramEntity
import com.example.data.db.PlaylistEntity
import com.example.data.net.HttpClients
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.xmlpull.v1.XmlPullParser
import java.io.BufferedInputStream
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.zip.GZIPInputStream

data class NowNextEpg(
    val now: EpgProgramEntity? = null,
    val next: EpgProgramEntity? = null
) {
    fun progressFraction(currentTimeMs: Long = System.currentTimeMillis()): Float {
        val p = now ?: return 0f
        val total = (p.endEpochMs - p.startEpochMs).coerceAtLeast(1L)
        return ((currentTimeMs - p.startEpochMs).toFloat() / total.toFloat()).coerceIn(0f, 1f)
    }

    fun remainingMinutes(currentTimeMs: Long = System.currentTimeMillis()): Int {
        val p = now ?: return 0
        return (((p.endEpochMs - currentTimeMs).coerceAtLeast(0L)) / 60_000L).toInt()
    }
}

class EpgRepository(private val epgDao: EpgDao) {

    suspend fun refreshXmltv(playlist: PlaylistEntity, explicitUrl: String = ""): Int = withContext(Dispatchers.IO) {
        val targetUrl = explicitUrl.ifBlank {
            playlist.epgUrl.ifBlank {
                if (playlist.source == "xtream") XtreamClient.buildXmltvUrl(playlist) else ""
            }
        }
        if (targetUrl.isBlank()) return@withContext 0

        val headers = HttpClients.parseHeadersMap(playlist.customHeadersJson)
        val reqBuilder = Request.Builder()
            .url(targetUrl)
            .header("User-Agent", headers["User-Agent"] ?: HttpClients.DEFAULT_UA)
        headers.forEach { (k, v) -> if (!k.equals("User-Agent", true)) reqBuilder.header(k, v) }

        HttpClients.apiClient.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) return@withContext 0
            val rawStream = resp.body?.byteStream() ?: return@withContext 0
            val stream = maybeUngzip(rawStream, targetUrl)
            epgDao.deleteByPlaylist(playlist.id)
            parseXmltvStream(playlist.id, stream)
        }
    }

    suspend fun getNowNextMap(playlistId: String, channelKeys: List<String>): Map<String, NowNextEpg> =
        withContext(Dispatchers.IO) {
            val cleanKeys = channelKeys.filter { it.isNotBlank() }.distinct()
            if (cleanKeys.isEmpty()) return@withContext emptyMap()
            val nowMs = System.currentTimeMillis()
            val windowEndMs = nowMs + 6L * 3600_000L
            val result = HashMap<String, NowNextEpg>(cleanKeys.size)

            cleanKeys.chunked(200).forEach { chunk ->
                val rows = epgDao.getProgramsForChannels(playlistId, chunk, nowMs, windowEndMs)
                rows.groupBy { it.channelKey }.forEach { (key, programs) ->
                    val current = programs.firstOrNull { it.startEpochMs <= nowMs && it.endEpochMs > nowMs }
                    val upcoming = programs.firstOrNull { it.startEpochMs >= (current?.endEpochMs ?: nowMs) }
                    result[key] = NowNextEpg(now = current, next = upcoming)
                }
            }
            result
        }

    suspend fun getTimeline(playlist: PlaylistEntity, channelKey: String, streamId: String): List<EpgProgramEntity> =
        withContext(Dispatchers.IO) {
            val local = epgDao.getTimelineForChannel(playlist.id, channelKey)
            if (local.isNotEmpty()) return@withContext local
            if (playlist.source == "xtream" && streamId.isNotBlank()) {
                val remote = XtreamClient.fetchShortEpg(playlist, streamId, channelKey)
                if (remote.isNotEmpty()) {
                    epgDao.insertAll(remote)
                }
                return@withContext remote
            }
            emptyList()
        }

    private suspend fun parseXmltvStream(playlistId: String, input: InputStream): Int {
        val nowMs = System.currentTimeMillis()
        val keepFromMs = nowMs - 24L * 3600_000L
        val keepUntilMs = nowMs + 48L * 3600_000L

        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(input, "UTF-8")

        val batch = ArrayList<EpgProgramEntity>(1000)
        var inserted = 0

        var inProgramme = false
        var channelKey = ""
        var startMs = 0L
        var endMs = 0L
        var title = ""
        var desc = ""

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            currentCoroutineContext().ensureActive()
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "programme" -> {
                            inProgramme = true
                            channelKey = parser.getAttributeValue(null, "channel").orEmpty().trim()
                            startMs = parseXmltvDate(parser.getAttributeValue(null, "start").orEmpty())
                            endMs = parseXmltvDate(parser.getAttributeValue(null, "stop").orEmpty())
                            title = ""
                            desc = ""
                        }
                        "title" -> if (inProgramme) title = runCatching { parser.nextText().trim() }.getOrDefault("")
                        "desc" -> if (inProgramme) desc = runCatching { parser.nextText().trim() }.getOrDefault("")
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name == "programme" && inProgramme) {
                        inProgramme = false
                        if (channelKey.isNotEmpty() && title.isNotEmpty() && endMs >= keepFromMs && startMs <= keepUntilMs) {
                            batch.add(
                                EpgProgramEntity(
                                    playlistId = playlistId,
                                    channelKey = channelKey,
                                    title = title,
                                    description = desc,
                                    startEpochMs = startMs,
                                    endEpochMs = endMs
                                )
                            )
                            inserted++
                            if (batch.size >= 1000) {
                                epgDao.insertAll(batch.toList())
                                batch.clear()
                            }
                        }
                    }
                }
            }
            event = parser.next()
        }

        if (batch.isNotEmpty()) {
            epgDao.insertAll(batch.toList())
            batch.clear()
        }
        epgDao.pruneExpired(keepFromMs)
        return inserted
    }

    private fun maybeUngzip(stream: InputStream, url: String): InputStream {
        val buffered = BufferedInputStream(stream, 16 * 1024)
        buffered.mark(2)
        val b1 = buffered.read()
        val b2 = buffered.read()
        buffered.reset()
        val isGzipMagic = (b1 == 0x1F && b2 == 0x8B) || url.endsWith(".gz", ignoreCase = true)
        return if (isGzipMagic) GZIPInputStream(buffered) else buffered
    }

    companion object {
        fun parseXmltvDate(raw: String): Long {
            val cleaned = raw.trim()
            if (cleaned.length < 14) return 0L
            val patterns = listOf("yyyyMMddHHmmss Z", "yyyyMMddHHmmssZ", "yyyyMMddHHmmss")
            for (pattern in patterns) {
                try {
                    val fmt = SimpleDateFormat(pattern, Locale.US).apply {
                        timeZone = TimeZone.getTimeZone("UTC")
                    }
                    val parsed = fmt.parse(cleaned)
                    if (parsed != null) return parsed.time
                } catch (_: Throwable) {
                }
            }
            return 0L
        }
    }
}
