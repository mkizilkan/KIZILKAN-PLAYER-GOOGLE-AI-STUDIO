package com.example.ui.mobile

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.db.CustomGroupEntity
import com.example.data.db.LibraryStateEntity
import com.example.data.db.MediaItemEntity
import com.example.data.db.PlaylistEntity
import com.example.data.iptv.NowNextEpg
import com.example.data.iptv.RefreshDiffReport
import com.example.data.prefs.ParentalPolicy
import com.example.data.prefs.PosterGridDensity
import com.example.ui.common.GridDensityCalculator
import com.example.ui.common.GridDensityQuickButton
import com.example.ui.common.GridDensitySpec
import com.example.ui.player.CastRouteButtonView
import com.example.ui.theme.LocalKizilkanPalette
import com.example.ui.viewmodel.AppSection
import com.example.ui.viewmodel.CatalogUiState
import com.example.ui.viewmodel.MainViewModel

/**
 * S5: Streamlined Mobile / Tablet Home Screen
 * - Branded TopBar (Ay-Yıldız icon + glowing KIZILKAN, playlist pill, colored count badges, Cast/Multi-View/Refresh/EPG/Overflow)
 * - Section tabs (Canlı TV / Filmler / Diziler) directly under header
 * - 4 primary bottom tabs (Canlı TV / Arama / Favoriler / Ayarlar) with no floating FAB obstruction
 */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun MobileHomeScreen(
    state: CatalogUiState,
    playlists: List<PlaylistEntity>,
    favorites: List<LibraryStateEntity>,
    recent: List<LibraryStateEntity>,
    customGroups: List<CustomGroupEntity> = emptyList(),
    lockedCategories: Set<String> = emptySet(),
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
    onOpenPlaylistSelect: () -> Unit = {},
    onOpenDownloads: () -> Unit = {},
    onOpenRecordings: () -> Unit = {},
    onOpenStats: () -> Unit = {},
    onOpenProfiles: () -> Unit = {},
    onSignOutProfile: () -> Unit = {},
    onOpenMultiView: () -> Unit = {},
    onOpenCatchupArchive: () -> Unit = {},
    onOpenTransferHub: () -> Unit = {},
    refreshDiff: RefreshDiffReport? = null,
    onDismissDiff: () -> Unit = {}
) {
    val palette = LocalKizilkanPalette.current
    val activePlaylist = playlists.firstOrNull { it.id == state.activePlaylistId }
    var playlistMenuExpanded by remember { mutableStateOf(false) }
    var moreMenuExpanded by remember { mutableStateOf(false) }

    val favoriteKeySet = remember(favorites) {
        favorites.map { "${it.playlistId}|${it.kind}|${it.itemId}" }.toSet()
    }

    val isCatalogSection = state.selectedSection in listOf(AppSection.LIVE, AppSection.VOD, AppSection.SERIES)

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWide = maxWidth >= 600.dp

        Scaffold(
            containerColor = palette.background,
            topBar = {
                Column(modifier = Modifier.fillMaxWidth().background(palette.surface)) {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = palette.surface,
                            titleContentColor = palette.textPrimary
                        ),
                        title = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Image(
                                    painter = painterResource(id = R.drawable.ic_launcher_foreground),
                                    contentDescription = "KIZILKAN Logo",
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(palette.primary.copy(alpha = 0.16f))
                                )
                                Column {
                                    Text(
                                        text = "KIZILKAN",
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontWeight = FontWeight.Black,
                                            letterSpacing = 1.2.sp,
                                            shadow = Shadow(
                                                color = palette.primary.copy(alpha = 0.65f),
                                                offset = Offset(0f, 0f),
                                                blurRadius = 10f
                                            )
                                        ),
                                        color = palette.textPrimary,
                                        maxLines = 1
                                    )
                                    Box {
                                        Surface(
                                            color = palette.surfaceElevated,
                                            shape = RoundedCornerShape(999.dp),
                                            border = BorderStroke(1.dp, palette.border),
                                            modifier = Modifier
                                                .clickable(enabled = playlists.isNotEmpty()) { playlistMenuExpanded = true }
                                                .testTag("playlist_selector_button")
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                                            ) {
                                                Text(
                                                    text = activePlaylist?.name ?: "Liste Seçilmedi",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = palette.textSecondary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                if (playlists.isNotEmpty()) {
                                                    Icon(
                                                        Icons.Default.ArrowDropDown,
                                                        contentDescription = null,
                                                        tint = palette.textSecondary,
                                                        modifier = Modifier.size(14.dp)
                                                    )
                                                }
                                            }
                                        }
                                        DropdownMenu(
                                            expanded = playlistMenuExpanded,
                                            onDismissRequest = { playlistMenuExpanded = false }
                                        ) {
                                            playlists.forEach { pl ->
                                                DropdownMenuItem(
                                                    text = {
                                                        Text(
                                                            "${pl.name} (${pl.source.uppercase()})",
                                                            fontWeight = if (pl.id == state.activePlaylistId) FontWeight.Bold else FontWeight.Normal
                                                        )
                                                    },
                                                    onClick = {
                                                        playlistMenuExpanded = false
                                                        onSelectPlaylist(pl.id)
                                                    }
                                                )
                                            }
                                            HorizontalDivider()
                                            DropdownMenuItem(
                                                text = { Text("Yeni Liste Ekle", color = palette.primary, fontWeight = FontWeight.Bold) },
                                                onClick = { playlistMenuExpanded = false; onOpenAddPlaylist() }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Tüm Listeleri Yönet…") },
                                                onClick = { playlistMenuExpanded = false; onOpenPlaylistSelect() }
                                            )
                                        }
                                    }
                                }
                            }
                        },
                        actions = {
                            CastRouteButtonView(modifier = Modifier.size(44.dp))
                            IconButton(onClick = onOpenMultiView, modifier = Modifier.testTag("mobile_multiview_button")) {
                                Icon(Icons.Default.GridView, contentDescription = "Çoklu Ekran", tint = palette.textPrimary)
                            }
                            if (activePlaylist != null) {
                                IconButton(onClick = onRefreshPlaylist, modifier = Modifier.testTag("mobile_refresh_button")) {
                                    Icon(Icons.Default.Refresh, contentDescription = "Yenile", tint = palette.textPrimary)
                                }
                            }
                            IconButton(onClick = onOpenEpgScreen, modifier = Modifier.testTag("mobile_epg_button")) {
                                Icon(Icons.Default.CalendarMonth, contentDescription = "TV Rehberi", tint = palette.textPrimary)
                            }
                            Box {
                                IconButton(
                                    onClick = { moreMenuExpanded = true },
                                    modifier = Modifier.testTag("mobile_more_menu_button")
                                ) {
                                    Icon(Icons.Default.MoreVert, contentDescription = "Daha fazla", tint = palette.textPrimary)
                                }
                                DropdownMenu(
                                    expanded = moreMenuExpanded,
                                    onDismissRequest = { moreMenuExpanded = false }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Liste Ekle", color = palette.primary, fontWeight = FontWeight.Bold) },
                                        onClick = { moreMenuExpanded = false; onOpenAddPlaylist() }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Listelerim") },
                                        onClick = { moreMenuExpanded = false; onOpenPlaylistSelect() }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Yerel Medya") },
                                        onClick = { moreMenuExpanded = false; onOpenLocalMedia() }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("TV Arşivi (Catch-Up)") },
                                        onClick = { moreMenuExpanded = false; onOpenCatchupArchive() }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Telefon ↔ TV Aktarım (Wi-Fi / QR)") },
                                        onClick = { moreMenuExpanded = false; onOpenTransferHub() }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Çevrimdışı İndirmeler") },
                                        onClick = { moreMenuExpanded = false; onOpenDownloads() }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Kayıtlarım") },
                                        onClick = { moreMenuExpanded = false; onOpenRecordings() }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Son İzlenenler") },
                                        onClick = { moreMenuExpanded = false; onSelectSection(AppSection.RECENT) }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("İzleme İstatistikleri") },
                                        onClick = { moreMenuExpanded = false; onOpenStats() }
                                    )
                                    HorizontalDivider()
                                    DropdownMenuItem(
                                        text = { Text("Profil Değiştir") },
                                        onClick = { moreMenuExpanded = false; onOpenProfiles() }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Profilden Çık", color = palette.danger) },
                                        onClick = { moreMenuExpanded = false; onSignOutProfile() }
                                    )
                                }
                            }
                        }
                    )

                    // Colored content count badges + Section switcher tabs under header
                    if (activePlaylist != null && isCatalogSection) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SectionCountPill(
                                label = "Canlı",
                                count = activePlaylist.liveCount,
                                icon = Icons.Default.LiveTv,
                                accent = Color(0xFF4CAF50),
                                selected = state.selectedSection == AppSection.LIVE,
                                onClick = { onSelectSection(AppSection.LIVE) },
                                modifier = Modifier.weight(1f).testTag("nav_live")
                            )
                            SectionCountPill(
                                label = "Filmler",
                                count = activePlaylist.vodCount,
                                icon = Icons.Default.Movie,
                                accent = Color(0xFF42A5F5),
                                selected = state.selectedSection == AppSection.VOD,
                                onClick = { onSelectSection(AppSection.VOD) },
                                modifier = Modifier.weight(1f).testTag("nav_vod")
                            )
                            SectionCountPill(
                                label = "Diziler",
                                count = activePlaylist.seriesCount,
                                icon = Icons.Default.Tv,
                                accent = Color(0xFFAB47BC),
                                selected = state.selectedSection == AppSection.SERIES,
                                onClick = { onSelectSection(AppSection.SERIES) },
                                modifier = Modifier.weight(1f).testTag("nav_series")
                            )
                        }
                    }
                    HorizontalDivider(color = palette.border)
                }
            },
            bottomBar = {
                if (!isWide) {
                    NavigationBar(containerColor = palette.surface) {
                        NavigationBarItem(
                            selected = isCatalogSection,
                            onClick = { if (!isCatalogSection) onSelectSection(AppSection.LIVE) },
                            icon = { Icon(Icons.Default.LiveTv, contentDescription = "Canlı TV") },
                            label = { Text("Canlı TV", maxLines = 1) },
                            modifier = Modifier.testTag("bottom_nav_home")
                        )
                        NavigationBarItem(
                            selected = state.isSearchOpen,
                            onClick = onOpenSearch,
                            icon = { Icon(Icons.Default.Search, contentDescription = "Arama") },
                            label = { Text("Arama", maxLines = 1) },
                            modifier = Modifier.testTag("mobile_search_button")
                        )
                        NavigationBarItem(
                            selected = state.selectedSection == AppSection.FAVORITES,
                            onClick = { onSelectSection(AppSection.FAVORITES) },
                            icon = { Icon(Icons.Default.Favorite, contentDescription = "Favoriler") },
                            label = { Text("Favoriler", maxLines = 1) },
                            modifier = Modifier.testTag("nav_favorites")
                        )
                        NavigationBarItem(
                            selected = false,
                            onClick = onOpenSettings,
                            icon = { Icon(Icons.Default.Settings, contentDescription = "Ayarlar") },
                            label = { Text("Ayarlar", maxLines = 1) },
                            modifier = Modifier.testTag("mobile_settings_button")
                        )
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (isWide) {
                    NavigationRail(containerColor = palette.surface) {
                        NavigationRailItem(
                            selected = isCatalogSection,
                            onClick = { if (!isCatalogSection) onSelectSection(AppSection.LIVE) },
                            icon = { Icon(Icons.Default.LiveTv, contentDescription = "Canlı TV") },
                            label = { Text("Canlı TV") }
                        )
                        NavigationRailItem(
                            selected = state.isSearchOpen,
                            onClick = onOpenSearch,
                            icon = { Icon(Icons.Default.Search, contentDescription = "Arama") },
                            label = { Text("Arama") }
                        )
                        NavigationRailItem(
                            selected = state.selectedSection == AppSection.FAVORITES,
                            onClick = { onSelectSection(AppSection.FAVORITES) },
                            icon = { Icon(Icons.Default.Favorite, contentDescription = "Favoriler") },
                            label = { Text("Favoriler") }
                        )
                        NavigationRailItem(
                            selected = false,
                            onClick = onOpenSettings,
                            icon = { Icon(Icons.Default.Settings, contentDescription = "Ayarlar") },
                            label = { Text("Ayarlar") }
                        )
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    if (playlists.isEmpty() && state.selectedSection !in listOf(AppSection.FAVORITES, AppSection.RECENT)) {
                        EmptyPlaylistHero(onOpenAddPlaylist = onOpenAddPlaylist, onOpenLocalMedia = onOpenLocalMedia)
                    } else {
                        when (state.selectedSection) {
                            AppSection.LIVE -> {
                                Column(modifier = Modifier.fillMaxSize()) {
                                    refreshDiff?.let { diff ->
                                        Surface(
                                            color = palette.primarySoft,
                                            modifier = Modifier.fillMaxWidth().clickable { onDismissDiff() }
                                        ) {
                                            Text(
                                                "${diff.playlistName}: ${diff.summaryText()} (Kapatmak için dokun)",
                                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                                style = MaterialTheme.typography.labelMedium,
                                                color = Color.White
                                            )
                                        }
                                    }
                                    CategoryChipRow(
                                        customGroups = customGroups,
                                        categories = state.categories.map { it.categoryName to it.count },
                                        lockedCategories = lockedCategories,
                                        sessionUnlockedCategories = state.sessionUnlockedCategories,
                                        selected = state.selectedCategory,
                                        onSelect = onSelectCategory
                                    )
                                    if (state.isLoadingItems) {
                                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                            CircularProgressIndicator(color = palette.primary)
                                        }
                                    } else {
                                        LazyColumn(
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            items(state.items, key = { "${it.playlistId}|${it.kind}|${it.itemId}|${it.rowId}" }) { channel ->
                                                val key = "${channel.playlistId}|${channel.kind}|${channel.itemId}"
                                                val epg = state.nowNextMap[channel.epgChannelId.ifBlank { channel.itemId }]
                                                MobileLiveChannelCard(
                                                    channel = channel,
                                                    epg = epg,
                                                    isFavorite = favoriteKeySet.contains(key),
                                                    onClick = { onPlayItem(channel) },
                                                    onLongClick = { onLongClickItem(channel) },
                                                    onToggleFavorite = { onToggleFavorite(channel) }
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            AppSection.VOD, AppSection.SERIES -> {
                                Column(modifier = Modifier.fillMaxSize()) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(end = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(modifier = Modifier.weight(1f)) {
                                            CategoryChipRow(
                                                customGroups = customGroups,
                                                categories = state.categories.map { it.categoryName to it.count },
                                                lockedCategories = lockedCategories,
                                                sessionUnlockedCategories = state.sessionUnlockedCategories,
                                                selected = state.selectedCategory,
                                                onSelect = onSelectCategory
                                            )
                                        }
                                        GridDensityQuickButton(
                                            density = posterGridDensity,
                                            onSelect = onSetPosterGridDensity,
                                            isTv = false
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
                                                isTvMode = false,
                                                isLiveCard = false
                                            )
                                            LazyVerticalGrid(
                                                columns = GridCells.Fixed(spec.columns),
                                                contentPadding = PaddingValues(if (spec.isUltraCompact) 8.dp else 12.dp),
                                                horizontalArrangement = Arrangement.spacedBy(spec.horizontalSpacing),
                                                verticalArrangement = Arrangement.spacedBy(spec.verticalSpacing),
                                                modifier = Modifier.fillMaxSize().testTag("mobile_poster_grid_${posterGridDensity.key}")
                                            ) {
                                                items(state.items, key = { "${it.playlistId}|${it.kind}|${it.itemId}|${it.rowId}" }) { item ->
                                                    MobilePosterCard(
                                                        item = item,
                                                        spec = spec,
                                                        onClick = { onPlayItem(item) },
                                                        onLongClick = { onLongClickItem(item) }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            AppSection.FAVORITES -> {
                                MobileLibraryList("Favoriler", favorites, onPlayLibraryItem)
                            }

                            AppSection.RECENT -> {
                                MobileLibraryList("Son İzlenenler", recent, onPlayLibraryItem)
                            }

                            else -> Unit
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionCountPill(
    label: String,
    count: Int,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Color,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalKizilkanPalette.current
    Surface(
        color = if (selected) accent.copy(alpha = 0.22f) else palette.surfaceElevated,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, if (selected) accent else palette.border),
        modifier = modifier.clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(icon, contentDescription = null, tint = if (selected) accent else palette.textSecondary, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) palette.textPrimary else palette.textSecondary,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            Spacer(Modifier.width(4.dp))
            Surface(
                color = accent.copy(alpha = if (selected) 0.35f else 0.16f),
                shape = RoundedCornerShape(999.dp)
            ) {
                Text(
                    text = GridDensityCalculator.formatCompactCount(count),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = accent,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                )
            }
        }
    }
}

@Composable
private fun EmptyPlaylistHero(
    onOpenAddPlaylist: () -> Unit,
    onOpenLocalMedia: () -> Unit
) {
    val palette = LocalKizilkanPalette.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(76.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(palette.primarySoft),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Default.LiveTv, contentDescription = null, tint = palette.primary, modifier = Modifier.size(40.dp))
        }
        Spacer(Modifier.height(18.dp))
        Text("KIZILKAN Player Hazır", style = MaterialTheme.typography.headlineMedium, color = palette.textPrimary)
        Spacer(Modifier.height(8.dp))
        Text(
            "M3U (URL veya dosya), Xtream Codes API veya MAG/Stalker portal listenizi ekleyin; yüksek hızlı Media3 & LibMPV motorlarıyla hemen izlemeye başlayın.",
            style = MaterialTheme.typography.bodyMedium,
            color = palette.textSecondary
        )
        Spacer(Modifier.height(22.dp))
        Button(
            onClick = onOpenAddPlaylist,
            colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
            modifier = Modifier.testTag("empty_add_playlist_btn")
        ) {
            Icon(Icons.Default.Add, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Liste Ekle")
        }
        Spacer(Modifier.height(10.dp))
        Surface(
            color = palette.surfaceElevated,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.clickable(onClick = onOpenLocalMedia)
        ) {
            Text(
                "Veya Cihazdaki Yerel Medyayı Aç",
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                style = MaterialTheme.typography.labelLarge,
                color = palette.textPrimary
            )
        }
    }
}

@Composable
private fun CategoryChipRow(
    customGroups: List<CustomGroupEntity>,
    categories: List<Pair<String, Int>>,
    lockedCategories: Set<String>,
    sessionUnlockedCategories: Set<String>,
    selected: String,
    onSelect: (String) -> Unit
) {
    val palette = LocalKizilkanPalette.current
    LazyRow(
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            FilterChip(
                selected = selected.isEmpty(),
                onClick = { onSelect("") },
                label = { Text("Tümü") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = palette.primary,
                    selectedLabelColor = Color.White
                )
            )
        }
        items(customGroups, key = { "grp_${it.id}" }) { grp ->
            val key = "${MainViewModel.CUSTOM_GROUP_PREFIX}${grp.id}"
            FilterChip(
                selected = selected == key,
                onClick = { onSelect(key) },
                label = { Text("★ ${grp.name}") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = palette.primary,
                    selectedLabelColor = Color.White
                )
            )
        }
        items(categories, key = { it.first }) { (name, count) ->
            val isExplicitLocked = ParentalPolicy.isCategoryExplicitlyLocked(name, lockedCategories)
            val isSessionOpen = isExplicitLocked && ParentalPolicy.isCategoryUnlockedInSession(name, sessionUnlockedCategories)
            FilterChip(
                selected = selected == name,
                onClick = { onSelect(name) },
                leadingIcon = if (isExplicitLocked) {
                    {
                        Icon(
                            imageVector = if (isSessionOpen) Icons.Default.LockOpen else Icons.Default.Lock,
                            contentDescription = if (isSessionOpen) "Oturumda kilidi açık" else "Kilitli kategori",
                            modifier = Modifier.size(15.dp)
                        )
                    }
                } else null,
                label = { Text("$name ($count)") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = palette.primary,
                    selectedLabelColor = Color.White
                )
            )
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun MobileLiveChannelCard(
    channel: MediaItemEntity,
    epg: NowNextEpg?,
    isFavorite: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onToggleFavorite: () -> Unit
) {
    val palette = LocalKizilkanPalette.current
    Card(
        colors = CardDefaults.cardColors(containerColor = palette.surface),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AsyncImage(
                model = channel.logoUrl.ifBlank { null },
                contentDescription = channel.name,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(palette.background)
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = channel.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (RefreshDiffReport.isNewItem(channel.addedAtMs)) {
                        Surface(color = palette.primary, shape = RoundedCornerShape(4.dp)) {
                            Text("YENİ", modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp), style = MaterialTheme.typography.labelSmall, color = Color.White)
                        }
                    }
                }
                if (epg?.now != null) {
                    Text(
                        text = epg.now.title,
                        style = MaterialTheme.typography.bodySmall,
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
                        text = channel.categoryName + if (channel.tvArchive) " • Catch-Up" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textSecondary,
                        maxLines = 1
                    )
                }
            }
            IconButton(onClick = onToggleFavorite) {
                Icon(
                    imageVector = if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    contentDescription = "Favori",
                    tint = if (isFavorite) palette.primary else palette.textSecondary
                )
            }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun MobilePosterCard(
    item: MediaItemEntity,
    spec: GridDensitySpec,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val palette = LocalKizilkanPalette.current
    val corner = if (spec.isUltraCompact) 8.dp else if (spec.isCompact) 10.dp else 12.dp
    Card(
        colors = CardDefaults.cardColors(containerColor = palette.surface),
        shape = RoundedCornerShape(corner),
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(spec.cardAspectRatio)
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
                        modifier = Modifier.align(Alignment.TopStart).padding(if (spec.isCompact) 4.dp else 6.dp)
                    ) {
                        Text(
                            "YENİ",
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = if (spec.isCompact) 9.sp else 11.sp,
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
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(if (spec.isCompact) 4.dp else 6.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = if (spec.isCompact) 4.dp else 5.dp, vertical = 2.dp),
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
            Text(
                text = item.name,
                modifier = Modifier.padding(
                    horizontal = if (spec.isUltraCompact) 5.dp else 8.dp,
                    vertical = if (spec.isUltraCompact) 4.dp else 7.dp
                ),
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
}

@Composable
private fun MobileLibraryList(
    title: String,
    entries: List<LibraryStateEntity>,
    onPlay: (LibraryStateEntity) -> Unit
) {
    val palette = LocalKizilkanPalette.current
    if (entries.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("$title listeniz henüz boş", style = MaterialTheme.typography.bodyLarge, color = palette.textSecondary)
        }
    } else {
        LazyColumn(
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(entries, key = { it.id }) { entry ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = palette.surface),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onPlay(entry) }
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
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
                            Text(entry.itemName.ifBlank { entry.itemId }, style = MaterialTheme.typography.titleSmall, color = palette.textPrimary)
                            Text(entry.categoryName.ifBlank { entry.kind.uppercase() }, style = MaterialTheme.typography.labelSmall, color = palette.textSecondary)
                        }
                        if (entry.isWatched) {
                            Surface(color = palette.success.copy(alpha = 0.2f), shape = RoundedCornerShape(6.dp)) {
                                Text("İzlendi", modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp), style = MaterialTheme.typography.labelSmall, color = palette.success)
                            }
                        } else if (entry.positionSec > 5 && entry.durationSec > 0) {
                            Text("${entry.positionSec / 60} dk", style = MaterialTheme.typography.labelSmall, color = palette.primary)
                        }
                    }
                }
            }
        }
    }
}
