package com.example.data.scan

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.SurfaceTexture
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Surface
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

data class FrameProbeResult(
    val hasFrame: Boolean,
    val reason: String,
    val elapsedMs: Long
)

/**
 * Real Media3 ExoPlayer first-frame liveness verifier on a detached SurfaceTexture.
 * Catalogue readiness is never frame evidence; only onRenderedFirstFrame() counts as verified.
 * Serialized with a single-flight Mutex so decoder instances never collide on device hardware.
 */
@OptIn(UnstableApi::class)
object FrameProbe {
    private val singleFlightMutex = Mutex()
    private val mainHandler = Handler(Looper.getMainLooper())

    /** Optional test override so JVM/Robolectric tests can verify FrameProbe wiring deterministically. */
    @Volatile
    var probeOverride: (suspend (url: String, headers: Map<String, String>, timeoutMs: Int) -> FrameProbeResult)? = null

    private fun extractHttpErrorCode(error: Throwable): Int? =
        generateSequence(error) { it.cause }
            .take(16)
            .filterIsInstance<HttpDataSource.InvalidResponseCodeException>()
            .firstOrNull()?.responseCode

    suspend fun probe(
        context: Context,
        url: String,
        headers: Map<String, String> = emptyMap(),
        timeoutMs: Int = 8_000
    ): FrameProbeResult = singleFlightMutex.withLock {
        val cleanUrl = url.trim()
        if (!cleanUrl.startsWith("http://", true) && !cleanUrl.startsWith("https://", true)) {
            return@withLock FrameProbeResult(false, "INVALID_SCHEME", 0L)
        }
        probeOverride?.let { return@withLock it(cleanUrl, headers, timeoutMs) }

        withContext(Dispatchers.IO) {
            val started = SystemClock.elapsedRealtime()
            val finished = AtomicBoolean(false)
            val latch = CountDownLatch(1)
            var result = FrameProbeResult(false, "NO_FRAME", 0L)
            var player: ExoPlayer? = null
            var texture: SurfaceTexture? = null
            var surface: Surface? = null
            val token = Any()

            fun finish(hasFrame: Boolean, reason: String) {
                if (!finished.compareAndSet(false, true)) return
                mainHandler.removeCallbacksAndMessages(token)
                runCatching { player?.stop(); player?.release() }
                player = null
                runCatching { surface?.release() }
                runCatching { texture?.release() }
                surface = null
                texture = null
                result = FrameProbeResult(hasFrame, reason, (SystemClock.elapsedRealtime() - started).coerceAtLeast(0L))
                latch.countDown()
            }

            val safeTimeout = timeoutMs.coerceIn(2_500, 20_000)
            mainHandler.postAtTime({
                try {
                    val filteredHeaders = linkedMapOf<String, String>()
                    headers.forEach { (k, v) ->
                        if (!k.equals("Proxy-Authorization", ignoreCase = true) && v.isNotBlank()) {
                            filteredHeaders[k] = v
                        }
                    }
                    val httpFactory = DefaultHttpDataSource.Factory()
                        .setConnectTimeoutMs(safeTimeout)
                        .setReadTimeoutMs(safeTimeout)
                        .setAllowCrossProtocolRedirects(true)
                        .setDefaultRequestProperties(filteredHeaders)

                    val loadPolicy = object : DefaultLoadErrorHandlingPolicy() {
                        override fun getRetryDelayMsFor(info: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
                            val code = extractHttpErrorCode(info.exception)
                            return if (code in setOf(401, 403, 429)) C.TIME_UNSET else super.getRetryDelayMsFor(info)
                        }
                    }
                    val mediaSourceFactory = DefaultMediaSourceFactory(DefaultDataSource.Factory(context.applicationContext, httpFactory))
                        .setLoadErrorHandlingPolicy(loadPolicy)

                    val exo = ExoPlayer.Builder(context.applicationContext)
                        .setMediaSourceFactory(mediaSourceFactory)
                        .build()
                    player = exo

                    @SuppressLint("Recycle")
                    val st = (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        SurfaceTexture(false)
                    } else {
                        SurfaceTexture(0)
                    }).apply { setDefaultBufferSize(640, 360) }
                    val surf = Surface(st)
                    texture = st
                    surface = surf

                    exo.setVideoSurface(surf)
                    exo.volume = 0f
                    exo.addListener(object : Player.Listener {
                        override fun onRenderedFirstFrame() {
                            finish(true, "OK")
                        }

                        override fun onPlayerError(error: PlaybackException) {
                            val code = extractHttpErrorCode(error)
                            val reason = when (code) {
                                429 -> "RATE_LIMIT"
                                401, 403 -> "HTTP_$code"
                                null -> "DECODER_${error.errorCode}"
                                else -> "HTTP_$code"
                            }
                            finish(false, reason)
                        }
                    })
                    exo.setMediaItem(MediaItem.fromUri(cleanUrl))
                    exo.prepare()
                    exo.play()

                    mainHandler.postAtTime(
                        { finish(false, "NO_FRAME") },
                        token,
                        SystemClock.uptimeMillis() + safeTimeout
                    )
                } catch (_: Throwable) {
                    finish(false, "DECODER_SETUP")
                }
            }, token, SystemClock.uptimeMillis())

            latch.await((safeTimeout + 2_000).toLong(), TimeUnit.MILLISECONDS)
            if (!finished.get()) {
                mainHandler.post { finish(false, "TIMEOUT") }
                latch.await(1_000L, TimeUnit.MILLISECONDS)
            }
            result
        }
    }
}
