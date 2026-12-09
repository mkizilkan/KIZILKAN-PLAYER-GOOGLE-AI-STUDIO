package com.example.player.timeshift

import android.content.Context
import com.example.data.net.HttpClients
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.Call
import okhttp3.Request
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Single-upstream-connection live Timeshift manager.
 * Reads ONE upstream IPTV connection, segments incoming MPEG-TS stream into rolling 3-second
 * chunks on cacheDir, and serves an HLS EVENT playlist on 127.0.0.1:<port> so the player can
 * pause and rewind live TV without opening a second IPTV connection.
 */
class LiveTimeshiftManager(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null
    private var ingestJob: Job? = null
    private var activeCall: Call? = null

    private val segmentsDir = File(context.cacheDir, "kizilkan_timeshift")
    private val segments = ConcurrentHashMap<Int, File>()
    private val segmentDurations = ConcurrentHashMap<Int, Double>()
    private val nextSeq = AtomicInteger(0)
    private val maxSegments = 450 // ~22.5 minutes at 3s/segment
    private val targetDurationSec = 3

    @Volatile var localPlaylistUrl: String? = null
        private set

    /** Optional hook invoked right after a completed TS segment closes. */
    @Volatile var onSegmentClosed: ((File) -> Unit)? = null

    private val teeLock = Any()
    @Volatile private var teeOut: BufferedOutputStream? = null
    @Volatile var teeError: String? = null
        private set

    fun bufferedSeconds(): Int = (segments.size * targetDurationSec)
    fun isRunning(): Boolean = running.get()

    /**
     * H4 single-connection byte-level tee: starts mirroring every upstream byte into [file]
     * only if the local timeshift relay is currently running. Returns false if relay is stopped.
     */
    fun startTee(file: File): Boolean {
        if (!running.get()) return false
        synchronized(teeLock) {
            if (!running.get()) return false
            stopTeeLocked()
            teeError = null
            return runCatching {
                file.parentFile?.mkdirs()
                teeOut = BufferedOutputStream(FileOutputStream(file, false), 64 * 1024)
                true
            }.onFailure { err ->
                teeError = err.message ?: err::class.java.simpleName
                teeOut = null
            }.getOrDefault(false)
        }
    }

    fun stopTee() {
        synchronized(teeLock) {
            stopTeeLocked()
        }
    }

    private fun stopTeeLocked() {
        runCatching {
            teeOut?.flush()
            teeOut?.close()
        }
        teeOut = null
    }

    private fun writeTee(buf: ByteArray, len: Int) {
        if (teeOut == null) return
        synchronized(teeLock) {
            val t = teeOut ?: return
            try {
                t.write(buf, 0, len)
            } catch (e: Exception) {
                teeError = e.message ?: e::class.java.simpleName
                runCatching { t.close() }
                teeOut = null
            }
        }
    }

    fun start(
        upstreamUrl: String,
        headers: Map<String, String>,
        onFirstSegmentReady: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        stop()
        running.set(true)
        segmentsDir.mkdirs()
        segmentsDir.listFiles()?.forEach { it.delete() }
        segments.clear()
        segmentDurations.clear()
        nextSeq.set(0)

        try {
            val srv = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
            serverSocket = srv
            val playlistUrl = "http://127.0.0.1:${srv.localPort}/live.m3u8"
            localPlaylistUrl = playlistUrl

            acceptJob = scope.launch {
                while (running.get() && isActive) {
                    val client = runCatching { srv.accept() }.getOrNull() ?: break
                    launch { handleHttpClient(client) }
                }
            }

            ingestJob = scope.launch {
                runCatching {
                    val reqBuilder = Request.Builder()
                        .url(upstreamUrl)
                        .header("User-Agent", headers["User-Agent"] ?: HttpClients.DEFAULT_UA)
                    headers.forEach { (k, v) -> if (!k.equals("User-Agent", true)) reqBuilder.header(k, v) }
                    val call = HttpClients.mediaClient.newCall(reqBuilder.build())
                    activeCall = call

                    call.execute().use { resp ->
                        if (!resp.isSuccessful) {
                            onError("Timeshift akışı açılamadı (HTTP ${resp.code})")
                            return@use
                        }
                        val input = resp.body?.byteStream() ?: run {
                            onError("Timeshift boş akış döndürdü.")
                            return@use
                        }
                        val buf = ByteArray(32 * 1024)
                        var currentFile = File(segmentsDir, "seg_0.ts")
                        var out = BufferedOutputStream(FileOutputStream(currentFile), 64 * 1024)
                        var segStartedAt = System.currentTimeMillis()
                        var segBytes = 0L
                        var readyNotified = false

                        while (running.get() && isActive) {
                            val read = input.read(buf)
                            if (read < 0) break
                            if (read > 0) {
                                out.write(buf, 0, read)
                                writeTee(buf, read)
                                segBytes += read
                                val elapsedMs = System.currentTimeMillis() - segStartedAt
                                // Rotate segment every ~3 seconds (aligned to 188-byte TS packets when possible)
                                if (elapsedMs >= targetDurationSec * 1000L && segBytes >= 64 * 1024) {
                                    out.flush()
                                    out.close()
                                    val seq = nextSeq.getAndIncrement()
                                    segments[seq] = currentFile
                                    segmentDurations[seq] = (elapsedMs / 1000.0).coerceIn(1.0, 10.0)
                                    runCatching { onSegmentClosed?.invoke(currentFile) }
                                    pruneOldSegments(seq)

                                    if (!readyNotified) {
                                        readyNotified = true
                                        onFirstSegmentReady(playlistUrl)
                                    }

                                    currentFile = File(segmentsDir, "seg_${seq + 1}.ts")
                                    out = BufferedOutputStream(FileOutputStream(currentFile), 64 * 1024)
                                    segStartedAt = System.currentTimeMillis()
                                    segBytes = 0L
                                }
                            }
                        }
                        runCatching { out.close() }
                    }
                }.onFailure { t ->
                    if (running.get()) {
                        teeError = t.message ?: t::class.java.simpleName
                        stopTee()
                        onError("Timeshift kesildi: ${t.message}")
                    }
                }
            }
        } catch (t: Throwable) {
            stop()
            onError("Timeshift sunucusu başlatılamadı: ${t.message}")
        }
    }

    private fun pruneOldSegments(latestSeq: Int) {
        val minKeep = latestSeq - maxSegments
        if (minKeep <= 0) return
        segments.keys.filter { it < minKeep }.forEach { oldSeq ->
            segments.remove(oldSeq)?.delete()
            segmentDurations.remove(oldSeq)
        }
    }

    private fun handleHttpClient(socket: Socket) {
        socket.use { s ->
            s.soTimeout = 10_000
            val reader = BufferedReader(InputStreamReader(s.getInputStream()))
            val reqLine = reader.readLine() ?: return
            // Drain headers
            while (true) {
                val h = reader.readLine()
                if (h.isNullOrEmpty()) break
            }
            val path = reqLine.split(' ').getOrNull(1).orEmpty()
            val out = s.getOutputStream()

            if (path.startsWith("/live.m3u8")) {
                val m3u8 = buildPlaylist()
                val bytes = m3u8.toByteArray(Charsets.UTF_8)
                val header = "HTTP/1.1 200 OK\r\nContent-Type: application/vnd.apple.mpegurl\r\nContent-Length: ${bytes.size}\r\nCache-Control: no-cache\r\nConnection: close\r\n\r\n"
                out.write(header.toByteArray(Charsets.US_ASCII))
                out.write(bytes)
                out.flush()
            } else if (path.startsWith("/seg_") && path.endsWith(".ts")) {
                val seq = path.removePrefix("/seg_").removeSuffix(".ts").toIntOrNull()
                val file = seq?.let { segments[it] }
                if (file != null && file.exists()) {
                    val header = "HTTP/1.1 200 OK\r\nContent-Type: video/mp2t\r\nContent-Length: ${file.length()}\r\nConnection: close\r\n\r\n"
                    out.write(header.toByteArray(Charsets.US_ASCII))
                    FileInputStream(file).use { fis -> fis.copyTo(out, 32 * 1024) }
                    out.flush()
                } else {
                    out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray(Charsets.US_ASCII))
                    out.flush()
                }
            } else {
                out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray(Charsets.US_ASCII))
                out.flush()
            }
        }
    }

    private fun buildPlaylist(): String {
        val sortedSeqs = segments.keys.sorted()
        val firstSeq = sortedSeqs.firstOrNull() ?: 0
        val sb = StringBuilder()
        sb.appendLine("#EXTM3U")
        sb.appendLine("#EXT-X-VERSION:3")
        sb.appendLine("#EXT-X-TARGETDURATION:${targetDurationSec + 2}")
        sb.appendLine("#EXT-X-MEDIA-SEQUENCE:$firstSeq")
        sb.appendLine("#EXT-X-PLAYLIST-TYPE:EVENT")
        sortedSeqs.forEach { seq ->
            val dur = segmentDurations[seq] ?: targetDurationSec.toDouble()
            sb.appendLine("#EXTINF:${String.format(java.util.Locale.US, "%.2f", dur)},")
            sb.appendLine("seg_$seq.ts")
        }
        return sb.toString()
    }

    fun stop() {
        running.set(false)
        stopTee()
        localPlaylistUrl = null
        runCatching { activeCall?.cancel() }
        activeCall = null
        ingestJob?.cancel()
        ingestJob = null
        acceptJob?.cancel()
        acceptJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        segments.values.forEach { runCatching { it.delete() } }
        segments.clear()
        segmentDurations.clear()
    }
}
