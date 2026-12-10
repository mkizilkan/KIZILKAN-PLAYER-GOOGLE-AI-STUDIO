package com.example.ui.tv

import androidx.compose.animation.core.animateDpAsState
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tv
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.db.MediaItemEntity
import com.example.ui.common.GridDensityCalculator
import com.example.ui.common.GridDensityQuickButton
import com.example.ui.theme.LocalKizilkanPalette
import com.example.ui.viewmodel.AppSection

/**
 * TV Box Layout #5: Minimalist Panel (Sparkle TV / Plex TV style).
 * - Smart left drawer that stays collapsed (64dp) when browsing content and expands smoothly (204dp) when focused
 * - Maximum screen real estate for 4/8/12/16 poster/channel wall
 * - Translucent bottom detail dock showing focused item metadata / EPG
 */
@OptIn(ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)
@Composable
fun TvMinimalPanelHomeScreen(bundle: TvHomeBundle) {
    val palette = LocalKizilkanPalette.current
    val state = bundle.state
    val focusMemory = LocalTvFocusMemory.current

    val railRequester = remember { FocusRequester() }
    val contentRequester = remember { FocusRequester() }
    var isRailExpanded by remember { mutableStateOf(false) }
    var focusedItem by remember(state.activePlaylistId, state.selectedSection, state.selectedCategory) {
        mutableStateOf<MediaItemEntity?>(null)
    }

    val drawerWidth by animateDpAsState(
        targetValue = if (isRailExpanded) 204.dp else 64.dp,
        label = "minimal_drawer_width"
    )

    LaunchedEffect(state.items.isNotEmpty(), state.selectedSection) {
        if (focusedItem == null) focusedItem = state.items.firstOrNull()
        runCatching {
            if (state.items.isNotEmpty()) contentRequester.requestFocus() else railRequester.requestFocus()
        }
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 22.dp, vertical = 14.dp)
            .testTag("tv_layout_minimal_panel"),
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Smart Auto-Collapsing Left Drawer
        Column(
            modifier = Modifier
                .width(drawerWidth)
                .fillMaxHeight()
                .clip(RoundedCornerShape(16.dp))
                .background(palette.surface)
                .padding(horizontal = 8.dp, vertical = 12.dp)
                .onFocusChanged { isRailExpanded = it.hasFocus }
                .focusGroup()
                .focusRequester(railRequester)
                .focusRestorer(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            MinimalDrawerItem(Icons.Default.Search, "Ara", false, isRailExpanded, bundle.onOpenSearch)
            MinimalDrawerItem(Icons.Default.LiveTv, "Canlı TV", state.selectedSection == AppSection.LIVE, isRailExpanded) {
                bundle.onSelectSection(AppSection.LIVE)
            }
            MinimalDrawerItem(Icons.Default.Movie, "Filmler", state.selectedSection == AppSection.VOD, isRailExpanded) {
                bundle.onSelectSection(AppSection.VOD)
            }
            MinimalDrawerItem(Icons.Default.Tv, "Diziler", state.selectedSection == AppSection.SERIES, isRailExpanded) {
                bundle.onSelectSection(AppSection.SERIES)
            }
            MinimalDrawerItem(Icons.Default.Favorite, "Favoriler", state.selectedSection == AppSection.FAVORITES, isRailExpanded) {
                bundle.onSelectSection(AppSection.FAVORITES)
            }
            MinimalDrawerItem(Icons.Default.History, "Son İzlenen", state.selectedSection == AppSection.RECENT, isRailExpanded) {
                bundle.onSelectSection(AppSection.RECENT)
            }
            Spacer(Modifier.weight(1f))
            MinimalDrawerItem(Icons.Default.CalendarMonth, "EPG Rehber", false, isRailExpanded, bundle.onOpenEpgScreen)
            MinimalDrawerItem(Icons.Default.GridView, "Çoklu Ekran", false, isRailExpanded, bundle.onOpenMultiView)
            MinimalDrawerItem(Icons.Default.Folder, "Yerel Medya", false, isRailExpanded, bundle.onOpenLocalMedia)
            MinimalDrawerItem(Icons.AutoMirrored.Filled.PlaylistPlay, "Listeler", false, isRailExpanded, bundle.onOpenPlaylistSelect)
            MinimalDrawerItem(Icons.Default.Settings, "Ayarlar", false, isRailExpanded, bundle.onOpenSettings)
        }

        // Main Wide Content Area + Translucent Bottom Info Dock
        Column(
            modifier = Modifier.weight(1f).fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Minimal Top Filter Strip
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    if (state.selectedSection in listOf(AppSection.LIVE, AppSection.VOD, AppSection.SERIES)) {
                        TvCategoryChipStrip(
                            customGroups = bundle.customGroups,
                            categories = state.categories.map { it.categoryName to it.count },
                            selectedCategory = state.selectedCategory,
                            onSelectCategory = bundle.onSelectCategory
                        )
                    } else {
                        Text(
                            text = if (state.selectedSection == AppSection.FAVORITES) "Favoriler" else "Son İzlenenler",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = palette.textPrimary
                        )
                    }
                }
                GridDensityQuickButton(
                    density = bundle.posterGridDensity,
                    onSelect = bundle.onSetPosterGridDensity,
                    isTv = true
                )
            }

            // Expansive Content Wall
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .focusGroup()
                    .focusRequester(contentRequester)
                    .focusRestorer()
            ) {
                when {
                    state.selectedSection == AppSection.FAVORITES ->
                        TvSharedLibraryList("Favoriler (${bundle.favorites.size})", bundle.favorites, bundle.onPlayLibraryItem)
                    state.selectedSection == AppSection.RECENT ->
                        TvSharedLibraryList("Son İzlenenler (${bundle.recent.size})", bundle.recent, bundle.onPlayLibraryItem)
                    state.isLoadingItems -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = palette.primary)
                        }
                    }
                    state.items.isEmpty() -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("İçerik bulunamadı.", color = palette.textSecondary)
                        }
                    }
                    else -> {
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
                                modifier = Modifier.fillMaxSize().testTag("tv_minimal_grid_${bundle.posterGridDensity.key}")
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
                    }
                }
            }

            // Translucent Bottom Detail Dock for focused item
            val dockItem = focusedItem ?: state.items.firstOrNull()
            if (dockItem != null && state.selectedSection in listOf(AppSection.LIVE, AppSection.VOD, AppSection.SERIES)) {
                val epg = state.nowNextMap[dockItem.epgChannelId.ifBlank { dockItem.itemId }]
                Surface(
                    color = palette.surface.copy(alpha = 0.92f),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = dockItem.name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = palette.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = epg?.now?.title?.let { "Şimdi: $it" }
                                    ?: dockItem.categoryName.ifBlank { "KIZILKAN Minimalist Panel" },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (epg?.now != null) palette.primary else palette.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (dockItem.rating.isNotBlank()) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Icon(Icons.Default.Star, contentDescription = null, tint = palette.warning, modifier = Modifier.size(14.dp))
                                    Text(dockItem.rating.take(4), style = MaterialTheme.typography.labelMedium, color = Color.White, fontWeight = FontWeight.Bold)
                                }
                            }
                            Text(
                                text = "OK: İzle  •  Basılı Tut: Menü",
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.textSecondary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MinimalDrawerItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    expanded: Boolean,
    onClick: () -> Unit
) {
    val palette = LocalKizilkanPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(42.dp)
            .tvFocusSurface(
                selected = selected,
                scaleOnFocus = 1.0f,
                shape = RoundedCornerShape(10.dp),
                baseBackground = if (selected) palette.primary else Color.Transparent,
                onClick = onClick
            )
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (expanded) Arrangement.spacedBy(10.dp) else Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (selected) Color.White else palette.textSecondary,
            modifier = Modifier.size(20.dp)
        )
        if (expanded) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) Color.White else palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
