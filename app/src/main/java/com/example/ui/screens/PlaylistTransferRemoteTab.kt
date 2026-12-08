package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.core.graphics.createBitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.backup.DriveAuthOutcome
import com.example.data.backup.DriveBackupFile
import com.example.data.backup.GoogleDriveBackupClient
import com.example.data.db.PlaylistEntity
import com.example.data.transfer.LanNsdDiscovery
import com.example.data.transfer.PlaylistTransferBundle
import com.example.data.transfer.PlaylistTransferCrypto
import com.example.ui.theme.LocalKizilkanPalette
import com.example.ui.tv.tvFocusSurface
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.launch

/**
 * Generates an offline, crisp high-contrast QR code bitmap using ZXing core.
 */
fun generateQrImageBitmap(content: String, sizePx: Int = 512): ImageBitmap? = runCatching {
    val hints = mapOf(EncodeHintType.MARGIN to 1)
    val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
    val bmp = createBitmap(matrix.width, matrix.height, Bitmap.Config.ARGB_8888)
    val pixels = IntArray(matrix.width * matrix.height)
    for (y in 0 until matrix.height) {
        val offset = y * matrix.width
        for (x in 0 until matrix.width) {
            pixels[offset + x] = if (matrix.get(x, y)) AndroidColor.BLACK else AndroidColor.WHITE
        }
    }
    bmp.setPixels(pixels, 0, matrix.width, 0, 0, matrix.width, matrix.height)
    bmp.asImageBitmap()
}.getOrNull()

@Composable
fun QrCodeCard(
    content: String,
    caption: String,
    modifier: Modifier = Modifier
) {
    val qrBitmap = remember(content) { generateQrImageBitmap(content) }
    val palette = LocalKizilkanPalette.current
    Surface(
        color = Color.White,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(2.dp, palette.primary),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (qrBitmap != null) {
                Image(
                    bitmap = qrBitmap,
                    contentDescription = caption,
                    modifier = Modifier
                        .size(196.dp)
                        .clip(RoundedCornerShape(8.dp))
                )
            } else {
                Box(
                    modifier = Modifier.size(196.dp).background(Color(0xFFEEEEEE)),
                    contentAlignment = Alignment.Center
                ) {
                    Text("QR Hazırlanıyor", color = Color.Black)
                }
            }
            Text(
                text = caption,
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF222222),
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun PlaylistSelectionBlock(
    playlists: List<PlaylistEntity>,
    selectedIds: Set<String>,
    onToggle: (String) -> Unit
) {
    val palette = LocalKizilkanPalette.current
    val transferable = remember(playlists) {
        playlists.filter { it.source in listOf("xtream", "m3u_url", "stalker") }
    }
    if (transferable.isEmpty()) {
        Text(
            text = "Aktarılabilir (Xtream, M3U URL veya MAG) listeniz henüz yok.",
            style = MaterialTheme.typography.bodySmall,
            color = palette.textSecondary
        )
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        transferable.forEach { pl ->
            val checked = pl.id in selectedIds
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .tvFocusSurface(
                        selected = checked,
                        baseBackground = palette.surfaceElevated,
                        onClick = { onToggle(pl.id) }
                    )
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = if (checked) Icons.Default.CheckBox else Icons.Default.CheckBoxOutlineBlank,
                    contentDescription = null,
                    tint = if (checked) palette.primary else palette.textSecondary
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = pl.name,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${pl.source.uppercase()} • ${pl.liveCount} canlı / ${pl.vodCount} film",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.textSecondary
                    )
                }
            }
        }
    }
}

private tailrec fun Context.findTransferActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findTransferActivity()
    else -> null
}

@Composable
fun RemoteTransferTabContent(
    playlists: List<PlaylistEntity>,
    selectedPlaylistIds: Set<String>,
    onTogglePlaylist: (String) -> Unit,
    driveConnected: Boolean,
    driveTransferFiles: List<DriveBackupFile>,
    isDriveBusy: Boolean,
    onDriveAuthorized: (String) -> Unit,
    onRefreshDriveInbox: () -> Unit,
    onSendToDriveInbox: (List<PlaylistEntity>, String) -> Unit,
    onReceiveFromDriveInbox: (DriveBackupFile, String, Boolean, (PlaylistTransferBundle) -> Unit) -> Unit,
    onBundleReadyForConfirm: (PlaylistTransferBundle) -> Unit,
    onShowMessage: (String) -> Unit,
    onDriveAuthFailed: (String, Int?, String?) -> Unit = { msg, _, _ -> onShowMessage(msg) }
) {
    val palette = LocalKizilkanPalette.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    var secretPassphrase by remember { mutableStateOf("") }
    var deleteDriveAfterReceive by remember { mutableStateOf(true) }
    var generatedCode by remember { mutableStateOf("") }
    var incomingCodeInput by remember { mutableStateOf("") }
    var incomingPassphrase by remember { mutableStateOf("") }

    val selectedPlaylists = remember(playlists, selectedPlaylistIds) {
        playlists.filter { it.id in selectedPlaylistIds && it.source in listOf("xtream", "m3u_url", "stalker") }
    }

    val driveAuthLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val act = context.findTransferActivity()
        if (act != null && result.resultCode == Activity.RESULT_OK) {
            GoogleDriveBackupClient.extractTokenFromIntent(act, result.data)
                .onSuccess { token -> onDriveAuthorized(token) }
                .onFailure { err -> onShowMessage(err.message ?: "Google Drive bağlantısı başarısız.") }
        } else {
            onShowMessage("Google Drive yetkilendirmesi iptal edildi.")
        }
    }

    val saveKzlistLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null && generatedCode.isNotBlank()) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use {
                    it.write(generatedCode.toByteArray(Charsets.UTF_8))
                }
                onShowMessage("Şifreli .kzlist dosyası kaydedildi.")
            }.onFailure { onShowMessage("Kaydetme hatası: ${it.message}") }
        }
    }

    val openKzlistLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty().trim()
                incomingCodeInput = text
                onShowMessage(".kzlist dosyası yüklendi. Parolayı girip Çöz & Al'a dokunun.")
            }.onFailure { onShowMessage("Dosya okunamadı: ${it.message}") }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Section 1: Google Drive Encrypted Transfer Inbox (Same Google Account across any network)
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
                        text = "Google Drive Şifreli Gelen Kutusu",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary
                    )
                    if (isDriveBusy) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = palette.primary, strokeWidth = 2.dp)
                    }
                }
                Text(
                    text = "Aynı Wi-Fi'da olmasanız bile aynı Google hesabına bağlı telefon ve TV Box'ınız arasında AES-256-GCM şifreli liste gönderip alabilirsiniz.",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textSecondary
                )

                if (!driveConnected) {
                    Button(
                        onClick = {
                            val act = context.findTransferActivity()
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
                        modifier = Modifier.testTag("transfer_drive_connect_btn")
                    ) {
                        Icon(Icons.Default.CloudUpload, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Google Drive Hesabını Bağla")
                    }
                } else {
                    Text("Gönderilecek Listeler", style = MaterialTheme.typography.labelMedium, color = palette.textSecondary)
                    PlaylistSelectionBlock(playlists, selectedPlaylistIds, onTogglePlaylist)
                    OutlinedTextField(
                        value = secretPassphrase,
                        onValueChange = { secretPassphrase = it },
                        label = { Text("Aktarım Parolası / PIN (en az 4 karakter)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("transfer_drive_pass_input")
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { onSendToDriveInbox(selectedPlaylists, secretPassphrase) },
                            enabled = !isDriveBusy && selectedPlaylists.isNotEmpty() && secretPassphrase.trim().length >= 4,
                            colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                            modifier = Modifier.weight(1f).testTag("transfer_drive_send_btn")
                        ) {
                            Icon(Icons.Default.CloudUpload, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Drive'a Gönder")
                        }
                        OutlinedButton(
                            onClick = onRefreshDriveInbox,
                            enabled = !isDriveBusy,
                            modifier = Modifier.testTag("transfer_drive_refresh_btn")
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("Gelenleri Tara")
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Alındıktan sonra Drive'dan sil", style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
                        Switch(checked = deleteDriveAfterReceive, onCheckedChange = { deleteDriveAfterReceive = it })
                    }

                    if (driveTransferFiles.isNotEmpty()) {
                        HorizontalDivider(color = palette.border)
                        Text("Gelen Şifreli Paketler (almak için dokunun)", style = MaterialTheme.typography.labelSmall, color = palette.primary)
                        driveTransferFiles.forEach { file ->
                            Surface(
                                color = palette.surfaceElevated,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = !isDriveBusy && secretPassphrase.trim().length >= 4) {
                                        onReceiveFromDriveInbox(file, secretPassphrase, deleteDriveAfterReceive, onBundleReadyForConfirm)
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Default.CloudDownload, contentDescription = null, tint = palette.primary)
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(file.name, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(file.modifiedTime.take(16).replace('T', ' '), style = MaterialTheme.typography.labelSmall, color = palette.textSecondary)
                                    }
                                    Text("Al", color = palette.primary, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Section 2: Zero-Account Encrypted Share Code (KZK1:...) & .kzlist File
        Card(
            colors = CardDefaults.cardColors(containerColor = palette.surface),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, palette.border)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Hesapsız Uzaktan Paylaşım (KZK1 Kodu & .kzlist)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = palette.textPrimary
                )
                Text(
                    text = "Farklı bir kişiye veya hesapsız cihaza WhatsApp, Telegram ya da e-posta üzerinden şifreli kod/dosya gönderin.",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textSecondary
                )

                if (!driveConnected) {
                    PlaylistSelectionBlock(playlists, selectedPlaylistIds, onTogglePlaylist)
                    OutlinedTextField(
                        value = secretPassphrase,
                        onValueChange = { secretPassphrase = it },
                        label = { Text("Şifreleme Parolası / PIN (en az 4 karakter)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Button(
                    onClick = {
                        runCatching {
                            val bundle = PlaylistTransferCrypto.fromPlaylists(
                                selectedPlaylists,
                                LanNsdDiscovery.friendlyDeviceName()
                            )
                            generatedCode = PlaylistTransferCrypto.encryptToCode(bundle, secretPassphrase)
                            onShowMessage("${bundle.items.size} liste şifrelendi; kopyalayabilir veya paylaşabilirsiniz.")
                        }.onFailure { onShowMessage(it.message ?: "Şifreleme hatası") }
                    },
                    enabled = selectedPlaylists.isNotEmpty() && secretPassphrase.trim().length >= 4,
                    colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                    modifier = Modifier.fillMaxWidth().testTag("transfer_generate_code_btn")
                ) {
                    Icon(Icons.Default.Key, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Şifreli Aktarım Kodu (KZK1) Oluştur")
                }

                if (generatedCode.isNotBlank()) {
                    Surface(
                        color = palette.surfaceElevated,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = generatedCode.take(120) + if (generatedCode.length > 120) "…" else "",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.textPrimary,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(generatedCode))
                                onShowMessage("Şifreli kod panoya kopyalandı.")
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Kopyala")
                        }
                        OutlinedButton(
                            onClick = {
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "KIZILKAN Player Şifreli Liste")
                                    putExtra(Intent.EXTRA_TEXT, generatedCode)
                                }
                                context.startActivity(Intent.createChooser(intent, "Şifreli Kodu Paylaş"))
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Paylaş")
                        }
                        OutlinedButton(
                            onClick = { saveKzlistLauncher.launch("kizilkan-listeler.kzlist") },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(".kzlist")
                        }
                    }
                }

                HorizontalDivider(color = palette.border, modifier = Modifier.padding(vertical = 4.dp))
                Text("Şifreli Kod veya .kzlist Dosyası ile Al", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                OutlinedTextField(
                    value = incomingCodeInput,
                    onValueChange = { incomingCodeInput = it },
                    label = { Text("KZK1:... kodunu yapıştırın") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth().testTag("transfer_import_code_input")
                )
                OutlinedTextField(
                    value = incomingPassphrase,
                    onValueChange = { incomingPassphrase = it },
                    label = { Text("Çözme Parolası / PIN") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("transfer_import_pass_input")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { openKzlistLauncher.launch(arrayOf("*/*")) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.FileOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(".kzlist Seç")
                    }
                    Button(
                        onClick = {
                            runCatching {
                                val bundle = PlaylistTransferCrypto.decryptFromCode(incomingCodeInput, incomingPassphrase)
                                onBundleReadyForConfirm(bundle)
                            }.onFailure { onShowMessage(it.message ?: "Kod çözülemedi") }
                        },
                        enabled = incomingCodeInput.isNotBlank() && incomingPassphrase.trim().length >= 4,
                        colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                        modifier = Modifier.weight(1f).testTag("transfer_decrypt_code_btn")
                    ) {
                        Text("Çöz ve Önizle")
                    }
                }
            }
        }
    }
}
