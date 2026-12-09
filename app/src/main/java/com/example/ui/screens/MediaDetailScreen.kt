package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.db.MediaItemEntity
import com.example.data.iptv.SeriesDetail
import com.example.data.iptv.SeriesEpisode
import com.example.data.iptv.VodDetail
import com.example.ui.theme.LocalKizilkanPalette
import com.example.ui.tv.tvFocusSurface

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MediaDetailScreen(
    item: MediaItemEntity,
    seriesDetail: SeriesDetail?,
    vodDetail: VodDetail?,
    isLoading: Boolean,
    onClose: () -> Unit,
    onPlayMovie: (MediaItemEntity) -> Unit,
    onPlayEpisode: (MediaItemEntity, SeriesEpisode) -> Unit,
    onToggleFavorite: (MediaItemEntity) -> Unit,
    onDownloadMovie: (MediaItemEntity) -> Unit = {},
    onDownloadEpisode: (MediaItemEntity, SeriesEpisode) -> Unit = { _, _ -> },
    onLaunchExternal: (MediaItemEntity) -> Unit = {}
) {
    BackHandler { onClose() }
    val palette = LocalKizilkanPalette.current
    val seasons = seriesDetail?.seasons?.keys?.toList().orEmpty()
    var selectedSeason by remember(seasons) { mutableIntStateOf(seasons.firstOrNull() ?: 1) }

    val heroImage = seriesDetail?.backdropUrl?.ifBlank { seriesDetail.coverUrl }
        ?: vodDetail?.backdropUrl?.ifBlank { item.logoUrl }
        ?: item.logoUrl
    val plot = seriesDetail?.plot?.ifBlank { item.plot }
        ?: vodDetail?.plot?.ifBlank { item.plot }
        ?: item.plot
    val genre = seriesDetail?.genre?.ifBlank { item.genre } ?: vodDetail?.genre?.ifBlank { item.genre } ?: item.genre
    val rating = seriesDetail?.rating?.ifBlank { item.rating } ?: vodDetail?.rating?.ifBlank { item.rating } ?: item.rating
    val year = seriesDetail?.year?.ifBlank { item.year } ?: vodDetail?.year?.ifBlank { item.year } ?: item.year
    val cast = seriesDetail?.cast?.ifBlank { item.castText } ?: vodDetail?.cast?.ifBlank { item.castText } ?: item.castText

    Surface(color = palette.background, modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.navigationBarsPadding(),
            contentPadding = PaddingValues(bottom = 32.dp)
        ) {
            // Backdrop Hero
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp)
                ) {
                    AsyncImage(
                        model = heroImage.ifBlank { null },
                        contentDescription = item.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(listOf(Color(0x66000000), palette.background))
                            )
                    )
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .statusBarsPadding()
                            .padding(12.dp)
                            .testTag("detail_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Geri", tint = Color.White)
                    }

                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(item.name, style = MaterialTheme.typography.headlineMedium, color = Color.White)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (year.isNotBlank()) Text(year, style = MaterialTheme.typography.labelMedium, color = palette.textSecondary)
                            if (rating.isNotBlank()) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Icon(Icons.Default.Star, contentDescription = null, tint = palette.warning, modifier = Modifier.size(14.dp))
                                    Text(rating, style = MaterialTheme.typography.labelMedium, color = Color.White)
                                }
                            }
                            if (genre.isNotBlank()) Text(genre, style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
                        }
                    }
                }
            }

            // Primary Actions & Synopsis
            item {
                Column(modifier = Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (item.kind != "series") {
                            Button(
                                onClick = { onPlayMovie(item) },
                                colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                                modifier = Modifier.testTag("detail_play_button")
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Oynat")
                            }
                        } else {
                            val firstEp = seriesDetail?.seasons?.get(selectedSeason)?.firstOrNull()
                            if (firstEp != null) {
                                Button(
                                    onClick = { onPlayEpisode(item, firstEp) },
                                    colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                                    modifier = Modifier.testTag("detail_play_first_ep")
                                ) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("S${firstEp.seasonNumber}B${firstEp.episodeNumber} İzle")
                                }
                            }
                        }
                        OutlinedButton(
                            onClick = { onToggleFavorite(item) },
                            modifier = Modifier.testTag("detail_favorite_button")
                        ) {
                            Icon(Icons.Default.Favorite, contentDescription = null, tint = palette.primary)
                            Spacer(Modifier.width(6.dp))
                            Text("Favori")
                        }
                        if (item.kind != "series") {
                            OutlinedButton(
                                onClick = { onDownloadMovie(item) },
                                modifier = Modifier.testTag("detail_download_button")
                            ) {
                                Icon(Icons.Default.Download, contentDescription = null, tint = palette.primary)
                                Spacer(Modifier.width(4.dp))
                                Text("İndir")
                            }
                            IconButton(
                                onClick = { onLaunchExternal(item) },
                                modifier = Modifier.testTag("detail_external_player_btn")
                            ) {
                                Icon(androidx.compose.material.icons.Icons.AutoMirrored.Filled.OpenInNew, contentDescription = "Harici Oynatıcı", tint = palette.textPrimary)
                            }
                        }
                    }

                    if (plot.isNotBlank()) {
                        Text(plot, style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
                    }
                    if (cast.isNotBlank()) {
                        Text("Oyuncular: $cast", style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
                    }
                }
            }

            if (isLoading) {
                item {
                    Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = palette.primary)
                    }
                }
            }

            // Series Seasons & Episodes
            if (item.kind == "series" && seasons.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(16.dp))
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(seasons) { sNum ->
                            FilterChip(
                                selected = selectedSeason == sNum,
                                onClick = { selectedSeason = sNum },
                                label = { Text("Sezon $sNum") },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = palette.primary,
                                    selectedLabelColor = Color.White
                                )
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }

                val episodes = seriesDetail?.seasons?.get(selectedSeason).orEmpty()
                items(episodes, key = { it.id }) { ep ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 4.dp)
                            .tvFocusSurface(
                                shape = RoundedCornerShape(12.dp),
                                baseBackground = palette.surface,
                                onClick = { onPlayEpisode(item, ep) }
                            )
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(palette.primarySoft),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("B${ep.episodeNumber}", style = MaterialTheme.typography.labelMedium, color = palette.primary)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                ep.title.ifBlank { "Bölüm ${ep.episodeNumber}" },
                                style = MaterialTheme.typography.titleSmall,
                                color = palette.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (ep.plot.isNotBlank()) {
                                Text(ep.plot, style = MaterialTheme.typography.bodySmall, color = palette.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        IconButton(onClick = { onDownloadEpisode(item, ep) }) {
                            Icon(Icons.Default.Download, contentDescription = "Bölümü İndir", tint = palette.textSecondary)
                        }
                        Icon(Icons.Default.PlayArrow, contentDescription = "Oynat", tint = palette.primary)
                    }
                }
            }
        }
    }
}
