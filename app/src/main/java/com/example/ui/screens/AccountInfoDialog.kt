package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.example.data.db.PlaylistEntity
import com.example.data.iptv.PlaylistExpiry
import com.example.data.iptv.ServerCodeBinding
import com.example.data.iptv.ServerCodeResolver
import com.example.data.net.HttpClients
import com.example.ui.theme.LocalKizilkanPalette
import kotlinx.coroutines.launch
import java.net.URLEncoder
import java.text.NumberFormat
import java.util.Locale

@Composable
fun AccountInfoDialog(
    playlist: PlaylistEntity,
    onTestConnection: suspend (PlaylistEntity) -> Pair<Boolean, String>,
    onShowMessage: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalKizilkanPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val numberFormat = remember { NumberFormat.getIntegerInstance(Locale.forLanguageTag("tr-TR")) }
    val sourceUi = playlistSourceUi(playlist.source, palette)
    val backupCount = remember(playlist.backupHostsJson) {
        ServerCodeResolver.parseBackupHosts(playlist.backupHostsJson).size
    }
    val binding = remember(playlist.serverCodeSourcesJson) {
        ServerCodeBinding.fromJson(playlist.serverCodeSourcesJson)
    }
    val headers = remember(playlist.customHeadersJson) {
        HttpClients.parseHeadersMap(playlist.customHeadersJson)
    }
    val effectiveUa = headers["User-Agent"]?.ifBlank { null } ?: binding?.userAgent?.ifBlank { null }.orEmpty()

    val expMs = remember(playlist.expDate) { PlaylistExpiry.parseMs(playlist.expDate) }
    val expUnlimited = remember(playlist.expDate) { PlaylistExpiry.isUnlimited(playlist.expDate) }
    val (expiryLabel, expiryColor) = when {
        expMs != null -> {
            val days = PlaylistExpiry.remainingDays(expMs)
            val dateStr = PlaylistExpiry.formatDateTr(expMs)
            when {
                days <= 0 -> "Süresi Doldu ($dateStr)" to palette.danger
                days <= 7 -> "$dateStr ($days gün kaldı)" to palette.warning
                else -> "$dateStr ($days gün kaldı)" to Color(0xFF4CAF50)
            }
        }
        expUnlimited -> "Sınırsız" to Color(0xFF4CAF50)
        playlist.expDate.isNotBlank() -> playlist.expDate.trim() to palette.textPrimary
        else -> "Bilinmiyor" to palette.textSecondary
    }

    val m3uExportUrl = remember(playlist.id, playlist.url, playlist.username, playlist.password) {
        if (playlist.source == "xtream" && playlist.url.isNotBlank() && playlist.username.isNotBlank()) {
            val base = HttpClients.normalizeBaseUrl(playlist.url)
            val u = URLEncoder.encode(playlist.username, "UTF-8")
            val p = URLEncoder.encode(playlist.password, "UTF-8")
            "$base/get.php?username=$u&password=$p&type=m3u_plus&output=ts"
        } else ""
    }

    var isTesting by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(sourceUi.icon, contentDescription = null, tint = sourceUi.tint, modifier = Modifier.size(22.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        playlist.name,
                        color = palette.textPrimary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        sourceUi.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = sourceUi.tint
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                InfoMetricRow("Durum", playlist.status.ifBlank { "Active" }, palette.textPrimary)
                InfoMetricRow("Bitiş Tarihi", expiryLabel, expiryColor)
                if (playlist.maxConnections > 0) {
                    InfoMetricRow("Bağlantılar", "${playlist.activeConnections} / ${playlist.maxConnections}", palette.textPrimary)
                }
                InfoMetricRow(
                    "İçerik",
                    "${numberFormat.format(playlist.liveCount)} Canlı • ${numberFormat.format(playlist.vodCount)} Film • ${numberFormat.format(playlist.seriesCount)} Dizi",
                    palette.textPrimary
                )
                HorizontalDivider(color = palette.border)
                val primaryHost = if (playlist.source == "stalker") playlist.stalkerPortal else playlist.url
                if (primaryHost.isNotBlank()) {
                    InfoMetricRow("Sunucu / Portal", primaryHost, palette.textSecondary)
                }
                if (playlist.source == "stalker" && playlist.stalkerMac.isNotBlank()) {
                    InfoMetricRow("MAC Adresi", "${playlist.stalkerMac} (${playlist.stalkerProfile.ifBlank { "MAG254" }})", palette.textSecondary)
                }
                if (backupCount > 0) {
                    InfoMetricRow("Yedek DNS", "$backupCount yedek adres kayıtlı", palette.primary)
                }
                if (binding != null) {
                    val codeLabel = binding.code.ifBlank { binding.panelName }
                    if (codeLabel.isNotBlank()) {
                        InfoMetricRow("Bağlı Panel / Kod", "${binding.panelName} (${codeLabel})", palette.textSecondary)
                    }
                }
                if (effectiveUa.isNotBlank()) {
                    InfoMetricRow("User-Agent", effectiveUa, palette.textSecondary)
                }

                if (m3uExportUrl.isNotBlank()) {
                    HorizontalDivider(color = palette.border)
                    Text("Xtream M3U Linki", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                    Surface(
                        color = palette.surfaceElevated,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, palette.border)
                    ) {
                        Text(
                            text = m3uExportUrl,
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.textSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth().padding(10.dp)
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("M3U URL", m3uExportUrl))
                            onShowMessage("M3U bağlantısı panoya kopyalandı.")
                        },
                        modifier = Modifier.fillMaxWidth().testTag("account_info_copy_m3u")
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("M3U Linkini Kopyala")
                    }
                }

                HorizontalDivider(color = palette.border)
                Button(
                    onClick = {
                        isTesting = true
                        testResult = null
                        scope.launch {
                            testResult = onTestConnection(playlist)
                            isTesting = false
                        }
                    },
                    enabled = !isTesting,
                    colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                    modifier = Modifier.fillMaxWidth().testTag("account_info_test_btn")
                ) {
                    if (isTesting) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("Bağlantı Test Ediliyor…")
                    } else {
                        Icon(Icons.Default.NetworkCheck, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Hızlı Bağlantı Testi")
                    }
                }
                testResult?.let { (ok, msg) ->
                    Surface(
                        color = if (ok) Color(0xFF1B5E20).copy(alpha = 0.25f) else palette.danger.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, if (ok) Color(0xFF4CAF50) else palette.danger)
                    ) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (ok) Color(0xFF81C784) else palette.danger,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.fillMaxWidth().padding(10.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Kapat") }
        }
    )
}

@Composable
private fun InfoMetricRow(label: String, value: String, valueColor: Color) {
    val palette = LocalKizilkanPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = palette.textSecondary)
        Text(
            value,
            style = MaterialTheme.typography.bodySmall,
            color = valueColor,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}
