package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.backup.BackupSelection
import com.example.data.backup.DriveAuthOutcome
import com.example.data.backup.DriveBackupFile
import com.example.data.backup.GoogleDriveBackupClient
import com.example.data.db.EpgProgramEntity
import com.example.data.db.FlightEventEntity
import com.example.data.db.MediaItemEntity
import com.example.data.db.ProfileEntity
import com.example.data.prefs.BufferProfile
import com.example.data.prefs.ColoredKey
import com.example.data.prefs.ColoredRemoteAction
import com.example.data.prefs.PreferredEngine
import com.example.data.prefs.TimeshiftMode
import com.example.data.prefs.TvLayoutMode
import com.example.data.prefs.TvModeOverride
import com.example.data.prefs.UserSettings
import com.example.ui.theme.KizilkanPalettes
import com.example.ui.theme.LocalKizilkanPalette
import com.example.ui.tv.RemoteKeyDispatcher
import com.example.ui.tv.tvFocusSurface
import com.example.ui.viewmodel.LocalMediaEntry
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun EpgTimelineScreen(
    liveChannels: List<MediaItemEntity>,
    selectedChannel: MediaItemEntity?,
    timeline: List<EpgProgramEntity>,
    onClose: () -> Unit,
    onRefreshEpg: () -> Unit,
    onSelectChannel: (MediaItemEntity) -> Unit,
    onPlayLive: (MediaItemEntity) -> Unit,
    onPlayCatchup: (MediaItemEntity, EpgProgramEntity) -> Unit
) {
    BackHandler { onClose() }
    val palette = LocalKizilkanPalette.current
    val timeFmt = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val nowMs = System.currentTimeMillis()

    Surface(color = palette.background, modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onClose) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Geri", tint = palette.textPrimary)
                    }
                    Text("TV Rehberi (EPG) ve Geçmiş Yayın", style = MaterialTheme.typography.headlineSmall, color = palette.textPrimary)
                }
                OutlinedButton(onClick = onRefreshEpg, modifier = Modifier.testTag("epg_refresh_btn")) {
                    Icon(Icons.Default.Refresh, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("EPG Yenile")
                }
            }

            Row(modifier = Modifier.weight(1f).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                LazyColumn(modifier = Modifier.weight(0.42f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(liveChannels, key = { "${it.playlistId}|${it.kind}|${it.itemId}|${it.rowId}" }) { ch ->
                        val active = selectedChannel?.let { it.playlistId == ch.playlistId && it.itemId == ch.itemId } == true
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .tvFocusSurface(selected = active, baseBackground = palette.surface, onClick = { onSelectChannel(ch) })
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(ch.name, style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary, maxLines = 1, modifier = Modifier.weight(1f))
                            if (ch.tvArchive) {
                                Icon(Icons.Default.History, contentDescription = "Arşiv", tint = palette.primary, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }

                Column(modifier = Modifier.weight(0.58f)) {
                    if (selectedChannel == null) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("Program akışını görmek için soldan bir kanal seçin", color = palette.textSecondary)
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(selectedChannel.name, style = MaterialTheme.typography.titleLarge, color = palette.textPrimary)
                            Button(
                                onClick = { onPlayLive(selectedChannel) },
                                colors = ButtonDefaults.buttonColors(containerColor = palette.primary)
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null)
                                Text("Canlı İzle")
                            }
                        }
                        if (timeline.isEmpty()) {
                            Text("Bu kanal için EPG kaydı bulunamadı. 'EPG Yenile' ile indirebilirsiniz.", color = palette.textSecondary)
                        } else {
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(timeline, key = { "${it.startEpochMs}_${it.title}" }) { prog ->
                                    val isLiveNow = prog.startEpochMs <= nowMs && prog.endEpochMs > nowMs
                                    val isPast = prog.endEpochMs <= nowMs
                                    Card(
                                        colors = CardDefaults.cardColors(
                                            containerColor = if (isLiveNow) palette.primarySoft else palette.surface
                                        ),
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    "${timeFmt.format(Date(prog.startEpochMs))} - ${timeFmt.format(Date(prog.endEpochMs))}" +
                                                        if (isLiveNow) " • ŞİMDİ" else "",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = if (isLiveNow) palette.primary else palette.textSecondary
                                                )
                                                Text(prog.title, style = MaterialTheme.typography.titleSmall, color = palette.textPrimary)
                                                if (prog.description.isNotBlank()) {
                                                    Text(prog.description, style = MaterialTheme.typography.bodySmall, color = palette.textSecondary, maxLines = 2)
                                                }
                                            }
                                            if (isPast && (selectedChannel.tvArchive || prog.hasArchive)) {
                                                OutlinedButton(onClick = { onPlayCatchup(selectedChannel, prog) }) {
                                                    Text("Arşiv İzle")
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun LocalMediaScreen(
    files: List<LocalMediaEntry>,
    onClose: () -> Unit,
    onAddFile: (LocalMediaEntry) -> Unit,
    onPlayLocal: (LocalMediaEntry) -> Unit
) {
    BackHandler { onClose() }
    val palette = LocalKizilkanPalette.current
    val context = LocalContext.current

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            var displayName = uri.lastPathSegment ?: "Yerel Video"
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) displayName = c.getString(0) ?: displayName
            }
            val mime = context.contentResolver.getType(uri) ?: "video/mp4"
            onAddFile(LocalMediaEntry(uri, displayName, mime))
        }
    }

    Surface(color = palette.background, modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().statusBarsPadding().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onClose) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Geri", tint = palette.textPrimary)
                    }
                    Text("Yerel Medya (SAF)", style = MaterialTheme.typography.headlineSmall, color = palette.textPrimary)
                }
                Button(
                    onClick = { picker.launch(arrayOf("video/*", "audio/*")) },
                    colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                    modifier = Modifier.testTag("pick_local_media_btn")
                ) {
                    Icon(Icons.Default.FolderOpen, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Dosya Seç")
                }
            }

            if (files.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Depolama izni gerekmeden cihazınızdan video/ses seçip oynatabilir veya Chromecast'e aktarabilirsiniz.", color = palette.textSecondary)
                }
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(files, key = { it.uri.toString() }) { entry ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = palette.surface),
                            modifier = Modifier.fillMaxWidth().clickable { onPlayLocal(entry) }
                        ) {
                            Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(entry.name, style = MaterialTheme.typography.titleSmall, color = palette.textPrimary)
                                    Text(entry.mimeType, style = MaterialTheme.typography.labelSmall, color = palette.textSecondary)
                                }
                                Icon(Icons.Default.PlayArrow, contentDescription = "Oynat", tint = palette.primary)
                            }
                        }
                    }
                }
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun SettingsAndDiagnosticsScreen(
    settings: UserSettings,
    profiles: List<ProfileEntity>,
    flightEvents: List<FlightEventEntity>,
    driveConnected: Boolean = false,
    driveBackups: List<DriveBackupFile> = emptyList(),
    isDriveBusy: Boolean = false,
    onClose: () -> Unit,
    onSetTheme: (String) -> Unit,
    onSetTvMode: (TvModeOverride) -> Unit,
    onSetTvLayout: (TvLayoutMode) -> Unit,
    onSetBuffer: (BufferProfile) -> Unit,
    onSetEngine: (PreferredEngine) -> Unit,
    onSetTimeshift: (TimeshiftMode) -> Unit,
    onSetTvPreview: (Boolean) -> Unit,
    onSetOpenLastChannel: (Boolean) -> Unit,
    onSetColoredRemoteAction: (ColoredKey, ColoredRemoteAction) -> Unit = { _, _ -> },
    onSwitchProfile: (String) -> Unit,
    onCreateProfile: (String, Boolean) -> Unit,
    onConfigureParental: (Boolean, String?, String) -> Unit,
    onExportBackup: suspend (String, BackupSelection) -> String,
    onRestoreBackup: suspend (String, String, BackupSelection) -> Unit,
    onDriveAuthorized: (String) -> Unit = {},
    onRefreshDriveBackups: () -> Unit = {},
    onUploadBackupToDrive: (String, BackupSelection) -> Unit = { _, _ -> },
    onRestoreBackupFromDrive: (DriveBackupFile, String, BackupSelection) -> Unit = { _, _, _ -> },
    onExportDiagnosticsMarkdown: suspend () -> String,
    onClearDiagnostics: suspend () -> Unit,
    onShowMessage: (String) -> Unit,
    onOpenPlaylistSelect: () -> Unit = {},
    onOpenDownloads: () -> Unit = {},
    onOpenHiddenManager: () -> Unit = {},
    onOpenStats: () -> Unit = {},
    onOpenProfileSelect: () -> Unit = {},
    onOpenProxyAndHealth: () -> Unit = {},
    onOpenMultiView: () -> Unit = {},
    onOpenCatchupArchive: () -> Unit = {},
    onOpenWelcomeWizard: () -> Unit = {},
    onOpenTransferHub: () -> Unit = {},
    onSetBulkAccountAddEnabled: (Boolean) -> Unit = {},
    onSetFirebaseCodeSourceUrl: (String) -> Unit = {},
    onSetBackgroundPlayback: (Boolean) -> Unit = {},
    onDriveAuthFailed: (String, Int?, String?) -> Unit = { msg, _, _ -> onShowMessage(msg) }
) {
    BackHandler { onClose() }
    DisposableEffect(Unit) {
        RemoteKeyDispatcher.isTextInputFocused = true
        onDispose { RemoteKeyDispatcher.isTextInputFocused = false }
    }

    val palette = LocalKizilkanPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var newProfileName by remember { mutableStateOf("") }
    var newProfileChild by remember { mutableStateOf(false) }
    var parentalPin by remember { mutableStateOf("") }
    var parentalKeywords by remember(settings.parentalBlockedKeywords) { mutableStateOf(settings.parentalBlockedKeywords) }
    var backupPassphrase by remember { mutableStateOf("") }
    var backupSelection by remember { mutableStateOf(BackupSelection()) }
    var showDiagnostics by remember { mutableStateOf(false) }

    val driveAuthLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val act = context.findActivity()
        if (act != null && result.resultCode == Activity.RESULT_OK) {
            GoogleDriveBackupClient.extractTokenFromIntent(act, result.data)
                .onSuccess { token -> onDriveAuthorized(token) }
                .onFailure { err -> onShowMessage(err.message ?: "Google Drive bağlantısı başarısız.") }
        } else {
            onShowMessage("Google Drive yetkilendirmesi iptal edildi.")
        }
    }

    val createBackupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    val encrypted = onExportBackup(backupPassphrase, backupSelection)
                    context.contentResolver.openOutputStream(uri)?.use { it.write(encrypted.toByteArray(Charsets.UTF_8)) }
                    onShowMessage("Şifreli yedek başarıyla kaydedildi.")
                }.onFailure { onShowMessage("Yedekleme hatası: ${it.message}") }
            }
        }
    }

    val restoreBackupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    val content = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
                    onRestoreBackup(content, backupPassphrase, backupSelection)
                }.onFailure { onShowMessage("Geri yükleme hatası: ${it.message}") }
            }
        }
    }

    Surface(color = palette.background, modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onClose, modifier = Modifier.testTag("settings_back_btn")) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Geri", tint = palette.textPrimary)
                        }
                        Text("Ayarlar, Profiller ve Tanılama", style = MaterialTheme.typography.headlineSmall, color = palette.textPrimary)
                    }
                    OutlinedButton(onClick = { showDiagnostics = !showDiagnostics }, modifier = Modifier.testTag("toggle_diagnostics_btn")) {
                        Icon(Icons.Default.BugReport, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(if (showDiagnostics) "Ayarlara Dön" else "Flight Recorder")
                    }
                }
            }

            if (showDiagnostics) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = {
                                scope.launch {
                                    val md = onExportDiagnosticsMarkdown()
                                    val intent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_SUBJECT, "KIZILKAN Player Flight Recorder")
                                        putExtra(Intent.EXTRA_TEXT, md)
                                    }
                                    context.startActivity(Intent.createChooser(intent, "Tanılama Raporunu Paylaş"))
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = palette.primary)
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Maskeli Raporu Paylaş")
                        }
                        OutlinedButton(onClick = { scope.launch { onClearDiagnostics() } }) {
                            Text("Temizle")
                        }
                    }
                }
                items(flightEvents, key = { it.id }) { ev ->
                    Card(colors = CardDefaults.cardColors(containerColor = palette.surface), shape = RoundedCornerShape(10.dp)) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                "${ev.severity} • ${ev.category}/${ev.eventName}",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (ev.severity == "ERROR") palette.danger else if (ev.severity == "WARN") palette.warning else palette.primary
                            )
                            Text(ev.message, style = MaterialTheme.typography.bodySmall, color = palette.textPrimary)
                        }
                    }
                }
            } else {
                // 0. Quick Management Tools
                item {
                    SettingsCard("Hızlı Yönetim Araçları") {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(onClick = onOpenMultiView, modifier = Modifier.weight(1f).testTag("settings_open_multiview")) { Text("Çoklu Ekran") }
                            OutlinedButton(onClick = onOpenCatchupArchive, modifier = Modifier.weight(1f).testTag("settings_open_catchup")) { Text("TV Arşivi") }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(onClick = onOpenPlaylistSelect, modifier = Modifier.weight(1f).testTag("settings_open_playlists")) { Text("Listelerim") }
                            OutlinedButton(onClick = onOpenDownloads, modifier = Modifier.weight(1f).testTag("settings_open_downloads")) { Text("İndirmeler") }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(onClick = onOpenHiddenManager, modifier = Modifier.weight(1f).testTag("settings_open_hidden")) { Text("Gizli Öğeler") }
                            OutlinedButton(onClick = onOpenStats, modifier = Modifier.weight(1f).testTag("settings_open_stats")) { Text("İstatistik") }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(onClick = onOpenProfileSelect, modifier = Modifier.weight(1f).testTag("settings_open_profiles")) { Text("Profil Seç") }
                            OutlinedButton(onClick = onOpenProxyAndHealth, modifier = Modifier.weight(1f).testTag("settings_open_proxy_health")) { Text("Proxy & Sağlık") }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = onOpenTransferHub,
                                colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                                modifier = Modifier.weight(1f).testTag("settings_open_transfer_hub")
                            ) {
                                Text("Telefon ↔ TV Aktar")
                            }
                            OutlinedButton(
                                onClick = onOpenWelcomeWizard,
                                modifier = Modifier.weight(1f).testTag("settings_open_welcome")
                            ) {
                                Text("Kurulum Sihirbazı")
                            }
                        }
                    }
                }

                // 1. Themes (4 Exact v18.7.42 Palettes with Swatch Previews)
                item {
                    SettingsCard("Tema Seçimi (v18.7.42 Paletleri)") {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            KizilkanPalettes.all.forEach { pal ->
                                val isSelected = settings.themeId == pal.id
                                Surface(
                                    color = pal.background,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(
                                        width = if (isSelected) 2.5.dp else 1.dp,
                                        color = if (isSelected) pal.primary else pal.border
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .tvFocusSurface(
                                            selected = isSelected,
                                            baseBackground = pal.background,
                                            onClick = { onSetTheme(pal.id) }
                                        )
                                        .testTag("theme_chip_${pal.id}")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Box(Modifier.size(12.dp).clip(CircleShape).background(pal.primary))
                                            Box(Modifier.size(12.dp).clip(CircleShape).background(pal.surface))
                                            Box(Modifier.size(12.dp).clip(CircleShape).background(pal.surfaceElevated))
                                        }
                                        Text(
                                            text = pal.displayName,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = pal.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 1.5 Firebase DNS Directory & Passive Bulk Account Mode Toggle
                item {
                    var sourceUrlDraft by remember(settings.firebaseCodeSourceUrl) {
                        mutableStateOf(settings.firebaseCodeSourceUrl)
                    }
                    SettingsCard("Firebase DNS Rehberi ve Çoklu Hesap Modu") {
                        SettingsSwitchRow(
                            label = "Çoklu Hesap Ekleme Modu (Gelişmiş / Varsayılan Pasif)",
                            checked = settings.bulkAccountAddEnabled,
                            onCheckedChange = onSetBulkAccountAddEnabled
                        )
                        Text(
                            if (settings.bulkAccountAddEnabled)
                                "Çoklu hesap ekleme / toplu test şu an AKTİF. Yalnız tekli Xtream ve tekli STB kullanmak için kapatabilirsiniz."
                            else
                                "Çoklu hesap ekleme şu an PASİF. Liste Ekle ekranında yalnız tekli Xtream ve tekli STB (MAG) akışları aktiftir.",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.textSecondary
                        )
                        HorizontalDivider(color = palette.border, modifier = Modifier.padding(vertical = 6.dp))
                        OutlinedTextField(
                            value = sourceUrlDraft,
                            onValueChange = { sourceUrlDraft = it },
                            label = { Text("Birincil Firebase RTDB DNS Kaynağı (Splayer + MasterIPTV)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("settings_firebase_source_input")
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { onSetFirebaseCodeSourceUrl(sourceUrlDraft) },
                                colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                                modifier = Modifier.weight(1f).testTag("settings_firebase_source_save")
                            ) {
                                Text("Kaynağı Kaydet")
                            }
                            OutlinedButton(
                                onClick = {
                                    sourceUrlDraft = com.example.data.iptv.FirebaseDnsDirectory.DEFAULT_CODE_SOURCE
                                    onSetFirebaseCodeSourceUrl(sourceUrlDraft)
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Varsayılan")
                            }
                        }
                    }
                }

                // 2. Player Engine & Buffer Speed
                item {
                    SettingsCard("Oynatıcı Motoru, Tampon ve Timeshift") {
                        Text("Tercih Edilen Motor", style = MaterialTheme.typography.labelMedium, color = palette.textSecondary)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PreferredEngine.entries.forEach { eng ->
                                FilterChip(
                                    selected = settings.preferredEngine == eng,
                                    onClick = { onSetEngine(eng) },
                                    label = { Text(eng.label) }
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text("İlk Kare & Tampon Profili", style = MaterialTheme.typography.labelMedium, color = palette.textSecondary)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BufferProfile.entries.forEach { buf ->
                                FilterChip(
                                    selected = settings.bufferProfile == buf,
                                    onClick = { onSetBuffer(buf) },
                                    label = { Text(buf.label) }
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text("Canlı Timeshift (Tek Bağlantı)", style = MaterialTheme.typography.labelMedium, color = palette.textSecondary)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TimeshiftMode.entries.forEach { ts ->
                                FilterChip(
                                    selected = settings.timeshiftMode == ts,
                                    onClick = { onSetTimeshift(ts) },
                                    label = { Text(ts.label) }
                                )
                            }
                        }
                        HorizontalDivider(color = palette.border, modifier = Modifier.padding(vertical = 6.dp))
                        SettingsSwitchRow(
                            label = "Arka planda oynatmaya devam et (Ses Servisi)",
                            checked = settings.backgroundPlaybackEnabled,
                            onCheckedChange = onSetBackgroundPlayback
                        )
                        Text(
                            "Açıkken uygulamadan ayrıldığınızda Media3 yayını arka planda ses olarak devam eder ve bildirimden kontrol edilir.",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.textSecondary
                        )
                    }
                }

                // 3. TV Box Mode & Layout
                item {
                    SettingsCard("TV Box Modu ve Arayüz") {
                        Text("Cihaz Arayüz Modu", style = MaterialTheme.typography.labelMedium, color = palette.textSecondary)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TvModeOverride.entries.forEach { m ->
                                FilterChip(
                                    selected = settings.tvModeOverride == m,
                                    onClick = { onSetTvMode(m) },
                                    label = { Text(m.label) }
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TvLayoutMode.entries.forEach { l ->
                                FilterChip(
                                    selected = settings.tvLayoutMode == l,
                                    onClick = { onSetTvLayout(l) },
                                    label = { Text(l.label) }
                                )
                            }
                        }
                        SettingsSwitchRow("TV Canlı Önizleme Penceresi", settings.tvPreviewEnabled, onSetTvPreview)
                        SettingsSwitchRow("Açılışta Son Kanalı Başlat", settings.openLastChannelOnStart, onSetOpenLastChannel)

                        HorizontalDivider(color = palette.border, modifier = Modifier.padding(vertical = 6.dp))
                        Text("Renkli Kumanda Tuşları (Kırmızı / Yeşil / Sarı / Mavi)", style = MaterialTheme.typography.labelMedium, color = palette.textSecondary)
                        val remoteMap = settings.coloredRemoteMap
                        val keyColors = mapOf(
                            ColoredKey.RED to Color(0xFFE53935),
                            ColoredKey.GREEN to Color(0xFF43A047),
                            ColoredKey.YELLOW to Color(0xFFFDD835),
                            ColoredKey.BLUE to Color(0xFF1E88E5)
                        )
                        ColoredKey.entries.forEach { key ->
                            val currentAction = remoteMap.actionFor(key)
                            val actions = ColoredRemoteAction.entries
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Box(Modifier.size(14.dp).clip(CircleShape).background(keyColors[key] ?: palette.primary))
                                    Text("${key.label} Tuşu", style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
                                }
                                OutlinedButton(
                                    onClick = {
                                        val nextIdx = (actions.indexOf(currentAction) + 1) % actions.size
                                        onSetColoredRemoteAction(key, actions[nextIdx])
                                    },
                                    modifier = Modifier.testTag("remote_color_${key.key}")
                                ) {
                                    Text(currentAction.label)
                                }
                            }
                        }
                    }
                }

                // 4. Profiles & Parental Control
                item {
                    SettingsCard("Profiller ve Ebeveyn Kilidi") {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            profiles.forEach { prof ->
                                FilterChip(
                                    selected = prof.id == settings.activeProfileId,
                                    onClick = { onSwitchProfile(prof.id) },
                                    label = { Text(prof.name + if (prof.isChild) " (Çocuk)" else "") }
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = newProfileName,
                                onValueChange = { newProfileName = it },
                                label = { Text("Yeni Profil Adı") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            Button(onClick = {
                                onCreateProfile(newProfileName, newProfileChild)
                                newProfileName = ""
                            }) {
                                Icon(Icons.Default.PersonAdd, contentDescription = null)
                            }
                        }
                        SettingsSwitchRow("Yeni Profili Çocuk Profili Yap", newProfileChild) { newProfileChild = it }
                        HorizontalDivider(color = palette.border, modifier = Modifier.padding(vertical = 6.dp))
                        SettingsSwitchRow("Ebeveyn Kilidi Aktif", settings.parentalEnabled) {
                            onConfigureParental(it, parentalPin.ifBlank { null }, parentalKeywords)
                        }
                        OutlinedTextField(
                            value = parentalPin,
                            onValueChange = { parentalPin = it.filter { ch -> ch.isDigit() }.take(6) },
                            label = { Text("Yeni Ebeveyn PIN (4-6 rakam)") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = parentalKeywords,
                            onValueChange = { parentalKeywords = it },
                            label = { Text("Engellenen Anahtar Kelimeler (virgülle)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = { onConfigureParental(settings.parentalEnabled, parentalPin.ifBlank { null }, parentalKeywords) },
                            colors = ButtonDefaults.buttonColors(containerColor = palette.primary)
                        ) { Text("Ebeveyn Ayarlarını Kaydet") }
                    }
                }

                // 5. AES-256-GCM Encrypted Backup & Restore (Local SAF + Google Drive Cloud)
                item {
                    SettingsCard("AES-256-GCM Şifreli Yedekleme ve Google Drive Bulut") {
                        Text("Yedek / Geri Yükleme Kapsamı", style = MaterialTheme.typography.labelMedium, color = palette.textSecondary)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(
                                selected = backupSelection.includePlaylists,
                                onClick = { backupSelection = backupSelection.copy(includePlaylists = !backupSelection.includePlaylists) },
                                label = { Text("Listeler") }
                            )
                            FilterChip(
                                selected = backupSelection.includeLibrary,
                                onClick = { backupSelection = backupSelection.copy(includeLibrary = !backupSelection.includeLibrary) },
                                label = { Text("Favori/Geçmiş") }
                            )
                            FilterChip(
                                selected = backupSelection.includeProfiles,
                                onClick = { backupSelection = backupSelection.copy(includeProfiles = !backupSelection.includeProfiles) },
                                label = { Text("Profiller") }
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(
                                selected = backupSelection.includeOverrides,
                                onClick = { backupSelection = backupSelection.copy(includeOverrides = !backupSelection.includeOverrides) },
                                label = { Text("Gizleme/Ad") }
                            )
                            FilterChip(
                                selected = backupSelection.includeGroups,
                                onClick = { backupSelection = backupSelection.copy(includeGroups = !backupSelection.includeGroups) },
                                label = { Text("Gruplarım") }
                            )
                            FilterChip(
                                selected = backupSelection.includeSettings,
                                onClick = { backupSelection = backupSelection.copy(includeSettings = !backupSelection.includeSettings) },
                                label = { Text("Ayarlar") }
                            )
                        }
                        OutlinedTextField(
                            value = backupPassphrase,
                            onValueChange = { backupPassphrase = it },
                            label = { Text("Yedekleme Parolası (en az 4 karakter)") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("backup_passphrase_input")
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = { createBackupLauncher.launch("kizilkan-yedek.kzbak") },
                                enabled = backupPassphrase.length >= 4,
                                colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                                modifier = Modifier.testTag("export_backup_btn")
                            ) {
                                Icon(Icons.Default.Backup, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Dosyaya Al")
                            }
                            OutlinedButton(
                                onClick = { restoreBackupLauncher.launch(arrayOf("*/*")) },
                                enabled = backupPassphrase.length >= 4,
                                modifier = Modifier.testTag("restore_backup_btn")
                            ) {
                                Icon(Icons.Default.Restore, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Dosyadan Yükle")
                            }
                        }

                        HorizontalDivider(color = palette.border, modifier = Modifier.padding(vertical = 8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Google Drive Şifreli Bulut", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                            if (isDriveBusy) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), color = palette.primary, strokeWidth = 2.dp)
                            }
                        }
                        Text(
                            text = if (driveConnected) "Google Drive bağlı. Yedekleriniz cihazda AES-256-GCM ile şifrelenerek yüklenir."
                            else "Google Drive hesabınızı bağlayarak şifreli yedeklerinizi cihazlar arasında senkronize edin.",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textSecondary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!driveConnected) {
                                Button(
                                    onClick = {
                                        val act = context.findActivity()
                                        if (act == null) {
                                            onShowMessage("Activity bulunamadı.")
                                            return@Button
                                        }
                                        scope.launch {
                                            when (val outcome = GoogleDriveBackupClient.authorize(act)) {
                                                is DriveAuthOutcome.Authorized -> onDriveAuthorized(outcome.accessToken)
                                                is DriveAuthOutcome.NeedsResolution -> {
                                                    driveAuthLauncher.launch(
                                                        IntentSenderRequest.Builder(outcome.pendingIntent.intentSender).build()
                                                    )
                                                }
                                                is DriveAuthOutcome.Failed -> onDriveAuthFailed(outcome.message, outcome.statusCode, outcome.signingSha1)
                                            }
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                                    modifier = Modifier.testTag("drive_connect_btn")
                                ) {
                                    Icon(Icons.Default.CloudUpload, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Google Drive Bağla")
                                }
                            } else {
                                Button(
                                    onClick = { onUploadBackupToDrive(backupPassphrase, backupSelection) },
                                    enabled = !isDriveBusy && backupPassphrase.length >= 4,
                                    colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                                    modifier = Modifier.testTag("drive_upload_btn")
                                ) {
                                    Icon(Icons.Default.CloudUpload, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Drive'a Yedekle")
                                }
                                OutlinedButton(
                                    onClick = onRefreshDriveBackups,
                                    enabled = !isDriveBusy,
                                    modifier = Modifier.testTag("drive_refresh_btn")
                                ) {
                                    Icon(Icons.Default.Refresh, contentDescription = null)
                                    Spacer(Modifier.width(4.dp))
                                    Text("Listele")
                                }
                            }
                        }

                        if (driveConnected && driveBackups.isNotEmpty()) {
                            Spacer(Modifier.height(4.dp))
                            Text("Drive Yedeklerim (geri yüklemek için dokunun)", style = MaterialTheme.typography.labelSmall, color = palette.textSecondary)
                            driveBackups.forEach { file ->
                                Surface(
                                    color = palette.surfaceElevated,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(enabled = !isDriveBusy && backupPassphrase.length >= 4) {
                                            onRestoreBackupFromDrive(file, backupPassphrase, backupSelection)
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(Icons.Default.CloudDownload, contentDescription = null, tint = palette.primary, modifier = Modifier.size(18.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(file.name, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text("${file.modifiedTime.take(16).replace('T', ' ')} • ${(file.sizeBytes / 1024).coerceAtLeast(1)} KB", style = MaterialTheme.typography.labelSmall, color = palette.textSecondary)
                                        }
                                        Text("Yükle", style = MaterialTheme.typography.labelMedium, color = palette.primary, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }

                // 6. About / Version & App Signing Diagnostics (H2)
                item {
                    val signingSha1 = remember { GoogleDriveBackupClient.readAppSigningSha1(context) }
                    SettingsCard("Uygulama Sürümü ve İmza Bilgisi") {
                        Text(
                            text = "Sürüm: ${com.example.BuildConfig.VERSION_NAME} (Derleme #${com.example.BuildConfig.VERSION_CODE})",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textPrimary,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.testTag("settings_app_version_text")
                        )
                        Text(
                            text = "Paket: ${context.packageName}",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.textSecondary
                        )
                        Text(
                            text = "İmza SHA-1: ${signingSha1 ?: "Okunamadı"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.textSecondary,
                            modifier = Modifier.testTag("settings_signing_sha1_text")
                        )
                        if (!signingSha1.isNullOrBlank()) {
                            OutlinedButton(
                                onClick = {
                                    val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                                    cm?.setPrimaryClip(android.content.ClipData.newPlainText("SHA-1", signingSha1))
                                    onShowMessage("Uygulama SHA-1 parmak izi kopyalandı.")
                                },
                                modifier = Modifier.testTag("copy_sha1_btn")
                            ) {
                                Text("SHA-1 Kopyala")
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(32.dp)) }
        }
    }
}

@Composable
private fun SettingsCard(title: String, content: @Composable () -> Unit) {
    val palette = LocalKizilkanPalette.current
    Card(colors = CardDefaults.cardColors(containerColor = palette.surface), shape = RoundedCornerShape(14.dp)) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = palette.textPrimary, fontWeight = FontWeight.Bold)
            content()
        }
    }
}

@Composable
private fun SettingsSwitchRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val palette = LocalKizilkanPalette.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
fun GlobalSearchOverlay(
    query: String,
    results: List<MediaItemEntity>,
    onQueryChange: (String) -> Unit,
    onSelect: (MediaItemEntity) -> Unit,
    onDismiss: () -> Unit
) {
    BackHandler { onDismiss() }
    DisposableEffect(Unit) {
        RemoteKeyDispatcher.isTextInputFocused = true
        onDispose { RemoteKeyDispatcher.isTextInputFocused = false }
    }
    val palette = LocalKizilkanPalette.current
    Surface(color = palette.background, modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().statusBarsPadding().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    label = { Text("Kanal, film veya dizi ara…") },
                    singleLine = true,
                    modifier = Modifier.weight(1f).testTag("global_search_input")
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Kapat", tint = palette.textPrimary)
                }
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(results, key = { "${it.playlistId}|${it.kind}|${it.itemId}|${it.rowId}" }) { item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .tvFocusSurface(baseBackground = palette.surface, onClick = { onSelect(item) })
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.name, style = MaterialTheme.typography.titleSmall, color = palette.textPrimary)
                            Text("${item.kind.uppercase()} • ${item.categoryName}", style = MaterialTheme.typography.labelSmall, color = palette.textSecondary)
                        }
                        Icon(Icons.Default.PlayArrow, contentDescription = "Aç", tint = palette.primary)
                    }
                }
            }
        }
    }
}

@Composable
fun ParentalPinModal(
    onVerify: (String) -> Boolean,
    onDismiss: () -> Unit
) {
    DisposableEffect(Unit) {
        RemoteKeyDispatcher.isTextInputFocused = true
        onDispose { RemoteKeyDispatcher.isTextInputFocused = false }
    }
    val palette = LocalKizilkanPalette.current
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier.fillMaxSize().background(Color(0xCC000000)).clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center
    ) {
        Surface(color = palette.surface, shape = RoundedCornerShape(16.dp), modifier = Modifier.padding(24.dp)) {
            Column(modifier = Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Ebeveyn Kilidi PIN", style = MaterialTheme.typography.titleLarge, color = palette.textPrimary)
                OutlinedTextField(
                    value = pin,
                    onValueChange = {
                        pin = it.filter { ch -> ch.isDigit() }.take(6)
                        error = false
                    },
                    label = { Text("PIN Girin") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    isError = error
                )
                if (error) Text("Hatalı PIN", color = palette.danger, style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = { if (!onVerify(pin)) error = true },
                        colors = ButtonDefaults.buttonColors(containerColor = palette.primary)
                    ) { Text("Kilidi Aç") }
                    OutlinedButton(onClick = onDismiss) { Text("İptal") }
                }
            }
        }
    }
}
