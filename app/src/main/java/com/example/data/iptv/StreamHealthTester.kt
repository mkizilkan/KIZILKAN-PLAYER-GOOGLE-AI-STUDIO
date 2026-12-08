package com.example.data.iptv

import com.example.data.db.MediaItemEntity
import com.example.data.net.HttpClients
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.Request

data class StreamHealthStatus(
    val itemKey: String,
    val isHealthy: Boolean,
    val httpCode: Int = 0,
    val latencyMs: Long = 0L,
    val detail: String = ""
)

/**
 * Parallel lightweight stream reachability checker (HEAD -> ranged GET fallback)
 * for quickly spotting working vs dead channels in a playlist.
 */
class StreamHealthTester {

    suspend fun probeStream(url: String, headers: Map<String, String> = emptyMap()): StreamHealthStatus =
        withContext(Dispatchers.IO) {
            if (url.isBlank()) {
                return@withContext StreamHealthStatus("", false, detail = "Boş URL")
            }
            val start = System.currentTimeMillis()
            val reqBuilder = Request.Builder()
                .url(url)
                .header("Range", "bytes=0-1023")
            headers.forEach { (k, v) -> if (k.isNotBlank() && v.isNotBlank()) reqBuilder.header(k, v) }

            runCatching {
                HttpClients.probeClient.newCall(reqBuilder.get().build()).execute().use { resp ->
                    val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(1L)
                    val ok = resp.code in 200..399
                    StreamHealthStatus(
                        itemKey = url,
                        isHealthy = ok,
                        httpCode = resp.code,
                        latencyMs = elapsed,
                        detail = if (ok) "${elapsed}ms" else "HTTP ${resp.code}"
                    )
                }
            }.getOrElse { err ->
                StreamHealthStatus(
                    itemKey = url,
                    isHealthy = false,
                    httpCode = 0,
                    latencyMs = System.currentTimeMillis() - start,
                    detail = err.javaClass.simpleName
                )
            }
        }

    suspend fun testBatch(
        items: List<MediaItemEntity>,
        headers: Map<String, String> = emptyMap(),
        concurrency: Int = 8,
        onItemResult: (StreamHealthStatus) -> Unit = {}
    ): Map<String, StreamHealthStatus> = coroutineScope {
        val sem = Semaphore(concurrency.coerceIn(1, 20))
        val results = items.map { item ->
            async(Dispatchers.IO) {
                sem.withPermit {
                    val key = "${item.kind}:${item.itemId}"
                    val url = item.streamUrl
                    val res = if (url.startsWith("stalker://")) {
                        StreamHealthStatus(key, true, httpCode = 200, latencyMs = 1L, detail = "Stalker")
                    } else {
                        probeStream(url, headers).copy(itemKey = key)
                    }
                    onItemResult(res)
                    key to res
                }
            }
        }.awaitAll()
        results.toMap()
    }
}
