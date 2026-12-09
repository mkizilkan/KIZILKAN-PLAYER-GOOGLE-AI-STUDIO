package com.example.player.engine

import android.content.Context
import android.graphics.Color
import android.graphics.SurfaceTexture
import android.os.Build
import android.util.Log
import android.view.Surface
import android.view.TextureView
import android.widget.FrameLayout
import com.example.data.prefs.AspectRatioMode
import com.example.data.prefs.BufferProfile
import com.example.player.TrackOption
import dev.jdtech.mpv.MPVLib
import dev.jdtech.mpv.MPVLib.MpvEvent
import dev.jdtech.mpv.MPVLib.MpvFormat
import java.io.File
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

interface MpvCallbacks {
    fun onFirstFrame(latencyMs: Long)
    fun onPlaybackChanged(isPlaying: Boolean, isBuffering: Boolean)
    fun onProgress(positionMs: Long, durationMs: Long)
    fun onVideoInfo(width: Int, height: Int, codec: String)
    fun onTracks(audio: List<TrackOption>, subtitles: List<TrackOption>)
    fun onError(message: String)
    fun onEnded()
}

/**
 * Pure native Android TextureView wrapper for libmpv 1.0.0 multi-instance API.
 * Optimized for fast IPTV zap time:
 * - ytdl=no & load-scripts=no (eliminates subprocess stalls)
 * - Bounded demuxer-lavf-probesize (512KB) & analyzeduration (0.8s) for live streams
 * - cache-pause=no on live IPTV streams so frames render immediately
 * - Single audio ownership lock across instances
 */
@android.annotation.SuppressLint("ViewConstructor")
class KizilkanMpvSurfaceView(
    context: Context,
    private val callbacks: MpvCallbacks
) : FrameLayout(context), TextureView.SurfaceTextureListener, MPVLib.EventObserver {

    companion object {
        private const val TAG = "KizilkanMpv"
        private val NEXT_ID = AtomicLong(0)
        private val OWNER_LOCK = Any()
        private var activeOwner: WeakReference<KizilkanMpvSurfaceView>? = null

        init {
            runCatching { System.loadLibrary("c++_shared") }
        }

        fun isSupportedOnDevice(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
    }

    private val instanceId = NEXT_ID.incrementAndGet()
    private val textureView = TextureView(context)
    private var renderSurface: Surface? = null
    private var mpv: MPVLib? = null
    private var initialized = false
    private var surfaceReady = false
    private val destroyed = AtomicBoolean(false)

    private var pendingLoad: (() -> Unit)? = null
    private var loadStartedAtMs = 0L
    private var firstFrameEmitted = false
    private var lastPosSec = 0.0
    private var lastDurSec = 0.0
    private var lastProgressEmit = 0L
    private var videoWidth = 0
    private var videoHeight = 0
    private var videoCodec = ""

    init {
        setBackgroundColor(Color.BLACK)
        textureView.isOpaque = true
        textureView.surfaceTextureListener = this
        addView(textureView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        initializeMpv()
    }

    private fun initializeMpv() {
        if (initialized || destroyed.get()) return
        if (!isSupportedOnDevice()) {
            callbacks.onError("LibMPV Android 8.0 (API 26) ve üzerini gerektirir.")
            return
        }
        try {
            val configDir = File(context.filesDir, "kizilkan-mpv").apply { mkdirs() }
            val cacheDir = File(context.cacheDir, "kizilkan-mpv").apply { mkdirs() }

            val player = MPVLib.create(context) ?: throw IllegalStateException("MPVLib.create null")
            mpv = player
            player.setOptionString("config", "no")
            player.setOptionString("config-dir", configDir.absolutePath)
            player.setOptionString("gpu-shader-cache-dir", cacheDir.absolutePath)
            player.setOptionString("icc-cache-dir", cacheDir.absolutePath)
            player.setOptionString("ytdl", "no")
            player.setOptionString("load-scripts", "no")
            player.setOptionString("profile", "fast")
            player.setOptionString("vo", "gpu")
            player.setOptionString("gpu-context", "android")
            player.setOptionString("opengl-es", "yes")
            player.setOptionString("hwdec", "mediacodec,mediacodec-copy")
            player.setOptionString("hwdec-codecs", "all")
            player.setOptionString("hwdec-software-fallback", "1")
            player.setOptionString("ao", "audiotrack,opensles")
            player.setOptionString("audio-set-media-role", "yes")
            player.setOptionString("demuxer-max-bytes", (48L * 1024L * 1024L).toString())
            player.setOptionString("demuxer-max-back-bytes", (24L * 1024L * 1024L).toString())
            player.setOptionString("cache", "yes")
            player.setOptionString("cache-pause", "no")
            player.setOptionString("network-timeout", "12")
            player.setOptionString("force-window", "no")
            player.setOptionString("idle", "yes")

            player.init()
            player.addObserver(this)
            player.observeProperty("time-pos", MpvFormat.MPV_FORMAT_DOUBLE)
            player.observeProperty("duration/full", MpvFormat.MPV_FORMAT_DOUBLE)
            player.observeProperty("pause", MpvFormat.MPV_FORMAT_FLAG)
            player.observeProperty("paused-for-cache", MpvFormat.MPV_FORMAT_FLAG)
            player.observeProperty("video-params/w", MpvFormat.MPV_FORMAT_INT64)
            player.observeProperty("video-params/h", MpvFormat.MPV_FORMAT_INT64)
            player.observeProperty("video-codec", MpvFormat.MPV_FORMAT_STRING)
            initialized = true
        } catch (t: Throwable) {
            Log.e(TAG, "MPV init failed", t)
            callbacks.onError("MPV başlatılamadı: ${t.message ?: t.javaClass.simpleName}")
        }
    }

    override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
        surfaceReady = true
        renderSurface?.release()
        val surface = Surface(st)
        renderSurface = surface
        if (!initialized) initializeMpv()
        if (initialized) {
            runCatching {
                mpv?.attachSurface(surface)
                mpv?.setOptionString("force-window", "yes")
                mpv?.setPropertyString("vo", "gpu")
                mpv?.setPropertyString("android-surface-size", "${width}x$height")
                pendingLoad?.let { action ->
                    pendingLoad = null
                    action()
                }
            }.onFailure { callbacks.onError("MPV yüzey hatası: ${it.message}") }
        }
    }

    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) {
        if (initialized) {
            runCatching { mpv?.setPropertyString("android-surface-size", "${width}x$height") }
        }
    }

    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
        surfaceReady = false
        runCatching {
            if (initialized) {
                mpv?.setPropertyString("vo", "null")
                mpv?.setPropertyString("force-window", "no")
                mpv?.detachSurface()
            }
        }
        renderSurface?.release()
        renderSurface = null
        return true
    }

    override fun onSurfaceTextureUpdated(st: SurfaceTexture) {
        if (!firstFrameEmitted && loadStartedAtMs > 0L) {
            firstFrameEmitted = true
            val latency = (System.currentTimeMillis() - loadStartedAtMs).coerceAtLeast(0L)
            post { callbacks.onFirstFrame(latency) }
        }
    }

    fun loadSource(
        url: String,
        headers: Map<String, String>,
        isLive: Boolean,
        bufferProfile: BufferProfile,
        softwareDecode: Boolean = false,
        resumeSec: Double = 0.0,
        fineBufferDelaySec: Double? = null
    ) {
        if (!surfaceReady) {
            pendingLoad = { loadSource(url, headers, isLive, bufferProfile, softwareDecode, resumeSec, fineBufferDelaySec) }
            return
        }
        if (!initialized || destroyed.get()) return

        synchronized(OWNER_LOCK) {
            val prev = activeOwner?.get()
            if (prev != null && prev !== this) prev.revokeAudio()
            activeOwner = WeakReference(this)
        }

        firstFrameEmitted = false
        loadStartedAtMs = System.currentTimeMillis()
        lastPosSec = 0.0
        lastDurSec = 0.0

        runCatching {
            val p = mpv ?: return
            p.setPropertyString("hwdec", if (softwareDecode) "no" else "mediacodec,mediacodec-copy")
            // Fast IPTV live startup vs buffered VOD tuning
            p.setPropertyString("cache-pause", if (isLive) "no" else "yes")
            if (isLive) {
                p.setOptionString("demuxer-lavf-probesize", "524288")
                p.setOptionString("demuxer-lavf-analyzeduration", "0.8")
            } else {
                p.setOptionString("demuxer-lavf-probesize", "2097152")
                p.setOptionString("demuxer-lavf-analyzeduration", "2.0")
            }
            val resolvedBuf = com.example.data.prefs.BufferTuning.resolve(bufferProfile, fineBufferDelaySec)
            p.setPropertyDouble("demuxer-readahead-secs", resolvedBuf.mpvReadaheadSec)

            val ua = headers.entries.firstOrNull { it.key.equals("User-Agent", true) }?.value
            val ref = headers.entries.firstOrNull { it.key.equals("Referer", true) }?.value
            if (!ua.isNullOrBlank()) p.setPropertyString("user-agent", ua)
            if (!ref.isNullOrBlank()) p.setPropertyString("referrer", ref)
            val other = headers.entries
                .filterNot { it.key.equals("User-Agent", true) || it.key.equals("Referer", true) }
                .joinToString(",") { "${it.key}: ${it.value}" }
            p.setPropertyString("http-header-fields", other)

            p.setPropertyDouble("volume", 100.0)
            p.command(arrayOf("loadfile", url, "replace"))
            p.setPropertyBoolean("pause", false)
            if (resumeSec > 1.0 && !isLive) {
                postDelayed({ runCatching { mpv?.command(arrayOf("seek", resumeSec.toString(), "absolute")) } }, 500)
            }
        }.onFailure {
            callbacks.onError("MPV yükleme hatası: ${it.message}")
        }
    }

    private fun revokeAudio() {
        if (destroyed.get() || !initialized) return
        runCatching {
            mpv?.setPropertyDouble("volume", 0.0)
            mpv?.command(arrayOf("stop"))
        }
    }

    fun play() { runCatching { mpv?.setPropertyBoolean("pause", false) } }
    fun pause() { runCatching { mpv?.setPropertyBoolean("pause", true) } }
    fun stopPlayback() { runCatching { mpv?.command(arrayOf("stop")) } }
    fun seekToMs(ms: Long) { runCatching { mpv?.command(arrayOf("seek", (ms / 1000.0).toString(), "absolute")) } }
    fun seekByMs(deltaMs: Long) { runCatching { mpv?.command(arrayOf("seek", (deltaMs / 1000.0).toString(), "relative")) } }
    fun setSpeed(speed: Float) { runCatching { mpv?.setPropertyDouble("speed", speed.toDouble()) } }
    fun setAudioDelayMs(ms: Int) { runCatching { mpv?.setPropertyDouble("audio-delay", ms / 1000.0) } }
    fun setAudioTrack(trackId: Int) { runCatching { mpv?.setPropertyInt("aid", trackId) } }
    fun setSubtitleTrack(trackId: Int) {
        runCatching {
            if (trackId <= 0) mpv?.setPropertyString("sid", "no")
            else mpv?.setPropertyInt("sid", trackId)
        }
    }

    fun addExternalSubtitle(filePath: String) {
        runCatching {
            mpv?.command(arrayOf("sub-add", filePath, "select"))
            refreshTracks()
        }
    }

    fun setSubtitleScale(scale: Double) {
        runCatching { mpv?.setPropertyDouble("sub-scale", scale.coerceIn(0.5, 2.5)) }
    }

    fun startStreamRecord(outputPath: String): Boolean {
        if (!initialized || destroyed.get()) return false
        return runCatching {
            mpv?.setPropertyString("stream-record", outputPath)
            true
        }.getOrDefault(false)
    }

    fun stopStreamRecord() {
        runCatching { mpv?.setPropertyString("stream-record", "") }
    }

    fun setAspectMode(mode: AspectRatioMode) {
        runCatching {
            when (mode) {
                AspectRatioMode.FIT -> {
                    mpv?.setPropertyDouble("panscan", 0.0)
                    mpv?.setPropertyString("video-aspect-override", "-1")
                }
                AspectRatioMode.FILL -> {
                    mpv?.setPropertyDouble("panscan", 0.0)
                    mpv?.setPropertyString("video-aspect-override", "16:9")
                }
                AspectRatioMode.ZOOM -> {
                    mpv?.setPropertyString("video-aspect-override", "-1")
                    mpv?.setPropertyDouble("panscan", 1.0)
                }
            }
        }
    }

    fun refreshTracks() {
        val p = mpv ?: return
        runCatching {
            val count = p.getPropertyInt("track-list/count") ?: 0
            val audio = mutableListOf<TrackOption>()
            val subs = mutableListOf<TrackOption>()
            for (i in 0 until count) {
                val type = p.getPropertyString("track-list/$i/type").orEmpty()
                val id = p.getPropertyInt("track-list/$i/id") ?: continue
                val lang = p.getPropertyString("track-list/$i/lang").orEmpty()
                val title = p.getPropertyString("track-list/$i/title").orEmpty()
                val codec = p.getPropertyString("track-list/$i/codec").orEmpty()
                val selected = p.getPropertyBoolean("track-list/$i/selected") ?: false
                val label = buildString {
                    append(title.ifBlank { lang.uppercase().ifBlank { "İz #$id" } })
                    if (codec.isNotBlank()) append(" ($codec)")
                }
                if (type == "audio") {
                    audio.add(TrackOption("mpv_a_$id", label, lang, selected, mpvTrackId = id))
                } else if (type == "sub") {
                    subs.add(TrackOption("mpv_s_$id", label, lang, selected, mpvTrackId = id))
                }
            }
            post { callbacks.onTracks(audio, subs) }
        }
    }

    override fun eventProperty(property: String) = Unit

    override fun eventProperty(property: String, value: Long) {
        when (property) {
            "video-params/w" -> {
                videoWidth = value.toInt()
                post { callbacks.onVideoInfo(videoWidth, videoHeight, videoCodec) }
            }
            "video-params/h" -> {
                videoHeight = value.toInt()
                post { callbacks.onVideoInfo(videoWidth, videoHeight, videoCodec) }
            }
        }
    }

    override fun eventProperty(property: String, value: Double) {
        when (property) {
            "time-pos" -> lastPosSec = value
            "duration/full" -> lastDurSec = value
        }
        val now = System.currentTimeMillis()
        if (now - lastProgressEmit >= 800L) {
            lastProgressEmit = now
            post { callbacks.onProgress((lastPosSec * 1000).toLong(), (lastDurSec * 1000).toLong()) }
        }
    }

    override fun eventProperty(property: String, value: Boolean) {
        when (property) {
            "pause" -> post { callbacks.onPlaybackChanged(!value, false) }
            "paused-for-cache" -> post { callbacks.onPlaybackChanged(!value, value) }
        }
    }

    override fun eventProperty(property: String, value: String) {
        if (property == "video-codec") {
            videoCodec = value
            post { callbacks.onVideoInfo(videoWidth, videoHeight, videoCodec) }
        }
    }

    override fun event(eventId: Int) {
        when (eventId) {
            MpvEvent.MPV_EVENT_FILE_LOADED, MpvEvent.MPV_EVENT_PLAYBACK_RESTART -> {
                refreshTracks()
                post { callbacks.onPlaybackChanged(isPlaying = true, isBuffering = false) }
            }
            MpvEvent.MPV_EVENT_END_FILE -> {
                post { callbacks.onEnded() }
            }
        }
    }

    fun destroyPlayer() {
        if (!destroyed.compareAndSet(false, true)) return
        pendingLoad = null
        synchronized(OWNER_LOCK) {
            if (activeOwner?.get() === this) activeOwner = null
        }
        runCatching {
            if (initialized) {
                mpv?.removeObserver(this)
                mpv?.command(arrayOf("stop"))
                mpv?.detachSurface()
                mpv?.destroy()
            }
        }
        mpv = null
        initialized = false
        renderSurface?.release()
        renderSurface = null
    }
}
