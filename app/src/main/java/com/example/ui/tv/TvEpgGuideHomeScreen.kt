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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import com.example.ui.viewmodel.MainViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * TV Box Layout #4: Classic EPG TV Guide (Televizo / OTT Navigator style).
 * - Top 34%: Left Live Preview Mini-Screen + Right Now/Next Program Detail & Quick Section Switcher
 * - Bottom 66%: Left Category Rail + Right Multi-Channel Timeline EPG Guide (or 4/8/12/16 Poster Wall for VOD/Series)
 */
@OptIn(ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)
@Composable
fun TvEpgGuideHomeScreen(bundle: TvHomeBundle) {
    val palette = LocalKizilkanPalette.current
    val state = bundle.state
    val focusMemory = LocalTvFocusMemory.current
    val restoreRequest by focusMemory.restoreRequest.collectAsState()

    val categoryRequester = remember { FocusRequester() }
    val guideRequester = remember { FocusRequester() }
    val channelListState = rememberLazyListState()
    var focusedChannel by remember(state.activePlaylistId, state.selectedCategory) {
        mutableStateOf<MediaItemEntity?>(null)
    }

    val timeFmt = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val nowMs = remember { System.currentTimeMillis() }
    val slotLabels = remember(nowMs) {
        listOf(
            "ŞİMDİ (${timeFmt.format(Date(nowMs))})",
            "SONRAKİ (${timeFmt.format(Date(nowMs + 3_600_000L))})"
        )
    }

    LaunchedEffect(state.items.isNotEmpty(), state.selectedSection) {
        if (focusedChannel == null) focusedChannel = state.items.firstOrNull()
        runCatching {
            if (state.items.isNotEmpty()) guideRequester.requestFocus() else categoryRequester.requestFocus()
        }
    }

    LaunchedEffect(restoreRequest?.nonce, state.items.size) {
        val req = restoreRequest ?: return@LaunchedEffect
        if (req.scope != TvFocusMemoryStore.SCOPE_TV_CHANNELS) return@LaunchedEffect
        val idx = state.items.indexOfFirst { "${it.kind}:${it.itemId}" == req.stableKey }
        if (idx >= 0) {
            runCatching {
                channelListState.scrollToItem(idx)
                guideRequester.requestFocus()
            }
            focusMemory.fulfillRestore(req.nonce)
        }
    }

    val activePreview = focusedChannel ?: state.items.firstOrNull()
    val previewEpg = activePreview?.let { state.nowNextMap[it.epgChannelId.ifBlank { it.itemId }] }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 24.dp, vertical = 14.dp)
            .testTag("tv_layout_epg_guide"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Top Split Bar: Live Mini Preview + Active Program Metadata + Section Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(156.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(palette.surface)
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.Black),
                contentAlignment = Alignment.Center
            ) {
                if (bundle.previewEnabled && activePreview != null && activePreview.streamUrl.isNotBlank() && state.selectedSection == AppSection.LIVE && !bundle.isFullscreenPlayerOpen) {
                    TvLivePreviewMiniPlayer(url = activePreview.streamUrl)
                } else if (activePreview?.logoUrl?.isNotBlank() == true) {
                    AsyncImage(
                        model = activePreview.logoUrl,
                        contentDescription = activePreview.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().padding(14.dp)
                    )
                } else {
                    Icon(Icons.Default.LiveTv, contentDescription = null, tint = palette.primary, modifier = Modifier.size(36.dp))
                }
            }

            Column(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Quick section switcher + tools
                Row(
                    modifier = Modifier.fillMaxWidth().focusGroup().focusRestorer(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            Triple(AppSection.LIVE, "Rehber", Icons.Default.LiveTv),
                            Triple(AppSection.VOD, "Filmler", Icons.Default.Movie),
                            Triple(AppSection.SERIES, "Diziler", Icons.Default.Tv),
                            Triple(AppSection.FAVORITES, "Favori", Icons.Default.Favorite),
                            Triple(AppSection.RECENT, "Son", Icons.Default.History)
                        ).forEach { (sec, label, icon) ->
                            val selected = state.selectedSection == sec
                            Surface(
                                color = if (selected) palette.primary else palette.surfaceElevated,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.tvFocusSurface(
                                    selected = selected,
                                    baseBackground = if (selected) palette.primary else palette.surfaceElevated,
                                    onClick = { bundle.onSelectSection(sec) }
                                )
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                                    Text(label, style = MaterialTheme.typography.labelMedium, color = Color.White, maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        GridDensityQuickButton(bundle.posterGridDensity, bundle.onSetPosterGridDensity, isTv = true)
                        EpgMiniAction(Icons.Default.GridView, "Çoklu Ekran", bundle.onOpenMultiView)
                        EpgMiniAction(Icons.Default.CalendarMonth, "Tam EPG", bundle.onOpenEpgScreen)
                        EpgMiniAction(Icons.Default.Folder, "Medya", bundle.onOpenLocalMedia)
                        EpgMiniAction(Icons.Default.Search, "Ara", bundle.onOpenSearch)
                        EpgMiniAction(Icons.Default.Settings, "Ayarlar", bundle.onOpenSettings)
                    }
                }

                // Active Channel / Program Detail
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = activePreview?.name ?: "TV Rehberi Hazır",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (previewEpg?.now != null) {
                        Text(
                            text = "${previewEpg.now.title}  •  ${previewEpg.remainingMinutes()} dk kaldı",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        LinearProgressIndicator(
                            progress = { previewEpg.progressFraction() },
                            color = palette.primary,
                            trackColor = palette.border,
                            modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp))
                        )
                        if (previewEpg.next != null) {
                            Text(
                                text = "Sonraki: ${previewEpg.next.title}",
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else {
                        Text(
                            text = activePreview?.categoryName?.ifBlank { "Tüm Kanallar" } ?: "",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textSecondary,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // Bottom Split: Category Sidebar + Timeline EPG Rows (Live) or 4/8/12/16 Grid (VOD/Series)
        Row(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (state.selectedSection in listOf(AppSection.LIVE, AppSection.VOD, AppSection.SERIES)) {
                LazyColumn(
                    modifier = Modifier
                        .width(210.dp)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.surface)
                        .padding(8.dp)
                        .focusGroup()
                        .focusRequester(categoryRequester)
                        .focusRestorer(),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    item(key = "epg_cat_all") {
                        EpgCategoryRow("Tümü", state.items.size, state.selectedCategory.isEmpty()) {
                            bundle.onSelectCategory("")
                        }
                    }
                    items(bundle.customGroups, key = { "grp_${it.id}" }) { grp ->
                        val key = "${MainViewModel.CUSTOM_GROUP_PREFIX}${grp.id}"
                        EpgCategoryRow("★ ${grp.name}", null, state.selectedCategory == key) {
                            bundle.onSelectCategory(key)
                        }
                    }
                    items(state.categories, key = { it.categoryName }) { cat ->
                        EpgCategoryRow(cat.categoryName, cat.count, state.selectedCategory == cat.categoryName) {
                            bundle.onSelectCategory(cat.categoryName)
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .focusGroup()
                    .focusRequester(guideRequester)
                    .focusRestorer()
            ) {
                when (state.selectedSection) {
                    AppSection.FAVORITES -> TvSharedLibraryList("Favoriler (${bundle.favorites.size})", bundle.favorites, bundle.onPlayLibraryItem)
                    AppSection.RECENT -> TvSharedLibraryList("Son İzlenenler (${bundle.recent.size})", bundle.recent, bundle.onPlayLibraryItem)
                    AppSection.LIVE -> {
                        if (state.isLoadingItems) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(color = palette.primary)
                            }
                        } else {
                            Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                // Timeline Header Strip
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(palette.surfaceElevated)
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text("KANAL", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = palette.textSecondary, modifier = Modifier.width(210.dp))
                                    Text(slotLabels[0], style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = palette.primary, modifier = Modifier.weight(1.2f))
                                    Text(slotLabels[1], style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = palette.textSecondary, modifier = Modifier.weight(1f))
                                }

                                LazyColumn(
                                    state = channelListState,
                                    verticalArrangement = Arrangement.spacedBy(5.dp),
                                    contentPadding = PaddingValues(bottom = 18.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    itemsIndexed(state.items, key = { _, it -> "${it.playlistId}|${it.kind}|${it.itemId}|${it.rowId}" }) { index, ch ->
                                        val epg = state.nowNextMap[ch.epgChannelId.ifBlank { ch.itemId }]
                                        val stableKey = "${ch.kind}:${ch.itemId}"
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .tvFocusSurface(
                                                    scaleOnFocus = 1.01f,
                                                    shape = RoundedCornerShape(10.dp),
                                                    baseBackground = palette.surface,
                                                    onFocused = {
                                                        focusedChannel = ch
                                                        focusMemory.remember(TvFocusMemoryStore.SCOPE_TV_CHANNELS, stableKey)
                                                    },
                                                    onLongClick = { bundle.onLongClickItem(ch) },
                                                    onClick = {
                                                        focusMemory.remember(TvFocusMemoryStore.SCOPE_TV_CHANNELS, stableKey)
                                                        bundle.onPlayItem(ch)
                                                    }
                                                )
                                                .padding(horizontal = 10.dp, vertical = 9.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            // Channel badge
                                            Row(
                                                modifier = Modifier.width(210.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Text("${index + 1}", style = MaterialTheme.typography.labelSmall, color = palette.textSecondary, modifier = Modifier.width(28.dp))
                                                AsyncImage(
                                                    model = ch.logoUrl.ifBlank { null },
                                                    contentDescription = ch.name,
                                                    contentScale = ContentScale.Fit,
                                                    modifier = Modifier
                                                        .size(32.dp)
                                                        .clip(RoundedCornerShape(6.dp))
                                                        .background(palette.background)
                                                )
                                                Text(
                                                    text = ch.name,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    color = palette.textPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }

                                            // Now slot cell
                                            Surface(
                                                color = palette.primarySoft.copy(alpha = 0.55f),
                                                shape = RoundedCornerShape(8.dp),
                                                border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.35f)),
                                                modifier = Modifier.weight(1.2f)
                                            ) {
                                                Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                                                    Text(
                                                        text = epg?.now?.title ?: "Canlı Yayın",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = Color.White,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    if (epg?.now != null) {
                                                        Spacer(Modifier.height(3.dp))
                                                        LinearProgressIndicator(
                                                            progress = { epg.progressFraction() },
                                                            color = palette.primary,
                                                            trackColor = palette.border,
                                                            modifier = Modifier.fillMaxWidth().height(2.dp)
                                                        )
                                                    }
                                                }
                                            }

                                            // Next slot cell
                                            Surface(
                                                color = palette.surfaceElevated,
                                                shape = RoundedCornerShape(8.dp),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Text(
                                                    text = epg?.next?.title ?: "—",
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = palette.textSecondary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    else -> {
                        if (state.isLoadingItems) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(color = palette.primary)
                            }
                        } else {
                            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                                val spec = GridDensityCalculator.calculate(
                                    availableWidthDp = maxWidth.value,
                                    availableHeightDp = maxHeight.value,
                                    density = bundle.posterGridDensity,
                                    isTvMode = true,
                                    isLiveCard = false
                                )
                                LazyVerticalGrid(
                                    columns = GridCells.Fixed(spec.columns),
                                    horizontalArrangement = Arrangement.spacedBy(spec.horizontalSpacing),
                                    verticalArrangement = Arrangement.spacedBy(spec.verticalSpacing),
                                    contentPadding = PaddingValues(4.dp),
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    items(state.items, key = { "${it.playlistId}|${it.kind}|${it.itemId}|${it.rowId}" }) { item ->
                                        TvAdaptivePosterCard(
                                            item = item,
                                            spec = spec,
                                            onFocused = { focusedChannel = item },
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

@Composable
private fun EpgMiniAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    val palette = LocalKizilkanPalette.current
    Box(
        modifier = Modifier
            .size(34.dp)
            .tvFocusSurface(shape = RoundedCornerShape(8.dp), baseBackground = palette.surfaceElevated, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun EpgCategoryRow(
    label: String,
    count: Int?,
    selected: Boolean,
    onClick: () -> Unit
) {
    val palette = LocalKizilkanPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .tvFocusSurface(
                selected = selected,
                scaleOnFocus = 1.0f,
                shape = RoundedCornerShape(8.dp),
                baseBackground = if (selected) palette.primarySoft else Color.Transparent,
                onClick = onClick
            )
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = if (selected) Color.White else palette.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (count != null) {
            Text("$count", style = MaterialTheme.typography.labelSmall, color = palette.primary)
        }
    }
}
