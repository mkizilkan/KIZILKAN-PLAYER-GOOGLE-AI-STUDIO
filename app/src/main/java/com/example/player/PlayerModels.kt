package com.example.player

import android.net.Uri
import com.example.data.db.PlaylistEntity
import com.example.data.prefs.AspectRatioMode

enum class ActiveEngine(val key: String, val label: String) {
    MEDIA3("media3", "Media3"),
    MPV("mpv", "LibMPV"),
    CAST("cast", "Chromecast")
}

data class TrackOption(
    val id: String,
    val label: String,
    val language: String = "",
    val selected: Boolean = false,
    val mpvTrackId: Int = -1,
    val groupIndex: Int = -1,
    val trackIndex: Int = -1
)

data class PlaybackRequest(
    val playlistId: String,
    val kind: String, // "live", "vod", "series", "local", "catchup"
    val itemId: String,
    val title: String,
    val subtitle: String = "",
    val logoUrl: String = "",
    val streamUrl: String,
    val streamCmd: String = "",
    val headers: Map<String, String> = emptyMap(),
    val isLive: Boolean = true,
    val localUri: Uri? = null,
    val localMimeType: String = "",
    val resumePositionMs: Long = 0L,
    val backupHosts: List<String> = emptyList(),
    val playlist: PlaylistEntity? = null
)

enum class SubtitleSizeScale(val label: String, val mpvScale: Double) {
    SMALL("Küçük", 0.8),
    MEDIUM("Normal", 1.0),
    LARGE("Büyük", 1.35)
}

data class PlaybackUiState(
    val request: PlaybackRequest? = null,
    val resolvedUrl: String = "",
    val resolvedHeaders: Map<String, String> = emptyMap(),
    val engine: ActiveEngine = ActiveEngine.MEDIA3,
    val softwareDecode: Boolean = false,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val hasFirstFrame: Boolean = false,
    val firstFrameLatencyMs: Long = 0L,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val isTimeshiftActive: Boolean = false,
    val timeshiftBufferedSec: Int = 0,
    val audioTracks: List<TrackOption> = emptyList(),
    val subtitleTracks: List<TrackOption> = emptyList(),
    val externalSubtitleUri: Uri? = null,
    val subtitleSize: SubtitleSizeScale = SubtitleSizeScale.MEDIUM,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val videoCodec: String = "",
    val audioDelayMs: Int = 0,
    val playbackSpeed: Float = 1.0f,
    val aspectMode: AspectRatioMode = AspectRatioMode.FIT,
    val isLocked: Boolean = false,
    val rescueVisible: Boolean = false,
    val statusBanner: String = "",
    val errorMessage: String = "",
    val activeHostIndex: Int = 0,
    val totalHosts: Int = 1,
    val isCasting: Boolean = false,
    val castDeviceName: String = "",
    val multiViewSecondary: PlaybackRequest? = null,
    val isRecording: Boolean = false,
    val recordingSeconds: Int = 0,
    val lastRecordingPath: String = ""
)

