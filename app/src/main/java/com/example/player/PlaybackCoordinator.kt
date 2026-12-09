package com.example.player

import android.content.Context
import com.example.data.db.AppDatabase
import com.example.data.db.EngineMemoEntity
import com.example.data.diagnostics.FlightRecorder
import com.example.data.iptv.StalkerClient
import com.example.data.net.HttpClients
import com.example.data.prefs.AspectRatioMode
import com.example.data.prefs.BufferProfile
import com.example.data.prefs.PreferredEngine
import com.example.data.prefs.TimeshiftMode
import com.example.player.cast.CastController
import com.example.player.engine.KizilkanMpvSurfaceView
import com.example.player.engine.Media3Callbacks
import com.example.player.engine.Media3PlayerController
import com.example.player.engine.MpvCallbacks
import com.example.player.timeshift.LiveTimeshiftManager
import com.example.service.BackgroundPlaybackBridge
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

/**
 * Central Playback Coordinator enforcing:
 * 1. Single upstream IPTV connection rule across Media3, MPV, Timeshift, and Cast.
 * 2. Fast start via parallel memo lookup + URL resolution.
 * 3. First-frame watchdog (4s live / 6s VOD) & silent AC3/DTS detection -> automatic Media3 -> MPV -> Backup DNS failover.
 * 4. 3.5s rescue banner so user is never trapped on a black screen.
 */
class PlaybackCoordinator(
    private val context: Context,
    private val db: AppDatabase,
    private val flightRecorder: FlightRecorder
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _uiState = MutableStateFlow(PlaybackUiState())
    val uiState: StateFlow<PlaybackUiState> = _uiState.asStateFlow()

    val timeshiftManager = LiveTimeshiftManager(context)
    val streamRecorder = LiveStreamRecorder(context, flightRecorder)

    private var currentBufferProfile: BufferProfile = BufferProfile.FAST
    private var currentFineBufferDelaySec: Double? = null
    private var currentPreferredEngine: PreferredEngine = PreferredEngine.AUTO
    private var currentTimeshiftMode: TimeshiftMode = TimeshiftMode.ON_PAUSE

    private var activeMpvView: KizilkanMpvSurfaceView? = null
    private var watchdogJob: Job? = null
    private var rescueJob: Job? = null
    private var progressJob: Job? = null
    private var loadGeneration: Long = 0L

    private var candidateHosts: List<String> = emptyList()
    private var currentHostIdx: Int = 0
    private var triedMpvForCurrentHost: Boolean = false
    private var triedSoftwareForCurrentHost: Boolean = false

    val media3Controller = Media3PlayerController(
        context = context,
        callbacks = object : Media3Callbacks {
            override fun onFirstFrame(latencyMs: Long) {
                val req = _uiState.value.request ?: return
                watchdogJob?.cancel()
                rescueJob?.cancel()
                _uiState.update {
                    it.copy(
                        hasFirstFrame = true,
                        firstFrameLatencyMs = latencyMs,
                        isBuffering = false,
                        rescueVisible = false,
                        errorMessage = "",
                        statusBanner = ""
                    )
                }
                rememberEngine(req, ActiveEngine.MEDIA3)
                flightRecorder.log("player", "FIRST_FRAME_MEDIA3", "İlk kare: ${latencyMs} ms", details = mapOf("item" to req.itemId))
            }

            override fun onPlaybackChanged(isPlaying: Boolean, isBuffering: Boolean) {
                _uiState.update { it.copy(isPlaying = isPlaying, isBuffering = isBuffering) }
                if (isPlaying && BackgroundPlaybackBridge.backgroundPlaybackEnabled) {
                    BackgroundPlaybackBridge.startServiceIfEnabled(context)
                }
            }

            override fun onVideoSizeChanged(width: Int, height: Int, codec: String) {
                _uiState.update { it.copy(videoWidth = width, videoHeight = height, videoCodec = codec) }
            }

            override fun onTracksUpdated(
                audio: List<TrackOption>,
                subtitles: List<TrackOption>,
                unsupportedAudioDetected: Boolean
            ) {
                _uiState.update { it.copy(audioTracks = audio, subtitleTracks = subtitles) }
                if (unsupportedAudioDetected && currentPreferredEngine == PreferredEngine.AUTO && !triedMpvForCurrentHost && KizilkanMpvSurfaceView.isSupportedOnDevice()) {
                    flightRecorder.log("player", "UNSUPPORTED_AUDIO_AUTO_MPV", "AC3/DTS/desteklenmeyen ses algılandı -> LibMPV devralıyor")
                    switchToEngine(ActiveEngine.MPV, softwareDecode = false, banner = "Ses uyumluluğu için LibMPV açılıyor…")
                }
            }

            override fun onError(codeName: String, message: String) {
                flightRecorder.log("player", "MEDIA3_ERROR", "$codeName: $message", "WARN")
                handleEngineFailure("Media3 ($codeName): $message")
            }

            override fun onEnded() {
                _uiState.update { it.copy(isPlaying = false, isBuffering = false) }
            }
        }
    )

    val castController: CastController = CastController(
        context = context,
        flightRecorder = flightRecorder,
        onSessionConnected = {
            val st = _uiState.value
            val req = st.request ?: return@CastController
            // Enforce single upstream connection before handing off to Chromecast
            val pos = currentPositionMs()
            stopAllLocalEngines()
            _uiState.update {
                it.copy(
                    engine = ActiveEngine.CAST,
                    isCasting = true,
                    castDeviceName = castController.state.value.deviceName,
                    statusBanner = "Chromecast'e aktarılıyor…"
                )
            }
            castController.castMedia(req, st.resolvedUrl.ifBlank { req.streamUrl }, st.resolvedHeaders, pos)
        },
        onSessionDisconnected = { resumeMs ->
            val st = _uiState.value
            val req = st.request
            _uiState.update { it.copy(isCasting = false, castDeviceName = "") }
            if (req != null) {
                play(
                    request = req.copy(resumePositionMs = if (req.isLive) 0L else resumeMs),
                    bufferProfile = currentBufferProfile,
                    preferredEngine = currentPreferredEngine,
                    timeshiftMode = currentTimeshiftMode,
                    fineBufferDelaySec = currentFineBufferDelaySec
                )
            }
        }
    )

    init {
        scope.launch {
            streamRecorder.state.collect { rec ->
                _uiState.update {
                    it.copy(
                        isRecording = rec.isRecording,
                        recordingSeconds = rec.elapsedSeconds,
                        lastRecordingPath = rec.lastSavedPath
                    )
                }
            }
        }
    }

    fun ensureCastInitialized() {
        castController.initialize()
    }

    fun attachMpvView(view: KizilkanMpvSurfaceView?) {
        if (activeMpvView === view) return
        activeMpvView?.stopPlayback()
        activeMpvView = view
        val st = _uiState.value
        if (view != null && st.engine == ActiveEngine.MPV && st.resolvedUrl.isNotBlank()) {
            val req = st.request
            view.loadSource(
                url = st.resolvedUrl,
                headers = st.resolvedHeaders,
                isLive = req?.isLive ?: true,
                bufferProfile = currentBufferProfile,
                softwareDecode = st.softwareDecode,
                resumeSec = (req?.resumePositionMs ?: 0L) / 1000.0,
                fineBufferDelaySec = currentFineBufferDelaySec
            )
            view.setAspectMode(st.aspectMode)
        }
    }

    fun createMpvCallbacks(): MpvCallbacks = object : MpvCallbacks {
        override fun onFirstFrame(latencyMs: Long) {
            val req = _uiState.value.request ?: return
            watchdogJob?.cancel()
            rescueJob?.cancel()
            _uiState.update {
                it.copy(
                    hasFirstFrame = true,
                    firstFrameLatencyMs = latencyMs,
                    isBuffering = false,
                    rescueVisible = false,
                    errorMessage = "",
                    statusBanner = ""
                )
            }
            rememberEngine(req, ActiveEngine.MPV)
            flightRecorder.log("player", "FIRST_FRAME_MPV", "İlk kare (MPV): ${latencyMs} ms", details = mapOf("item" to req.itemId))
        }

        override fun onPlaybackChanged(isPlaying: Boolean, isBuffering: Boolean) {
            _uiState.update { it.copy(isPlaying = isPlaying, isBuffering = isBuffering) }
        }

        override fun onProgress(positionMs: Long, durationMs: Long) {
            _uiState.update { it.copy(positionMs = positionMs, durationMs = durationMs) }
        }

        override fun onVideoInfo(width: Int, height: Int, codec: String) {
            _uiState.update { it.copy(videoWidth = width, videoHeight = height, videoCodec = codec) }
        }

        override fun onTracks(audio: List<TrackOption>, subtitles: List<TrackOption>) {
            _uiState.update { it.copy(audioTracks = audio, subtitleTracks = subtitles) }
        }

        override fun onError(message: String) {
            flightRecorder.log("player", "MPV_ERROR", message, "WARN")
            handleEngineFailure("LibMPV: $message")
        }

        override fun onEnded() {
            _uiState.update { it.copy(isPlaying = false, isBuffering = false) }
        }
    }

    fun play(
        request: PlaybackRequest,
        bufferProfile: BufferProfile,
        preferredEngine: PreferredEngine,
        timeshiftMode: TimeshiftMode,
        fineBufferDelaySec: Double? = null
    ) {
        ensureCastInitialized()
        val gen = ++loadGeneration
        currentBufferProfile = bufferProfile
        currentFineBufferDelaySec = fineBufferDelaySec
        currentPreferredEngine = preferredEngine
        currentTimeshiftMode = timeshiftMode

        stopAllLocalEngines()

        val primaryHost = request.playlist?.let {
            if (it.source == "stalker") it.stalkerPortal else it.url
        }.orEmpty()
        candidateHosts = (listOf(primaryHost) + request.backupHosts)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .ifEmpty { listOf("") }
        currentHostIdx = 0
        triedMpvForCurrentHost = false
        triedSoftwareForCurrentHost = false

        _uiState.update {
            it.copy(
                request = request,
                isPlaying = false,
                isBuffering = true,
                hasFirstFrame = false,
                firstFrameLatencyMs = 0L,
                positionMs = request.resumePositionMs,
                durationMs = 0L,
                errorMessage = "",
                statusBanner = "Akış hazırlanıyor…",
                rescueVisible = false,
                isTimeshiftActive = false,
                timeshiftBufferedSec = 0,
                audioTracks = emptyList(),
                subtitleTracks = emptyList(),
                activeHostIndex = 0,
                totalHosts = candidateHosts.size,
                softwareDecode = false
            )
        }

        scope.launch {
            // Parallel resolution: lookup channel engine memo & resolve Stalker link if needed
            val memoEngine = if (preferredEngine == PreferredEngine.AUTO) {
                runCatching {
                    db.engineMemoDao().get("${request.playlistId}|${request.itemId}")?.engine
                }.getOrNull()
            } else null

            val initialEngine = when {
                castController.state.value.connected -> ActiveEngine.CAST
                preferredEngine == PreferredEngine.MPV && KizilkanMpvSurfaceView.isSupportedOnDevice() -> ActiveEngine.MPV
                preferredEngine == PreferredEngine.MEDIA3 -> ActiveEngine.MEDIA3
                memoEngine == ActiveEngine.MPV.key && KizilkanMpvSurfaceView.isSupportedOnDevice() -> ActiveEngine.MPV
                else -> ActiveEngine.MEDIA3
            }

            try {
                val (resolvedUrl, resolvedHeaders) = resolveForHost(request, currentHostIdx)
                if (gen != loadGeneration) return@launch

                _uiState.update {
                    it.copy(
                        resolvedUrl = resolvedUrl,
                        resolvedHeaders = resolvedHeaders,
                        engine = initialEngine,
                        statusBanner = if (initialEngine == ActiveEngine.CAST) "Chromecast'e gönderiliyor…" else ""
                    )
                }

                if (initialEngine == ActiveEngine.CAST) {
                    castController.castMedia(request, resolvedUrl, resolvedHeaders, request.resumePositionMs)
                    return@launch
                }

                if (request.isLive && timeshiftMode == TimeshiftMode.ALWAYS && request.localUri == null) {
                    startWithTimeshift(resolvedUrl, resolvedHeaders, initialEngine, gen)
                } else {
                    startLocalEngine(initialEngine, resolvedUrl, resolvedHeaders, request, softwareDecode = false, gen = gen)
                }
            } catch (t: Throwable) {
                if (gen != loadGeneration) return@launch
                flightRecorder.log("player", "RESOLVE_FAIL", t.message.orEmpty(), "ERROR")
                handleEngineFailure("Akış adresi çözülemedi: ${t.message}")
            }
        }
    }

    private suspend fun resolveForHost(request: PlaybackRequest, hostIndex: Int): Pair<String, Map<String, String>> {
        if (request.localUri != null) {
            return request.localUri.toString() to emptyMap()
        }
        val pl = request.playlist
        val hostOverride = candidateHosts.getOrNull(hostIndex).orEmpty()

        if (pl != null && pl.source == "stalker" && request.streamCmd.isNotBlank()) {
            val effectivePlaylist = if (hostOverride.isNotBlank() && hostIndex > 0) {
                pl.copy(stalkerPortal = hostOverride, stalkerResolvedPortal = hostOverride)
            } else pl
            val target = StalkerClient.resolveStreamLink(effectivePlaylist, request.streamCmd, request.kind)
            return target.url to (request.headers + target.headers)
        }

        val url = if (hostIndex > 0 && hostOverride.isNotBlank()) {
            HttpClients.replaceHostPreservingPath(request.streamUrl, hostOverride)
        } else {
            request.streamUrl
        }
        return url to request.headers
    }

    private fun startWithTimeshift(
        upstreamUrl: String,
        headers: Map<String, String>,
        engine: ActiveEngine,
        gen: Long
    ) {
        val req = _uiState.value.request ?: return
        _uiState.update { it.copy(statusBanner = "Canlı Timeshift tamponu hazırlanıyor…", isTimeshiftActive = true) }
        timeshiftManager.start(
            upstreamUrl = upstreamUrl,
            headers = headers,
            onFirstSegmentReady = { localHlsUrl ->
                scope.launch {
                    if (gen != loadGeneration) return@launch
                    startLocalEngine(engine, localHlsUrl, emptyMap(), req, softwareDecode = false, gen = gen)
                }
            },
            onError = { err ->
                scope.launch {
                    if (gen != loadGeneration) return@launch
                    flightRecorder.log("timeshift", "TIMESHIFT_ERROR", err, "WARN")
                    timeshiftManager.stop()
                    _uiState.update { it.copy(isTimeshiftActive = false, statusBanner = "Doğrudan akışa dönülüyor…") }
                    startLocalEngine(engine, upstreamUrl, headers, req, softwareDecode = false, gen = gen)
                }
            }
        )
    }

    private fun startLocalEngine(
        engine: ActiveEngine,
        url: String,
        headers: Map<String, String>,
        request: PlaybackRequest,
        softwareDecode: Boolean,
        gen: Long
    ) {
        if (gen != loadGeneration) return
        // Single upstream connection guarantee: stop the inactive engine first
        if (engine == ActiveEngine.MEDIA3) {
            activeMpvView?.stopPlayback()
            _uiState.update { it.copy(engine = ActiveEngine.MEDIA3, softwareDecode = false, isBuffering = true) }
            media3Controller.load(
                url = url,
                headers = headers,
                profile = currentBufferProfile,
                resumePositionMs = if (request.isLive) 0L else request.resumePositionMs,
                localUri = request.localUri,
                externalSubtitleUri = _uiState.value.externalSubtitleUri,
                mediaTitle = request.title,
                fineBufferDelaySec = currentFineBufferDelaySec
            )
        } else {
            media3Controller.hardStop()
            triedMpvForCurrentHost = true
            _uiState.update {
                it.copy(
                    engine = ActiveEngine.MPV,
                    softwareDecode = softwareDecode,
                    resolvedUrl = url,
                    resolvedHeaders = headers,
                    isBuffering = true
                )
            }
            activeMpvView?.loadSource(
                url = url,
                headers = headers,
                isLive = request.isLive,
                bufferProfile = currentBufferProfile,
                softwareDecode = softwareDecode,
                resumeSec = if (request.isLive) 0.0 else request.resumePositionMs / 1000.0,
                fineBufferDelaySec = currentFineBufferDelaySec
            )
        }
        startWatchdogs(request.isLive, gen)
        startProgressLoop()
    }

    private fun startWatchdogs(isLive: Boolean, gen: Long) {
        watchdogJob?.cancel()
        rescueJob?.cancel()

        // 3.5s rescue controls bar so user can switch engine/DNS manually anytime
        rescueJob = scope.launch {
            delay(3_500L)
            if (gen == loadGeneration && !_uiState.value.hasFirstFrame) {
                _uiState.update { it.copy(rescueVisible = true) }
            }
        }

        // First-frame watchdog: 4.5s live / 7s VOD -> automatic failover
        watchdogJob = scope.launch {
            delay(if (isLive) 4_500L else 7_000L)
            if (gen == loadGeneration && !_uiState.value.hasFirstFrame) {
                flightRecorder.log("player", "FIRST_FRAME_TIMEOUT", "İlk kare zaman aşımı (${_uiState.value.engine.label})", "WARN")
                handleEngineFailure("İlk kare zaman aşımına uğradı.")
            }
        }
    }

    private fun handleEngineFailure(reason: String) {
        val st = _uiState.value
        val req = st.request ?: return

        // 1. Media3 failed -> try LibMPV hardware decode on same host
        if (st.engine == ActiveEngine.MEDIA3 && !triedMpvForCurrentHost && KizilkanMpvSurfaceView.isSupportedOnDevice()) {
            switchToEngine(ActiveEngine.MPV, softwareDecode = false, banner = "LibMPV yedek motoruna geçiliyor…")
            return
        }

        // 2. LibMPV HW failed -> try LibMPV software decode once
        if (st.engine == ActiveEngine.MPV && !triedSoftwareForCurrentHost) {
            triedSoftwareForCurrentHost = true
            switchToEngine(ActiveEngine.MPV, softwareDecode = true, banner = "Yazılımsal çözücü (SW) deneniyor…")
            return
        }

        // 3. Try next Backup DNS host if available
        if (currentHostIdx + 1 < candidateHosts.size) {
            tryNextBackupHost()
            return
        }

        // 4. All automatic recovery exhausted -> clear error + rescue actions
        watchdogJob?.cancel()
        _uiState.update {
            it.copy(
                isBuffering = false,
                isPlaying = false,
                rescueVisible = true,
                errorMessage = reason,
                statusBanner = ""
            )
        }
    }

    fun switchToEngine(target: ActiveEngine, softwareDecode: Boolean = false, banner: String = "") {
        val st = _uiState.value
        val req = st.request ?: return
        val gen = ++loadGeneration
        val url = st.resolvedUrl.ifBlank { req.streamUrl }
        _uiState.update {
            it.copy(
                hasFirstFrame = false,
                errorMessage = "",
                statusBanner = banner.ifBlank { "${target.label} başlatılıyor…" }
            )
        }
        startLocalEngine(target, url, st.resolvedHeaders, req, softwareDecode, gen)
    }

    fun tryNextBackupHost() {
        val req = _uiState.value.request ?: return
        if (candidateHosts.size <= 1) return
        currentHostIdx = (currentHostIdx + 1) % candidateHosts.size
        triedMpvForCurrentHost = false
        triedSoftwareForCurrentHost = false
        val gen = ++loadGeneration
        stopAllLocalEngines()

        _uiState.update {
            it.copy(
                activeHostIndex = currentHostIdx,
                hasFirstFrame = false,
                isBuffering = true,
                errorMessage = "",
                statusBanner = "Yedek DNS deneniyor (${currentHostIdx + 1}/${candidateHosts.size})…"
            )
        }
        flightRecorder.log("player", "BACKUP_DNS_FAILOVER", "Yedek DNS #${currentHostIdx + 1}/${candidateHosts.size}")

        scope.launch {
            try {
                val (url, headers) = resolveForHost(req, currentHostIdx)
                if (gen != loadGeneration) return@launch
                _uiState.update { it.copy(resolvedUrl = url, resolvedHeaders = headers) }
                startLocalEngine(ActiveEngine.MEDIA3, url, headers, req, softwareDecode = false, gen = gen)
            } catch (t: Throwable) {
                if (gen != loadGeneration) return@launch
                handleEngineFailure("Yedek DNS başarısız: ${t.message}")
            }
        }
    }

    fun togglePlayPause() {
        val st = _uiState.value
        if (st.engine == ActiveEngine.CAST) {
            if (st.isPlaying) castController.pause() else castController.play()
            return
        }
        val req = st.request ?: return
        // On-pause live timeshift: start single-connection localhost HLS recorder when pausing live TV
        if (st.isPlaying && req.isLive && currentTimeshiftMode == TimeshiftMode.ON_PAUSE && !st.isTimeshiftActive && req.localUri == null) {
            val gen = ++loadGeneration
            stopAllLocalEngines()
            startWithTimeshift(st.resolvedUrl.ifBlank { req.streamUrl }, st.resolvedHeaders, st.engine, gen)
            return
        }
        when (st.engine) {
            ActiveEngine.MEDIA3 -> if (st.isPlaying) media3Controller.pause() else media3Controller.play()
            ActiveEngine.MPV -> if (st.isPlaying) activeMpvView?.pause() else activeMpvView?.play()
            ActiveEngine.CAST -> Unit
        }
    }

    fun seekBy(deltaMs: Long) {
        when (_uiState.value.engine) {
            ActiveEngine.MEDIA3 -> media3Controller.seekBy(deltaMs)
            ActiveEngine.MPV -> activeMpvView?.seekByMs(deltaMs)
            ActiveEngine.CAST -> castController.seekBy(deltaMs)
        }
    }

    fun seekTo(ms: Long) {
        when (_uiState.value.engine) {
            ActiveEngine.MEDIA3 -> media3Controller.seekTo(ms)
            ActiveEngine.MPV -> activeMpvView?.seekToMs(ms)
            ActiveEngine.CAST -> Unit
        }
    }

    fun selectAudioTrack(option: TrackOption) {
        when (_uiState.value.engine) {
            ActiveEngine.MEDIA3 -> media3Controller.selectTrack(option, isSubtitle = false)
            ActiveEngine.MPV -> {
                activeMpvView?.setAudioTrack(option.mpvTrackId)
                activeMpvView?.refreshTracks()
            }
            ActiveEngine.CAST -> Unit
        }
    }

    fun selectSubtitleTrack(option: TrackOption?) {
        when (_uiState.value.engine) {
            ActiveEngine.MEDIA3 -> {
                if (option == null) media3Controller.disableSubtitles()
                else media3Controller.selectTrack(option, isSubtitle = true)
            }
            ActiveEngine.MPV -> {
                activeMpvView?.setSubtitleTrack(option?.mpvTrackId ?: 0)
                activeMpvView?.refreshTracks()
            }
            ActiveEngine.CAST -> Unit
        }
    }

    fun setAspectMode(mode: AspectRatioMode) {
        _uiState.update { it.copy(aspectMode = mode) }
        activeMpvView?.setAspectMode(mode)
    }

    fun setPlaybackSpeed(speed: Float) {
        _uiState.update { it.copy(playbackSpeed = speed) }
        media3Controller.setSpeed(speed)
        activeMpvView?.setSpeed(speed)
    }

    fun setAudioDelayMs(ms: Int) {
        _uiState.update { it.copy(audioDelayMs = ms) }
        activeMpvView?.setAudioDelayMs(ms)
    }

    fun attachExternalSubtitle(uri: android.net.Uri) {
        val st = _uiState.value
        val req = st.request ?: return
        _uiState.update { it.copy(externalSubtitleUri = uri, statusBanner = "Harici altyazı yüklendi") }
        when (st.engine) {
            ActiveEngine.MPV -> {
                scope.launch(Dispatchers.IO) {
                    val tempFile = java.io.File(context.cacheDir, "ext_sub_${System.currentTimeMillis()}.srt")
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            tempFile.outputStream().use { out -> input.copyTo(out) }
                        }
                        kotlinx.coroutines.withContext(Dispatchers.Main) {
                            activeMpvView?.addExternalSubtitle(tempFile.absolutePath)
                        }
                    }
                }
            }
            ActiveEngine.MEDIA3 -> {
                val pos = media3Controller.currentPositionMs()
                media3Controller.load(
                    url = st.resolvedUrl.ifBlank { req.streamUrl },
                    headers = st.resolvedHeaders,
                    profile = currentBufferProfile,
                    resumePositionMs = if (req.isLive) 0L else pos,
                    localUri = req.localUri,
                    externalSubtitleUri = uri,
                    fineBufferDelaySec = currentFineBufferDelaySec
                )
            }
            ActiveEngine.CAST -> Unit
        }
    }

    fun setSubtitleSize(scale: SubtitleSizeScale) {
        _uiState.update { it.copy(subtitleSize = scale) }
        activeMpvView?.setSubtitleScale(scale.mpvScale)
    }

    fun setBackgroundPlaybackEnabled(enabled: Boolean) {
        BackgroundPlaybackBridge.backgroundPlaybackEnabled = enabled
        if (enabled && _uiState.value.isPlaying && _uiState.value.engine == ActiveEngine.MEDIA3) {
            BackgroundPlaybackBridge.startServiceIfEnabled(context)
        } else if (!enabled) {
            BackgroundPlaybackBridge.stopService(context)
        }
    }

    fun toggleRecording(): String {
        val st = _uiState.value
        if (st.isRecording) {
            val saved = streamRecorder.stop()
            _uiState.update { it.copy(statusBanner = "Kayıt tamamlandı") }
            return saved
        }
        val req = st.request ?: return ""
        val url = st.resolvedUrl.ifBlank { req.streamUrl }
        if (url.isBlank() || req.localUri != null) return ""

        val path = chooseLiveRecordingPath(
            engine = st.engine,
            hasMpvView = activeMpvView != null,
            timeshiftRunning = timeshiftManager.isRunning()
        )
        flightRecorder.log(
            category = "recorder",
            eventName = "REC_PATH",
            message = "Kayıt yolu seçildi: ${path.key} (tek bağlantı)",
            details = mapOf("path" to path.key)
        )

        when (path) {
            RecordingPath.MPV -> {
                streamRecorder.startMpvRecording(
                    channelTitle = req.title,
                    startMpvHook = { p -> activeMpvView?.startStreamRecord(p) == true },
                    stopMpvHook = { activeMpvView?.stopStreamRecord() }
                )
                _uiState.update { it.copy(statusBanner = "Canlı kayıt başlatıldı (tek bağlantı · MPV)") }
            }
            RecordingPath.TEE -> {
                val started = streamRecorder.startTimeshiftByteTeeRecording(req.title, timeshiftManager)
                _uiState.update {
                    it.copy(
                        statusBanner = if (started) "Canlı kayıt başlatıldı (tek bağlantı · Timeshift)"
                        else "Kayıt başlatılamadı (Timeshift hazır değil)"
                    )
                }
            }
            RecordingPath.TEE_FORCED, RecordingPath.DIRECT -> {
                // Single-connection guarantee (H4): NEVER open a 2nd upstream socket for live recording.
                // Stop player first, re-resolve Stalker single-use play_token if MAG, start Timeshift relay,
                // then attach byte-level tee directly to the active relay read loop.
                val gen = ++loadGeneration
                media3Controller.hardStop()
                activeMpvView?.stopPlayback()
                _uiState.update { it.copy(statusBanner = "Tek bağlantılı kayıt başlatılıyor (Timeshift)…") }
                scope.launch {
                    try {
                        val (freshUrl, freshHeaders) = if (req.playlist?.source == "stalker" && req.streamCmd.isNotBlank()) {
                            resolveForHost(req, currentHostIdx)
                        } else {
                            url to st.resolvedHeaders
                        }
                        if (gen != loadGeneration) return@launch
                        _uiState.update { it.copy(resolvedUrl = freshUrl, resolvedHeaders = freshHeaders) }
                        startWithTimeshift(freshUrl, freshHeaders, st.engine, gen)
                        val started = streamRecorder.startTimeshiftByteTeeRecording(req.title, timeshiftManager)
                        if (started) {
                            _uiState.update { it.copy(statusBanner = "Canlı kayıt başlatıldı (tek bağlantı · Timeshift)") }
                        } else {
                            _uiState.update { it.copy(statusBanner = "Kayıt başlatılamadı (Timeshift başlatılamadı)") }
                        }
                    } catch (t: Throwable) {
                        if (gen != loadGeneration) return@launch
                        flightRecorder.log("recorder", "REC_RESOLVE_FAIL", t.message.orEmpty(), "ERROR")
                        _uiState.update { it.copy(statusBanner = "Kayıt başlatılamadı: ${t.message}") }
                    }
                }
            }
        }
        return ""
    }

    fun toggleLock() {
        _uiState.update { it.copy(isLocked = !it.isLocked) }
    }

    fun setMultiViewSecondary(req: PlaybackRequest?) {
        _uiState.update { it.copy(multiViewSecondary = req) }
    }

    fun currentPositionMs(): Long {
        return when (_uiState.value.engine) {
            ActiveEngine.MEDIA3 -> media3Controller.currentPositionMs()
            ActiveEngine.MPV -> _uiState.value.positionMs
            ActiveEngine.CAST -> castController.state.value.positionMs
        }
    }

    fun stopAndClose() {
        loadGeneration++
        watchdogJob?.cancel()
        rescueJob?.cancel()
        progressJob?.cancel()
        streamRecorder.stop()
        stopAllLocalEngines()
        BackgroundPlaybackBridge.stopService(context)
        _uiState.update { PlaybackUiState(aspectMode = it.aspectMode, subtitleSize = it.subtitleSize) }
    }

    private fun stopAllLocalEngines() {
        streamRecorder.stop()
        media3Controller.hardStop()
        activeMpvView?.stopPlayback()
        timeshiftManager.stop()
    }

    private fun startProgressLoop() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (isActive) {
                delay(1000L)
                val st = _uiState.value
                if (st.engine == ActiveEngine.MEDIA3) {
                    _uiState.update {
                        it.copy(
                            positionMs = media3Controller.currentPositionMs(),
                            durationMs = media3Controller.durationMs(),
                            timeshiftBufferedSec = if (timeshiftManager.isRunning()) timeshiftManager.bufferedSeconds() else 0
                        )
                    }
                } else if (timeshiftManager.isRunning()) {
                    _uiState.update { it.copy(timeshiftBufferedSec = timeshiftManager.bufferedSeconds()) }
                }
            }
        }
    }

    private fun rememberEngine(req: PlaybackRequest, engine: ActiveEngine) {
        if (req.playlistId.isBlank() || req.itemId.isBlank()) return
        scope.launch(Dispatchers.IO) {
            runCatching {
                db.engineMemoDao().upsert(
                    EngineMemoEntity(
                        id = "${req.playlistId}|${req.itemId}",
                        playlistId = req.playlistId,
                        itemId = req.itemId,
                        engine = engine.key
                    )
                )
            }
        }
    }

    fun releaseAll() {
        stopAndClose()
        media3Controller.release()
        activeMpvView?.destroyPlayer()
        activeMpvView = null
        castController.release()
    }

    enum class RecordingPath(val key: String) {
        MPV("mpv"),
        TEE("tee"),
        TEE_FORCED("tee_forced"),
        DIRECT("direct")
    }

    companion object {
        /**
         * H4 strict live single-connection path selector: Media3 live streams NEVER open
         * a second upstream connection (always MPV native, active Timeshift TEE, or TEE_FORCED).
         */
        fun chooseLiveRecordingPath(
            engine: ActiveEngine,
            hasMpvView: Boolean,
            timeshiftRunning: Boolean
        ): RecordingPath = when {
            engine == ActiveEngine.MPV && hasMpvView -> RecordingPath.MPV
            timeshiftRunning -> RecordingPath.TEE
            else -> RecordingPath.TEE_FORCED
        }

        fun chooseRecordingPath(
            engine: ActiveEngine,
            hasMpvView: Boolean,
            timeshiftRunning: Boolean,
            maxConnections: Int
        ): RecordingPath = when {
            engine == ActiveEngine.MPV && hasMpvView -> RecordingPath.MPV
            timeshiftRunning -> RecordingPath.TEE
            maxConnections >= 2 -> RecordingPath.DIRECT
            else -> RecordingPath.TEE_FORCED
        }
    }
}
