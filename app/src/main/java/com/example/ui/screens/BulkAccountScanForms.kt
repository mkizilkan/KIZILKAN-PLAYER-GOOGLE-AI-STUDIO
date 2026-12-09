package com.example.ui.screens

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.db.ScanSessionEntity
import com.example.data.iptv.BulkServerSourceMode
import com.example.data.iptv.DirectoryPanel
import com.example.data.iptv.DirectoryScope
import com.example.data.iptv.DirectoryStatsSummary
import com.example.data.iptv.MagAccountStatus
import com.example.data.iptv.MagBudgetProfile
import com.example.data.iptv.MagCandidateKind
import com.example.data.iptv.MagDiscoveryScope
import com.example.data.scan.BulkMagPhase
import com.example.data.scan.MacRangeGenerator
import com.example.data.scan.MagBulkResultItem
import com.example.data.scan.MagBulkUiState
import com.example.data.scan.ScanArchiveCodec
import com.example.data.scan.XtreamAccountScanStatus
import com.example.data.scan.XtreamBulkCandidate
import com.example.data.scan.XtreamBulkParser
import com.example.data.scan.XtreamBulkResultItem
import com.example.data.scan.XtreamBulkUiState
import com.example.ui.theme.LocalKizilkanPalette

@Composable
fun ResumableScanSessionsBanner(
    sessions: List<ScanSessionEntity>,
    onResume: (ScanSessionEntity) -> Unit,
    onDelete: (String) -> Unit
) {
    val resumable = remember(sessions) {
        sessions.filter { it.status == "PAUSED" || (it.status == "RUNNING" && it.processedCount < it.totalCount) }
            .take(3)
    }
    if (resumable.isEmpty()) return
    val palette = LocalKizilkanPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        resumable.forEach { sess ->
            Card(
                colors = CardDefaults.cardColors(containerColor = palette.surfaceElevated),
                border = BorderStroke(1.dp, palette.primary),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().testTag("resumable_scan_${sess.id}")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            "Yarım Kalan Tarama: ${sess.name}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = palette.textPrimary
                        )
                        Text(
                            "${sess.processedCount}/${sess.totalCount} işlendi • ${sess.hitCount} çalışan bulundu",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.textSecondary
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Button(
                            onClick = { onResume(sess) },
                            colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                            modifier = Modifier.testTag("resume_scan_btn_${sess.id}")
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Devam")
                        }
                        IconButton(onClick = { onDelete(sess.id) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Oturumu Temizle", tint = palette.danger)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BulkMagScanForm(
    state: MagBulkUiState,
    firebaseDirectory: List<DirectoryPanel> = emptyList(),
    firebaseDirectoryStats: DirectoryStatsSummary? = null,
    isLoadingFirebaseDirectory: Boolean = false,
    workingProxyCount: Int,
    isImporting: Boolean,
    onLoadFirebaseDirectory: (Boolean) -> Unit = {},
    onStartScan: (
        portals: List<String>,
        macs: List<String>,
        explicitPairs: List<Pair<String, String>>,
        scope: MagDiscoveryScope,
        budget: MagBudgetProfile,
        concurrency: Int,
        manualSelection: Boolean,
        useProxyPool: Boolean,
        verifyFirstFrame: Boolean,
        preferredProfile: String,
        serverCode: String
    ) -> Unit,
    onTogglePause: () -> Unit,
    onStop: () -> Unit,
    onToggleCandidate: (String) -> Unit,
    onProceedSelectedCandidates: () -> Unit,
    onRetryUncertain: () -> Unit,
    onToggleResultSelection: (String) -> Unit,
    onSelectAllAddable: () -> Unit,
    onImportSelected: (List<MagBulkResultItem>) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val palette = LocalKizilkanPalette.current
    val context = LocalContext.current

    var serverMode by remember { mutableStateOf(BulkServerSourceMode.MANUAL) }
    var serverCode by remember { mutableStateOf("") }
    var dirScope by remember { mutableStateOf(DirectoryScope.ALL) }
    var selectedPanels by remember { mutableStateOf<List<DirectoryPanel>>(emptyList()) }
    var selectedHostsOverride by remember { mutableStateOf<List<String>?>(null) }

    var portalsText by remember { mutableStateOf("") }
    var macsText by remember { mutableStateOf("") }
    var explicitPairs by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var showMacGenerator by remember { mutableStateOf(false) }
    var genMode by remember { mutableStateOf("count") } // "count" | "range"
    var genStartMac by remember { mutableStateOf("00:1A:79:00:00:01") }
    var genEndMac by remember { mutableStateOf("00:1A:79:00:00:20") }
    var genCountText by remember { mutableStateOf("20") }
    var genError by remember { mutableStateOf("") }

    var scope by remember { mutableStateOf(MagDiscoveryScope.FALLBACK) }
    var budget by remember { mutableStateOf(MagBudgetProfile.BALANCED) }
    var concurrency by remember { mutableFloatStateOf(10f) }
    var manualSelection by remember { mutableStateOf(false) }
    var useProxyPool by remember { mutableStateOf(false) }
    var verifyFirstFrame by remember { mutableStateOf(false) }
    var preferredProfile by remember { mutableStateOf("MAG254") }
    var statusFilter by remember { mutableStateOf<MagAccountStatus?>(null) }
    var pendingExportText by remember { mutableStateOf<String?>(null) }

    val importFileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val text = readTextFromUri(context, uri)
            if (text.isNotBlank()) {
                val archivePairs = ScanArchiveCodec.importMagArchivePairs(text)
                if (archivePairs.isNotEmpty()) {
                    explicitPairs = (explicitPairs + archivePairs).distinct()
                    val pSet = archivePairs.map { it.first }.distinct()
                    val mSet = archivePairs.map { it.second }.distinct()
                    portalsText = (portalsText.lines() + pSet).filter { it.isNotBlank() }.distinct().joinToString("\n")
                    macsText = (macsText.lines() + mSet).filter { it.isNotBlank() }.distinct().joinToString("\n")
                    serverMode = BulkServerSourceMode.MANUAL
                    onShowMessage("MAG arşivinden ${archivePairs.size} portal-MAC çifti yüklendi.")
                } else {
                    val foundPortals = MacRangeGenerator.extractPortalUrls(text)
                    val foundMacs = MacRangeGenerator.extractMacsFromText(text)
                    if (foundPortals.isNotEmpty()) {
                        portalsText = (portalsText.lines() + foundPortals).filter { it.isNotBlank() }.distinct().joinToString("\n")
                        serverMode = BulkServerSourceMode.MANUAL
                    }
                    if (foundMacs.isNotEmpty()) {
                        macsText = (macsText.lines() + foundMacs).filter { it.isNotBlank() }.distinct().joinToString("\n")
                    }
                    onShowMessage("${foundPortals.size} portal ve ${foundMacs.size} MAC dosyadan alındı.")
                }
            }
        }
    }

    val exportFileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        val payload = pendingExportText
        pendingExportText = null
        if (uri != null && payload != null) {
            val ok = writeTextToUri(context, uri, payload)
            onShowMessage(if (ok) "MAG tarama arşivi kaydedildi." else "Dosya kaydedilemedi.")
        }
    }

    val resolvedTarget = remember(serverMode, serverCode, portalsText, firebaseDirectory, dirScope, selectedPanels, selectedHostsOverride) {
        BulkServerTargetResolver.resolveTargets(
            mode = serverMode,
            serverCode = serverCode,
            manualHostsText = portalsText,
            directory = firebaseDirectory,
            scope = dirScope,
            selectedPanels = selectedPanels,
            selectedHostsOverride = selectedHostsOverride
        )
    }
    val parsedPortals = resolvedTarget.hosts
    val parsedMacs = remember(macsText) { MacRangeGenerator.extractMacsFromText(macsText) }
    val estimatedJobs = remember(parsedPortals, parsedMacs, explicitPairs) {
        MacRangeGenerator.buildMagCartesianJobs(parsedPortals, parsedMacs, explicitPairs).size
    }
    val canStartByCode = serverMode == BulkServerSourceMode.CODE && serverCode.isNotBlank() && parsedMacs.isNotEmpty()
    val canStart = (estimatedJobs > 0 || canStartByCode) && !state.isRunning && !isImporting

    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.testTag("bulk_mag_form")) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Çoklu MAG (STB) — Kod, Panel & Manuel DNS",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = palette.textPrimary,
                modifier = Modifier.weight(1f)
            )
            OutlinedButton(
                onClick = { importFileLauncher.launch(arrayOf("text/*", "application/json", "*/*")) },
                modifier = Modifier.testTag("bulk_mag_import_file_btn")
            ) {
                Icon(Icons.Default.FileOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Dosya / Arşiv")
            }
        }

        BulkServerTargetSelector(
            tagPrefix = "bulk_mag",
            mode = serverMode,
            onModeChange = { serverMode = it },
            serverCode = serverCode,
            onServerCodeChange = { serverCode = it },
            manualHostsText = portalsText,
            onManualHostsChange = { portalsText = it },
            manualInputLabel = "Manuel Portal / DNS:Port Listesi (Her satıra bir adres — port/yol isteğe bağlı)",
            manualInputTestTag = "bulk_mag_portals_input",
            directory = firebaseDirectory,
            directoryStats = firebaseDirectoryStats,
            isLoadingDirectory = isLoadingFirebaseDirectory,
            scope = dirScope,
            onScopeChange = { dirScope = it },
            selectedPanels = selectedPanels,
            selectedHostsOverride = selectedHostsOverride,
            onSelectPanels = { panels, hosts ->
                selectedPanels = panels
                selectedHostsOverride = hosts
            },
            onLoadDirectory = onLoadFirebaseDirectory
        )

        OutlinedTextField(
            value = macsText,
            onValueChange = { macsText = it.uppercase() },
            label = { Text("MAC Listesi (Serbest metin veya her satıra bir MAC)") },
            minLines = 2,
            maxLines = 5,
            modifier = Modifier.fillMaxWidth().testTag("bulk_mag_macs_input")
        )

        // Collapsible MAC Range Generator
        OutlinedButton(
            onClick = { showMacGenerator = !showMacGenerator },
            modifier = Modifier.fillMaxWidth().testTag("toggle_mac_generator_btn")
        ) {
            Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(if (showMacGenerator) "MAC Aralığı Üreticisini Gizle" else "MAC Aralığı Üretici (Başlangıç-Bitiş / Adet)")
        }

        AnimatedVisibility(visible = showMacGenerator) {
            Surface(
                color = palette.surfaceElevated,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = genMode == "count",
                            onClick = { genMode = "count"; genError = "" },
                            label = { Text("Başlangıç + Adet") }
                        )
                        FilterChip(
                            selected = genMode == "range",
                            onClick = { genMode = "range"; genError = "" },
                            label = { Text("Başlangıç – Bitiş") }
                        )
                    }
                    OutlinedTextField(
                        value = genStartMac,
                        onValueChange = { genStartMac = it.uppercase(); genError = "" },
                        label = { Text("Başlangıç MAC") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("mac_gen_start_input")
                    )
                    if (genMode == "count") {
                        OutlinedTextField(
                            value = genCountText,
                            onValueChange = { genCountText = it.filter { ch -> ch.isDigit() }.take(4); genError = "" },
                            label = { Text("Adet (En fazla ${MacRangeGenerator.MAX_GENERATED_MACS})") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("mac_gen_count_input")
                        )
                    } else {
                        OutlinedTextField(
                            value = genEndMac,
                            onValueChange = { genEndMac = it.uppercase(); genError = "" },
                            label = { Text("Bitiş MAC") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("mac_gen_end_input")
                        )
                    }
                    if (genError.isNotBlank()) {
                        Text(genError, style = MaterialTheme.typography.labelSmall, color = palette.danger)
                    }
                    Button(
                        onClick = {
                            val res = if (genMode == "count") {
                                MacRangeGenerator.generateByCount(genStartMac, genCountText.toIntOrNull() ?: 10)
                            } else {
                                MacRangeGenerator.generateByRange(genStartMac, genEndMac)
                            }
                            res.onSuccess { generated ->
                                val combined = (parsedMacs + generated).distinct()
                                macsText = combined.joinToString("\n")
                                genError = ""
                                onShowMessage("${generated.size} MAC üretildi ve listeye eklendi.")
                            }.onFailure { err ->
                                genError = err.message ?: "MAC üretilemedi"
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                        modifier = Modifier.fillMaxWidth().testTag("mac_gen_apply_btn")
                    ) {
                        Text("MAC Listesine Ekle")
                    }
                }
            }
        }

        // Discovery Scope & Budget & MAG Profile Chips
        Text("Port & Yol Keşif Kapsamı", style = MaterialTheme.typography.labelMedium, color = palette.textSecondary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            MagDiscoveryScope.entries.forEach { sc ->
                FilterChip(
                    selected = scope == sc,
                    onClick = { scope = sc },
                    label = { Text(sc.label) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = palette.primary, selectedLabelColor = Color.White),
                    modifier = Modifier.testTag("mag_scope_${sc.key}")
                )
            }
        }

        Text("Host Keşif Bütçesi ve Profil", style = MaterialTheme.typography.labelMedium, color = palette.textSecondary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            MagBudgetProfile.entries.forEach { b ->
                FilterChip(
                    selected = budget == b,
                    onClick = { budget = b },
                    label = { Text(b.label) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = palette.primary, selectedLabelColor = Color.White)
                )
            }
            listOf("MAG254", "MAG320", "MAG250").forEach { prof ->
                FilterChip(
                    selected = preferredProfile == prof,
                    onClick = { preferredProfile = prof },
                    label = { Text(prof) }
                )
            }
        }

        // Concurrency slider (1..100)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Paralellik: ${concurrency.toInt()}", style = MaterialTheme.typography.labelLarge, color = palette.textPrimary)
            Slider(
                value = concurrency,
                onValueChange = { concurrency = it },
                valueRange = 1f..100f,
                modifier = Modifier.weight(1f)
            )
        }

        // Toggles: Manual Portal Picker, Proxy Pool, FrameProbe
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Portal Adaylarını Ben Seçeceğim", style = MaterialTheme.typography.bodySmall, color = palette.textPrimary)
            Switch(checked = manualSelection, onCheckedChange = { manualSelection = it }, modifier = Modifier.testTag("mag_manual_select_switch"))
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Proxy Havuzu Kullan ($workingProxyCount çalışan)", style = MaterialTheme.typography.bodySmall, color = palette.textPrimary)
            Switch(checked = useProxyPool, onCheckedChange = { useProxyPool = it })
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("İlk Kare Canlılık Testi (FrameProbe)", style = MaterialTheme.typography.bodySmall, color = palette.textPrimary)
            Switch(checked = verifyFirstFrame, onCheckedChange = { verifyFirstFrame = it })
        }

        // Summary + Start/Pause/Stop controls
        Text(
            text = if (canStartByCode && parsedPortals.isEmpty()) {
                "Sunucu Kodu '${serverCode.trim()}' tarama başlarken Firebase'den çözülecek × ${parsedMacs.size} MAC"
            } else {
                "Hazır Matris: ${parsedPortals.size} host × ${parsedMacs.size} MAC = $estimatedJobs iş (max ${MacRangeGenerator.MAX_BULK_MAG_JOBS})"
            },
            style = MaterialTheme.typography.labelMedium,
            color = palette.primary
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = {
                    onStartScan(
                        parsedPortals,
                        parsedMacs,
                        explicitPairs,
                        scope,
                        budget,
                        concurrency.toInt(),
                        manualSelection,
                        useProxyPool,
                        verifyFirstFrame,
                        preferredProfile,
                        resolvedTarget.serverCode
                    )
                },
                enabled = canStart,
                colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                modifier = Modifier.weight(1f).testTag("start_bulk_mag_btn")
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Çoklu MAG Başlat")
            }
            if (state.isRunning) {
                OutlinedButton(onClick = onTogglePause, modifier = Modifier.testTag("pause_bulk_mag_btn")) {
                    Icon(if (state.isPaused) Icons.Default.PlayArrow else Icons.Default.Pause, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text(if (state.isPaused) "Devam" else "Duraklat")
                }
                OutlinedButton(onClick = onStop, modifier = Modifier.testTag("stop_bulk_mag_btn")) {
                    Icon(Icons.Default.Stop, contentDescription = "Durdur", tint = palette.danger)
                }
            }
        }

        // Phase & live status card
        if (state.phase != BulkMagPhase.IDLE || state.statusMessage.isNotBlank()) {
            Surface(color = palette.surfaceElevated, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(state.phase.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = palette.primary)
                    if (state.statusMessage.isNotBlank()) {
                        Text(state.statusMessage, style = MaterialTheme.typography.bodySmall, color = palette.textPrimary)
                    }
                    if (state.totalJobs > 0) {
                        LinearProgressIndicator(
                            progress = { (state.processedJobs.toFloat() / state.totalJobs.coerceAtLeast(1)).coerceIn(0f, 1f) },
                            color = palette.primary,
                            trackColor = palette.border,
                            modifier = Modifier.fillMaxWidth().height(6.dp)
                        )
                    }
                }
            }
        }

        // Phase 1/2 Discovered Portal Candidates (with Manual Selection support)
        if (state.discoveredCandidates.isNotEmpty()) {
            Text(
                "Keşfedilen Portal Adayları (${state.discoveredCandidates.size})",
                style = MaterialTheme.typography.titleSmall,
                color = palette.textPrimary
            )
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                state.discoveredCandidates.forEach { cand ->
                    val checked = cand.id in state.selectedCandidateIds
                    Surface(
                        color = palette.surfaceElevated,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onToggleCandidate(cand.id) }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Checkbox(checked = checked, onCheckedChange = { onToggleCandidate(cand.id) })
                            Column(modifier = Modifier.weight(1f)) {
                                Text(cand.endpoint, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = palette.textPrimary)
                                Text(
                                    "${cand.kind.label} • ${cand.confidence.label} (${cand.family.key}) • Port ${cand.port} • ${cand.resolvedBy}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (cand.kind == MagCandidateKind.API) palette.success else palette.textSecondary
                                )
                            }
                        }
                    }
                }
            }
            if (state.phase == BulkMagPhase.SELECTION) {
                Button(
                    onClick = onProceedSelectedCandidates,
                    enabled = state.selectedCandidateIds.isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                    modifier = Modifier.fillMaxWidth().testTag("proceed_selected_mag_candidates_btn")
                ) {
                    Text("Seçili ${state.selectedCandidateIds.size} Portalla MAC Doğrulamaya Geç")
                }
            }
        }

        // Phase 3 Results + 8-State Filter Chips + Retry + Multi-Select Import + Archive Export
        if (state.results.isNotEmpty()) {
            HorizontalDivider(color = palette.border)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                FilterChip(
                    selected = statusFilter == null,
                    onClick = { statusFilter = null },
                    label = { Text("Tümü (${state.results.size})") }
                )
                MagAccountStatus.entries.forEach { st ->
                    val count = state.results.count { it.status == st }
                    if (count > 0) {
                        FilterChip(
                            selected = statusFilter == st,
                            onClick = { statusFilter = if (statusFilter == st) null else st },
                            label = { Text("${st.label} ($count)") }
                        )
                    }
                }
            }

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = onSelectAllAddable) { Text("Geçerlileri Seç") }
                if (state.uncertainCount > 0 && !state.isRunning) {
                    OutlinedButton(onClick = onRetryUncertain, modifier = Modifier.testTag("retry_uncertain_mag_btn")) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Belirsizleri Yeniden Dene (${state.uncertainCount})")
                    }
                }
                OutlinedButton(
                    onClick = {
                        pendingExportText = ScanArchiveCodec.exportMagResultsTxt(state.results, masked = false)
                        exportFileLauncher.launch("kizilkan_mag_arsiv.txt")
                    }
                ) {
                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Tam TXT")
                }
                OutlinedButton(
                    onClick = {
                        pendingExportText = ScanArchiveCodec.exportMagResultsTxt(state.results, masked = true)
                        exportFileLauncher.launch("kizilkan_mag_maskeli.txt")
                    }
                ) { Text("Maskeli TXT") }
                OutlinedButton(
                    onClick = {
                        pendingExportText = ScanArchiveCodec.exportMagResultsJson(state.results)
                        exportFileLauncher.launch("kizilkan_mag_arsiv.json")
                    }
                ) { Text("JSON") }
            }

            val selectedItems = state.results.filter { it.id in state.selectedResultIds }
            if (selectedItems.isNotEmpty()) {
                Button(
                    onClick = { onImportSelected(selectedItems) },
                    enabled = !isImporting,
                    colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                    modifier = Modifier.fillMaxWidth().testTag("import_selected_mag_btn")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Seçili ${selectedItems.size} MAG Hesabını Listeye Ekle")
                }
            }

            val filtered = remember(state.results, statusFilter) {
                if (statusFilter == null) state.results else state.results.filter { it.status == statusFilter }
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                filtered.take(120).forEach { r ->
                    val checked = r.id in state.selectedResultIds
                    val badgeColor = when (r.status) {
                        MagAccountStatus.VALID -> palette.success
                        MagAccountStatus.PROBABLE, MagAccountStatus.UNVERIFIED -> palette.warning
                        MagAccountStatus.PROTECTED -> palette.primary
                        else -> palette.danger
                    }
                    Surface(
                        color = palette.surfaceElevated,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().clickable { onToggleResultSelection(r.id) }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Checkbox(checked = checked, onCheckedChange = { onToggleResultSelection(r.id) })
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${r.mac} • ${r.status.label}", style = MaterialTheme.typography.titleSmall, color = badgeColor, fontWeight = FontWeight.Bold)
                                Text(r.endpoint, style = MaterialTheme.typography.labelSmall, color = palette.textPrimary)
                                Text(
                                    "${r.detail}${if (r.expDate.isNotBlank()) " • Bitiş: ${r.expDate}" else ""} • ${r.latencyMs}ms" +
                                        (r.frameVerified?.let { ok -> if (ok) " • İlk Kare OK" else " • Kare Yok (${r.frameReason})" } ?: ""),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.textSecondary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BulkXtreamScanForm(
    state: XtreamBulkUiState,
    firebaseDirectory: List<DirectoryPanel>,
    firebaseDirectoryStats: DirectoryStatsSummary? = null,
    isLoadingFirebaseDirectory: Boolean = false,
    workingProxyCount: Int,
    isImporting: Boolean,
    onLoadFirebaseDirectory: (Boolean) -> Unit,
    onStartScan: (
        candidates: List<XtreamBulkCandidate>,
        selectedDirectoryHosts: List<String>,
        concurrency: Int,
        timeoutSec: Long,
        useProxyPool: Boolean,
        verifyFirstFrame: Boolean,
        serverCode: String
    ) -> Unit,
    onTogglePause: () -> Unit,
    onStop: () -> Unit,
    onRetryFailed: () -> Unit,
    onToggleResultSelection: (String) -> Unit,
    onSelectAllActive: () -> Unit,
    onImportSelected: (List<XtreamBulkResultItem>) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val palette = LocalKizilkanPalette.current
    val context = LocalContext.current

    var serverMode by remember { mutableStateOf(BulkServerSourceMode.CODE) }
    var serverCode by remember { mutableStateOf("") }
    var manualDnsText by remember { mutableStateOf("") }
    var dirScope by remember { mutableStateOf(DirectoryScope.ALL) }
    var selectedPanels by remember { mutableStateOf<List<DirectoryPanel>>(emptyList()) }
    var selectedHostsOverride by remember { mutableStateOf<List<String>?>(null) }

    var rawInput by remember { mutableStateOf("") }
    var concurrency by remember { mutableFloatStateOf(12f) }
    var timeoutSec by remember { mutableFloatStateOf(8f) }
    var useProxyPool by remember { mutableStateOf(false) }
    var verifyFirstFrame by remember { mutableStateOf(false) }
    var statusFilter by remember { mutableStateOf<XtreamAccountScanStatus?>(null) }
    var pendingExportText by remember { mutableStateOf<String?>(null) }

    val parseSummary = remember(rawInput) { XtreamBulkParser.parse(rawInput) }
    val resolvedTarget = remember(serverMode, serverCode, manualDnsText, firebaseDirectory, dirScope, selectedPanels, selectedHostsOverride) {
        BulkServerTargetResolver.resolveTargets(
            mode = serverMode,
            serverCode = serverCode,
            manualHostsText = manualDnsText,
            directory = firebaseDirectory,
            scope = dirScope,
            selectedPanels = selectedPanels,
            selectedHostsOverride = selectedHostsOverride
        )
    }

    val importFileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val text = readTextFromUri(context, uri)
            if (text.isNotBlank()) {
                rawInput = if (rawInput.isBlank()) text else "$rawInput\n$text"
                val parsed = XtreamBulkParser.parse(text)
                onShowMessage("Dosyadan ${parsed.candidates.size} Xtream hesabı ayrıştırıldı.")
            }
        }
    }

    val exportFileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        val payload = pendingExportText
        pendingExportText = null
        if (uri != null && payload != null) {
            val ok = writeTextToUri(context, uri, payload)
            onShowMessage(if (ok) "Xtream tarama arşivi kaydedildi." else "Dosya kaydedilemedi.")
        }
    }

    val hasTargetForServerless = when (serverMode) {
        BulkServerSourceMode.CODE -> serverCode.isNotBlank() || resolvedTarget.hosts.isNotEmpty()
        BulkServerSourceMode.DIRECTORY -> selectedPanels.isNotEmpty()
        BulkServerSourceMode.UNKNOWN -> true
        BulkServerSourceMode.MANUAL -> resolvedTarget.hosts.isNotEmpty()
    }
    val canStart = parseSummary.candidates.isNotEmpty() &&
        (parseSummary.directHostCount > 0 || hasTargetForServerless) &&
        !state.isRunning &&
        !isImporting

    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.testTag("bulk_xtream_form")) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Çoklu Xtream — Kod, Panel & Manuel DNS",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = palette.textPrimary,
                modifier = Modifier.weight(1f)
            )
            OutlinedButton(
                onClick = { importFileLauncher.launch(arrayOf("text/*", "application/json", "*/*")) },
                modifier = Modifier.testTag("bulk_xtream_import_file_btn")
            ) {
                Icon(Icons.Default.FileOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("TXT/CSV/JSON")
            }
        }

        BulkServerTargetSelector(
            tagPrefix = "bulk_xtream",
            mode = serverMode,
            onModeChange = { serverMode = it },
            serverCode = serverCode,
            onServerCodeChange = { serverCode = it },
            manualHostsText = manualDnsText,
            onManualHostsChange = { manualDnsText = it },
            manualInputLabel = "Manuel DNS Adresi:Port (Her satıra bir adres — örn: http://panel.com:8080)",
            manualInputTestTag = "bulk_xtream_manual_dns_input",
            directory = firebaseDirectory,
            directoryStats = firebaseDirectoryStats,
            isLoadingDirectory = isLoadingFirebaseDirectory,
            scope = dirScope,
            onScopeChange = { dirScope = it },
            selectedPanels = selectedPanels,
            selectedHostsOverride = selectedHostsOverride,
            onSelectPanels = { panels, hosts ->
                selectedPanels = panels
                selectedHostsOverride = hosts
            },
            onLoadDirectory = onLoadFirebaseDirectory
        )

        OutlinedTextField(
            value = rawInput,
            onValueChange = { rawInput = it },
            label = { Text("Hesap Listesi (user:pass, host|user|pass, get.php, CSV/JSON veya Arşiv)") },
            minLines = 4,
            maxLines = 8,
            modifier = Modifier.fillMaxWidth().testTag("bulk_xtream_input")
        )

        if (parseSummary.candidates.isNotEmpty() || rawInput.isNotBlank()) {
            val targetInfo = when (serverMode) {
                BulkServerSourceMode.CODE -> if (resolvedTarget.hosts.isNotEmpty()) "${resolvedTarget.hosts.size} kod DNS" else if (serverCode.isNotBlank()) "Kod: ${serverCode.trim()}" else "Kod bekleniyor"
                BulkServerSourceMode.DIRECTORY -> "${selectedPanels.size} panel (${resolvedTarget.hosts.size} DNS)"
                BulkServerSourceMode.UNKNOWN -> if (selectedPanels.isNotEmpty()) "${selectedPanels.size} seçili panel (${resolvedTarget.hosts.size} DNS)" else "Tümü (${resolvedTarget.hosts.size} DNS)"
                BulkServerSourceMode.MANUAL -> "${resolvedTarget.hosts.size} manuel DNS"
            }
            Surface(color = palette.primarySoft, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                Text(
                    "${parseSummary.candidates.size} hesap algılandı • ${parseSummary.directHostCount} doğrudan sunucu • ${parseSummary.firebaseLookupCount} hedef sunucuda taranacak ($targetInfo)",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textPrimary,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Paralellik: ${concurrency.toInt()}", style = MaterialTheme.typography.labelLarge, color = palette.textPrimary)
            Slider(value = concurrency, onValueChange = { concurrency = it }, valueRange = 1f..100f, modifier = Modifier.weight(1f))
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Zaman Aşımı: ${timeoutSec.toInt()} sn", style = MaterialTheme.typography.labelLarge, color = palette.textPrimary)
            Slider(value = timeoutSec, onValueChange = { timeoutSec = it }, valueRange = 4f..20f, modifier = Modifier.weight(1f))
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Proxy Havuzu Kullan ($workingProxyCount çalışan)", style = MaterialTheme.typography.bodySmall, color = palette.textPrimary)
            Switch(checked = useProxyPool, onCheckedChange = { useProxyPool = it })
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("İlk Kare Canlılık Testi (FrameProbe)", style = MaterialTheme.typography.bodySmall, color = palette.textPrimary)
            Switch(checked = verifyFirstFrame, onCheckedChange = { verifyFirstFrame = it })
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = {
                    onStartScan(
                        parseSummary.candidates,
                        resolvedTarget.hosts,
                        concurrency.toInt(),
                        timeoutSec.toLong(),
                        useProxyPool,
                        verifyFirstFrame,
                        resolvedTarget.serverCode
                    )
                },
                enabled = canStart,
                colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                modifier = Modifier.weight(1f).testTag("start_bulk_xtream_btn")
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Çoklu Xtream Başlat")
            }
            if (state.isRunning) {
                OutlinedButton(onClick = onTogglePause, modifier = Modifier.testTag("pause_bulk_xtream_btn")) {
                    Icon(if (state.isPaused) Icons.Default.PlayArrow else Icons.Default.Pause, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text(if (state.isPaused) "Devam" else "Duraklat")
                }
                OutlinedButton(onClick = onStop, modifier = Modifier.testTag("stop_bulk_xtream_btn")) {
                    Icon(Icons.Default.Stop, contentDescription = "Durdur", tint = palette.danger)
                }
            }
        }

        if (state.totalJobs > 0 || state.statusMessage.isNotBlank()) {
            Surface(color = palette.surfaceElevated, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(state.statusMessage, style = MaterialTheme.typography.bodySmall, color = palette.textPrimary)
                    if (state.totalJobs > 0) {
                        LinearProgressIndicator(
                            progress = { (state.processedJobs.toFloat() / state.totalJobs.coerceAtLeast(1)).coerceIn(0f, 1f) },
                            color = palette.primary,
                            trackColor = palette.border,
                            modifier = Modifier.fillMaxWidth().height(6.dp)
                        )
                    }
                }
            }
        }

        if (state.results.isNotEmpty()) {
            HorizontalDivider(color = palette.border)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                FilterChip(
                    selected = statusFilter == null,
                    onClick = { statusFilter = null },
                    label = { Text("Tümü (${state.results.size})") }
                )
                XtreamAccountScanStatus.entries.forEach { st ->
                    val count = state.results.count { it.status == st }
                    if (count > 0) {
                        FilterChip(
                            selected = statusFilter == st,
                            onClick = { statusFilter = if (statusFilter == st) null else st },
                            label = { Text("${st.label} ($count)") }
                        )
                    }
                }
            }

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = onSelectAllActive) { Text("Aktifleri Seç") }
                if (state.retryableCount > 0 && !state.isRunning) {
                    OutlinedButton(onClick = onRetryFailed, modifier = Modifier.testTag("retry_bulk_xtream_btn")) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Yeniden Dene (${state.retryableCount})")
                    }
                }
                OutlinedButton(
                    onClick = {
                        pendingExportText = ScanArchiveCodec.exportXtreamResultsTxt(state.results, masked = false)
                        exportFileLauncher.launch("kizilkan_xtream_arsiv.txt")
                    }
                ) {
                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Tam TXT")
                }
                OutlinedButton(
                    onClick = {
                        pendingExportText = ScanArchiveCodec.exportXtreamResultsTxt(state.results, masked = true)
                        exportFileLauncher.launch("kizilkan_xtream_maskeli.txt")
                    }
                ) { Text("Maskeli TXT") }
                OutlinedButton(
                    onClick = {
                        pendingExportText = ScanArchiveCodec.exportXtreamResultsJson(state.results)
                        exportFileLauncher.launch("kizilkan_xtream_arsiv.json")
                    }
                ) { Text("JSON") }
            }

            val selectedItems = state.results.filter { it.id in state.selectedResultIds }
            if (selectedItems.isNotEmpty()) {
                Button(
                    onClick = { onImportSelected(selectedItems) },
                    enabled = !isImporting,
                    colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                    modifier = Modifier.fillMaxWidth().testTag("import_selected_xtream_btn")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Seçili ${selectedItems.size} Xtream Hesabını Listeye Ekle")
                }
            }

            val filtered = remember(state.results, statusFilter) {
                if (statusFilter == null) state.results else state.results.filter { it.status == statusFilter }
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                filtered.take(120).forEach { r ->
                    val checked = r.id in state.selectedResultIds
                    val badgeColor = when (r.status) {
                        XtreamAccountScanStatus.ACTIVE -> palette.success
                        XtreamAccountScanStatus.PROTECTED -> palette.primary
                        else -> palette.danger
                    }
                    Surface(
                        color = palette.surfaceElevated,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().clickable { onToggleResultSelection(r.id) }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Checkbox(checked = checked, onCheckedChange = { onToggleResultSelection(r.id) })
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${r.username} • ${r.status.label}", style = MaterialTheme.typography.titleSmall, color = badgeColor, fontWeight = FontWeight.Bold)
                                Text(r.resolvedHost, style = MaterialTheme.typography.labelSmall, color = palette.textPrimary)
                                Text(
                                    "${r.detail}${if (r.expDate.isNotBlank()) " • Bitiş: ${r.expDate}" else ""} • ${r.activeConnections}/${r.maxConnections} bağl. • ${r.latencyMs}ms" +
                                        (r.frameVerified?.let { ok -> if (ok) " • İlk Kare OK" else " • Kare Yok (${r.frameReason})" } ?: ""),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.textSecondary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun readTextFromUri(context: Context, uri: Uri): String = runCatching {
    context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
}.getOrDefault("")

private fun writeTextToUri(context: Context, uri: Uri, content: String): Boolean = runCatching {
    context.contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use { it.write(content) }
    true
}.getOrDefault(false)
