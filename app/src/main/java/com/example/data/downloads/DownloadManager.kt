package com.example.data.downloads

import android.content.Context
import android.os.Environment
import com.example.data.db.DownloadDao
import com.example.data.db.DownloadEntity
import com.example.data.diagnostics.FlightRecorder
import com.example.data.net.HttpClients
import com.example.service.KeepAlive
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.Request
import java.io.File
import java.io.RandomAccessFile
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Native Room-backed offline VOD/Series downloader with HTTP Range resume,
 * pause/resume/delete controls, and app-private external storage (zero storage permissions).
 */
class DownloadManager(
    private val context: Context,
    private val downloadDao: DownloadDao,
    private val flightRecorder: FlightRecorder
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs = ConcurrentHashMap<String, Job>()

    val downloadsFlow: Flow<List<DownloadEntity>> = downloadDao.observeAll()

    private fun downloadsDir(): File {
        val base = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir
        return File(base, "downloads").apply { mkdirs() }
    }

    fun enqueue(
        playlistId: String,
        kind: String,
        itemId: String,
        title: String,
        logoUrl: String,
        streamUrl: String,
        headers: Map<String, String> = emptyMap()
    ): String {
        val safeName = title.replace(Regex("[^a-zA-Z0-9._-]+"), "_").take(48).ifBlank { "video" }
        val ext = detectExtension(streamUrl)
        val id = "dl_${UUID.randomUUID().toString().take(10)}"
        val targetFile = File(downloadsDir(), "${safeName}_${id.takeLast(4)}.$ext")

        val entity = DownloadEntity(
            id = id,
            playlistId = playlistId,
            kind = kind,
            itemId = itemId,
            title = title,
            posterUrl = logoUrl,
            sourceUrl = streamUrl,
            headersJson = HttpClients.encodeHeadersMap(headers),
            localFilePath = targetFile.absolutePath,
            status = "queued"
        )
        scope.launch {
            downloadDao.upsert(entity)
            startDownloadJob(entity)
        }
        return id
    }

    fun pause(id: String) {
        activeJobs.remove(id)?.cancel()
        scope.launch {
            val current = downloadDao.getById(id) ?: return@launch
            if (current.status == "downloading" || current.status == "queued") {
                downloadDao.updateProgress(id, current.downloadedBytes, current.totalBytes, "paused", "")
            }
        }
    }

    fun resume(id: String) {
        scope.launch {
            val current = downloadDao.getById(id) ?: return@launch
            if (current.status != "completed") {
                startDownloadJob(current)
            }
        }
    }

    fun delete(id: String) {
        activeJobs.remove(id)?.cancel()
        scope.launch {
            val current = downloadDao.getById(id)
            if (current != null && current.localFilePath.isNotBlank()) {
                runCatching { File(current.localFilePath).delete() }
            }
            downloadDao.deleteById(id)
        }
    }

    private fun startDownloadJob(entity: DownloadEntity) {
        activeJobs[entity.id]?.cancel()
        val job = scope.launch {
            val keepAliveToken = KeepAlive.acquire(context, "İndiriliyor: ${entity.title}")
            val file = File(entity.localFilePath).apply { parentFile?.mkdirs() }
            val existingBytes = if (file.exists()) file.length() else 0L
            val headers = HttpClients.parseHeadersMap(entity.headersJson)

            downloadDao.updateProgress(entity.id, existingBytes, entity.totalBytes, "downloading", "")
            flightRecorder.log("downloads", "DL_START", "İndirme başladı: ${entity.title}")

            try {
                val reqBuilder = Request.Builder()
                    .url(entity.sourceUrl)
                    .header("User-Agent", headers["User-Agent"] ?: HttpClients.DEFAULT_UA)
                headers.forEach { (k, v) -> if (!k.equals("User-Agent", true)) reqBuilder.header(k, v) }
                if (existingBytes > 0L) {
                    reqBuilder.header("Range", "bytes=$existingBytes-")
                }

                HttpClients.mediaClient.newCall(reqBuilder.build()).execute().use { resp ->
                    if (!resp.isSuccessful && resp.code != 206) {
                        throw IllegalStateException("HTTP ${resp.code}")
                    }
                    val body = resp.body ?: throw IllegalStateException("Boş gövde")
                    val resumed = resp.code == 206 && existingBytes > 0L
                    val contentLen = body.contentLength().coerceAtLeast(0L)
                    val totalBytes = if (resumed && contentLen > 0L) existingBytes + contentLen else contentLen

                    var downloaded = if (resumed) existingBytes else 0L
                    RandomAccessFile(file, "rw").use { raf ->
                        if (resumed) raf.seek(existingBytes) else raf.setLength(0L)
                        val buffer = ByteArray(64 * 1024)
                        val input = body.byteStream()
                        var lastUiEmit = System.currentTimeMillis()
                        while (isActive) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            raf.write(buffer, 0, read)
                            downloaded += read
                            val now = System.currentTimeMillis()
                            if (now - lastUiEmit >= 600L) {
                                lastUiEmit = now
                                downloadDao.updateProgress(entity.id, downloaded, totalBytes, "downloading", "")
                            }
                        }
                    }

                    if (isActive) {
                        downloadDao.updateProgress(
                            entity.id,
                            downloaded,
                            if (totalBytes > 0L) totalBytes else downloaded,
                            "completed",
                            ""
                        )
                        flightRecorder.log("downloads", "DL_COMPLETE", "İndirme tamamlandı: ${entity.title}")
                    }
                }
            } catch (t: Throwable) {
                if (isActive) {
                    downloadDao.updateProgress(
                        entity.id,
                        if (file.exists()) file.length() else existingBytes,
                        entity.totalBytes,
                        "failed",
                        t.message ?: "İndirme hatası"
                    )
                    flightRecorder.log("downloads", "DL_FAIL", "${entity.title}: ${t.message}", "ERROR")
                }
            } finally {
                KeepAlive.release(keepAliveToken)
                activeJobs.remove(entity.id)
            }
        }
        activeJobs[entity.id] = job
    }

    private fun detectExtension(url: String): String {
        val clean = url.substringBefore("?").lowercase()
        return when {
            clean.endsWith(".mkv") -> "mkv"
            clean.endsWith(".ts") -> "ts"
            clean.endsWith(".m3u8") -> "ts"
            clean.endsWith(".avi") -> "avi"
            else -> "mp4"
        }
    }
}
