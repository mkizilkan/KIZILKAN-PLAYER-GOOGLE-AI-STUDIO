package com.example.ui.screens

import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.data.db.MediaItemEntity
import com.example.data.db.PlaylistEntity
import com.example.data.net.HttpClients
import com.example.ui.theme.LocalKizilkanPalette
import com.example.ui.tv.tvFocusSurface
import kotlinx.coroutines.launch

data class MultiViewSlotData(
    val item: MediaItemEntity,
    val resolvedUrl: String,
    val headers: Map<String, String>
)

@Composable
fun MultiViewScreen(
    playlists: List<PlaylistEntity>,
    activePlaylistId: String,
    onClose: () -> Unit,
    onQueryChannels: suspend (allPlaylists: Boolean, query: String) -> List<MediaItemEntity>,
    onResolveSlot: suspend (MediaItemEntity) -> MultiViewSlotData?,
    onExpandToFullscreen: (MediaItemEntity) -> Unit
) {
    val palette = LocalKizilkanPalette.current
    val scope = rememberCoroutineScope()

    var layoutCount by remember { mutableIntStateOf(2) } // 2 or 4
    var audioSlot by remember { mutableIntStateOf(0) }
    var slots by remember { mutableStateOf<List<MultiViewSlotData?>>(listOf(null, null, null, null)) }
    var pickerSlot by remember { mutableStateOf<Int?>(null) }
    var resolvingSlot by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(layoutCount) {
        if (audioSlot >= layoutCount) audioSlot = 0
    }

    BackHandler {
        if (pickerSlot != null) pickerSlot = null else onClose()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .testTag("multi_view_screen")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.surface.copy(alpha = 0.92f))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.testTag("mv_back_btn")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Geri",
                        tint = palette.textPrimary
                    )
                }
                Text(
                    text = "Çoklu Ekran",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = palette.textPrimary,
                    modifier = Modifier.weight(1f)
                )
                FilterChip(
                    selected = layoutCount == 2,
                    onClick = { layoutCount = 2 },
                    label = { Text("2 Ekran") },
                    leadingIcon = { Icon(Icons.Default.ViewAgenda, null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("mv_layout_2")
                )
                FilterChip(
                    selected = layoutCount == 4,
                    onClick = { layoutCount = 4 },
                    label = { Text("4 Ekran") },
                    leadingIcon = { Icon(Icons.Default.GridView, null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("mv_layout_4")
                )
            }

            // Grid area (2 side-by-side or 2x2)
            if (layoutCount == 2) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    for (idx in 0..1) {
                        MultiViewTile(
                            slotIndex = idx,
                            data = slots[idx],
                            isAudioActive = audioSlot == idx,
                            isResolving = resolvingSlot == idx,
                            onActivateAudio = { audioSlot = idx },
                            onPickChannel = { pickerSlot = idx },
                            onClear = {
                                slots = slots.toMutableList().also { it[idx] = null }
                            },
                            onExpand = { slots[idx]?.item?.let(onExpandToFullscreen) },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    for (row in 0..1) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            for (col in 0..1) {
                                val idx = row * 2 + col
                                MultiViewTile(
                                    slotIndex = idx,
                                    data = slots[idx],
                                    isAudioActive = audioSlot == idx,
                                    isResolving = resolvingSlot == idx,
                                    onActivateAudio = { audioSlot = idx },
                                    onPickChannel = { pickerSlot = idx },
                                    onClear = {
                                        slots = slots.toMutableList().also { it[idx] = null }
                                    },
                                    onExpand = { slots[idx]?.item?.let(onExpandToFullscreen) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                )
                            }
                        }
                    }
                }
            }
        }

        // Channel Picker Modal Overlay
        pickerSlot?.let { targetIdx ->
            MultiViewChannelPickerDialog(
                slotNumber = targetIdx + 1,
                playlists = playlists,
                activePlaylistId = activePlaylistId,
                onQueryChannels = onQueryChannels,
                onDismiss = { pickerSlot = null },
                onSelect = { item ->
                    pickerSlot = null
                    resolvingSlot = targetIdx
                    scope.launch {
                        val resolved = onResolveSlot(item)
                        if (resolved != null) {
                            slots = slots.toMutableList().also { it[targetIdx] = resolved }
                        }
                        resolvingSlot = null
                    }
                }
            )
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun MultiViewTile(
    slotIndex: Int,
    data: MultiViewSlotData?,
    isAudioActive: Boolean,
    isResolving: Boolean,
    onActivateAudio: () -> Unit,
    onPickChannel: () -> Unit,
    onClear: () -> Unit,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalKizilkanPalette.current
    val context = LocalContext.current
    val borderColor = if (isAudioActive && data != null) palette.primary else palette.border

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(palette.surface)
            .border(if (isAudioActive && data != null) 2.dp else 1.dp, borderColor, RoundedCornerShape(10.dp))
            .clickable {
                if (data == null) onPickChannel() else onActivateAudio()
            }
            .testTag("mv_slot_$slotIndex")
    ) {
        if (isResolving) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CircularProgressIndicator(color = palette.primary, modifier = Modifier.size(32.dp))
                Text("Bağlanıyor…", style = MaterialTheme.typography.labelMedium, color = palette.textSecondary)
            }
        } else if (data == null) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(palette.primarySoft),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Kanal ekle", tint = palette.primary)
                }
                Text(
                    text = "Ekran ${slotIndex + 1} • Kanal Seç",
                    style = MaterialTheme.typography.labelLarge,
                    color = palette.textSecondary
                )
            }
        } else {
            val exoPlayer = remember(data.resolvedUrl) {
                val dsFactory = OkHttpDataSource.Factory(HttpClients.mediaClient).apply {
                    if (data.headers.isNotEmpty()) setDefaultRequestProperties(data.headers)
                }
                val loadControl = DefaultLoadControl.Builder()
                    .setBufferDurationsMs(1500, 8000, 500, 1200)
                    .build()
                ExoPlayer.Builder(context)
                    .setMediaSourceFactory(DefaultMediaSourceFactory(dsFactory))
                    .setLoadControl(loadControl)
                    .build()
                    .apply {
                        setMediaItem(MediaItem.fromUri(data.resolvedUrl.toUri()))
                        playWhenReady = true
                        repeatMode = Player.REPEAT_MODE_OFF
                        prepare()
                    }
            }

            LaunchedEffect(exoPlayer, isAudioActive) {
                exoPlayer.volume = if (isAudioActive) 1f else 0f
            }

            DisposableEffect(exoPlayer) {
                onDispose {
                    runCatching { exoPlayer.release() }
                }
            }

            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        player = exoPlayer
                    }
                },
                update = { view ->
                    if (view.player !== exoPlayer) view.player = exoPlayer
                },
                modifier = Modifier.fillMaxSize()
            )

            // Top overlay badge + controls
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .background(Color.Black.copy(alpha = 0.62f))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = if (isAudioActive) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                    contentDescription = if (isAudioActive) "Ses açık" else "Sessiz",
                    tint = if (isAudioActive) palette.primary else Color.White.copy(alpha = 0.6f),
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = data.item.name,
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onPickChannel, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.SwapHoriz, "Kanal değiştir", tint = Color.White, modifier = Modifier.size(16.dp))
                }
                IconButton(onClick = onExpand, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Fullscreen, "Tam ekran", tint = Color.White, modifier = Modifier.size(16.dp))
                }
                IconButton(onClick = onClear, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Close, "Slotu kapat", tint = Color.White, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
private fun MultiViewChannelPickerDialog(
    slotNumber: Int,
    playlists: List<PlaylistEntity>,
    activePlaylistId: String,
    onQueryChannels: suspend (allPlaylists: Boolean, query: String) -> List<MediaItemEntity>,
    onDismiss: () -> Unit,
    onSelect: (MediaItemEntity) -> Unit
) {
    val palette = LocalKizilkanPalette.current
    var query by remember { mutableStateOf("") }
    var allPlaylistsMode by remember { mutableStateOf(true) }
    var results by remember { mutableStateOf<List<MediaItemEntity>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }

    val playlistNames = remember(playlists) { playlists.associate { it.id to it.name } }

    LaunchedEffect(query, allPlaylistsMode, activePlaylistId) {
        loading = true
        results = onQueryChannels(allPlaylistsMode, query)
        loading = false
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.78f))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = palette.surface,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, palette.border),
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .fillMaxHeight(0.84f)
                .clickable(enabled = false) {}
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Ekran $slotNumber için Kanal Seç",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, "Kapat", tint = palette.textPrimary)
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = allPlaylistsMode,
                        onClick = { allPlaylistsMode = true },
                        label = { Text("Tüm Listeler") }
                    )
                    FilterChip(
                        selected = !allPlaylistsMode,
                        onClick = { allPlaylistsMode = false },
                        label = { Text("Aktif Liste") }
                    )
                }

                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Canlı kanal ara…") },
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (loading) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = palette.primary)
                    }
                } else if (results.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("Canlı kanal bulunamadı.", color = palette.textSecondary)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(results, key = { "${it.playlistId}:${it.itemId}" }) { ch ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .tvFocusSurface(
                                        baseBackground = palette.surfaceElevated,
                                        onClick = { onSelect(ch) }
                                    )
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = ch.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${playlistNames[ch.playlistId] ?: "Liste"} • ${ch.categoryName}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = palette.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Icon(Icons.Default.Add, null, tint = palette.primary)
                            }
                        }
                    }
                }
            }
        }
    }
}
