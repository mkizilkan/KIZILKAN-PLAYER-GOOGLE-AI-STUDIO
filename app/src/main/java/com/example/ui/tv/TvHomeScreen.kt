package com.example.ui.tv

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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.example.data.db.LibraryStateEntity
import com.example.data.db.MediaItemEntity
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.runtime.collectAsState
import com.example.data.db.CustomGroupEntity
import com.example.data.db.PlaylistEntity
import com.example.data.iptv.NowNextEpg
import com.example.data.prefs.PosterGridDensity
import com.example.ui.common.GridDensityCalculator
import com.example.ui.common.GridDensityQuickButton
import com.example.ui.theme.LocalKizilkanPalette
import com.example.ui.viewmodel.AppSection
import com.example.ui.viewmodel.CatalogUiState
import com.example.ui.viewmodel.MainViewModel
import kotlinx.coroutines.delay

/**
 * First-class TiviMate-inspired 4-zone Android TV Box UI:
 * Zone 1: Left Navigation Rail (independent focusGroup + focusRestorer)
 * Zone 2: Playlists + Custom Groups + Accordion Categories (independent focusGroup + focusRestorer)
 * Zone 3+4 (Live): Live Preview 16:9 + Synchronized Channel & Now/Next EPG Composite Rows
 * Zone 3+4 (VOD/Series): 4-Column High-Contrast Poster Grid
 *
 * Zero TextInput focus trap: Search is triggered via dedicated rail action!
 */
@OptIn(ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)
@Composable
fun TvHomeScreen(
    state: CatalogUiState,
    playlists: List<PlaylistEntity>,
    favorites: List<LibraryStateEntity>,
    recent: List<LibraryStateEntity>,
    customGroups: List<CustomGroupEntity> = emptyList(),
    previewEnabled: Boolean,
    isFullscreenPlayerOpen: Boolean,
    posterGridDensity: PosterGridDensity = PosterGridDensity.D4,
    onSetPosterGridDensity: (PosterGridDensity) -> Unit = {},
    onSelectSection: (AppSection) -> Unit,
    onSelectPlaylist: (String) -> Unit,
    onSelectCategory: (String) -> Unit,
    onPlayItem: (MediaItemEntity) -> Unit,
    onLongClickItem: (MediaItemEntity) -> Unit = {},
    onPlayLibraryItem: (LibraryStateEntity) -> Unit,
    onToggleFavorite: (MediaItemEntity) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenAddPlaylist: () -> Unit,
    onRefreshPlaylist: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenEpgScreen: () -> Unit,
    onOpenLocalMedia: () -> Unit,
    onOpenMultiView: () -> Unit = {},
    onOpenCatchupArchive: () -> Unit = {},
    onOpenTransferHub: () -> Unit = {}
) {
    val palette = LocalKizilkanPalette.current
    val focusMemory = LocalTvFocusMemory.current
    val restoreRequest by focusMemory.restoreRequest.collectAsState()
    val channelListState = rememberLazyListState()
    val railRequester = remember { FocusRequester() }
    val categoryRequester = remember { FocusRequester() }
    val contentRequester = remember { FocusRequester() }

    var focusedChannel by remember { mutableStateOf<MediaItemEntity?>(null) }

    LaunchedEffect(playlists.isEmpty()) {
        runCatching {
            if (playlists.isNotEmpty()) contentRequester.requestFocus()
            else railRequester.requestFocus()
        }
    }

    // Stable-key TV Focus Memory restore when returning from Player/Modal
    LaunchedEffect(restoreRequest, state.items, isFullscreenPlayerOpen) {
        val req = restoreRequest ?: return@LaunchedEffect
        if (isFullscreenPlayerOpen || req.scope != TvFocusMemoryStore.SCOPE_TV_CHANNELS) return@LaunchedEffect
        val targetIndex = state.items.indexOfFirst { "${it.kind}:${it.itemId}" == req.stableKey }
        if (targetIndex >= 0) {
            runCatching { channelListState.scrollToItem(targetIndex) }
            delay(80)
            runCatching { contentRequester.requestFocus() }
            focusMemory.fulfillRestore(req.nonce)
        } else {
            focusMemory.expireIfTimedOut()
        }
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(vertical = 12.dp, horizontal = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // --- ZONE 1: Left Navigation Rail ---
        Column(
            modifier = Modifier
                .width(178.dp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(14.dp))
                .background(palette.surface)
                .padding(10.dp)
                .focusRequester(railRequester)
                .focusGroup()
                .focusRestorer()
                .focusProperties {
                    right = if (playlists.isNotEmpty()) categoryRequester else contentRequester
                },
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.primary),
                    contentAlignment = Alignment.Center
                ) {
                    Text("K", color = Color.White, fontWeight = FontWeight.Bold)
                }
                Text(
                    "KIZILKAN",
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.textPrimary,
                    fontWeight = FontWeight.Bold
                )
            }
            HorizontalDivider(color = palette.border)
            Spacer(Modifier.height(4.dp))

            TvRailItem(Icons.Default.LiveTv, "Canlı TV", state.selectedSection == AppSection.LIVE, "tv_rail_live") {
                onSelectSection(AppSection.LIVE)
            }
            TvRailItem(Icons.Default.Movie, "Filmler", state.selectedSection == AppSection.VOD, "tv_rail_vod") {
                onSelectSection(AppSection.VOD)
            }
            TvRailItem(Icons.Default.Tv, "Diziler", state.selectedSection == AppSection.SERIES, "tv_rail_series") {
                onSelectSection(AppSection.SERIES)
            }
            TvRailItem(Icons.Default.Favorite, "Favoriler", state.selectedSection == AppSection.FAVORITES, "tv_rail_favorites") {
                onSelectSection(AppSection.FAVORITES)
            }
            TvRailItem(Icons.Default.History, "Son İzlenen", state.selectedSection == AppSection.RECENT, "tv_rail_recent") {
                onSelectSection(AppSection.RECENT)
            }
            TvRailItem(Icons.Default.CalendarMonth, "TV Rehberi", false, "tv_rail_epg", onOpenEpgScreen)
            TvRailItem(Icons.Default.History, "TV Arşivi", false, "tv_rail_catchup", onOpenCatchupArchive)
            TvRailItem(Icons.Default.GridView, "Çoklu Ekran", false, "tv_rail_multiview", onOpenMultiView)
            TvRailItem(Icons.Default.Search, "Ara", false, "tv_rail_search", onOpenSearch)
            TvRailItem(Icons.Default.Folder, "Yerel Medya", false, "tv_rail_local", onOpenLocalMedia)

            Spacer(Modifier.weight(1f))
            HorizontalDivider(color = palette.border)
            Spacer(Modifier.height(4.dp))

            TvRailItem(Icons.Default.Add, "Liste Ekle", false, "tv_rail_add_playlist", onOpenAddPlaylist)
            TvRailItem(Icons.Default.QrCode2, "Wi-Fi Aktar", false, "tv_rail_transfer", onOpenTransferHub)
            TvRailItem(Icons.Default.Refresh, "Yenile", false, "tv_rail_refresh", onRefreshPlaylist)
            TvRailItem(Icons.Default.Settings, "Ayarlar", false, "tv_rail_settings", onOpenSettings)
        }

        // --- Empty state if no playlist yet ---
        if (playlists.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.surface)
                    .focusRequester(contentRequester),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Icon(Icons.Default.LiveTv, contentDescription = null, tint = palette.primary, modifier = Modifier.size(64.dp))
                    Text("KIZILKAN Player TV Box Modu Hazır", style = MaterialTheme.typography.headlineMedium, color = palette.textPrimary)
                    Text(
                        "Başlamak için M3U, Xtream Codes veya MAG/Stalker listenizi ekleyin ya da telefondan Wi-Fi QR ile gönderin.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = palette.textSecondary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(
                            onClick = onOpenTransferHub,
                            colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                            modifier = Modifier.testTag("tv_empty_transfer_hub")
                        ) {
                            Icon(Icons.Default.QrCode2, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Telefondan QR ile Al")
                        }
                        OutlinedButton(
                            onClick = onOpenAddPlaylist,
                            modifier = Modifier.testTag("tv_empty_add_playlist")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("İlk Listeyi Ekle")
                        }
                    }
                }
            }
            return@Row
        }

        // --- ZONE 2: Playlists + Accordion Categories ---
        if (state.selectedSection == AppSection.LIVE || state.selectedSection == AppSection.VOD || state.selectedSection == AppSection.SERIES) {
            Column(
                modifier = Modifier
                    .width(248.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.surface)
                    .padding(10.dp)
                    .focusRequester(categoryRequester)
                    .focusGroup()
                    .focusRestorer()
                    .focusProperties {
                        left = railRequester
                        right = contentRequester
                    }
            ) {
                // Playlist selector accordion when multiple playlists exist
                if (playlists.size > 1) {
                    Text(
                        "LİSTELER (${playlists.size})",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.primary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                    playlists.forEach { pl ->
                        val active = pl.id == state.activePlaylistId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .tvFocusSurface(
                                    selected = active,
                                    baseBackground = if (active) palette.primarySoft else Color.Transparent,
                                    onClick = { onSelectPlaylist(pl.id) }
                                )
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                pl.name,
                                style = MaterialTheme.typography.titleSmall,
                                color = palette.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                "${pl.liveCount + pl.vodCount + pl.seriesCount}",
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.textSecondary
                            )
                        }
                    }
                    HorizontalDivider(color = palette.border, modifier = Modifier.padding(vertical = 6.dp))
                }

                Text(
                    "KATEGORİLER",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.primary,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )

                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                    contentPadding = PaddingValues(bottom = 16.dp)
                ) {
                    item {
                        TvCategoryRow(
                            name = "Tümü",
                            count = state.categories.sumOf { it.count },
                            selected = state.selectedCategory.isEmpty(),
                            onClick = { onSelectCategory("") }
                        )
                    }
                    items(customGroups, key = { "grp_${it.id}" }) { grp ->
                        val grpKey = "${MainViewModel.CUSTOM_GROUP_PREFIX}${grp.id}"
                        TvCategoryRow(
                            name = "★ ${grp.name}",
                            count = 0,
                            selected = state.selectedCategory == grpKey,
                            onClick = { onSelectCategory(grpKey) }
                        )
                    }
                    items(state.categories, key = { it.categoryName }) { cat ->
                        TvCategoryRow(
                            name = cat.categoryName,
                            count = cat.count,
                            selected = state.selectedCategory == cat.categoryName,
                            onClick = { onSelectCategory(cat.categoryName) }
                        )
                    }
                }
            }
        }

        // --- ZONE 3 + 4: Channels + Synced EPG (Live) OR Poster Grid (VOD/Series) ---
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(14.dp))
                .background(palette.surface)
                .padding(12.dp)
                .focusRequester(contentRequester)
                .focusGroup()
                .focusRestorer()
                .focusProperties {
                    left = if (state.selectedSection == AppSection.FAVORITES || state.selectedSection == AppSection.RECENT) {
                        railRequester
                    } else {
                        categoryRequester
                    }
                }
        ) {
            when (state.selectedSection) {
                AppSection.LIVE -> {
                    // Top Mini Live Preview + Focused Channel EPG Details
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(148.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.background)
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .aspectRatio(16f / 9f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color.Black),
                            contentAlignment = Alignment.Center
                        ) {
                            val previewItem = focusedChannel ?: state.items.firstOrNull()
                            if (previewEnabled && !isFullscreenPlayerOpen && previewItem != null && previewItem.streamUrl.startsWith("http")) {
                                TvLivePreviewMiniPlayer(url = previewItem.streamUrl)
                            } else {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = null, tint = palette.primary, modifier = Modifier.size(32.dp))
                                    Text("Önizleme", style = MaterialTheme.typography.labelSmall, color = palette.textSecondary)
                                }
                            }
                        }

                        val activeItem = focusedChannel ?: state.items.firstOrNull()
                        val activeEpg = activeItem?.let { state.nowNextMap[it.epgChannelId.ifBlank { it.itemId }] }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = activeItem?.name ?: "Canlı TV",
                                style = MaterialTheme.typography.titleLarge,
                                color = palette.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = activeEpg?.now?.title ?: activeItem?.categoryName.orEmpty(),
                                style = MaterialTheme.typography.titleSmall,
                                color = palette.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (activeEpg?.now != null) {
                                LinearProgressIndicator(
                                    progress = { activeEpg.progressFraction() },
                                    color = palette.primary,
                                    trackColor = palette.border,
                                    modifier = Modifier
                                        .fillMaxWidth(0.75f)
                                        .height(4.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                )
                                Text(
                                    text = "Kalan: ${activeEpg.remainingMinutes()} dk" +
                                        (activeEpg.next?.title?.let { "  •  Sonraki: $it" }.orEmpty()),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            } else {
                                Text(
                                    text = "OK: Tam Ekran Aç  •  CH+/CH-: Kanal Değiştir  •  0-9: Numara ile Geç",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.textSecondary
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    if (state.isLoadingItems) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = palette.primary)
                        }
                    } else {
                        // Composite synchronized Channel + EPG rows (zero scroll drift!)
                        LazyColumn(
                            state = channelListState,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            contentPadding = PaddingValues(bottom = 20.dp)
                        ) {
                            itemsIndexed(state.items, key = { _, it -> "${it.playlistId}|${it.kind}|${it.itemId}|${it.rowId}" }) { index, channel ->
                                val epg = state.nowNextMap[channel.epgChannelId.ifBlank { channel.itemId }]
                                TvChannelWithEpgRow(
                                    number = index + 1,
                                    channel = channel,
                                    epg = epg,
                                    onFocused = {
                                        focusedChannel = channel
                                        focusMemory.remember(TvFocusMemoryStore.SCOPE_TV_CHANNELS, "${channel.kind}:${channel.itemId}")
                                    },
                                    onLongClick = { onLongClickItem(channel) },
                                    onClick = {
                                        focusMemory.remember(TvFocusMemoryStore.SCOPE_TV_CHANNELS, "${channel.kind}:${channel.itemId}")
                                        onPlayItem(channel)
                                    }
                                )
                            }
                        }
                    }
                }

                AppSection.VOD, AppSection.SERIES -> {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (state.selectedSection == AppSection.VOD) "Filmler (${state.items.size})" else "Diziler (${state.items.size})",
                            style = MaterialTheme.typography.titleLarge,
                            color = palette.textPrimary
                        )
                        GridDensityQuickButton(
                            density = posterGridDensity,
                            onSelect = onSetPosterGridDensity,
                            isTv = true
                        )
                    }
                    if (state.isLoadingItems) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = palette.primary)
                        }
                    } else {
                        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                            val spec = GridDensityCalculator.calculate(
                                availableWidthDp = maxWidth.value,
                                availableHeightDp = maxHeight.value,
                                density = posterGridDensity,
                                isTvMode = true,
                                isLiveCard = false
                            )
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(spec.columns),
                                horizontalArrangement = Arrangement.spacedBy(spec.horizontalSpacing),
                                verticalArrangement = Arrangement.spacedBy(spec.verticalSpacing),
                                contentPadding = PaddingValues(6.dp),
                                modifier = Modifier.fillMaxSize().testTag("tv_columns_poster_grid_${posterGridDensity.key}")
                            ) {
                                items(state.items, key = { "${it.playlistId}|${it.kind}|${it.itemId}|${it.rowId}" }) { item ->
                                    TvAdaptivePosterCard(
                                        item = item,
                                        spec = spec,
                                        onLongClick = { onLongClickItem(item) },
                                        onClick = { onPlayItem(item) }
                                    )
                                }
                            }
                        }
                    }
                }

                AppSection.FAVORITES -> {
                    TvLibraryListView("Favoriler (${favorites.size})", favorites, onPlayLibraryItem)
                }

                AppSection.RECENT -> {
                    TvLibraryListView("Son İzlenenler (${recent.size})", recent, onPlayLibraryItem)
                }

                else -> Unit
            }
        }
    }
}

@Composable
private fun TvRailItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    val palette = LocalKizilkanPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .tvFocusSurface(selected = selected, scaleOnFocus = 1.0f, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint = if (selected) palette.primary else palette.textSecondary,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall,
            color = if (selected) palette.textPrimary else palette.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun TvCategoryRow(
    name: String,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit
) {
    val palette = LocalKizilkanPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .tvFocusSurface(selected = selected, scaleOnFocus = 1.0f, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = name,
            style = MaterialTheme.typography.bodyMedium,
            color = if (selected) palette.textPrimary else palette.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) palette.primary else palette.textSecondary
        )
    }
}

@Composable
private fun TvChannelWithEpgRow(
    number: Int,
    channel: MediaItemEntity,
    epg: NowNextEpg?,
    onFocused: () -> Unit,
    onLongClick: () -> Unit,
    onClick: () -> Unit
) {
    val palette = LocalKizilkanPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .tvFocusSurface(
                scaleOnFocus = 1.0f,
                baseBackground = palette.surfaceElevated.copy(alpha = 0.55f),
                onFocused = onFocused,
                onLongClick = onLongClick,
                onClick = onClick
            )
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = number.toString().padStart(3, ' '),
            style = MaterialTheme.typography.labelMedium,
            color = palette.textSecondary,
            modifier = Modifier.width(34.dp)
        )
        AsyncImage(
            model = channel.logoUrl.ifBlank { null },
            contentDescription = channel.name,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(palette.background)
        )
        Column(modifier = Modifier.weight(0.45f)) {
            Text(
                text = channel.name,
                style = MaterialTheme.typography.titleSmall,
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = channel.categoryName + if (channel.tvArchive) " • Arşiv" else "",
                style = MaterialTheme.typography.labelSmall,
                color = palette.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        // Synchronized Zone 4 EPG Cell
        Column(modifier = Modifier.weight(0.55f)) {
            if (epg?.now != null) {
                Text(
                    text = epg.now.title,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(3.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LinearProgressIndicator(
                        progress = { epg.progressFraction() },
                        color = palette.primary,
                        trackColor = palette.border,
                        modifier = Modifier
                            .weight(1f)
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp))
                    )
                    Text(
                        text = "${epg.remainingMinutes()} dk",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.textSecondary
                    )
                }
            } else {
                Text(
                    text = "Program bilgisi yok",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textSecondary.copy(alpha = 0.5f)
                )
            }
        }
    }
}

@Composable
private fun TvPosterCard(
    item: MediaItemEntity,
    onLongClick: () -> Unit,
    onClick: () -> Unit
) {
    val palette = LocalKizilkanPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .tvFocusSurface(
                scaleOnFocus = 1.05f,
                shape = RoundedCornerShape(12.dp),
                baseBackground = palette.surfaceElevated,
                onLongClick = onLongClick,
                onClick = onClick
            )
            .padding(6.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(8.dp))
                .background(palette.background)
        ) {
            AsyncImage(
                model = item.logoUrl.ifBlank { null },
                contentDescription = item.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            if (item.rating.isNotBlank()) {
                Surface(
                    color = Color(0xCC000000),
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(Icons.Default.Star, contentDescription = null, tint = palette.warning, modifier = Modifier.size(12.dp))
                        Text(item.rating.take(4), style = MaterialTheme.typography.labelSmall, color = Color.White)
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = item.name,
            style = MaterialTheme.typography.bodyMedium,
            color = palette.textPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun TvLibraryListView(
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
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
                                .size(40.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(palette.background)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(entry.itemName.ifBlank { entry.itemId }, style = MaterialTheme.typography.titleSmall, color = palette.textPrimary)
                            Text(entry.categoryName.ifBlank { entry.kind.uppercase() }, style = MaterialTheme.typography.labelSmall, color = palette.textSecondary)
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

/**
 * Debounced (450ms) lightweight live preview player that stops & releases cleanly
 * the instant the user navigates away or opens fullscreen playback (zero dual connection).
 */
@Composable
internal fun TvLivePreviewMiniPlayer(url: String) {
    val context = LocalContext.current
    val exo = remember(context) {
        ExoPlayer.Builder(context).build().apply {
            volume = 0f
            playWhenReady = true
        }
    }

    LaunchedEffect(url) {
        exo.stop()
        exo.clearMediaItems()
        delay(450L)
        exo.setMediaItem(MediaItem.fromUri(url))
        exo.prepare()
        exo.playWhenReady = true
    }

    DisposableEffect(exo) {
        onDispose {
            exo.stop()
            exo.release()
        }
    }

    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                useController = false
                player = exo
            }
        },
        modifier = Modifier.fillMaxSize()
    )
}
