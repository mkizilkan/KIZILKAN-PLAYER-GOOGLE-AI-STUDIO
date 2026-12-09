package com.example.ui.player

import android.app.Activity
import android.content.Context
import android.media.AudioManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.mediarouter.app.MediaRouteButton
import com.example.data.prefs.AspectRatioMode
import com.example.player.ActiveEngine
import com.example.player.PlaybackCoordinator
import com.example.player.engine.KizilkanMpvSurfaceView
import com.example.ui.theme.LocalKizilkanPalette
import com.example.ui.tv.RemoteKeyAction
import com.example.ui.tv.RemoteKeyDispatcher
import com.example.ui.tv.tvFocusSurface
import com.google.android.gms.cast.framework.CastButtonFactory
import kotlinx.coroutines.delay

@kotlin.OptIn(ExperimentalLayoutApi::class)
@OptIn(UnstableApi::class)
@Composable
fun PlayerOverlay(
    coordinator: PlaybackCoordinator,
    liveChannels: List<com.example.data.db.MediaItemEntity>,
    onClose: () -> Unit,
    onZapNext: () -> Unit,
    onZapPrev: () -> Unit,
    onSetAspectMode: (AspectRatioMode) -> Unit,
    onSetSleepTimer: (Int) -> Unit,
    onEnterPiP: () -> Unit = {},
    onLaunchExternalPlayer: () -> Unit = {},
    onPinChannelShortcut: () -> Unit = {}
) {
    val state by coordinator.uiState.collectAsStateWithLifecycle()
    val palette = LocalKizilkanPalette.current
    val context = LocalContext.current

    var controlsVisible by remember { mutableStateOf(true) }
    var showTracksSheet by remember { mutableStateOf(false) }
    var showSleepDialog by remember { mutableStateOf(false) }
    var showMultiViewPicker by remember { mutableStateOf(false) }
    var gestureHudText by remember { mutableStateOf("") }

    val subtitlePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            coordinator.attachExternalSubtitle(uri)
        }
    }

    DisposableEffect(Unit) {
        RemoteKeyDispatcher.isPlayerOpen = true
        onDispose { RemoteKeyDispatcher.isPlayerOpen = false }
    }

    // Auto-hide HUD after 5 seconds when playing
    LaunchedEffect(controlsVisible, state.isPlaying, showTracksSheet) {
        if (controlsVisible && state.isPlaying && !showTracksSheet && !state.rescueVisible && state.errorMessage.isBlank()) {
            delay(5_000L)
            controlsVisible = false
        }
    }

    LaunchedEffect(gestureHudText) {
        if (gestureHudText.isNotEmpty()) {
            delay(1_200L)
            gestureHudText = ""
        }
    }

    // Remote key handler while player is open
    LaunchedEffect(Unit) {
        RemoteKeyDispatcher.actions.collect { action ->
            when (action) {
                RemoteKeyAction.ChannelUp -> {
                    controlsVisible = true
                    onZapNext()
                }
                RemoteKeyAction.ChannelDown -> {
                    controlsVisible = true
                    onZapPrev()
                }
                RemoteKeyAction.PlayPause -> {
                    controlsVisible = true
                    coordinator.togglePlayPause()
                }
                RemoteKeyAction.FastForward -> {
                    controlsVisible = true
                    coordinator.seekBy(15_000L)
                }
                RemoteKeyAction.Rewind -> {
                    controlsVisible = true
                    coordinator.seekBy(-15_000L)
                }
                RemoteKeyAction.Info -> controlsVisible = !controlsVisible
                RemoteKeyAction.LongBack -> onClose()
                RemoteKeyAction.ColorRed -> {
                    val next = if (state.engine == ActiveEngine.MEDIA3) ActiveEngine.MPV else ActiveEngine.MEDIA3
                    coordinator.switchToEngine(next)
                }
                RemoteKeyAction.ColorGreen -> showTracksSheet = !showTracksSheet
                RemoteKeyAction.ColorYellow -> coordinator.tryNextBackupHost()
                else -> Unit
            }
        }
    }

    BackHandler {
        when {
            showTracksSheet -> showTracksSheet = false
            showSleepDialog -> showSleepDialog = false
            showMultiViewPicker -> showMultiViewPicker = false
            state.multiViewSecondary != null -> coordinator.setMultiViewSecondary(null)
            state.isLocked -> coordinator.toggleLock()
            else -> onClose()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(state.isLocked) {
                detectTapGestures(
                    onTap = { controlsVisible = !controlsVisible },
                    onDoubleTap = { offset ->
                        if (!state.isLocked) {
                            if (offset.x < size.width / 2f) {
                                coordinator.seekBy(-10_000L)
                                gestureHudText = "-10 sn"
                            } else {
                                coordinator.seekBy(10_000L)
                                gestureHudText = "+10 sn"
                            }
                        }
                    }
                )
            }
            .pointerInput(state.isLocked) {
                detectVerticalDragGestures { change, dragAmount ->
                    if (state.isLocked) return@detectVerticalDragGestures
                    val isLeftSide = change.position.x < size.width / 2f
                    if (isLeftSide) {
                        val act = context as? Activity ?: return@detectVerticalDragGestures
                        val lp = act.window.attributes
                        val current = if (lp.screenBrightness < 0f) 0.5f else lp.screenBrightness
                        val next = (current - dragAmount / 600f).coerceIn(0.05f, 1.0f)
                        lp.screenBrightness = next
                        act.window.attributes = lp
                        gestureHudText = "Parlaklık %${(next * 100).toInt()}"
                    } else {
                        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                        val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC)
                        val dir = if (dragAmount < -18f) 1 else if (dragAmount > 18f) -1 else 0
                        if (dir != 0) {
                            val next = (cur + dir).coerceIn(0, max)
                            am.setStreamVolume(AudioManager.STREAM_MUSIC, next, 0)
                            gestureHudText = "Ses %${(next * 100) / max}"
                        }
                    }
                }
            }
    ) {
        // --- Video Rendering Surface (Single or Multi-View Split) ---
        Row(modifier = Modifier.fillMaxSize()) {
            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                when (state.engine) {
                    ActiveEngine.MEDIA3 -> {
                        AndroidView(
                            factory = { ctx ->
                                PlayerView(ctx).apply {
                                    useController = false
                                    keepScreenOn = true
                                    player = coordinator.media3Controller.getOrCreatePlayer()
                                }
                            },
                            update = { pv ->
                                pv.player = coordinator.media3Controller.getOrCreatePlayer()
                                pv.resizeMode = when (state.aspectMode) {
                                    AspectRatioMode.FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                                    AspectRatioMode.FILL -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                                    AspectRatioMode.ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                }
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    ActiveEngine.MPV -> {
                        AndroidView(
                            factory = { ctx ->
                                KizilkanMpvSurfaceView(ctx, coordinator.createMpvCallbacks()).also {
                                    coordinator.attachMpvView(it)
                                }
                            },
                            update = { view ->
                                coordinator.attachMpvView(view)
                                view.setAspectMode(state.aspectMode)
                            },
                            onRelease = { view ->
                                coordinator.attachMpvView(null)
                                view.destroyPlayer()
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    ActiveEngine.CAST -> {
                        Column(
                            modifier = Modifier.align(Alignment.Center),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Default.Cast,
                                contentDescription = "Chromecast etkin",
                                tint = palette.primary,
                                modifier = Modifier.size(64.dp)
                            )
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = "${state.castDeviceName.ifBlank { "Chromecast" }} üzerinde oynatılıyor",
                                style = MaterialTheme.typography.headlineSmall,
                                color = Color.White
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = state.request?.title.orEmpty(),
                                style = MaterialTheme.typography.bodyLarge,
                                color = palette.textSecondary
                            )
                            Spacer(Modifier.height(16.dp))
                            OutlinedButton(onClick = { coordinator.castController.stopCasting() }) {
                                Text("Chromecast'i Durdur ve Cihaza Dön")
                            }
                        }
                    }
                }
            }

            state.multiViewSecondary?.let { secondary ->
                Box(modifier = Modifier.weight(1f).fillMaxHeight().background(Color.Black)) {
                    SecondaryMultiViewPane(
                        url = secondary.streamUrl,
                        title = secondary.title,
                        onClose = { coordinator.setMultiViewSecondary(null) }
                    )
                }
            }
        }

        // --- Buffering / Status Indicator ---
        if (state.isBuffering && state.errorMessage.isBlank() && state.engine != ActiveEngine.CAST) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xBB000000))
                    .padding(horizontal = 24.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                CircularProgressIndicator(color = palette.primary, strokeWidth = 3.dp)
                if (state.statusBanner.isNotBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Text(state.statusBanner, color = Color.White, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        // --- Gesture Feedback Pill ---
        if (gestureHudText.isNotEmpty()) {
            Surface(
                modifier = Modifier.align(Alignment.Center),
                color = Color(0xCC000000),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(
                    text = gestureHudText,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White
                )
            }
        }

        // --- 3.5s Rescue & Error Banner ---
        if (state.rescueVisible || state.errorMessage.isNotBlank()) {
            Surface(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 24.dp),
                color = Color(0xEE141418),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = if (state.errorMessage.isNotBlank()) "Yayın Açılamadı" else "Görüntü Bekleniyor…",
                        style = MaterialTheme.typography.titleLarge,
                        color = if (state.errorMessage.isNotBlank()) palette.danger else palette.warning
                    )
                    if (state.errorMessage.isNotBlank()) {
                        Text(
                            text = state.errorMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textSecondary
                        )
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val altEngine = if (state.engine == ActiveEngine.MEDIA3) ActiveEngine.MPV else ActiveEngine.MEDIA3
                        Button(
                            onClick = { coordinator.switchToEngine(altEngine) },
                            colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                            modifier = Modifier.testTag("rescue_switch_engine")
                        ) {
                            Text("${altEngine.label} Dene")
                        }
                        if (state.totalHosts > 1) {
                            OutlinedButton(
                                onClick = { coordinator.tryNextBackupHost() },
                                modifier = Modifier.testTag("rescue_next_dns")
                            ) {
                                Text("Yedek DNS (${state.activeHostIndex + 1}/${state.totalHosts})")
                            }
                        }
                        OutlinedButton(
                            onClick = onClose,
                            modifier = Modifier.testTag("rescue_close_player")
                        ) {
                            Text("Kapat")
                        }
                    }
                }
            }
        }

        // --- Full Player HUD ---
        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Top Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .background(
                            Brush.verticalGradient(listOf(Color(0xDD000000), Color.Transparent))
                        )
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.testTag("player_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Geri", tint = Color.White)
                    }
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = state.request?.title.orEmpty(),
                            style = MaterialTheme.typography.titleLarge,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (state.request?.subtitle?.isNotBlank() == true) {
                                Text(
                                    text = state.request?.subtitle.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            val techBadge = buildString {
                                append(state.engine.label)
                                if (state.softwareDecode) append(" SW")
                                if (state.videoHeight > 0) append(" · ${state.videoHeight}p")
                                if (state.firstFrameLatencyMs > 0) append(" · ${state.firstFrameLatencyMs}ms")
                            }
                            Surface(color = palette.primarySoft, shape = RoundedCornerShape(6.dp)) {
                                Text(
                                    text = techBadge,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White
                                )
                            }
                            if (state.isTimeshiftActive) {
                                Surface(color = palette.success.copy(alpha = 0.25f), shape = RoundedCornerShape(6.dp)) {
                                    Text(
                                        text = "TS ${formatDuration(state.timeshiftBufferedSec * 1000L)}",
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = palette.success
                                    )
                                }
                            }
                            if (state.isRecording) {
                                Surface(color = palette.danger, shape = RoundedCornerShape(6.dp)) {
                                    Text(
                                        text = "REC ${formatDuration(state.recordingSeconds * 1000L)}",
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White
                                    )
                                }
                            }
                        }
                    }

                    // Official Google Cast MediaRouteButton
                    CastRouteButtonView(modifier = Modifier.size(48.dp))

                    IconButton(
                        onClick = { coordinator.toggleRecording() },
                        modifier = Modifier.testTag("player_record_button")
                    ) {
                        Icon(
                            if (state.isRecording) Icons.Default.Stop else Icons.Default.FiberManualRecord,
                            contentDescription = if (state.isRecording) "Kaydı Durdur" else "Canlı Kayıt",
                            tint = if (state.isRecording) palette.danger else Color.White
                        )
                    }
                    IconButton(
                        onClick = onEnterPiP,
                        modifier = Modifier.testTag("player_pip_button")
                    ) {
                        Icon(Icons.Default.PictureInPictureAlt, contentDescription = "Resim İçinde Resim (PiP)", tint = Color.White)
                    }
                    IconButton(
                        onClick = onLaunchExternalPlayer,
                        modifier = Modifier.testTag("player_external_button")
                    ) {
                        Icon(androidx.compose.material.icons.Icons.AutoMirrored.Filled.OpenInNew, contentDescription = "Harici Oynatıcı", tint = Color.White)
                    }
                    IconButton(
                        onClick = onPinChannelShortcut,
                        modifier = Modifier.testTag("player_pin_shortcut_button")
                    ) {
                        Icon(Icons.Default.PushPin, contentDescription = "Ana Ekrana Sabitle", tint = Color.White)
                    }
                    IconButton(
                        onClick = {
                            if (state.multiViewSecondary != null) coordinator.setMultiViewSecondary(null)
                            else showMultiViewPicker = true
                        },
                        modifier = Modifier.testTag("player_multiview_button")
                    ) {
                        Icon(
                            Icons.Default.GridView,
                            contentDescription = "Çoklu Görünüm",
                            tint = if (state.multiViewSecondary != null) palette.primary else Color.White
                        )
                    }
                    IconButton(onClick = { coordinator.toggleLock() }, modifier = Modifier.testTag("player_lock_button")) {
                        Icon(
                            if (state.isLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                            contentDescription = "Ekran Kilidi",
                            tint = if (state.isLocked) palette.primary else Color.White
                        )
                    }
                }

                // Bottom Controls (hidden when locked)
                if (!state.isLocked) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomCenter)
                            .background(
                                Brush.verticalGradient(listOf(Color.Transparent, Color(0xEE000000)))
                            )
                            .navigationBarsPadding()
                            .padding(horizontal = 20.dp, vertical = 14.dp)
                    ) {
                        // Seek bar for VOD / Series / Catch-Up / Timeshift
                        if ((!state.request?.isLive!! || state.isTimeshiftActive) && state.durationMs > 0L) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(formatDuration(state.positionMs), style = MaterialTheme.typography.labelMedium, color = Color.White)
                                Slider(
                                    value = state.positionMs.toFloat().coerceIn(0f, state.durationMs.toFloat()),
                                    onValueChange = { coordinator.seekTo(it.toLong()) },
                                    valueRange = 0f..state.durationMs.toFloat().coerceAtLeast(1f),
                                    colors = SliderDefaults.colors(
                                        thumbColor = palette.primary,
                                        activeTrackColor = palette.primary
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(horizontal = 12.dp)
                                )
                                Text(formatDuration(state.durationMs), style = MaterialTheme.typography.labelMedium, color = palette.textSecondary)
                            }
                        }

                        // Primary Transport Row
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (state.request?.isLive == true) {
                                    PlayerHudActionButton(Icons.Default.SkipPrevious, "Önceki Kanal", onZapPrev, "player_ch_prev")
                                }
                                PlayerHudActionButton(Icons.Default.FastRewind, "10 sn geri", { coordinator.seekBy(-10_000L) }, "player_rewind")
                                Box(
                                    modifier = Modifier
                                        .size(52.dp)
                                        .tvFocusSurface(
                                            selected = true,
                                            scaleOnFocus = 1.08f,
                                            shape = CircleShape,
                                            baseBackground = palette.primary,
                                            onClick = { coordinator.togglePlayPause() }
                                        )
                                        .testTag("player_play_pause"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                        contentDescription = if (state.isPlaying) "Duraklat" else "Oynat",
                                        tint = Color.White,
                                        modifier = Modifier.size(30.dp)
                                    )
                                }
                                PlayerHudActionButton(Icons.Default.FastForward, "10 sn ileri", { coordinator.seekBy(10_000L) }, "player_ff")
                                if (state.request?.isLive == true) {
                                    PlayerHudActionButton(Icons.Default.SkipNext, "Sonraki Kanal", onZapNext, "player_ch_next")
                                }
                            }

                            // Secondary Tool Buttons
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                PlayerToolPill(
                                    icon = Icons.Default.Memory,
                                    label = state.engine.label,
                                    testTag = "player_engine_switch",
                                    onClick = {
                                        val next = if (state.engine == ActiveEngine.MEDIA3) ActiveEngine.MPV else ActiveEngine.MEDIA3
                                        coordinator.switchToEngine(next)
                                    }
                                )
                                if (state.totalHosts > 1) {
                                    PlayerToolPill(
                                        icon = Icons.Default.Dns,
                                        label = "DNS ${state.activeHostIndex + 1}/${state.totalHosts}",
                                        testTag = "player_dns_switch",
                                        onClick = { coordinator.tryNextBackupHost() }
                                    )
                                }
                                PlayerToolPill(
                                    icon = Icons.Default.ClosedCaption,
                                    label = "Ses/Altyazı",
                                    testTag = "player_tracks_button",
                                    onClick = { showTracksSheet = true }
                                )
                                PlayerToolPill(
                                    icon = Icons.Default.AspectRatio,
                                    label = state.aspectMode.label,
                                    testTag = "player_aspect_button",
                                    onClick = {
                                        val modes = AspectRatioMode.entries
                                        val next = modes[(modes.indexOf(state.aspectMode) + 1) % modes.size]
                                        onSetAspectMode(next)
                                    }
                                )
                                if (state.request?.isLive == false) {
                                    PlayerToolPill(
                                        icon = Icons.Default.Speed,
                                        label = "${state.playbackSpeed}x",
                                        testTag = "player_speed_button",
                                        onClick = {
                                            val speeds = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
                                            val idx = speeds.indexOfFirst { it == state.playbackSpeed }.coerceAtLeast(0)
                                            coordinator.setPlaybackSpeed(speeds[(idx + 1) % speeds.size])
                                        }
                                    )
                                }
                                PlayerHudActionButton(Icons.Default.Timer, "Uyku Zamanlayıcısı", { showSleepDialog = true }, "player_sleep_button")
                            }
                        }
                    }
                }
            }
        }

        // --- Audio & Subtitle Track Picker Drawer ---
        if (showTracksSheet) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x99000000))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { showTracksSheet = false }
                    ),
                contentAlignment = Alignment.CenterEnd
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(340.dp),
                    color = palette.surface
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Ses ve Altyazı İzleri", style = MaterialTheme.typography.titleLarge, color = palette.textPrimary)
                            IconButton(onClick = { showTracksSheet = false }) {
                                Icon(Icons.Default.Close, contentDescription = "Kapat", tint = palette.textPrimary)
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            item {
                                Text("SES İZLERİ", style = MaterialTheme.typography.labelMedium, color = palette.primary)
                            }
                            if (state.audioTracks.isEmpty()) {
                                item { Text("Varsayılan ses izi aktif", style = MaterialTheme.typography.bodySmall, color = palette.textSecondary) }
                            } else {
                                items(state.audioTracks) { track ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .tvFocusSurface(
                                                selected = track.selected,
                                                baseBackground = palette.surfaceElevated,
                                                onClick = { coordinator.selectAudioTrack(track) }
                                            )
                                            .padding(12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(track.label, color = palette.textPrimary, style = MaterialTheme.typography.bodyMedium)
                                        if (track.selected) Text("Aktif", color = palette.primary, style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                            item {
                                Spacer(Modifier.height(10.dp))
                                Text("ALTYAZILAR", style = MaterialTheme.typography.labelMedium, color = palette.primary)
                            }
                            item {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .tvFocusSurface(
                                            selected = state.subtitleTracks.none { it.selected },
                                            baseBackground = palette.surfaceElevated,
                                            onClick = { coordinator.selectSubtitleTrack(null) }
                                        )
                                        .padding(12.dp)
                                ) {
                                    Text("Altyazı Kapalı", color = palette.textPrimary, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                            items(state.subtitleTracks) { sub ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .tvFocusSurface(
                                            selected = sub.selected,
                                            baseBackground = palette.surfaceElevated,
                                            onClick = { coordinator.selectSubtitleTrack(sub) }
                                        )
                                        .padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(sub.label, color = palette.textPrimary, style = MaterialTheme.typography.bodyMedium)
                                    if (sub.selected) Text("Aktif", color = palette.primary, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            item {
                                Spacer(Modifier.height(10.dp))
                                OutlinedButton(
                                    onClick = { subtitlePicker.launch(arrayOf("*/*")) },
                                    modifier = Modifier.fillMaxWidth().testTag("load_external_subtitle_btn")
                                ) {
                                    Icon(Icons.Default.Subtitles, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Harici Altyazı Yükle (.srt/.vtt)")
                                }
                            }
                            item {
                                Spacer(Modifier.height(8.dp))
                                Text("ALTYAZI BOYUTU", style = MaterialTheme.typography.labelMedium, color = palette.primary)
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.padding(top = 6.dp)
                                ) {
                                    com.example.player.SubtitleSizeScale.entries.forEach { sz ->
                                        OutlinedButton(onClick = { coordinator.setSubtitleSize(sz) }) {
                                            Text(sz.label, color = if (state.subtitleSize == sz) palette.primary else palette.textPrimary)
                                        }
                                    }
                                }
                            }
                            item {
                                Spacer(Modifier.height(8.dp))
                                Text("SES SENKRONU (${state.audioDelayMs} ms)", style = MaterialTheme.typography.labelMedium, color = palette.primary)
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.padding(top = 6.dp)
                                ) {
                                    OutlinedButton(onClick = { coordinator.setAudioDelayMs(state.audioDelayMs - 50) }) { Text("-50ms") }
                                    OutlinedButton(onClick = { coordinator.setAudioDelayMs(0) }) { Text("0") }
                                    OutlinedButton(onClick = { coordinator.setAudioDelayMs(state.audioDelayMs + 50) }) { Text("+50ms") }
                                }
                            }
                        }
                    }
                }
            }
        }

        // --- Multi-View Channel Picker Drawer ---
        if (showMultiViewPicker) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x99000000))
                    .clickable { showMultiViewPicker = false },
                contentAlignment = Alignment.CenterEnd
            ) {
                Surface(modifier = Modifier.fillMaxHeight().width(340.dp), color = palette.surface) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("İkinci Ekran Kanalı Seç", style = MaterialTheme.typography.titleLarge, color = palette.textPrimary)
                            IconButton(onClick = { showMultiViewPicker = false }) {
                                Icon(Icons.Default.Close, contentDescription = "Kapat", tint = palette.textPrimary)
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(liveChannels.take(120), key = { "${it.playlistId}|${it.kind}|${it.itemId}|${it.rowId}" }) { ch ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .tvFocusSurface(baseBackground = palette.surfaceElevated, onClick = {
                                            coordinator.setMultiViewSecondary(
                                                com.example.player.PlaybackRequest(
                                                    playlistId = ch.playlistId,
                                                    kind = "live",
                                                    itemId = ch.itemId,
                                                    title = ch.name,
                                                    streamUrl = ch.streamUrl,
                                                    isLive = true
                                                )
                                            )
                                            showMultiViewPicker = false
                                        })
                                        .padding(12.dp)
                                ) {
                                    Text(ch.name, color = palette.textPrimary, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }

        // --- Sleep Timer Picker ---
        if (showSleepDialog) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x99000000))
                    .clickable { showSleepDialog = false },
                contentAlignment = Alignment.Center
            ) {
                Surface(color = palette.surface, shape = RoundedCornerShape(16.dp)) {
                    Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Uyku Zamanlayıcısı", style = MaterialTheme.typography.titleLarge, color = palette.textPrimary)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(0 to "Kapalı", 15 to "15 dk", 30 to "30 dk", 60 to "60 dk", 90 to "90 dk").forEach { (min, lbl) ->
                                OutlinedButton(onClick = {
                                    onSetSleepTimer(min)
                                    showSleepDialog = false
                                }) { Text(lbl) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SecondaryMultiViewPane(
    url: String,
    title: String,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val exo = remember(url) {
        androidx.media3.exoplayer.ExoPlayer.Builder(context).build().apply {
            volume = 0f
            setMediaItem(androidx.media3.common.MediaItem.fromUri(url))
            prepare()
            playWhenReady = true
        }
    }
    DisposableEffect(exo) {
        onDispose {
            exo.stop()
            exo.release()
        }
    }
    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    player = exo
                }
            },
            modifier = Modifier.fillMaxSize()
        )
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(8.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xBB000000))
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(title, style = MaterialTheme.typography.labelSmall, color = Color.White, maxLines = 1)
            IconButton(onClick = onClose, modifier = Modifier.size(28.dp)) {
                Icon(Icons.Default.Close, contentDescription = "İkinci ekranı kapat", tint = Color.White, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
fun CastRouteButtonView(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val hasGms = remember(context) {
        runCatching {
            com.google.android.gms.common.GoogleApiAvailability.getInstance()
                .isGooglePlayServicesAvailable(context) == com.google.android.gms.common.ConnectionResult.SUCCESS
        }.getOrDefault(false)
    }
    if (!hasGms) return
    AndroidView(
        factory = { ctx ->
            MediaRouteButton(ctx).apply {
                runCatching { CastButtonFactory.setUpMediaRouteButton(ctx, this) }
            }
        },
        modifier = modifier.testTag("chromecast_route_button")
    )
}

@Composable
private fun PlayerHudActionButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDesc: String,
    onClick: () -> Unit,
    testTag: String
) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .tvFocusSurface(shape = CircleShape, baseBackground = Color(0x44FFFFFF), onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = contentDesc, tint = Color.White, modifier = Modifier.size(24.dp))
    }
}

@Composable
private fun PlayerToolPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .tvFocusSurface(
                shape = RoundedCornerShape(10.dp),
                baseBackground = Color(0x5522222A),
                onClick = onClick
            )
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(18.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = Color.White)
    }
}

private fun formatDuration(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return if (h > 0) {
        String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, s)
    } else {
        String.format(java.util.Locale.US, "%02d:%02d", m, s)
    }
}
