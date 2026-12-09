package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.VerticalAlignBottom
import androidx.compose.material.icons.filled.VerticalAlignTop
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Search
import com.example.data.db.ChannelOverrideEntity
import com.example.data.db.DownloadEntity
import com.example.data.db.PlaylistEntity
import com.example.data.iptv.PlaylistExpiry
import com.example.data.iptv.ServerCodeResolver
import com.example.data.net.HttpClients
import com.example.data.prefs.AutoRefreshIntervals
import com.example.ui.theme.LocalKizilkanPalette
import com.example.ui.tv.RemoteKeyDispatcher
import com.example.ui.viewmodel.DnsProbeInfo
import java.text.NumberFormat
import java.util.Locale
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditPlaylistScreen(
    playlist: PlaylistEntity,
    playlistAutoRefreshMinutes: Int = AutoRefreshIntervals.MODE_GLOBAL,
    onSetPlaylistAutoRefreshMinutes: (Int) -> Unit = {},
    onClose: () -> Unit,
    onSave: (PlaylistEntity) -> Unit
) {
    BackHandler { onClose() }
    DisposableEffect(Unit) {
        RemoteKeyDispatcher.isTextInputFocused = true
        onDispose { RemoteKeyDispatcher.isTextInputFocused = false }
    }
    val palette = LocalKizilkanPalette.current

    var name by remember(playlist.id) { mutableStateOf(playlist.name) }
    var hostOrUrl by remember(playlist.id) { mutableStateOf(if (playlist.source == "stalker") playlist.stalkerPortal else playlist.url) }
    var username by remember(playlist.id) { mutableStateOf(playlist.username) }
    var password by remember(playlist.id) { mutableStateOf(playlist.password) }
    var mac by remember(playlist.id) { mutableStateOf(playlist.stalkerMac) }
    var profile by remember(playlist.id) { mutableStateOf(playlist.stalkerProfile.ifBlank { "MAG254" }) }
    var epgUrl by remember(playlist.id) { mutableStateOf(playlist.epgUrl) }
    val existingHeaders = remember(playlist.id) { HttpClients.parseHeadersMap(playlist.customHeadersJson) }
    var customUa by remember(playlist.id) { mutableStateOf(existingHeaders["User-Agent"].orEmpty()) }
    var newBackupDns by remember { mutableStateOf("") }
    var selectedRefreshMode by remember(playlist.id, playlistAutoRefreshMinutes) { mutableStateOf(playlistAutoRefreshMinutes) }
    val backupHosts = remember(playlist.id) {
        mutableStateListOf<String>().apply { addAll(ServerCodeResolver.parseBackupHosts(playlist.backupHostsJson)) }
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
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onClose, modifier = Modifier.testTag("edit_playlist_back")) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Geri", tint = palette.textPrimary)
                        }
                        Text("Listeyi Düzenle", style = MaterialTheme.typography.headlineSmall, color = palette.textPrimary)
                    }
                    Button(
                        onClick = {
                            val updatedHeaders = existingHeaders.toMutableMap().apply {
                                if (customUa.isNotBlank()) put("User-Agent", customUa.trim()) else remove("User-Agent")
                            }
                            val updated = playlist.copy(
                                name = name.trim().ifBlank { playlist.name },
                                url = if (playlist.source == "stalker") hostOrUrl.trim() else HttpClients.normalizeBaseUrl(hostOrUrl),
                                username = username.trim(),
                                password = password.trim(),
                                stalkerPortal = if (playlist.source == "stalker") HttpClients.normalizeBaseUrl(hostOrUrl) else playlist.stalkerPortal,
                                stalkerMac = mac.trim().uppercase(),
                                stalkerProfile = profile,
                                epgUrl = epgUrl.trim(),
                                backupHostsJson = ServerCodeResolver.encodeBackupHosts(backupHosts),
                                customHeadersJson = HttpClients.encodeHeadersMap(updatedHeaders)
                            )
                            onSetPlaylistAutoRefreshMinutes(selectedRefreshMode)
                            onSave(updated)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                        modifier = Modifier.testTag("save_playlist_edit_btn")
                    ) {
                        Icon(Icons.Default.Save, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Kaydet")
                    }
                }
            }

            item {
                Card(colors = CardDefaults.cardColors(containerColor = palette.surface), shape = RoundedCornerShape(14.dp)) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it },
                            label = { Text("Liste Adı") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("edit_pl_name")
                        )
                        OutlinedTextField(
                            value = hostOrUrl,
                            onValueChange = { hostOrUrl = it },
                            label = { Text(if (playlist.source == "stalker") "Birincil MAG Portal URL" else "Birincil Sunucu / URL") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("edit_pl_host")
                        )
                        if (playlist.source == "xtream") {
                            OutlinedTextField(
                                value = username,
                                onValueChange = { username = it },
                                label = { Text("Kullanıcı Adı") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = password,
                                onValueChange = { password = it },
                                label = { Text("Parola") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (playlist.source == "stalker") {
                            OutlinedTextField(
                                value = mac,
                                onValueChange = { mac = it },
                                label = { Text("MAC Adresi") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf("MAG254", "MAG320").forEach { p ->
                                    FilterChip(selected = profile == p, onClick = { profile = p }, label = { Text(p) })
                                }
                            }
                        }
                        OutlinedTextField(
                            value = epgUrl,
                            onValueChange = { epgUrl = it },
                            label = { Text("XMLTV EPG URL") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = customUa,
                            onValueChange = { customUa = it },
                            label = { Text("Özel User-Agent") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            // Backup DNS Manager (add / remove / promote to primary)
            item {
                Card(colors = CardDefaults.cardColors(containerColor = palette.surface), shape = RoundedCornerShape(14.dp)) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Yedek DNS / Portal Adresleri (${backupHosts.size})", style = MaterialTheme.typography.titleMedium, color = palette.textPrimary)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = newBackupDns,
                                onValueChange = { newBackupDns = it },
                                label = { Text("http://yedek-dns.com:8080") },
                                singleLine = true,
                                modifier = Modifier.weight(1f).testTag("edit_new_backup_dns")
                            )
                            Button(
                                onClick = {
                                    val clean = newBackupDns.trim()
                                    if (clean.isNotBlank() && !backupHosts.contains(clean)) {
                                        backupHosts.add(clean)
                                        newBackupDns = ""
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = palette.primary)
                            ) {
                                Icon(Icons.Default.Add, contentDescription = "DNS Ekle")
                            }
                        }
                        backupHosts.forEachIndexed { idx, dns ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(dns, style = MaterialTheme.typography.bodySmall, color = palette.textPrimary, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Row {
                                    IconButton(onClick = {
                                        val oldPrimary = hostOrUrl.trim()
                                        hostOrUrl = dns
                                        backupHosts.removeAt(idx)
                                        if (oldPrimary.isNotBlank() && !backupHosts.contains(oldPrimary)) {
                                            backupHosts.add(0, oldPrimary)
                                        }
                                    }) {
                                        Icon(Icons.Default.ArrowUpward, contentDescription = "Birincil Yap", tint = palette.primary)
                                    }
                                    IconButton(onClick = { backupHosts.removeAt(idx) }) {
                                        Icon(Icons.Default.Delete, contentDescription = "Kaldır", tint = palette.danger)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Per-Playlist Auto-Refresh Override (4b)
            item {
                Card(colors = CardDefaults.cardColors(containerColor = palette.surface), shape = RoundedCornerShape(14.dp)) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Liste Bazlı Otomatik Yenileme", style = MaterialTheme.typography.titleMedium, color = palette.textPrimary)
                        Text(
                            "Bu liste için genel yenileme aralığını geçersiz kılabilirsiniz.",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textSecondary
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            AutoRefreshIntervals.PLAYLIST_CHOICES_MIN.forEach { (mins, label) ->
                                FilterChip(
                                    selected = selectedRefreshMode == mins,
                                    onClick = { selectedRefreshMode = mins },
                                    label = { Text(label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = palette.primary,
                                        selectedLabelColor = Color.White
                                    )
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlaylistSelectScreen(
    playlists: List<PlaylistEntity>,
    activePlaylistId: String?,
    onClose: () -> Unit,
    onSelect: (String) -> Unit,
    onEdit: (PlaylistEntity) -> Unit,
    onRefresh: (PlaylistEntity) -> Unit,
    onDelete: (String) -> Unit,
    onAddNew: () -> Unit,
    onRunHealthCheck: () -> Unit,
    sortMode: PlaylistSortMode = PlaylistSortMode.MANUAL,
    pinnedFirst: Boolean = true,
    pinnedIds: Set<String> = emptySet(),
    onSortModeChange: (PlaylistSortMode) -> Unit = {},
    onPinnedFirstChange: (Boolean) -> Unit = {},
    onTogglePin: (String) -> Unit = {},
    onMove: (String, Int) -> Unit = { _, _ -> },
    onMoveTop: (String) -> Unit = {},
    onMoveBottom: (String) -> Unit = {},
    isRefreshingAll: Boolean = false,
    refreshAllStatus: String = "",
    onRefreshAll: () -> Unit = {},
    onCancelRefreshAll: () -> Unit = {},
    isPlayerOpen: Boolean = false,
    onTestConnection: suspend (PlaylistEntity) -> Pair<Boolean, String> = { true to "Bağlantı hazır." },
    onTestAllDns: suspend (PlaylistEntity) -> List<DnsProbeInfo> = { emptyList() },
    onPromoteDns: suspend (PlaylistEntity, String) -> Boolean = { _, _ -> false },
    onTestVideoStream: suspend (PlaylistEntity) -> Pair<Boolean, String> = { false to "Desteklenmiyor" },
    onTestSpeed: suspend (PlaylistEntity) -> Pair<Boolean, String> = { false to "Desteklenmiyor" },
    onShowMessage: (String) -> Unit = {}
) {
    BackHandler { onClose() }
    val palette = LocalKizilkanPalette.current
    val listState = rememberLazyListState()
    val numberFormat = remember { NumberFormat.getIntegerInstance(Locale.forLanguageTag("tr-TR")) }

    var typeFilter by rememberSaveable { mutableStateOf("all") }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var showSortDialog by remember { mutableStateOf(false) }
    var reorderMode by rememberSaveable { mutableStateOf(false) }
    var infoPlaylist by remember { mutableStateOf<PlaylistEntity?>(null) }
    var pendingDeletePlaylist by remember { mutableStateOf<PlaylistEntity?>(null) }
    var focusTargetPlaylistId by remember { mutableStateOf<String?>(null) }
    val focusRequesters = remember { mutableMapOf<String, FocusRequester>() }

    val xtreamCount = remember(playlists) { playlists.count { it.source == "xtream" } }
    val magCount = remember(playlists) { playlists.count { it.source == "stalker" } }
    val m3uCount = remember(playlists) { playlists.count { it.source == "m3u_url" || it.source == "m3u_file" } }
    val expiredCount = remember(playlists) {
        playlists.count { pl ->
            val ms = PlaylistExpiry.parseMs(pl.expDate)
            ms != null && PlaylistExpiry.remainingDays(ms) <= 0
        }
    }

    // If active filter becomes empty (e.g. after delete), fall back to "all"
    LaunchedEffect(playlists, typeFilter) {
        val emptyFilter = when (typeFilter) {
            "xtream" -> xtreamCount == 0
            "stalker" -> magCount == 0
            "m3u" -> m3uCount == 0
            "expired" -> expiredCount == 0
            else -> false
        }
        if (emptyFilter) typeFilter = "all"
    }

    val visiblePlaylists = remember(playlists, typeFilter, searchQuery) {
        val byType = when (typeFilter) {
            "xtream" -> playlists.filter { it.source == "xtream" }
            "stalker" -> playlists.filter { it.source == "stalker" }
            "m3u" -> playlists.filter { it.source == "m3u_url" || it.source == "m3u_file" }
            "expired" -> playlists.filter { pl ->
                val ms = PlaylistExpiry.parseMs(pl.expDate)
                ms != null && PlaylistExpiry.remainingDays(ms) <= 0
            }
            else -> playlists
        }
        val q = searchQuery.trim()
        if (q.isEmpty()) byType else byType.filter { pl ->
            pl.name.contains(q, ignoreCase = true) ||
                pl.url.contains(q, ignoreCase = true) ||
                pl.stalkerPortal.contains(q, ignoreCase = true) ||
                pl.username.contains(q, ignoreCase = true) ||
                pl.stalkerMac.contains(q, ignoreCase = true)
        }
    }

    // Preserve TV D-pad focus & scroll visibility on the moved card after reorder
    LaunchedEffect(visiblePlaylists, focusTargetPlaylistId) {
        val targetId = focusTargetPlaylistId ?: return@LaunchedEffect
        val idx = visiblePlaylists.indexOfFirst { it.id == targetId }
        if (idx >= 0) {
            // +2 accounts for header + filter/sort bar items
            runCatching { listState.animateScrollToItem((idx + 2).coerceAtLeast(0)) }
            runCatching { focusRequesters[targetId]?.requestFocus() }
        }
        focusTargetPlaylistId = null
    }

    Surface(color = palette.background, modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "header") {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Y1: Single-line title row with zero button wrap on narrow screens
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onClose, modifier = Modifier.testTag("playlist_select_back")) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Geri", tint = palette.textPrimary)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Kayıtlı Listelerim",
                                style = MaterialTheme.typography.headlineSmall,
                                color = palette.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                "Sıra: ${sortMode.label}${if (pinnedFirst && pinnedIds.isNotEmpty()) " • Sabitler üstte" else ""}",
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // Y1: Equal-width Sağlık + Ekle primary row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onRunHealthCheck,
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("playlist_health_btn")
                        ) {
                            Icon(Icons.Default.HealthAndSafety, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Sağlık", maxLines = 1)
                        }
                        Button(
                            onClick = onAddNew,
                            colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("playlist_select_add_btn")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Ekle", maxLines = 1)
                        }
                    }

                    // 4b: Playlist Search bar
                    if (playlists.size > 1 && !reorderMode) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Liste adı, host veya kullanıcı ara…") },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("playlist_search_input")
                        )
                    }

                    // Action row: Sort dialog + Reorder mode + Refresh All (A3)
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedButton(
                            onClick = { showSortDialog = true },
                            modifier = Modifier.testTag("playlist_sort_btn")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = "Sırala", modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Sırala")
                        }
                        if (playlists.size > 1) {
                            if (reorderMode) {
                                Button(
                                    onClick = { reorderMode = false },
                                    colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                                    modifier = Modifier.testTag("playlist_reorder_toggle_btn")
                                ) {
                                    Icon(Icons.Default.SwapVert, contentDescription = "Sıralamayı Bitir", modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Düzenlemeyi Bitir")
                                }
                            } else {
                                OutlinedButton(
                                    onClick = {
                                        typeFilter = "all"
                                        if (sortMode != PlaylistSortMode.MANUAL) {
                                            onSortModeChange(PlaylistSortMode.MANUAL)
                                        }
                                        reorderMode = true
                                    },
                                    modifier = Modifier.testTag("playlist_reorder_toggle_btn")
                                ) {
                                    Icon(Icons.Default.SwapVert, contentDescription = "Sırayı Düzenle", modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Sırayı Düzenle")
                                }
                            }
                        }
                        if (playlists.isNotEmpty() && !reorderMode) {
                            OutlinedButton(
                                onClick = if (isRefreshingAll) onCancelRefreshAll else onRefreshAll,
                                modifier = Modifier.testTag("playlist_refresh_all_btn")
                            ) {
                                Icon(Icons.Default.Autorenew, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (isRefreshingAll) "Durdur" else "Tümünü Güncelle")
                            }
                        }
                    }
                    if (isRefreshingAll) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = palette.primary)
                            Text(
                                text = refreshAllStatus.ifBlank { "Tüm listeler güncelleniyor…" },
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // L5: Type Filter Chips (hide chips with 0 items)
            if (playlists.isNotEmpty() && !reorderMode) {
                item(key = "filter_chips") {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val chips = buildList {
                            add("all" to "Tümü (${playlists.size})")
                            if (xtreamCount > 0) add("xtream" to "Xtream ($xtreamCount)")
                            if (magCount > 0) add("stalker" to "MAG ($magCount)")
                            if (m3uCount > 0) add("m3u" to "M3U ($m3uCount)")
                            if (expiredCount > 0) add("expired" to "Süresi Dolan ($expiredCount)")
                        }
                        items(chips, key = { it.first }) { (key, label) ->
                            val selected = typeFilter == key
                            FilterChip(
                                selected = selected,
                                onClick = { typeFilter = key },
                                label = { Text(label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = palette.primary,
                                    selectedLabelColor = Color.White
                                ),
                                modifier = Modifier.testTag("playlist_filter_$key")
                            )
                        }
                    }
                }
            }

            if (visiblePlaylists.isEmpty()) {
                item(key = "empty") {
                    Card(colors = CardDefaults.cardColors(containerColor = palette.surface), shape = RoundedCornerShape(14.dp)) {
                        Column(modifier = Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                if (playlists.isEmpty()) "Henüz kayıtlı liste yok" else "Bu türde kayıtlı liste yok",
                                style = MaterialTheme.typography.titleMedium,
                                color = palette.textPrimary
                            )
                            Text(
                                "Xtream, M3U, MAG veya Sunucu Kodu ekleyerek başlayın.",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.textSecondary
                            )
                        }
                    }
                }
            }

            itemsIndexed(visiblePlaylists, key = { _, pl -> pl.id }) { idx, pl ->
                val isSelected = pl.id == activePlaylistId
                val isPinned = pl.id in pinnedIds
                val sourceUi = playlistSourceUi(pl.source, palette)
                val backupCount = remember(pl.backupHostsJson) {
                    ServerCodeResolver.parseBackupHosts(pl.backupHostsJson).size
                }
                val expMs = remember(pl.expDate) { PlaylistExpiry.parseMs(pl.expDate) }
                val expUnlimited = remember(pl.expDate) { PlaylistExpiry.isUnlimited(pl.expDate) }
                val cardFocusRequester = remember(pl.id) {
                    focusRequesters.getOrPut(pl.id) { FocusRequester() }
                }

                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (isSelected) palette.primarySoft else palette.surface
                    ),
                    border = if (isSelected) BorderStroke(1.5.dp, palette.primary) else BorderStroke(1.dp, palette.border),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("playlist_card_${pl.id}")
                ) {
                    Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                        // Pinned left accent bar (L6)
                        if (isPinned) {
                            Box(
                                modifier = Modifier
                                    .width(4.dp)
                                    .fillMaxHeight()
                                    .background(palette.primary)
                            )
                        }

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                // L1: 40dp circular type icon badge
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(sourceUi.tint.copy(alpha = 0.18f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = sourceUi.icon,
                                        contentDescription = sourceUi.label,
                                        tint = sourceUi.tint,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }

                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = pl.name,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = palette.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (isSelected) {
                                            Icon(
                                                Icons.Default.CheckCircle,
                                                contentDescription = "Aktif",
                                                tint = palette.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }

                                    // L1 readable label chip + tr-TR thousand-grouped counts
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Surface(
                                            color = sourceUi.tint.copy(alpha = 0.16f),
                                            shape = RoundedCornerShape(6.dp)
                                        ) {
                                            Text(
                                                text = sourceUi.label,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = sourceUi.tint,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                        Text(
                                            text = "${numberFormat.format(pl.liveCount)} Canlı • ${numberFormat.format(pl.vodCount)} Film • ${numberFormat.format(pl.seriesCount)} Dizi",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = palette.textSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    // L2: Formatted expiry + remaining days + semantic color
                                    val (expiryText, expiryColor) = when {
                                        expMs != null -> {
                                            val days = PlaylistExpiry.remainingDays(expMs)
                                            val dateStr = PlaylistExpiry.formatDateTr(expMs)
                                            when {
                                                days <= 0 -> "Süresi doldu ($dateStr)" to palette.danger
                                                days <= 7 -> "Bitiş: $dateStr · $days gün kaldı" to palette.warning
                                                else -> "Bitiş: $dateStr · $days gün kaldı" to palette.textSecondary
                                            }
                                        }
                                        expUnlimited -> "Bitiş: Sınırsız" to palette.textSecondary
                                        pl.expDate.isNotBlank() && pl.expDate.trim().toLongOrNull() == null ->
                                            "Bitiş: ${pl.expDate.trim()}" to palette.textSecondary
                                        else -> "" to palette.textSecondary
                                    }

                                    val extraMeta = buildList {
                                        if (pl.maxConnections > 0) add("Bağlantı: ${pl.activeConnections}/${pl.maxConnections}")
                                        if (backupCount > 0) add("+$backupCount Yedek DNS")
                                    }.joinToString(" • ")

                                    if (expiryText.isNotBlank() || extraMeta.isNotBlank()) {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            if (expiryText.isNotBlank()) {
                                                Text(
                                                    text = expiryText,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = expiryColor,
                                                    fontWeight = if (expiryColor == palette.danger || expiryColor == palette.warning) FontWeight.SemiBold else FontWeight.Normal
                                                )
                                            }
                                            if (extraMeta.isNotBlank()) {
                                                Text(
                                                    text = if (expiryText.isNotBlank()) "• $extraMeta" else extraMeta,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = palette.primary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }

                                // Pin button
                                IconButton(
                                    onClick = { onTogglePin(pl.id) },
                                    modifier = Modifier.testTag("pin_pl_${pl.id}")
                                ) {
                                    Icon(
                                        imageVector = if (isPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                                        contentDescription = if (isPinned) "Sabitlemeyi Kaldır" else "Sabitle",
                                        tint = if (isPinned) palette.primary else palette.textSecondary
                                    )
                                }
                            }

                            if (reorderMode) {
                                // L6: TV D-pad accessible 4-button manual reorder bar
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            focusTargetPlaylistId = pl.id
                                            onMoveTop(pl.id)
                                        },
                                        enabled = idx > 0,
                                        modifier = Modifier.testTag("move_top_pl_${pl.id}")
                                    ) {
                                        Icon(Icons.Default.VerticalAlignTop, contentDescription = "En Üste", modifier = Modifier.size(18.dp))
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            focusTargetPlaylistId = pl.id
                                            onMove(pl.id, -1)
                                        },
                                        enabled = idx > 0,
                                        modifier = Modifier
                                            .focusRequester(cardFocusRequester)
                                            .testTag("move_up_pl_${pl.id}")
                                    ) {
                                        Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Yukarı Taşı", modifier = Modifier.size(20.dp))
                                        Spacer(Modifier.width(2.dp))
                                        Text("Yukarı")
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            focusTargetPlaylistId = pl.id
                                            onMove(pl.id, 1)
                                        },
                                        enabled = idx < visiblePlaylists.lastIndex,
                                        modifier = Modifier.testTag("move_down_pl_${pl.id}")
                                    ) {
                                        Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Aşağı Taşı", modifier = Modifier.size(20.dp))
                                        Spacer(Modifier.width(2.dp))
                                        Text("Aşağı")
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            focusTargetPlaylistId = pl.id
                                            onMoveBottom(pl.id)
                                        },
                                        enabled = idx < visiblePlaylists.lastIndex,
                                        modifier = Modifier.testTag("move_bottom_pl_${pl.id}")
                                    ) {
                                        Icon(Icons.Default.VerticalAlignBottom, contentDescription = "En Alta", modifier = Modifier.size(18.dp))
                                    }
                                }
                            } else {
                                // Y2: Equal-width clean action grid (>= 48dp touch targets) + confirmation before delete
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Button(
                                            onClick = {
                                                onSelect(pl.id)
                                                onClose()
                                            },
                                            colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                                            modifier = Modifier
                                                .weight(1f)
                                                .defaultMinSize(minHeight = 48.dp)
                                                .testTag("select_pl_${pl.id}")
                                        ) {
                                            Text(if (isSelected) "Aktif" else "Seç", maxLines = 1)
                                        }
                                        OutlinedButton(
                                            onClick = { infoPlaylist = pl },
                                            modifier = Modifier
                                                .weight(1f)
                                                .defaultMinSize(minHeight = 48.dp)
                                                .testTag("info_pl_${pl.id}")
                                        ) {
                                            Icon(Icons.Default.Info, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Bilgi", maxLines = 1)
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        OutlinedButton(
                                            onClick = { onEdit(pl) },
                                            modifier = Modifier
                                                .weight(1f)
                                                .defaultMinSize(minHeight = 48.dp)
                                                .testTag("edit_pl_${pl.id}")
                                        ) {
                                            Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Düzenle", maxLines = 1)
                                        }
                                        OutlinedButton(
                                            onClick = { onRefresh(pl) },
                                            modifier = Modifier
                                                .weight(1f)
                                                .defaultMinSize(minHeight = 48.dp)
                                                .testTag("refresh_pl_${pl.id}")
                                        ) {
                                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Yenile", maxLines = 1)
                                        }
                                        IconButton(
                                            onClick = { pendingDeletePlaylist = pl },
                                            modifier = Modifier
                                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                                .testTag("delete_pl_${pl.id}")
                                        ) {
                                            Icon(Icons.Default.Delete, contentDescription = "Sil", tint = palette.danger)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            item(key = "footer_spacer") { Spacer(Modifier.height(24.dp)) }
        }
    }

    pendingDeletePlaylist?.let { targetPl ->
        AlertDialog(
            onDismissRequest = { pendingDeletePlaylist = null },
            containerColor = palette.surface,
            title = {
                Text(
                    "Listeyi Sil",
                    color = palette.textPrimary,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.testTag("confirm_delete_playlist_dialog")
                )
            },
            text = {
                Text(
                    "\"${targetPl.name}\" listesi ve ona bağlı önbellek öğeleri kalıcı olarak silinsin mi?",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textPrimary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val idToDelete = targetPl.id
                        pendingDeletePlaylist = null
                        onDelete(idToDelete)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = palette.danger),
                    modifier = Modifier.testTag("confirm_delete_playlist_btn")
                ) {
                    Text("Sil")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingDeletePlaylist = null },
                    modifier = Modifier.testTag("cancel_delete_playlist_btn")
                ) {
                    Text("Vazgeç")
                }
            }
        )
    }

    infoPlaylist?.let { targetPl ->
        val freshPl = playlists.firstOrNull { it.id == targetPl.id } ?: targetPl
        AccountInfoDialog(
            playlist = freshPl,
            isPlayerOpen = isPlayerOpen,
            onTestConnection = onTestConnection,
            onTestAllDns = onTestAllDns,
            onPromoteDns = onPromoteDns,
            onTestVideoStream = onTestVideoStream,
            onTestSpeed = onTestSpeed,
            onShowMessage = onShowMessage,
            onDismiss = { infoPlaylist = null }
        )
    }

    // L5: 15-mode Sort Dialog + "Sabitlenenleri en üstte tut" checkbox
    if (showSortDialog) {
        AlertDialog(
            onDismissRequest = { showSortDialog = false },
            containerColor = palette.surface,
            title = {
                Text("Listeleri Sırala", color = palette.textPrimary, fontWeight = FontWeight.Bold)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onPinnedFirstChange(!pinnedFirst) }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = pinnedFirst,
                            onCheckedChange = onPinnedFirstChange,
                            modifier = Modifier.testTag("sort_pinned_first_checkbox")
                        )
                        Text(
                            "Sabitlenenleri en üstte tut",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textPrimary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    HorizontalDivider(color = palette.border)
                    LazyColumn(
                        modifier = Modifier.height(340.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        items(PlaylistSortMode.entries, key = { it.key }) { mode ->
                            val selected = mode == sortMode
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        onSortModeChange(mode)
                                        if (mode != PlaylistSortMode.MANUAL) reorderMode = false
                                        showSortDialog = false
                                    }
                                    .padding(vertical = 4.dp, horizontal = 4.dp)
                                    .testTag("sort_mode_${mode.key}"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = selected,
                                    onClick = {
                                        onSortModeChange(mode)
                                        if (mode != PlaylistSortMode.MANUAL) reorderMode = false
                                        showSortDialog = false
                                    }
                                )
                                Text(
                                    text = mode.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (selected) palette.primary else palette.textPrimary,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSortDialog = false }) {
                    Text("Kapat")
                }
            }
        )
    }
}

@Composable
fun HiddenManagerScreen(
    overrides: List<ChannelOverrideEntity>,
    categories: List<String>,
    parentalPin: String = "",
    requirePin: Boolean = parentalPin.isNotBlank(),
    onVerifyPin: ((String) -> Boolean)? = null,
    lockedCategories: Set<String> = emptySet(),
    onToggleCategoryLocked: (String) -> Unit = {},
    onClose: () -> Unit,
    onToggleCategoryHidden: (String, Boolean) -> Unit,
    onRenameTarget: (ChannelOverrideEntity, String) -> Unit,
    onDeleteOverride: (String) -> Unit
) {
    BackHandler { onClose() }
    val palette = LocalKizilkanPalette.current
    var pinInput by remember { mutableStateOf("") }
    var pinError by remember { mutableStateOf(false) }
    var unlocked by remember(requirePin) { mutableStateOf(!requirePin) }
    val verifyPin: (String) -> Boolean = onVerifyPin ?: { input -> parentalPin.isNotBlank() && input == parentalPin }

    Surface(color = palette.background, modifier = Modifier.fillMaxSize()) {
        if (!unlocked) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(Icons.Default.VisibilityOff, contentDescription = null, tint = palette.primary, modifier = Modifier.size(48.dp))
                Spacer(Modifier.height(12.dp))
                Text("Gizli Kategori / Kanal Yönetimi", style = MaterialTheme.typography.headlineSmall, color = palette.textPrimary)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = pinInput,
                    onValueChange = {
                        pinInput = it.filter(Char::isDigit).take(8)
                        pinError = false
                    },
                    label = { Text("Ebeveyn PIN") },
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    isError = pinError,
                    singleLine = true,
                    modifier = Modifier.testTag("hidden_pin_input")
                )
                if (pinError) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Hatalı PIN. Tekrar deneyin.",
                        color = palette.danger,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.testTag("hidden_pin_error")
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            if (verifyPin(pinInput)) {
                                pinError = false
                                unlocked = true
                            } else {
                                pinError = true
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                        modifier = Modifier.testTag("hidden_pin_submit_btn")
                    ) { Text("Kilidi Aç") }
                    OutlinedButton(onClick = onClose) { Text("İptal") }
                }
            }
            return@Surface
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .testTag("hidden_mgr_content"),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onClose, modifier = Modifier.testTag("hidden_mgr_back")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Geri", tint = palette.textPrimary)
                    }
                    Text("Gizleme, Kilitleme ve Adlandırma", style = MaterialTheme.typography.headlineSmall, color = palette.textPrimary)
                }
            }

            item {
                Text("KATEGORİ GİZLEME VE KİLİTLEME", style = MaterialTheme.typography.labelLarge, color = palette.primary)
            }
            items(categories.filter { it != "Tümü" && it != "Favoriler" && it != "Son İzlenenler" }.take(80)) { cat ->
                val ov = overrides.firstOrNull { it.targetType == "category" && it.targetKey == cat }
                val isHidden = ov?.isHidden == true
                val isLocked = lockedCategories.any { it.equals(cat, ignoreCase = true) }
                Card(colors = CardDefaults.cardColors(containerColor = palette.surface), shape = RoundedCornerShape(10.dp)) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            ov?.customName?.ifBlank { cat } ?: cat,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (isHidden) palette.textSecondary else palette.textPrimary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { onToggleCategoryHidden(cat, !isHidden) }) {
                                Icon(if (isHidden) Icons.Default.Visibility else Icons.Default.VisibilityOff, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (isHidden) "Göster" else "Gizle")
                            }
                            OutlinedButton(onClick = { onToggleCategoryLocked(cat) }) {
                                Icon(
                                    if (isLocked) Icons.Default.LockOpen else Icons.Default.Lock,
                                    contentDescription = null,
                                    tint = if (isLocked) palette.warning else palette.textPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(if (isLocked) "Kilidi Aç" else "Kilitle")
                            }
                        }
                    }
                }
            }

            if (overrides.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(8.dp))
                    Text("AKTİF ÖZELLEŞTİRMELER (${overrides.size})", style = MaterialTheme.typography.labelLarge, color = palette.primary)
                }
                items(overrides, key = { it.id }) { ov ->
                    var renameDraft by remember(ov.id, ov.customName) { mutableStateOf(ov.customName) }
                    Card(colors = CardDefaults.cardColors(containerColor = palette.surface), shape = RoundedCornerShape(10.dp)) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "${ov.targetType.uppercase()}: ${ov.targetKey} ${if (ov.isHidden) "(Gizli)" else ""}",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = palette.textPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(onClick = { onDeleteOverride(ov.id) }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Sıfırla", tint = palette.danger)
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(
                                    value = renameDraft,
                                    onValueChange = { renameDraft = it },
                                    label = { Text("Özel Görünen Ad") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                Button(
                                    onClick = { onRenameTarget(ov, renameDraft.trim()) },
                                    colors = ButtonDefaults.buttonColors(containerColor = palette.primary)
                                ) { Text("Adlandır") }
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
fun DownloadsScreen(
    downloads: List<DownloadEntity>,
    onClose: () -> Unit,
    onPause: (String) -> Unit,
    onResume: (String) -> Unit,
    onDelete: (String) -> Unit,
    onPlayOffline: (DownloadEntity) -> Unit
) {
    BackHandler { onClose() }
    val palette = LocalKizilkanPalette.current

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
                    IconButton(onClick = onClose, modifier = Modifier.testTag("downloads_back")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Geri", tint = palette.textPrimary)
                    }
                    Text("Çevrimdışı İndirmeler (${downloads.size})", style = MaterialTheme.typography.headlineSmall, color = palette.textPrimary)
                }
            }

            if (downloads.isEmpty()) {
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = palette.surface), shape = RoundedCornerShape(14.dp)) {
                        Column(modifier = Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.Download, contentDescription = null, tint = palette.primary, modifier = Modifier.size(36.dp))
                            Text("Henüz indirilmiş içerik yok", style = MaterialTheme.typography.titleMedium, color = palette.textPrimary)
                            Text("Film veya Dizi detay ekranındaki 'İndir' düğmesiyle çevrimdışı izleyebilirsiniz.", style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
                        }
                    }
                }
            }

            items(downloads, key = { it.id }) { dl ->
                val pct = if (dl.totalBytes > 0L) (dl.downloadedBytes.toFloat() / dl.totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
                val mbDone = dl.downloadedBytes / (1024f * 1024f)
                val mbTotal = dl.totalBytes / (1024f * 1024f)
                Card(colors = CardDefaults.cardColors(containerColor = palette.surface), shape = RoundedCornerShape(12.dp)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(dl.title, style = MaterialTheme.typography.titleSmall, color = palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val statusLabel = when (dl.status) {
                                    "completed" -> "Tamamlandı (${String.format(java.util.Locale.US, "%.1f MB", mbDone)})"
                                    "downloading" -> "İndiriliyor… ${String.format(java.util.Locale.US, "%.1f / %.1f MB", mbDone, mbTotal)}"
                                    "paused" -> "Duraklatıldı (${String.format(java.util.Locale.US, "%.1f MB", mbDone)})"
                                    "failed" -> "Hata: ${dl.errorMessage}"
                                    else -> "Sırada"
                                }
                                Text(
                                    statusLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (dl.status == "failed") palette.danger else palette.textSecondary
                                )
                            }
                            Row {
                                if (dl.status == "completed") {
                                    IconButton(onClick = { onPlayOffline(dl) }, modifier = Modifier.testTag("play_dl_${dl.id}")) {
                                        Icon(Icons.Default.PlayArrow, contentDescription = "Çevrimdışı Oynat", tint = palette.success)
                                    }
                                } else if (dl.status == "downloading") {
                                    IconButton(onClick = { onPause(dl.id) }) {
                                        Icon(Icons.Default.Pause, contentDescription = "Duraklat", tint = palette.warning)
                                    }
                                } else {
                                    IconButton(onClick = { onResume(dl.id) }) {
                                        Icon(Icons.Default.PlayArrow, contentDescription = "Devam Et", tint = palette.primary)
                                    }
                                }
                                IconButton(onClick = { onDelete(dl.id) }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Sil", tint = palette.danger)
                                }
                            }
                        }
                        if (dl.status == "downloading" || dl.status == "paused") {
                            LinearProgressIndicator(
                                progress = { pct },
                                color = palette.primary,
                                trackColor = palette.border,
                                modifier = Modifier.fillMaxWidth().height(6.dp)
                            )
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}
