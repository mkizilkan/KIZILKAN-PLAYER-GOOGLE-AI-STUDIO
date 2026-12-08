package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.automirrored.filled.MergeType
import androidx.compose.material.icons.filled.Speed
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.db.PlaylistEntity
import com.example.data.iptv.DuplicateAccountGroup
import com.example.data.iptv.ImportProgress
import com.example.data.iptv.LinkTestResult
import com.example.ui.theme.LocalKizilkanPalette
import com.example.ui.tv.RemoteKeyDispatcher

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddPlaylistScreen(
    playlists: List<PlaylistEntity>,
    duplicateGroups: List<DuplicateAccountGroup>,
    isImporting: Boolean,
    importProgress: ImportProgress?,
    bulkAccountAddEnabled: Boolean = false,
    firebaseCodeSourceUrl: String = com.example.data.iptv.FirebaseDnsDirectory.DEFAULT_CODE_SOURCE,
    firebaseDirectory: List<com.example.data.iptv.DirectoryPanel> = emptyList(),
    isLoadingFirebaseDirectory: Boolean = false,
    isFirebaseDiscovering: Boolean = false,
    firebaseDiscoveryProgress: com.example.data.iptv.DiscoveryProgress? = null,
    firebaseXtreamMatches: List<com.example.data.iptv.XtreamDiscoveryMatch> = emptyList(),
    firebaseStbMatches: List<com.example.data.iptv.StbDiscoveryMatch> = emptyList(),
    onClose: () -> Unit,
    onAddXtream: (name: String, host: String, user: String, pass: String, backups: List<String>, headers: Map<String, String>, epgUrl: String) -> Unit,
    onAddM3uUrl: (name: String, url: String, backups: List<String>, headers: Map<String, String>, epgUrl: String) -> Unit,
    onImportM3uFile: (name: String, uri: Uri) -> Unit,
    onAddStalker: (name: String, portal: String, mac: String, profile: String, backups: List<String>) -> Unit,
    onLoadFirebaseDirectory: (Boolean) -> Unit = {},
    onUpdateFirebaseCodeSource: (String) -> Unit = {},
    onStartFirebaseXtreamDiscovery: (
        mode: com.example.data.iptv.SingleDiscoveryMode,
        scope: com.example.data.iptv.DirectoryScope,
        panelCode: String,
        selectedPanel: com.example.data.iptv.DirectoryPanel?,
        selectedHostsOverride: List<String>?,
        username: String,
        password: String,
        speed: com.example.data.iptv.ScanSpeedProfile
    ) -> Unit = { _, _, _, _, _, _, _, _ -> },
    onStartFirebaseStbDiscovery: (
        mode: com.example.data.iptv.StbAddMode,
        scope: com.example.data.iptv.DirectoryScope,
        panelCode: String,
        selectedPanel: com.example.data.iptv.DirectoryPanel?,
        selectedHostsOverride: List<String>?,
        macAddress: String,
        profile: String,
        speed: com.example.data.iptv.ScanSpeedProfile
    ) -> Unit = { _, _, _, _, _, _, _, _ -> },
    onTogglePauseFirebaseDiscovery: () -> Unit = {},
    onCancelFirebaseDiscovery: () -> Unit = {},
    onConfirmFirebaseXtreamMatch: (com.example.data.iptv.XtreamDiscoveryMatch, String, String, String) -> Unit = { _, _, _, _ -> },
    onConfirmFirebaseStbMatch: (com.example.data.iptv.StbDiscoveryMatch, String) -> Unit = { _, _ -> },
    onCancelImport: () -> Unit,
    onDeletePlaylist: (String) -> Unit,
    onEditPlaylist: (PlaylistEntity) -> Unit = {},
    onAnalyzeDuplicates: () -> Unit,
    onMergeDuplicateGroup: (DuplicateAccountGroup) -> Unit,
    onOpenLinkTester: () -> Unit,
    onOpenTransferHub: () -> Unit = {},
    onOpenSettings: () -> Unit = {}
) {
    BackHandler { if (!isImporting) onClose() }
    DisposableEffect(Unit) {
        RemoteKeyDispatcher.isTextInputFocused = true
        onDispose { RemoteKeyDispatcher.isTextInputFocused = false }
    }

    val palette = LocalKizilkanPalette.current
    var mode by remember { mutableStateOf("firebase_xtream") }
    var name by remember { mutableStateOf("") }
    var hostOrUrl by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var backupHostsText by remember { mutableStateOf("") }
    var customUa by remember { mutableStateOf("") }
    var epgUrl by remember { mutableStateOf("") }
    var serverCodeInput by remember { mutableStateOf("") }
    var serverCodeError by remember { mutableStateOf("") }

    val m3uFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            onImportM3uFile(name.ifBlank { "Yerel M3U" }, uri)
        }
    }

    Surface(color = palette.background, modifier = Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = onClose, modifier = Modifier.testTag("add_playlist_back")) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Geri", tint = palette.textPrimary)
                            }
                            Text("Liste Yönetimi ve Ekleme", style = MaterialTheme.typography.headlineSmall, color = palette.textPrimary)
                        }
                        if (bulkAccountAddEnabled) {
                            OutlinedButton(onClick = onOpenLinkTester, modifier = Modifier.testTag("open_link_tester_top_btn")) {
                                Icon(Icons.Default.Speed, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Toplu Test")
                            }
                        }
                    }
                }

                // Quick Phone <-> TV Transfer Banner
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = palette.primarySoft),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Telefon ↔ TV Hızlı Liste Aktarımı",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.textPrimary
                                )
                                Text(
                                    text = "Aynı Wi-Fi'da QR ile tarayıcıdan/uygulamadan veya uzaktan Drive & KZK1 koduyla aktarın.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.textSecondary
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Button(
                                onClick = onOpenTransferHub,
                                colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                                modifier = Modifier.testTag("open_transfer_hub_btn")
                            ) {
                                Text("Aktar")
                            }
                        }
                    }
                }

                // Source Type Chips (Single-account flows active; Bulk is Settings-gated passive below)
                item {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            "firebase_xtream" to "Firebase DNS (Xtream)",
                            "stalker" to "Tekli STB / MAG",
                            "xtream" to "Xtream (Manuel)",
                            "m3u_url" to "M3U URL",
                            "m3u_file" to "Dosya",
                            "server_code" to "Hızlı Kod"
                        ).forEach { (key, label) ->
                            FilterChip(
                                selected = mode == key,
                                onClick = { mode = key; serverCodeError = "" },
                                label = { Text(label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = palette.primary,
                                    selectedLabelColor = Color.White
                                ),
                                modifier = Modifier.testTag("mode_chip_$key")
                            )
                        }
                    }
                }

                // Input Form
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = palette.surface), shape = RoundedCornerShape(14.dp)) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = name,
                                onValueChange = { name = it },
                                label = { Text("Liste Adı (İsteğe bağlı)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("input_playlist_name")
                            )

                            when (mode) {
                                "xtream" -> {
                                    OutlinedTextField(
                                        value = hostOrUrl,
                                        onValueChange = { hostOrUrl = it },
                                        label = { Text("Sunucu Adresi (http://panel.com:8080)") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth().testTag("input_xtream_host")
                                    )
                                    OutlinedTextField(
                                        value = username,
                                        onValueChange = { username = it },
                                        label = { Text("Kullanıcı Adı") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth().testTag("input_xtream_user")
                                    )
                                    OutlinedTextField(
                                        value = password,
                                        onValueChange = { password = it },
                                        label = { Text("Parola") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth().testTag("input_xtream_pass")
                                    )
                                }
                                "m3u_url" -> {
                                    OutlinedTextField(
                                        value = hostOrUrl,
                                        onValueChange = { hostOrUrl = it },
                                        label = { Text("M3U / M3U8 Bağlantısı") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth().testTag("input_m3u_url")
                                    )
                                }
                                "m3u_file" -> {
                                    Button(
                                        onClick = { m3uFilePicker.launch(arrayOf("*/*")) },
                                        colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                                        modifier = Modifier.fillMaxWidth().testTag("pick_m3u_file_btn")
                                    ) {
                                        Icon(Icons.Default.FileOpen, contentDescription = null)
                                        Spacer(Modifier.width(8.dp))
                                        Text("Cihazdan M3U Dosyası Seç (SAF)")
                                    }
                                }
                                "firebase_xtream" -> {
                                    FirebaseXtreamSingleForm(
                                        customName = name,
                                        directory = firebaseDirectory,
                                        isLoadingDirectory = isLoadingFirebaseDirectory,
                                        codeSourceUrl = firebaseCodeSourceUrl,
                                        isDiscovering = isFirebaseDiscovering,
                                        discoveryProgress = firebaseDiscoveryProgress,
                                        xtreamMatches = firebaseXtreamMatches,
                                        isImporting = isImporting,
                                        onLoadDirectory = onLoadFirebaseDirectory,
                                        onUpdateCodeSource = onUpdateFirebaseCodeSource,
                                        onStartDiscovery = onStartFirebaseXtreamDiscovery,
                                        onTogglePauseDiscovery = onTogglePauseFirebaseDiscovery,
                                        onCancelDiscovery = onCancelFirebaseDiscovery,
                                        onConfirmXtreamMatch = onConfirmFirebaseXtreamMatch
                                    )
                                }
                                "stalker" -> {
                                    FirebaseStbSingleForm(
                                        customName = name,
                                        directory = firebaseDirectory,
                                        isLoadingDirectory = isLoadingFirebaseDirectory,
                                        codeSourceUrl = firebaseCodeSourceUrl,
                                        isDiscovering = isFirebaseDiscovering,
                                        discoveryProgress = firebaseDiscoveryProgress,
                                        stbMatches = firebaseStbMatches,
                                        isImporting = isImporting,
                                        onLoadDirectory = onLoadFirebaseDirectory,
                                        onUpdateCodeSource = onUpdateFirebaseCodeSource,
                                        onAddManualStalker = onAddStalker,
                                        onStartStbDiscovery = onStartFirebaseStbDiscovery,
                                        onTogglePauseDiscovery = onTogglePauseFirebaseDiscovery,
                                        onCancelDiscovery = onCancelFirebaseDiscovery,
                                        onConfirmStbMatch = onConfirmFirebaseStbMatch
                                    )
                                }
                                "server_code" -> {
                                    OutlinedTextField(
                                        value = serverCodeInput,
                                        onValueChange = { serverCodeInput = it; serverCodeError = "" },
                                        label = { Text("Hızlı Kod (KZ:..., host|user|pass, user:pass@host veya get.php)") },
                                        minLines = 2,
                                        maxLines = 4,
                                        modifier = Modifier.fillMaxWidth().testTag("input_server_code")
                                    )
                                    if (serverCodeError.isNotBlank()) {
                                        Text(serverCodeError, style = MaterialTheme.typography.labelSmall, color = palette.danger)
                                    }
                                    Button(
                                        onClick = {
                                            val resolved = com.example.data.iptv.ServerCodeResolver.resolve(serverCodeInput)
                                            if (resolved == null) {
                                                serverCodeError = "Sunucu kodu çözümlenemedi. Formatı kontrol edin."
                                            } else {
                                                val display = name.ifBlank { resolved.displayName }
                                                when (resolved.kind) {
                                                    "stalker" -> onAddStalker(display, resolved.host, resolved.macAddress, "MAG254", emptyList())
                                                    "m3u" -> onAddM3uUrl(display, resolved.m3uUrl.ifBlank { resolved.host }, emptyList(), emptyMap(), "")
                                                    else -> onAddXtream(display, resolved.host, resolved.username, resolved.password, emptyList(), emptyMap(), "")
                                                }
                                            }
                                        },
                                        enabled = serverCodeInput.isNotBlank() && !isImporting,
                                        colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                                        modifier = Modifier.fillMaxWidth().testTag("submit_server_code_btn")
                                    ) {
                                        Icon(Icons.Default.Add, contentDescription = null)
                                        Spacer(Modifier.width(8.dp))
                                        Text("Hızlı Kodu Çöz ve Ekle")
                                    }
                                }
                            }

                            if (mode == "xtream" || mode == "m3u_url") {
                                OutlinedTextField(
                                    value = backupHostsText,
                                    onValueChange = { backupHostsText = it },
                                    label = { Text("Yedek DNS / Portal Adresleri (Her satıra bir adres)") },
                                    maxLines = 3,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = epgUrl,
                                    onValueChange = { epgUrl = it },
                                    label = { Text("Özel XMLTV EPG URL (İsteğe bağlı)") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = customUa,
                                    onValueChange = { customUa = it },
                                    label = { Text("Özel User-Agent (İsteğe bağlı)") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )

                                Button(
                                    onClick = {
                                        val backups = backupHostsText.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
                                        val headers = if (customUa.isNotBlank()) mapOf("User-Agent" to customUa.trim()) else emptyMap()
                                        when (mode) {
                                            "xtream" -> onAddXtream(name, hostOrUrl, username, password, backups, headers, epgUrl)
                                            "m3u_url" -> onAddM3uUrl(name, hostOrUrl, backups, headers, epgUrl)
                                        }
                                    },
                                    enabled = hostOrUrl.isNotBlank() && !isImporting,
                                    colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                                    modifier = Modifier.fillMaxWidth().testTag("submit_add_playlist_btn")
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Listeyi Doğrula ve İçe Aktar")
                                }
                            }
                        }
                    }
                }

                // Passive-by-default Bulk Account Mode Gate (controlled from Settings)
                item {
                    BulkAccountModeCard(
                        bulkEnabled = bulkAccountAddEnabled,
                        onOpenLinkTester = onOpenLinkTester,
                        onOpenSettings = onOpenSettings
                    )
                }

                // Existing Playlists + Duplicate Account Merge Section
                if (playlists.isNotEmpty()) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Kayıtlı Listeler (${playlists.size})", style = MaterialTheme.typography.titleMedium, color = palette.textPrimary)
                            OutlinedButton(onClick = onAnalyzeDuplicates, modifier = Modifier.testTag("analyze_duplicates_btn")) {
                                Icon(androidx.compose.material.icons.Icons.AutoMirrored.Filled.MergeType, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Aynı Hesap Analizi")
                            }
                        }
                    }

                    if (duplicateGroups.isNotEmpty()) {
                        items(duplicateGroups, key = { it.identityKey }) { grp ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = palette.primarySoft),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        "Aynı Hesap Bulundu: ${grp.primary.name} (+${grp.duplicates.size} kopya)",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        "Birleştirilecek DNS sayısı: ${grp.mergedHostsPreview.size} • Tasarruf: ~${grp.estimatedRowsSaved} katalog satırı",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = palette.textSecondary
                                    )
                                    Button(
                                        onClick = { onMergeDuplicateGroup(grp) },
                                        colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                                        modifier = Modifier.testTag("confirm_merge_btn")
                                    ) {
                                        Text("Birleştir (Yedek DNS + Favoriler Korunur)")
                                    }
                                }
                            }
                        }
                    }

                    items(playlists, key = { it.id }) { pl ->
                        Card(colors = CardDefaults.cardColors(containerColor = palette.surface), shape = RoundedCornerShape(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(pl.name, style = MaterialTheme.typography.titleSmall, color = palette.textPrimary)
                                    Text(
                                        "${pl.source.uppercase()} • ${pl.liveCount} Canlı • ${pl.vodCount} Film • ${pl.seriesCount} Dizi",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = palette.textSecondary
                                    )
                                    val binding = remember(pl.serverCodeSourcesJson) {
                                        com.example.data.iptv.ServerCodeBinding.fromJson(pl.serverCodeSourcesJson)
                                    }
                                    if (binding != null) {
                                        Text(
                                            "Firebase DNS: ${binding.panelName}" +
                                                (if (binding.code.isNotBlank()) " • Kod ${binding.code}" else "") +
                                                if (binding.autoResolve) " • Oto-DNS" else "",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = palette.primary
                                        )
                                    }
                                    if (pl.expDate.isNotBlank()) {
                                        Text("Bitiş: ${pl.expDate}", style = MaterialTheme.typography.labelSmall, color = palette.primary)
                                    }
                                }
                                Row {
                                    IconButton(onClick = { onEditPlaylist(pl) }, modifier = Modifier.testTag("edit_pl_${pl.id}")) {
                                        Icon(Icons.Default.Edit, contentDescription = "Düzenle", tint = palette.primary)
                                    }
                                    IconButton(onClick = { onDeletePlaylist(pl.id) }) {
                                        Icon(Icons.Default.Delete, contentDescription = "Sil", tint = palette.danger)
                                    }
                                }
                            }
                        }
                    }
                }
                item { Spacer(Modifier.height(32.dp)) }
            }

            // Live Streaming Import Progress Overlay
            if (isImporting && importProgress != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xCC000000)),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        color = palette.surface,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.padding(24.dp).fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text("Katalog Yükleniyor", style = MaterialTheme.typography.titleLarge, color = palette.textPrimary)
                            Text(importProgress.stage, style = MaterialTheme.typography.bodyMedium, color = palette.primary)
                            LinearProgressIndicator(
                                progress = { (importProgress.percent / 100f).coerceIn(0f, 1f) },
                                color = palette.primary,
                                trackColor = palette.border,
                                modifier = Modifier.fillMaxWidth().height(8.dp)
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("%${importProgress.percent} • ${importProgress.itemsProcessed} öğe", style = MaterialTheme.typography.labelMedium, color = palette.textPrimary)
                                Text("${importProgress.elapsedMs / 1000} sn", style = MaterialTheme.typography.labelMedium, color = palette.textSecondary)
                            }
                            OutlinedButton(onClick = onCancelImport, modifier = Modifier.testTag("cancel_import_btn")) {
                                Text("İptal Et (Mevcut Liste Korunur)")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun LinkTesterScreen(
    results: List<LinkTestResult>,
    total: Int,
    isTesting: Boolean,
    onClose: () -> Unit,
    onStartTest: (rawText: String, concurrency: Int) -> Unit,
    onStopTest: () -> Unit,
    onImportHit: (LinkTestResult) -> Unit
) {
    BackHandler { onClose() }
    DisposableEffect(Unit) {
        RemoteKeyDispatcher.isTextInputFocused = true
        onDispose { RemoteKeyDispatcher.isTextInputFocused = false }
    }
    val palette = LocalKizilkanPalette.current
    var rawText by remember { mutableStateOf("") }
    var concurrency by remember { mutableFloatStateOf(10f) }

    Surface(color = palette.background, modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onClose) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Geri", tint = palette.textPrimary)
                    }
                    Text("Paralel Link Test & Hit İçe Aktarım", style = MaterialTheme.typography.headlineSmall, color = palette.textPrimary)
                }
            }

            item {
                OutlinedTextField(
                    value = rawText,
                    onValueChange = { rawText = it },
                    label = { Text("M3U URL, Xtream (host | user | pass) veya MAG (portal | MAC) listesi yapıştırın") },
                    minLines = 4,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth().testTag("link_tester_input")
                )
            }

            item {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Eşzamanlılık: ${concurrency.toInt()}", style = MaterialTheme.typography.labelLarge, color = palette.textPrimary)
                    Slider(
                        value = concurrency,
                        onValueChange = { concurrency = it },
                        valueRange = 1f..50f,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = { onStartTest(rawText, concurrency.toInt()) },
                        enabled = rawText.isNotBlank() && !isTesting,
                        colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                        modifier = Modifier.testTag("start_link_test_btn")
                    ) {
                        Text("Testi Başlat")
                    }
                    if (isTesting) {
                        OutlinedButton(onClick = onStopTest) { Text("Durdur") }
                    }
                }
            }

            if (total > 0) {
                item {
                    val hits = results.count { it.isHit }
                    Text(
                        "İlerleme: ${results.size}/$total • Çalışan (Hit): $hits",
                        style = MaterialTheme.typography.titleSmall,
                        color = palette.primary
                    )
                }
            }

            items(results, key = { it.candidate.id }) { res ->
                Card(colors = CardDefaults.cardColors(containerColor = palette.surface), shape = RoundedCornerShape(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            if (res.isHit) Icons.Default.CheckCircle else Icons.Default.Error,
                            contentDescription = null,
                            tint = if (res.isHit) palette.success else palette.danger
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(res.candidate.host, style = MaterialTheme.typography.titleSmall, color = palette.textPrimary)
                            Text(
                                "${res.candidate.type} • ${res.statusText} • ${res.latencyMs}ms" +
                                    if (res.expDate.isNotBlank()) " • Bitiş: ${res.expDate}" else "",
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.textSecondary
                            )
                        }
                        if (res.isHit) {
                            Button(
                                onClick = { onImportHit(res) },
                                colors = ButtonDefaults.buttonColors(containerColor = palette.primary)
                            ) { Text("Ekle") }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}
