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
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Stop
import android.content.Intent
import androidx.core.graphics.toColorInt
import androidx.core.net.toUri
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Tv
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.unit.sp
import com.example.data.iptv.DirectoryPanel
import com.example.data.iptv.DirectoryScope
import com.example.data.iptv.DirectoryStatsSummary
import com.example.data.iptv.DiscoveryProgress
import com.example.data.iptv.DnsReachabilityResult
import com.example.data.iptv.FirebaseDnsClient
import com.example.data.iptv.FirebaseDnsDirectory
import com.example.data.iptv.PlaylistExpiry
import com.example.data.iptv.ScanSpeedProfile
import com.example.data.iptv.SingleDiscoveryMode
import com.example.data.iptv.StbAddMode
import com.example.data.iptv.StbDiscoveryMatch
import com.example.data.iptv.XtreamDiscoveryMatch
import com.example.ui.theme.LocalKizilkanPalette
import com.example.ui.tv.tvFocusSurface
import java.text.NumberFormat
import java.util.Locale
import kotlinx.coroutines.launch

/**
 * Shared Firebase RTDB Panel Directory Picker (Splayer + MasterIPTV) with:
 * - Transparent directory statistics (merged overlap, skipped hostless, custom UA, expired counts)
 * - Source scope chips + "Süresi dolanları gizle" & "Özel UA" filters
 * - Multi-panel selection with Checkbox + "Eşleşen Tümünü Seç" / "Seçimi Temizle"
 * - Per-panel rich metadata modal (User-Agent, Expire, Links, DefaultPlayer, Offers, Notifications)
 * - Credential-free DNS reachability & latency picker modal
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FirebasePanelDirectoryBox(
    directory: List<DirectoryPanel>,
    directoryStats: DirectoryStatsSummary? = null,
    isLoadingDirectory: Boolean,
    scope: DirectoryScope,
    selectedPanels: List<DirectoryPanel>,
    selectedHostsOverride: List<String>?,
    onScopeChange: (DirectoryScope) -> Unit,
    onRefreshDirectory: (Boolean) -> Unit,
    onSelectPanels: (List<DirectoryPanel>, List<String>?) -> Unit
) {
    val palette = LocalKizilkanPalette.current
    var search by remember { mutableStateOf("") }
    var hideExpired by remember { mutableStateOf(false) }
    var onlyWithUa by remember { mutableStateOf(false) }
    var visibleCount by remember(scope, search, hideExpired, onlyWithUa) { mutableIntStateOf(60) }
    var dnsPickerPanel by remember { mutableStateOf<DirectoryPanel?>(null) }
    var detailPanel by remember { mutableStateOf<DirectoryPanel?>(null) }

    val matched = remember(directory, scope, search, hideExpired, onlyWithUa) {
        FirebaseDnsDirectory.filterDirectory(
            items = directory,
            scope = scope,
            query = search,
            hideExpired = hideExpired,
            onlyWithUserAgent = onlyWithUa
        )
    }
    val shown = remember(matched, visibleCount) { matched.take(visibleCount) }
    val selectedKeySet = remember(selectedPanels) { selectedPanels.map { it.directoryKey }.toSet() }
    val matchedTotalDns = remember(matched) { matched.sumOf { it.hosts.size } }
    val selectedTotalDns = remember(selectedPanels, selectedHostsOverride) {
        if (selectedPanels.size == 1 && !selectedHostsOverride.isNullOrEmpty()) {
            selectedHostsOverride.size
        } else {
            selectedPanels.flatMap { it.hosts }.distinctBy { it.lowercase(Locale.US) }.size
        }
    }
    val trFmt = remember { NumberFormat.getIntegerInstance(Locale.forLanguageTag("tr-TR")) }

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
            FilterChip(
                selected = hideExpired,
                onClick = { hideExpired = !hideExpired },
                label = { Text("Süresi dolanları gizle") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = palette.warning,
                    selectedLabelColor = Color(0xFF111111)
                ),
                modifier = Modifier.testTag("firebase_hide_expired_chip")
            )
            FilterChip(
                selected = onlyWithUa,
                onClick = { onlyWithUa = !onlyWithUa },
                label = { Text("Özel UA") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = palette.primary,
                    selectedLabelColor = Color.White
                ),
                modifier = Modifier.testTag("firebase_only_ua_chip")
            )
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

        if (directory.isNotEmpty()) {
            val expiredCount = directoryStats?.expiredPanelCount ?: directory.count { it.isExpired }
            val uaCount = directoryStats?.customUaCount ?: directory.count { it.userAgent.isNotBlank() }
            val totalDns = directoryStats?.totalUniqueHostsCount ?: directory.sumOf { it.hosts.size }
            Surface(
                color = palette.surfaceElevated,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, palette.border),
                modifier = Modifier.fillMaxWidth().testTag("firebase_dir_stats_banner")
            ) {
                Text(
                    text = buildString {
                        if (directoryStats != null && directoryStats.activeSourceCount > 0) {
                            append("${directoryStats.activeSourceCount} kaynak • ")
                        }
                        append("${trFmt.format(directory.size)} benzersiz panel • ${trFmt.format(totalDns)} DNS")
                        if (directoryStats != null) {
                            if (directoryStats.mergedOverlapCount > 0) {
                                append(" • ${directoryStats.mergedOverlapCount} ortak birleştirildi")
                            }
                            if (directoryStats.skippedNoHostsCount > 0) {
                                append(" • ${directoryStats.skippedNoHostsCount} DNS'siz atlandı")
                            }
                        }
                        append(" • $uaCount özel UA • $expiredCount süresi dolmuş")
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textSecondary,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                )
            }
        }

        if (selectedPanels.isNotEmpty()) {
            val singlePanel = selectedPanels.singleOrNull()
            val selectedUaCount = selectedPanels.count { it.userAgent.isNotBlank() }
            val accentBorder = singlePanel?.themeColor?.let { parseHexColorOrNull(it) } ?: palette.primary
            Card(
                colors = CardDefaults.cardColors(containerColor = palette.primarySoft),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.5.dp, accentBorder)
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        if (singlePanel != null && singlePanel.logoUrl.isNotBlank()) {
                            AsyncImage(
                                model = singlePanel.logoUrl,
                                contentDescription = "${singlePanel.effectiveTitle()} logosu",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .padding(end = 4.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = if (singlePanel != null) singlePanel.effectiveTitle()
                                else "${selectedPanels.size} Panel Seçili (Toplu Tarama)",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = palette.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                buildString {
                                    if (singlePanel != null) {
                                        append(if (singlePanel.code.isNotBlank()) "Kod: ${singlePanel.code}" else "MasterIPTV (Kodsuz)")
                                        append(" • $selectedTotalDns/${singlePanel.hosts.size} DNS seçili")
                                        if (singlePanel.userAgent.isNotBlank()) append(" • Özel UA")
                                    } else {
                                        append("${trFmt.format(selectedTotalDns)} benzersiz DNS taranacak")
                                        if (selectedUaCount > 0) append(" • $selectedUaCount panel özel UA ile")
                                    }
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.textSecondary
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        if (singlePanel != null) {
                            OutlinedButton(
                                onClick = { dnsPickerPanel = singlePanel },
                                modifier = Modifier.testTag("open_dns_picker_btn")
                            ) {
                                Icon(Icons.Default.Dns, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("DNS / Ölç")
                            }
                        } else {
                            OutlinedButton(
                                onClick = { onSelectPanels(emptyList(), null) },
                                modifier = Modifier.testTag("firebase_selected_clear_btn")
                            ) {
                                Text("Temizle")
                            }
                        }
                    }
                    // F5: Prominent red warning banner on selected closed or expired panel without blocking add
                    if (singlePanel != null && (singlePanel.isClosed || singlePanel.isExpired)) {
                        val reason = when {
                            singlePanel.isClosed && singlePanel.isExpired -> "Bu panel kapalı (isClosed) ve süresi dolmuş görünüyor."
                            singlePanel.isClosed -> "Bu panel rehberde kapalı (isClosed) olarak işaretli."
                            else -> "Bu panelin süresi dolmuş görünüyor (${singlePanel.expireRaw})."
                        }
                        Surface(
                            color = palette.danger.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, palette.danger.copy(alpha = 0.7f)),
                            modifier = Modifier.fillMaxWidth().testTag("firebase_panel_warning_banner")
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Default.Warning, contentDescription = null, tint = palette.danger, modifier = Modifier.size(18.dp))
                                Text(
                                    "$reason Yine de eklemeyi veya doğrulamayı deneyebilirsiniz.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.danger,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }
        }

        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            label = { Text("Panel adı, sunucu kodu, DNS veya User-Agent ara") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("firebase_dir_search")
        )

        if (matched.isNotEmpty()) {
            val allMatchedSelected = matched.all { it.directoryKey in selectedKeySet }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (allMatchedSelected) {
                    Button(
                        onClick = { onSelectPanels(matched, null) },
                        colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                        modifier = Modifier.testTag("firebase_select_all_panels_btn")
                    ) {
                        Icon(Icons.Default.DoneAll, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Hepsi Seçili / Tümünü Seç (${matched.size} panel • ${trFmt.format(matchedTotalDns)} DNS)")
                    }
                } else {
                    OutlinedButton(
                        onClick = { onSelectPanels(matched, null) },
                        modifier = Modifier.testTag("firebase_select_all_panels_btn")
                    ) {
                        Icon(Icons.Default.DoneAll, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Hepsini / Tümünü Seç (${matched.size} panel • ${trFmt.format(matchedTotalDns)} DNS)")
                    }
                }
                if (selectedPanels.isNotEmpty()) {
                    OutlinedButton(
                        onClick = { onSelectPanels(emptyList(), null) },
                        modifier = Modifier.testTag("firebase_clear_selected_panels_btn")
                    ) {
                        Text("Seçimi Temizle (${selectedPanels.size})")
                    }
                }
            }
        }

        Text(
            "Toplam ${directory.size} panel • eşleşen ${matched.size} • gösterilen ${shown.size} • seçili ${selectedPanels.size}",
            style = MaterialTheme.typography.labelSmall,
            color = palette.textSecondary
        )

        if (matched.isEmpty() && !isLoadingDirectory) {
            Text(
                if (directory.isEmpty()) "Rehberi görmek için 'Rehberi Yükle'ye dokunun."
                else "Aramanıza veya filtrenize uyan panel bulunamadı.",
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
                    modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp)
                ) {
                    items(shown, key = { it.directoryKey }) { panel ->
                        val isChosen = panel.directoryKey in selectedKeySet
                        val togglePanel = {
                            val next = if (isChosen) {
                                selectedPanels.filterNot { it.directoryKey == panel.directoryKey }
                            } else {
                                selectedPanels + panel
                            }
                            onSelectPanels(next, null)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .tvFocusSurface(
                                    selected = isChosen,
                                    scaleOnFocus = 1.0f,
                                    baseBackground = if (isChosen) palette.primarySoft else palette.background,
                                    onClick = togglePanel
                                )
                                .padding(horizontal = 8.dp, vertical = 8.dp)
                                .testTag("firebase_panel_${panel.directoryKey}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Checkbox(
                                checked = isChosen,
                                onCheckedChange = { togglePanel() }
                            )
                            if (panel.logoUrl.isNotBlank()) {
                                AsyncImage(
                                    model = panel.logoUrl,
                                    contentDescription = "${panel.effectiveTitle()} logosu",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                )
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    panel.effectiveTitle(),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    buildString {
                                        append(
                                            if (panel.codes.isNotEmpty()) "Kod: ${panel.codes.joinToString(", ")}"
                                            else "MasterIPTV"
                                        )
                                        append(" • ${panel.hosts.size} DNS")
                                        if (panel.expireRaw.isNotBlank()) {
                                            append(" • ")
                                            if (panel.isUnlimitedExpire) {
                                                append("Sınırsız")
                                            } else {
                                                append(panel.expireRaw)
                                                val rem = PlaylistExpiry.remainingDaysLabel(panel.expireRaw)
                                                if (rem.isNotBlank()) append(" ($rem)")
                                            }
                                        }
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    if (panel.isExpired) {
                                        PanelStatusTag("Süresi Doldu", palette.danger)
                                    } else if (panel.isUnlimitedExpire) {
                                        PanelStatusTag("Sınırsız", palette.success)
                                    }
                                    if (panel.userAgent.isNotBlank()) {
                                        PanelStatusTag("Özel UA", palette.primary)
                                    }
                                    if (panel.isClosed) {
                                        PanelStatusTag("Kapalı", palette.warning)
                                    }
                                    if (panel.defaultAndroidPlayer.isNotBlank()) {
                                        PanelStatusTag(panel.defaultAndroidPlayer.uppercase(Locale.US), palette.textSecondary)
                                    }
                                    if (panel.links.isNotEmpty()) {
                                        PanelStatusTag("${panel.links.size} Bağlantı", palette.textSecondary)
                                    }
                                }
                            }
                            IconButton(
                                onClick = { detailPanel = panel },
                                modifier = Modifier.size(38.dp).testTag("firebase_panel_info_${panel.directoryKey}")
                            ) {
                                Icon(
                                    Icons.Default.Info,
                                    contentDescription = "Panel Detayı",
                                    tint = palette.textSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            OutlinedButton(
                                onClick = { dnsPickerPanel = panel },
                                modifier = Modifier.testTag("firebase_panel_dns_${panel.directoryKey}")
                            ) {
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
            initialSelected = if (selectedPanels.singleOrNull()?.directoryKey == target.directoryKey) selectedHostsOverride else null,
            onDismiss = { dnsPickerPanel = null },
            onApply = { chosenHosts ->
                onSelectPanels(listOf(target), chosenHosts)
                dnsPickerPanel = null
            }
        )
    }

    detailPanel?.let { target ->
        PanelInfoDetailDialog(
            panel = target,
            onDismiss = { detailPanel = null }
        )
    }
}

@Composable
private fun PanelStatusTag(text: String, color: Color) {
    Surface(
        color = color.copy(alpha = 0.16f),
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(0.8.dp, color.copy(alpha = 0.55f))
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun PanelInfoDetailDialog(
    panel: DirectoryPanel,
    onDismiss: () -> Unit
) {
    val palette = LocalKizilkanPalette.current
    val context = LocalContext.current
    val accentColor = parseHexColorOrNull(panel.themeColor) ?: palette.border
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = palette.surface,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.5.dp, accentColor),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (panel.logoUrl.isNotBlank()) {
                        AsyncImage(
                            model = panel.logoUrl,
                            contentDescription = "${panel.effectiveTitle()} logosu",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(8.dp))
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            panel.effectiveTitle(),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = palette.textPrimary
                        )
                        if (panel.displayName.isNotBlank() && panel.displayName != panel.panelName) {
                            Text("Firebase Anahtarı: ${panel.panelName}", style = MaterialTheme.typography.labelSmall, color = palette.textSecondary)
                        }
                    }
                }
                HorizontalDivider(color = palette.border)
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    item {
                        PanelMetaRow("Kaynaklar", panel.sources.map { it.source.label }.distinct().joinToString(" + ").ifBlank { "—" })
                    }
                    item {
                        PanelMetaRow("Sunucu Kodları", panel.codes.joinToString(", ").ifBlank { "Kodsuz" })
                    }
                    item {
                        PanelMetaRow("Toplam DNS", "${panel.hosts.size} adres" + (panel.hostsLimit?.let { " (Limit: $it)" } ?: ""))
                    }
                    item {
                        val rem = PlaylistExpiry.remainingDaysLabel(panel.expireRaw)
                        val expLabel = when {
                            panel.isUnlimitedExpire -> "Sınırsız"
                            panel.expireRaw.isBlank() -> "Belirtilmemiş"
                            panel.isExpired -> "${panel.expireRaw} (Süresi Doldu)"
                            rem.isNotBlank() -> "${panel.expireRaw} • $rem"
                            else -> "${panel.expireRaw} (Aktif)"
                        }
                        PanelMetaRow("Panel Süresi", expLabel, if (panel.isExpired) palette.danger else palette.textPrimary)
                    }
                    item {
                        PanelMetaRow("Durum", if (panel.isClosed) "Kapalı (isClosed)" else "Açık", if (panel.isClosed) palette.warning else palette.success)
                    }
                    if (panel.userAgent.isNotBlank()) {
                        item { PanelMetaRow("Özel User-Agent", panel.userAgent, palette.primary) }
                    }
                    if (panel.defaultAndroidPlayer.isNotBlank()) {
                        item { PanelMetaRow("Önerilen Oynatıcı", panel.defaultAndroidPlayer) }
                    }
                    if (panel.canSelectDns != null) {
                        item { PanelMetaRow("DNS Seçimi İzni", if (panel.canSelectDns) "Evet" else "Hayır") }
                    }
                    if (panel.allowDownload) {
                        item { PanelMetaRow("İndirme İzni", "Aktif") }
                    }
                    if (panel.downloadUrl.isNotBlank()) {
                        item { PanelMetaRow("İndirme Adresi", panel.downloadUrl) }
                    }
                    if (panel.announcement.isNotBlank()) {
                        item { PanelMetaRow("Duyuru / Mesaj", panel.announcement) }
                    }
                    if (panel.offersCount > 0 || panel.notificationsCount > 0) {
                        item { PanelMetaRow("Teklif / Bildirim", "${panel.offersCount} teklif • ${panel.notificationsCount} bildirim") }
                    }
                    if (panel.links.isNotEmpty()) {
                        item {
                            Text("Panel Bağlantıları", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = palette.primary)
                        }
                        items(panel.links.entries.toList()) { (label, url) ->
                            val safeOpenUrl = FirebaseDnsDirectory.sanitizeWebOrTgUrl(url)
                            Surface(
                                color = palette.surfaceElevated,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(Icons.Default.Link, contentDescription = null, tint = palette.primary, modifier = Modifier.size(16.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                                        Text(url, style = MaterialTheme.typography.labelSmall, color = palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    if (safeOpenUrl.isNotBlank()) {
                                        IconButton(
                                            onClick = {
                                                runCatching {
                                                    val intent = Intent(Intent.ACTION_VIEW, safeOpenUrl.toUri()).apply {
                                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                    }
                                                    context.startActivity(intent)
                                                }
                                            },
                                            modifier = Modifier.size(40.dp)
                                        ) {
                                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = "$label bağlantısını aç", tint = palette.primary, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                                            cm?.setPrimaryClip(android.content.ClipData.newPlainText(label, url))
                                        }
                                    ) { Text("Kopyala") }
                                }
                            }
                        }
                    }
                }
                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Kapat") }
            }
        }
    }
}

private fun parseHexColorOrNull(hex: String): Color? {
    val clean = FirebaseDnsDirectory.sanitizeHexColor(hex)
    if (clean.isBlank()) return null
    return runCatching { Color(clean.toColorInt()) }.getOrNull()
}

@Composable
private fun PanelMetaRow(label: String, value: String, valueColor: Color? = null) {
    val palette = LocalKizilkanPalette.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = palette.textSecondary, modifier = Modifier.width(120.dp))
        Text(value, style = MaterialTheme.typography.bodySmall, color = valueColor ?: palette.textPrimary, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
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
                                    info.httpStatus != null && info.httpStatus in 200..399 -> palette.success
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
        shape = RoundedCornerShape(10.dp),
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
                    "${progress.tested}/${progress.total} DNS",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textSecondary
                )
            }
            if (progress.found > 0) {
                Surface(
                    color = palette.success.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, palette.success.copy(alpha = 0.7f)),
                    modifier = Modifier.fillMaxWidth().testTag("discovery_found_banner")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = palette.success, modifier = Modifier.size(18.dp))
                        Text(
                            text = "${progress.found} HESAP BULUNDU",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 0.8.sp,
                            color = palette.success
                        )
                    }
                }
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
private fun DiscoveryFoundHeader(count: Int, subtitle: String) {
    val palette = LocalKizilkanPalette.current
    Surface(
        color = palette.success.copy(alpha = 0.14f),
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.5.dp, palette.success.copy(alpha = 0.8f)),
        modifier = Modifier.fillMaxWidth().testTag("discovery_matches_header")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.CheckCircle, contentDescription = null, tint = palette.success, modifier = Modifier.size(20.dp))
                Text(
                    text = "$count HESAP BULUNDU",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 0.8.sp,
                    color = palette.success
                )
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = palette.success
            )
        }
    }
}

@Composable
private fun DiscoveryAccountStatCell(
    label: String,
    value: String,
    valueColor: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier
) {
    val palette = LocalKizilkanPalette.current
    Surface(
        color = palette.background,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, palette.border),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(icon, contentDescription = null, tint = valueColor, modifier = Modifier.size(15.dp))
            Column {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = valueColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

private fun formatDiscoveryCount(value: Int?): String {
    if (value == null) return "…"
    return NumberFormat.getIntegerInstance(Locale.forLanguageTag("tr-TR")).format(value)
}

private fun formatDiscoveryExpiry(rawExp: String): Pair<String, Int?> {
    if (rawExp.isBlank() || PlaylistExpiry.isUnlimited(rawExp)) {
        return "Sınırsız" to null
    }
    val ms = PlaylistExpiry.parseMs(rawExp) ?: return rawExp to null
    val days = PlaylistExpiry.remainingDays(ms)
    val dateStr = PlaylistExpiry.formatDateTr(ms)
    val text = when {
        days < 0 -> "$dateStr (Doldu)"
        days == 0 -> "$dateStr (Bugün)"
        else -> "$dateStr ($days gün)"
    }
    return text to days
}

@Composable
fun XtreamDiscoveryMatchList(
    matches: List<XtreamDiscoveryMatch>,
    isImporting: Boolean,
    onAddMatch: (XtreamDiscoveryMatch) -> Unit
) {
    val palette = LocalKizilkanPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        DiscoveryFoundHeader(count = matches.size, subtitle = "XTREAM")
        matches.forEach { m ->
            val (expiryText, expiryDays) = remember(m.expDate) { formatDiscoveryExpiry(m.expDate) }
            val expiryColor = when {
                expiryDays == null -> palette.success
                expiryDays < 0 -> palette.danger
                expiryDays <= 7 -> palette.warning
                else -> palette.success
            }
            val isActiveStatus = m.status.equals("Active", ignoreCase = true)
            Card(
                colors = CardDefaults.cardColors(containerColor = palette.surface),
                shape = RoundedCornerShape(6.dp),
                border = BorderStroke(1.5.dp, palette.success.copy(alpha = 0.75f)),
                modifier = Modifier.fillMaxWidth().testTag("xtream_discovery_card")
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = m.panelName + if (m.code.isNotBlank()) " • Kod ${m.code}" else "",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Surface(
                                    color = (if (isActiveStatus) palette.success else palette.warning).copy(alpha = 0.16f),
                                    shape = RoundedCornerShape(4.dp)
                                ) {
                                    Text(
                                        text = if (isActiveStatus) "AKTİF" else m.status.uppercase(Locale.forLanguageTag("tr-TR")),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isActiveStatus) palette.success else palette.warning,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text(
                                text = m.server,
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = { onAddMatch(m) },
                            enabled = !isImporting,
                            colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier.testTag("confirm_xtream_match_btn")
                        ) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Ekle")
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        DiscoveryAccountStatCell(
                            label = "Bitiş Tarihi",
                            value = expiryText,
                            valueColor = expiryColor,
                            icon = Icons.Default.CalendarMonth,
                            modifier = Modifier.weight(1.35f)
                        )
                        DiscoveryAccountStatCell(
                            label = "Maks. Kullanıcı",
                            value = "${m.activeConnections}/${m.maxConnections} (Maks ${m.maxConnections})",
                            valueColor = palette.textPrimary,
                            icon = Icons.Default.Group,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        DiscoveryAccountStatCell(
                            label = "Kanal",
                            value = formatDiscoveryCount(m.liveCount),
                            valueColor = palette.textPrimary,
                            icon = Icons.Default.LiveTv,
                            modifier = Modifier.weight(1f)
                        )
                        DiscoveryAccountStatCell(
                            label = "Film",
                            value = formatDiscoveryCount(m.vodCount),
                            valueColor = palette.textPrimary,
                            icon = Icons.Default.Movie,
                            modifier = Modifier.weight(1f)
                        )
                        DiscoveryAccountStatCell(
                            label = "Dizi",
                            value = formatDiscoveryCount(m.seriesCount),
                            valueColor = palette.textPrimary,
                            icon = Icons.Default.Tv,
                            modifier = Modifier.weight(1f)
                        )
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
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        DiscoveryFoundHeader(count = matches.size, subtitle = "STB / MAG")
        matches.forEach { m ->
            val (expiryText, expiryDays) = remember(m.expDate) { formatDiscoveryExpiry(m.expDate) }
            val expiryColor = when {
                expiryDays == null -> palette.success
                expiryDays < 0 -> palette.danger
                expiryDays <= 7 -> palette.warning
                else -> palette.success
            }
            val isActiveStatus = m.status.equals("Active", ignoreCase = true)
            Card(
                colors = CardDefaults.cardColors(containerColor = palette.surface),
                shape = RoundedCornerShape(6.dp),
                border = BorderStroke(1.5.dp, palette.success.copy(alpha = 0.75f)),
                modifier = Modifier.fillMaxWidth().testTag("stb_discovery_card")
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = m.panelName + if (m.code.isNotBlank()) " • Kod ${m.code}" else "",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Surface(
                                    color = (if (isActiveStatus) palette.success else palette.warning).copy(alpha = 0.16f),
                                    shape = RoundedCornerShape(4.dp)
                                ) {
                                    Text(
                                        text = if (isActiveStatus) "AKTİF" else m.status.uppercase(Locale.forLanguageTag("tr-TR")),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isActiveStatus) palette.success else palette.warning,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text(
                                text = "${m.portalBase} • MAC: ${m.mac} (${m.profile})",
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = { onAddMatch(m) },
                            enabled = !isImporting,
                            colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier.testTag("confirm_stb_match_btn")
                        ) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Ekle")
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        DiscoveryAccountStatCell(
                            label = "Bitiş Tarihi",
                            value = expiryText,
                            valueColor = expiryColor,
                            icon = Icons.Default.CalendarMonth,
                            modifier = Modifier.weight(1.35f)
                        )
                        DiscoveryAccountStatCell(
                            label = "Maks. Kullanıcı",
                            value = "Maks ${m.maxConnections}",
                            valueColor = palette.textPrimary,
                            icon = Icons.Default.Group,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        DiscoveryAccountStatCell(
                            label = "Kanal",
                            value = formatDiscoveryCount(m.liveCount),
                            valueColor = palette.textPrimary,
                            icon = Icons.Default.LiveTv,
                            modifier = Modifier.weight(1f)
                        )
                        DiscoveryAccountStatCell(
                            label = "Film",
                            value = formatDiscoveryCount(m.vodCount),
                            valueColor = palette.textPrimary,
                            icon = Icons.Default.Movie,
                            modifier = Modifier.weight(1f)
                        )
                        DiscoveryAccountStatCell(
                            label = "Dizi",
                            value = formatDiscoveryCount(m.seriesCount),
                            valueColor = palette.textPrimary,
                            icon = Icons.Default.Tv,
                            modifier = Modifier.weight(1f)
                        )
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
