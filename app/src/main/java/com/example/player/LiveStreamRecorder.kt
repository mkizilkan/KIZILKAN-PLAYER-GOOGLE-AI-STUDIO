package com.example.player

import android.content.Context
import android.os.Environment
import com.example.data.diagnostics.FlightRecorder
import com.example.data.net.HttpClients
import com.example.player.timeshift.LiveTimeshiftManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

data class RecordingState(
    val isRecording: Boolean = false,
    val elapsedSeconds: Int = 0,
    val bytesWritten: Long = 0L,
    val activeFilePath: String = "",
    val lastSavedPath: String = "",
    val error: String = ""
)

data class RecordingEntry(
    val filePath: String,
    val fileName: String,
    val title: String,
    val sizeBytes: Long,
    val lastModifiedMs: Long
)

/**
 * Pure-JVM testable sequential TS segment tee writer (H4).
 * Drains queued segment files into a single `.ts` output file and closes cleanly on [finish]
 * without cancelling in-flight writes.
 */
class TimeshiftTeeWriter(
    private val outputFile: File,
    scope: CoroutineScope,
    private val onBytesWritten: (Long) -> Unit = {},
    private val onError: (Throwable) -> Unit = {}
) {
    private val active = AtomicBoolean(true)
    private val queue = Channel<File>(Channel.UNLIMITED)
    val job: Job = scope.launch(Dispatchers.IO) {
        try {
            outputFile.parentFile?.mkdirs()
            FileOutputStream(outputFile, false).use { out ->
                val buf = ByteArray(32 * 1024)
                var total = 0L
                for (seg in queue) {
                    if (!seg.exists()) continue
                    FileInputStream(seg).use { fis ->
                        while (true) {
                            val read = fis.read(buf)
                            if (read <= 0) break
                            out.write(buf, 0, read)
                            total += read
                        }
                    }
                    out.flush()
                    onBytesWritten(total)
                }
            }
        } catch (t: Throwable) {
            onError(t)
        }
    }

    fun offer(segmentFile: File) {
        if (active.get()) {
            queue.trySend(segmentFile)
        }
    }

    fun finish() {
        if (active.compareAndSet(true, false)) {
            queue.close()
        }
    }
}

/**
 * Live IPTV stream recorder storing MPEG-TS recordings into app-private Movies/recordings/.
 * Supports three backends:
 * 1. LibMPV native `stream-record` (zero extra network connection when MPV is active)
 * 2. Timeshift segment Tee capture (zero extra network connection on 1-connection accounts when Media3 is active)
 * 3. OkHttp direct stream capture (when Media3 is active AND account allows >= 2 connections)
 */
class LiveStreamRecorder(
    private val context: Context,
    private val flightRecorder: FlightRecorder
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(RecordingState())
    val state: StateFlow<RecordingState> = _state.asStateFlow()

    private var recordJob: Job? = null
    private var timerJob: Job? = null
    private var mpvStopHook: (() -> Unit)? = null
    private var teeStopHook: (() -> Unit)? = null

    fun recordingsDir(): File {
        val base = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir
        return File(base, "recordings").apply { mkdirs() }
    }

    fun listRecordings(): List<RecordingEntry> {
        val dir = recordingsDir()
        val files = dir.listFiles { f -> f.isFile && (f.name.endsWith(".ts", true) || f.name.endsWith(".mp4", true) || f.name.endsWith(".mkv", true)) }
            ?: return emptyList()
        return files
            .sortedByDescending { it.lastModified() }
            .map { f ->
                val baseName = f.nameWithoutExtension
                val cleanTitle = baseName
                    .replace(Regex("_\\d{8}_\\d{6}$"), "")
                    .replace('_', ' ')
                    .trim()
                    .ifBlank { baseName }
                RecordingEntry(
                    filePath = f.absolutePath,
                    fileName = f.name,
                    title = cleanTitle,
                    sizeBytes = f.length().coerceAtLeast(0L),
                    lastModifiedMs = f.lastModified()
                )
            }
    }

    fun deleteRecording(filePath: String): Boolean {
        val f = File(filePath)
        val ok = runCatching { f.exists() && f.delete() }.getOrDefault(false)
        if (ok) {
            flightRecorder.log("recorder", "REC_DELETED", "Kayıt silindi: ${f.name}")
        }
        return ok
    }

    fun buildOutputFile(channelTitle: String): File {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val safeTitle = channelTitle.replace(Regex("[^a-zA-Z0-9._-]+"), "_").take(36).ifBlank { "live" }
        return File(recordingsDir(), "${safeTitle}_$stamp.ts")
    }

    fun startMpvRecording(
        channelTitle: String,
        startMpvHook: (String) -> Boolean,
        stopMpvHook: () -> Unit
    ) {
        stop()
        val file = buildOutputFile(channelTitle)
        val ok = startMpvHook(file.absolutePath)
        if (!ok) {
            _state.update { it.copy(error = "MPV kaydı başlatılamadı.") }
            return
        }
        mpvStopHook = stopMpvHook
        _state.value = RecordingState(
            isRecording = true,
            elapsedSeconds = 0,
            activeFilePath = file.absolutePath
        )
        startTimer(file)
        flightRecorder.log("recorder", "REC_START_MPV", "Canlı kayıt başladı: ${file.name}")
    }

    /**
     * Zero-extra-connection recording mode (H4): tees completed 3-second MPEG-TS segments
     * from [LiveTimeshiftManager] into the output recording file without opening a second IPTV socket.
     */
    fun startTimeshiftTeeRecording(
        channelTitle: String,
        timeshift: LiveTimeshiftManager
    ) {
        stop()
        val file = buildOutputFile(channelTitle)
        val writer = TimeshiftTeeWriter(
            outputFile = file,
            scope = scope,
            onBytesWritten = { total -> _state.update { it.copy(bytesWritten = total) } },
            onError = { t ->
                _state.update {
                    it.copy(
                        isRecording = false,
                        error = "Timeshift kayıt hatası: ${t.message}"
                    )
                }
                timerJob?.cancel()
            }
        )
        timeshift.onSegmentClosed = { seg -> writer.offer(seg) }
        teeStopHook = {
            timeshift.onSegmentClosed = null
            writer.finish()
        }
        recordJob = writer.job
        _state.value = RecordingState(
            isRecording = true,
            elapsedSeconds = 0,
            activeFilePath = file.absolutePath
        )
        startTimer(file)
        flightRecorder.log("recorder", "REC_START_TEE", "Tek bağlantılı Timeshift kaydı başladı: ${file.name}")
    }

    /**
     * H4 single-connection byte-level tee recording directly from [LiveTimeshiftManager]'s
     * active upstream read loop. Returns false if timeshift relay is not running or cannot open file.
     */
    fun startTimeshiftByteTeeRecording(
        channelTitle: String,
        timeshift: LiveTimeshiftManager
    ): Boolean {
        stop()
        val file = buildOutputFile(channelTitle)
        if (!timeshift.startTee(file)) {
            val err = timeshift.teeError ?: "Timeshift akışı hazır değil."
            _state.update { it.copy(isRecording = false, error = "Kayıt başlatılamadı: $err") }
            flightRecorder.log("recorder", "REC_TEE_START_FAIL", err, "WARN")
            return false
        }
        teeStopHook = { timeshift.stopTee() }
        _state.value = RecordingState(
            isRecording = true,
            elapsedSeconds = 0,
            activeFilePath = file.absolutePath
        )
        startTimer(file, errorMonitor = { timeshift.teeError })
        flightRecorder.log("recorder", "REC_START_BYTE_TEE", "Tek bağlantılı byte-tee kaydı başladı: ${file.name}")
        return true
    }

    fun startDirectRecording(
        channelTitle: String,
        streamUrl: String,
        headers: Map<String, String>
    ) {
        stop()
        val file = buildOutputFile(channelTitle)
        _state.value = RecordingState(
            isRecording = true,
            elapsedSeconds = 0,
            activeFilePath = file.absolutePath
        )
        startTimer(file)
        flightRecorder.log("recorder", "REC_START_HTTP", "Canlı kayıt başladı: ${file.name}")

        recordJob = scope.launch {
            try {
                val reqBuilder = Request.Builder()
                    .url(streamUrl)
                    .header("User-Agent", headers["User-Agent"] ?: HttpClients.DEFAULT_UA)
                headers.forEach { (k, v) -> if (!k.equals("User-Agent", true)) reqBuilder.header(k, v) }

                HttpClients.mediaClient.newCall(reqBuilder.build()).execute().use { resp ->
                    if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
                    val input = resp.body?.byteStream() ?: throw IllegalStateException("Boş akış")
                    FileOutputStream(file).use { out ->
                        val buf = ByteArray(32 * 1024)
                        var total = 0L
                        while (isActive) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            out.write(buf, 0, read)
                            total += read
                            _state.update { it.copy(bytesWritten = total) }
                        }
                    }
                }
            } catch (t: Throwable) {
                if (isActive) {
                    _state.update {
                        it.copy(
                            isRecording = false,
                            error = "Kayıt durdu: ${t.message}"
                        )
                    }
                    timerJob?.cancel()
                }
            }
        }
    }

    private fun startTimer(
        file: File,
        errorMonitor: (() -> String?)? = null
    ) {
        timerJob?.cancel()
        timerJob = scope.launch {
            var secs = 0
            while (isActive && _state.value.isRecording) {
                delay(1000L)
                val teeErr = errorMonitor?.invoke()
                if (!teeErr.isNullOrBlank()) {
                    teeStopHook?.invoke()
                    teeStopHook = null
                    flightRecorder.log("recorder", "REC_TEE_ABORTED", "Timeshift tee kesildi: $teeErr", "WARN")
                    _state.update {
                        it.copy(
                            isRecording = false,
                            activeFilePath = "",
                            lastSavedPath = file.absolutePath,
                            error = "Kayıt durduruldu: $teeErr"
                        )
                    }
                    break
                }
                secs++
                val size = if (file.exists()) file.length() else _state.value.bytesWritten
                _state.update { it.copy(elapsedSeconds = secs, bytesWritten = size) }
            }
        }
    }

    fun stop(): String {
        val activePath = _state.value.activeFilePath
        mpvStopHook?.invoke()
        mpvStopHook = null
        val wasTee = teeStopHook != null
        teeStopHook?.invoke()
        teeStopHook = null
        // For Timeshift tee mode, let the closed channel drain pending segments gracefully instead of cancelling mid-write
        if (!wasTee) {
            recordJob?.cancel()
        }
        recordJob = null
        timerJob?.cancel()
        timerJob = null
        if (_state.value.isRecording) {
            flightRecorder.log("recorder", "REC_STOP", "Canlı kayıt kaydedildi: $activePath")
        }
        _state.update {
            it.copy(
                isRecording = false,
                activeFilePath = "",
                lastSavedPath = activePath.ifBlank { it.lastSavedPath }
            )
        }
        return activePath
    }
}
