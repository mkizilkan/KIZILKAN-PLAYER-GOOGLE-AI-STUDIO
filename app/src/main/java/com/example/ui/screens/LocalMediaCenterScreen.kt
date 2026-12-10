package com.example.ui.screens

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import coil.compose.AsyncImage
import com.example.data.media.LocalAudioQueueState
import com.example.data.media.LocalMediaFolder
import com.example.data.media.LocalMediaScanner
import com.example.data.prefs.PosterGridDensity
import com.example.ui.common.GridDensityCalculator
import com.example.ui.common.GridDensityQuickButton
import com.example.ui.player.CastRouteButtonView
import com.example.ui.theme.LocalIsTvMode
import com.example.ui.theme.LocalKizilkanPalette
import com.example.ui.tv.tvFocusSurface
import com.example.ui.viewmodel.LocalMediaEntry
import kotlinx.coroutines.delay

/**
 * Full-Suite Zero-Permission Local Media & Chromecast Center:
 * - Multi-file SAF video/audio selection (OpenMultipleDocuments)
 * - Zero-permission Android Photo Picker multi-select (PickMultipleVisualMedia)
 * - Zero-permission SAF folder linking & scanning (OpenDocumentTree — phone, SD, TV Box USB)
 * - Cached real video thumbnails + 4/8/12/16 density grid + one-tap Cast on every video/audio/photo
 * - Built-in Audio Queue + Mini Player (Prev/Play-Pause/Next/Shuffle/Repeat/Progress/Cast)
 * - Full-Screen Photo Viewer with Pinch-to-Zoom, D-Pad navigation, Slideshow (3/5/10s) & live Cast sync
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LocalMediaCenterScreen(
    files: List<LocalMediaEntry>,
    folders: List<LocalMediaFolder> = emptyList(),
    posterGridDensity: PosterGridDensity = PosterGridDensity.D4,
    isCastConnected: Boolean = false,
    castDeviceName: String = "",
    onSetPosterGridDensity: (PosterGridDensity) -> Unit = {},
    onClose: () -> Unit,
    onAddFiles: (List<LocalMediaEntry>) -> Unit,
    onAddFolderTree: (Uri) -> Unit = {},
    onRescanFolder: (Uri) -> Unit = {},
    onRemoveFolder: (Uri) -> Unit = {},
    onPlayLocal: (LocalMediaEntry) -> Unit,
    onCastLocalMedia: (LocalMediaEntry) -> Unit,
    onRemoveFile: (Uri) -> Unit = {}
) {
    BackHandler { onClose() }
    val palette = LocalKizilkanPalette.current
    val isTv = LocalIsTvMode.current
    val context = LocalContext.current

    var activeTab by remember { mutableStateOf("video") }
    var viewingPhotoIndex by remember { mutableIntStateOf(-1) }

    // Audio queue + lightweight Media3 ExoPlayer for seamless local music playback inside Media Center
    var audioQueue by remember { mutableStateOf(LocalAudioQueueState()) }
    var audioIsPlaying by remember { mutableStateOf(false) }
    var audioPosMs by remember { mutableLongStateOf(0L) }
    var audioDurMs by remember { mutableLongStateOf(0L) }

    val audioPlayer = remember(context) { ExoPlayer.Builder(context).build() }
    DisposableEffect(audioPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                audioIsPlaying = isPlaying
            }

            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) {
                    val nextIdx = audioQueue.nextIndex(System.currentTimeMillis().toInt())
                    if (nextIdx >= 0) {
                        audioQueue = audioQueue.copy(currentIndex = nextIdx)
                    } else {
                        audioIsPlaying = false
                    }
                }
            }
        }
        audioPlayer.addListener(listener)
        onDispose {
            audioPlayer.removeListener(listener)
            audioPlayer.stop()
            audioPlayer.release()
        }
    }

    LaunchedEffect(audioQueue.currentIndex, audioQueue.tracks.size) {
        val track = audioQueue.currentTrack
        if (track != null) {
            audioPlayer.setMediaItem(MediaItem.fromUri(track.uri))
            audioPlayer.prepare()
            audioPlayer.playWhenReady = true
        } else {
            audioPlayer.stop()
            audioPlayer.clearMediaItems()
            audioIsPlaying = false
        }
    }

    LaunchedEffect(audioIsPlaying) {
        while (audioIsPlaying) {
            audioPosMs = audioPlayer.currentPosition.coerceAtLeast(0L)
            audioDurMs = audioPlayer.duration.coerceAtLeast(0L)
            delay(500L)
        }
    }

    // Zero-permission multi-file SAF document picker (Video / Audio)
    val multiDocPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            val fallbackMime = if (activeTab == "audio") "audio/mpeg" else "video/mp4"
            val added = uris.map { uri ->
                runCatching {
                    context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                LocalMediaScanner.queryMeta(context.contentResolver, uri, fallbackMime)
            }
            onAddFiles(added)
        }
    }

    // Zero-permission official Android Photo Picker (multi-photo select — Google Play compliant)
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(30)) { uris ->
        if (uris.isNotEmpty()) {
            val added = uris.map { uri ->
                runCatching {
                    context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                LocalMediaScanner.queryMeta(context.contentResolver, uri, "image/jpeg")
            }
            onAddFiles(added)
            activeTab = "photo"
        }
    }

    // Zero-permission SAF Folder Picker (internal storage, SD card, TV Box USB drive)
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { treeUri ->
        if (treeUri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            onAddFolderTree(treeUri)
        }
    }

    val videoFiles = remember(files) {
        files.filter {
            it.mimeType.startsWith("video/", true) ||
                (!it.mimeType.startsWith("audio/", true) && !it.mimeType.startsWith("image/", true))
        }
    }
    val audioFiles = remember(files) { files.filter { it.mimeType.startsWith("audio/", true) } }
    val photoFiles = remember(files) { files.filter { it.mimeType.startsWith("image/", true) } }

    Box(modifier = Modifier.fillMaxSize()) {
        Surface(color = palette.background, modifier = Modifier.fillMaxSize().testTag("local_media_center_screen")) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = if (isTv) 24.dp else 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Header with Cast Button + Density Toggle
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        IconButton(onClick = onClose, modifier = Modifier.testTag("media_center_back")) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Geri", tint = palette.textPrimary)
                        }
                        Column {
                            Text(
                                "Yerel Medya Merkezi",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = palette.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                if (isCastConnected) "Chromecast Bağlı: $castDeviceName" else "İzinsiz SAF & Photo Picker • Chromecast Hazır",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isCastConnected) palette.success else palette.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (activeTab == "video" || activeTab == "photo") {
                            GridDensityQuickButton(posterGridDensity, onSetPosterGridDensity, isTv = isTv)
                        }
                        CastRouteButtonView(modifier = Modifier.size(44.dp))
                    }
                }

                // Action Toolbar: Multi-File, Photo Picker, Folder Scan
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Button(
                        onClick = {
                            val mimes = if (activeTab == "audio") arrayOf("audio/*") else arrayOf("video/*", "audio/*")
                            multiDocPicker.launch(mimes)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.testTag("media_center_pick_btn")
                    ) {
                        Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Dosya Seç", maxLines = 1)
                    }

                    OutlinedButton(
                        onClick = {
                            photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.testTag("media_center_photo_picker_btn")
                    ) {
                        Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Fotoğraf Seç", maxLines = 1)
                    }

                    OutlinedButton(
                        onClick = { folderPicker.launch(null) },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.testTag("media_center_folder_btn")
                    ) {
                        Icon(Icons.Default.CreateNewFolder, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Klasör Ekle", maxLines = 1)
                    }
                }

                // 4 Category Tabs
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        "video" to "Videolar (${videoFiles.size})",
                        "audio" to "Müzik (${audioFiles.size})",
                        "photo" to "Fotoğraflar (${photoFiles.size})",
                        "folders" to "Klasörler (${folders.size})"
                    ).forEach { (key, label) ->
                        FilterChip(
                            selected = activeTab == key,
                            onClick = { activeTab = key },
                            label = { Text(label, maxLines = 1) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = palette.primary,
                                selectedLabelColor = Color.White
                            ),
                            modifier = Modifier.testTag("media_tab_$key")
                        )
                    }
                }

                // Main Content Body
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when (activeTab) {
                        "video" -> {
                            if (videoFiles.isEmpty()) {
                                EmptyLocalMediaHint("Cihazınızdan veya USB/SD klasörünüzden birden fazla video seçip oynatabilir ve tek dokunuşla Chromecast'e yansıtabilirsiniz.")
                            } else {
                                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                                    val spec = GridDensityCalculator.calculate(
                                        availableWidthDp = maxWidth.value,
                                        availableHeightDp = maxHeight.value,
                                        density = posterGridDensity,
                                        isTvMode = isTv,
                                        isLiveCard = true
                                    )
                                    LazyVerticalGrid(
                                        columns = GridCells.Fixed(spec.columns),
                                        horizontalArrangement = Arrangement.spacedBy(spec.horizontalSpacing),
                                        verticalArrangement = Arrangement.spacedBy(spec.verticalSpacing),
                                        contentPadding = PaddingValues(bottom = 18.dp)
                                    ) {
                                        items(videoFiles, key = { it.uri.toString() }) { entry ->
                                            LocalVideoCard(
                                                entry = entry,
                                                isTv = isTv,
                                                isCastConnected = isCastConnected,
                                                onPlay = {
                                                    audioPlayer.pause()
                                                    onPlayLocal(entry)
                                                },
                                                onCast = { onCastLocalMedia(entry) },
                                                onRemove = { onRemoveFile(entry.uri) }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        "audio" -> {
                            if (audioFiles.isEmpty()) {
                                EmptyLocalMediaHint("Müzik veya ses dosyaları ekleyin; dahili kuyruk, karıştır/tekrarla ve tek tık Chromecast ses aktarımıyla dinleyin.")
                            } else {
                                LazyColumn(
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    contentPadding = PaddingValues(bottom = 18.dp)
                                ) {
                                    itemsIndexed(audioFiles, key = { _, it -> it.uri.toString() }) { index, entry ->
                                        val isCurrent = audioQueue.currentTrack?.uri == entry.uri
                                        Card(
                                            colors = CardDefaults.cardColors(
                                                containerColor = if (isCurrent) palette.primarySoft else palette.surface
                                            ),
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .let { m ->
                                                    if (isTv) {
                                                        m.tvFocusSurface(
                                                            selected = isCurrent,
                                                            baseBackground = if (isCurrent) palette.primarySoft else palette.surface,
                                                            onClick = {
                                                                audioQueue = audioQueue.copy(tracks = audioFiles, currentIndex = index)
                                                            }
                                                        )
                                                    } else {
                                                        m.clickable {
                                                            audioQueue = audioQueue.copy(tracks = audioFiles, currentIndex = index)
                                                        }
                                                    }
                                                }
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(40.dp)
                                                        .clip(CircleShape)
                                                        .background(if (isCurrent) palette.primary else palette.surfaceElevated),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(
                                                        if (isCurrent && audioIsPlaying) Icons.Default.Pause else Icons.Default.AudioFile,
                                                        contentDescription = null,
                                                        tint = Color.White,
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                }
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        entry.name,
                                                        style = MaterialTheme.typography.titleSmall,
                                                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                                        color = palette.textPrimary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    val sizeLabel = LocalMediaScanner.formatFileSize(entry.sizeBytes)
                                                    Text(
                                                        listOf(entry.mimeType, sizeLabel).filter { it.isNotBlank() }.joinToString(" • "),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = palette.textSecondary,
                                                        maxLines = 1
                                                    )
                                                }
                                                IconButton(
                                                    onClick = { onCastLocalMedia(entry) },
                                                    modifier = Modifier.testTag("cast_local_audio_${entry.uri.hashCode()}")
                                                ) {
                                                    Icon(
                                                        if (isCastConnected) Icons.Default.CastConnected else Icons.Default.Cast,
                                                        contentDescription = "TV'ye Aktar",
                                                        tint = if (isCastConnected) palette.success else palette.primary
                                                    )
                                                }
                                                IconButton(
                                                    onClick = { onRemoveFile(entry.uri) },
                                                    modifier = Modifier.testTag("remove_local_media_${entry.uri.hashCode()}")
                                                ) {
                                                    Icon(Icons.Default.Delete, contentDescription = "Kaldır", tint = palette.danger)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        "photo" -> {
                            if (photoFiles.isEmpty()) {
                                EmptyLocalMediaHint("Fotoğraf Seç (Photo Picker) veya Klasör Ekle ile fotoğraflarınızı ekleyin; tam ekran yakınlaştırma, slayt gösterisi ve TV'ye canlı yansıtma kullanın.")
                            } else {
                                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                                    val spec = GridDensityCalculator.calculate(
                                        availableWidthDp = maxWidth.value,
                                        availableHeightDp = maxHeight.value,
                                        density = posterGridDensity,
                                        isTvMode = isTv,
                                        isLiveCard = false
                                    )
                                    LazyVerticalGrid(
                                        columns = GridCells.Fixed(spec.columns),
                                        horizontalArrangement = Arrangement.spacedBy(spec.horizontalSpacing),
                                        verticalArrangement = Arrangement.spacedBy(spec.verticalSpacing),
                                        contentPadding = PaddingValues(bottom = 18.dp)
                                    ) {
                                        itemsIndexed(photoFiles, key = { _, it -> it.uri.toString() }) { idx, entry ->
                                            Card(
                                                colors = CardDefaults.cardColors(containerColor = palette.surface),
                                                shape = RoundedCornerShape(12.dp),
                                                modifier = Modifier.let { m ->
                                                    if (isTv) {
                                                        m.tvFocusSurface(baseBackground = palette.surface, onClick = { viewingPhotoIndex = idx })
                                                    } else {
                                                        m.clickable { viewingPhotoIndex = idx }
                                                    }
                                                }
                                            ) {
                                                Column {
                                                    AsyncImage(
                                                        model = entry.uri,
                                                        contentDescription = entry.name,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxWidth().aspectRatio(1f)
                                                    )
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.SpaceBetween
                                                    ) {
                                                        Text(
                                                            entry.name,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = palette.textPrimary,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                        IconButton(
                                                            onClick = { onCastLocalMedia(entry) },
                                                            modifier = Modifier.size(28.dp)
                                                        ) {
                                                            Icon(Icons.Default.Cast, contentDescription = "TV'ye Aktar", tint = palette.primary, modifier = Modifier.size(15.dp))
                                                        }
                                                        IconButton(
                                                            onClick = { onRemoveFile(entry.uri) },
                                                            modifier = Modifier.size(28.dp).testTag("remove_local_media_${entry.uri.hashCode()}")
                                                        ) {
                                                            Icon(Icons.Default.Delete, contentDescription = "Kaldır", tint = palette.danger, modifier = Modifier.size(15.dp))
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        "folders" -> {
                            if (folders.isEmpty()) {
                                EmptyLocalMediaHint("Henüz bağlı klasör yok. 'Klasör Ekle' ile cihaz hafızası, SD kart veya TV Box USB klasörünü tek seferde tarayın.")
                            } else {
                                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    itemsIndexed(folders, key = { _, it -> it.treeUri.toString() }) { _, folder ->
                                        Card(
                                            colors = CardDefaults.cardColors(containerColor = palette.surface),
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(14.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                                            ) {
                                                Icon(Icons.Default.Folder, contentDescription = null, tint = palette.primary, modifier = Modifier.size(28.dp))
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(folder.displayName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = palette.textPrimary, maxLines = 1)
                                                    Text("${folder.itemCount} medya dosyası", style = MaterialTheme.typography.labelSmall, color = palette.textSecondary)
                                                }
                                                IconButton(onClick = { onRescanFolder(folder.treeUri) }) {
                                                    Icon(Icons.Default.Refresh, contentDescription = "Yeniden Tara", tint = palette.primary)
                                                }
                                                IconButton(onClick = { onRemoveFolder(folder.treeUri) }) {
                                                    Icon(Icons.Default.Delete, contentDescription = "Klasörü Kaldır", tint = palette.danger)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Built-In Local Audio Queue Mini Player Bar
                audioQueue.currentTrack?.let { current ->
                    Surface(
                        color = palette.surfaceElevated,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp)
                            .testTag("local_audio_mini_player")
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(current.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        "${audioQueue.currentIndex + 1} / ${audioQueue.tracks.size}  •  ${formatTimeMs(audioPosMs)} / ${formatTimeMs(audioDurMs)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = palette.textSecondary
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(onClick = { audioQueue = audioQueue.copy(shuffle = !audioQueue.shuffle) }) {
                                        Icon(Icons.Default.Shuffle, contentDescription = "Karıştır", tint = if (audioQueue.shuffle) palette.primary else palette.textSecondary, modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(onClick = {
                                        val prev = audioQueue.previousIndex()
                                        if (prev >= 0) audioQueue = audioQueue.copy(currentIndex = prev)
                                    }) {
                                        Icon(Icons.Default.SkipPrevious, contentDescription = "Önceki", tint = Color.White)
                                    }
                                    IconButton(onClick = {
                                        if (audioIsPlaying) audioPlayer.pause() else audioPlayer.play()
                                    }) {
                                        Icon(if (audioIsPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, contentDescription = "Oynat/Duraklat", tint = palette.primary)
                                    }
                                    IconButton(onClick = {
                                        val next = audioQueue.nextIndex(System.currentTimeMillis().toInt())
                                        if (next >= 0) audioQueue = audioQueue.copy(currentIndex = next)
                                    }) {
                                        Icon(Icons.Default.SkipNext, contentDescription = "Sonraki", tint = Color.White)
                                    }
                                    IconButton(onClick = { audioQueue = audioQueue.copy(repeatAll = !audioQueue.repeatAll) }) {
                                        Icon(Icons.Default.Repeat, contentDescription = "Tekrarla", tint = if (audioQueue.repeatAll) palette.primary else palette.textSecondary, modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(onClick = { onCastLocalMedia(current) }) {
                                        Icon(Icons.Default.Cast, contentDescription = "TV'ye Aktar", tint = if (isCastConnected) palette.success else palette.primary, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                            if (audioDurMs > 0L) {
                                LinearProgressIndicator(
                                    progress = { (audioPosMs.toFloat() / audioDurMs.toFloat()).coerceIn(0f, 1f) },
                                    color = palette.primary,
                                    trackColor = palette.border,
                                    modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp))
                                )
                            }
                        }
                    }
                }
            }
        }

        // Full-Screen Photo Viewer + Slideshow + Live Chromecast Sync
        if (viewingPhotoIndex in photoFiles.indices) {
            FullScreenPhotoSlideshowOverlay(
                photos = photoFiles,
                initialIndex = viewingPhotoIndex,
                isCastConnected = isCastConnected,
                onDismiss = { viewingPhotoIndex = -1 },
                onCastPhoto = onCastLocalMedia
            )
        }
    }
}

@Composable
private fun LocalVideoCard(
    entry: LocalMediaEntry,
    isTv: Boolean,
    isCastConnected: Boolean,
    onPlay: () -> Unit,
    onCast: () -> Unit,
    onRemove: () -> Unit
) {
    val palette = LocalKizilkanPalette.current
    val context = LocalContext.current
    var thumb by remember(entry.uri) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(entry.uri) {
        thumb = LocalMediaScanner.loadVideoThumbnail(context, entry.uri)
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = palette.surface),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .let { m ->
                if (isTv) m.tvFocusSurface(baseBackground = palette.surface, onClick = onPlay)
                else m.clickable(onClick = onPlay)
            }
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .background(palette.background),
                contentAlignment = Alignment.Center
            ) {
                val bmp = thumb
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = entry.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(Icons.Default.VideoFile, contentDescription = null, tint = palette.primary.copy(alpha = 0.7f), modifier = Modifier.size(34.dp))
                }
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color(0x99000000)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = "Oynat", tint = Color.White, modifier = Modifier.size(22.dp))
                }
                val sizeText = LocalMediaScanner.formatFileSize(entry.sizeBytes)
                if (sizeText.isNotBlank()) {
                    Surface(
                        color = Color(0xCC000000),
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp)
                    ) {
                        Text(sizeText, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall, color = Color.White)
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    entry.name,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = onCast,
                    modifier = Modifier.size(32.dp).testTag("cast_local_video_${entry.uri.hashCode()}")
                ) {
                    Icon(
                        if (isCastConnected) Icons.Default.CastConnected else Icons.Default.Cast,
                        contentDescription = "TV'ye Aktar",
                        tint = if (isCastConnected) palette.success else palette.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = onRemove,
                    modifier = Modifier.size(32.dp).testTag("remove_local_media_${entry.uri.hashCode()}")
                ) {
                    Icon(Icons.Default.Delete, contentDescription = "Kaldır", tint = palette.danger, modifier = Modifier.size(17.dp))
                }
            }
        }
    }
}

@Composable
private fun FullScreenPhotoSlideshowOverlay(
    photos: List<LocalMediaEntry>,
    initialIndex: Int,
    isCastConnected: Boolean,
    onDismiss: () -> Unit,
    onCastPhoto: (LocalMediaEntry) -> Unit
) {
    BackHandler { onDismiss() }
    val palette = LocalKizilkanPalette.current
    var currentIndex by remember { mutableIntStateOf(initialIndex.coerceIn(0, photos.lastIndex)) }
    var scale by remember(currentIndex) { mutableFloatStateOf(1f) }
    var offset by remember(currentIndex) { mutableStateOf(Offset.Zero) }
    var slideshowActive by remember { mutableStateOf(false) }
    var slideshowSec by remember { mutableIntStateOf(5) }
    var syncCastOnSlide by remember { mutableStateOf(isCastConnected) }

    val activePhoto = photos[currentIndex]

    // Auto-advance slideshow timer + live Cast sync
    LaunchedEffect(slideshowActive, slideshowSec, currentIndex, syncCastOnSlide) {
        if (slideshowActive && photos.size > 1) {
            delay(slideshowSec * 1000L)
            val next = (currentIndex + 1) % photos.size
            currentIndex = next
            if (syncCastOnSlide && isCastConnected) {
                onCastPhoto(photos[next])
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown) {
                    when (ev.key) {
                        Key.DirectionRight -> {
                            currentIndex = (currentIndex + 1) % photos.size
                            if (syncCastOnSlide && isCastConnected) onCastPhoto(photos[currentIndex])
                            true
                        }
                        Key.DirectionLeft -> {
                            currentIndex = if (currentIndex > 0) currentIndex - 1 else photos.lastIndex
                            if (syncCastOnSlide && isCastConnected) onCastPhoto(photos[currentIndex])
                            true
                        }
                        else -> false
                    }
                } else false
            }
            .pointerInput(currentIndex) {
                detectTransformGestures { _, pan, zoom, _ ->
                    scale = (scale * zoom).coerceIn(1f, 5f)
                    offset = if (scale > 1f) offset + pan else Offset.Zero
                }
            }
            .testTag("photo_slideshow_overlay")
    ) {
        AsyncImage(
            model = activePhoto.uri,
            contentDescription = activePhoto.name,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = scale,
                    scaleY = scale,
                    translationX = offset.x,
                    translationY = offset.y
                )
        )

        // Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0x99000000))
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .align(Alignment.TopCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onDismiss) {
                Icon(Icons.Default.Close, contentDescription = "Kapat", tint = Color.White)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(activePhoto.name, color = Color.White, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${currentIndex + 1} / ${photos.size}", color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelSmall)
            }
            Button(
                onClick = {
                    syncCastOnSlide = true
                    onCastPhoto(activePhoto)
                },
                colors = ButtonDefaults.buttonColors(containerColor = palette.primary)
            ) {
                Icon(Icons.Default.Cast, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("TV'ye Aktar")
            }
        }

        // Bottom Slideshow & Navigation Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xAA000000))
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .align(Alignment.BottomCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                enabled = photos.size > 1,
                onClick = {
                    currentIndex = if (currentIndex > 0) currentIndex - 1 else photos.lastIndex
                    if (syncCastOnSlide && isCastConnected) onCastPhoto(photos[currentIndex])
                }
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Önceki Fotoğraf", tint = Color.White)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = { slideshowActive = !slideshowActive },
                    colors = ButtonDefaults.buttonColors(containerColor = if (slideshowActive) palette.primary else palette.surfaceElevated),
                    modifier = Modifier.testTag("photo_slideshow_toggle_btn")
                ) {
                    Icon(if (slideshowActive) Icons.Default.Pause else Icons.Default.Slideshow, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (slideshowActive) "Slaytı Durdur" else "Slayt Başlat")
                }

                listOf(3, 5, 10).forEach { sec ->
                    Surface(
                        color = if (slideshowSec == sec) palette.primary else Color(0x44FFFFFF),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.clickable { slideshowSec = sec }
                    ) {
                        Text(
                            "${sec}sn",
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            IconButton(
                enabled = photos.size > 1,
                onClick = {
                    currentIndex = (currentIndex + 1) % photos.size
                    if (syncCastOnSlide && isCastConnected) onCastPhoto(photos[currentIndex])
                }
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Sonraki Fotoğraf", tint = Color.White)
            }
        }
    }
}

@Composable
private fun EmptyLocalMediaHint(message: String) {
    val palette = LocalKizilkanPalette.current
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(message, style = MaterialTheme.typography.bodyMedium, color = palette.textSecondary)
    }
}

private fun formatTimeMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return "%02d:%02d".format(mins, secs)
}
