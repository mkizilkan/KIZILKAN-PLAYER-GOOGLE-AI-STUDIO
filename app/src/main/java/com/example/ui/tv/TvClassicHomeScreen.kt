package com.example.ui.tv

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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Icon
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
import coil.compose.AsyncImage
import com.example.data.db.CustomGroupEntity
import com.example.data.db.LibraryStateEntity
import com.example.data.db.MediaItemEntity
import com.example.data.db.PlaylistEntity
import com.example.data.iptv.RefreshDiffReport
import com.example.ui.theme.LocalKizilkanPalette
import com.example.ui.viewmodel.AppSection
import com.example.ui.viewmodel.CatalogUiState
import com.example.ui.viewmodel.MainViewModel

/**
 * Classic TV Box Grid Home Screen (v18.7.42 Classic TV layout):
 * Top navigation rail + horizontal category pills + large 4-column poster/channel grid
 * with 3-layer D-pad focus rings and "YENİ" badges.
 */
@Composable
fun TvClassicHomeScreen(
    state: CatalogUiState,
    playlists: List<PlaylistEntity>,
    favorites: List<LibraryStateEntity>,
    recent: List<LibraryStateEntity>,
    customGroups: List<CustomGroupEntity> = emptyList(),
    onSelectSection: (AppSection) -> Unit,
    onSelectCategory: (String) -> Unit,
    onPlayItem: (MediaItemEntity) -> Unit,
    onLongClickItem: (MediaItemEntity) -> Unit = {},
    onPlayLibraryItem: (LibraryStateEntity) -> Unit,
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
    val palette = LocalKizilkanPalette.current
    val activePlaylist = playlists.firstOrNull { it.id == state.activePlaylistId }

    Surface(color = palette.background, modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = 24.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Top Classic TV Header Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        activePlaylist?.name ?: "KIZILKAN TV",
                        style = MaterialTheme.typography.titleLarge,
                        color = palette.primary,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .tvFocusSurface(baseBackground = palette.surface, onClick = onOpenPlaylistSelect)
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .testTag("tv_classic_playlist_btn")
                    )
                    listOf(
                        Triple(AppSection.LIVE, "Canlı", Icons.Default.LiveTv),
                        Triple(AppSection.VOD, "Filmler", Icons.Default.Movie),
                        Triple(AppSection.SERIES, "Diziler", Icons.Default.Tv),
                        Triple(AppSection.FAVORITES, "Favori", Icons.Default.Favorite),
                        Triple(AppSection.RECENT, "Son", Icons.Default.History)
                    ).forEach { (sec, label, icon) ->
                        Row(
                            modifier = Modifier
                                .tvFocusSurface(
                                    selected = state.selectedSection == sec,
                                    baseBackground = palette.surface,
                                    onClick = { onSelectSection(sec) }
                                )
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                                .testTag("tv_classic_tab_${sec.key}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(18.dp))
                            Text(label, style = MaterialTheme.typography.labelLarge, color = Color.White)
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        Triple(Icons.Default.Search, "Ara", onOpenSearch),
                        Triple(Icons.Default.GridView, "Çoklu Ekran", onOpenMultiView),
                        Triple(Icons.Default.History, "TV Arşivi", onOpenCatchupArchive),
                        Triple(Icons.Default.Download, "İndirmeler", onOpenDownloads),
                        Triple(Icons.Default.Folder, "Medya", onOpenLocalMedia),
                        Triple(Icons.Default.BarChart, "İstatistik", onOpenStats),
                        Triple(Icons.Default.Person, "Profil", onOpenProfiles),
                        Triple(Icons.Default.Add, "Liste Ekle", onOpenAddPlaylist),
                        Triple(Icons.Default.QrCode2, "Wi-Fi Aktar", onOpenTransferHub),
                        Triple(Icons.Default.Settings, "Ayarlar", onOpenSettings)
                    ).forEach { (icon, desc, action) ->
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .tvFocusSurface(baseBackground = palette.surface, onClick = action),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(icon, contentDescription = desc, tint = palette.textPrimary, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }

            // Horizontal Category Strip for Live / VOD / Series
            if (state.selectedSection in listOf(AppSection.LIVE, AppSection.VOD, AppSection.SERIES)) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        Box(
                            modifier = Modifier
                                .tvFocusSurface(
                                    selected = state.selectedCategory.isEmpty(),
                                    baseBackground = palette.surface,
                                    onClick = { onSelectCategory("") }
                                )
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Text("Tümü", style = MaterialTheme.typography.labelMedium, color = Color.White)
                        }
                    }
                    items(customGroups, key = { "cg_${it.id}" }) { grp ->
                        val catKey = "${MainViewModel.CUSTOM_GROUP_PREFIX}${grp.id}"
                        Box(
                            modifier = Modifier
                                .tvFocusSurface(
                                    selected = state.selectedCategory == catKey,
                                    baseBackground = palette.primarySoft,
                                    onClick = { onSelectCategory(catKey) }
                                )
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Text("★ ${grp.name}", style = MaterialTheme.typography.labelMedium, color = Color.White)
                        }
                    }
                    items(state.categories, key = { it.categoryName }) { cat ->
                        Box(
                            modifier = Modifier
                                .tvFocusSurface(
                                    selected = state.selectedCategory == cat.categoryName,
                                    baseBackground = palette.surface,
                                    onClick = { onSelectCategory(cat.categoryName) }
                                )
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Text("${cat.categoryName} (${cat.count})", style = MaterialTheme.typography.labelMedium, color = Color.White)
                        }
                    }
                }
            }

            // Main Classic Grid
            when (state.selectedSection) {
                AppSection.FAVORITES, AppSection.RECENT -> {
                    val list = if (state.selectedSection == AppSection.FAVORITES) favorites else recent
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 180.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(bottom = 24.dp)
                    ) {
                        items(list, key = { it.id }) { entry ->
                            Column(
                                modifier = Modifier
                                    .tvFocusSurface(baseBackground = palette.surface, onClick = { onPlayLibraryItem(entry) })
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                AsyncImage(
                                    model = entry.itemLogo.ifBlank { null },
                                    contentDescription = entry.itemName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxWidth().height(90.dp).clip(RoundedCornerShape(8.dp)).background(palette.background)
                                )
                                Text(entry.itemName, style = MaterialTheme.typography.titleSmall, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(entry.categoryName.ifBlank { entry.kind.uppercase() }, style = MaterialTheme.typography.labelSmall, color = palette.textSecondary, maxLines = 1)
                            }
                        }
                    }
                }
                else -> {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = if (state.selectedSection == AppSection.LIVE) 190.dp else 155.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(bottom = 24.dp)
                    ) {
                        items(state.items, key = { "${it.playlistId}|${it.kind}|${it.itemId}|${it.rowId}" }) { item ->
                            val isNew = RefreshDiffReport.isNewItem(item.addedAtMs)
                            val epg = if (item.kind == "live") state.nowNextMap[item.epgChannelId.ifBlank { item.itemId }] else null
                            Column(
                                modifier = Modifier
                                    .tvFocusSurface(
                                        scaleOnFocus = 1.04f,
                                        baseBackground = palette.surface,
                                        onClick = { onPlayItem(item) },
                                        onLongClick = { onLongClickItem(item) }
                                    )
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .let { if (item.kind == "live") it.height(84.dp) else it.aspectRatio(2f / 3f) }
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(palette.background)
                                ) {
                                    AsyncImage(
                                        model = item.logoUrl.ifBlank { null },
                                        contentDescription = item.name,
                                        contentScale = if (item.kind == "live") ContentScale.Fit else ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    if (isNew) {
                                        Surface(
                                            color = palette.primary,
                                            shape = RoundedCornerShape(4.dp),
                                            modifier = Modifier.align(Alignment.TopStart).padding(6.dp)
                                        ) {
                                            Text("YENİ", modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall, color = Color.White)
                                        }
                                    }
                                }
                                Text(item.name, style = MaterialTheme.typography.titleSmall, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    epg?.now?.title ?: item.categoryName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (epg?.now != null) palette.primary else palette.textSecondary,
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
}
