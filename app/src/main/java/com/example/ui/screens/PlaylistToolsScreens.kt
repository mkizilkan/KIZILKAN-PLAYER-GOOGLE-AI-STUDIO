package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.db.ChannelOverrideEntity
import com.example.data.db.DownloadEntity
import com.example.data.db.PlaylistEntity
import com.example.data.iptv.ServerCodeResolver
import com.example.data.net.HttpClients
import com.example.ui.theme.LocalKizilkanPalette
import com.example.ui.tv.RemoteKeyDispatcher

@Composable
fun EditPlaylistScreen(
    playlist: PlaylistEntity,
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
    val backupHosts = remember(playlist.id) {
        mutableStateListOf<String>().apply { addAll(ServerCodeResolver.parseBackupHosts(playlist.backupHostsJson)) }
    }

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
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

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
    onRunHealthCheck: () -> Unit
) {
    BackHandler { onClose() }
    val palette = LocalKizilkanPalette.current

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
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onClose, modifier = Modifier.testTag("playlist_select_back")) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Geri", tint = palette.textPrimary)
                        }
                        Text("Kayıtlı Listelerim", style = MaterialTheme.typography.headlineSmall, color = palette.textPrimary)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onRunHealthCheck, modifier = Modifier.testTag("playlist_health_btn")) {
                            Icon(Icons.Default.HealthAndSafety, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("Sağlık")
                        }
                        Button(
                            onClick = onAddNew,
                            colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                            modifier = Modifier.testTag("playlist_select_add_btn")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("Ekle")
                        }
                    }
                }
            }

            if (playlists.isEmpty()) {
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = palette.surface), shape = RoundedCornerShape(14.dp)) {
                        Column(modifier = Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Henüz kayıtlı liste yok", style = MaterialTheme.typography.titleMedium, color = palette.textPrimary)
                            Text("Xtream, M3U, MAG veya Sunucu Kodu ekleyerek başlayın.", style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
                        }
                    }
                }
            }

            items(playlists, key = { it.id }) { pl ->
                val isSelected = pl.id == activePlaylistId
                val backupCount = ServerCodeResolver.parseBackupHosts(pl.backupHostsJson).size
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (isSelected) palette.primarySoft else palette.surface
                    ),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(pl.name, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (isSelected) {
                                        Icon(Icons.Default.CheckCircle, contentDescription = "Aktif", tint = palette.primary, modifier = Modifier.size(18.dp))
                                    }
                                }
                                Text(
                                    "${pl.source.uppercase()} • ${pl.liveCount} Canlı • ${pl.vodCount} Film • ${pl.seriesCount} Dizi",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.textSecondary
                                )
                                val meta = buildList {
                                    if (pl.expDate.isNotBlank()) add("Bitiş: ${pl.expDate}")
                                    if (pl.maxConnections > 0) add("Bağlantı: ${pl.activeConnections}/${pl.maxConnections}")
                                    if (backupCount > 0) add("+$backupCount Yedek DNS")
                                }.joinToString(" • ")
                                if (meta.isNotBlank()) {
                                    Text(meta, style = MaterialTheme.typography.labelSmall, color = palette.primary)
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    onSelect(pl.id)
                                    onClose()
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                                modifier = Modifier.testTag("select_pl_${pl.id}")
                            ) {
                                Text(if (isSelected) "Aktif" else "Seç")
                            }
                            OutlinedButton(onClick = { onEdit(pl) }) {
                                Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Düzenle")
                            }
                            OutlinedButton(onClick = { onRefresh(pl) }) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Yenile")
                            }
                            IconButton(onClick = { onDelete(pl.id) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Sil", tint = palette.danger)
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
fun HiddenManagerScreen(
    overrides: List<ChannelOverrideEntity>,
    categories: List<String>,
    parentalPin: String,
    onClose: () -> Unit,
    onToggleCategoryHidden: (String, Boolean) -> Unit,
    onRenameTarget: (ChannelOverrideEntity, String) -> Unit,
    onDeleteOverride: (String) -> Unit
) {
    BackHandler { onClose() }
    val palette = LocalKizilkanPalette.current
    var pinInput by remember { mutableStateOf("") }
    var unlocked by remember(parentalPin) { mutableStateOf(parentalPin.isBlank()) }

    Surface(color = palette.background, modifier = Modifier.fillMaxSize()) {
        if (!unlocked) {
            Column(
                modifier = Modifier.fillMaxSize().padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(Icons.Default.VisibilityOff, contentDescription = null, tint = palette.primary, modifier = Modifier.size(48.dp))
                Spacer(Modifier.height(12.dp))
                Text("Gizli Kategori / Kanal Yönetimi", style = MaterialTheme.typography.headlineSmall, color = palette.textPrimary)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = pinInput,
                    onValueChange = { pinInput = it },
                    label = { Text("Ebeveyn PIN") },
                    singleLine = true
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = { if (pinInput == parentalPin) unlocked = true },
                        colors = ButtonDefaults.buttonColors(containerColor = palette.primary)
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
                .padding(horizontal = 20.dp),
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
                    Text("Gizleme ve Yeniden Adlandırma", style = MaterialTheme.typography.headlineSmall, color = palette.textPrimary)
                }
            }

            item {
                Text("KATEGORİ GİZLEME", style = MaterialTheme.typography.labelLarge, color = palette.primary)
            }
            items(categories.filter { it != "Tümü" && it != "Favoriler" && it != "Son İzlenenler" }.take(80)) { cat ->
                val ov = overrides.firstOrNull { it.targetType == "category" && it.targetKey == cat }
                val isHidden = ov?.isHidden == true
                Card(colors = CardDefaults.cardColors(containerColor = palette.surface), shape = RoundedCornerShape(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            ov?.customName?.ifBlank { cat } ?: cat,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (isHidden) palette.textSecondary else palette.textPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(onClick = { onToggleCategoryHidden(cat, !isHidden) }) {
                            Icon(if (isHidden) Icons.Default.Visibility else Icons.Default.VisibilityOff, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (isHidden) "Göster" else "Gizle")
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
                                    "completed" -> "Tamamlandı (${String.format("%.1f MB", mbDone)})"
                                    "downloading" -> "İndiriliyor… ${String.format("%.1f / %.1f MB", mbDone, mbTotal)}"
                                    "paused" -> "Duraklatıldı (${String.format("%.1f MB", mbDone)})"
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
