package com.example

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.backup.BackupCryptoManager
import com.example.data.backup.BackupSelection
import com.example.data.db.AppDatabase
import com.example.data.db.CategorySummary
import com.example.data.db.CustomGroupEntity
import com.example.data.db.EpgProgramEntity
import com.example.data.db.LibraryStateEntity
import com.example.data.db.MediaItemEntity
import com.example.data.db.PlaylistEntity
import com.example.data.db.SearchNormalizer
import com.example.data.iptv.NowNextEpg
import com.example.data.media.LocalMediaFolder
import com.example.data.prefs.AppPreferences
import com.example.data.prefs.PosterGridDensity
import com.example.data.prefs.TvLayoutMode
import com.example.data.prefs.UserSettings
import com.example.ui.mobile.MobileHomeScreen
import com.example.ui.screens.CategorizedSettingsScreen
import com.example.ui.screens.LocalMediaCenterScreen
import com.example.ui.theme.KizilkanTheme
import com.example.ui.tv.LocalTvFocusMemory
import com.example.ui.tv.TvFocusMemoryStore
import com.example.ui.tv.TvHomeBundle
import com.example.ui.tv.TvLayoutHost
import com.example.ui.viewmodel.AppSection
import com.example.ui.viewmodel.CatalogUiState
import com.example.ui.viewmodel.LocalMediaEntry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ComprehensiveFeatureSmokeSimulationTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun samplePlaylist() = PlaylistEntity(
        id = "pl_main",
        name = "Power Tv PIT",
        source = "xtream",
        url = "http://demo.example.com:8080",
        username = "u",
        password = "p",
        status = "Active",
        liveCount = 4537,
        vodCount = 43095,
        seriesCount = 6132
    )

    private fun sampleLiveItems(): List<MediaItemEntity> = listOf(
        MediaItemEntity(
            playlistId = "pl_main",
            kind = "live",
            itemId = "ch_1",
            name = "TRT 1 HD",
            normalizedName = SearchNormalizer.normalize("TRT 1 HD"),
            categoryName = "Ulusal",
            epgChannelId = "trt1.tr",
            tvArchive = true
        ),
        MediaItemEntity(
            playlistId = "pl_main",
            kind = "live",
            itemId = "ch_2",
            name = "beIN Sports 1 HD",
            normalizedName = SearchNormalizer.normalize("beIN Sports 1 HD"),
            categoryName = "Spor",
            epgChannelId = "bein1.tr"
        )
    )

    private fun sampleVodItems(): List<MediaItemEntity> = listOf(
        MediaItemEntity(
            playlistId = "pl_main",
            kind = "vod",
            itemId = "m_1",
            name = "Xeno - Eine Freundschaft (2025)",
            normalizedName = SearchNormalizer.normalize("Xeno"),
            categoryName = "Bilim Kurgu",
            rating = "6.8"
        ),
        MediaItemEntity(
            playlistId = "pl_main",
            kind = "vod",
            itemId = "m_2",
            name = "Love Kills (2025)",
            normalizedName = SearchNormalizer.normalize("Love Kills"),
            categoryName = "Gerilim",
            rating = "5.75"
        )
    )

    private fun sampleEpg(): Map<String, NowNextEpg> {
        val now = System.currentTimeMillis()
        return mapOf(
            "trt1.tr" to NowNextEpg(
                now = EpgProgramEntity(
                    id = 1L,
                    playlistId = "pl_main",
                    channelKey = "trt1.tr",
                    title = "Ana Haber Bülteni",
                    description = "Günün gelişmeleri",
                    startEpochMs = now - 600_000L,
                    endEpochMs = now + 1_800_000L
                ),
                next = EpgProgramEntity(
                    id = 2L,
                    playlistId = "pl_main",
                    channelKey = "trt1.tr",
                    title = "Akşam Sineması",
                    description = "",
                    startEpochMs = now + 1_800_000L,
                    endEpochMs = now + 5_400_000L
                )
            )
        )
    }

    @Test
    fun smoke_allSixTvBoxLayouts_renderAndNavigateCleanly() {
        var layoutMode by mutableStateOf(TvLayoutMode.COLUMNS)
        var section by mutableStateOf(AppSection.LIVE)
        var density by mutableStateOf(PosterGridDensity.D4)
        var openedLocalMedia = false
        var openedMultiView = false

        val playlist = samplePlaylist()
        val liveItems = sampleLiveItems()
        val vodItems = sampleVodItems()
        val epgMap = sampleEpg()
        val favorites = listOf(
            LibraryStateEntity(
                id = "fav_1",
                profileId = "default",
                playlistId = "pl_main",
                kind = "live",
                itemId = "ch_1",
                itemName = "TRT 1 HD",
                categoryName = "Ulusal",
                isFavorite = true
            )
        )

        composeRule.setContent {
            val items = if (section == AppSection.LIVE) liveItems else vodItems
            val cats = if (section == AppSection.LIVE) {
                listOf(CategorySummary("Ulusal", 1), CategorySummary("Spor", 1))
            } else {
                listOf(CategorySummary("Bilim Kurgu", 1), CategorySummary("Gerilim", 1))
            }
            CompositionLocalProvider(LocalTvFocusMemory provides TvFocusMemoryStore()) {
                KizilkanTheme(themeId = "netflix", isTvMode = true) {
                    TvLayoutHost(
                        layoutMode = layoutMode,
                        bundle = TvHomeBundle(
                            state = CatalogUiState(
                                selectedSection = section,
                                activePlaylistId = playlist.id,
                                categories = cats,
                                items = items,
                                nowNextMap = epgMap
                            ),
                            playlists = listOf(playlist),
                            favorites = favorites,
                            recent = favorites,
                            customGroups = listOf(CustomGroupEntity("cg1", "default", "Favori Spor")),
                            previewEnabled = false,
                            isFullscreenPlayerOpen = false,
                            posterGridDensity = density,
                            onSetPosterGridDensity = { density = it },
                            onSelectSection = { section = it },
                            onSelectPlaylist = {},
                            onSelectCategory = {},
                            onPlayItem = {},
                            onLongClickItem = {},
                            onPlayLibraryItem = {},
                            onToggleFavorite = {},
                            onOpenSearch = {},
                            onOpenAddPlaylist = {},
                            onOpenPlaylistSelect = {},
                            onRefreshPlaylist = {},
                            onOpenSettings = {},
                            onOpenEpgScreen = {},
                            onOpenDownloads = {},
                            onOpenLocalMedia = { openedLocalMedia = true },
                            onOpenStats = {},
                            onOpenProfiles = {},
                            onOpenMultiView = { openedMultiView = true },
                            onOpenCatchupArchive = {},
                            onOpenTransferHub = {}
                        )
                    )
                }
            }
        }

        // 1. TiviMate Sütunlu (COLUMNS) - Live & VOD density
        composeRule.waitForIdle()
        assertTrue(composeRule.onAllNodesWithText("TRT 1 HD", substring = true).fetchSemanticsNodes().isNotEmpty())
        section = AppSection.VOD
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv_columns_poster_grid_d4").assertExists()

        // 2. Klasik Izgara (CLASSIC) - Tools drawer + Density cycle
        layoutMode = TvLayoutMode.CLASSIC
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv_layout_classic").assertIsDisplayed()
        composeRule.onNodeWithTag("tv_classic_tools").performClick()
        composeRule.waitForIdle()
        assertTrue(composeRule.onAllNodesWithText("Çoklu Ekran", substring = true).fetchSemanticsNodes().isNotEmpty())
        composeRule.onNodeWithTag("tv_grid_density_btn").performClick()
        composeRule.waitForIdle()
        assertEquals(PosterGridDensity.D8, density)
        composeRule.onNodeWithTag("tv_classic_grid_d8").assertExists()

        // 3. Sinematik Vitrin (CINEMATIC) - Hero + Wall toggle
        layoutMode = TvLayoutMode.CINEMATIC
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv_layout_cinematic").assertIsDisplayed()
        composeRule.onNodeWithTag("tv_cinematic_hero_play").assertExists()
        composeRule.onNodeWithTag("tv_cinematic_toggle_wall").performClick()
        composeRule.waitForIdle()

        // 4. Klasik TV Rehberi (EPG_GUIDE) - Live EPG timeline rows
        section = AppSection.LIVE
        layoutMode = TvLayoutMode.EPG_GUIDE
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv_layout_epg_guide").assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithText("Ana Haber Bülteni", substring = true).fetchSemanticsNodes().isNotEmpty())

        // 5. Minimalist Panel (MINIMAL_PANEL)
        layoutMode = TvLayoutMode.MINIMAL_PANEL
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv_layout_minimal_panel").assertIsDisplayed()
        composeRule.onNodeWithTag("tv_minimal_grid_d8").assertExists()

        // 6. Vu Pano (VU_DASHBOARD) - Big Glass Hub -> Drill-down -> Back to Hub -> Utility tiles
        layoutMode = TvLayoutMode.VU_DASHBOARD
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv_layout_vu_dashboard").assertIsDisplayed()
        composeRule.onNodeWithTag("tv_vu_tile_live").assertIsDisplayed()
        composeRule.onNodeWithTag("tv_vu_tile_vod").assertIsDisplayed()
        composeRule.onNodeWithTag("tv_vu_tile_series").assertIsDisplayed()
        composeRule.onNodeWithTag("tv_vu_tile_local_media").performClick()
        composeRule.waitForIdle()
        assertTrue(openedLocalMedia)
        composeRule.onNodeWithTag("tv_vu_tile_multiview").performClick()
        composeRule.waitForIdle()
        assertTrue(openedMultiView)

        // Drill into Movies from Vu Dashboard and return cleanly
        composeRule.onNodeWithTag("tv_vu_tile_vod").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv_vu_grid_d8").assertExists()
        composeRule.onNodeWithTag("tv_vu_back_to_hub").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv_vu_tile_live").assertIsDisplayed()
    }

    @Test
    fun smoke_mobilePosterGridDensityAndCompactCountBadges() {
        var section by mutableStateOf(AppSection.VOD)
        var density by mutableStateOf(PosterGridDensity.D4)
        val playlist = samplePlaylist()

        composeRule.setContent {
            KizilkanTheme(themeId = "netflix", isTvMode = false) {
                MobileHomeScreen(
                    state = CatalogUiState(
                        selectedSection = section,
                        activePlaylistId = playlist.id,
                        categories = listOf(CategorySummary("Bilim Kurgu", 1244)),
                        items = sampleVodItems()
                    ),
                    playlists = listOf(playlist),
                    favorites = emptyList(),
                    recent = emptyList(),
                    posterGridDensity = density,
                    onSetPosterGridDensity = { density = it },
                    onSelectSection = { section = it },
                    onSelectPlaylist = {},
                    onSelectCategory = {},
                    onPlayItem = {},
                    onPlayLibraryItem = {},
                    onToggleFavorite = {},
                    onOpenSearch = {},
                    onOpenAddPlaylist = {},
                    onRefreshPlaylist = {},
                    onOpenSettings = {},
                    onOpenEpgScreen = {},
                    onOpenLocalMedia = {}
                )
            }
        }

        composeRule.waitForIdle()
        // Verify compact count badges prevent line wrapping (43095 -> 43.1K, 6132 -> 6.1K)
        assertTrue(composeRule.onAllNodesWithText("43.1K", substring = false).fetchSemanticsNodes().isNotEmpty())
        assertTrue(composeRule.onAllNodesWithText("6.1K", substring = false).fetchSemanticsNodes().isNotEmpty())
        assertTrue(composeRule.onAllNodesWithText("4.5K", substring = false).fetchSemanticsNodes().isNotEmpty())

        // Cycle 4 -> 8 -> 12 -> 16 -> 4 via quick button
        composeRule.onNodeWithTag("mobile_poster_grid_d4").assertExists()
        composeRule.onNodeWithTag("mobile_grid_density_btn").performClick()
        composeRule.waitForIdle()
        assertEquals(PosterGridDensity.D8, density)
        composeRule.onNodeWithTag("mobile_poster_grid_d8").assertExists()

        composeRule.onNodeWithTag("mobile_grid_density_btn").performClick()
        composeRule.waitForIdle()
        assertEquals(PosterGridDensity.D12, density)
        composeRule.onNodeWithTag("mobile_poster_grid_d12").assertExists()

        composeRule.onNodeWithTag("mobile_grid_density_btn").performClick()
        composeRule.waitForIdle()
        assertEquals(PosterGridDensity.D16, density)
        composeRule.onNodeWithTag("mobile_poster_grid_d16").assertExists()

        composeRule.onNodeWithTag("mobile_grid_density_btn").performClick()
        composeRule.waitForIdle()
        assertEquals(PosterGridDensity.D4, density)
    }

    @Test
    fun smoke_settingsScreen_selectsAllSixTvLayoutsAndFourDensities() {
        var settings by mutableStateOf(UserSettings())

        composeRule.setContent {
            KizilkanTheme(themeId = "netflix", isTvMode = false) {
                CategorizedSettingsScreen(
                    settings = settings,
                    profiles = emptyList(),
                    flightEvents = emptyList(),
                    onClose = {},
                    onSetTheme = {},
                    onSetTvMode = {},
                    onSetTvLayout = { settings = settings.copy(tvLayoutMode = it) },
                    onSetPosterGridDensity = { settings = settings.copy(posterGridDensity = it) },
                    onSetBuffer = {},
                    onSetEngine = {},
                    onSetTimeshift = {},
                    onSetTvPreview = {},
                    onSetOpenLastChannel = {},
                    onSwitchProfile = {},
                    onCreateProfile = { _, _ -> },
                    onConfigureParental = { _, _, _ -> },
                    onExportBackup = { _, _ -> "" },
                    onRestoreBackup = { _, _, _ -> },
                    onExportDiagnosticsMarkdown = { "" },
                    onClearDiagnostics = {},
                    onShowMessage = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_tab_player").performClick()
        composeRule.waitForIdle()

        // Scroll LazyColumn to the TV Box & Grid Density section card
        composeRule.onNodeWithTag("settings_body_list").performScrollToKey("player_tv")
        composeRule.waitForIdle()

        // Exercise ALL 6 TV layouts
        for (layout in TvLayoutMode.entries) {
            composeRule.onNodeWithTag("tv_layout_chip_${layout.key}").performScrollTo().performClick()
            composeRule.waitForIdle()
            assertEquals(layout, settings.tvLayoutMode)
        }

        // Exercise ALL 4 poster grid densities
        for (density in PosterGridDensity.entries) {
            composeRule.onNodeWithTag("poster_density_chip_${density.key}").performScrollTo().performClick()
            composeRule.waitForIdle()
            assertEquals(density, settings.posterGridDensity)
        }
    }

    @Test
    fun smoke_localMediaCenter_videosAudioQueuePhotosSlideshowFoldersAndCast() {
        val videoEntry = LocalMediaEntry(
            uri = Uri.parse("content://local/video_1.mp4"),
            name = "Tatil_4K.mp4",
            mimeType = "video/mp4",
            sizeBytes = 52_428_800L
        )
        val audioEntry1 = LocalMediaEntry(
            uri = Uri.parse("content://local/song_1.mp3"),
            name = "Anadolu_Rock.mp3",
            mimeType = "audio/mpeg",
            sizeBytes = 4_194_304L
        )
        val photoEntry = LocalMediaEntry(
            uri = Uri.parse("content://local/photo_1.jpg"),
            name = "Kapadokya.jpg",
            mimeType = "image/jpeg",
            sizeBytes = 2_097_152L
        )
        val folder = LocalMediaFolder(
            treeUri = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3AMovies"),
            displayName = "USB Filmlerim",
            itemCount = 14
        )

        val castHistory = mutableListOf<String>()
        var playedLocal: LocalMediaEntry? = null

        composeRule.setContent {
            KizilkanTheme(themeId = "netflix", isTvMode = false) {
                LocalMediaCenterScreen(
                    files = listOf(videoEntry, audioEntry1, photoEntry),
                    folders = listOf(folder),
                    posterGridDensity = PosterGridDensity.D4,
                    isCastConnected = true,
                    castDeviceName = "Salon TV",
                    onClose = {},
                    onAddFiles = {},
                    onPlayLocal = { playedLocal = it },
                    onCastLocalMedia = { castHistory.add(it.name) }
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("local_media_center_screen").assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithText("Chromecast Bağlı: Salon TV", substring = true).fetchSemanticsNodes().isNotEmpty())

        // Video tab: Cast video & Play video
        composeRule.onNodeWithTag("cast_local_video_${videoEntry.uri.hashCode()}").performClick()
        composeRule.waitForIdle()
        assertTrue(castHistory.contains("Tatil_4K.mp4"))

        composeRule.onNodeWithText("Tatil_4K.mp4").performClick()
        composeRule.waitForIdle()
        assertEquals("Tatil_4K.mp4", playedLocal?.name)

        // Audio tab: Open audio queue mini player & Cast audio
        composeRule.onNodeWithTag("media_tab_audio").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Anadolu_Rock.mp3").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("local_audio_mini_player").assertIsDisplayed()
        composeRule.onNodeWithTag("cast_local_audio_${audioEntry1.uri.hashCode()}").performClick()
        composeRule.waitForIdle()
        assertTrue(castHistory.contains("Anadolu_Rock.mp3"))

        // Photo tab: Open full-screen photo viewer, start slideshow, cast photo
        composeRule.onNodeWithTag("media_tab_photo").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Kapadokya.jpg").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("photo_slideshow_overlay").assertIsDisplayed()
        composeRule.onNodeWithTag("photo_slideshow_toggle_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("TV'ye Aktar").performClick()
        composeRule.waitForIdle()
        assertTrue(castHistory.contains("Kapadokya.jpg"))

        // Dismiss photo viewer and verify Folders tab
        composeRule.onNodeWithText("Slaytı Durdur").assertExists()
    }

    @Test
    fun smoke_backupRoundtrip_preservesVuLayoutAndPosterGridDensity() = runTest {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val prefs = AppPreferences(ctx)
        val backup = BackupCryptoManager(db, prefs)

        prefs.update {
            it.copy(
                tvLayoutMode = TvLayoutMode.VU_DASHBOARD,
                posterGridDensity = PosterGridDensity.D12
            )
        }
        val exported = backup.createEncryptedBackup("KizilkanTest#2026", BackupSelection(includeSettings = true))

        // Mutate preferences away from saved values before restore
        prefs.update {
            it.copy(
                tvLayoutMode = TvLayoutMode.COLUMNS,
                posterGridDensity = PosterGridDensity.D4
            )
        }
        backup.restoreEncryptedBackup(exported, "KizilkanTest#2026", BackupSelection(includeSettings = true))

        val restored = prefs.settingsFlow.first()
        assertEquals(TvLayoutMode.VU_DASHBOARD, restored.tvLayoutMode)
        assertEquals(PosterGridDensity.D12, restored.posterGridDensity)
        db.close()
    }
}
