package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.iptv.BulkServerSourceMode
import com.example.data.iptv.DirectoryPanel
import com.example.data.iptv.DirectoryScope
import com.example.data.iptv.DirectoryStatsSummary
import com.example.data.iptv.FirebaseDnsDirectory
import com.example.data.scan.MacRangeGenerator
import com.example.ui.theme.LocalKizilkanPalette
import java.util.Locale

data class BulkTargetResolution(
    val hosts: List<String>,
    val serverCode: String,
    val matchedPanelNames: List<String> = emptyList()
)

/**
 * Pure resolution helper mapping any of the 4 Bulk Server Selection Modes
 * (CODE / DIRECTORY / UNKNOWN / MANUAL) to concrete DNS/Portal hosts + optional live server code.
 */
object BulkServerTargetResolver {
    fun resolveCodePanels(directory: List<DirectoryPanel>, rawCodeInput: String): List<DirectoryPanel> {
        val codes = rawCodeInput
            .split(',', ';', '\n', ' ')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        if (codes.isEmpty() || directory.isEmpty()) return emptyList()
        val keys = codes.map { FirebaseDnsDirectory.panelNameKey(it) }.toSet()
        return directory.filter { p ->
            p.codes.any { FirebaseDnsDirectory.panelNameKey(it) in keys } ||
                FirebaseDnsDirectory.panelNameKey(p.code) in keys ||
                FirebaseDnsDirectory.panelNameKey(p.panelName) in keys
        }
    }

    fun resolveTargets(
        mode: BulkServerSourceMode,
        serverCode: String,
        manualHostsText: String,
        directory: List<DirectoryPanel>,
        scope: DirectoryScope,
        selectedPanels: List<DirectoryPanel>,
        selectedHostsOverride: List<String>?
    ): BulkTargetResolution {
        return when (mode) {
            BulkServerSourceMode.CODE -> {
                val matched = resolveCodePanels(directory, serverCode)
                val hosts = matched.flatMap { it.hosts }.distinctBy { it.lowercase(Locale.US) }
                BulkTargetResolution(
                    hosts = hosts,
                    serverCode = serverCode.trim(),
                    matchedPanelNames = matched.map { it.effectiveTitle() }
                )
            }
            BulkServerSourceMode.DIRECTORY -> {
                val hosts = if (selectedPanels.size == 1 && !selectedHostsOverride.isNullOrEmpty()) {
                    selectedHostsOverride
                } else {
                    selectedPanels.flatMap { it.hosts }
                }.distinctBy { it.lowercase(Locale.US) }
                BulkTargetResolution(
                    hosts = hosts,
                    serverCode = "",
                    matchedPanelNames = selectedPanels.map { it.effectiveTitle() }
                )
            }
            BulkServerSourceMode.UNKNOWN -> {
                val effectivePanels = if (selectedPanels.isNotEmpty()) {
                    selectedPanels
                } else {
                    FirebaseDnsDirectory.filterDirectory(directory, scope, "")
                }
                val hosts = if (selectedPanels.size == 1 && !selectedHostsOverride.isNullOrEmpty()) {
                    selectedHostsOverride
                } else {
                    effectivePanels.flatMap { it.hosts }
                }.distinctBy { it.lowercase(Locale.US) }
                BulkTargetResolution(
                    hosts = hosts,
                    serverCode = "",
                    matchedPanelNames = effectivePanels.map { it.effectiveTitle() }
                )
            }
            BulkServerSourceMode.MANUAL -> {
                val hosts = MacRangeGenerator.extractPortalUrls(manualHostsText)
                BulkTargetResolution(
                    hosts = hosts,
                    serverCode = "",
                    matchedPanelNames = emptyList()
                )
            }
        }
    }
}

/**
 * Unified 4-mode server / DNS / portal target selector shared by BOTH Bulk Xtream and Bulk MAG:
 * 1. Sunucu Kodum Var (CODE) — Firebase panel code(s) with instant directory preview + live lookup
 * 2. Paneli Biliyorum (DIRECTORY) — Full searchable Firebase panel directory + DNS latency picker + Select All
 * 3. Paneli Bilmiyorum (UNKNOWN) — Full Firebase panel list with checkboxes + "Hepsini / Tümünü Seç"
 * 4. Manuel DNS:Port (MANUAL) — Direct http://dns:port or dns:port multi-line input
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BulkServerTargetSelector(
    tagPrefix: String,
    mode: BulkServerSourceMode,
    onModeChange: (BulkServerSourceMode) -> Unit,
    serverCode: String,
    onServerCodeChange: (String) -> Unit,
    manualHostsText: String,
    onManualHostsChange: (String) -> Unit,
    manualInputLabel: String,
    manualInputTestTag: String,
    directory: List<DirectoryPanel>,
    directoryStats: DirectoryStatsSummary?,
    isLoadingDirectory: Boolean,
    scope: DirectoryScope,
    onScopeChange: (DirectoryScope) -> Unit,
    selectedPanels: List<DirectoryPanel>,
    selectedHostsOverride: List<String>?,
    onSelectPanels: (List<DirectoryPanel>, List<String>?) -> Unit,
    onLoadDirectory: (Boolean) -> Unit
) {
    val palette = LocalKizilkanPalette.current

    LaunchedEffect(mode) {
        if (mode != BulkServerSourceMode.MANUAL && directory.isEmpty()) {
            onLoadDirectory(false)
        }
    }

    val codeMatches = remember(directory, serverCode) {
        if (mode == BulkServerSourceMode.CODE) {
            BulkServerTargetResolver.resolveCodePanels(directory, serverCode)
        } else emptyList()
    }
    val parsedManualHosts = remember(manualHostsText, mode) {
        if (mode == BulkServerSourceMode.MANUAL) {
            MacRangeGenerator.extractPortalUrls(manualHostsText)
        } else emptyList()
    }

    Surface(
        color = palette.surfaceElevated,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, palette.border),
        modifier = Modifier.fillMaxWidth().testTag("${tagPrefix}_server_selector")
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(Icons.Default.Dns, contentDescription = null, tint = palette.primary, modifier = Modifier.size(18.dp))
                Text(
                    "Sunucu / Panel Hedef Seçimi",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = palette.textPrimary
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                BulkServerSourceMode.entries.forEach { m ->
                    FilterChip(
                        selected = mode == m,
                        onClick = { onModeChange(m) },
                        label = { Text(m.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = palette.primary,
                            selectedLabelColor = Color.White
                        ),
                        modifier = Modifier.testTag("${tagPrefix}_source_${m.key}")
                    )
                }
            }

            when (mode) {
                BulkServerSourceMode.CODE -> {
                    OutlinedTextField(
                        value = serverCode,
                        onValueChange = onServerCodeChange,
                        label = { Text("Sunucu / Panel Kodu (örn: 0001 veya 0001, 0042)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("${tagPrefix}_code_input")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val codeStatusText = when {
                            serverCode.isBlank() -> "Firebase panel kodunu girin (birden fazla kod için virgül kullanın)."
                            codeMatches.isNotEmpty() -> {
                                val dnsTotal = codeMatches.flatMap { it.hosts }.distinctBy { it.lowercase(Locale.US) }.size
                                "Eşleşti: ${codeMatches.joinToString(", ") { it.effectiveTitle() }} ($dnsTotal DNS)"
                            }
                            directory.isEmpty() -> "Kod tarama başlarken Firebase'den canlı olarak çözülecektir."
                            else -> "Yerel rehberde bulunamadı; tarama başlarken Firebase'den canlı çözülür."
                        }
                        Text(
                            text = codeStatusText,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (codeMatches.isNotEmpty()) palette.success else palette.textSecondary,
                            fontWeight = if (codeMatches.isNotEmpty()) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        OutlinedButton(
                            onClick = { onLoadDirectory(true) },
                            enabled = !isLoadingDirectory,
                            modifier = Modifier.testTag("${tagPrefix}_code_refresh_dir_btn")
                        ) {
                            if (isLoadingDirectory) {
                                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(14.dp))
                            }
                            Spacer(Modifier.width(4.dp))
                            Text(if (directory.isEmpty()) "Yükle" else "${directory.size}")
                        }
                    }
                }
                BulkServerSourceMode.DIRECTORY -> {
                    FirebasePanelDirectoryBox(
                        directory = directory,
                        directoryStats = directoryStats,
                        isLoadingDirectory = isLoadingDirectory,
                        scope = scope,
                        selectedPanels = selectedPanels,
                        selectedHostsOverride = selectedHostsOverride,
                        onScopeChange = onScopeChange,
                        onRefreshDirectory = onLoadDirectory,
                        onSelectPanels = onSelectPanels
                    )
                }
                BulkServerSourceMode.UNKNOWN -> {
                    Text(
                        "Paneli bilmiyorsanız aşağıdaki tüm panel isimlerinden istediğiniz kadarını seçebilir veya 'Hepsini / Tümünü Seç' ile tüm panel/DNS adreslerini işaretleyip tarayabilirsiniz.",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.textSecondary
                    )
                    FirebasePanelDirectoryBox(
                        directory = directory,
                        directoryStats = directoryStats,
                        isLoadingDirectory = isLoadingDirectory,
                        scope = scope,
                        selectedPanels = selectedPanels,
                        selectedHostsOverride = selectedHostsOverride,
                        onScopeChange = onScopeChange,
                        onRefreshDirectory = onLoadDirectory,
                        onSelectPanels = onSelectPanels
                    )
                }
                BulkServerSourceMode.MANUAL -> {
                    OutlinedTextField(
                        value = manualHostsText,
                        onValueChange = onManualHostsChange,
                        label = { Text(manualInputLabel) },
                        placeholder = { Text("http://panel.example.com:8080\npanel2.example.com:8080") },
                        minLines = 2,
                        maxLines = 5,
                        modifier = Modifier.fillMaxWidth().testTag(manualInputTestTag)
                    )
                    Text(
                        text = if (parsedManualHosts.isNotEmpty()) {
                            "${parsedManualHosts.size} geçerli manuel DNS:Port adresi hazır."
                        } else {
                            "http://dns:port veya dns.com:8080 biçiminde her satıra bir adres girin."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (parsedManualHosts.isNotEmpty()) palette.success else palette.textSecondary,
                        fontWeight = if (parsedManualHosts.isNotEmpty()) FontWeight.SemiBold else FontWeight.Normal
                    )
                }
            }
        }
    }
}
