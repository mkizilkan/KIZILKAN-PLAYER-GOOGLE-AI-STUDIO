package com.example

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.AppDatabase
import com.example.data.db.CategorySummary
import com.example.data.db.MediaItemEntity
import com.example.data.db.PlaylistEntity
import com.example.data.db.ProfileEntity
import com.example.data.db.SearchNormalizer
import com.example.data.diagnostics.FlightRecorder
import com.example.data.iptv.AccountMergeManager
import com.example.data.iptv.CatalogRepository
import com.example.data.iptv.DirectoryPanel
import com.example.data.iptv.DirectoryScope
import com.example.data.iptv.DirectorySource
import com.example.data.iptv.DirectoryStatsSummary
import com.example.data.iptv.FirebaseDnsDirectory
import com.example.data.iptv.PanelOrigin
import com.example.data.iptv.SeriesDetail
import com.example.data.iptv.SeriesEpisode
import com.example.data.iptv.ServerCodeBinding
import com.example.data.iptv.StbDiscoveryMatch
import com.example.data.iptv.VodDetail
import com.example.data.iptv.XtreamDiscoveryMatch
import com.example.data.net.HttpClients
import com.example.data.prefs.ParentalPolicy
import com.example.data.prefs.UserSettings
import com.example.player.RecordingEntry
import com.example.player.TimeshiftTeeWriter
import com.example.service.KeepAlive
import com.example.ui.mobile.MobileHomeScreen
import com.example.ui.screens.AccountInfoDialog
import com.example.ui.screens.CategorizedSettingsScreen
import com.example.ui.screens.FirebasePanelDirectoryBox
import com.example.ui.screens.MediaDetailScreen
import com.example.ui.screens.RecordingsScreen
import com.example.ui.screens.StbDiscoveryMatchList
import com.example.ui.screens.XtreamDiscoveryMatchList
import com.example.ui.theme.KizilkanTheme
import com.example.ui.viewmodel.AppSection
import com.example.ui.viewmodel.CatalogUiState
import com.example.ui.viewmodel.DnsProbeInfo
import com.example.util.ShortcutHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.net.ServerSocket

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h800dp")
class KizilkanFullFeatureSmokeSimulationTest {

    @get:Rule
    val composeRule = createComposeRule()

    @After
    fun tearDown() {
        KeepAlive.clearAllForTest()
    }

    @Test
    fun smoke_01_mobileHome_allBottomTabsSectionTabsAndMoreMenuActions() {
        val playlists = listOf(
            PlaylistEntity(
                id = "pl_1",
                name = "Anadolu TV",
                source = "xtream",
                url = "http://anadolu.example.com:8080",
                liveCount = 320,
                vodCount = 1500,
                seriesCount = 240
            )
        )
        val channels = listOf(
            MediaItemEntity(
                playlistId = "pl_1",
                kind = "live",
                itemId = "1",
                name = "TRT 1 HD",
                normalizedName = SearchNormalizer.normalize("TRT 1 HD"),
                categoryName = "Ulusal",
                streamUrl = "http://anadolu.example.com:8080/live/u/p/1.ts"
            )
        )
        var selectedSection by mutableStateOf(AppSection.LIVE)
        var searchOpened = false
        var settingsOpened = false
        var epgOpened = false
        var multiViewOpened = false
        var refreshed = false
        var playlistsOpened = false
        var recordingsOpened = false

        composeRule.setContent {
            KizilkanTheme(themeId = "netflix", isTvMode = false) {
                MobileHomeScreen(
                    state = CatalogUiState(
                        selectedSection = selectedSection,
                        activePlaylistId = "pl_1",
                        categories = listOf(CategorySummary("Ulusal", 1)),
                        selectedCategory = "Ulusal",
                        items = channels
                    ),
                    playlists = playlists,
                    favorites = emptyList(),
                    recent = emptyList(),
                    customGroups = emptyList(),
                    onSelectSection = { selectedSection = it },
                    onSelectPlaylist = {},
                    onSelectCategory = {},
                    onPlayItem = {},
                    onLongClickItem = {},
                    onPlayLibraryItem = {},
                    onToggleFavorite = {},
                    onOpenSearch = { searchOpened = true },
                    onOpenAddPlaylist = {},
                    onRefreshPlaylist = { refreshed = true },
                    onOpenSettings = { settingsOpened = true },
                    onOpenEpgScreen = { epgOpened = true },
                    onOpenLocalMedia = {},
                    onOpenPlaylistSelect = { playlistsOpened = true },
                    onOpenDownloads = {},
                    onOpenStats = {},
                    onOpenProfiles = {},
                    onOpenMultiView = { multiViewOpened = true },
                    onOpenCatchupArchive = {},
                    onOpenTransferHub = {},
                    onOpenRecordings = { recordingsOpened = true }
                )
            }
        }
        composeRule.waitForIdle()

        // Verify top bar actions & playlist selector dropdown
        composeRule.onNodeWithTag("playlist_selector_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Tüm Listeleri Yönet", substring = true).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mobile_multiview_button").performClick()
        composeRule.onNodeWithTag("mobile_refresh_button").performClick()
        composeRule.onNodeWithTag("mobile_epg_button").performClick()
        assertTrue(playlistsOpened)
        assertTrue(multiViewOpened)
        assertTrue(refreshed)
        assertTrue(epgOpened)

        // Section tabs: Filmler -> Diziler -> Canlı
        composeRule.onNodeWithTag("nav_vod").assertHeightIsAtLeast(40.dp).performClick()
        composeRule.waitForIdle()
        assertEquals(AppSection.VOD, selectedSection)

        composeRule.onNodeWithTag("nav_series").performClick()
        composeRule.waitForIdle()
        assertEquals(AppSection.SERIES, selectedSection)

        composeRule.onNodeWithTag("nav_live").performClick()
        composeRule.waitForIdle()
        assertEquals(AppSection.LIVE, selectedSection)

        // Bottom navigation bar: Arama / Favoriler / Ayarlar
        composeRule.onNodeWithTag("bottom_nav_home").assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("mobile_search_button").assertHeightIsAtLeast(48.dp).performClick()
        composeRule.onNodeWithTag("nav_favorites").assertHeightIsAtLeast(48.dp).performClick()
        composeRule.onNodeWithTag("mobile_settings_button").assertHeightIsAtLeast(48.dp).performClick()
        composeRule.waitForIdle()
        assertTrue(searchOpened)
        assertEquals(AppSection.FAVORITES, selectedSection)
        assertTrue(settingsOpened)

        // Overflow menu opens cleanly and exposes Kayıtlarım
        composeRule.onNodeWithTag("mobile_more_menu_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Kayıtlarım", substring = true).performClick()
        composeRule.waitForIdle()
        assertTrue(recordingsOpened)
    }

    @Test
    fun smoke_02_accountInfoDialog_expiryMaskM3uDnsProbePromoteAndVideoGuard() {
        val futureExpSec = (System.currentTimeMillis() / 1000L + 45L * 86_400L).toString()
        val createdSec = (System.currentTimeMillis() / 1000L - 10L * 86_400L).toString()
        val playlist = PlaylistEntity(
            id = "pl_diag",
            name = "Elit Panel",
            source = "xtream",
            url = "http://primary.panel.tv:8080",
            username = "mustafa_pro",
            password = "SuperSecretPassword99",
            status = "Active",
            expDate = futureExpSec,
            createdAtRaw = createdSec,
            maxConnections = 2,
            activeConnections = 1,
            liveCount = 1250,
            vodCount = 8400,
            seriesCount = 620,
            backupHostsJson = HttpClients.encodeStringList(listOf("http://fast.panel.tv:8080"))
        )

        var connectionTested = false
        var promotedHost = ""
        var videoTested = false
        var speedTested = false
        var lastMessage = ""

        composeRule.setContent {
            KizilkanTheme(themeId = "netflix", isTvMode = false) {
                AccountInfoDialog(
                    playlist = playlist,
                    isPlayerOpen = true,
                    onTestConnection = {
                        connectionTested = true
                        true to "Bağlantı başarılı (42 ms)"
                    },
                    onTestAllDns = {
                        listOf(
                            DnsProbeInfo("http://primary.panel.tv:8080", ok = true, latencyMs = 190, detail = "HTTP 200"),
                            DnsProbeInfo("http://fast.panel.tv:8080", ok = true, latencyMs = 38, detail = "HTTP 200")
                        )
                    },
                    onPromoteDns = { _, host ->
                        promotedHost = host
                        true
                    },
                    onTestVideoStream = {
                        videoTested = true
                        true to "TS sync OK"
                    },
                    onTestSpeed = {
                        speedTested = true
                        true to "İlk yanıt: 40 ms • Hız: 28,4 Mbps"
                    },
                    onShowMessage = { lastMessage = it },
                    onDismiss = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Password must be masked initially, revealed on toggle
        composeRule.onNodeWithTag("account_info_password_text").assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithText("SuperSecretPassword99").fetchSemanticsNodes().isEmpty())
        composeRule.onNodeWithTag("account_info_toggle_password").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertTrue(composeRule.onAllNodesWithText("SuperSecretPassword99").fetchSemanticsNodes().isNotEmpty())

        // Live connection test
        composeRule.onNodeWithTag("account_info_test_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertTrue(connectionTested)

        // Multi-DNS test -> Promote fastest DNS
        composeRule.onNodeWithTag("account_info_dns_test_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("account_info_promote_fastest_dns").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals("http://fast.panel.tv:8080", promotedHost)

        // Video test button must be disabled while player is open (single-connection guard!)
        composeRule.onNodeWithTag("account_info_video_test_btn").performScrollTo().assertIsNotEnabled()
        assertFalse("Video stream test must NOT open second stream while player is open", videoTested)
        assertTrue(
            composeRule.onAllNodesWithText("Tek bağlantı koruması", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        )

        // Speed test runs cleanly
        composeRule.onNodeWithTag("account_info_speed_test_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertTrue(speedTested)
    }

    @Test
    fun smoke_03_settingsAll5Tabs_phoneLayout_engineBufferParentalOrphansAndVersion() {
        var selectedTheme = "netflix"
        var refreshedAll = false
        var scannedOrphans = false
        var cleanedOrphans = false
        var signedOutProfile = false

        composeRule.setContent {
            KizilkanTheme(themeId = "netflix", isTvMode = false) {
                CategorizedSettingsScreen(
                    settings = UserSettings(
                        themeId = "netflix",
                        hideAdultEnabled = false,
                        backgroundPlaybackEnabled = false,
                        homeShortcutsEnabled = true,
                        autoRefreshEnabled = true,
                        autoRefreshIntervalMinutes = 360
                    ),
                    profiles = listOf(ProfileEntity(id = "default", name = "Ana Profil")),
                    flightEvents = emptyList(),
                    availableCategories = listOf("Ulusal", "Sinema VIP", "Spor"),
                    orphanedItemsCount = 12,
                    driveConnected = false,
                    driveBackups = emptyList(),
                    isDriveBusy = false,
                    onClose = {},
                    onSetTheme = { selectedTheme = it },
                    onSetTvMode = {},
                    onSetTvLayout = {},
                    onSetBuffer = {},
                    onSetFineBufferDelay = {},
                    onSetEngine = {},
                    onSetTimeshift = {},
                    onSetBackgroundPlayback = {},
                    onSetTvPreview = {},
                    onSetOpenLastChannel = {},
                    onSetColoredRemoteAction = { _, _ -> },
                    onSwitchProfile = {},
                    onCreateProfile = { _, _ -> },
                    onSignOutProfile = { signedOutProfile = true },
                    onConfigureParental = { _, _, _ -> },
                    onSetHideAdultEnabled = {},
                    onSetHomeShortcutsEnabled = {},
                    onRefreshAllPlaylists = { refreshedAll = true },
                    onRefreshOrphanedCount = { scannedOrphans = true },
                    onCleanOrphanedCatalogItems = { cleanedOrphans = true },
                    onExportBackup = { _, _ -> "" },
                    onRestoreBackup = { _, _, _ -> },
                    onDriveAuthorized = {},
                    onRefreshDriveBackups = {},
                    onUploadBackupToDrive = { _, _ -> },
                    onRestoreBackupFromDrive = { _, _, _ -> },
                    onExportDiagnosticsMarkdown = { "" },
                    onClearDiagnostics = {},
                    onShowMessage = {},
                    onSetBulkAccountAddEnabled = {},
                    onSetFirebaseCodeSourceUrl = {}
                )
            }
        }
        composeRule.waitForIdle()

        val verticalList = SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
        val horizontalTabs = SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange)

        // Tab 1: General (Theme, Refresh All, Orphan cleanup)
        composeRule.onNodeWithTag("settings_tab_general").performClick()
        composeRule.waitForIdle()
        composeRule.onNode(verticalList).performScrollToNode(hasTestTag("settings_refresh_all_btn"))
        composeRule.onNodeWithTag("settings_refresh_all_btn").performClick()
        composeRule.onNode(verticalList).performScrollToNode(hasTestTag("theme_chip_turkish_flag"))
        composeRule.onNodeWithTag("theme_chip_turkish_flag").performClick()
        composeRule.onNode(verticalList).performScrollToNode(hasTestTag("settings_scan_orphans_btn"))
        composeRule.onNodeWithTag("settings_scan_orphans_btn").performClick()
        composeRule.onNode(verticalList).performScrollToNode(hasTestTag("settings_clean_orphans_btn"))
        composeRule.onNodeWithTag("settings_clean_orphans_btn").performClick()
        composeRule.waitForIdle()
        assertTrue(refreshedAll)
        assertEquals("turkish_flag", selectedTheme)
        assertTrue(scannedOrphans)
        assertTrue(cleanedOrphans)

        // Tab 2: Player (Engine, Fine buffer presets, Background playback)
        composeRule.onNode(horizontalTabs).performScrollToNode(hasTestTag("settings_tab_player"))
        composeRule.onNodeWithTag("settings_tab_player").performClick()
        composeRule.waitForIdle()
        composeRule.onNode(verticalList).performScrollToNode(hasText("LibMPV", substring = true))
        assertTrue(composeRule.onAllNodesWithText("LibMPV", substring = true).fetchSemanticsNodes().isNotEmpty())
        composeRule.onNode(verticalList).performScrollToNode(hasText("Arka Planda", substring = true))
        assertTrue(composeRule.onAllNodesWithText("Arka Planda", substring = true).fetchSemanticsNodes().isNotEmpty())

        // Tab 3: Profiles & Parental (Sign out, +18 toggle)
        composeRule.onNode(horizontalTabs).performScrollToNode(hasTestTag("settings_tab_profiles"))
        composeRule.onNodeWithTag("settings_tab_profiles").performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodes(verticalList).onFirst().performScrollToNode(hasTestTag("settings_sign_out_profile"))
        composeRule.onNodeWithTag("settings_sign_out_profile").performClick()
        composeRule.waitForIdle()
        assertTrue(signedOutProfile)

        // Tab 4: Backup & Firebase
        composeRule.onNode(horizontalTabs).performScrollToNode(hasTestTag("settings_tab_backup"))
        composeRule.onNodeWithTag("settings_tab_backup").performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodes(verticalList).onFirst().performScrollToNode(hasTestTag("settings_firebase_source_input"))
        composeRule.onNodeWithTag("settings_firebase_source_input").assertIsDisplayed()
        composeRule.onAllNodes(verticalList).onFirst().performScrollToNode(hasTestTag("export_backup_btn"))
        composeRule.onNodeWithTag("export_backup_btn").assertIsDisplayed()

        // Tab 5: About & Diagnostics (Version 1.5.0)
        composeRule.onNode(horizontalTabs).performScrollToNode(hasTestTag("settings_tab_about"))
        composeRule.onNodeWithTag("settings_tab_about").performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodes(verticalList).onFirst().performScrollToNode(hasTestTag("settings_app_version_text"))
        composeRule.onNodeWithTag("settings_app_version_text").assertIsDisplayed()
        assertTrue(
            composeRule.onAllNodesWithText(BuildConfig.VERSION_NAME, substring = true).fetchSemanticsNodes().isNotEmpty()
        )
        composeRule.onNodeWithTag("toggle_diagnostics_btn").performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun smoke_04_firebaseRichDirectory_selectAllExpiredWarningAndLiveMatchCards() {
        val futureExp = (System.currentTimeMillis() / 1000L + 60L * 86_400L).toString()
        val pastExp = "1609459200" // 2021-01-01 (expired)
        val activePanel = DirectoryPanel(
            panelName = "MegaPanel",
            displayName = "Mega TV HD",
            directoryKey = FirebaseDnsDirectory.panelNameKey("MegaPanel"),
            code = "9090",
            codes = listOf("9090"),
            hosts = listOf("http://mega1.example.com:8080", "http://mega2.example.com:8080"),
            sources = listOf(PanelOrigin(DirectorySource.SPLAYER, "https://rtdb.example.com", "MegaPanel", "9090", listOf("http://mega1.example.com:8080"))),
            logoUrl = "https://cdn.example.com/mega.png",
            expireRaw = futureExp,
            themeColor = "#10B981",
            userAgent = "MegaCustomUA/2.0",
            hostsLimit = 4,
            links = mapOf("Telegram" to "https://t.me/megapanel")
        )
        val closedPanel = DirectoryPanel(
            panelName = "EskiPanel",
            displayName = "Eski Panel",
            directoryKey = FirebaseDnsDirectory.panelNameKey("EskiPanel"),
            code = "1111",
            codes = listOf("1111"),
            hosts = listOf("http://eski.example.com:8080"),
            sources = listOf(PanelOrigin(DirectorySource.MASTERIPTV, "https://rtdb2.example.com", "EskiPanel", "1111", listOf("http://eski.example.com:8080"))),
            expireRaw = pastExp,
            isExpired = true,
            isClosed = true
        )

        var selectedPanels by mutableStateOf<List<DirectoryPanel>>(listOf(closedPanel))
        var confirmedXtream: XtreamDiscoveryMatch? = null
        var confirmedStb: StbDiscoveryMatch? = null

        val xtreamMatch = XtreamDiscoveryMatch(
            panelName = "MegaPanel",
            code = "9090",
            server = "http://mega1.example.com:8080",
            sources = activePanel.sources,
            status = "Active",
            expDate = futureExp,
            createdAt = "1700000000",
            maxConnections = 3,
            activeConnections = 1,
            userAgent = "MegaCustomUA/2.0",
            liveCount = 950,
            vodCount = 4200,
            seriesCount = 310
        )
        val stbMatch = StbDiscoveryMatch(
            panelName = "MegaPanel",
            code = "9090",
            portalBase = "http://mega1.example.com:8080",
            resolvedEndpoint = "http://mega1.example.com:8080/portal.php",
            mac = "00:1A:79:AA:BB:CC",
            profile = "MAG254",
            sources = activePanel.sources,
            expDate = futureExp,
            createdAt = "1700000000",
            liveCount = 500,
            vodCount = 1000,
            seriesCount = 120
        )

        composeRule.setContent {
            KizilkanTheme(themeId = "netflix", isTvMode = false) {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    FirebasePanelDirectoryBox(
                        directory = listOf(activePanel, closedPanel),
                        directoryStats = DirectoryStatsSummary(
                            rawPanelCount = 2,
                            uniquePanelCount = 2,
                            totalUniqueHostsCount = 3,
                            customUaCount = 1,
                            expiredPanelCount = 1,
                            closedPanelCount = 1,
                            codedPanelCount = 2
                        ),
                        isLoadingDirectory = false,
                        scope = DirectoryScope.ALL,
                        selectedPanels = selectedPanels,
                        selectedHostsOverride = null,
                        onScopeChange = {},
                        onRefreshDirectory = {},
                        onSelectPanels = { next, _ -> selectedPanels = next }
                    )
                    XtreamDiscoveryMatchList(
                        matches = listOf(xtreamMatch),
                        isImporting = false,
                        onAddMatch = { confirmedXtream = it }
                    )
                    StbDiscoveryMatchList(
                        matches = listOf(stbMatch),
                        isImporting = false,
                        onAddMatch = { confirmedStb = it }
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Closed/expired panel displays red warning banner (F5)
        composeRule.onNodeWithTag("firebase_panel_warning_banner").assertIsDisplayed()

        // Select All Panels works across visible directory entries
        composeRule.onNodeWithTag("firebase_select_all_panels_btn").performClick()
        composeRule.waitForIdle()
        assertEquals(2, selectedPanels.size)

        // Hide expired chip filters closed/expired panel cleanly
        composeRule.onNodeWithTag("firebase_hide_expired_chip").performClick()
        composeRule.waitForIdle()

        // Clear selected panels resets list
        composeRule.onNodeWithTag("firebase_clear_selected_panels_btn").performClick()
        composeRule.waitForIdle()
        assertTrue(selectedPanels.isEmpty())

        // Found account match cards render counts & confirm cleanly
        composeRule.onNodeWithTag("confirm_xtream_match_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals("MegaPanel", confirmedXtream?.panelName)

        composeRule.onNodeWithTag("confirm_stb_match_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals("00:1A:79:AA:BB:CC", confirmedStb?.mac)
    }

    @Test
    fun smoke_05_recordingsScreenAndTimeshiftTeeWriter_singleConnectionByteAccurate() {
        runBlocking {
        val tempDir = File.createTempFile("kizilkan_rec_smoke", "").apply {
            delete()
            mkdirs()
        }
        try {
            // Create 3 synthetic MPEG-TS packets (188 bytes each, starting with 0x47 sync byte)
            val segs = (1..3).map { idx ->
                File(tempDir, "seg_$idx.ts").apply {
                    val pkt = ByteArray(188) { b -> if (b == 0) 0x47.toByte() else (idx and 0xFF).toByte() }
                    writeBytes(pkt)
                }
            }
            val outputFile = File(tempDir, "TRT1_20261209_1200.ts")
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            var reportedBytes = 0L
            val writer = TimeshiftTeeWriter(
                outputFile = outputFile,
                scope = scope,
                onBytesWritten = { reportedBytes = it }
            )
            segs.forEach { writer.offer(it) }
            writer.finish()
            writer.job.join()

            assertTrue("Output .ts recording must exist", outputFile.exists())
            assertEquals("All 3x188 TS bytes must be written cleanly", 3L * 188L, outputFile.length())
            assertEquals(3L * 188L, reportedBytes)
            assertEquals(0x47.toByte(), outputFile.readBytes()[0])

            // Render RecordingsScreen with the real saved recording
            val entry = RecordingEntry(
                filePath = outputFile.absolutePath,
                fileName = outputFile.name,
                title = "TRT 1 HD",
                sizeBytes = outputFile.length(),
                lastModifiedMs = outputFile.lastModified()
            )
            var playedEntry: RecordingEntry? = null
            var deletedEntry: RecordingEntry? = null

            composeRule.setContent {
                KizilkanTheme(themeId = "netflix", isTvMode = false) {
                    RecordingsScreen(
                        recordings = listOf(entry),
                        onRefresh = {},
                        onPlay = { playedEntry = it },
                        onDelete = { deletedEntry = it },
                        onShowMessage = {},
                        onClose = {}
                    )
                }
            }
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("recording_card_${entry.fileName}").assertIsDisplayed()
            composeRule.onNodeWithText("Oynat").performClick()
            composeRule.waitForIdle()
            assertEquals(entry.fileName, playedEntry?.fileName)

            // Tapping Delete icon must open confirmation dialog first and NOT delete immediately
            composeRule.onNodeWithContentDescription("Sil").performClick()
            composeRule.waitForIdle()
            assertEquals(null, deletedEntry)
            composeRule.onNodeWithText("Kaydı Sil", substring = true).assertIsDisplayed()
            // Confirming deletion in dialog invokes onDelete cleanly
            composeRule.onNodeWithText("Sil").performClick()
            composeRule.waitForIdle()
            assertEquals(entry.fileName, deletedEntry?.fileName)
        } finally {
            tempDir.deleteRecursively()
        }
        }
    }

    @Test
    @Config(sdk = [36], qualifiers = "w320dp-h800dp")
    fun smoke_06_mediaDetailVodAndSeries_narrowPhoneLayoutNoCrash() {
        val movie = MediaItemEntity(
            playlistId = "pl_1",
            kind = "vod",
            itemId = "m1",
            name = "Büyük Macera (2025)",
            normalizedName = "buyuk macera 2025",
            categoryName = "Aksiyon",
            streamUrl = "http://cdn.example.com/movie/m1.mp4",
            rating = "8.4",
            year = "2025",
            plot = "Sürükleyici bir bilimkurgu aksiyon filmi."
        )
        val series = MediaItemEntity(
            playlistId = "pl_1",
            kind = "series",
            itemId = "s1",
            name = "Anadolu Efsanesi",
            normalizedName = "anadolu efsanesi",
            categoryName = "Yerli Diziler"
        )
        val ep1 = SeriesEpisode(
            id = "ep_101",
            seasonNumber = 1,
            episodeNumber = 1,
            title = "Başlangıç",
            containerExt = "mp4",
            duration = "48:00"
        )
        val ep2 = SeriesEpisode(
            id = "ep_201",
            seasonNumber = 2,
            episodeNumber = 1,
            title = "Yeni Dönem",
            containerExt = "mp4",
            duration = "52:00"
        )

        var mode by mutableStateOf("vod")
        var playedMovie = false
        var playedEpisodeId = ""
        var downloadedMovie = false

        composeRule.setContent {
            KizilkanTheme(themeId = "netflix", isTvMode = false) {
                if (mode == "vod") {
                    MediaDetailScreen(
                        item = movie,
                        seriesDetail = null,
                        vodDetail = VodDetail(
                            title = movie.name,
                            plot = movie.plot,
                            cast = "Ali Veli",
                            director = "Ahmet Yönetmen",
                            genre = "Aksiyon, Bilimkurgu",
                            rating = "8.4",
                            year = "2025",
                            duration = "02:14:00",
                            backdropUrl = "",
                            containerExt = "mp4"
                        ),
                        isLoading = false,
                        onClose = {},
                        onPlayMovie = { playedMovie = true },
                        onPlayEpisode = { _, _ -> },
                        onToggleFavorite = {},
                        onDownloadMovie = { downloadedMovie = true }
                    )
                } else {
                    MediaDetailScreen(
                        item = series,
                        seriesDetail = SeriesDetail(
                            title = series.name,
                            plot = "Tarihi dram dizisi",
                            cast = "Ayşe Yılmaz",
                            director = "Mehmet Yönetmen",
                            genre = "Dram",
                            rating = "8.8",
                            year = "2024",
                            coverUrl = "",
                            backdropUrl = "",
                            seasons = mapOf(1 to listOf(ep1), 2 to listOf(ep2))
                        ),
                        vodDetail = null,
                        isLoading = false,
                        onClose = {},
                        onPlayMovie = {},
                        onPlayEpisode = { _, ep -> playedEpisodeId = ep.id },
                        onToggleFavorite = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("detail_play_button").performClick()
        composeRule.onNodeWithTag("detail_download_button").performClick()
        composeRule.waitForIdle()
        assertTrue(playedMovie)
        assertTrue(downloadedMovie)

        // Switch to Series detail and switch Season 1 -> Season 2 -> play episode
        mode = "series"
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Sezon 2", substring = true).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Yeni Dönem", substring = true).performClick()
        composeRule.waitForIdle()
        assertEquals("ep_201", playedEpisodeId)
    }

    @Test
    fun smoke_07_dynamicShortcuts_and_keepAliveMultiJobLifecycle() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        // Enable shortcuts -> all 3 distinct actions registered
        ShortcutHelper.syncDynamicLauncherShortcuts(context, enabled = true)
        val shortcuts = ShortcutManagerCompat.getDynamicShortcuts(context)
        val actions = shortcuts.mapNotNull { it.intent.action }.toSet()
        assertTrue(actions.contains(ShortcutHelper.ACTION_SHORTCUT_SEARCH))
        assertTrue(actions.contains(ShortcutHelper.ACTION_SHORTCUT_FAVORITES))
        assertTrue(actions.contains(ShortcutHelper.ACTION_SHORTCUT_EPG))
        assertEquals("Each shortcut must have a unique Intent action", 3, actions.size)

        // Disable shortcuts -> cleanly removed
        ShortcutHelper.syncDynamicLauncherShortcuts(context, enabled = false)
        assertTrue(ShortcutManagerCompat.getDynamicShortcuts(context).isEmpty())

        // KeepAlive multi-job reference counting
        KeepAlive.clearAllForTest()
        KeepAlive.acquire(null, "t_epg", "EPG Güncelleniyor")
        KeepAlive.acquire(null, "t_dl", "Film İndiriliyor")
        KeepAlive.acquire(null, "t_bak", "Yedekleniyor")
        assertEquals(3, KeepAlive.activeCount())
        KeepAlive.release("t_epg")
        KeepAlive.release("t_dl")
        assertEquals(1, KeepAlive.activeCount())
        assertEquals(listOf("Yedekleniyor"), KeepAlive.labels.value)
        KeepAlive.release("t_bak")
        assertEquals(0, KeepAlive.activeCount())
    }

    @Test
    fun smoke_08_endToEndMockXtreamServer_importDuplicateMergeAndParentalGlobalSearch() {
        runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        val server = ServerSocket(0)
        val port = server.localPort
        val serverThread = Thread {
            while (!server.isClosed) {
                try {
                    val sock = server.accept()
                    sock.use { s ->
                        val reader = s.getInputStream().bufferedReader()
                        val reqLine = reader.readLine() ?: return@use
                        while (true) {
                            val line = reader.readLine() ?: break
                            if (line.isEmpty()) break
                        }
                        val body = when {
                            reqLine.contains("action=get_live_categories") ->
                                """[{"category_id":"1","category_name":"Ulusal"},{"category_id":"2","category_name":"XXX +18 Yetişkin"},{"category_id":"3","category_name":"Sinema VIP"}]"""
                            reqLine.contains("action=get_live_streams") ->
                                """[
                                    {"stream_id":101,"name":"TRT 1 HD","category_id":"1","stream_icon":"","tv_archive":1,"tv_archive_duration":7},
                                    {"stream_id":102,"name":"Adult Channel +18","category_id":"2","stream_icon":""},
                                    {"stream_id":103,"name":"VIP Galaksi","category_id":"3","stream_icon":""}
                                ]"""
                            reqLine.contains("action=get_vod_categories") ->
                                """[{"category_id":"10","category_name":"Aksiyon Filmleri"}]"""
                            reqLine.contains("action=get_vod_streams") ->
                                """[{"stream_id":201,"name":"Gökyüzü Yolcusu","category_id":"10","container_extension":"mp4"}]"""
                            reqLine.contains("action=get_series_categories") ->
                                """[{"category_id":"20","category_name":"Dram Dizileri"}]"""
                            reqLine.contains("action=get_series") ->
                                """[{"series_id":301,"name":"Bozkır Hikayesi","category_id":"20"}]"""
                            else ->
                                """{
                                    "user_info":{
                                        "username":"MustafaTest",
                                        "password":"pass123",
                                        "status":"Active",
                                        "auth":1,
                                        "exp_date":"1900000000",
                                        "created_at":"1700000000",
                                        "max_connections":"2",
                                        "active_cons":"0"
                                    },
                                    "server_info":{"url":"127.0.0.1","port":"$port"}
                                }"""
                        }
                        val bytes = body.toByteArray(Charsets.UTF_8)
                        val out = s.getOutputStream()
                        out.write("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
                        out.write(bytes)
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
            val recorder = FlightRecorder(db.flightEventDao())
            val repo = CatalogRepository(context, db, recorder)
            val binding = ServerCodeBinding(
                panelName = "MockPanel",
                code = "7788",
                preferredServer = "http://127.0.0.1:$port",
                sources = listOf(PanelOrigin(DirectorySource.SPLAYER, "https://rtdb.example.com", "MockPanel", "7788", listOf("http://127.0.0.1:$port")))
            )

            // 1. Real HTTP Xtream import
            val pl1 = repo.addOrRefreshXtream(
                name = "Mock Xtream 1",
                host = "http://127.0.0.1:$port",
                username = "MustafaTest",
                password = "pass123",
                serverCodeBinding = binding,
                onProgress = {}
            )
            assertEquals(3, pl1.liveCount)
            assertEquals(1, pl1.vodCount)
            assertEquals(1, pl1.seriesCount)
            assertEquals("1900000000", pl1.expDate)
            assertEquals("1700000000", pl1.createdAtRaw)
            assertEquals(2, pl1.maxConnections)

            // 2. Second playlist row with same credentials on alternate DNS -> Duplicate detection & merge
            val pl2 = pl1.copy(
                id = "pl_dup_dns",
                name = "Mock Xtream Backup",
                url = "http://localhost:$port",
                serverCodeSourcesJson = ""
            )
            db.playlistDao().upsert(pl2)
            val mergeMgr = AccountMergeManager(db, recorder)
            val groups = mergeMgr.findDuplicateGroups()
            assertEquals("Same credentials on 2 DNS hosts must form 1 duplicate group", 1, groups.size)

            val grp = groups.first()
            val mergeRes = mergeMgr.executeMerge(grp.primary.id, grp.duplicates.map { it.id })
            assertEquals(1, mergeRes.mergedDuplicateCount)
            assertEquals("After merge only 1 playlist must remain", 1, db.playlistDao().getAll().size)
            val merged = db.playlistDao().getById(mergeRes.primaryPlaylistId)
            assertNotNull(merged)
            val mergedBackups = HttpClients.parseStringList(merged!!.backupHostsJson)
            assertTrue("Backup DNS host must be preserved", mergedBackups.isNotEmpty())
            val mergedBinding = ServerCodeBinding.fromJson(merged.serverCodeSourcesJson)
            assertEquals("ServerCodeBinding must survive merge (H1)", "7788", mergedBinding?.code)

            // 3. Global search + ParentalPolicy filtering verification
            val allLive = db.mediaItemDao().globalSearch("", 50)
            val rawSearchAdult = db.mediaItemDao().globalSearch("adult", 20)
            assertEquals(1, rawSearchAdult.size)

            // Standalone +18 filter blocks adult channel even with parentalEnabled = false
            val filteredWithStandaloneAdult = rawSearchAdult.filterNot { item ->
                ParentalPolicy.isItemBlocked(
                    itemName = item.name,
                    categoryName = item.categoryName,
                    parentalEnabled = false,
                    blockedKeywordsRaw = "",
                    lockedCategories = emptySet(),
                    hideAdultEnabled = true
                )
            }
            assertTrue("Standalone +18 toggle must filter adult item from search", filteredWithStandaloneAdult.isEmpty())

            // Locked category "Sinema VIP" blocked in search until session unlocked
            val rawSearchVip = db.mediaItemDao().globalSearch("galaksi", 20)
            assertEquals(1, rawSearchVip.size)
            val blockedVip = rawSearchVip.filterNot { item ->
                ParentalPolicy.isItemBlocked(
                    itemName = item.name,
                    categoryName = item.categoryName,
                    parentalEnabled = true,
                    blockedKeywordsRaw = "",
                    lockedCategories = setOf("Sinema VIP"),
                    sessionUnlockedCategories = emptySet()
                )
            }
            assertTrue("Locked category must be filtered out of global search", blockedVip.isEmpty())

            val unlockedVip = rawSearchVip.filterNot { item ->
                ParentalPolicy.isItemBlocked(
                    itemName = item.name,
                    categoryName = item.categoryName,
                    parentalEnabled = true,
                    blockedKeywordsRaw = "",
                    lockedCategories = setOf("Sinema VIP"),
                    sessionUnlockedCategories = setOf("sinema vip")
                )
            }
            assertEquals("Session-unlocked category must appear in search", 1, unlockedVip.size)
            assertTrue(allLive.isNotEmpty())
        } finally {
            runCatching { server.close() }
            db.close()
        }
        }
    }
}
