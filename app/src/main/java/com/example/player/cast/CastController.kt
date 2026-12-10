package com.example.player.cast

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.cast.CastPlayer
import androidx.media3.cast.SessionAvailabilityListener
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.core.net.toUri
import com.example.data.diagnostics.FlightRecorder
import com.example.player.PlaybackRequest
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class CastSessionState(
    val available: Boolean = false,
    val connected: Boolean = false,
    val deviceName: String = "",
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val lastError: String = ""
)

@OptIn(UnstableApi::class)
class CastController(
    private val context: Context,
    private val flightRecorder: FlightRecorder,
    private val onSessionConnected: () -> Unit,
    private val onSessionDisconnected: (resumePositionMs: Long) -> Unit
) {
    private val bridgeServer = CastBridgeServer(context)
    private var castContext: CastContext? = null
    private var castPlayer: CastPlayer? = null
    private var lastKnownPositionMs = 0L

    private val _state = MutableStateFlow(CastSessionState())
    val state: StateFlow<CastSessionState> = _state.asStateFlow()

    fun initialize() {
        if (castContext != null) return
        val gmsStatus = runCatching {
            GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context)
        }.getOrDefault(ConnectionResult.SERVICE_MISSING)
        if (gmsStatus != ConnectionResult.SUCCESS) {
            _state.value = _state.value.copy(available = false)
            return
        }
        runCatching {
            val ctx = CastContext.getSharedInstance(context)
            castContext = ctx
            val cp = CastPlayer(ctx)
            cp.setSessionAvailabilityListener(object : SessionAvailabilityListener {
                override fun onCastSessionAvailable() {
                    val name = ctx.sessionManager.currentCastSession?.castDevice?.friendlyName ?: "Chromecast"
                    _state.value = _state.value.copy(available = true, connected = true, deviceName = name, lastError = "")
                    flightRecorder.log("cast", "CAST_SESSION_CONNECTED", "Bağlandı: $name")
                    onSessionConnected()
                }

                override fun onCastSessionUnavailable() {
                    val resume = lastKnownPositionMs
                    bridgeServer.stop()
                    _state.value = _state.value.copy(connected = false, deviceName = "", isPlaying = false)
                    flightRecorder.log("cast", "CAST_SESSION_ENDED", "Chromecast oturumu sonlandı; yerel oynatıcıya dönülüyor.")
                    onSessionDisconnected(resume)
                }
            })
            cp.addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    lastKnownPositionMs = cp.currentPosition.coerceAtLeast(0L)
                    _state.value = _state.value.copy(
                        isPlaying = isPlaying,
                        positionMs = lastKnownPositionMs,
                        durationMs = cp.duration.coerceAtLeast(0L)
                    )
                }
            })
            castPlayer = cp
            _state.value = _state.value.copy(available = true)
        }.onFailure { t ->
            _state.value = _state.value.copy(available = false, lastError = "Google Play Cast kullanılamıyor: ${t.message}")
        }
    }

    fun castMedia(request: PlaybackRequest, resolvedUrl: String, resolvedHeaders: Map<String, String>, positionMs: Long) {
        val cp = castPlayer ?: return
        if (!cp.isCastSessionAvailable) return

        runCatching {
            val (castUrl, mimeType) = when {
                request.localUri != null -> {
                    val mime = request.localMimeType.ifBlank {
                        context.contentResolver.getType(request.localUri) ?: MimeTypes.VIDEO_MP4
                    }
                    val bridged = bridgeServer.registerLocalFile(request.localUri, mime)
                    bridged to mime
                }
                needsLocalBridge(resolvedUrl, resolvedHeaders) -> {
                    val mime = CastBridgeServer.guessMimeType(resolvedUrl)
                    val bridged = bridgeServer.registerStream(resolvedUrl, resolvedHeaders, mime)
                    bridged to mime
                }
                else -> {
                    resolvedUrl to CastBridgeServer.guessMimeType(resolvedUrl)
                }
            }

            val metadata = MediaMetadata.Builder()
                .setTitle(request.title)
                .setSubtitle(request.subtitle)
                .apply {
                    if (request.logoUrl.startsWith("http")) {
                        setArtworkUri(request.logoUrl.toUri())
                    }
                }
                .build()

            val mediaItem = MediaItem.Builder()
                .setUri(castUrl)
                .setMimeType(mimeType)
                .setMediaMetadata(metadata)
                .build()

            cp.setMediaItem(mediaItem, if (request.isLive) 0L else positionMs)
            cp.prepare()
            cp.play()
            flightRecorder.log("cast", "CAST_MEDIA_LOADED", "TV'ye gönderildi (${mimeType})")
        }.onFailure { t ->
            val msg = "Chromecast aktarım hatası: ${t.message}"
            _state.value = _state.value.copy(lastError = msg)
            flightRecorder.log("cast", "CAST_LOAD_FAIL", msg, "ERROR")
        }
    }

    fun castLocalMedia(uri: Uri, title: String, mimeType: String): Boolean {
        if (castContext == null) initialize()
        val cp = castPlayer ?: return false
        if (!cp.isCastSessionAvailable) return false
        val normalizedMime = mimeType.ifBlank {
            context.contentResolver.getType(uri) ?: "video/mp4"
        }
        return runCatching {
            val bridged = bridgeServer.registerLocalFile(uri, normalizedMime)
            val metadata = MediaMetadata.Builder()
                .setTitle(title)
                .setSubtitle(
                    when {
                        normalizedMime.startsWith("image/") -> "KIZILKAN Fotoğraf"
                        normalizedMime.startsWith("audio/") -> "KIZILKAN Müzik"
                        else -> "KIZILKAN Yerel Video"
                    }
                )
                .build()
            val mediaItem = MediaItem.Builder()
                .setUri(bridged)
                .setMimeType(normalizedMime)
                .setMediaMetadata(metadata)
                .build()
            cp.setMediaItem(mediaItem)
            cp.prepare()
            cp.play()
            flightRecorder.log("cast", "CAST_LOCAL_LOADED", "Yerel medya Chromecast'e gönderildi ($normalizedMime): $title")
            true
        }.onFailure { t ->
            val msg = "Yerel medya aktarım hatası: ${t.message}"
            _state.value = _state.value.copy(lastError = msg)
            flightRecorder.log("cast", "CAST_LOCAL_FAIL", msg, "ERROR")
        }.getOrDefault(false)
    }

    fun castLocalPhoto(uri: Uri, title: String, mimeType: String = "image/jpeg"): Boolean =
        castLocalMedia(uri, title, mimeType.ifBlank { "image/jpeg" })

    fun play() { castPlayer?.play() }
    fun pause() { castPlayer?.pause() }
    fun seekBy(deltaMs: Long) {
        val cp = castPlayer ?: return
        cp.seekTo((cp.currentPosition + deltaMs).coerceAtLeast(0L))
    }

    fun stopCasting() {
        runCatching { castContext?.sessionManager?.endCurrentSession(true) }
        bridgeServer.stop()
    }

    fun release() {
        bridgeServer.stop()
        runCatching { castPlayer?.release() }
        castPlayer = null
    }

    private fun needsLocalBridge(url: String, headers: Map<String, String>): Boolean {
        val lower = url.lowercase()
        // Custom headers, Stalker cookies, HTTP cleartext streams, or raw .ts streams always benefit from our Keep-Alive bridge
        if (headers.any { !it.key.equals("User-Agent", true) }) return true
        if (lower.startsWith("http://")) return true
        if (lower.endsWith(".ts") || lower.contains("/live/")) return true
        return false
    }
}
