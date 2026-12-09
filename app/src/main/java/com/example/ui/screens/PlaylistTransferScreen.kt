package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.unit.sp
import com.example.data.backup.DriveBackupFile
import com.example.data.db.PlaylistEntity
import com.example.data.transfer.DiscoveredLanPeer
import com.example.data.transfer.LanHostInfo
import com.example.data.transfer.LanNsdDiscovery
import com.example.data.transfer.LanTransferClient
import com.example.data.transfer.LanTransferMode
import com.example.data.transfer.LanTransferServer
import com.example.data.transfer.PlaylistTransferBundle
import com.example.data.transfer.PlaylistTransferCrypto
import com.example.data.transfer.PlaylistTransferItem
import com.example.ui.theme.LocalKizilkanPalette
import com.example.ui.tv.RemoteKeyDispatcher
import com.example.ui.tv.tvFocusSurface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class TransferTab(val label: String) {
    WIFI_RECEIVE("Wi-Fi Al (QR)"),
    WIFI_SEND("Wi-Fi Gönder"),
    REMOTE("Uzaktan (Drive & Kod)")
}

/**
 * Unified Phone <-> TV Box Playlist Transfer Hub:
 * 1) Same Wi-Fi Receive: Ephemeral HTTP server + mDNS advertisement + offline QR + 4-digit PIN + Mobile Web Form.
 * 2) Same Wi-Fi Send: Auto-discovered mDNS peers + manual IP:Port + push to peer OR host SEND QR for phone pull.
 * 3) Remote Internet: Google Drive AES-256-GCM Inbox + zero-account KZK1 / .kzlist encrypted share code.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlaylistTransferScreen(
    playlists: List<PlaylistEntity>,
    driveConnected: Boolean,
    driveTransferFiles: List<DriveBackupFile>,
    isDriveBusy: Boolean,
    onClose: () -> Unit,
    onImportTransferredItems: (List<PlaylistTransferItem>) -> Unit,
    onDriveAuthorized: (String) -> Unit,
    onRefreshDriveInbox: () -> Unit,
    onSendToDriveInbox: (List<PlaylistEntity>, String) -> Unit,
    onReceiveFromDriveInbox: (DriveBackupFile, String, Boolean, (PlaylistTransferBundle) -> Unit) -> Unit,
    onShowMessage: (String) -> Unit,
    onDriveAuthFailed: (String, Int?, String?) -> Unit = { msg, _, _ -> onShowMessage(msg) }
) {
    BackHandler { onClose() }
    val palette = LocalKizilkanPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val deviceName = remember { LanNsdDiscovery.friendlyDeviceName() }

    var activeTab by remember { mutableStateOf(TransferTab.WIFI_RECEIVE) }
    var selectedPlaylistIds by remember(playlists) {
        mutableStateOf(
            playlists
                .filter { it.source in listOf("xtream", "m3u_url", "stalker") }
                .map { it.id }
                .toSet()
        )
    }

    // Pending incoming bundle awaiting explicit user confirmation
    var pendingConfirmBundle by remember { mutableStateOf<PlaylistTransferBundle?>(null) }

    // Active LAN server & NSD discovery
    val nsd = remember(context) { LanNsdDiscovery(context) }
    val discoveredPeers by nsd.peers.collectAsState()
    var activeServer by remember { mutableStateOf<LanTransferServer?>(null) }
    var hostInfo by remember { mutableStateOf<LanHostInfo?>(null) }
    var hostPin by remember { mutableStateOf("") }
    var remainingSec by remember { mutableIntStateOf(0) }

    // Client send/pull fields
    var selectedPeer by remember { mutableStateOf<DiscoveredLanPeer?>(null) }
    var manualAddress by remember { mutableStateOf("") }
    var targetPin by remember { mutableStateOf("") }
    var isTransferBusy by remember { mutableStateOf(false) }

    fun stopServer() {
        activeServer?.stop()
        activeServer = null
        hostInfo = null
        hostPin = ""
        remainingSec = 0
        nsd.unregisterService()
    }

    fun startLanHost(mode: LanTransferMode, outgoing: PlaylistTransferBundle? = null) {
        stopServer()
        scope.launch {
            runCatching {
                val server = LanTransferServer(
                    deviceName = deviceName,
                    mode = mode,
                    outgoingBundle = outgoing,
                    onReceivedBundle = { bundle ->
                        scope.launch(Dispatchers.Main) {
                            pendingConfirmBundle = bundle
                            onShowMessage("${bundle.senderDevice} cihazından ${bundle.items.size} liste geldi!")
                        }
                    },
                    onPinRotated = { newPin, reason ->
                        scope.launch(Dispatchers.Main) {
                            hostPin = newPin
                            onShowMessage(reason)
                        }
                    }
                )
                val info = withContext(Dispatchers.IO) { server.start() }
                activeServer = server
                hostInfo = info
                hostPin = info.pin
                remainingSec = ((info.expiresAtMs - System.currentTimeMillis()) / 1000L).toInt().coerceAtLeast(0)
                nsd.registerService(deviceName, mode, info.port)
            }.onFailure { err ->
                onShowMessage("Yerel sunucu başlatılamadı: ${err.message}")
            }
        }
    }

    // Lifecycle cleanup
    DisposableEffect(Unit) {
        RemoteKeyDispatcher.isTextInputFocused = true
        onDispose {
            RemoteKeyDispatcher.isTextInputFocused = false
            activeServer?.stop()
            nsd.stopAll()
        }
    }

    // Manage LAN host/discovery cleanly per tab
    LaunchedEffect(activeTab) {
        when (activeTab) {
            TransferTab.WIFI_RECEIVE -> {
                nsd.stopDiscovery()
                startLanHost(LanTransferMode.RECEIVE)
            }
            TransferTab.WIFI_SEND -> {
                stopServer()
                nsd.startDiscovery()
            }
            TransferTab.REMOTE -> {
                stopServer()
                nsd.stopDiscovery()
                if (driveConnected) onRefreshDriveInbox()
            }
        }
    }

    // 1-second session TTL countdown
    LaunchedEffect(hostInfo) {
        val info = hostInfo ?: return@LaunchedEffect
        while (true) {
            val left = ((info.expiresAtMs - System.currentTimeMillis()) / 1000L).toInt()
            if (left <= 0) {
                remainingSec = 0
                stopServer()
                onShowMessage("5 dakikalık yerel aktarım oturumu sona erdi.")
                break
            }
            remainingSec = left
            delay(1000L)
        }
    }

    val togglePlaylistSelection: (String) -> Unit = { id ->
        selectedPlaylistIds = if (id in selectedPlaylistIds) selectedPlaylistIds - id else selectedPlaylistIds + id
    }

    Surface(
        color = palette.background,
        modifier = Modifier
            .fillMaxSize()
            .testTag("playlist_transfer_screen")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
        ) {
            // Top Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.surface)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(onClick = onClose, modifier = Modifier.testTag("transfer_back_btn")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Geri", tint = palette.textPrimary)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Telefon ↔ TV Liste Aktarımı",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary
                    )
                    Text(
                        text = "Aynı Wi-Fi (QR / Web Formu) & Uzaktan Şifreli Gönderim",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Tab selector row
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TransferTab.entries.forEach { tab ->
                    FilterChip(
                        selected = activeTab == tab,
                        onClick = { activeTab = tab },
                        leadingIcon = {
                            val icon = when (tab) {
                                TransferTab.WIFI_RECEIVE -> Icons.Default.QrCode2
                                TransferTab.WIFI_SEND -> Icons.Default.Wifi
                                TransferTab.REMOTE -> Icons.Default.CloudSync
                            }
                            Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = { Text(tab.label, maxLines = 1) },
                        modifier = Modifier.testTag("transfer_tab_${tab.name.lowercase()}")
                    )
                }
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Pending confirmation banner if playlists arrived
                pendingConfirmBundle?.let { bundle ->
                    item {
                        IncomingTransferConfirmCard(
                            bundle = bundle,
                            onApprove = {
                                onImportTransferredItems(bundle.items)
                                pendingConfirmBundle = null
                            },
                            onReject = {
                                pendingConfirmBundle = null
                                onShowMessage("Gelen aktarım reddedildi.")
                            }
                        )
                    }
                }

                when (activeTab) {
                    TransferTab.WIFI_RECEIVE -> {
                        item {
                            LanHostStatusCard(
                                title = "Bu Cihaza Liste Al (Aynı Wi-Fi)",
                                subtitle = "Telefon kameranızla QR okutarak tarayıcıdan (uygulama gerekmez) veya başka bir KIZILKAN Player cihazından doğrudan liste gönderin.",
                                hostInfo = hostInfo,
                                currentPin = hostPin,
                                remainingSec = remainingSec,
                                onRestart = { startLanHost(LanTransferMode.RECEIVE) }
                            )
                        }
                    }

                    TransferTab.WIFI_SEND -> {
                        item {
                            // 1) Discovered peers + manual IP:Port
                            Card(
                                colors = CardDefaults.cardColors(containerColor = palette.surface),
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.dp, palette.border)
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Yakındaki Cihazlar (Aynı Wi-Fi)",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = palette.textPrimary
                                        )
                                        OutlinedButton(onClick = { nsd.startDiscovery() }) {
                                            Icon(Icons.Default.Refresh, null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Tara")
                                        }
                                    }

                                    if (discoveredPeers.isEmpty()) {
                                        Text(
                                            text = "Aynı Wi-Fi'da alıcı/paylaşımcı cihaz bekleniyor… Hedef TV veya telefonda 'Wi-Fi Al' sekmesini açın ya da aşağıya IP:Port yazın.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = palette.textSecondary
                                        )
                                    } else {
                                        discoveredPeers.forEach { peer ->
                                            val isSelected = selectedPeer?.host == peer.host && selectedPeer?.port == peer.port
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .tvFocusSurface(
                                                        selected = isSelected,
                                                        baseBackground = palette.surfaceElevated,
                                                        onClick = {
                                                            selectedPeer = peer
                                                            manualAddress = "${peer.host}:${peer.port}"
                                                        }
                                                    )
                                                    .padding(12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Icon(Icons.Default.Devices, null, tint = palette.primary)
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(peer.displayName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                                                    Text(
                                                        text = "${peer.host}:${peer.port} • " +
                                                            if (peer.mode == LanTransferMode.SEND) "Liste Paylaşıyor (Çekilebilir)" else "Alıcı Modunda",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = palette.textSecondary
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    OutlinedTextField(
                                        value = manualAddress,
                                        onValueChange = { manualAddress = it },
                                        label = { Text("Hedef Adres (IP:Port — örn. 192.168.1.42:8765)") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth().testTag("transfer_manual_address")
                                    )
                                    OutlinedTextField(
                                        value = targetPin,
                                        onValueChange = { targetPin = it.filter(Char::isDigit).take(4) },
                                        label = { Text("Hedef Cihazdaki 4 Haneli PIN") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth().testTag("transfer_target_pin")
                                    )

                                    Text("Gönderilecek Listeler", style = MaterialTheme.typography.labelMedium, color = palette.textSecondary)
                                    PlaylistSelectionBlock(playlists, selectedPlaylistIds, togglePlaylistSelection)

                                    val selectedList = playlists.filter {
                                        it.id in selectedPlaylistIds && it.source in listOf("xtream", "m3u_url", "stalker")
                                    }

                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                        Button(
                                            onClick = {
                                                val parsed = parseHostPort(manualAddress)
                                                if (parsed == null) {
                                                    onShowMessage("Geçerli bir IP:Port adresi girin veya cihaz seçin.")
                                                    return@Button
                                                }
                                                isTransferBusy = true
                                                scope.launch {
                                                    runCatching {
                                                        val bundle = PlaylistTransferCrypto.fromPlaylists(selectedList, deviceName)
                                                        LanTransferClient.pushToPeer(parsed.first, parsed.second, targetPin, bundle)
                                                    }.onSuccess { msg ->
                                                        onShowMessage(msg)
                                                    }.onFailure { err ->
                                                        onShowMessage(err.message ?: "Gönderim başarısız")
                                                    }
                                                    isTransferBusy = false
                                                }
                                            },
                                            enabled = !isTransferBusy && selectedList.isNotEmpty() && manualAddress.contains(":") && targetPin.length == 4,
                                            colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                                            modifier = Modifier.weight(1f).testTag("transfer_lan_push_btn")
                                        ) {
                                            Icon(Icons.AutoMirrored.Filled.Send, null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Cihaza Gönder")
                                        }

                                        OutlinedButton(
                                            onClick = {
                                                val parsed = parseHostPort(manualAddress)
                                                if (parsed == null) {
                                                    onShowMessage("Geçerli bir IP:Port adresi girin veya cihaz seçin.")
                                                    return@OutlinedButton
                                                }
                                                isTransferBusy = true
                                                scope.launch {
                                                    runCatching {
                                                        LanTransferClient.pullFromPeer(parsed.first, parsed.second, targetPin)
                                                    }.onSuccess { bundle ->
                                                        pendingConfirmBundle = bundle
                                                        onShowMessage("${bundle.items.size} liste çekildi; aşağıdan onaylayın.")
                                                    }.onFailure { err ->
                                                        onShowMessage(err.message ?: "Alım başarısız")
                                                    }
                                                    isTransferBusy = false
                                                }
                                            },
                                            enabled = !isTransferBusy && manualAddress.contains(":") && targetPin.length == 4,
                                            modifier = Modifier.weight(1f).testTag("transfer_lan_pull_btn")
                                        ) {
                                            Icon(Icons.Default.Download, null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Cihazdan Çek")
                                        }
                                    }
                                }
                            }
                        }

                        item {
                            // 2) Host SEND QR (e.g. TV -> Phone)
                            val selectedList = playlists.filter {
                                it.id in selectedPlaylistIds && it.source in listOf("xtream", "m3u_url", "stalker")
                            }
                            if (hostInfo != null && hostInfo?.mode == LanTransferMode.SEND) {
                                LanHostStatusCard(
                                    title = "Bu Cihazdan Paylaşım Açık (TV → Telefon)",
                                    subtitle = "Diğer cihazda 'Wi-Fi Gönder → Cihazdan Çek' ile veya telefon kamerasıyla QR okutup .kzlist indirerek listeleri alabilirsiniz.",
                                    hostInfo = hostInfo,
                                    currentPin = hostPin,
                                    remainingSec = remainingSec,
                                    onRestart = {
                                        val bundle = PlaylistTransferCrypto.fromPlaylists(selectedList, deviceName)
                                        startLanHost(LanTransferMode.SEND, bundle)
                                    }
                                )
                            } else {
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = palette.surface),
                                    shape = RoundedCornerShape(16.dp),
                                    border = BorderStroke(1.dp, palette.border)
                                ) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = "TV'den Telefona Paylaşım QR'ı Aç",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = palette.textPrimary
                                        )
                                        Text(
                                            text = "Yukarıda seçili listeleri bu cihazdan QR + 4 haneli PIN ile paylaşıma açarak telefonunuza tek tıkla çekebilirsiniz.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = palette.textSecondary
                                        )
                                        OutlinedButton(
                                            onClick = {
                                                val bundle = PlaylistTransferCrypto.fromPlaylists(selectedList, deviceName)
                                                startLanHost(LanTransferMode.SEND, bundle)
                                            },
                                            enabled = selectedList.isNotEmpty(),
                                            modifier = Modifier.fillMaxWidth().testTag("transfer_host_send_qr_btn")
                                        ) {
                                            Icon(Icons.Default.QrCode2, null)
                                            Spacer(Modifier.width(8.dp))
                                            Text("Seçili ${selectedList.size} Liste için Paylaşım QR'ı Başlat")
                                        }
                                    }
                                }
                            }
                        }
                    }

                    TransferTab.REMOTE -> {
                        item {
                            RemoteTransferTabContent(
                                playlists = playlists,
                                selectedPlaylistIds = selectedPlaylistIds,
                                onTogglePlaylist = togglePlaylistSelection,
                                driveConnected = driveConnected,
                                driveTransferFiles = driveTransferFiles,
                                isDriveBusy = isDriveBusy,
                                onDriveAuthorized = onDriveAuthorized,
                                onRefreshDriveInbox = onRefreshDriveInbox,
                                onSendToDriveInbox = onSendToDriveInbox,
                                onReceiveFromDriveInbox = onReceiveFromDriveInbox,
                                onBundleReadyForConfirm = { bundle -> pendingConfirmBundle = bundle },
                                onShowMessage = onShowMessage,
                                onDriveAuthFailed = onDriveAuthFailed
                            )
                        }
                    }
                }

                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }
}

@Composable
private fun LanHostStatusCard(
    title: String,
    subtitle: String,
    hostInfo: LanHostInfo?,
    currentPin: String,
    remainingSec: Int,
    onRestart: () -> Unit
) {
    val palette = LocalKizilkanPalette.current
    Card(
        colors = CardDefaults.cardColors(containerColor = palette.surface),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, palette.border)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = palette.textPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)

            if (hostInfo == null) {
                Button(
                    onClick = onRestart,
                    colors = ButtonDefaults.buttonColors(containerColor = palette.primary)
                ) {
                    Text("Yerel Wi-Fi Oturumu Başlat")
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    QrCodeCard(
                        content = hostInfo.url,
                        caption = hostInfo.url
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("4 HANELİ GÜVENLİK PIN'İ", style = MaterialTheme.typography.labelSmall, color = palette.textSecondary)
                        Text(
                            text = currentPin.chunked(1).joinToString(" "),
                            fontSize = 36.sp,
                            fontWeight = FontWeight.Black,
                            color = palette.primary,
                            modifier = Modifier.testTag("transfer_host_pin")
                        )
                        Surface(
                            color = palette.surfaceElevated,
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("Yerel Adres", style = MaterialTheme.typography.labelSmall, color = palette.textSecondary)
                                Text(hostInfo.url, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                                val min = remainingSec / 60
                                val sec = remainingSec % 60
                                Text(
                                    text = "Kalan süre: %02d:%02d".format(min, sec),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.primary
                                )
                            }
                        }
                        OutlinedButton(onClick = onRestart) {
                            Icon(Icons.Default.Refresh, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Yeni PIN / Yenile")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun IncomingTransferConfirmCard(
    bundle: PlaylistTransferBundle,
    onApprove: () -> Unit,
    onReject: () -> Unit
) {
    val palette = LocalKizilkanPalette.current
    Card(
        colors = CardDefaults.cardColors(containerColor = palette.primarySoft),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(2.dp, palette.primary),
        modifier = Modifier.testTag("transfer_confirm_card")
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.CheckCircle, null, tint = palette.primary)
                Text(
                    text = "${bundle.senderDevice} → ${bundle.items.size} Oynatma Listesi Geldi",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = palette.textPrimary
                )
            }
            bundle.items.forEach { item ->
                Surface(color = palette.surface, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(item.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                        val endpoint = if (item.source == "stalker") "${item.stalkerPortal} (${item.stalkerMac})" else item.url
                        Text("${item.source.uppercase()} • $endpoint", style = MaterialTheme.typography.labelSmall, color = palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = onApprove,
                    colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                    modifier = Modifier.weight(1f).testTag("transfer_approve_import_btn")
                ) {
                    Text("Listeleri İçe Aktar")
                }
                OutlinedButton(
                    onClick = onReject,
                    modifier = Modifier.weight(1f).testTag("transfer_reject_import_btn")
                ) {
                    Text("Vazgeç")
                }
            }
        }
    }
}

private fun parseHostPort(raw: String): Pair<String, Int>? {
    val cleaned = raw.trim()
        .removePrefix("http://")
        .removePrefix("https://")
        .substringBefore("/")
    val colon = cleaned.lastIndexOf(':')
    if (colon <= 0) return null
    val host = cleaned.substring(0, colon).trim()
    val port = cleaned.substring(colon + 1).trim().toIntOrNull() ?: return null
    if (host.isBlank() || port !in 1..65535) return null
    return host to port
}
