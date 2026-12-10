package com.example.ui.tv

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.db.CustomGroupEntity
import com.example.data.db.LibraryStateEntity
import com.example.data.db.MediaItemEntity
import com.example.data.db.PlaylistEntity
import com.example.data.iptv.NowNextEpg
import com.example.data.iptv.RefreshDiffReport
import com.example.data.prefs.PosterGridDensity
import com.example.ui.common.GridDensitySpec
import com.example.ui.theme.LocalKizilkanPalette
import com.example.ui.viewmodel.AppSection
import com.example.ui.viewmodel.CatalogUiState
import com.example.ui.viewmodel.MainViewModel

/**
 * Shared parameter bundle for all 6 TV Box home interfaces so every layout shares the
 * exact same ViewModel state, focus memory, preview policy, density preference, and callbacks.
 */
data class TvHomeBundle(
    val state: CatalogUiState,
    val playlists: List<PlaylistEntity>,
    val favorites: List<LibraryStateEntity>,
    val recent: List<LibraryStateEntity>,
    val customGroups: List<CustomGroupEntity>,
    val previewEnabled: Boolean,
    val isFullscreenPlayerOpen: Boolean,
    val posterGridDensity: PosterGridDensity,
    val onSetPosterGridDensity: (PosterGridDensity) -> Unit,
    val onSelectSection: (AppSection) -> Unit,
    val onSelectPlaylist: (String) -> Unit,
    val onSelectCategory: (String) -> Unit,
    val onPlayItem: (MediaItemEntity) -> Unit,
    val onLongClickItem: (MediaItemEntity) -> Unit,
    val onPlayLibraryItem: (LibraryStateEntity) -> Unit,
    val onToggleFavorite: (MediaItemEntity) -> Unit,
    val onOpenSearch: () -> Unit,
    val onOpenAddPlaylist: () -> Unit,
    val onOpenPlaylistSelect: () -> Unit,
    val onRefreshPlaylist: () -> Unit,
    val onOpenSettings: () -> Unit,
    val onOpenEpgScreen: () -> Unit,
    val onOpenDownloads: () -> Unit,
    val onOpenLocalMedia: () -> Unit,
    val onOpenStats: () -> Unit,
    val onOpenProfiles: () -> Unit,
    val onOpenMultiView: () -> Unit,
    val onOpenCatchupArchive: () -> Unit,
    val onOpenTransferHub: () -> Unit
)

@Composable
internal fun TvCategoryChipStrip(
    customGroups: List<CustomGroupEntity>,
    categories: List<Pair<String, Int>>,
    selectedCategory: String,
    onSelectCategory: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalKizilkanPalette.current
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(vertical = 2.dp)
    ) {
        item(key = "cat_all") {
            val active = selectedCategory.isEmpty()
            Surface(
                color = if (active) palette.primary else palette.surfaceElevated,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, if (active) palette.primary else palette.border),
                modifier = Modifier
                    .tvFocusSurface(
                        selected = active,
                        baseBackground = if (active) palette.primary else palette.surfaceElevated,
                        onClick = { onSelectCategory("") }
                    )
                    .testTag("tv_cat_all")
            ) {
                Text(
                    text = "Tümü",
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                    color = Color.White,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
        items(customGroups, key = { "grp_${it.id}" }) { grp ->
            val key = "${MainViewModel.CUSTOM_GROUP_PREFIX}${grp.id}"
            val active = selectedCategory == key
            Surface(
                color = if (active) palette.primary else palette.surfaceElevated,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, if (active) palette.primary else palette.border),
                modifier = Modifier.tvFocusSurface(
                    selected = active,
                    baseBackground = if (active) palette.primary else palette.surfaceElevated,
                    onClick = { onSelectCategory(key) }
                )
            ) {
                Text(
                    text = "★ ${grp.name}",
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
        items(categories, key = { it.first }) { (name, count) ->
            val active = selectedCategory == name
            Surface(
                color = if (active) palette.primary else palette.surfaceElevated,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, if (active) palette.primary else palette.border),
                modifier = Modifier.tvFocusSurface(
                    selected = active,
                    baseBackground = if (active) palette.primary else palette.surfaceElevated,
                    onClick = { onSelectCategory(name) }
                )
            ) {
                Text(
                    text = "$name ($count)",
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (active) Color.White else palette.textPrimary,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@Composable
internal fun TvAdaptivePosterCard(
    item: MediaItemEntity,
    spec: GridDensitySpec,
    onFocused: () -> Unit = {},
    onLongClick: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalKizilkanPalette.current
    val corner = if (spec.isUltraCompact) 8.dp else 12.dp
    Column(
        modifier = modifier
            .fillMaxWidth()
            .tvFocusSurface(
                scaleOnFocus = if (spec.isUltraCompact) 1.03f else 1.05f,
                shape = RoundedCornerShape(corner),
                baseBackground = palette.surfaceElevated,
                onFocused = onFocused,
                onLongClick = onLongClick,
                onClick = onClick
            )
            .padding(if (spec.isUltraCompact) 4.dp else 6.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(spec.cardAspectRatio)
                .clip(RoundedCornerShape((corner.value - 2f).coerceAtLeast(6f).dp))
                .background(palette.background)
        ) {
            AsyncImage(
                model = item.logoUrl.ifBlank { null },
                contentDescription = item.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            if (RefreshDiffReport.isNewItem(item.addedAtMs) && !spec.isUltraCompact) {
                Surface(
                    color = palette.primary,
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier.align(Alignment.TopStart).padding(4.dp)
                ) {
                    Text(
                        "YENİ",
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = if (spec.isCompact) 9.sp else 10.sp,
                        color = Color.White,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
            if (item.rating.isNotBlank()) {
                Surface(
                    color = Color(0xCC000000),
                    shape = RoundedCornerShape(5.dp),
                    modifier = Modifier.align(Alignment.TopEnd).padding(4.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Icon(
                            Icons.Default.Star,
                            contentDescription = null,
                            tint = palette.warning,
                            modifier = Modifier.size(if (spec.isCompact) 9.dp else 11.dp)
                        )
                        Text(
                            item.rating.take(4),
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = if (spec.isCompact) 9.sp else 11.sp,
                            color = Color.White,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(if (spec.isUltraCompact) 3.dp else 5.dp))
        Text(
            text = item.name,
            style = if (spec.isUltraCompact) {
                MaterialTheme.typography.labelSmall
            } else if (spec.isCompact) {
                MaterialTheme.typography.bodySmall
            } else {
                MaterialTheme.typography.bodyMedium
            },
            color = palette.textPrimary,
            maxLines = spec.titleMaxLines,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun TvAdaptiveLiveCard(
    channel: MediaItemEntity,
    epg: NowNextEpg?,
    spec: GridDensitySpec,
    onFocused: () -> Unit = {},
    onLongClick: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalKizilkanPalette.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .tvFocusSurface(
                scaleOnFocus = 1.04f,
                shape = RoundedCornerShape(12.dp),
                baseBackground = palette.surfaceElevated,
                onFocused = onFocused,
                onLongClick = onLongClick,
                onClick = onClick
            )
            .padding(if (spec.isUltraCompact) 6.dp else 10.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(spec.cardAspectRatio)
                .clip(RoundedCornerShape(8.dp))
                .background(palette.background),
            contentAlignment = Alignment.Center
        ) {
            if (channel.logoUrl.isNotBlank()) {
                AsyncImage(
                    model = channel.logoUrl,
                    contentDescription = channel.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().padding(if (spec.isUltraCompact) 6.dp else 12.dp)
                )
            } else {
                Icon(
                    Icons.Default.LiveTv,
                    contentDescription = channel.name,
                    tint = palette.primary.copy(alpha = 0.7f),
                    modifier = Modifier.size(28.dp)
                )
            }
            if (RefreshDiffReport.isNewItem(channel.addedAtMs) && !spec.isUltraCompact) {
                Surface(
                    color = palette.primary,
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier.align(Alignment.TopStart).padding(5.dp)
                ) {
                    Text(
                        "YENİ",
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White
                    )
                }
            }
            if (channel.tvArchive) {
                Surface(
                    color = Color(0xCC0D9488),
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier.align(Alignment.TopEnd).padding(5.dp)
                ) {
                    Text(
                        "ARŞİV",
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 9.sp,
                        color = Color.White
                    )
                }
            }
        }
        Text(
            text = channel.name,
            style = if (spec.isUltraCompact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.titleSmall,
            color = palette.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (epg?.now != null) {
            Text(
                text = epg.now.title,
                style = MaterialTheme.typography.labelSmall,
                color = palette.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            LinearProgressIndicator(
                progress = { epg.progressFraction() },
                color = palette.primary,
                trackColor = palette.border,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
            )
        } else {
            Text(
                text = channel.categoryName.ifBlank { "Canlı TV" },
                style = MaterialTheme.typography.labelSmall,
                color = palette.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun TvSharedLibraryList(
    title: String,
    entries: List<LibraryStateEntity>,
    onPlay: (LibraryStateEntity) -> Unit
) {
    val palette = LocalKizilkanPalette.current
    Column(modifier = Modifier.fillMaxSize()) {
        Text(title, style = MaterialTheme.typography.titleLarge, color = palette.textPrimary)
        Spacer(Modifier.height(10.dp))
        if (entries.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Henüz kayıt yok", style = MaterialTheme.typography.bodyLarge, color = palette.textSecondary)
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                items(entries, key = { it.id }) { entry ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .tvFocusSurface(baseBackground = palette.surfaceElevated, onClick = { onPlay(entry) })
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        AsyncImage(
                            model = entry.itemLogo.ifBlank { null },
                            contentDescription = entry.itemName,
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(palette.background)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                entry.itemName.ifBlank { entry.itemId },
                                style = MaterialTheme.typography.titleSmall,
                                color = palette.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                entry.categoryName.ifBlank { entry.kind.uppercase() },
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.textSecondary,
                                maxLines = 1
                            )
                        }
                        if (entry.positionSec > 5 && entry.durationSec > 0) {
                            Text(
                                "${entry.positionSec / 60} dk / ${entry.durationSec / 60} dk",
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.primary
                            )
                        }
                    }
                }
            }
        }
    }
}
