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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.iptv.DirectoryPanel
import com.example.data.iptv.DirectoryScope
import com.example.data.iptv.DirectoryStatsSummary
import com.example.data.iptv.DiscoveryProgress
import com.example.data.iptv.ScanSpeedProfile
import com.example.data.iptv.SingleDiscoveryMode
import com.example.data.iptv.StbAddMode
import com.example.data.iptv.StbDiscoveryMatch
import com.example.data.iptv.XtreamDiscoveryMatch
import com.example.ui.theme.LocalKizilkanPalette

/**
 * Single-Account Xtream entry via Firebase RTDB DNS Directory (Splayer + MasterIPTV):
 * - Kodum var (Panel code + user/pass)
 * - Paneli biliyorum (Searchable merged directory + multi-panel Select All + DNS latency picker + user/pass)
 * - Paneli bilmiyorum (Auto scan across chosen scope with multi-match user confirmation)
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FirebaseXtreamSingleForm(
    customName: String,
    directory: List<DirectoryPanel>,
    directoryStats: DirectoryStatsSummary? = null,
    isLoadingDirectory: Boolean,
    codeSourceUrl: String,
    isDiscovering: Boolean,
    discoveryProgress: DiscoveryProgress?,
    xtreamMatches: List<XtreamDiscoveryMatch>,
    isImporting: Boolean,
    onLoadDirectory: (Boolean) -> Unit,
    onUpdateCodeSource: (String) -> Unit,
    onStartDiscovery: (
        mode: SingleDiscoveryMode,
        scope: DirectoryScope,
        panelCode: String,
        selectedPanels: List<DirectoryPanel>,
        selectedHostsOverride: List<String>?,
        username: String,
        password: String,
        speed: ScanSpeedProfile
    ) -> Unit,
    onTogglePauseDiscovery: () -> Unit,
    onCancelDiscovery: () -> Unit,
    onConfirmXtreamMatch: (XtreamDiscoveryMatch, String, String, String) -> Unit
) {
    val palette = LocalKizilkanPalette.current
    var subMode by remember { mutableStateOf(SingleDiscoveryMode.CODE) }
    var scope by remember { mutableStateOf(DirectoryScope.ALL) }
    var panelCode by remember { mutableStateOf("") }
    var selectedPanels by remember { mutableStateOf<List<DirectoryPanel>>(emptyList()) }
    var selectedHostsOverride by remember { mutableStateOf<List<String>?>(null) }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var speed by remember { mutableStateOf(ScanSpeedProfile.BALANCED) }

    LaunchedEffect(subMode) {
        if (directory.isEmpty()) {
            onLoadDirectory(false)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FirebasePrivacyBanner(
            "Kullanıcı adı ve şifreniz Firebase'e gönderilmez. Firebase'den yalnız panel/DNS rehberi alınır; hesap doğrulaması doğrudan cihazınızdan yapılır."
        )

        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SingleDiscoveryMode.entries.forEach { m ->
                FilterChip(
                    selected = subMode == m,
                    onClick = { subMode = m },
                    label = { Text(m.label) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = palette.primary,
                        selectedLabelColor = Color.White
                    ),
                    modifier = Modifier.testTag("xtream_fb_mode_${m.key}")
                )
            }
        }

        when (subMode) {
            SingleDiscoveryMode.CODE -> {
                OutlinedTextField(
                    value = panelCode,
                    onValueChange = { panelCode = it },
                    label = { Text("Panel / Sunucu Kodu (örn: 0001)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("input_fb_panel_code")
                )
                val codeTrim = panelCode.trim()
                if (codeTrim.isNotEmpty() && directory.isNotEmpty()) {
                    val key = com.example.data.iptv.FirebaseDnsDirectory.panelNameKey(codeTrim)
                    val matchedByCode = remember(directory, key) {
                        directory.filter { p ->
                            p.codes.any { com.example.data.iptv.FirebaseDnsDirectory.panelNameKey(it) == key } ||
                                com.example.data.iptv.FirebaseDnsDirectory.panelNameKey(p.code) == key
                        }
                    }
                    if (matchedByCode.isNotEmpty()) {
                        val dnsCount = matchedByCode.flatMap { it.hosts }.distinctBy { it.lowercase() }.size
                        Text(
                            "Eşleşen panel: ${matchedByCode.joinToString(", ") { it.effectiveTitle() }} ($dnsCount DNS)",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.success,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
            SingleDiscoveryMode.DIRECTORY -> {
                FirebasePanelDirectoryBox(
                    directory = directory,
                    directoryStats = directoryStats,
                    isLoadingDirectory = isLoadingDirectory,
                    scope = scope,
                    selectedPanels = selectedPanels,
                    selectedHostsOverride = selectedHostsOverride,
                    onScopeChange = { scope = it },
                    onRefreshDirectory = onLoadDirectory,
                    onSelectPanels = { panels, hosts ->
                        selectedPanels = panels
                        selectedHostsOverride = hosts
                    }
                )
            }
            SingleDiscoveryMode.AUTO -> {
                Text(
                    "Sunucunuzu bilmiyorsanız aşağıdaki tüm panellerden istediğiniz kadarını seçebilir veya 'Hepsini / Tümünü Seç' ile tüm panel/DNS adreslerini işaretleyip kullanıcı adı ve şifrenizi koşturabilirsiniz.",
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
                    onScopeChange = { scope = it },
                    onRefreshDirectory = onLoadDirectory,
                    onSelectPanels = { panels, hosts ->
                        selectedPanels = panels
                        selectedHostsOverride = hosts
                    }
                )
            }
        }

        OutlinedTextField(
            value = username,
            onValueChange = { username = it },
            label = { Text("Xtream Kullanıcı Adı") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("input_fb_xtream_user")
        )
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("Xtream Parola") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("input_fb_xtream_pass")
        )

        ScanSpeedSelectorRow(selected = speed, onSelect = { speed = it })

        AdvancedFirebaseSourceField(
            codeSourceUrl = codeSourceUrl,
            onUpdateCodeSource = onUpdateCodeSource
        )

        val canStart = username.isNotBlank() && password.isNotBlank() && !isDiscovering && !isImporting && when (subMode) {
            SingleDiscoveryMode.CODE -> panelCode.isNotBlank()
            SingleDiscoveryMode.DIRECTORY -> selectedPanels.isNotEmpty()
            SingleDiscoveryMode.AUTO -> true
        }

        Button(
            onClick = {
                onStartDiscovery(
                    subMode,
                    scope,
                    panelCode.trim(),
                    selectedPanels,
                    selectedHostsOverride,
                    username.trim(),
                    password.trim(),
                    speed
                )
            },
            enabled = canStart,
            colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
            modifier = Modifier.fillMaxWidth().testTag("start_fb_xtream_discovery_btn")
        ) {
            Icon(Icons.Default.Search, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(
                when (subMode) {
                    SingleDiscoveryMode.CODE -> "Kodu Çöz ve Tekli Xtream Doğrula"
                    SingleDiscoveryMode.DIRECTORY -> if (selectedPanels.size > 1) {
                        "Seçili ${selectedPanels.size} Panelde Tekli Xtream Doğrula"
                    } else {
                        "Seçili Panelde Tekli Xtream Doğrula"
                    }
                    SingleDiscoveryMode.AUTO -> if (selectedPanels.isNotEmpty()) {
                        "Seçili ${selectedPanels.size} Panelde Hesabımı Koştur"
                    } else {
                        "Tüm Rehberde (${directory.size} Panel) Hesabımı Koştur"
                    }
                }
            )
        }

        if (isDiscovering && discoveryProgress != null) {
            DiscoveryProgressCard(
                progress = discoveryProgress,
                onTogglePause = onTogglePauseDiscovery,
                onCancel = onCancelDiscovery
            )
        }

        if (xtreamMatches.isNotEmpty()) {
            XtreamDiscoveryMatchList(
                matches = xtreamMatches,
                isImporting = isImporting,
                onAddMatch = { m -> onConfirmXtreamMatch(m, customName, username.trim(), password.trim()) }
            )
        }
    }
}

/**
 * Single-Account STB (MAG / Stalker) entry combining Manual Portal + Firebase RTDB DNS modes:
 * - Manuel Portal
 * - Kodum var (Firebase code -> DNS hosts -> single MAC handshake)
 * - Paneli biliyorum (Searchable merged directory + DNS latency picker -> single MAC)
 * - Tek MAC Otomatik Arama (Single MAC scanned across chosen scope with confirmation)
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FirebaseStbSingleForm(
    customName: String,
    directory: List<DirectoryPanel>,
    directoryStats: DirectoryStatsSummary? = null,
    isLoadingDirectory: Boolean,
    codeSourceUrl: String,
    isDiscovering: Boolean,
    discoveryProgress: DiscoveryProgress?,
    stbMatches: List<StbDiscoveryMatch>,
    isImporting: Boolean,
    onLoadDirectory: (Boolean) -> Unit,
    onUpdateCodeSource: (String) -> Unit,
    onAddManualStalker: (name: String, portal: String, mac: String, profile: String, backups: List<String>, scope: com.example.data.iptv.MagDiscoveryScope) -> Unit,
    onStartStbDiscovery: (
        mode: StbAddMode,
        scope: DirectoryScope,
        panelCode: String,
        selectedPanels: List<DirectoryPanel>,
        selectedHostsOverride: List<String>?,
        macAddress: String,
        profile: String,
        speed: ScanSpeedProfile
    ) -> Unit,
    onTogglePauseDiscovery: () -> Unit,
    onCancelDiscovery: () -> Unit,
    onConfirmStbMatch: (StbDiscoveryMatch, String) -> Unit
) {
    val palette = LocalKizilkanPalette.current
    var stbMode by remember { mutableStateOf(StbAddMode.MANUAL) }
    var scope by remember { mutableStateOf(DirectoryScope.ALL) }
    var portalUrl by remember { mutableStateOf("") }
    var backupPortalsText by remember { mutableStateOf("") }
    var panelCode by remember { mutableStateOf("") }
    var selectedPanels by remember { mutableStateOf<List<DirectoryPanel>>(emptyList()) }
    var selectedHostsOverride by remember { mutableStateOf<List<String>?>(null) }
    var macAddress by remember { mutableStateOf("00:1A:79:") }
    var serialNumber by remember { mutableStateOf("") }
    var magProfile by remember { mutableStateOf("MAG254") }
    var magDiscoveryScope by remember { mutableStateOf(com.example.data.iptv.MagDiscoveryScope.FALLBACK) }
    var speed by remember { mutableStateOf(ScanSpeedProfile.SAFE) }

    LaunchedEffect(stbMode) {
        if (stbMode != StbAddMode.MANUAL && directory.isEmpty()) {
            onLoadDirectory(false)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FirebasePrivacyBanner(
            "Yalnız kendi MAG cihazınızın tek MAC adresini girin. MAC adresiniz Firebase'e gönderilmez; doğrulama doğrudan cihazdan portal adresine yapılır."
        )

        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            StbAddMode.entries.forEach { m ->
                FilterChip(
                    selected = stbMode == m,
                    onClick = { stbMode = m },
                    label = { Text(m.label) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = palette.primary,
                        selectedLabelColor = Color.White
                    ),
                    modifier = Modifier.testTag("stb_mode_${m.key}")
                )
            }
        }

        when (stbMode) {
            StbAddMode.MANUAL -> {
                OutlinedTextField(
                    value = portalUrl,
                    onValueChange = { portalUrl = it },
                    label = { Text("MAG Portal URL (http://portal.com/c)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("input_mag_portal")
                )
                OutlinedTextField(
                    value = backupPortalsText,
                    onValueChange = { backupPortalsText = it },
                    label = { Text("Yedek Portal Adresleri (Her satıra bir adres)") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            StbAddMode.CODE -> {
                OutlinedTextField(
                    value = panelCode,
                    onValueChange = { panelCode = it },
                    label = { Text("Panel / Sunucu Kodu (örn: 0001)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("input_stb_panel_code")
                )
            }
            StbAddMode.DIRECTORY -> {
                FirebasePanelDirectoryBox(
                    directory = directory,
                    directoryStats = directoryStats,
                    isLoadingDirectory = isLoadingDirectory,
                    scope = scope,
                    selectedPanels = selectedPanels,
                    selectedHostsOverride = selectedHostsOverride,
                    onScopeChange = { scope = it },
                    onRefreshDirectory = onLoadDirectory,
                    onSelectPanels = { panels, hosts ->
                        selectedPanels = panels
                        selectedHostsOverride = hosts
                    }
                )
            }
            StbAddMode.AUTO -> {
                Text(
                    "Paneli bilmiyorsanız aşağıdaki tüm panellerden istediklerinizi seçebilir veya 'Hepsini / Tümünü Seç' ile tüm panel/DNS adreslerinde tek MAC adresinizi tarayabilirsiniz.",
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
                    onScopeChange = { scope = it },
                    onRefreshDirectory = onLoadDirectory,
                    onSelectPanels = { panels, hosts ->
                        selectedPanels = panels
                        selectedHostsOverride = hosts
                    }
                )
            }
        }

        OutlinedTextField(
            value = macAddress,
            onValueChange = { macAddress = it.uppercase() },
            label = { Text("Tekli MAC Adresi (00:1A:79:XX:XX:XX)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("input_mag_mac")
        )
        OutlinedTextField(
            value = serialNumber,
            onValueChange = { serialNumber = it },
            label = { Text("Seri Numarası (İsteğe bağlı)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("input_mag_serial")
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("MAG254", "MAG320", "MAG250").forEach { prof ->
                FilterChip(
                    selected = magProfile == prof,
                    onClick = { magProfile = prof },
                    label = { Text(prof) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = palette.primary,
                        selectedLabelColor = Color.White
                    )
                )
            }
        }

        if (stbMode == StbAddMode.MANUAL) {
            Text(
                "Port & Yol Keşif Kapsamı (55+ port, version.js/xpcom, DoH)",
                style = MaterialTheme.typography.labelMedium,
                color = palette.textSecondary
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                com.example.data.iptv.MagDiscoveryScope.entries.forEach { sc ->
                    FilterChip(
                        selected = magDiscoveryScope == sc,
                        onClick = { magDiscoveryScope = sc },
                        label = { Text(sc.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = palette.primary,
                            selectedLabelColor = Color.White
                        ),
                        modifier = Modifier.testTag("single_stb_scope_${sc.key}")
                    )
                }
            }
            Button(
                onClick = {
                    val backups = backupPortalsText.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
                    onAddManualStalker(customName, portalUrl.trim(), macAddress.trim(), magProfile, backups, magDiscoveryScope)
                },
                enabled = portalUrl.isNotBlank() && macAddress.trim().length >= 17 && !isImporting,
                colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                modifier = Modifier.fillMaxWidth().testTag("submit_add_playlist_btn")
            ) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Tekli MAG Hesabını Keşfet, Doğrula ve Ekle")
            }
        } else {
            ScanSpeedSelectorRow(selected = speed, onSelect = { speed = it })
            AdvancedFirebaseSourceField(
                codeSourceUrl = codeSourceUrl,
                onUpdateCodeSource = onUpdateCodeSource
            )

            val canStart = macAddress.trim().length >= 17 && !isDiscovering && !isImporting && when (stbMode) {
                StbAddMode.CODE -> panelCode.isNotBlank()
                StbAddMode.DIRECTORY -> selectedPanels.isNotEmpty()
                StbAddMode.AUTO -> true
                StbAddMode.MANUAL -> false
            }

            Button(
                onClick = {
                    onStartStbDiscovery(
                        stbMode,
                        scope,
                        panelCode.trim(),
                        selectedPanels,
                        selectedHostsOverride,
                        macAddress.trim(),
                        magProfile,
                        speed
                    )
                },
                enabled = canStart,
                colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                modifier = Modifier.fillMaxWidth().testTag("start_fb_stb_discovery_btn")
            ) {
                Icon(Icons.Default.Search, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(
                    when (stbMode) {
                        StbAddMode.CODE -> "Firebase Kodu ile Tekli STB Doğrula"
                        StbAddMode.DIRECTORY -> if (selectedPanels.size > 1) {
                            "Seçili ${selectedPanels.size} Panelde Tekli STB Doğrula"
                        } else {
                            "Seçili Panelde Tekli STB Doğrula"
                        }
                        StbAddMode.AUTO -> if (selectedPanels.isNotEmpty()) {
                            "Seçili ${selectedPanels.size} Panelde Tek MAC Tara"
                        } else {
                            "Tüm Rehberde (${directory.size} Panel) Tek MAC Tara"
                        }
                        StbAddMode.MANUAL -> ""
                    }
                )
            }

            if (isDiscovering && discoveryProgress != null) {
                DiscoveryProgressCard(
                    progress = discoveryProgress,
                    onTogglePause = onTogglePauseDiscovery,
                    onCancel = onCancelDiscovery
                )
            }

            if (stbMatches.isNotEmpty()) {
                StbDiscoveryMatchList(
                    matches = stbMatches,
                    isImporting = isImporting,
                    onAddMatch = { m -> onConfirmStbMatch(m, customName) }
                )
            }
        }
    }
}

/**
 * Passive-by-default Bulk Account Add card controlled by Settings -> bulkAccountAddEnabled.
 * When disabled (default), clearly shows passive lock state and guides user to Settings.
 */
@Composable
fun BulkAccountModeCard(
    bulkEnabled: Boolean,
    onOpenLinkTester: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val palette = LocalKizilkanPalette.current
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (bulkEnabled) palette.surfaceElevated else palette.surface
        ),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, if (bulkEnabled) palette.primary else palette.border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(
                        if (bulkEnabled) Icons.Default.Speed else Icons.Default.Lock,
                        contentDescription = null,
                        tint = if (bulkEnabled) palette.primary else palette.textSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        if (bulkEnabled) "Çoklu Hesap / Toplu Link Testi (Aktif)"
                        else "Çoklu Hesap Ekleme (Pasif)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (bulkEnabled) palette.textPrimary else palette.textSecondary
                    )
                }
                Text(
                    if (bulkEnabled) "Toplu Xtream/M3U/MAG tarama ve çoklu ekleme Ayarlar'dan açık."
                    else "Varsayılan olarak yalnız tekli Xtream ve tekli STB ekleme aktiftir. Çoklu hesap modunu Ayarlar'dan açabilirsiniz.",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textSecondary
                )
            }
            Spacer(Modifier.width(10.dp))
            if (bulkEnabled) {
                Button(
                    onClick = onOpenLinkTester,
                    colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                    modifier = Modifier.testTag("open_link_tester_btn")
                ) {
                    Text("Aç")
                }
            } else {
                OutlinedButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.testTag("bulk_passive_settings_btn")
                ) {
                    Text("Ayarlar")
                }
            }
        }
    }
}
