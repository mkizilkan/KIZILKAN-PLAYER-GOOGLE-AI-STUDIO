package com.example.service

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.example.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Coordinates opt-in background audio playback (H5b) between Media3PlayerController
 * and PlaybackService (MediaSessionService).
 * Media3PlayerController remains the SOLE owner of ExoPlayer (single-connection rule);
 * PlaybackService never creates or releases an ExoPlayer instance.
 */
object BackgroundPlaybackBridge {
    @Volatile var activePlayer: ExoPlayer? = null
    @Volatile var backgroundPlaybackEnabled: Boolean = false

    private val _serviceWanted = MutableStateFlow(false)
    val serviceWanted: StateFlow<Boolean> = _serviceWanted.asStateFlow()

    fun startServiceIfEnabled(context: Context) {
        if (!backgroundPlaybackEnabled || activePlayer == null) return
        val wasWanted = _serviceWanted.value
        _serviceWanted.value = true
        if (!wasWanted) {
            val appCtx = context.applicationContext
            runCatching {
                ContextCompat.startForegroundService(
                    appCtx,
                    Intent(appCtx, PlaybackService::class.java)
                )
            }
        }
    }

    fun stopService(@Suppress("UNUSED_PARAMETER") context: Context? = null) {
        // Never call external stopService(); PlaybackService observes serviceWanted and stops itself safely.
        _serviceWanted.value = false
    }
}

/**
 * Media3 MediaSessionService (H5b) providing system media notification controls
 * (play/pause/stop) and background audio playback when the user enables
 * "Arka planda oynatmaya devam et" in Settings.
 */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null
    private var attachedPlayer: ExoPlayer? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var watchJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        ensureSession()
        watchJob = serviceScope.launch {
            BackgroundPlaybackBridge.serviceWanted.collect { wanted ->
                if (!wanted) {
                    stopSelf()
                } else {
                    ensureSession()
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureSession()
        if (!BackgroundPlaybackBridge.serviceWanted.value || mediaSession == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        return super.onStartCommand(intent, flags, startId)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        ensureSession()
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (!BackgroundPlaybackBridge.backgroundPlaybackEnabled || player == null || !player.playWhenReady) {
            BackgroundPlaybackBridge.stopService(this)
            stopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        watchJob?.cancel()
        serviceScope.cancel()
        // Never release attachedPlayer — Media3PlayerController owns it exclusively.
        mediaSession?.release()
        mediaSession = null
        attachedPlayer = null
        super.onDestroy()
    }

    private fun ensureSession() {
        val shared = BackgroundPlaybackBridge.activePlayer
        if (shared == null) {
            mediaSession?.release()
            mediaSession = null
            attachedPlayer = null
            return
        }
        if (mediaSession != null && attachedPlayer === shared) {
            return
        }
        mediaSession?.release()
        mediaSession = null
        attachedPlayer = shared

        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val pendingIntent = PendingIntent.getActivity(this, 102, launchIntent, piFlags)

        mediaSession = MediaSession.Builder(this, shared)
            .setId("kizilkan_playback_session")
            .setSessionActivity(pendingIntent)
            .build()
    }
}
