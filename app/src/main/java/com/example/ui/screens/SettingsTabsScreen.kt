package com.example.ui.screens

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.data.backup.BackupSelection
import com.example.data.backup.DriveAuthOutcome
import com.example.data.backup.DriveBackupFile
import com.example.data.backup.GoogleDriveBackupClient
import com.example.data.db.FlightEventEntity
import com.example.data.db.ProfileEntity
import com.example.data.iptv.FirebaseDnsDirectory
import com.example.data.prefs.AutoRefreshIntervals
import com.example.data.prefs.BufferProfile
import com.example.data.prefs.BufferTuning
import com.example.data.prefs.ColoredKey
import com.example.data.prefs.ColoredRemoteAction
import com.example.data.prefs.PreferredEngine
import com.example.data.prefs.TimeshiftMode
import com.example.data.prefs.PosterGridDensity
import com.example.data.prefs.TvLayoutMode
import com.example.data.prefs.TvModeOverride
import com.example.data.prefs.UserSettings
import com.example.ui.theme.KizilkanPalettes
import com.example.ui.theme.LocalKizilkanPalette
import com.example.ui.tv.RemoteKeyDispatcher
import com.example.ui.tv.tvFocusSurface
import kotlinx.coroutines.launch

private enum class SettingsTab(val key: String, val label: String, val icon: ImageVector) {
    GENERAL("general", "Genel", Icons.Default.Tune),
    PLAYER("player", "Oynatıcı", Icons.Default.PlayCircle),
    PROFILES("profiles", "Profiller", Icons.Default.People),
    BACKUP("backup", "Yedekleme", Icons.Default.Backup),
    ABOUT("about", "Hakkında", Icons.Default.Info)
}

private tailrec fun Context.findActivityForSettings(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivityForSettings()
    else -> null
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CategorizedSettingsScreen(
    settings: UserSettings,
    profiles: List<ProfileEntity>,
    flightEvents: List<FlightEventEntity>,
    availableCategories: List<String> = emptyList(),
    isRefreshingAll: Boolean = false,
    refreshAllStatus: String = "",
    recordingsCount: Int = 0,
    orphanedItemsCount: Int = 0,
    driveConnected: Boolean = false,
    driveBackups: List<DriveBackupFile> = emptyList(),
    isDriveBusy: Boolean = false,
    onClose: () -> Unit,
    onSetTheme: (String) -> Unit,
    onSetTvMode: (TvModeOverride) -> Unit,
    onSetTvLayout: (TvLayoutMode) -> Unit,
    onSetPosterGridDensity: (PosterGridDensity) -> Unit = {},
    onSetBuffer: (BufferProfile) -> Unit,
    onSetFineBufferDelay: (Double?) -> Unit = {},
    onSetEngine: (PreferredEngine) -> Unit,
    onSetTimeshift: (TimeshiftMode) -> Unit,
    onSetTvPreview: (Boolean) -> Unit,
    onSetOpenLastChannel: (Boolean) -> Unit,
    onSetColoredRemoteAction: (ColoredKey, ColoredRemoteAction) -> Unit = { _, _ -> },
    onSwitchProfile: (String) -> Unit,
    onCreateProfile: (String, Boolean) -> Unit,
    onSignOutProfile: () -> Unit = {},
    onConfigureParental: (Boolean, String?, String) -> Unit,
    onSetHideAdultEnabled: (Boolean) -> Unit = {},
    onToggleParentalLockedCategory: (String) -> Unit = {},
    onClearParentalLockedCategories: () -> Unit = {},
    onRefreshAllPlaylists: () -> Unit = {},
    onCancelRefreshAll: () -> Unit = {},
    onSetAutoRefresh: (Boolean, Int) -> Unit = { _, _ -> },
    onSetAutoRefreshMinutes: (Boolean, Int) -> Unit = { _, _ -> },
    onSetHomeShortcutsEnabled: (Boolean) -> Unit = {},
    onRefreshOrphanedCount: () -> Unit = {},
    onCleanOrphanedCatalogItems: () -> Unit = {},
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
    onOpenRecordings: () -> Unit = {},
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
    BackHandler {
        onClose()
    }
    DisposableEffect(Unit) {
        RemoteKeyDispatcher.isTextInputFocused = true
        onDispose { RemoteKeyDispatcher.isTextInputFocused = false }
    }

    val palette = LocalKizilkanPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedTabKey by rememberSaveable { mutableStateOf(SettingsTab.GENERAL.key) }
    val selectedTab = remember(selectedTabKey) {
        SettingsTab.entries.firstOrNull { it.key == selectedTabKey } ?: SettingsTab.GENERAL
    }
    var showDiagnostics by rememberSaveable { mutableStateOf(false) }

    var newProfileName by remember { mutableStateOf("") }
    var newProfileChild by remember { mutableStateOf(false) }
    var parentalPin by remember { mutableStateOf("") }
    var parentalKeywords by remember(settings.parentalBlockedKeywords) { mutableStateOf(settings.parentalBlockedKeywords) }
    var categoryLockQuery by remember { mutableStateOf("") }
    var backupPassphrase by remember { mutableStateOf("") }
    var backupSelection by remember { mutableStateOf(BackupSelection()) }

    val driveAuthLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val act = context.findActivityForSettings()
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
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 680.dp)
            ) {
                // Clean, non-wrapping top bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(
                        onClick = {
                            if (showDiagnostics) showDiagnostics = false else onClose()
                        },
                        modifier = Modifier.testTag("settings_back_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Geri", tint = palette.textPrimary)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (showDiagnostics) "Flight Recorder" else "Ayarlar",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = palette.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (showDiagnostics) "${flightEvents.size} kayıtlı olay" else selectedTab.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.textSecondary,
                            maxLines = 1
                        )
                    }
                    OutlinedButton(
                        onClick = { showDiagnostics = !showDiagnostics },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.testTag("toggle_diagnostics_btn")
                    ) {
                        Icon(
                            if (showDiagnostics) Icons.Default.Settings else Icons.Default.BugReport,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (showDiagnostics) "Ayarlar" else "Tanılama", maxLines = 1)
                    }
                }

                // Category Tab Strip (clean horizontal pills, never cramped)
                if (!showDiagnostics) {
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(SettingsTab.entries, key = { it.key }) { tab ->
                            val isSelected = tab == selectedTab
                            Surface(
                                color = if (isSelected) palette.primary else palette.surface,
                                shape = RoundedCornerShape(20.dp),
                                border = BorderStroke(
                                    width = 1.dp,
                                    color = if (isSelected) palette.primary else palette.border
                                ),
                                modifier = Modifier
                                    .tvFocusSurface(
                                        selected = isSelected,
                                        baseBackground = if (isSelected) palette.primary else palette.surface,
                                        onClick = { selectedTabKey = tab.key }
                                    )
                                    .testTag("settings_tab_${tab.key}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = tab.icon,
                                        contentDescription = null,
                                        tint = if (isSelected) Color.White else palette.textSecondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = tab.label,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isSelected) Color.White else palette.textPrimary,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    HorizontalDivider(color = palette.border)
                }

                // Tab Body — reset scroll to top cleanly when switching category tabs
                val bodyListState = rememberLazyListState()
                LaunchedEffect(selectedTabKey, showDiagnostics) {
                    bodyListState.scrollToItem(0)
                }
                LazyColumn(
                    state = bodyListState,
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("settings_body_list"),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (showDiagnostics) {
                        item(key = "diag_actions") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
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
                                    colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Raporu Paylaş", maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = { scope.launch { onClearDiagnostics() } },
                                    modifier = Modifier.weight(0.55f)
                                ) {
                                    Text("Temizle", maxLines = 1)
                                }
                            }
                        }
                        if (flightEvents.isEmpty()) {
                            item(key = "diag_empty") {
                                SettingsSectionCard("Kayıt Bulunamadı") {
                                    Text(
                                        "Henüz kayıtlı bir tanılama olayı yok.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = palette.textSecondary
                                    )
                                }
                            }
                        } else {
                            items(flightEvents, key = { it.id }) { ev ->
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = palette.surface),
                                    border = BorderStroke(1.dp, palette.border),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            "${ev.severity} • ${ev.category}/${ev.eventName}",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = when (ev.severity) {
                                                "ERROR" -> palette.danger
                                                "WARN" -> palette.warning
                                                else -> palette.primary
                                            }
                                        )
                                        Text(ev.message, style = MaterialTheme.typography.bodySmall, color = palette.textPrimary)
                                    }
                                }
                            }
                        }
                    } else {
                        when (selectedTab) {
                            SettingsTab.GENERAL -> {
                                // 1. Quick Tools 2-column grid with icons
                                item(key = "general_tools") {
                                    SettingsSectionCard("Hızlı Yönetim Araçları") {
                                        val tools = listOf(
                                            QuickToolSpec("Listelerim", Icons.AutoMirrored.Filled.List, "settings_open_playlists", onOpenPlaylistSelect),
                                            QuickToolSpec(
                                                if (recordingsCount > 0) "Kayıtlarım ($recordingsCount)" else "Kayıtlarım",
                                                Icons.Default.FiberManualRecord,
                                                "settings_open_recordings",
                                                onOpenRecordings
                                            ),
                                            QuickToolSpec("İndirmeler", Icons.Default.Download, "settings_open_downloads", onOpenDownloads),
                                            QuickToolSpec("TV Arşivi", Icons.Default.History, "settings_open_catchup", onOpenCatchupArchive),
                                            QuickToolSpec("Çoklu Ekran", Icons.Default.GridView, "settings_open_multiview", onOpenMultiView),
                                            QuickToolSpec("Gizli Öğeler", Icons.Default.VisibilityOff, "settings_open_hidden", onOpenHiddenManager),
                                            QuickToolSpec("İstatistik", Icons.Default.BarChart, "settings_open_stats", onOpenStats),
                                            QuickToolSpec("Proxy & Sağlık", Icons.Default.HealthAndSafety, "settings_open_proxy_health", onOpenProxyAndHealth),
                                            QuickToolSpec("Telefon ↔ TV", Icons.Default.SwapHoriz, "settings_open_transfer_hub", onOpenTransferHub),
                                            QuickToolSpec("Kurulum Sihirbazı", Icons.Default.AutoFixHigh, "settings_open_welcome", onOpenWelcomeWizard)
                                        )
                                        tools.chunked(2).forEach { pair ->
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                pair.forEach { tool ->
                                                    QuickToolTile(
                                                        spec = tool,
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                }
                                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                                            }
                                        }
                                    }
                                }

                                // 2. Auto-Refresh & Refresh All Playlists (A3)
                                item(key = "general_autorefresh") {
                                    SettingsSectionCard("Liste Güncelleme ve Otomatik Yenileme") {
                                        CleanSwitchRow(
                                            title = "Otomatik Liste Yenileme",
                                            subtitle = "Uygulama açıkken veya açılışta süresi dolan listeleri otomatik yeniler.",
                                            checked = settings.autoRefreshEnabled,
                                            onCheckedChange = { onSetAutoRefreshMinutes(it, settings.autoRefreshIntervalMinutes) },
                                            testTag = "settings_autorefresh_switch"
                                        )
                                        if (settings.autoRefreshEnabled) {
                                            Text(
                                                "Genel Yenileme Aralığı (${AutoRefreshIntervals.labelForMinutes(settings.autoRefreshIntervalMinutes)})",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = palette.textSecondary
                                            )
                                            FlowRow(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                AutoRefreshIntervals.GLOBAL_CHOICES_MIN.forEach { (mins, label) ->
                                                    FilterChip(
                                                        selected = settings.autoRefreshIntervalMinutes == mins,
                                                        onClick = { onSetAutoRefreshMinutes(true, mins) },
                                                        label = { Text(label) },
                                                        colors = FilterChipDefaults.filterChipColors(
                                                            selectedContainerColor = palette.primary,
                                                            selectedLabelColor = Color.White
                                                        )
                                                    )
                                                }
                                            }
                                        }
                                        HorizontalDivider(color = palette.border)
                                        if (isRefreshingAll) {
                                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                LinearProgressIndicator(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    color = palette.primary
                                                )
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        refreshAllStatus.ifBlank { "Tüm listeler güncelleniyor…" },
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = palette.textSecondary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                    TextButton(onClick = onCancelRefreshAll) {
                                                        Text("Durdur", color = palette.danger)
                                                    }
                                                }
                                            }
                                        } else {
                                            Button(
                                                onClick = onRefreshAllPlaylists,
                                                colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .testTag("settings_refresh_all_btn")
                                            ) {
                                                Icon(Icons.Default.Autorenew, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(Modifier.width(8.dp))
                                                Text("Tüm Listeleri Şimdi Güncelle")
                                            }
                                        }
                                    }
                                }

                                // 3. Themes — clean 2x2 spacious swatch grid (zero clipping on phones!)
                                item(key = "general_themes") {
                                    SettingsSectionCard("Tema Paleti") {
                                        KizilkanPalettes.all.chunked(2).forEach { rowPalettes ->
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                rowPalettes.forEach { pal ->
                                                    val isSelected = settings.themeId == pal.id
                                                    Surface(
                                                        color = pal.background,
                                                        shape = RoundedCornerShape(14.dp),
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
                                                        Row(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .padding(horizontal = 12.dp, vertical = 14.dp),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                                        ) {
                                                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                                Box(Modifier.size(14.dp).clip(CircleShape).background(pal.primary))
                                                                Box(Modifier.size(14.dp).clip(CircleShape).background(pal.surfaceElevated))
                                                            }
                                                            Text(
                                                                text = pal.displayName,
                                                                style = MaterialTheme.typography.labelLarge,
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
                                }

                                // 4. Dynamic Launcher Shortcuts & Orphaned Catalog Maintenance (4b)
                                item(key = "general_maintenance") {
                                    SettingsSectionCard("Sistem Kısayolları ve Katalog Bakımı") {
                                        CleanSwitchRow(
                                            title = "Ana Ekran Uygulama Kısayolları",
                                            subtitle = "Uygulama simgesine uzun basınca Arama, Favoriler ve EPG kısayollarını gösterir.",
                                            checked = settings.homeShortcutsEnabled,
                                            onCheckedChange = onSetHomeShortcutsEnabled,
                                            testTag = "settings_home_shortcuts_switch"
                                        )
                                        HorizontalDivider(color = palette.border)
                                        Text(
                                            text = if (orphanedItemsCount > 0)
                                                "Silinmiş listelere ait $orphanedItemsCount sahipsiz katalog kaydı tespit edildi."
                                            else
                                                "Veritabanında sahipsiz katalog kaydı bulunmuyor.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (orphanedItemsCount > 0) palette.warning else palette.textSecondary
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            OutlinedButton(
                                                onClick = onRefreshOrphanedCount,
                                                modifier = Modifier.weight(1f).testTag("settings_scan_orphans_btn")
                                            ) {
                                                Text("Tara", maxLines = 1)
                                            }
                                            Button(
                                                onClick = onCleanOrphanedCatalogItems,
                                                enabled = orphanedItemsCount > 0,
                                                colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                                                modifier = Modifier.weight(1f).testTag("settings_clean_orphans_btn")
                                            ) {
                                                Text("Temizle ($orphanedItemsCount)", maxLines = 1)
                                            }
                                        }
                                    }
                                }
                            }

                            SettingsTab.PLAYER -> {
                                // Engine, Buffer, Timeshift — all FlowRow, never overflowing!
                                item(key = "player_engine") {
                                    SettingsSectionCard("Oynatıcı Motoru ve Tampon") {
                                        Text("Tercih Edilen Motor", style = MaterialTheme.typography.labelMedium, color = palette.textSecondary)
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            PreferredEngine.entries.forEach { eng ->
                                                FilterChip(
                                                    selected = settings.preferredEngine == eng,
                                                    onClick = { onSetEngine(eng) },
                                                    label = { Text(eng.label) },
                                                    colors = FilterChipDefaults.filterChipColors(
                                                        selectedContainerColor = palette.primary,
                                                        selectedLabelColor = Color.White
                                                    )
                                                )
                                            }
                                        }
                                        HorizontalDivider(color = palette.border)
                                        Text("İlk Kare & Tampon Profili", style = MaterialTheme.typography.labelMedium, color = palette.textSecondary)
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            BufferProfile.entries.forEach { buf ->
                                                FilterChip(
                                                    selected = settings.bufferProfile == buf && settings.fineBufferDelaySec < 0.0,
                                                    onClick = {
                                                        onSetFineBufferDelay(null)
                                                        onSetBuffer(buf)
                                                    },
                                                    label = { Text(buf.label) },
                                                    colors = FilterChipDefaults.filterChipColors(
                                                        selectedContainerColor = palette.primary,
                                                        selectedLabelColor = Color.White
                                                    )
                                                )
                                            }
                                        }
                                        Text(
                                            text = "İnce Tampon Gecikmesi (Media3 + LibMPV)",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = palette.textSecondary
                                        )
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            FilterChip(
                                                selected = settings.fineBufferDelaySec < 0.0,
                                                onClick = { onSetFineBufferDelay(null) },
                                                label = { Text("Profil Varsayılanı") },
                                                colors = FilterChipDefaults.filterChipColors(
                                                    selectedContainerColor = palette.primary,
                                                    selectedLabelColor = Color.White
                                                )
                                            )
                                            BufferTuning.FINE_PRESETS_SEC.forEach { sec ->
                                                FilterChip(
                                                    selected = settings.fineBufferDelaySec == sec,
                                                    onClick = { onSetFineBufferDelay(sec) },
                                                    label = { Text(BufferTuning.formatSec(sec)) },
                                                    colors = FilterChipDefaults.filterChipColors(
                                                        selectedContainerColor = palette.primary,
                                                        selectedLabelColor = Color.White
                                                    )
                                                )
                                            }
                                        }
                                        HorizontalDivider(color = palette.border)
                                        Text("Canlı Timeshift (Tek Bağlantı)", style = MaterialTheme.typography.labelMedium, color = palette.textSecondary)
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            TimeshiftMode.entries.forEach { ts ->
                                                FilterChip(
                                                    selected = settings.timeshiftMode == ts,
                                                    onClick = { onSetTimeshift(ts) },
                                                    label = { Text(ts.label) },
                                                    colors = FilterChipDefaults.filterChipColors(
                                                        selectedContainerColor = palette.primary,
                                                        selectedLabelColor = Color.White
                                                    )
                                                )
                                            }
                                        }
                                        HorizontalDivider(color = palette.border)
                                        CleanSwitchRow(
                                            title = "Arka Planda Oynatma (Ses Servisi)",
                                            subtitle = "Uygulamadan ayrıldığınızda Media3 yayını arka planda ses olarak devam eder.",
                                            checked = settings.backgroundPlaybackEnabled,
                                            onCheckedChange = onSetBackgroundPlayback
                                        )
                                    }
                                }

                                // TV Box & Layout
                                item(key = "player_tv") {
                                    SettingsSectionCard("TV Box Modu ve Görünüm") {
                                        Text("Cihaz Arayüz Modu", style = MaterialTheme.typography.labelMedium, color = palette.textSecondary)
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            TvModeOverride.entries.forEach { m ->
                                                FilterChip(
                                                    selected = settings.tvModeOverride == m,
                                                    onClick = { onSetTvMode(m) },
                                                    label = { Text(m.label) },
                                                    colors = FilterChipDefaults.filterChipColors(
                                                        selectedContainerColor = palette.primary,
                                                        selectedLabelColor = Color.White
                                                    )
                                                )
                                            }
                                        }
                                        Text("TV Düzeni (6 Tema)", style = MaterialTheme.typography.labelMedium, color = palette.textSecondary)
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            TvLayoutMode.entries.forEach { l ->
                                                FilterChip(
                                                    selected = settings.tvLayoutMode == l,
                                                    onClick = { onSetTvLayout(l) },
                                                    label = { Text(l.label) },
                                                    colors = FilterChipDefaults.filterChipColors(
                                                        selectedContainerColor = palette.primary,
                                                        selectedLabelColor = Color.White
                                                    ),
                                                    modifier = Modifier.testTag("tv_layout_chip_${l.key}")
                                                )
                                            }
                                        }
                                        Text(
                                            text = settings.tvLayoutMode.subtitle,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = palette.textSecondary
                                        )
                                        HorizontalDivider(color = palette.border)
                                        Text(
                                            "Afiş ve İçerik Yoğunluğu (Mobil & TV Box)",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = palette.textSecondary
                                        )
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            PosterGridDensity.entries.forEach { d ->
                                                FilterChip(
                                                    selected = settings.posterGridDensity == d,
                                                    onClick = { onSetPosterGridDensity(d) },
                                                    label = { Text(d.label) },
                                                    colors = FilterChipDefaults.filterChipColors(
                                                        selectedContainerColor = palette.primary,
                                                        selectedLabelColor = Color.White
                                                    ),
                                                    modifier = Modifier.testTag("poster_density_chip_${d.key}")
                                                )
                                            }
                                        }
                                        Text(
                                            text = "Ekranda yaklaşık ${settings.posterGridDensity.targetItemsPerScreen} içerik sığacak şekilde yatay ve dikey konumda otomatik boyutlanır.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = palette.textSecondary
                                        )
                                        HorizontalDivider(color = palette.border)
                                        CleanSwitchRow(
                                            title = "TV Canlı Önizleme Penceresi",
                                            subtitle = "Kanal gezerken küçük önizleme oynatır.",
                                            checked = settings.tvPreviewEnabled,
                                            onCheckedChange = onSetTvPreview
                                        )
                                        CleanSwitchRow(
                                            title = "Açılışta Son Kanalı Başlat",
                                            subtitle = "Uygulama açıldığında son izlenen canlı kanala geçer.",
                                            checked = settings.openLastChannelOnStart,
                                            onCheckedChange = onSetOpenLastChannel
                                        )
                                    }
                                }

                                // Colored Remote Keys
                                item(key = "player_remote") {
                                    SettingsSectionCard("Renkli Kumanda Tuşları") {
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
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                    modifier = Modifier.weight(1f)
                                                ) {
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
                                                    Text(currentAction.label, maxLines = 1)
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            SettingsTab.PROFILES -> {
                                // Profiles Card
                                item(key = "profiles_manage") {
                                    SettingsSectionCard("Profiller") {
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            profiles.forEach { prof ->
                                                FilterChip(
                                                    selected = prof.id == settings.activeProfileId,
                                                    onClick = { onSwitchProfile(prof.id) },
                                                    label = { Text(prof.name + if (prof.isChild) " (Çocuk)" else "") },
                                                    colors = FilterChipDefaults.filterChipColors(
                                                        selectedContainerColor = palette.primary,
                                                        selectedLabelColor = Color.White
                                                    )
                                                )
                                            }
                                        }
                                        OutlinedButton(
                                            onClick = onOpenProfileSelect,
                                            modifier = Modifier.fillMaxWidth().testTag("settings_open_profiles")
                                        ) {
                                            Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(8.dp))
                                            Text("Profil Şifre ve Gelişmiş Yönetim")
                                        }
                                        OutlinedButton(
                                            onClick = onSignOutProfile,
                                            modifier = Modifier.fillMaxWidth().testTag("settings_sign_out_profile")
                                        ) {
                                            Text("Profilden Çık (Kim İzliyor?)", color = palette.warning)
                                        }
                                        HorizontalDivider(color = palette.border)
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            OutlinedTextField(
                                                value = newProfileName,
                                                onValueChange = { newProfileName = it },
                                                label = { Text("Yeni Profil Adı") },
                                                singleLine = true,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Button(
                                                onClick = {
                                                    if (newProfileName.isNotBlank()) {
                                                        onCreateProfile(newProfileName, newProfileChild)
                                                        newProfileName = ""
                                                    }
                                                },
                                                colors = ButtonDefaults.buttonColors(containerColor = palette.primary)
                                            ) {
                                                Icon(Icons.Default.PersonAdd, contentDescription = "Profil Ekle")
                                            }
                                        }
                                        CleanSwitchRow(
                                            title = "Çocuk Profili Olarak Oluştur",
                                            checked = newProfileChild,
                                            onCheckedChange = { newProfileChild = it }
                                        )
                                    }
                                }

                                // Parental Control + Category-Based Locking (A6)
                                item(key = "profiles_parental") {
                                    SettingsSectionCard("Ebeveyn Kilidi ve Kategori Kısıtlama") {
                                        CleanSwitchRow(
                                            title = "+18 İçerikleri Gizle (Hızlı Filtre)",
                                            subtitle = "Ebeveyn PIN'i olmadan yetişkin kategori ve içeriklerini anında gizler.",
                                            checked = settings.hideAdultEnabled,
                                            onCheckedChange = onSetHideAdultEnabled,
                                            testTag = "settings_hide_adult_switch"
                                        )
                                        HorizontalDivider(color = palette.border)
                                        CleanSwitchRow(
                                            title = "Ebeveyn Kilidi Aktif",
                                            subtitle = "Anahtar kelimeler ve kilitli kategoriler PIN korumasına alınır.",
                                            checked = settings.parentalEnabled,
                                            onCheckedChange = { onConfigureParental(it, parentalPin.ifBlank { null }, parentalKeywords) }
                                        )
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
                                            onClick = {
                                                onConfigureParental(settings.parentalEnabled, parentalPin.ifBlank { null }, parentalKeywords)
                                                parentalPin = ""
                                            },
                                            colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text("Ebeveyn Ayarlarını Kaydet")
                                        }

                                        HorizontalDivider(color = palette.border)
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                "Kilitli Kategoriler (${settings.parentalLockedCategories.size})",
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = palette.textPrimary
                                            )
                                            if (settings.parentalLockedCategories.isNotEmpty()) {
                                                TextButton(onClick = onClearParentalLockedCategories) {
                                                    Text("Tümünü Aç", color = palette.danger)
                                                }
                                            }
                                        }
                                        val combinedCats = remember(availableCategories, settings.parentalLockedCategories, categoryLockQuery) {
                                            val merged = (settings.parentalLockedCategories + availableCategories)
                                                .map { it.trim() }
                                                .filter { it.isNotEmpty() }
                                                .distinctBy { it.lowercase() }
                                                .sortedByDescending { cat ->
                                                    settings.parentalLockedCategories.any { it.equals(cat, ignoreCase = true) }
                                                }
                                            val q = categoryLockQuery.trim()
                                            if (q.isEmpty()) merged else merged.filter { it.contains(q, ignoreCase = true) }
                                        }
                                        if (combinedCats.isEmpty()) {
                                            Text(
                                                "Kategori listesini görmek için önce aktif bir IPTV listesi seçin.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = palette.textSecondary
                                            )
                                        } else {
                                            OutlinedTextField(
                                                value = categoryLockQuery,
                                                onValueChange = { categoryLockQuery = it },
                                                label = { Text("Kategori ara…") },
                                                singleLine = true,
                                                modifier = Modifier.fillMaxWidth().testTag("parental_category_search")
                                            )
                                            Surface(
                                                color = palette.surfaceElevated,
                                                shape = RoundedCornerShape(10.dp),
                                                border = BorderStroke(1.dp, palette.border)
                                            ) {
                                                LazyColumn(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .heightIn(max = 220.dp),
                                                    contentPadding = PaddingValues(vertical = 4.dp)
                                                ) {
                                                    items(combinedCats, key = { it.lowercase() }) { cat ->
                                                        val isLocked = settings.parentalLockedCategories.any { it.equals(cat, ignoreCase = true) }
                                                        Row(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .clickable { onToggleParentalLockedCategory(cat) }
                                                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                                                .testTag("parental_cat_row_${cat.lowercase().take(20)}"),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                        ) {
                                                            Checkbox(
                                                                checked = isLocked,
                                                                onCheckedChange = { onToggleParentalLockedCategory(cat) }
                                                            )
                                                            Text(
                                                                text = cat,
                                                                style = MaterialTheme.typography.bodyMedium,
                                                                color = if (isLocked) palette.warning else palette.textPrimary,
                                                                fontWeight = if (isLocked) FontWeight.SemiBold else FontWeight.Normal,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis,
                                                                modifier = Modifier.weight(1f)
                                                            )
                                                            if (isLocked) {
                                                                Icon(
                                                                    Icons.Default.Lock,
                                                                    contentDescription = "Kilitli",
                                                                    tint = palette.warning,
                                                                    modifier = Modifier.size(16.dp)
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            SettingsTab.BACKUP -> {
                                // Firebase RTDB source & Bulk mode
                                item(key = "backup_firebase") {
                                    var sourceUrlDraft by remember(settings.firebaseCodeSourceUrl) {
                                        mutableStateOf(settings.firebaseCodeSourceUrl)
                                    }
                                    SettingsSectionCard("Firebase DNS Kaynağı ve Çoklu Mod") {
                                        CleanSwitchRow(
                                            title = "Çoklu Hesap Ekleme Modu",
                                            subtitle = if (settings.bulkAccountAddEnabled)
                                                "Toplu Xtream / MAG test sekmeleri Liste Ekle ekranında aktif."
                                            else
                                                "Varsayılan olarak pasif; yalnız tekli Xtream ve tekli STB gösterilir.",
                                            checked = settings.bulkAccountAddEnabled,
                                            onCheckedChange = onSetBulkAccountAddEnabled
                                        )
                                        HorizontalDivider(color = palette.border)
                                        OutlinedTextField(
                                            value = sourceUrlDraft,
                                            onValueChange = { sourceUrlDraft = it },
                                            label = { Text("Birincil Firebase RTDB Adresi") },
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth().testTag("settings_firebase_source_input")
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Button(
                                                onClick = { onSetFirebaseCodeSourceUrl(sourceUrlDraft) },
                                                colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                                                modifier = Modifier.weight(1f).testTag("settings_firebase_source_save")
                                            ) {
                                                Text("Kaynağı Kaydet", maxLines = 1)
                                            }
                                            OutlinedButton(
                                                onClick = {
                                                    sourceUrlDraft = FirebaseDnsDirectory.DEFAULT_CODE_SOURCE
                                                    onSetFirebaseCodeSourceUrl(sourceUrlDraft)
                                                },
                                                modifier = Modifier.weight(0.75f)
                                            ) {
                                                Text("Varsayılan", maxLines = 1)
                                            }
                                        }
                                    }
                                }

                                // AES-256-GCM Local Backup + Google Drive Cloud
                                item(key = "backup_aes_drive") {
                                    SettingsSectionCard("AES-256-GCM Şifreli Yedekleme") {
                                        Text("Yedek Kapsamı", style = MaterialTheme.typography.labelMedium, color = palette.textSecondary)
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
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
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Button(
                                                onClick = { createBackupLauncher.launch("kizilkan-yedek.kzbak") },
                                                enabled = backupPassphrase.length >= 4,
                                                colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                                                modifier = Modifier.weight(1f).testTag("export_backup_btn")
                                            ) {
                                                Icon(Icons.Default.Backup, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("Dosyaya Al", maxLines = 1)
                                            }
                                            OutlinedButton(
                                                onClick = { restoreBackupLauncher.launch(arrayOf("*/*")) },
                                                enabled = backupPassphrase.length >= 4,
                                                modifier = Modifier.weight(1f).testTag("restore_backup_btn")
                                            ) {
                                                Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("Geri Yükle", maxLines = 1)
                                            }
                                        }

                                        HorizontalDivider(color = palette.border)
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
                                            text = if (driveConnected) "Google Drive bağlı. Yedekler cihazda şifrelenerek yüklenir."
                                            else "Cihazlar arası şifreli yedek aktarımı için Google Drive bağlayın.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = palette.textSecondary
                                        )
                                        if (!driveConnected) {
                                            Button(
                                                onClick = {
                                                    val act = context.findActivityForSettings()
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
                                                modifier = Modifier.fillMaxWidth().testTag("drive_connect_btn")
                                            ) {
                                                Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(Modifier.width(8.dp))
                                                Text("Google Drive Bağla")
                                            }
                                        } else {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Button(
                                                    onClick = { onUploadBackupToDrive(backupPassphrase, backupSelection) },
                                                    enabled = !isDriveBusy && backupPassphrase.length >= 4,
                                                    colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                                                    modifier = Modifier.weight(1f).testTag("drive_upload_btn")
                                                ) {
                                                    Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                                                    Spacer(Modifier.width(6.dp))
                                                    Text("Drive'a Yedekle", maxLines = 1)
                                                }
                                                OutlinedButton(
                                                    onClick = onRefreshDriveBackups,
                                                    enabled = !isDriveBusy,
                                                    modifier = Modifier.weight(0.65f).testTag("drive_refresh_btn")
                                                ) {
                                                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                                    Spacer(Modifier.width(4.dp))
                                                    Text("Listele", maxLines = 1)
                                                }
                                            }
                                            if (driveBackups.isNotEmpty()) {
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
                                }
                            }

                            SettingsTab.ABOUT -> {
                                item(key = "about_version") {
                                    val signingSha1 = remember { GoogleDriveBackupClient.readAppSigningSha1(context) }
                                    SettingsSectionCard("Uygulama Sürümü ve İmza") {
                                        Text(
                                            text = "KIZILKAN Player ${BuildConfig.VERSION_NAME} (Derleme #${BuildConfig.VERSION_CODE})",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = palette.textPrimary,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.testTag("settings_app_version_text")
                                        )
                                        Text(
                                            text = "Paket: ${context.packageName}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = palette.textSecondary
                                        )
                                        Text(
                                            text = "İmza SHA-1: ${signingSha1.ifBlank { "Okunamadı" }}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = palette.textSecondary,
                                            modifier = Modifier.testTag("settings_signing_sha1_text")
                                        )
                                        if (signingSha1.isNotBlank()) {
                                            OutlinedButton(
                                                onClick = {
                                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                    cm?.setPrimaryClip(ClipData.newPlainText("SHA-1", signingSha1))
                                                    onShowMessage("Uygulama SHA-1 parmak izi kopyalandı.")
                                                },
                                                modifier = Modifier.testTag("copy_sha1_btn")
                                            ) {
                                                Text("SHA-1 Kopyala")
                                            }
                                        }
                                    }
                                }

                                // Supported Formats & Engines Card (A11)
                                item(key = "about_formats") {
                                    SettingsSectionCard("Desteklenen Formatlar ve Motorlar") {
                                        val formats = listOf(
                                            "Xtream Codes API",
                                            "MAG / Stalker Portal",
                                            "M3U / M3U8",
                                            "HLS (.m3u8)",
                                            "MPEG-TS (.ts)",
                                            "DASH (.mpd)",
                                            "MKV / MP4",
                                            "XMLTV EPG",
                                            "Media3 ExoPlayer",
                                            "LibMPV Native",
                                            "Chromecast",
                                            "AES-256-GCM Yedek"
                                        )
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            formats.forEach { fmt ->
                                                Surface(
                                                    color = palette.surfaceElevated,
                                                    shape = RoundedCornerShape(8.dp),
                                                    border = BorderStroke(1.dp, palette.border)
                                                ) {
                                                    Text(
                                                        text = fmt,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = palette.textPrimary,
                                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item(key = "bottom_spacer") { Spacer(Modifier.height(24.dp)) }
                }
            }
        }
    }
}

private data class QuickToolSpec(
    val label: String,
    val icon: ImageVector,
    val testTag: String,
    val onClick: () -> Unit
)

@Composable
private fun QuickToolTile(spec: QuickToolSpec, modifier: Modifier = Modifier) {
    val palette = LocalKizilkanPalette.current
    Surface(
        color = palette.surfaceElevated,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, palette.border),
        modifier = modifier
            .tvFocusSurface(baseBackground = palette.surfaceElevated, onClick = spec.onClick)
            .testTag(spec.testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = spec.icon,
                contentDescription = null,
                tint = palette.primary,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = spec.label,
                style = MaterialTheme.typography.labelLarge,
                color = palette.textPrimary,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    val palette = LocalKizilkanPalette.current
    Card(
        colors = CardDefaults.cardColors(containerColor = palette.surface),
        border = BorderStroke(1.dp, palette.border),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = palette.textPrimary,
                fontWeight = FontWeight.Bold
            )
            content()
        }
    }
}

@Composable
private fun CleanSwitchRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String? = null
) {
    val palette = LocalKizilkanPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = palette.textPrimary
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textSecondary
                )
            }
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
