package com.example.player

import android.content.Context
import android.os.Environment
import com.example.data.diagnostics.FlightRecorder
import com.example.data.net.HttpClients
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class RecordingState(
    val isRecording: Boolean = false,
    val elapsedSeconds: Int = 0,
    val bytesWritten: Long = 0L,
    val activeFilePath: String = "",
    val lastSavedPath: String = "",
    val error: String = ""
)

/**
 * Live IPTV stream recorder storing MPEG-TS recordings into app-private Movies/recordings/.
 * Supports two backends:
 * 1. LibMPV native `stream-record` (zero extra network connection when MPV is active)
 * 2. OkHttp direct stream capture (when Media3 is active)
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

    private fun recordingsDir(): File {
        val base = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir
        return File(base, "recordings").apply { mkdirs() }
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

    private fun startTimer(file: File) {
        timerJob?.cancel()
        timerJob = scope.launch {
            var secs = 0
            while (isActive && _state.value.isRecording) {
                delay(1000L)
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
        recordJob?.cancel()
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
