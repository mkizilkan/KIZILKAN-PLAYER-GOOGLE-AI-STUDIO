package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.db.EpgProgramEntity
import com.example.data.db.MediaItemEntity
import com.example.ui.theme.LocalKizilkanPalette
import com.example.ui.tv.tvFocusSurface
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun CatchupArchiveScreen(
    archiveChannels: List<MediaItemEntity>,
    selectedChannel: MediaItemEntity?,
    programs: List<EpgProgramEntity>,
    isLoading: Boolean,
    onClose: () -> Unit,
    onSelectChannel: (MediaItemEntity) -> Unit,
    onRefreshEpg: () -> Unit,
    onPlayLive: (MediaItemEntity) -> Unit,
    onPlayArchiveProgram: (MediaItemEntity, EpgProgramEntity) -> Unit
) {
    val palette = LocalKizilkanPalette.current
    val nowMs = remember { System.currentTimeMillis() }
    val dateFmt = remember { SimpleDateFormat("dd MMM • HH:mm", Locale.forLanguageTag("tr-TR")) }
    var onlyPast by remember { mutableStateOf(true) }

    LaunchedEffect(archiveChannels, selectedChannel) {
        if (selectedChannel == null && archiveChannels.isNotEmpty()) {
            onSelectChannel(archiveChannels.first())
        }
    }

    BackHandler { onClose() }

    val visiblePrograms = remember(programs, onlyPast, nowMs) {
        if (onlyPast) {
            programs.filter { it.startEpochMs <= nowMs }.sortedByDescending { it.startEpochMs }
        } else {
            programs.sortedByDescending { it.startEpochMs }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .testTag("catchup_archive_screen")
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(palette.surface)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose, modifier = Modifier.testTag("catchup_back_btn")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Geri", tint = palette.textPrimary)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = selectedChannel?.name ?: "TV Arşivi (Catch-up)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Geriye Dönük Yayın İzle",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textSecondary
                )
            }
            IconButton(onClick = onRefreshEpg) {
                Icon(Icons.Default.Refresh, "EPG Yenile", tint = palette.primary)
            }
        }

        // Archive-enabled channel strip
        if (archiveChannels.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(archiveChannels, key = { "${it.playlistId}:${it.itemId}" }) { ch ->
                    FilterChip(
                        selected = selectedChannel?.itemId == ch.itemId,
                        onClick = { onSelectChannel(ch) },
                        label = {
                            Text(
                                text = ch.name,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    )
                }
            }
        }

        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = onlyPast,
                onClick = { onlyPast = true },
                label = { Text("Geçmiş & Şu An") }
            )
            FilterChip(
                selected = !onlyPast,
                onClick = { onlyPast = false },
                label = { Text("Tüm Programlar") }
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = "${visiblePrograms.size} kayıt",
                style = MaterialTheme.typography.labelSmall,
                color = palette.textSecondary
            )
        }

        when {
            isLoading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = palette.primary)
                }
            }
            selectedChannel == null -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Icon(
                            Icons.Default.History,
                            contentDescription = null,
                            tint = palette.textSecondary,
                            modifier = Modifier.size(44.dp)
                        )
                        Text(
                            text = "Bu listede geriye dönük arşiv (Catch-up) destekleyen kanal bulunamadı.",
                            color = palette.textSecondary,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
            visiblePrograms.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "Bu kanal için henüz geçmiş yayın verisi yok. Sağ üstten EPG yenileyebilirsiniz.",
                        color = palette.textSecondary,
                        modifier = Modifier.padding(24.dp)
                    )
                }
            }
            else -> {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(visiblePrograms, key = { "${it.id}_${it.startEpochMs}" }) { prog ->
                        val isNow = prog.startEpochMs <= nowMs && prog.endEpochMs >= nowMs
                        val playable = isNow || prog.hasArchive || (selectedChannel.tvArchive && prog.endEpochMs <= nowMs)
                        Surface(
                            color = palette.surface,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, if (isNow) palette.primary else palette.border),
                            modifier = Modifier
                                .fillMaxWidth()
                                .tvFocusSurface(
                                    selected = isNow,
                                    baseBackground = palette.surface,
                                    onClick = {
                                        if (isNow) onPlayLive(selectedChannel)
                                        else if (playable) onPlayArchiveProgram(selectedChannel, prog)
                                    }
                                )
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = dateFmt.format(Date(prog.startEpochMs)),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = palette.primary
                                    )
                                    if (isNow) {
                                        Surface(
                                            color = palette.primary,
                                            shape = RoundedCornerShape(6.dp)
                                        ) {
                                            Text(
                                                text = "CANLI",
                                                color = Color.White,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Black,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    } else if (playable) {
                                        Surface(
                                            color = palette.primarySoft,
                                            shape = RoundedCornerShape(6.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    Icons.Default.PlayArrow,
                                                    contentDescription = null,
                                                    tint = palette.primary,
                                                    modifier = Modifier.size(12.dp)
                                                )
                                                Spacer(Modifier.width(2.dp))
                                                Text(
                                                    text = "İZLE",
                                                    color = palette.primary,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }
                                }
                                Text(
                                    text = prog.title.ifBlank { "Bilinmeyen Yayın" },
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.textPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (prog.description.isNotBlank()) {
                                    Text(
                                        text = prog.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = palette.textSecondary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
