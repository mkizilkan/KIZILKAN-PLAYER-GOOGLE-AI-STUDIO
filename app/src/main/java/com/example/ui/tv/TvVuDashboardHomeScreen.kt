package com.example.ui.tv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Refresh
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.common.GridDensityCalculator
import com.example.ui.common.GridDensityQuickButton
import com.example.ui.theme.LocalKizilkanPalette
import com.example.ui.viewmodel.AppSection
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * TV Box Layout #6: Vu Dashboard (Vu IPTV Player inspired Big Glass Hub).
 * - Entry Dashboard: Atmospheric radial glow background, top brand + active playlist + live clock/date bar,
 *   and 2x4 glowing glass dashboard tiles (Live TV, Movies, Series, Archive/EPG, Multi-View, Local Media, Favorites, Settings).
 * - Section Drill-Down: Entering any media hub opens a full-bleed 4/8/12/16 responsive catalog with Back returning to the hub.
 */
@OptIn(ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)
@Composable
fun TvVuDashboardHomeScreen(bundle: TvHomeBundle) {
    val palette = LocalKizilkanPalette.current
    val state = bundle.state
    val activePlaylist = bundle.playlists.firstOrNull { it.id == state.activePlaylistId }
    val focusMemory = LocalTvFocusMemory.current

    var inCatalogView by rememberSaveable { mutableStateOf(false) }
    val hubRequester = remember { FocusRequester() }
    val catalogRequester = remember { FocusRequester() }

    // Live clock for top Vu status bar
    var nowMs by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(15_000L)
        }
    }
    val clockStr = remember(nowMs) { SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(nowMs)) }
    val dateStr = remember(nowMs) { SimpleDateFormat("d MMM EEEE", Locale.forLanguageTag("tr")).format(Date(nowMs)) }

    BackHandler(enabled = inCatalogView) {
        inCatalogView = false
    }

    LaunchedEffect(inCatalogView) {
        runCatching {
            if (inCatalogView) catalogRequester.requestFocus() else hubRequester.requestFocus()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        palette.primary.copy(alpha = 0.22f),
                        palette.background,
                        Color(0xFF05070B)
                    )
                )
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 26.dp, vertical = 18.dp)
            .testTag("tv_layout_vu_dashboard")
    ) {
        if (!inCatalogView) {
            // === VU BIG GLASS CARD HUB ===
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                // Top Vu Status Bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_launcher_foreground),
                            contentDescription = "KIZILKAN Logo",
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(palette.primarySoft)
                        )
                        Column {
                            Text(
                                text = "KIZILKAN VU PANO",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 1.2.sp,
                                color = Color.White
                            )
                            Text(
                                text = activePlaylist?.let { "${it.name} • ${it.source.uppercase()}" } ?: "Liste seçin veya ekleyin",
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.focusGroup().focusRestorer()
                    ) {
                        VuTopIconPill(Icons.Default.Search, "Ara", "tv_vu_search", bundle.onOpenSearch)
                        VuTopIconPill(Icons.AutoMirrored.Filled.PlaylistPlay, "Listeler", "tv_vu_playlists", bundle.onOpenPlaylistSelect)
                        VuTopIconPill(Icons.Default.Refresh, "Yenile", "tv_vu_refresh", bundle.onRefreshPlaylist)
                        VuTopIconPill(Icons.Default.Person, "Profil", "tv_vu_profiles", bundle.onOpenProfiles)
                        Spacer(Modifier.width(6.dp))
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = clockStr,
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Text(
                                text = dateStr,
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.textSecondary
                            )
                        }
                    }
                }

                // Main 2x4 Big Glass Dashboard Tiles
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .focusGroup()
                        .focusRequester(hubRequester)
                        .focusRestorer(),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Top Row: 4 Primary Media Glass Cards
                    Row(
                        modifier = Modifier.weight(1.25f).fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        VuGlassTile(
                            title = "CANLI TV",
                            subtitle = "${GridDensityCalculator.formatCompactCount(activePlaylist?.liveCount ?: 0)} Kanal • Hızlı Zap",
                            icon = Icons.Default.LiveTv,
                            accent = Color(0xFF10B981),
                            tag = "tv_vu_tile_live",
                            modifier = Modifier.weight(1f).fillMaxSize(),
                            onClick = {
                                bundle.onSelectSection(AppSection.LIVE)
                                inCatalogView = true
                            }
                        )
                        VuGlassTile(
                            title = "FİLMLER",
                            subtitle = "${GridDensityCalculator.formatCompactCount(activePlaylist?.vodCount ?: 0)} Film • VOD Arşivi",
                            icon = Icons.Default.Movie,
                            accent = Color(0xFF3B82F6),
                            tag = "tv_vu_tile_vod",
                            modifier = Modifier.weight(1f).fillMaxSize(),
                            onClick = {
                                bundle.onSelectSection(AppSection.VOD)
                                inCatalogView = true
                            }
                        )
                        VuGlassTile(
                            title = "DİZİLER",
                            subtitle = "${GridDensityCalculator.formatCompactCount(activePlaylist?.seriesCount ?: 0)} Dizi • Sezon & Bölüm",
                            icon = Icons.Default.Tv,
                            accent = Color(0xFFA855F7),
                            tag = "tv_vu_tile_series",
                            modifier = Modifier.weight(1f).fillMaxSize(),
                            onClick = {
                                bundle.onSelectSection(AppSection.SERIES)
                                inCatalogView = true
                            }
                        )
                        VuGlassTile(
                            title = "EPG & ARŞİV",
                            subtitle = "Yayın Rehberi ve Geri Sarma",
                            icon = Icons.Default.CalendarMonth,
                            accent = Color(0xFFF59E0B),
                            tag = "tv_vu_tile_epg",
                            modifier = Modifier.weight(1f).fillMaxSize(),
                            onClick = bundle.onOpenCatchupArchive
                        )
                    }

                    // Bottom Row: 4 Utility & Library Glass Cards
                    Row(
                        modifier = Modifier.weight(0.95f).fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        VuGlassTile(
                            title = "ÇOKLU EKRAN",
                            subtitle = "Aynı Anda 2–4 Kanal İzle",
                            icon = Icons.Default.GridView,
                            accent = Color(0xFF06B6D4),
                            tag = "tv_vu_tile_multiview",
                            modifier = Modifier.weight(1f).fillMaxSize(),
                            onClick = bundle.onOpenMultiView
                        )
                        VuGlassTile(
                            title = "YEREL MEDYA",
                            subtitle = "Video, Müzik, Fotoğraf & Cast",
                            icon = Icons.Default.Folder,
                            accent = Color(0xFFEC4899),
                            tag = "tv_vu_tile_local_media",
                            modifier = Modifier.weight(1f).fillMaxSize(),
                            onClick = bundle.onOpenLocalMedia
                        )
                        VuGlassTile(
                            title = "FAVORİ & SON",
                            subtitle = "${bundle.favorites.size} Favori • ${bundle.recent.size} Son",
                            icon = Icons.Default.Favorite,
                            accent = Color(0xFFEF4444),
                            tag = "tv_vu_tile_favorites",
                            modifier = Modifier.weight(1f).fillMaxSize(),
                            onClick = {
                                bundle.onSelectSection(AppSection.FAVORITES)
                                inCatalogView = true
                            }
                        )
                        VuGlassTile(
                            title = "AYARLAR",
                            subtitle = "6 Tema, Yoğunluk ve Oynatıcı",
                            icon = Icons.Default.Settings,
                            accent = palette.primary,
                            tag = "tv_vu_tile_settings",
                            modifier = Modifier.weight(1f).fillMaxSize(),
                            onClick = bundle.onOpenSettings
                        )
                    }
                }
            }
        } else {
            // === VU SECTION CATALOG VIEW (4 / 8 / 12 / 16 DENSITY) ===
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Surface(
                            color = palette.surfaceElevated,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .tvFocusSurface(baseBackground = palette.surfaceElevated, onClick = { inCatalogView = false })
                                .testTag("tv_vu_back_to_hub")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Panoya Dön", tint = Color.White, modifier = Modifier.size(18.dp))
                                Text("Vu Panoya Dön", style = MaterialTheme.typography.labelLarge, color = Color.White)
                            }
                        }
                        Text(
                            text = when (state.selectedSection) {
                                AppSection.LIVE -> "Canlı TV (${state.items.size})"
                                AppSection.VOD -> "Filmler (${state.items.size})"
                                AppSection.SERIES -> "Diziler (${state.items.size})"
                                AppSection.FAVORITES -> "Favoriler (${bundle.favorites.size})"
                                else -> "Son İzlenenler (${bundle.recent.size})"
                            },
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        GridDensityQuickButton(bundle.posterGridDensity, bundle.onSetPosterGridDensity, isTv = true)
                        VuTopIconPill(Icons.Default.Search, "Ara", "tv_vu_cat_search", bundle.onOpenSearch)
                        VuTopIconPill(Icons.Default.Settings, "Ayarlar", "tv_vu_cat_settings", bundle.onOpenSettings)
                    }
                }

                if (state.selectedSection in listOf(AppSection.LIVE, AppSection.VOD, AppSection.SERIES)) {
                    TvCategoryChipStrip(
                        customGroups = bundle.customGroups,
                        categories = state.categories.map { it.categoryName to it.count },
                        selectedCategory = state.selectedCategory,
                        onSelectCategory = bundle.onSelectCategory
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .focusGroup()
                        .focusRequester(catalogRequester)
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
                                Text("Bu bölümde içerik bulunamadı.", color = palette.textSecondary)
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
                                    modifier = Modifier.fillMaxSize().testTag("tv_vu_grid_${bundle.posterGridDensity.key}")
                                ) {
                                    items(state.items, key = { "${it.playlistId}|${it.kind}|${it.itemId}|${it.rowId}" }) { item ->
                                        val stableKey = "${item.kind}:${item.itemId}"
                                        if (isLive) {
                                            TvAdaptiveLiveCard(
                                                channel = item,
                                                epg = state.nowNextMap[item.epgChannelId.ifBlank { item.itemId }],
                                                spec = spec,
                                                onFocused = { focusMemory.remember(TvFocusMemoryStore.SCOPE_TV_CHANNELS, stableKey) },
                                                onLongClick = { bundle.onLongClickItem(item) },
                                                onClick = { bundle.onPlayItem(item) }
                                            )
                                        } else {
                                            TvAdaptivePosterCard(
                                                item = item,
                                                spec = spec,
                                                onFocused = { focusMemory.remember(TvFocusMemoryStore.SCOPE_TV_CHANNELS, stableKey) },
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
            }
        }
    }
}

@Composable
private fun VuGlassTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    tag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val palette = LocalKizilkanPalette.current
    Box(
        modifier = modifier
            .tvFocusSurface(
                scaleOnFocus = 1.04f,
                shape = RoundedCornerShape(20.dp),
                baseBackground = palette.surface.copy(alpha = 0.84f),
                onClick = onClick
            )
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        accent.copy(alpha = 0.24f),
                        palette.surface.copy(alpha = 0.88f)
                    )
                ),
                shape = RoundedCornerShape(20.dp)
            )
            .padding(18.dp)
            .testTag(tag)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.24f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = title, tint = accent, modifier = Modifier.size(28.dp))
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Black,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun VuTopIconPill(
    icon: ImageVector,
    label: String,
    tag: String,
    onClick: () -> Unit
) {
    val palette = LocalKizilkanPalette.current
    Surface(
        color = palette.surface.copy(alpha = 0.85f),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, palette.border),
        modifier = Modifier
            .tvFocusSurface(baseBackground = palette.surface, onClick = onClick)
            .testTag(tag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(icon, contentDescription = label, tint = palette.primary, modifier = Modifier.size(16.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, color = Color.White, maxLines = 1, softWrap = false)
        }
    }
}
