package com.example.ui.tv

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
 * TV Box Layout #2: Hardened Classic Grid (Smarters / IBO Player style).
 * - Zero top-bar overflow on 1080p/720p TV screens (compact primary header + expandable Tools strip)
 * - Full TV Overscan safe area padding
 * - Independent focusGroup + focusRestorer + TvFocusMemoryStore restore on player return
 * - Optional Live Preview mini strip + full 4/8/12/16 responsive density support
 */
@OptIn(ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)
@Composable
fun TvClassicHomeScreen(bundle: TvHomeBundle) {
    val palette = LocalKizilkanPalette.current
    val state = bundle.state
    val activePlaylist = bundle.playlists.firstOrNull { it.id == state.activePlaylistId }
    val focusMemory = LocalTvFocusMemory.current
    val restoreRequest by focusMemory.restoreRequest.collectAsState()

    val headerRequester = remember { FocusRequester() }
    val categoryRequester = remember { FocusRequester() }
    val contentRequester = remember { FocusRequester() }
    val gridState = rememberLazyGridState()

    var showToolsDrawer by remember { mutableStateOf(false) }
    var focusedLive by remember(state.activePlaylistId, state.selectedCategory) {
        mutableStateOf<MediaItemEntity?>(null)
    }

    LaunchedEffect(state.items.isNotEmpty(), state.selectedSection) {
        if (state.items.isNotEmpty() && focusedLive == null && state.selectedSection == AppSection.LIVE) {
            focusedLive = state.items.firstOrNull()
        }
        runCatching {
            if (state.items.isNotEmpty()) contentRequester.requestFocus() else headerRequester.requestFocus()
        }
    }

    LaunchedEffect(restoreRequest?.nonce, state.items.size) {
        val req = restoreRequest ?: return@LaunchedEffect
        if (req.scope != TvFocusMemoryStore.SCOPE_TV_CHANNELS) return@LaunchedEffect
        val idx = state.items.indexOfFirst { "${it.kind}:${it.itemId}" == req.stableKey }
        if (idx >= 0) {
            runCatching {
                gridState.scrollToItem(idx)
                contentRequester.requestFocus()
            }
            focusMemory.fulfillRestore(req.nonce)
        }
    }

    val previewItem = focusedLive ?: state.items.firstOrNull()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 24.dp, vertical = 16.dp)
            .testTag("tv_layout_classic"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Row 1: Clean, non-crowded TV Header (Playlist + 5 Tabs + 4 Primary Controls)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .focusGroup()
                .focusRequester(headerRequester)
                .focusRestorer(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Surface(
                    color = palette.primarySoft,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .tvFocusSurface(baseBackground = palette.primarySoft, onClick = bundle.onOpenPlaylistSelect)
                        .testTag("tv_classic_playlist_btn")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.PlaylistPlay, contentDescription = "Listeler", tint = palette.primary, modifier = Modifier.size(18.dp))
                        Text(
                            text = activePlaylist?.name ?: "Liste Seç",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                listOf(
                    Triple(AppSection.LIVE, "Canlı", Icons.Default.LiveTv),
                    Triple(AppSection.VOD, "Filmler", Icons.Default.Movie),
                    Triple(AppSection.SERIES, "Diziler", Icons.Default.Tv),
                    Triple(AppSection.FAVORITES, "Favori", Icons.Default.Favorite),
                    Triple(AppSection.RECENT, "Son", Icons.Default.History)
                ).forEach { (sec, label, icon) ->
                    val active = state.selectedSection == sec
                    Surface(
                        color = if (active) palette.primary else palette.surface,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .tvFocusSurface(
                                selected = active,
                                baseBackground = if (active) palette.primary else palette.surface,
                                onClick = { bundle.onSelectSection(sec) }
                            )
                            .testTag("tv_classic_tab_${sec.name.lowercase()}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                            Text(label, style = MaterialTheme.typography.labelLarge, color = Color.White, maxLines = 1, softWrap = false)
                        }
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                GridDensityQuickButton(
                    density = bundle.posterGridDensity,
                    onSelect = bundle.onSetPosterGridDensity,
                    isTv = true
                )
                TvClassicHeaderIcon(Icons.Default.Search, "Ara", "tv_classic_search", bundle.onOpenSearch)
                TvClassicHeaderIcon(
                    icon = Icons.Default.MoreHoriz,
                    label = "Araçlar",
                    tag = "tv_classic_tools",
                    selected = showToolsDrawer,
                    onClick = { showToolsDrawer = !showToolsDrawer }
                )
                TvClassicHeaderIcon(Icons.Default.Settings, "Ayarlar", "tv_classic_settings", bundle.onOpenSettings)
            }
        }

        // Expandable Tools Row (never overflows header on 1080p/720p TVs)
        AnimatedVisibility(visible = showToolsDrawer) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.surface)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .focusGroup()
                    .focusRestorer()
            ) {
                item { TvClassicToolPill(Icons.Default.GridView, "Çoklu Ekran", bundle.onOpenMultiView) }
                item { TvClassicToolPill(Icons.Default.CalendarMonth, "EPG / Rehber", bundle.onOpenEpgScreen) }
                item { TvClassicToolPill(Icons.Default.History, "TV Arşivi", bundle.onOpenCatchupArchive) }
                item { TvClassicToolPill(Icons.Default.Folder, "Yerel Medya", bundle.onOpenLocalMedia) }
                item { TvClassicToolPill(Icons.Default.Download, "İndirmeler", bundle.onOpenDownloads) }
                item { TvClassicToolPill(Icons.Default.BarChart, "İstatistik", bundle.onOpenStats) }
                item { TvClassicToolPill(Icons.Default.Person, "Profiller", bundle.onOpenProfiles) }
                item { TvClassicToolPill(Icons.Default.Add, "Liste Ekle", bundle.onOpenAddPlaylist) }
                item { TvClassicToolPill(Icons.Default.QrCode2, "Wi-Fi Aktar", bundle.onOpenTransferHub) }
            }
        }

        // Row 2: Horizontal Category Strip
        if (state.selectedSection in listOf(AppSection.LIVE, AppSection.VOD, AppSection.SERIES)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .focusGroup()
                    .focusRequester(categoryRequester)
                    .focusRestorer()
            ) {
                TvCategoryChipStrip(
                    customGroups = bundle.customGroups,
                    categories = state.categories.map { it.categoryName to it.count },
                    selectedCategory = state.selectedCategory,
                    onSelectCategory = bundle.onSelectCategory
                )
            }
        }

        // Optional Compact Live Preview Strip when browsing Live TV
        if (state.selectedSection == AppSection.LIVE && bundle.previewEnabled && previewItem != null && !bundle.isFullscreenPlayerOpen) {
            val epg = state.nowNextMap[previewItem.epgChannelId.ifBlank { previewItem.itemId }]
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(106.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.surface)
                    .padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.Black)
                ) {
                    if (previewItem.streamUrl.isNotBlank()) {
                        TvLivePreviewMiniPlayer(url = previewItem.streamUrl)
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(previewItem.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        epg?.now?.title ?: previewItem.categoryName,
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (epg?.next != null) {
                        Text(
                            "Sonraki: ${epg.next.title}",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Main Content Grid / Library
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .focusGroup()
                .focusRequester(contentRequester)
                .focusRestorer()
        ) {
            when {
                state.selectedSection == AppSection.FAVORITES -> {
                    TvSharedLibraryList("Favoriler (${bundle.favorites.size})", bundle.favorites, bundle.onPlayLibraryItem)
                }
                state.selectedSection == AppSection.RECENT -> {
                    TvSharedLibraryList("Son İzlenenler (${bundle.recent.size})", bundle.recent, bundle.onPlayLibraryItem)
                }
                state.isLoadingItems -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = palette.primary)
                    }
                }
                state.items.isEmpty() -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("Bu kategoride içerik bulunamadı.", color = palette.textSecondary)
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
                            state = gridState,
                            columns = GridCells.Fixed(spec.columns),
                            horizontalArrangement = Arrangement.spacedBy(spec.horizontalSpacing),
                            verticalArrangement = Arrangement.spacedBy(spec.verticalSpacing),
                            contentPadding = PaddingValues(6.dp),
                            modifier = Modifier.fillMaxSize().testTag("tv_classic_grid_${bundle.posterGridDensity.key}")
                        ) {
                            items(state.items, key = { "${it.playlistId}|${it.kind}|${it.itemId}|${it.rowId}" }) { item ->
                                val stableKey = "${item.kind}:${item.itemId}"
                                if (isLive) {
                                    TvAdaptiveLiveCard(
                                        channel = item,
                                        epg = state.nowNextMap[item.epgChannelId.ifBlank { item.itemId }],
                                        spec = spec,
                                        onFocused = {
                                            focusedLive = item
                                            focusMemory.remember(TvFocusMemoryStore.SCOPE_TV_CHANNELS, stableKey)
                                        },
                                        onLongClick = { bundle.onLongClickItem(item) },
                                        onClick = {
                                            focusMemory.remember(TvFocusMemoryStore.SCOPE_TV_CHANNELS, stableKey)
                                            bundle.onPlayItem(item)
                                        }
                                    )
                                } else {
                                    TvAdaptivePosterCard(
                                        item = item,
                                        spec = spec,
                                        onFocused = {
                                            focusMemory.remember(TvFocusMemoryStore.SCOPE_TV_CHANNELS, stableKey)
                                        },
                                        onLongClick = { bundle.onLongClickItem(item) },
                                        onClick = {
                                            focusMemory.remember(TvFocusMemoryStore.SCOPE_TV_CHANNELS, stableKey)
                                            bundle.onPlayItem(item)
                                        }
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

@Composable
private fun TvClassicHeaderIcon(
    icon: ImageVector,
    label: String,
    tag: String,
    onClick: () -> Unit,
    selected: Boolean = false
) {
    val palette = LocalKizilkanPalette.current
    Box(
        modifier = Modifier
            .size(42.dp)
            .tvFocusSurface(
                selected = selected,
                shape = RoundedCornerShape(10.dp),
                baseBackground = if (selected) palette.primary else palette.surfaceElevated,
                onClick = onClick
            )
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun TvClassicToolPill(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    val palette = LocalKizilkanPalette.current
    Surface(
        color = palette.surfaceElevated,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.tvFocusSurface(baseBackground = palette.surfaceElevated, onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(icon, contentDescription = label, tint = palette.primary, modifier = Modifier.size(16.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, color = Color.White, maxLines = 1, softWrap = false)
        }
    }
}

@Composable
fun TvClassicHomeScreen(
    state: com.example.ui.viewmodel.CatalogUiState,
    playlists: List<com.example.data.db.PlaylistEntity>,
    favorites: List<com.example.data.db.LibraryStateEntity>,
    recent: List<com.example.data.db.LibraryStateEntity>,
    customGroups: List<com.example.data.db.CustomGroupEntity> = emptyList(),
    onSelectSection: (AppSection) -> Unit,
    onSelectCategory: (String) -> Unit,
    onPlayItem: (MediaItemEntity) -> Unit,
    onLongClickItem: (MediaItemEntity) -> Unit = {},
    onPlayLibraryItem: (com.example.data.db.LibraryStateEntity) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenAddPlaylist: () -> Unit,
    onOpenPlaylistSelect: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenLocalMedia: () -> Unit,
    onOpenStats: () -> Unit,
    onOpenProfiles: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenMultiView: () -> Unit = {},
    onOpenCatchupArchive: () -> Unit = {},
    onOpenTransferHub: () -> Unit = {}
) {
    TvClassicHomeScreen(
        bundle = TvHomeBundle(
            state = state,
            playlists = playlists,
            favorites = favorites,
            recent = recent,
            customGroups = customGroups,
            previewEnabled = false,
            isFullscreenPlayerOpen = false,
            posterGridDensity = com.example.data.prefs.PosterGridDensity.D4,
            onSetPosterGridDensity = {},
            onSelectSection = onSelectSection,
            onSelectPlaylist = {},
            onSelectCategory = onSelectCategory,
            onPlayItem = onPlayItem,
            onLongClickItem = onLongClickItem,
            onPlayLibraryItem = onPlayLibraryItem,
            onToggleFavorite = {},
            onOpenSearch = onOpenSearch,
            onOpenAddPlaylist = onOpenAddPlaylist,
            onOpenPlaylistSelect = onOpenPlaylistSelect,
            onRefreshPlaylist = {},
            onOpenSettings = onOpenSettings,
            onOpenEpgScreen = {},
            onOpenDownloads = onOpenDownloads,
            onOpenLocalMedia = onOpenLocalMedia,
            onOpenStats = onOpenStats,
            onOpenProfiles = onOpenProfiles,
            onOpenMultiView = onOpenMultiView,
            onOpenCatchupArchive = onOpenCatchupArchive,
            onOpenTransferHub = onOpenTransferHub
        )
    )
}

