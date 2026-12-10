package com.example.ui.screens

import android.content.Intent
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.backup.BackupSelection
import com.example.data.backup.DriveBackupFile
import com.example.data.db.EpgProgramEntity
import com.example.data.db.FlightEventEntity
import com.example.data.db.MediaItemEntity
import com.example.data.db.ProfileEntity
import com.example.data.prefs.BufferProfile
import com.example.data.prefs.ColoredKey
import com.example.data.prefs.ColoredRemoteAction
import com.example.data.prefs.PreferredEngine
import com.example.data.prefs.TimeshiftMode
import com.example.data.prefs.PosterGridDensity
import com.example.data.prefs.TvLayoutMode
import com.example.data.prefs.TvModeOverride
import com.example.data.prefs.UserSettings
import com.example.ui.theme.LocalKizilkanPalette
import com.example.ui.tv.RemoteKeyDispatcher
import com.example.ui.tv.tvFocusSurface
import com.example.ui.viewmodel.LocalMediaEntry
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
        Column(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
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
        Column(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
    onSetPosterGridDensity: (PosterGridDensity) -> Unit = {},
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
    CategorizedSettingsScreen(
        settings = settings,
        profiles = profiles,
        flightEvents = flightEvents,
        driveConnected = driveConnected,
        driveBackups = driveBackups,
        isDriveBusy = isDriveBusy,
        onClose = onClose,
        onSetTheme = onSetTheme,
        onSetTvMode = onSetTvMode,
        onSetTvLayout = onSetTvLayout,
        onSetPosterGridDensity = onSetPosterGridDensity,
        onSetBuffer = onSetBuffer,
        onSetEngine = onSetEngine,
        onSetTimeshift = onSetTimeshift,
        onSetTvPreview = onSetTvPreview,
        onSetOpenLastChannel = onSetOpenLastChannel,
        onSetColoredRemoteAction = onSetColoredRemoteAction,
        onSwitchProfile = onSwitchProfile,
        onCreateProfile = onCreateProfile,
        onConfigureParental = onConfigureParental,
        onExportBackup = onExportBackup,
        onRestoreBackup = onRestoreBackup,
        onDriveAuthorized = onDriveAuthorized,
        onRefreshDriveBackups = onRefreshDriveBackups,
        onUploadBackupToDrive = onUploadBackupToDrive,
        onRestoreBackupFromDrive = onRestoreBackupFromDrive,
        onExportDiagnosticsMarkdown = onExportDiagnosticsMarkdown,
        onClearDiagnostics = onClearDiagnostics,
        onShowMessage = onShowMessage,
        onOpenPlaylistSelect = onOpenPlaylistSelect,
        onOpenDownloads = onOpenDownloads,
        onOpenHiddenManager = onOpenHiddenManager,
        onOpenStats = onOpenStats,
        onOpenProfileSelect = onOpenProfileSelect,
        onOpenProxyAndHealth = onOpenProxyAndHealth,
        onOpenMultiView = onOpenMultiView,
        onOpenCatchupArchive = onOpenCatchupArchive,
        onOpenWelcomeWizard = onOpenWelcomeWizard,
        onOpenTransferHub = onOpenTransferHub,
        onSetBulkAccountAddEnabled = onSetBulkAccountAddEnabled,
        onSetFirebaseCodeSourceUrl = onSetFirebaseCodeSourceUrl,
        onSetBackgroundPlayback = onSetBackgroundPlayback,
        onDriveAuthFailed = onDriveAuthFailed
    )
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
        Column(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
