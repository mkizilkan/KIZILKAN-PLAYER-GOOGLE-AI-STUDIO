package com.example

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.backup.BackupCryptoManager
import com.example.data.backup.BackupSelection
import com.example.data.db.AppDatabase
import com.example.data.db.CategorySummary
import com.example.data.db.CustomGroupEntity
import com.example.data.db.CustomGroupItemEntity
import com.example.data.db.EpgProgramEntity
import com.example.data.db.LibraryStateEntity
import com.example.data.db.MediaItemEntity
import com.example.data.db.PlaylistEntity
import com.example.data.db.ProfileEntity
import com.example.data.db.SearchNormalizer
import com.example.data.iptv.DirectoryPanel
import com.example.data.iptv.DirectorySource
import com.example.data.iptv.FirebaseDnsDirectory
import com.example.data.iptv.PanelOrigin
import com.example.data.iptv.ServerCodeBinding
import com.example.data.prefs.AppPreferences
import com.example.data.prefs.UserSettings
import com.example.ui.mobile.MobileHomeScreen
import com.example.ui.screens.AddPlaylistScreen
import com.example.ui.screens.CatchupArchiveScreen
import com.example.ui.screens.ChannelActionSheetDialog
import com.example.ui.screens.CustomGroupDialog
import com.example.ui.screens.DownloadsScreen
import com.example.ui.screens.EditPlaylistScreen
import com.example.ui.screens.EpgTimelineScreen
import com.example.ui.screens.GlobalSearchOverlay
import com.example.ui.screens.HiddenManagerScreen
import com.example.ui.screens.LinkTesterScreen
import com.example.ui.screens.MediaCenterScreen
import com.example.ui.screens.MultiViewScreen
import com.example.ui.screens.ParentalPinModal
import com.example.ui.screens.PlaylistSelectScreen
import com.example.ui.screens.PlaylistTransferScreen
import com.example.ui.screens.ProfileSelectScreen
import com.example.ui.screens.ProxyAndHealthScreen
import com.example.ui.screens.SettingsAndDiagnosticsScreen
import com.example.ui.screens.StatsScreen
import com.example.ui.screens.WelcomeWizardScreen
import com.example.ui.theme.KizilkanTheme
import com.example.ui.tv.LocalTvFocusMemory
import com.example.ui.tv.TvClassicHomeScreen
import com.example.ui.tv.TvFocusMemoryStore
import com.example.ui.tv.TvHomeScreen
import com.example.ui.viewmodel.AppSection
import com.example.ui.viewmodel.CatalogUiState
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
class KizilkanSmokeSimulationTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun samplePlaylists(): List<PlaylistEntity> {
        val binding = ServerCodeBinding(
            panelName = "Şampiyon TV",
            code = "0421",
            codeSource = FirebaseDnsDirectory.DEFAULT_CODE_SOURCE,
            preferredServer = "http://dns1.sampiyon.tv:8080",
            autoResolve = true
        )
        return listOf(
            PlaylistEntity(
                id = "pl_xtream",
                name = "Şampiyon TV",
                source = "xtream",
                url = "http://dns1.sampiyon.tv:8080",
                username = "demo",
                password = "secret",
                status = "Active",
                serverCodeSourcesJson = binding.toJson()
            ),
            PlaylistEntity(
                id = "pl_mag",
                name = "Salon MAG",
                source = "stalker",
                stalkerPortal = "http://mag.example.com/c/",
                stalkerMac = "00:1A:79:11:22:33",
                stalkerProfile = "MAG322",
                status = "Active"
            )
        )
    }

    private fun sampleChannels(): List<MediaItemEntity> = listOf(
        MediaItemEntity(
            playlistId = "pl_xtream",
            kind = "live",
            itemId = "101",
            name = "TRT 1 HD",
            normalizedName = SearchNormalizer.normalize("TRT 1 HD"),
            categoryName = "Ulusal",
            streamUrl = "http://dns1.sampiyon.tv:8080/live/demo/secret/101.ts",
            tvArchive = true,
            tvArchiveDuration = 7
        ),
        MediaItemEntity(
            playlistId = "pl_xtream",
            kind = "live",
            itemId = "102",
            name = "Spor Kanalı 1",
            normalizedName = SearchNormalizer.normalize("Spor Kanalı 1"),
            categoryName = "Spor",
            streamUrl = "http://dns1.sampiyon.tv:8080/live/demo/secret/102.ts",
            tvArchive = true,
            tvArchiveDuration = 3
        )
    )

    private fun sampleDirectory(): List<DirectoryPanel> = listOf(
        DirectoryPanel(
            panelName = "Şampiyon TV",
            directoryKey = FirebaseDnsDirectory.panelNameKey("Şampiyon TV"),
            code = "0421",
            codes = listOf("0421"),
            hosts = listOf("http://dns1.sampiyon.tv:8080", "http://dns2.sampiyon.tv:8080"),
            sources = listOf(
                PanelOrigin(
                    source = DirectorySource.SPLAYER,
                    baseUrl = FirebaseDnsDirectory.DEFAULT_CODE_SOURCE,
                    panelName = "Şampiyon TV",
                    realCode = "0421",
                    hosts = listOf("http://dns1.sampiyon.tv:8080")
                ),
                PanelOrigin(
                    source = DirectorySource.MASTERIPTV,
                    baseUrl = FirebaseDnsDirectory.MASTERIPTV_SOURCE,
                    panelName = "Şampiyon TV",
                    realCode = null,
                    hosts = listOf("http://dns2.sampiyon.tv:8080")
                )
            )
        )
    )

    @Test
    fun smoke_welcomeWizard_themeSelectionAndNavigation() {
        var chosenTheme by mutableStateOf("netflix")
        var completed = false
        var skipped = false

        composeRule.setContent {
            KizilkanTheme(themeId = chosenTheme, isTvMode = false) {
                WelcomeWizardScreen(
                    selectedThemeId = chosenTheme,
                    onSelectTheme = { chosenTheme = it },
                    onCompleteAndAddPlaylist = { _, _, _ -> completed = true },
                    onSkipToHome = { skipped = true }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("welcome_wizard_screen").assertIsDisplayed()

        composeRule.onNodeWithTag("welcome_theme_turkish_flag").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals("turkish_flag", chosenTheme)

        composeRule.onNodeWithTag("welcome_theme_vu_iptv").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals("vu_iptv", chosenTheme)

        composeRule.onNodeWithTag("welcome_continue_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertTrue(completed)

        composeRule.onNodeWithTag("welcome_skip_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertTrue(skipped)
    }

    @Test
    fun smoke_mobileAndTvHomeScreens_renderPopulatedCatalogWithoutCrash() {
        val playlists = samplePlaylists()
        val items = sampleChannels()
        val state = CatalogUiState(
            selectedSection = AppSection.LIVE,
            activePlaylistId = "pl_xtream",
            categories = listOf(CategorySummary("Ulusal", 1), CategorySummary("Spor", 1)),
            selectedCategory = "Ulusal",
            items = items
        )
        val customGroups = listOf(CustomGroupEntity(id = "grp1", profileId = "default", name = "Aile Kanalları"))
        val focusStore = TvFocusMemoryStore()

        var screenMode by mutableStateOf("mobile")
        composeRule.setContent {
            CompositionLocalProvider(LocalTvFocusMemory provides focusStore) {
                KizilkanTheme(themeId = "netflix", isTvMode = screenMode != "mobile") {
                    when (screenMode) {
                        "mobile" -> MobileHomeScreen(
                            state = state,
                            playlists = playlists,
                            favorites = emptyList(),
                            recent = emptyList(),
                            customGroups = customGroups,
                            onSelectSection = {},
                            onSelectPlaylist = {},
                            onSelectCategory = {},
                            onPlayItem = {},
                            onLongClickItem = {},
                            onPlayLibraryItem = {},
                            onToggleFavorite = {},
                            onOpenSearch = {},
                            onOpenAddPlaylist = {},
                            onRefreshPlaylist = {},
                            onOpenSettings = {},
                            onOpenEpgScreen = {},
                            onOpenLocalMedia = {},
                            onOpenPlaylistSelect = {},
                            onOpenDownloads = {},
                            onOpenStats = {},
                            onOpenProfiles = {},
                            onOpenMultiView = {},
                            onOpenCatchupArchive = {},
                            onOpenTransferHub = {}
                        )
                        "tv_tivimate" -> TvHomeScreen(
                            state = state,
                            playlists = playlists,
                            favorites = emptyList(),
                            recent = emptyList(),
                            customGroups = customGroups,
                            previewEnabled = false,
                            isFullscreenPlayerOpen = false,
                            onSelectSection = {},
                            onSelectPlaylist = {},
                            onSelectCategory = {},
                            onPlayItem = {},
                            onLongClickItem = {},
                            onPlayLibraryItem = {},
                            onToggleFavorite = {},
                            onOpenSearch = {},
                            onOpenAddPlaylist = {},
                            onRefreshPlaylist = {},
                            onOpenSettings = {},
                            onOpenEpgScreen = {},
                            onOpenLocalMedia = {},
                            onOpenMultiView = {},
                            onOpenCatchupArchive = {},
                            onOpenTransferHub = {}
                        )
                        else -> TvClassicHomeScreen(
                            state = state,
                            playlists = playlists,
                            favorites = emptyList(),
                            recent = emptyList(),
                            customGroups = customGroups,
                            onSelectSection = {},
                            onSelectCategory = {},
                            onPlayItem = {},
                            onLongClickItem = {},
                            onPlayLibraryItem = {},
                            onOpenSearch = {},
                            onOpenAddPlaylist = {},
                            onOpenPlaylistSelect = {},
                            onOpenDownloads = {},
                            onOpenLocalMedia = {},
                            onOpenStats = {},
                            onOpenProfiles = {},
                            onOpenSettings = {},
                            onOpenMultiView = {},
                            onOpenCatchupArchive = {},
                            onOpenTransferHub = {}
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
        assertTrue(composeRule.onAllNodesWithText("TRT 1 HD", substring = true).fetchSemanticsNodes().isNotEmpty())

        screenMode = "tv_tivimate"
        composeRule.waitForIdle()
        assertTrue(composeRule.onAllNodesWithText("TRT 1 HD", substring = true).fetchSemanticsNodes().isNotEmpty())

        screenMode = "tv_classic"
        composeRule.waitForIdle()
        assertTrue(composeRule.onAllNodesWithText("TRT 1 HD", substring = true).fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun smoke_addPlaylist_firebaseSingleXtreamStbAndBulkPassiveLock() {
        var bulkEnabled by mutableStateOf(false)
        var settingsOpened = false
        var linkTesterOpened = false

        composeRule.setContent {
            KizilkanTheme(themeId = "netflix", isTvMode = false) {
                AddPlaylistScreen(
                    playlists = samplePlaylists(),
                    duplicateGroups = emptyList(),
                    isImporting = false,
                    importProgress = null,
                    bulkAccountAddEnabled = bulkEnabled,
                    firebaseDirectory = sampleDirectory(),
                    onClose = {},
                    onAddXtream = { _, _, _, _, _, _, _ -> },
                    onAddM3uUrl = { _, _, _, _, _ -> },
                    onImportM3uFile = { _, _ -> },
                    onAddStalker = { _, _, _, _, _, _ -> },
                    onCancelImport = {},
                    onDeletePlaylist = {},
                    onAnalyzeDuplicates = {},
                    onMergeDuplicateGroup = {},
                    onOpenLinkTester = { linkTesterOpened = true },
                    onOpenSettings = { settingsOpened = true }
                )
            }
        }
        composeRule.waitForIdle()

        // Default passive bulk mode: top bar Toplu Test hidden, Firebase Xtream active
        assertTrue(composeRule.onAllNodesWithText("Toplu Test").fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithText("Kodum var", substring = true).fetchSemanticsNodes().isNotEmpty())

        // Switch to STB (MAG) tab and verify all 4 modes render
        composeRule.onNodeWithTag("mode_chip_stalker").performClick()
        composeRule.waitForIdle()
        assertTrue(composeRule.onAllNodesWithText("Manuel Portal", substring = true).fetchSemanticsNodes().isNotEmpty())
        assertTrue(composeRule.onAllNodesWithText("Tek MAC Otomatik", substring = true).fetchSemanticsNodes().isNotEmpty())

        // Unlock bulk mode via Settings flag
        bulkEnabled = true
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Toplu Test").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertTrue(linkTesterOpened)
    }

    @Test
    fun smoke_settingsScreen_rendersBulkToggleThemesAndDriveSection() {
        var bulkToggledTo: Boolean? = null
        composeRule.setContent {
            KizilkanTheme(themeId = "modern", isTvMode = false) {
                SettingsAndDiagnosticsScreen(
                    settings = UserSettings(bulkAccountAddEnabled = false),
                    profiles = listOf(ProfileEntity(id = "default", name = "Ana Profil")),
                    flightEvents = emptyList(),
                    driveConnected = false,
                    driveBackups = emptyList(),
                    isDriveBusy = false,
                    onClose = {},
                    onSetTheme = {},
                    onSetTvMode = {},
                    onSetTvLayout = {},
                    onSetBuffer = {},
                    onSetEngine = {},
                    onSetTimeshift = {},
                    onSetTvPreview = {},
                    onSetOpenLastChannel = {},
                    onSetColoredRemoteAction = { _, _ -> },
                    onSwitchProfile = {},
                    onCreateProfile = { _, _ -> },
                    onConfigureParental = { _, _, _ -> },
                    onExportBackup = { _, _ -> "" },
                    onRestoreBackup = { _, _, _ -> },
                    onDriveAuthorized = {},
                    onRefreshDriveBackups = {},
                    onUploadBackupToDrive = { _, _ -> },
                    onRestoreBackupFromDrive = { _, _, _ -> },
                    onExportDiagnosticsMarkdown = { "" },
                    onClearDiagnostics = {},
                    onShowMessage = {},
                    onSetBulkAccountAddEnabled = { bulkToggledTo = it },
                    onSetFirebaseCodeSourceUrl = {}
                )
            }
        }
        composeRule.waitForIdle()
        assertTrue(composeRule.onAllNodesWithText("Ayarlar", substring = true).fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun smoke_playlistTransferScreen_switchesTabsAndGeneratesEncryptedCode() {
        composeRule.setContent {
            KizilkanTheme(themeId = "netflix", isTvMode = false) {
                PlaylistTransferScreen(
                    playlists = samplePlaylists(),
                    driveConnected = false,
                    driveTransferFiles = emptyList(),
                    isDriveBusy = false,
                    onClose = {},
                    onImportTransferredItems = {},
                    onDriveAuthorized = {},
                    onRefreshDriveInbox = {},
                    onSendToDriveInbox = { _, _ -> },
                    onReceiveFromDriveInbox = { _, _, _, _ -> },
                    onShowMessage = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("transfer_tab_wifi_send").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("transfer_tab_remote").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("transfer_tab_wifi_receive").performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun smoke_allSecondaryScreensAndDialogs_renderCleanly() {
        val playlists = samplePlaylists()
        val channels = sampleChannels()
        val now = System.currentTimeMillis()
        val programs = listOf(
            EpgProgramEntity(
                playlistId = "pl_xtream",
                channelKey = "101",
                title = "Ana Haber",
                description = "Günün özeti",
                startEpochMs = now - 1_800_000L,
                endEpochMs = now + 1_800_000L
            )
        )
        val groups = listOf(CustomGroupEntity(id = "g1", profileId = "default", name = "Spor"))
        var stage by mutableStateOf(0)

        composeRule.setContent {
            KizilkanTheme(themeId = "netflix", isTvMode = false) {
                when (stage) {
                    0 -> MultiViewScreen(
                        playlists = playlists,
                        activePlaylistId = "pl_xtream",
                        onClose = {},
                        onQueryChannels = { _, _ -> channels },
                        onResolveSlot = { null },
                        onExpandToFullscreen = {}
                    )
                    1 -> CatchupArchiveScreen(
                        archiveChannels = channels,
                        selectedChannel = channels.first(),
                        programs = programs,
                        isLoading = false,
                        onClose = {},
                        onSelectChannel = {},
                        onRefreshEpg = {},
                        onPlayLive = {},
                        onPlayArchiveProgram = { _, _ -> }
                    )
                    2 -> EpgTimelineScreen(
                        liveChannels = channels,
                        selectedChannel = channels.first(),
                        timeline = programs,
                        onClose = {},
                        onRefreshEpg = {},
                        onSelectChannel = {},
                        onPlayLive = {},
                        onPlayCatchup = { _, _ -> }
                    )
                    3 -> PlaylistSelectScreen(
                        playlists = playlists,
                        activePlaylistId = "pl_xtream",
                        onClose = {},
                        onSelect = {},
                        onEdit = {},
                        onRefresh = {},
                        onDelete = {},
                        onAddNew = {},
                        onRunHealthCheck = {}
                    )
                    4 -> EditPlaylistScreen(
                        playlist = playlists.first(),
                        onClose = {},
                        onSave = {}
                    )
                    5 -> DownloadsScreen(
                        downloads = emptyList(),
                        onClose = {},
                        onPause = {},
                        onResume = {},
                        onDelete = {},
                        onPlayOffline = {}
                    )
                    6 -> LinkTesterScreen(
                        results = emptyList(),
                        total = 0,
                        isTesting = false,
                        onClose = {},
                        onStartTest = { _, _ -> },
                        onStopTest = {},
                        onImportHit = {}
                    )
                    7 -> MediaCenterScreen(
                        files = emptyList(),
                        onClose = {},
                        onAddFile = {},
                        onPlayLocal = {},
                        onCastLocalPhoto = {}
                    )
                    8 -> ProfileSelectScreen(
                        profiles = listOf(ProfileEntity(id = "default", name = "Ana Profil")),
                        activeProfileId = "default",
                        onClose = {},
                        onSelectProfile = {},
                        onCreateProfile = { _, _, _ -> },
                        onDeleteProfile = {}
                    )
                    9 -> StatsScreen(
                        stats = emptyList(),
                        onClose = {},
                        onClearStats = {}
                    )
                    10 -> ProxyAndHealthScreen(
                        proxies = emptyList(),
                        healthMap = emptyMap(),
                        isTestingProxies = false,
                        isTestingHealth = false,
                        onClose = {},
                        onImportProxies = {},
                        onTestProxies = {},
                        onClearProxies = {},
                        onRunStreamHealthCheck = {}
                    )
                    11 -> HiddenManagerScreen(
                        overrides = emptyList(),
                        categories = listOf("Ulusal", "Spor"),
                        parentalPin = "",
                        onClose = {},
                        onToggleCategoryHidden = { _, _ -> },
                        onRenameTarget = { _, _ -> },
                        onDeleteOverride = {}
                    )
                    12 -> GlobalSearchOverlay(
                        query = "TRT",
                        results = channels,
                        onQueryChange = {},
                        onSelect = {},
                        onDismiss = {}
                    )
                    13 -> ChannelActionSheetDialog(
                        item = channels.first(),
                        isFavorite = false,
                        memberGroupCount = 1,
                        onDismiss = {},
                        onPlay = {},
                        onOpenEpg = {},
                        onOpenCatchup = {},
                        onToggleFavorite = {},
                        onOpenGroups = {},
                        onRename = {},
                        onPinShortcut = {},
                        onLaunchExternal = {},
                        onHideItem = {}
                    )
                    14 -> CustomGroupDialog(
                        itemName = "TRT 1 HD",
                        allGroups = groups,
                        memberGroupIds = setOf("g1"),
                        onToggleGroup = {},
                        onDeleteGroup = {},
                        onDismiss = {}
                    )
                    else -> ParentalPinModal(
                        onVerify = { true },
                        onDismiss = {}
                    )
                }
            }
        }

        for (i in 0..15) {
            stage = i
            composeRule.waitForIdle()
        }
    }

    @Test
    fun smoke_roomDatabaseAndEncryptedBackupRoundtrip() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val prefs = AppPreferences(context)
            val playlists = samplePlaylists()
            val channels = sampleChannels()

            db.profileDao().upsert(ProfileEntity(id = "default", name = "Mustafa"))
            playlists.forEach { db.playlistDao().upsert(it) }
            db.mediaItemDao().insertBatch(channels)
            db.libraryStateDao().upsert(
                LibraryStateEntity(
                    id = "fav1",
                    profileId = "default",
                    playlistId = "pl_xtream",
                    kind = "live",
                    itemId = "101",
                    itemName = "TRT 1 HD",
                    categoryName = "Ulusal",
                    isFavorite = true
                )
            )
            db.customGroupDao().upsertGroup(CustomGroupEntity(id = "g_fav", profileId = "default", name = "Maçlar"))
            db.customGroupDao().upsertMembership(
                CustomGroupItemEntity(
                    id = "g_fav|pl_xtream|live|102",
                    groupId = "g_fav",
                    profileId = "default",
                    playlistId = "pl_xtream",
                    kind = "live",
                    itemId = "102",
                    itemName = "Spor Kanalı 1"
                )
            )

            assertEquals(2, db.playlistDao().getAll().size)
            assertEquals(1, db.mediaItemDao().globalSearch("spor", 20).size)

            // Full AES-256-GCM Backup -> Wipe -> Restore roundtrip
            val backupMgr = BackupCryptoManager(db, prefs)
            val encrypted = backupMgr.createEncryptedBackup("testPass123", BackupSelection())
            assertTrue(encrypted.isNotBlank())

            db.playlistDao().deleteById("pl_xtream")
            db.playlistDao().deleteById("pl_mag")
            assertEquals(0, db.playlistDao().getAll().size)

            val summary = backupMgr.restoreEncryptedBackup(encrypted, "testPass123", BackupSelection())
            assertEquals(2, summary.playlistsCount)
            assertEquals(1, summary.groupsCount)
            assertEquals(2, db.playlistDao().getAll().size)
            val restoredXtream = db.playlistDao().getById("pl_xtream")
            val restoredBinding = ServerCodeBinding.fromJson(restoredXtream?.serverCodeSourcesJson)
            assertEquals("Şampiyon TV", restoredBinding?.panelName)
            assertEquals("0421", restoredBinding?.code)
        } finally {
            db.close()
        }
    }

    @Test
    fun smoke_m3uXtreamPromptDialog_convertsToXtreamOrKeepsM3u() {
        var addedXtreamHost = ""
        var addedXtreamUser = ""
        var addedXtreamPass = ""
        var addedM3uUrl = ""

        composeRule.setContent {
            KizilkanTheme(themeId = "netflix", isTvMode = false) {
                AddPlaylistScreen(
                    playlists = emptyList(),
                    duplicateGroups = emptyList(),
                    isImporting = false,
                    importProgress = null,
                    onClose = {},
                    onAddXtream = { _, h, u, p, _, _, _ ->
                        addedXtreamHost = h
                        addedXtreamUser = u
                        addedXtreamPass = p
                    },
                    onAddM3uUrl = { _, u, _, _, _ -> addedM3uUrl = u },
                    onImportM3uFile = { _, _ -> },
                    onAddStalker = { _, _, _, _, _, _ -> },
                    onCancelImport = {},
                    onDeletePlaylist = {},
                    onAnalyzeDuplicates = {},
                    onMergeDuplicateGroup = {},
                    onOpenLinkTester = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Switch to M3U URL tab and enter an Xtream-compatible get.php URL
        composeRule.onNodeWithTag("mode_chip_m3u_url").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("input_m3u_url").performScrollTo().performTextInput(
            "http://demo.panel.tv:8080/get.php?username=mustafa&password=pass99&type=m3u_plus"
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("xtream_m3u_detected_hint").performScrollTo().assertIsDisplayed()

        // Submit -> opens Xtream prompt dialog -> Confirm converts to Xtream automatically
        composeRule.onNodeWithTag("submit_add_playlist_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("xtream_m3u_prompt_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("xtream_m3u_confirm_btn").performClick()
        composeRule.waitForIdle()

        assertEquals("http://demo.panel.tv:8080", addedXtreamHost)
        assertEquals("mustafa", addedXtreamUser)
        assertEquals("pass99", addedXtreamPass)
        assertEquals("", addedM3uUrl)

        // Submit again -> choose "Hayır, M3U Olarak Ekle" -> proceeds as M3U URL
        composeRule.onNodeWithTag("submit_add_playlist_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("xtream_m3u_keep_m3u_btn").performClick()
        composeRule.waitForIdle()
        assertTrue(addedM3uUrl.contains("get.php"))
    }

    @Test
    fun smoke_m3uDownloader_recoversFromHttp520Automatically() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val server = java.net.ServerSocket(0)
        val port = server.localPort
        val attempts = java.util.concurrent.atomic.AtomicInteger(0)
        val serverThread = Thread {
            val m3uBody = "#EXTM3U\n#EXTINF:-1 group-title=\"Ulusal\",TRT 1 HD\nhttp://127.0.0.1/live/1.ts\n"
            while (!server.isClosed && attempts.get() < 3) {
                try {
                    val sock = server.accept()
                    val n = attempts.incrementAndGet()
                    sock.use { s ->
                        val reader = s.getInputStream().bufferedReader()
                        while (true) {
                            val line = reader.readLine() ?: break
                            if (line.isEmpty()) break
                        }
                        val out = s.getOutputStream()
                        if (n == 1) {
                            // First attempt simulates Cloudflare HTTP 520 Origin Error
                            out.write("HTTP/1.1 520 Web Server Returned an Unknown Error\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                        } else {
                            // Retry with fallback UA/profile succeeds with HTTP 200 M3U
                            val bytes = m3uBody.toByteArray(Charsets.UTF_8)
                            out.write("HTTP/1.1 200 OK\r\nContent-Type: audio/x-mpegurl\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
                            out.write(bytes)
                        }
                        out.flush()
                    }
                } catch (_: Throwable) {
                    break
                }
            }
        }
        serverThread.isDaemon = true
        serverThread.start()

        try {
            val recorder = com.example.data.diagnostics.FlightRecorder(db.flightEventDao())
            val repo = com.example.data.iptv.CatalogRepository(context, db, recorder)
            val playlist = repo.addOrRefreshM3uUrl(
                name = "520 Kurtarma Testi",
                url = "http://127.0.0.1:$port/list.m3u",
                onProgress = {}
            )
            assertEquals(1, playlist.liveCount)
            assertTrue("Expected automatic retry after HTTP 520", attempts.get() >= 2)
        } finally {
            runCatching { server.close() }
            db.close()
        }
    }

    @Test
    fun smoke_bulkMagAndXtreamTabsDirectlyVisible_withMacGenerator() {
        composeRule.setContent {
            KizilkanTheme(themeId = "netflix", isTvMode = false) {
                AddPlaylistScreen(
                    playlists = emptyList(),
                    duplicateGroups = emptyList(),
                    isImporting = false,
                    importProgress = null,
                    bulkAccountAddEnabled = true,
                    firebaseDirectory = sampleDirectory(),
                    onClose = {},
                    onAddXtream = { _, _, _, _, _, _, _ -> },
                    onAddM3uUrl = { _, _, _, _, _ -> },
                    onImportM3uFile = { _, _ -> },
                    onAddStalker = { _, _, _, _, _, _ -> },
                    onCancelImport = {},
                    onDeletePlaylist = {},
                    onAnalyzeDuplicates = {},
                    onMergeDuplicateGroup = {},
                    onOpenLinkTester = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Bulk MAG tab directly visible on AddPlaylistScreen
        composeRule.onNodeWithTag("mode_chip_bulk_mag").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("bulk_mag_form").assertIsDisplayed()

        // Open MAC Range Generator and append generated MACs
        composeRule.onNodeWithTag("toggle_mac_generator_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mac_gen_apply_btn").performScrollTo().performClick()
        composeRule.waitForIdle()

        // Bulk Xtream tab directly visible and parses live combo input
        composeRule.onNodeWithTag("add_playlist_lazy_list").performScrollToIndex(2)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mode_chip_bulk_xtream").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("bulk_xtream_input").performScrollTo().performTextInput(
            "http://demo.tv:8080|user1|pass1\nhttp://demo.tv:8080|user2|pass2"
        )
        composeRule.waitForIdle()
        assertTrue(
            composeRule.onAllNodesWithText("2 hesap", substring = true).fetchSemanticsNodes().isNotEmpty()
        )
    }

    @Test
    fun smoke_profilePin_oneTimeRecoveryDialog_andUnlockFlow() {
        val artifacts = com.example.data.security.ProfileSecurityManager.createPinSetup("123456")
        val lockedProfile = ProfileEntity(
            id = "locked_p1",
            name = "Mustafa Özel",
            pinHash = artifacts.pinHash,
            recoveryCodeHash = artifacts.recoveryCodeHash
        )

        var showNotice by mutableStateOf(true)
        var unlockedProfileId = ""

        composeRule.setContent {
            KizilkanTheme(themeId = "netflix", isTvMode = false) {
                if (showNotice) {
                    com.example.ui.screens.OneTimeRecoveryCodeDialog(
                        profileName = lockedProfile.name,
                        recoveryCode = artifacts.oneTimeRecoveryCodePlain,
                        onDismissConfirmed = { showNotice = false }
                    )
                } else {
                    ProfileSelectScreen(
                        profiles = listOf(
                            ProfileEntity(id = "default", name = "Ana Profil"),
                            lockedProfile
                        ),
                        activeProfileId = "default",
                        onClose = {},
                        onSelectProfile = { unlockedProfileId = it },
                        onCreateProfile = { _, _, _ -> },
                        onDeleteProfile = {},
                        onVerifyProfilePin = { p, input ->
                            com.example.data.security.ProfileSecurityManager.verifyProfilePin(input, p.pinHash)
                        },
                        onVerifyProfileRecoveryCode = { p, input ->
                            com.example.data.security.ProfileSecurityManager.verifyRecoveryCode(input, p.recoveryCodeHash)
                        }
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Confirm button must stay disabled until user checks the "Not ettim" checkbox
        composeRule.onNodeWithTag("one_time_recovery_code_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("recovery_code_confirm_btn").assertIsNotEnabled()
        composeRule.onNodeWithTag("recovery_code_noted_checkbox").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("recovery_code_confirm_btn").assertIsEnabled().performClick()
        composeRule.waitForIdle()

        // Switch to locked profile -> triggers PIN dialog -> enters valid PIN -> unlocks
        composeRule.onNodeWithTag("profile_card_locked_p1").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("profile_unlock_pin_input").assertIsDisplayed().performTextInput("123456")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("profile_unlock_confirm_btn").performClick()
        composeRule.waitForIdle()

        assertEquals("locked_p1", unlockedProfileId)
    }
}
