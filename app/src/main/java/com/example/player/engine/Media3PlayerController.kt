package com.example.player.engine

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.example.data.net.HttpClients
import com.example.data.prefs.BufferProfile
import com.example.data.prefs.BufferTuning
import com.example.data.prefs.ResolvedBufferConfig
import com.example.player.TrackOption
import com.example.service.BackgroundPlaybackBridge

interface Media3Callbacks {
    fun onFirstFrame(latencyMs: Long)
    fun onPlaybackChanged(isPlaying: Boolean, isBuffering: Boolean)
    fun onVideoSizeChanged(width: Int, height: Int, codec: String)
    fun onTracksUpdated(audio: List<TrackOption>, subtitles: List<TrackOption>, unsupportedAudioDetected: Boolean)
    fun onError(codeName: String, message: String)
    fun onEnded()
}

@OptIn(UnstableApi::class)
class Media3PlayerController(
    private val context: Context,
    private val callbacks: Media3Callbacks
) {
    private var exoPlayer: ExoPlayer? = null
    private var currentBufferConfig: ResolvedBufferConfig = BufferTuning.resolve(BufferProfile.FAST, null)
    private var loadStartedAtMs: Long = 0L
    private var firstFrameReported = false

    fun getOrCreatePlayer(
        profile: BufferProfile = BufferProfile.FAST,
        fineDelaySec: Double? = null
    ): ExoPlayer {
        val resolved = BufferTuning.resolve(profile, fineDelaySec)
        if (exoPlayer != null && resolved == currentBufferConfig) return exoPlayer!!
        release()
        currentBufferConfig = resolved

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                resolved.minBufferMs,
                resolved.maxBufferMs,
                resolved.playbackMs,
                resolved.rebufferMs
            )
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        val renderersFactory = DefaultRenderersFactory(context)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
            .setEnableDecoderFallback(true)
            .forceEnableMediaCodecAsynchronousQueueing()

        val player = ExoPlayer.Builder(context, renderersFactory)
            .setLoadControl(loadControl)
            .build()

        player.playWhenReady = true
        player.addListener(object : Player.Listener {
            override fun onRenderedFirstFrame() {
                if (!firstFrameReported) {
                    firstFrameReported = true
                    val latency = (System.currentTimeMillis() - loadStartedAtMs).coerceAtLeast(0L)
                    callbacks.onFirstFrame(latency)
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                val buffering = playbackState == Player.STATE_BUFFERING
                callbacks.onPlaybackChanged(player.isPlaying, buffering)
                if (playbackState == Player.STATE_ENDED) {
                    callbacks.onEnded()
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                val buffering = player.playbackState == Player.STATE_BUFFERING
                callbacks.onPlaybackChanged(isPlaying, buffering)
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                val codec = player.videoFormat?.sampleMimeType.orEmpty()
                callbacks.onVideoSizeChanged(videoSize.width, videoSize.height, codec)
            }

            override fun onTracksChanged(tracks: Tracks) {
                val audioList = mutableListOf<TrackOption>()
                val subList = mutableListOf<TrackOption>()
                var hasAnyAudioTrack = false
                var hasSupportedAudioTrack = false

                tracks.groups.forEachIndexed { gIdx, group ->
                    when (group.type) {
                        C.TRACK_TYPE_AUDIO -> {
                            hasAnyAudioTrack = true
                            if (group.isSupported) hasSupportedAudioTrack = true
                            for (tIdx in 0 until group.length) {
                                val fmt = group.getTrackFormat(tIdx)
                                val lang = fmt.language.orEmpty()
                                val label = buildString {
                                    append(fmt.label ?: lang.uppercase().ifBlank { "Ses ${audioList.size + 1}" })
                                    fmt.sampleMimeType?.substringAfter("/")?.let { append(" ($it)") }
                                }
                                audioList.add(
                                    TrackOption(
                                        id = "a_${gIdx}_$tIdx",
                                        label = label,
                                        language = lang,
                                        selected = group.isTrackSelected(tIdx),
                                        groupIndex = gIdx,
                                        trackIndex = tIdx
                                    )
                                )
                            }
                        }
                        C.TRACK_TYPE_TEXT -> {
                            for (tIdx in 0 until group.length) {
                                val fmt = group.getTrackFormat(tIdx)
                                val lang = fmt.language.orEmpty()
                                val label = fmt.label ?: lang.uppercase().ifBlank { "Altyazı ${subList.size + 1}" }
                                subList.add(
                                    TrackOption(
                                        id = "s_${gIdx}_$tIdx",
                                        label = label,
                                        language = lang,
                                        selected = group.isTrackSelected(tIdx),
                                        groupIndex = gIdx,
                                        trackIndex = tIdx
                                    )
                                )
                            }
                        }
                    }
                }
                val unsupportedAudio = hasAnyAudioTrack && !hasSupportedAudioTrack
                callbacks.onTracksUpdated(audioList, subList, unsupportedAudio)
            }

            override fun onPlayerError(error: PlaybackException) {
                callbacks.onError(error.errorCodeName, error.localizedMessage ?: "Oynatma hatası")
            }
        })

        exoPlayer = player
        BackgroundPlaybackBridge.activePlayer = player
        return player
    }

    fun load(
        url: String,
        headers: Map<String, String>,
        profile: BufferProfile,
        resumePositionMs: Long = 0L,
        localUri: Uri? = null,
        externalSubtitleUri: Uri? = null,
        mediaTitle: String = "",
        fineBufferDelaySec: Double? = null
    ) {
        val player = getOrCreatePlayer(profile, fineBufferDelaySec)
        // Single upstream connection guarantee: stop prior media immediately
        player.stop()
        player.clearMediaItems()

        firstFrameReported = false
        loadStartedAtMs = System.currentTimeMillis()

        val httpFactory = OkHttpDataSource.Factory(HttpClients.mediaClient).apply {
            setUserAgent(headers["User-Agent"] ?: HttpClients.DEFAULT_UA)
            if (headers.isNotEmpty()) {
                setDefaultRequestProperties(headers)
            }
        }
        val dataSourceFactory = DefaultDataSource.Factory(context, httpFactory)
        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)

        val uri = localUri ?: url.toUri()
        val itemBuilder = MediaItem.Builder().setUri(uri)
        if (mediaTitle.isNotBlank()) {
            itemBuilder.setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(mediaTitle)
                    .setDisplayTitle(mediaTitle)
                    .build()
            )
        }
        if (externalSubtitleUri != null) {
            val mime = guessSubtitleMimeType(externalSubtitleUri.toString())
            val subConfig = MediaItem.SubtitleConfiguration.Builder(externalSubtitleUri)
                .setMimeType(mime)
                .setLanguage("tr")
                .setLabel("Harici Altyazı")
                .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                .build()
            itemBuilder.setSubtitleConfigurations(listOf(subConfig))
        }
        val mediaItem = itemBuilder.build()
        val mediaSource = mediaSourceFactory.createMediaSource(mediaItem)

        player.setMediaSource(mediaSource)
        if (resumePositionMs > 0L) {
            player.seekTo(resumePositionMs)
        }
        player.playWhenReady = true
        player.prepare()
    }

    private fun guessSubtitleMimeType(uriStr: String): String {
        val lower = uriStr.lowercase()
        return when {
            lower.endsWith(".vtt") || lower.contains("vtt") -> androidx.media3.common.MimeTypes.TEXT_VTT
            lower.endsWith(".ass") || lower.endsWith(".ssa") -> androidx.media3.common.MimeTypes.TEXT_SSA
            else -> androidx.media3.common.MimeTypes.APPLICATION_SUBRIP
        }
    }

    fun selectTrack(option: TrackOption, isSubtitle: Boolean) {
        val player = exoPlayer ?: return
        val groups = player.currentTracks.groups
        val group = groups.getOrNull(option.groupIndex) ?: return
        val builder = player.trackSelectionParameters.buildUpon()
        if (isSubtitle && option.trackIndex < 0) {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
        } else {
            if (isSubtitle) builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            builder.setOverrideForType(
                TrackSelectionOverride(group.mediaTrackGroup, listOf(option.trackIndex))
            )
        }
        player.trackSelectionParameters = builder.build()
    }

    fun disableSubtitles() {
        val player = exoPlayer ?: return
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            .build()
    }

    fun play() { exoPlayer?.play() }
    fun pause() { exoPlayer?.pause() }
    fun seekTo(ms: Long) { exoPlayer?.seekTo(ms.coerceAtLeast(0L)) }
    fun seekBy(deltaMs: Long) {
        val p = exoPlayer ?: return
        p.seekTo((p.currentPosition + deltaMs).coerceAtLeast(0L))
    }
    fun setSpeed(speed: Float) { exoPlayer?.playbackParameters = PlaybackParameters(speed) }
    fun setVolume(volume: Float) { exoPlayer?.volume = volume.coerceIn(0f, 1f) }
    fun currentPositionMs(): Long = exoPlayer?.currentPosition?.coerceAtLeast(0L) ?: 0L
    fun durationMs(): Long = exoPlayer?.duration?.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L

    /**
     * Strict single-upstream release before engine failover, Timeshift handoff, or Cast start.
     */
    fun hardStop() {
        exoPlayer?.let {
            it.playWhenReady = false
            it.pause()
            it.stop()
            it.clearMediaItems()
        }
    }

    fun release() {
        hardStop()
        if (BackgroundPlaybackBridge.activePlayer === exoPlayer) {
            BackgroundPlaybackBridge.activePlayer = null
        }
        exoPlayer?.release()
        exoPlayer = null
    }
}
