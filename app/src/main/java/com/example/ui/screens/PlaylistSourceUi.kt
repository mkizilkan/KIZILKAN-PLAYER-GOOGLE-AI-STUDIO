package com.example.ui.screens

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Router
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.ui.theme.KizilkanPalette

/**
 * L1: Readable Turkish source labels, semantic icons, and theme-aware tints for saved playlists.
 */
data class PlaylistSourceUi(
    val label: String,
    val shortLabel: String,
    val icon: ImageVector,
    val tint: Color
)

fun playlistSourceUi(source: String, palette: KizilkanPalette): PlaylistSourceUi = when (source) {
    "xtream" -> PlaylistSourceUi("Xtream Codes", "Xtream", Icons.Filled.Dns, palette.primary)
    "stalker" -> PlaylistSourceUi("MAG / Stalker", "MAG", Icons.Filled.Router, palette.warning)
    "m3u_url" -> PlaylistSourceUi("M3U Bağlantısı", "M3U", Icons.Filled.Link, palette.success)
    "m3u_file" -> PlaylistSourceUi("M3U Dosyası", "Dosya", Icons.AutoMirrored.Filled.InsertDriveFile, palette.textSecondary)
    else -> PlaylistSourceUi(source.ifBlank { "Liste" }, "Liste", Icons.AutoMirrored.Filled.PlaylistPlay, palette.textSecondary)
}
