package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChildCare
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.db.ProfileEntity
import com.example.data.db.ProxyEntity
import com.example.data.db.WatchStatEntity
import com.example.data.iptv.StreamHealthStatus
import com.example.ui.theme.LocalKizilkanPalette
import com.example.ui.tv.RemoteKeyDispatcher
import com.example.ui.viewmodel.LocalMediaEntry

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MediaCenterScreen(
    files: List<LocalMediaEntry>,
    onClose: () -> Unit,
    onAddFile: (LocalMediaEntry) -> Unit,
    onPlayLocal: (LocalMediaEntry) -> Unit,
    onCastLocalPhoto: (LocalMediaEntry) -> Unit,
    onRemoveFile: (Uri) -> Unit = {}
) {
    BackHandler { onClose() }
    val palette = LocalKizilkanPalette.current
    val context = LocalContext.current
    var activeTab by remember { mutableStateOf("video") }
    var viewingPhoto by remember { mutableStateOf<LocalMediaEntry?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            var displayName = uri.lastPathSegment ?: "Yerel Dosya"
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) displayName = c.getString(0) ?: displayName
            }
            val mime = context.contentResolver.getType(uri) ?: when (activeTab) {
                "audio" -> "audio/*"
                "photo" -> "image/jpeg"
                else -> "video/mp4"
            }
            onAddFile(LocalMediaEntry(uri, displayName, mime))
        }
    }

    val filtered = remember(files, activeTab) {
        files.filter {
            when (activeTab) {
                "audio" -> it.mimeType.startsWith("audio/", true)
                "photo" -> it.mimeType.startsWith("image/", true)
                else -> it.mimeType.startsWith("video/", true) || (!it.mimeType.startsWith("audio/", true) && !it.mimeType.startsWith("image/", true))
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Surface(color = palette.background, modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onClose, modifier = Modifier.testTag("media_center_back")) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Geri", tint = palette.textPrimary)
                        }
                        Text("Medya Merkezi (SAF)", style = MaterialTheme.typography.headlineSmall, color = palette.textPrimary)
                    }
                    Button(
                        onClick = {
                            val mimeFilter = when (activeTab) {
                                "audio" -> arrayOf("audio/*")
                                "photo" -> arrayOf("image/*")
                                else -> arrayOf("video/*")
                            }
                            picker.launch(mimeFilter)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                        modifier = Modifier.testTag("media_center_pick_btn")
                    ) {
                        Icon(Icons.Default.FolderOpen, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Seç")
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("video" to "Videolar", "audio" to "Müzik / Ses", "photo" to "Fotoğraflar").forEach { (key, label) ->
                        FilterChip(
                            selected = activeTab == key,
                            onClick = { activeTab = key },
                            label = { Text(label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = palette.primary,
                                selectedLabelColor = Color.White
                            ),
                            modifier = Modifier.testTag("media_tab_$key")
                        )
                    }
                }

                if (filtered.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            "Depolama izni gerekmeden cihazınızdan video, ses veya fotoğraf seçip oynatabilir ve Chromecast'e aktarabilirsiniz.",
                            color = palette.textSecondary
                        )
                    }
                } else if (activeTab == "photo") {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 130.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 24.dp)
                    ) {
                        items(filtered, key = { it.uri.toString() }) { entry ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = palette.surface),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.clickable { viewingPhoto = entry }
                            ) {
                                Column {
                                    AsyncImage(
                                        model = entry.uri,
                                        contentDescription = entry.name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxWidth().aspectRatio(1f)
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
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
                                            onClick = { onRemoveFile(entry.uri) },
                                            modifier = Modifier.size(32.dp).testTag("remove_local_media_${entry.uri.hashCode()}")
                                        ) {
                                            Icon(Icons.Default.Delete, contentDescription = "Kaldır", tint = palette.danger, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
                        items(filtered, key = { it.uri.toString() }) { entry ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = palette.surface),
                                modifier = Modifier.fillMaxWidth().clickable { onPlayLocal(entry) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Icon(
                                        if (activeTab == "audio") Icons.Default.AudioFile else Icons.Default.VideoFile,
                                        contentDescription = null,
                                        tint = palette.primary
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(entry.name, style = MaterialTheme.typography.titleSmall, color = palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(entry.mimeType, style = MaterialTheme.typography.labelSmall, color = palette.textSecondary)
                                    }
                                    Icon(Icons.Default.PlayArrow, contentDescription = "Oynat", tint = palette.primary)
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
        }

        // Full-Screen Pinch-to-Zoom Photo Viewer Overlay
        viewingPhoto?.let { photo ->
            PhotoViewerOverlay(
                entry = photo,
                onDismiss = { viewingPhoto = null },
                onCastPhoto = { onCastLocalPhoto(photo) }
            )
        }
    }
}

@Composable
private fun PhotoViewerOverlay(
    entry: LocalMediaEntry,
    onDismiss: () -> Unit,
    onCastPhoto: () -> Unit
) {
    BackHandler { onDismiss() }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    scale = (scale * zoom).coerceIn(1f, 5f)
                    offset = if (scale > 1f) offset + pan else Offset.Zero
                }
            }
    ) {
        AsyncImage(
            model = entry.uri,
            contentDescription = entry.name,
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
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(12.dp)
                .align(Alignment.TopCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onDismiss) {
                Icon(Icons.Default.Close, contentDescription = "Kapat", tint = Color.White)
            }
            Text(entry.name, color = Color.White, style = MaterialTheme.typography.titleSmall, maxLines = 1, modifier = Modifier.weight(1f))
            Button(onClick = onCastPhoto) {
                Icon(Icons.Default.Cast, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("TV'ye Aktar")
            }
        }
    }
}

@Composable
fun ProfileSelectScreen(
    profiles: List<ProfileEntity>,
    activeProfileId: String,
    isStartupGate: Boolean = false,
    onExitApp: () -> Unit = {},
    onClose: () -> Unit,
    onSelectProfile: (String) -> Unit,
    onCreateProfile: (name: String, isChild: Boolean, pin: String?) -> Unit,
    onSetProfilePin: (profileId: String, newPin: String) -> Unit = { _, _ -> },
    onRemoveProfilePin: (profileId: String) -> Unit = {},
    onVerifyProfilePin: (ProfileEntity, String) -> Boolean = { _, _ -> true },
    onVerifyProfileRecoveryCode: (ProfileEntity, String) -> Boolean = { _, _ -> false },
    onDeleteProfile: (String) -> Unit
) {
    BackHandler {
        if (isStartupGate) onExitApp() else onClose()
    }
    DisposableEffect(Unit) {
        RemoteKeyDispatcher.isTextInputFocused = true
        onDispose { RemoteKeyDispatcher.isTextInputFocused = false }
    }
    val palette = LocalKizilkanPalette.current
    var newName by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var newPinError by remember { mutableStateOf("") }
    var isChild by remember { mutableStateOf(false) }

    var unlockTarget by remember { mutableStateOf<Pair<ProfileEntity, String>?>(null) } // profile to action ("switch" | "manage_pin" | "delete")
    var pinManageTarget by remember { mutableStateOf<ProfileEntity?>(null) }

    val avatarColors = listOf(Color(0xFFE50914), Color(0xFF0072D2), Color(0xFF10B981), Color(0xFFF59E0B), Color(0xFF8B5CF6))

    Surface(color = palette.background, modifier = Modifier.fillMaxSize().testTag(if (isStartupGate) "startup_profile_gate" else "profile_select_screen")) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!isStartupGate) {
                    IconButton(onClick = onClose, modifier = Modifier.testTag("profile_select_back")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Geri", tint = palette.textPrimary)
                    }
                }
                Text("Kim İzliyor?", style = MaterialTheme.typography.headlineMedium, color = palette.textPrimary)
            }

            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 152.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(profiles, key = { it.id }) { prof ->
                    val active = prof.id == activeProfileId
                    val isLocked = prof.pinHash.isNotBlank()
                    val color = avatarColors[Math.floorMod(prof.id.hashCode(), avatarColors.size)]
                    Card(
                        colors = CardDefaults.cardColors(containerColor = if (active) palette.primarySoft else palette.surface),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .clickable {
                                if (isLocked && (!active || isStartupGate)) {
                                    unlockTarget = prof to "switch"
                                } else {
                                    onSelectProfile(prof.id)
                                    if (!isStartupGate) onClose()
                                }
                            }
                            .testTag("profile_card_${prof.id}")
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier.size(64.dp).clip(CircleShape).background(color),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    if (prof.isChild) Icons.Default.ChildCare else Icons.Default.Person,
                                    contentDescription = prof.name,
                                    tint = Color.White,
                                    modifier = Modifier.size(34.dp)
                                )
                            }
                            Text(prof.name, style = MaterialTheme.typography.titleMedium, color = Color.White, fontWeight = FontWeight.Bold)
                            Text(
                                buildString {
                                    append(if (prof.isChild) "Çocuk Profili" else if (active) "Aktif Profil" else "Standart")
                                    if (isLocked) append(" • Şifreli")
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isLocked) palette.warning else palette.textSecondary
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        if (isLocked) {
                                            unlockTarget = prof to "manage_pin"
                                        } else {
                                            pinManageTarget = prof
                                        }
                                    },
                                    modifier = Modifier.testTag("profile_pin_btn_${prof.id}")
                                ) {
                                    Text(if (isLocked) "Şifre" else "Şifre Koy", style = MaterialTheme.typography.labelSmall)
                                }
                                if (prof.id != "default" && profiles.size > 1) {
                                    IconButton(
                                        onClick = {
                                            if (isLocked) unlockTarget = prof to "delete" else onDeleteProfile(prof.id)
                                        },
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(Icons.Default.Delete, contentDescription = "Profili Sil", tint = palette.danger, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }

                item(span = { GridItemSpan(maxLineSpan) }) {
                    Card(colors = CardDefaults.cardColors(containerColor = palette.surface), shape = RoundedCornerShape(14.dp)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = newName,
                            onValueChange = { newName = it },
                            label = { Text("Yeni Profil Adı") },
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("profile_new_name")
                        )
                        Button(
                            onClick = {
                                if (newName.isNotBlank()) {
                                    if (newPin.isNotBlank()) {
                                        val err = com.example.data.security.ProfileSecurityManager.pinValidationError(newPin)
                                        if (err != null) {
                                            newPinError = err
                                            return@Button
                                        }
                                    }
                                    onCreateProfile(newName.trim(), isChild, newPin.trim().ifBlank { null })
                                    newName = ""
                                    newPin = ""
                                    newPinError = ""
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                            modifier = Modifier.testTag("profile_create_btn")
                        ) {
                            Icon(Icons.Default.PersonAdd, contentDescription = "Profil Ekle")
                        }
                    }
                    OutlinedTextField(
                        value = newPin,
                        onValueChange = { raw ->
                            newPin = raw.filter { it in '0'..'9' }.take(com.example.data.security.ProfileSecurityManager.MAX_PIN_LENGTH)
                            newPinError = ""
                        },
                        label = { Text("Profil Şifresi (İsteğe bağlı, 4–12 rakam)") },
                        singleLine = true,
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                            keyboardType = androidx.compose.ui.text.input.KeyboardType.NumberPassword
                        ),
                        modifier = Modifier.fillMaxWidth().testTag("profile_new_pin_input")
                    )
                    if (newPinError.isNotBlank()) {
                        Text(newPinError, style = MaterialTheme.typography.labelSmall, color = palette.danger)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Çocuk Profili (Otomatik Filtre)", style = MaterialTheme.typography.bodySmall, color = palette.textPrimary)
                        Switch(checked = isChild, onCheckedChange = { isChild = it })
                    }
                }
            }
                }
            }
        }
    }

    unlockTarget?.let { (prof, action) ->
        ProfilePinUnlockDialog(
            profile = prof,
            actionTitle = when (action) {
                "manage_pin" -> "Şifre Ayarları"
                "delete" -> "Profili Sil"
                else -> "Profile Geçiş"
            },
            onVerifyPin = { input -> onVerifyProfilePin(prof, input) },
            onVerifyRecoveryCode = { input -> onVerifyProfileRecoveryCode(prof, input) },
            onUnlocked = {
                unlockTarget = null
                when (action) {
                    "switch" -> {
                        onSelectProfile(prof.id)
                        if (!isStartupGate) onClose()
                    }
                    "manage_pin" -> pinManageTarget = prof
                    "delete" -> onDeleteProfile(prof.id)
                }
            },
            onResetPinWithNew = { freshPin -> onSetProfilePin(prof.id, freshPin) },
            onRemovePin = { onRemoveProfilePin(prof.id) },
            onDismiss = { unlockTarget = null }
        )
    }

    pinManageTarget?.let { prof ->
        ProfilePinManageDialog(
            profile = prof,
            onSetPin = { freshPin -> onSetProfilePin(prof.id, freshPin) },
            onRemovePin = { onRemoveProfilePin(prof.id) },
            onDismiss = { pinManageTarget = null }
        )
    }
}

@Composable
fun StatsScreen(
    stats: List<WatchStatEntity>,
    onClose: () -> Unit,
    onClearStats: () -> Unit
) {
    BackHandler { onClose() }
    val palette = LocalKizilkanPalette.current
    val totalSec = stats.sumOf { it.totalWatchSec }
    val totalHours = totalSec / 3600L
    val totalMins = (totalSec % 3600L) / 60L
    val totalPlays = stats.sumOf { it.playCount }

    val byCategory = remember(stats) {
        stats.groupBy { it.categoryName.ifBlank { it.kind.uppercase() } }
            .mapValues { (_, list) -> list.sumOf { it.totalWatchSec } }
            .entries
            .sortedByDescending { it.value }
            .take(8)
    }

    Surface(color = palette.background, modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onClose, modifier = Modifier.testTag("stats_back")) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Geri", tint = palette.textPrimary)
                        }
                        Text("İzleme İstatistikleri", style = MaterialTheme.typography.headlineSmall, color = palette.textPrimary)
                    }
                    if (stats.isNotEmpty()) {
                        OutlinedButton(onClick = onClearStats) { Text("Sıfırla") }
                    }
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Card(colors = CardDefaults.cardColors(containerColor = palette.primarySoft), modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp)) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text("Toplam Süre", style = MaterialTheme.typography.labelMedium, color = palette.textSecondary)
                            Text("${totalHours}s ${totalMins}dk", style = MaterialTheme.typography.headlineMedium, color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }
                    Card(colors = CardDefaults.cardColors(containerColor = palette.surface), modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp)) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text("Toplam Oynatma", style = MaterialTheme.typography.labelMedium, color = palette.textSecondary)
                            Text("$totalPlays", style = MaterialTheme.typography.headlineMedium, color = palette.primary, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            if (stats.isEmpty()) {
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = palette.surface), shape = RoundedCornerShape(14.dp)) {
                        Column(modifier = Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.BarChart, contentDescription = null, tint = palette.primary, modifier = Modifier.size(36.dp))
                            Text("Henüz izleme verisi birikmedi", style = MaterialTheme.typography.titleMedium, color = palette.textPrimary)
                            Text("Kanal, film veya dizi izledikçe izleme süreniz ve favori kategorileriniz burada görünür.", style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
                        }
                    }
                }
            } else {
                if (byCategory.isNotEmpty()) {
                    item {
                        Text("KATEGORİ DAĞILIMI", style = MaterialTheme.typography.labelLarge, color = palette.primary)
                    }
                    items(byCategory) { (cat, secs) ->
                        Card(colors = CardDefaults.cardColors(containerColor = palette.surface), shape = RoundedCornerShape(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(cat, style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
                                Text("${secs / 60} dk", style = MaterialTheme.typography.labelMedium, color = palette.primary)
                            }
                        }
                    }
                }

                item {
                    Spacer(Modifier.height(6.dp))
                    Text("EN ÇOK İZLENENLER", style = MaterialTheme.typography.labelLarge, color = palette.primary)
                }
                items(stats.take(25), key = { it.id }) { st ->
                    Card(colors = CardDefaults.cardColors(containerColor = palette.surface), shape = RoundedCornerShape(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(st.itemName, style = MaterialTheme.typography.titleSmall, color = palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${st.categoryName} • ${st.playCount} kez", style = MaterialTheme.typography.labelSmall, color = palette.textSecondary)
                            }
                            Text("${(st.totalWatchSec / 60).coerceAtLeast(1)} dk", style = MaterialTheme.typography.labelMedium, color = palette.primary)
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProxyAndHealthScreen(
    proxies: List<ProxyEntity>,
    healthMap: Map<String, StreamHealthStatus>,
    isTestingProxies: Boolean,
    isTestingHealth: Boolean,
    onClose: () -> Unit,
    onImportProxies: (String) -> Unit,
    onTestProxies: () -> Unit,
    onClearProxies: () -> Unit,
    onRunStreamHealthCheck: () -> Unit
) {
    BackHandler { onClose() }
    DisposableEffect(Unit) {
        RemoteKeyDispatcher.isTextInputFocused = true
        onDispose { RemoteKeyDispatcher.isTextInputFocused = false }
    }
    val palette = LocalKizilkanPalette.current
    var proxyInput by remember { mutableStateOf("") }

    Surface(color = palette.background, modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onClose, modifier = Modifier.testTag("proxy_health_back")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Geri", tint = palette.textPrimary)
                    }
                    Text("Ağ Proxy & Yayın Sağlık Kontrolü", style = MaterialTheme.typography.headlineSmall, color = palette.textPrimary)
                }
            }

            // Stream Health Section
            item {
                Card(colors = CardDefaults.cardColors(containerColor = palette.surface), shape = RoundedCornerShape(14.dp)) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.HealthAndSafety, contentDescription = null, tint = palette.primary)
                            Text("Aktif Liste Yayın Sağlık Testi", style = MaterialTheme.typography.titleMedium, color = palette.textPrimary)
                        }
                        Text(
                            "Aktif listedeki ilk 40 kanalın erişilebilirliğini ve gecikme süresini paralel olarak kontrol eder.",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textSecondary
                        )
                        val okCount = healthMap.values.count { it.isHealthy }
                        val deadCount = healthMap.values.count { !it.isHealthy }
                        if (healthMap.isNotEmpty()) {
                            Text("Sonuç: $okCount Çalışıyor • $deadCount Erişilemiyor", style = MaterialTheme.typography.labelLarge, color = palette.primary)
                        }
                        Button(
                            onClick = onRunStreamHealthCheck,
                            enabled = !isTestingHealth,
                            colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                            modifier = Modifier.testTag("run_health_check_btn")
                        ) {
                            Icon(Icons.Default.Speed, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(if (isTestingHealth) "Kontrol Ediliyor…" else "Yayın Sağlığını Test Et")
                        }
                    }
                }
            }

            // Proxy Pool Section
            item {
                Card(colors = CardDefaults.cardColors(containerColor = palette.surface), shape = RoundedCornerShape(14.dp)) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        val workingCount = proxies.count { it.isWorking }
                        Text("HTTP / SOCKS Proxy Havuzu (${proxies.size} kayıtlı, $workingCount aktif)", style = MaterialTheme.typography.titleMedium, color = palette.textPrimary)
                        OutlinedTextField(
                            value = proxyInput,
                            onValueChange = { proxyInput = it },
                            label = { Text("Her satıra bir proxy (http://ip:port veya socks5://kullanıcı@ip:port)") },
                            minLines = 3,
                            maxLines = 5,
                            modifier = Modifier.fillMaxWidth().testTag("proxy_input_field")
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Button(
                                onClick = {
                                    onImportProxies(proxyInput)
                                    proxyInput = ""
                                },
                                enabled = proxyInput.isNotBlank(),
                                colors = ButtonDefaults.buttonColors(containerColor = palette.primary)
                            ) { Text("Ekle") }
                            OutlinedButton(onClick = onTestProxies, enabled = proxies.isNotEmpty() && !isTestingProxies) {
                                Text(if (isTestingProxies) "Test Ediliyor…" else "Hız Testi")
                            }
                            if (proxies.isNotEmpty()) {
                                OutlinedButton(onClick = onClearProxies) { Text("Temizle") }
                            }
                        }
                    }
                }
            }

            items(proxies, key = { it.id }) { px ->
                Card(colors = CardDefaults.cardColors(containerColor = palette.surface), shape = RoundedCornerShape(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(
                                if (px.isWorking) Icons.Default.CheckCircle else Icons.Default.Error,
                                contentDescription = null,
                                tint = if (px.isWorking) palette.success else palette.textSecondary
                            )
                            Column {
                                Text("${px.protocol.uppercase()}://${px.host}:${px.port}", style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
                                Text(
                                    if (px.isWorking) "Çalışıyor • ${px.latencyMs} ms" else if (px.lastTestedAt > 0L) "Yanıt yok" else "Test edilmedi",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.textSecondary
                                )
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}
