package com.example.service

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.example.MainActivity

/**
 * Coordinates opt-in background audio playback (H5b) between Media3PlayerController
 * and PlaybackService (MediaSessionService) without duplicating ExoPlayer instances.
 */
object BackgroundPlaybackBridge {
    @Volatile var activePlayer: ExoPlayer? = null
    @Volatile var backgroundPlaybackEnabled: Boolean = false

    fun startServiceIfEnabled(context: Context) {
        if (!backgroundPlaybackEnabled || activePlayer == null) return
        val appCtx = context.applicationContext
        runCatching {
            ContextCompat.startForegroundService(
                appCtx,
                Intent(appCtx, PlaybackService::class.java)
            )
        }
    }

    fun stopService(context: Context) {
        val appCtx = context.applicationContext
        runCatching {
            appCtx.stopService(Intent(appCtx, PlaybackService::class.java))
        }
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
    private var ownsPlayer: Boolean = false
    private var attachedPlayer: ExoPlayer? = null

    override fun onCreate() {
        super.onCreate()
        ensureSession()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureSession()
        return super.onStartCommand(intent, flags, startId)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        ensureSession()
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (!BackgroundPlaybackBridge.backgroundPlaybackEnabled || player == null || !player.playWhenReady) {
            stopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        val playerToRelease = if (ownsPlayer) attachedPlayer else null
        mediaSession?.release()
        mediaSession = null
        attachedPlayer = null
        ownsPlayer = false
        playerToRelease?.release()
        super.onDestroy()
    }

    private fun ensureSession() {
        val shared = BackgroundPlaybackBridge.activePlayer
        if (mediaSession != null && shared != null && attachedPlayer === shared) {
            return
        }
        if (mediaSession != null && shared != null && attachedPlayer !== shared) {
            val oldOwned = if (ownsPlayer) attachedPlayer else null
            mediaSession?.release()
            mediaSession = null
            oldOwned?.release()
        }
        if (mediaSession != null) return

        val player = if (shared != null) {
            ownsPlayer = false
            shared
        } else {
            ownsPlayer = true
            ExoPlayer.Builder(this).build()
        }
        attachedPlayer = player

        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val pendingIntent = PendingIntent.getActivity(this, 102, launchIntent, piFlags)

        mediaSession = MediaSession.Builder(this, player)
            .setId("kizilkan_playback_session")
            .setSessionActivity(pendingIntent)
            .build()
    }
}
