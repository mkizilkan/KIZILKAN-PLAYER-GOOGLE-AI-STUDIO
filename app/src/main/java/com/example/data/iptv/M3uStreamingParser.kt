package com.example.data.iptv

import com.example.data.db.MediaItemEntity
import com.example.data.db.SearchNormalizer
import com.example.data.net.HttpClients
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets

data class ImportProgress(
    val stage: String,
    val itemsProcessed: Int,
    val percent: Int,
    val elapsedMs: Long,
    val liveCount: Int = 0,
    val vodCount: Int = 0,
    val seriesCount: Int = 0
)

data class M3uParseResult(
    val liveCount: Int,
    val vodCount: Int,
    val seriesCount: Int,
    val detectedEpgUrl: String
)

object M3uStreamingParser {
    private val attrRegex = Regex("""([a-zA-Z0-9_-]+)="([^"]*)"""")
    private val seriesPattern = Regex("""(?i)\bS\d{1,2}\s*E\d{1,2}\b""")
    private val vodExtPattern = Regex("""(?i)\.(mp4|mkv|avi|mov|m4v|webm)(\?.*)?$""")

    suspend fun parseStream(
        playlistId: String,
        inputStream: InputStream,
        contentLengthBytes: Long = -1L,
        batchSize: Int = 1000,
        onBatch: suspend (List<MediaItemEntity>) -> Unit,
        onProgress: suspend (ImportProgress) -> Unit
    ): M3uParseResult {
        val startedAt = System.currentTimeMillis()
        var detectedEpgUrl = ""
        var liveCount = 0
        var vodCount = 0
        var seriesCount = 0
        var totalCount = 0
        var bytesApprox = 0L

        val batch = ArrayList<MediaItemEntity>(batchSize)

        var pendingName = ""
        var pendingGroup = "Genel"
        var pendingLogo = ""
        var pendingTvgId = ""
        var pendingArchive = false
        var pendingArchiveDays = 0
        val pendingHeaders = linkedMapOf<String, String>()

        BufferedReader(InputStreamReader(inputStream, StandardCharsets.UTF_8), 64 * 1024).use { reader ->
            var line: String? = reader.readLine()
            while (line != null) {
                currentCoroutineContext().ensureActive()
                bytesApprox += line.length + 1
                val trimmed = line.trim()

                when {
                    trimmed.isEmpty() -> Unit
                    trimmed.startsWith("#EXTM3U", ignoreCase = true) -> {
                        val attrs = parseAttrs(trimmed)
                        detectedEpgUrl = attrs["url-tvg"]
                            ?: attrs["x-tvg-url"]
                            ?: detectedEpgUrl
                    }
                    trimmed.startsWith("#EXTINF", ignoreCase = true) -> {
                        val attrs = parseAttrs(trimmed)
                        val commaIdx = trimmed.lastIndexOf(',')
                        val displayName = if (commaIdx >= 0 && commaIdx + 1 < trimmed.length) {
                            trimmed.substring(commaIdx + 1).trim()
                        } else {
                            attrs["tvg-name"].orEmpty().trim()
                        }
                        pendingName = displayName.ifBlank { "Kanal ${totalCount + 1}" }
                        pendingGroup = attrs["group-title"]?.trim().takeUnless { it.isNullOrEmpty() } ?: "Genel"
                        pendingLogo = attrs["tvg-logo"]?.trim().orEmpty()
                        pendingTvgId = attrs["tvg-id"]?.trim().orEmpty()
                        val catchup = attrs["catchup"]?.trim().orEmpty()
                        val catchupDays = attrs["catchup-days"]?.trim()?.toIntOrNull()
                            ?: attrs["tvg-rec"]?.trim()?.toIntOrNull()
                            ?: 0
                        pendingArchive = catchup.isNotEmpty() || catchupDays > 0
                        pendingArchiveDays = catchupDays
                    }
                    trimmed.startsWith("#EXTGRP:", ignoreCase = true) -> {
                        val grp = trimmed.substringAfter(":").trim()
                        if (grp.isNotEmpty()) pendingGroup = grp
                    }
                    trimmed.startsWith("#EXTVLCOPT:", ignoreCase = true) -> {
                        val opt = trimmed.substringAfter(":").trim()
                        when {
                            opt.startsWith("http-user-agent=", ignoreCase = true) ->
                                pendingHeaders["User-Agent"] = opt.substringAfter("=").trim()
                            opt.startsWith("http-referrer=", ignoreCase = true) ->
                                pendingHeaders["Referer"] = opt.substringAfter("=").trim()
                        }
                    }
                    trimmed.startsWith("#") -> Unit
                    else -> {
                        val (cleanUrl, pipeHeaders) = splitPipeHeaders(trimmed)
                        if (cleanUrl.isNotEmpty()) {
                            val mergedHeaders = LinkedHashMap(pendingHeaders).apply { putAll(pipeHeaders) }
                            val kind = classifyKind(cleanUrl, pendingName, pendingGroup)
                            when (kind) {
                                "vod" -> vodCount++
                                "series" -> seriesCount++
                                else -> liveCount++
                            }
                            totalCount++
                            val name = pendingName.ifBlank { "Akış $totalCount" }
                            batch.add(
                                MediaItemEntity(
                                    playlistId = playlistId,
                                    kind = kind,
                                    itemId = "m3u_$totalCount",
                                    name = name,
                                    normalizedName = SearchNormalizer.normalize(name),
                                    categoryId = pendingGroup,
                                    categoryName = pendingGroup,
                                    logoUrl = pendingLogo,
                                    streamUrl = cleanUrl,
                                    epgChannelId = pendingTvgId,
                                    tvArchive = pendingArchive,
                                    tvArchiveDuration = pendingArchiveDays,
                                    customHeadersJson = if (mergedHeaders.isEmpty()) "" else HttpClients.encodeHeadersMap(mergedHeaders),
                                    sortOrder = totalCount
                                )
                            )

                            if (batch.size >= batchSize) {
                                onBatch(batch.toList())
                                batch.clear()
                                val pct = if (contentLengthBytes > 0) {
                                    ((bytesApprox * 95L) / contentLengthBytes).toInt().coerceIn(1, 95)
                                } else {
                                    (10 + (totalCount / 500)).coerceAtMost(92)
                                }
                                onProgress(
                                    ImportProgress(
                                        stage = "M3U işleniyor ($totalCount öğe)…",
                                        itemsProcessed = totalCount,
                                        percent = pct,
                                        elapsedMs = System.currentTimeMillis() - startedAt,
                                        liveCount = liveCount,
                                        vodCount = vodCount,
                                        seriesCount = seriesCount
                                    )
                                )
                            }
                        }
                        pendingName = ""
                        pendingGroup = "Genel"
                        pendingLogo = ""
                        pendingTvgId = ""
                        pendingArchive = false
                        pendingArchiveDays = 0
                        pendingHeaders.clear()
                    }
                }
                line = reader.readLine()
            }
        }

        if (batch.isNotEmpty()) {
            onBatch(batch.toList())
            batch.clear()
        }

        onProgress(
            ImportProgress(
                stage = "M3U tamamlandı",
                itemsProcessed = totalCount,
                percent = 100,
                elapsedMs = System.currentTimeMillis() - startedAt,
                liveCount = liveCount,
                vodCount = vodCount,
                seriesCount = seriesCount
            )
        )

        return M3uParseResult(
            liveCount = liveCount,
            vodCount = vodCount,
            seriesCount = seriesCount,
            detectedEpgUrl = detectedEpgUrl
        )
    }

    private fun parseAttrs(line: String): Map<String, String> {
        val map = HashMap<String, String>(8)
        attrRegex.findAll(line).forEach { m ->
            map[m.groupValues[1].lowercase()] = m.groupValues[2]
        }
        return map
    }

    private fun splitPipeHeaders(rawUrl: String): Pair<String, Map<String, String>> {
        val idx = rawUrl.indexOf('|')
        if (idx <= 0) return rawUrl to emptyMap()
        val url = rawUrl.substring(0, idx).trim()
        val tail = rawUrl.substring(idx + 1).trim()
        val headers = linkedMapOf<String, String>()
        tail.split('&').forEach { pair ->
            val eq = pair.indexOf('=')
            if (eq > 0) {
                val k = pair.substring(0, eq).trim()
                val v = pair.substring(eq + 1).trim()
                if (k.isNotEmpty() && v.isNotEmpty()) headers[k] = v
            }
        }
        return url to headers
    }

    private fun classifyKind(url: String, name: String, group: String): String {
        val lowerUrl = url.lowercase()
        val lowerGroup = group.lowercase()
        return when {
            lowerUrl.contains("/series/") || seriesPattern.containsMatchIn(name) ||
                lowerGroup.contains("series") || lowerGroup.contains("dizi") -> "series"
            lowerUrl.contains("/movie/") || vodExtPattern.containsMatchIn(lowerUrl) ||
                lowerGroup.contains("movie") || lowerGroup.contains("vod") || lowerGroup.contains("film") -> "vod"
            else -> "live"
        }
    }
}
