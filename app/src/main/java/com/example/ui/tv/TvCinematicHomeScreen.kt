package com.example.ui.tv

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.ViewCarousel
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.db.MediaItemEntity
import com.example.ui.common.GridDensityCalculator
import com.example.ui.common.GridDensityQuickButton
import com.example.ui.theme.LocalKizilkanPalette
import com.example.ui.viewmodel.AppSection

/**
 * TV Box Layout #3: Cinematic Hero Showcase (Netflix / Stremio TV style).
 * - Slim left icon rail for instant section & tool switching
 * - Top full-width Cinematic Hero Backdrop updating live on D-Pad item focus
 * - Bottom horizontal category shelves OR full 4/8/12/16 poster wall toggle
 */
@OptIn(ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)
@Composable
fun TvCinematicHomeScreen(bundle: TvHomeBundle) {
    val palette = LocalKizilkanPalette.current
    val state = bundle.state
    val focusMemory = LocalTvFocusMemory.current

    val railRequester = remember { FocusRequester() }
    val contentRequester = remember { FocusRequester() }
    var useGridWall by remember { mutableStateOf(false) }
    var focusedItem by remember(state.activePlaylistId, state.selectedSection, state.selectedCategory) {
        mutableStateOf<MediaItemEntity?>(null)
    }

    LaunchedEffect(state.items.firstOrNull()?.itemId, state.selectedSection) {
        if (focusedItem == null) focusedItem = state.items.firstOrNull()
        runCatching {
            if (state.items.isNotEmpty()) contentRequester.requestFocus() else railRequester.requestFocus()
        }
    }

    val heroItem = focusedItem ?: state.items.firstOrNull()
    val groupedRows = remember(state.items) {
        state.items
            .groupBy { it.categoryName.ifBlank { "Öne Çıkanlar" } }
            .entries
            .take(12)
            .map { (cat, list) -> cat to list.take(24) }
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 22.dp, vertical = 14.dp)
            .testTag("tv_layout_cinematic"),
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Zone 1: Slim Cinematic Left Icon Rail
        Column(
            modifier = Modifier
                .width(68.dp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(16.dp))
                .background(palette.surface)
                .padding(vertical = 12.dp, horizontal = 8.dp)
                .focusGroup()
                .focusRequester(railRequester)
                .focusRestorer(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CinematicRailIcon(Icons.Default.Search, "Ara", false, "tv_cinematic_search", bundle.onOpenSearch)
            CinematicRailIcon(Icons.Default.LiveTv, "Canlı", state.selectedSection == AppSection.LIVE, "tv_cinematic_live") {
                bundle.onSelectSection(AppSection.LIVE)
            }
            CinematicRailIcon(Icons.Default.Movie, "Filmler", state.selectedSection == AppSection.VOD, "tv_cinematic_vod") {
                bundle.onSelectSection(AppSection.VOD)
            }
            CinematicRailIcon(Icons.Default.Tv, "Diziler", state.selectedSection == AppSection.SERIES, "tv_cinematic_series") {
                bundle.onSelectSection(AppSection.SERIES)
            }
            CinematicRailIcon(Icons.Default.Favorite, "Favori", state.selectedSection == AppSection.FAVORITES, "tv_cinematic_fav") {
                bundle.onSelectSection(AppSection.FAVORITES)
            }
            CinematicRailIcon(Icons.Default.History, "Son", state.selectedSection == AppSection.RECENT, "tv_cinematic_recent") {
                bundle.onSelectSection(AppSection.RECENT)
            }
            Spacer(Modifier.weight(1f))
            CinematicRailIcon(Icons.Default.Folder, "Medya", false, "tv_cinematic_media", bundle.onOpenLocalMedia)
            CinematicRailIcon(Icons.Default.Settings, "Ayarlar", false, "tv_cinematic_settings", bundle.onOpenSettings)
        }

        // Zone 2: Hero Banner + Category Shelves / 4-8-12-16 Poster Wall
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when (state.selectedSection) {
                AppSection.FAVORITES -> {
                    TvSharedLibraryList("Favoriler (${bundle.favorites.size})", bundle.favorites, bundle.onPlayLibraryItem)
                }
                AppSection.RECENT -> {
                    TvSharedLibraryList("Son İzlenenler (${bundle.recent.size})", bundle.recent, bundle.onPlayLibraryItem)
                }
                else -> {
                    // Top Hero Showcase Card
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(200.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(palette.surface)
                    ) {
                        if (heroItem != null && heroItem.logoUrl.isNotBlank()) {
                            AsyncImage(
                                model = heroItem.logoUrl,
                                contentDescription = heroItem.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.horizontalGradient(
                                        colors = listOf(
                                            palette.background.copy(alpha = 0.96f),
                                            palette.background.copy(alpha = 0.78f),
                                            palette.background.copy(alpha = 0.25f)
                                        )
                                    )
                                )
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 22.dp, vertical = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(color = palette.primary, shape = RoundedCornerShape(6.dp)) {
                                        Text(
                                            text = when (state.selectedSection) {
                                                AppSection.LIVE -> "CANLI YAYIN"
                                                AppSection.SERIES -> "DİZİ VİTRİNİ"
                                                else -> "SİNEMA VİTRİNİ"
                                            },
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White
                                        )
                                    }
                                    val heroRating = heroItem?.rating
                                    if (!heroRating.isNullOrBlank()) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                            Icon(Icons.Default.Star, contentDescription = null, tint = palette.warning, modifier = Modifier.size(14.dp))
                                            Text(heroRating.take(4), style = MaterialTheme.typography.labelMedium, color = Color.White, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                    val heroCat = heroItem?.categoryName
                                    if (!heroCat.isNullOrBlank()) {
                                        Text(heroCat, style = MaterialTheme.typography.labelMedium, color = palette.textSecondary, maxLines = 1)
                                    }
                                }
                                Text(
                                    text = heroItem?.name ?: "KIZILKAN Sinematik Vitrin",
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Black,
                                    color = Color.White,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val heroEpg = heroItem?.let { state.nowNextMap[it.epgChannelId.ifBlank { it.itemId }] }
                                Text(
                                    text = heroEpg?.now?.title
                                        ?: heroItem?.plot?.ifBlank { null }
                                        ?: "Kumanda ile gezin, OK tuşuyla anında izlemeye başlayın.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.textSecondary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    if (heroItem != null) {
                                        Surface(
                                            color = palette.primary,
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier
                                                .tvFocusSurface(baseBackground = palette.primary, onClick = { bundle.onPlayItem(heroItem) })
                                                .testTag("tv_cinematic_hero_play")
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                                Text("Hemen İzle", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = Color.White)
                                            }
                                        }
                                        Surface(
                                            color = palette.surfaceElevated.copy(alpha = 0.85f),
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier.tvFocusSurface(
                                                baseBackground = palette.surfaceElevated,
                                                onClick = { bundle.onLongClickItem(heroItem) }
                                            )
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Icon(Icons.Default.MoreHoriz, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                                Text("Seçenekler", style = MaterialTheme.typography.labelMedium, color = Color.White)
                                            }
                                        }
                                    }
                                    Surface(
                                        color = palette.surfaceElevated.copy(alpha = 0.85f),
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, palette.border),
                                        modifier = Modifier
                                            .tvFocusSurface(
                                                baseBackground = palette.surfaceElevated,
                                                onClick = { useGridWall = !useGridWall }
                                            )
                                            .testTag("tv_cinematic_toggle_wall")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Icon(
                                                if (useGridWall) Icons.Default.ViewCarousel else Icons.Default.GridView,
                                                contentDescription = null,
                                                tint = palette.primary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                if (useGridWall) "Yatay Raflar" else "Poster Duvarı",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = Color.White
                                            )
                                        }
                                    }
                                    GridDensityQuickButton(
                                        density = bundle.posterGridDensity,
                                        onSelect = bundle.onSetPosterGridDensity,
                                        isTv = true
                                    )
                                }
                            }

                            if (state.selectedSection == AppSection.LIVE && bundle.previewEnabled && heroItem != null && heroItem.streamUrl.isNotBlank() && !bundle.isFullscreenPlayerOpen) {
                                Box(
                                    modifier = Modifier
                                        .width(240.dp)
                                        .aspectRatio(16f / 9f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Color.Black)
                                ) {
                                    TvLivePreviewMiniPlayer(url = heroItem.streamUrl)
                                }
                            }
                        }
                    }

                    // Category Quick Strip
                    TvCategoryChipStrip(
                        customGroups = bundle.customGroups,
                        categories = state.categories.map { it.categoryName to it.count },
                        selectedCategory = state.selectedCategory,
                        onSelectCategory = bundle.onSelectCategory
                    )

                    // Bottom Shelves OR Adaptive 4/8/12/16 Wall
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .focusGroup()
                            .focusRequester(contentRequester)
                            .focusRestorer()
                    ) {
                        if (state.isLoadingItems) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(color = palette.primary)
                            }
                        } else if (state.items.isEmpty()) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text("İçerik bulunamadı.", color = palette.textSecondary)
                            }
                        } else if (useGridWall || groupedRows.size <= 1) {
                            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                                val isLive = state.selectedSection == AppSection.LIVE
                                val spec = GridDensityCalculator.calculate(
                                    availableWidthDp = maxWidth.value,
                                    availableHeightDp = maxHeight.value,
                                    density = bundle.posterGridDensity,
                                    isTvMode = true,
                                    isLiveCard = isLive
                                )
                                LazyVerticalGrid(
                                    columns = GridCells.Fixed(spec.columns),
                                    horizontalArrangement = Arrangement.spacedBy(spec.horizontalSpacing),
                                    verticalArrangement = Arrangement.spacedBy(spec.verticalSpacing),
                                    contentPadding = PaddingValues(4.dp),
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    items(state.items, key = { "${it.playlistId}|${it.kind}|${it.itemId}|${it.rowId}" }) { item ->
                                        val stableKey = "${item.kind}:${item.itemId}"
                                        if (isLive) {
                                            TvAdaptiveLiveCard(
                                                channel = item,
                                                epg = state.nowNextMap[item.epgChannelId.ifBlank { item.itemId }],
                                                spec = spec,
                                                onFocused = {
                                                    focusedItem = item
                                                    focusMemory.remember(TvFocusMemoryStore.SCOPE_TV_CHANNELS, stableKey)
                                                },
                                                onLongClick = { bundle.onLongClickItem(item) },
                                                onClick = { bundle.onPlayItem(item) }
                                            )
                                        } else {
                                            TvAdaptivePosterCard(
                                                item = item,
                                                spec = spec,
                                                onFocused = {
                                                    focusedItem = item
                                                    focusMemory.remember(TvFocusMemoryStore.SCOPE_TV_CHANNELS, stableKey)
                                                },
                                                onLongClick = { bundle.onLongClickItem(item) },
                                                onClick = { bundle.onPlayItem(item) }
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            // Horizontal Category Carousels scaled cleanly by PosterGridDensity
                            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                                val isLive = state.selectedSection == AppSection.LIVE
                                val spec = GridDensityCalculator.calculate(
                                    availableWidthDp = maxWidth.value,
                                    availableHeightDp = maxHeight.value,
                                    density = bundle.posterGridDensity,
                                    isTvMode = true,
                                    isLiveCard = isLive
                                )
                                val cardWidth = (maxWidth / spec.columns.coerceAtLeast(3) - 10.dp).coerceIn(104.dp, 230.dp)
                                LazyColumn(
                                    verticalArrangement = Arrangement.spacedBy(14.dp),
                                    contentPadding = PaddingValues(bottom = 20.dp)
                                ) {
                                    items(groupedRows, key = { it.first }) { (catTitle, rowItems) ->
                                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(
                                                text = "$catTitle (${rowItems.size})",
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = palette.textPrimary
                                            )
                                            LazyRow(
                                                horizontalArrangement = Arrangement.spacedBy(spec.horizontalSpacing),
                                                contentPadding = PaddingValues(horizontal = 2.dp)
                                            ) {
                                                items(rowItems, key = { "${it.playlistId}|${it.kind}|${it.itemId}|${it.rowId}" }) { item ->
                                                    val stableKey = "${item.kind}:${item.itemId}"
                                                    if (isLive) {
                                                        TvAdaptiveLiveCard(
                                                            channel = item,
                                                            epg = state.nowNextMap[item.epgChannelId.ifBlank { item.itemId }],
                                                            spec = spec,
                                                            onFocused = {
                                                                focusedItem = item
                                                                focusMemory.remember(TvFocusMemoryStore.SCOPE_TV_CHANNELS, stableKey)
                                                            },
                                                            onLongClick = { bundle.onLongClickItem(item) },
                                                            onClick = { bundle.onPlayItem(item) },
                                                            modifier = Modifier.width(cardWidth)
                                                        )
                                                    } else {
                                                        TvAdaptivePosterCard(
                                                            item = item,
                                                            spec = spec,
                                                            onFocused = {
                                                                focusedItem = item
                                                                focusMemory.remember(TvFocusMemoryStore.SCOPE_TV_CHANNELS, stableKey)
                                                            },
                                                            onLongClick = { bundle.onLongClickItem(item) },
                                                            onClick = { bundle.onPlayItem(item) },
                                                            modifier = Modifier.width(cardWidth)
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
                }
            }
        }
    }
}

@Composable
private fun CinematicRailIcon(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    tag: String,
    onClick: () -> Unit
) {
    val palette = LocalKizilkanPalette.current
    Box(
        modifier = Modifier
            .size(48.dp)
            .tvFocusSurface(
                selected = selected,
                shape = RoundedCornerShape(12.dp),
                baseBackground = if (selected) palette.primary else palette.surfaceElevated,
                onClick = onClick
            )
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(22.dp))
    }
}
