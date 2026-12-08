package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.data.iptv.DirectoryPanel
import com.example.data.iptv.DirectoryScope
import com.example.data.iptv.DiscoveryProgress
import com.example.data.iptv.DnsReachabilityResult
import com.example.data.iptv.FirebaseDnsClient
import com.example.data.iptv.FirebaseDnsDirectory
import com.example.data.iptv.ScanSpeedProfile
import com.example.data.iptv.SingleDiscoveryMode
import com.example.data.iptv.StbAddMode
import com.example.data.iptv.StbDiscoveryMatch
import com.example.data.iptv.XtreamDiscoveryMatch
import com.example.ui.theme.LocalKizilkanPalette
import com.example.ui.tv.tvFocusSurface
import kotlinx.coroutines.launch

/**
 * Shared Firebase RTDB Panel Directory Picker (Splayer + MasterIPTV) with Turkish multi-word search,
 * progressive "+200 Daha fazla göster" pagination, and credential-free DNS reachability modal.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FirebasePanelDirectoryBox(
    directory: List<DirectoryPanel>,
    isLoadingDirectory: Boolean,
    scope: DirectoryScope,
    selectedPanel: DirectoryPanel?,
    selectedHostsOverride: List<String>?,
    onScopeChange: (DirectoryScope) -> Unit,
    onRefreshDirectory: (Boolean) -> Unit,
    onSelectPanel: (DirectoryPanel, List<String>?) -> Unit
) {
    val palette = LocalKizilkanPalette.current
    var search by remember { mutableStateOf("") }
    var visibleCount by remember(scope, search) { mutableIntStateOf(60) }
    var dnsPickerPanel by remember { mutableStateOf<DirectoryPanel?>(null) }

    val matched = remember(directory, scope, search) {
        FirebaseDnsDirectory.filterDirectory(directory, scope, search)
    }
    val shown = remember(matched, visibleCount) { matched.take(visibleCount) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            DirectoryScope.entries.forEach { sc ->
                FilterChip(
                    selected = scope == sc,
                    onClick = { onScopeChange(sc) },
                    label = { Text(sc.label) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = palette.primary,
                        selectedLabelColor = Color.White
                    ),
                    modifier = Modifier.testTag("firebase_scope_${sc.key}")
                )
            }
            OutlinedButton(
                onClick = { onRefreshDirectory(true) },
                enabled = !isLoadingDirectory,
                modifier = Modifier.testTag("firebase_dir_refresh")
            ) {
                if (isLoadingDirectory) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                }
                Spacer(Modifier.width(6.dp))
                Text(if (directory.isEmpty()) "Rehberi Yükle" else "Yenile (${directory.size})")
            }
        }

        if (selectedPanel != null) {
            val activeHosts = selectedHostsOverride?.takeIf { it.isNotEmpty() } ?: selectedPanel.hosts
            Card(
                colors = CardDefaults.cardColors(containerColor = palette.primarySoft),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, palette.primary)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            selectedPanel.panelName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = palette.textPrimary
                        )
                        Text(
                            buildString {
                                append(if (selectedPanel.code.isNotBlank()) "Kod: ${selectedPanel.code}" else "MasterIPTV (Kodsuz)")
                                append(" • ${activeHosts.size}/${selectedPanel.hosts.size} DNS seçili")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.textSecondary
                        )
                    }
                    OutlinedButton(
                        onClick = { dnsPickerPanel = selectedPanel },
                        modifier = Modifier.testTag("open_dns_picker_btn")
                    ) {
                        Icon(Icons.Default.Dns, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("DNS / Ölç")
                    }
                }
            }
        }

        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            label = { Text("Panel adı, sunucu kodu veya DNS ara") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("firebase_dir_search")
        )

        Text(
            "Toplam ${directory.size} panel • eşleşen ${matched.size} • gösterilen ${shown.size}",
            style = MaterialTheme.typography.labelSmall,
            color = palette.textSecondary
        )

        if (matched.isEmpty() && !isLoadingDirectory) {
            Text(
                if (directory.isEmpty()) "Rehberi görmek için 'Rehberi Yükle'ye dokunun."
                else "Aramanıza uyan panel bulunamadı. Farklı bir ad, kod veya DNS deneyin.",
                style = MaterialTheme.typography.bodySmall,
                color = palette.textSecondary
            )
        } else if (shown.isNotEmpty()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = palette.background),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, palette.border)
            ) {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 240.dp)
                ) {
                    items(shown, key = { it.directoryKey }) { panel ->
                        val isChosen = selectedPanel?.directoryKey == panel.directoryKey
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .tvFocusSurface(
                                    selected = isChosen,
                                    baseBackground = if (isChosen) palette.primarySoft else palette.background,
                                    onClick = { onSelectPanel(panel, null) }
                                )
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                                .testTag("firebase_panel_${panel.directoryKey}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    panel.panelName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    (if (panel.codes.isNotEmpty()) "Kod: ${panel.codes.joinToString(", ")}" else "MasterIPTV") +
                                        " • ${panel.hosts.size} DNS",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            OutlinedButton(onClick = { dnsPickerPanel = panel }) {
                                Text("DNS")
                            }
                        }
                        HorizontalDivider(color = palette.border)
                    }
                }
            }
            if (matched.size > shown.size) {
                OutlinedButton(
                    onClick = { visibleCount += 200 },
                    modifier = Modifier.fillMaxWidth().testTag("firebase_dir_show_more")
                ) {
                    Text("Daha fazla göster (${matched.size - shown.size} panel daha)")
                }
            }
        }
    }

    dnsPickerPanel?.let { target ->
        PanelDnsPickerDialog(
            panel = target,
            initialSelected = if (selectedPanel?.directoryKey == target.directoryKey) selectedHostsOverride else null,
            onDismiss = { dnsPickerPanel = null },
            onApply = { chosenHosts ->
                onSelectPanel(target, chosenHosts)
                dnsPickerPanel = null
            }
        )
    }
}

/**
 * Credential-free HTTP HEAD reachability & latency measurement modal for a single Firebase panel.
 */
@Composable
fun PanelDnsPickerDialog(
    panel: DirectoryPanel,
    initialSelected: List<String>?,
    onDismiss: () -> Unit,
    onApply: (List<String>) -> Unit
) {
    val palette = LocalKizilkanPalette.current
    val scope = rememberCoroutineScope()
    var selectedHosts by remember(panel, initialSelected) {
        mutableStateOf((initialSelected?.takeIf { it.isNotEmpty() } ?: panel.hosts).toSet())
    }
    var healthMap by remember(panel) { mutableStateOf<Map<String, DnsReachabilityResult>>(emptyMap()) }
    var isTesting by remember { mutableStateOf(false) }

    val sortedHosts = remember(panel.hosts, healthMap) {
        panel.hosts.sortedWith(
            compareBy<String>(
                { h ->
                    val r = healthMap[h]
                    when {
                        r == null -> 3
                        r.guarded -> 1
                        r.httpStatus != null && r.httpStatus in 200..399 -> 0
                        r.httpStatus != null && r.httpStatus in 400..499 -> 1
                        else -> 2
                    }
                },
                { h -> healthMap[h]?.latencyMs ?: Long.MAX_VALUE }
            )
        )
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = palette.surface,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, palette.border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "${panel.panelName} • DNS Seçimi",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = palette.textPrimary
                )
                Text(
                    "Kimlik bilgisi gönderilmeden yalnızca HTTP yanıt süresi ölçülür. Analiz yalnız seçili DNS adreslerinde yapılır.",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textSecondary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            if (!isTesting) {
                                isTesting = true
                                scope.launch {
                                    runCatching {
                                        FirebaseDnsClient.measureDnsReachability(panel.hosts) { res ->
                                            healthMap = healthMap + (res.host to res)
                                        }
                                    }
                                    isTesting = false
                                }
                            }
                        },
                        enabled = !isTesting,
                        colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                        modifier = Modifier.weight(1f).testTag("dns_picker_measure_btn")
                    ) {
                        Text(if (isTesting) "Ölçülüyor…" else "Yanıt Süresini Ölç")
                    }
                    OutlinedButton(onClick = { selectedHosts = panel.hosts.toSet() }) { Text("Tümü") }
                    OutlinedButton(onClick = { selectedHosts = emptySet() }) { Text("Temizle") }
                }

                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp)) {
                    items(sortedHosts, key = { it }) { host ->
                        val checked = selectedHosts.contains(host)
                        val info = healthMap[host]
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .tvFocusSurface(
                                    selected = checked,
                                    baseBackground = palette.background,
                                    onClick = {
                                        selectedHosts = if (checked) selectedHosts - host else selectedHosts + host
                                    }
                                )
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = {
                                    selectedHosts = if (it) selectedHosts + host else selectedHosts - host
                                }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(host, style = MaterialTheme.typography.bodySmall, color = palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val statusText = when {
                                    info == null -> "Henüz ölçülmedi"
                                    info.latencyMs != null -> "${info.latencyMs} ms • ${info.note}"
                                    else -> info.note
                                }
                                val statusColor = when {
                                    info == null -> palette.textSecondary
                                    info.guarded -> palette.warning
                                    info.httpStatus != null && info.httpStatus in 200..399 -> Color(0xFF4CAF50)
                                    else -> palette.danger
                                }
                                Text(statusText, style = MaterialTheme.typography.labelSmall, color = statusColor)
                            }
                        }
                        HorizontalDivider(color = palette.border)
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("Kapat") }
                    Button(
                        onClick = { onApply(sortedHosts.filter { selectedHosts.contains(it) }) },
                        enabled = selectedHosts.isNotEmpty(),
                        colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                        modifier = Modifier.weight(1.4f).testTag("dns_picker_apply_btn")
                    ) {
                        Text("${selectedHosts.size} DNS ile Devam Et")
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScanSpeedSelectorRow(
    selected: ScanSpeedProfile,
    onSelect: (ScanSpeedProfile) -> Unit
) {
    val palette = LocalKizilkanPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Tarama Hızı Profili", style = MaterialTheme.typography.labelMedium, color = palette.textSecondary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            ScanSpeedProfile.entries.forEach { prof ->
                FilterChip(
                    selected = selected == prof,
                    onClick = { onSelect(prof) },
                    label = { Text(prof.label) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = palette.primary,
                        selectedLabelColor = Color.White
                    ),
                    modifier = Modifier.testTag("speed_chip_${prof.key}")
                )
            }
        }
        Text(
            "${selected.label}: ${selected.hint} (${selected.concurrency} paralel, ${selected.timeoutMs / 1000} sn zaman aşımı)",
            style = MaterialTheme.typography.labelSmall,
            color = palette.textSecondary
        )
    }
}

@Composable
fun DiscoveryProgressCard(
    progress: DiscoveryProgress,
    onTogglePause: () -> Unit,
    onCancel: () -> Unit
) {
    val palette = LocalKizilkanPalette.current
    val fraction = if (progress.total > 0) (progress.tested.toFloat() / progress.total.toFloat()).coerceIn(0f, 1f) else 0f
    Card(
        colors = CardDefaults.cardColors(containerColor = palette.surfaceElevated),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, palette.primary)
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (progress.isPaused) "Tarama Duraklatıldı" else "Firebase DNS Doğrulaması Sürüyor…",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = palette.textPrimary
                )
                Text(
                    "${progress.tested}/${progress.total} DNS • ${progress.found} bulundu",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.primary
                )
            }
            LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
            if (progress.currentLabel.isNotBlank()) {
                Text(
                    "Panel (${progress.panelTested}/${progress.panelTotal}): ${progress.currentLabel}",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onTogglePause, modifier = Modifier.weight(1f).testTag("discovery_pause_btn")) {
                    Icon(if (progress.isPaused) Icons.Default.PlayArrow else Icons.Default.Pause, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (progress.isPaused) "Devam Et" else "Duraklat")
                }
                OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f).testTag("discovery_cancel_btn")) {
                    Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Durdur")
                }
            }
        }
    }
}

@Composable
fun FirebasePrivacyBanner(text: String) {
    val palette = LocalKizilkanPalette.current
    Card(
        colors = CardDefaults.cardColors(containerColor = palette.primarySoft),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.5f))
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(Icons.Default.Security, contentDescription = null, tint = palette.primary, modifier = Modifier.size(18.dp))
            Text(text, style = MaterialTheme.typography.labelSmall, color = palette.textPrimary)
        }
    }
}

@Composable
fun XtreamDiscoveryMatchList(
    matches: List<XtreamDiscoveryMatch>,
    isImporting: Boolean,
    onAddMatch: (XtreamDiscoveryMatch) -> Unit
) {
    val palette = LocalKizilkanPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "Doğrulanan Xtream Eşleşmeleri (${matches.size})",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = palette.primary
        )
        matches.forEach { m ->
            Card(
                colors = CardDefaults.cardColors(containerColor = palette.background),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, palette.primary)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            m.panelName + if (m.code.isNotBlank()) " • Kod ${m.code}" else "",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = palette.textPrimary
                        )
                        Text(m.server, style = MaterialTheme.typography.labelSmall, color = palette.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "Durum: ${m.status} • Bağlantı: ${m.activeConnections}/${m.maxConnections}" +
                                if (m.expDate.isNotBlank()) " • Bitiş: ${m.expDate}" else "",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.textSecondary
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = { onAddMatch(m) },
                        enabled = !isImporting,
                        colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                        modifier = Modifier.testTag("confirm_xtream_match_btn")
                    ) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Ekle")
                    }
                }
            }
        }
    }
}

@Composable
fun StbDiscoveryMatchList(
    matches: List<StbDiscoveryMatch>,
    isImporting: Boolean,
    onAddMatch: (StbDiscoveryMatch) -> Unit
) {
    val palette = LocalKizilkanPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "Doğrulanan Tekli STB (MAG) Eşleşmeleri (${matches.size})",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = palette.primary
        )
        matches.forEach { m ->
            Card(
                colors = CardDefaults.cardColors(containerColor = palette.background),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, palette.primary)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            m.panelName + if (m.code.isNotBlank()) " • Kod ${m.code}" else "",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = palette.textPrimary
                        )
                        Text(m.portalBase, style = MaterialTheme.typography.labelSmall, color = palette.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "MAC: ${m.mac} • ${m.profile}" +
                                if (m.expDate.isNotBlank()) " • Bitiş: ${m.expDate}" else "",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.textSecondary
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = { onAddMatch(m) },
                        enabled = !isImporting,
                        colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                        modifier = Modifier.testTag("confirm_stb_match_btn")
                    ) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Ekle")
                    }
                }
            }
        }
    }
}

@Composable
fun AdvancedFirebaseSourceField(
    codeSourceUrl: String,
    onUpdateCodeSource: (String) -> Unit
) {
    val palette = LocalKizilkanPalette.current
    var expanded by remember { mutableStateOf(false) }
    var draft by remember(codeSourceUrl) { mutableStateOf(codeSourceUrl) }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedButton(
            onClick = { expanded = !expanded },
            modifier = Modifier.testTag("toggle_firebase_source_btn")
        ) {
            Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(if (expanded) "Kod Kaynağını Gizle" else "Firebase Kod Kaynağı (Gelişmiş)")
        }
        if (expanded) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                label = { Text("Birincil Firebase RTDB URL (Varsayılan: Splayer)") },
                placeholder = { Text(FirebaseDnsDirectory.DEFAULT_CODE_SOURCE) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("input_firebase_source_url")
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { onUpdateCodeSource(draft.trim().ifBlank { FirebaseDnsDirectory.DEFAULT_CODE_SOURCE }) },
                    colors = ButtonDefaults.buttonColors(containerColor = palette.primary)
                ) {
                    Text("Kaynağı Uygula")
                }
                OutlinedButton(
                    onClick = {
                        draft = FirebaseDnsDirectory.DEFAULT_CODE_SOURCE
                        onUpdateCodeSource(FirebaseDnsDirectory.DEFAULT_CODE_SOURCE)
                    }
                ) {
                    Text("Varsayılana Dön")
                }
            }
            Text(
                "MasterIPTV rehberi otomatik olarak paralel birleştirilir. Boş bırakırsanız varsayılan Splayer kaynağı kullanılır.",
                style = MaterialTheme.typography.labelSmall,
                color = palette.textSecondary
            )
        }
    }
}
