package com.example

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.AppDatabase
import com.example.data.iptv.BulkServerSourceMode
import com.example.data.iptv.DirectoryPanel
import com.example.data.iptv.DirectoryScope
import com.example.data.iptv.DirectorySource
import com.example.data.iptv.FirebaseDnsDirectory
import com.example.data.iptv.PanelOrigin
import com.example.data.iptv.SingleDiscoveryMode
import com.example.data.iptv.StbAddMode
import com.example.data.scan.BulkScanEngine
import com.example.data.scan.MagBulkUiState
import com.example.data.scan.ProxyPoolManager
import com.example.data.scan.XtreamBulkCandidate
import com.example.data.scan.XtreamBulkUiState
import com.example.ui.screens.BulkMagScanForm
import com.example.ui.screens.BulkServerTargetResolver
import com.example.ui.screens.BulkXtreamScanForm
import com.example.ui.screens.FirebaseStbSingleForm
import com.example.ui.screens.FirebaseXtreamSingleForm
import com.example.ui.theme.KizilkanTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w400dp-h900dp")
class ServerSelectionAndBulkModesTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun samplePanels(): List<DirectoryPanel> = listOf(
        DirectoryPanel(
            panelName = "AnadoluPro",
            displayName = "Anadolu Pro TV",
            directoryKey = FirebaseDnsDirectory.panelNameKey("AnadoluPro"),
            code = "9001",
            codes = listOf("9001"),
            hosts = listOf("http://anadolu1.example.com:8080", "http://anadolu2.example.com:8080"),
            sources = listOf(PanelOrigin(DirectorySource.SPLAYER, "https://rtdb.example.com", "AnadoluPro", "9001", listOf("http://anadolu1.example.com:8080")))
        ),
        DirectoryPanel(
            panelName = "EgeStream",
            displayName = "Ege Stream HD",
            directoryKey = FirebaseDnsDirectory.panelNameKey("EgeStream"),
            code = "9002",
            codes = listOf("9002"),
            hosts = listOf("http://ege1.example.com:8080"),
            sources = listOf(PanelOrigin(DirectorySource.SPLAYER, "https://rtdb.example.com", "EgeStream", "9002", listOf("http://ege1.example.com:8080")))
        ),
        DirectoryPanel(
            panelName = "KaradenizNet",
            displayName = "Karadeniz Net",
            directoryKey = FirebaseDnsDirectory.panelNameKey("KaradenizNet"),
            code = "",
            codes = emptyList(),
            hosts = listOf("http://karadeniz.example.com:8080"),
            sources = listOf(PanelOrigin(DirectorySource.MASTERIPTV, "https://rtdb2.example.com", "KaradenizNet", null, listOf("http://karadeniz.example.com:8080")))
        )
    )

    @Test
    fun singleXtream_unknownServerMode_showsAllPanelsAndSupportsSelectAll() {
        val panels = samplePanels()
        var capturedMode: SingleDiscoveryMode? = null
        var capturedPanels: List<DirectoryPanel> = emptyList()
        var capturedUser = ""
        var capturedPass = ""

        composeRule.setContent {
            KizilkanTheme(themeId = "netflix", isTvMode = false) {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    FirebaseXtreamSingleForm(
                        customName = "",
                        directory = panels,
                        isLoadingDirectory = false,
                        codeSourceUrl = FirebaseDnsDirectory.DEFAULT_CODE_SOURCE,
                        isDiscovering = false,
                        discoveryProgress = null,
                        xtreamMatches = emptyList(),
                        isImporting = false,
                        onLoadDirectory = {},
                        onUpdateCodeSource = {},
                        onStartDiscovery = { mode, _, _, selPanels, _, user, pass, _ ->
                            capturedMode = mode
                            capturedPanels = selPanels
                            capturedUser = user
                            capturedPass = pass
                        },
                        onTogglePauseDiscovery = {},
                        onCancelDiscovery = {},
                        onConfirmXtreamMatch = { _, _, _, _ -> }
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Switch to "Paneli bilmiyorum" (AUTO)
        composeRule.onNodeWithTag("xtream_fb_mode_auto").performClick()
        composeRule.waitForIdle()

        // All panel names must be visible and Select All button must select all 3 panels
        assertTrue(composeRule.onAllNodesWithText("Anadolu Pro TV", substring = true).fetchSemanticsNodes().isNotEmpty())
        assertTrue(composeRule.onAllNodesWithText("Ege Stream HD", substring = true).fetchSemanticsNodes().isNotEmpty())
        assertTrue(composeRule.onAllNodesWithText("Karadeniz Net", substring = true).fetchSemanticsNodes().isNotEmpty())

        composeRule.onNodeWithTag("firebase_select_all_panels_btn").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("input_fb_xtream_user").performScrollTo().performTextInput("ali_user")
        composeRule.onNodeWithTag("input_fb_xtream_pass").performScrollTo().performTextInput("sifre123")
        composeRule.onNodeWithTag("start_fb_xtream_discovery_btn").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertEquals(SingleDiscoveryMode.AUTO, capturedMode)
        assertEquals(3, capturedPanels.size)
        assertEquals("ali_user", capturedUser)
        assertEquals("sifre123", capturedPass)
    }

    @Test
    fun singleStb_unknownServerMode_showsAllPanelsAndSupportsSelectAll() {
        val panels = samplePanels()
        var capturedMode: StbAddMode? = null
        var capturedPanels: List<DirectoryPanel> = emptyList()
        var capturedMac = ""

        composeRule.setContent {
            KizilkanTheme(themeId = "netflix", isTvMode = false) {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    FirebaseStbSingleForm(
                        customName = "",
                        directory = panels,
                        isLoadingDirectory = false,
                        codeSourceUrl = FirebaseDnsDirectory.DEFAULT_CODE_SOURCE,
                        isDiscovering = false,
                        discoveryProgress = null,
                        stbMatches = emptyList(),
                        isImporting = false,
                        onLoadDirectory = {},
                        onUpdateCodeSource = {},
                        onAddManualStalker = { _, _, _, _, _, _ -> },
                        onStartStbDiscovery = { mode, _, _, selPanels, _, mac, _, _ ->
                            capturedMode = mode
                            capturedPanels = selPanels
                            capturedMac = mac
                        },
                        onTogglePauseDiscovery = {},
                        onCancelDiscovery = {},
                        onConfirmStbMatch = { _, _ -> }
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Switch to "Paneli bilmiyorum (Tek MAC Otomatik)" (AUTO)
        composeRule.onNodeWithTag("stb_mode_auto").performClick()
        composeRule.waitForIdle()

        assertTrue(composeRule.onAllNodesWithText("Anadolu Pro TV", substring = true).fetchSemanticsNodes().isNotEmpty())
        composeRule.onNodeWithTag("firebase_select_all_panels_btn").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("input_mag_mac").performScrollTo().performTextReplacement("00:1A:79:11:22:33")
        composeRule.onNodeWithTag("start_fb_stb_discovery_btn").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertEquals(StbAddMode.AUTO, capturedMode)
        assertEquals(3, capturedPanels.size)
        assertEquals("00:1A:79:11:22:33", capturedMac)
    }

    @Test
    fun bulkXtreamForm_supportsAll4Modes_codeDirectoryUnknownSelectAllAndManualDnsPort() {
        val panels = samplePanels()
        var lastHosts: List<String> = emptyList()
        var lastCode = ""
        var lastCandidatesCount = 0

        composeRule.setContent {
            KizilkanTheme(themeId = "netflix", isTvMode = false) {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    BulkXtreamScanForm(
                        state = XtreamBulkUiState(),
                        firebaseDirectory = panels,
                        workingProxyCount = 0,
                        isImporting = false,
                        onLoadFirebaseDirectory = {},
                        onStartScan = { candidates, hosts, _, _, _, _, code ->
                            lastCandidatesCount = candidates.size
                            lastHosts = hosts
                            lastCode = code
                        },
                        onTogglePause = {},
                        onStop = {},
                        onRetryFailed = {},
                        onToggleResultSelection = {},
                        onSelectAllActive = {},
                        onImportSelected = {},
                        onShowMessage = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // All 4 server selection chips must be present
        composeRule.onNodeWithTag("bulk_xtream_source_code").assertIsDisplayed()
        composeRule.onNodeWithTag("bulk_xtream_source_directory").assertIsDisplayed()
        composeRule.onNodeWithTag("bulk_xtream_source_unknown").assertIsDisplayed()
        composeRule.onNodeWithTag("bulk_xtream_source_manual").assertIsDisplayed()

        // Enter combo accounts once
        composeRule.onNodeWithTag("bulk_xtream_input").performScrollTo().performTextInput("user1:pass1\nuser2:pass2")
        composeRule.waitForIdle()

        // 1. CODE mode
        composeRule.onNodeWithTag("bulk_xtream_source_code").performScrollTo().performClick()
        composeRule.onNodeWithTag("bulk_xtream_code_input").performScrollTo().performTextInput("9001")
        composeRule.onNodeWithTag("start_bulk_xtream_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(2, lastCandidatesCount)
        assertEquals("9001", lastCode)
        assertEquals(2, lastHosts.size)

        // 2. UNKNOWN ("Paneli Bilmiyorum") mode with full panel list + Select All
        composeRule.onNodeWithTag("bulk_xtream_source_unknown").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertTrue(composeRule.onAllNodesWithText("Karadeniz Net", substring = true).fetchSemanticsNodes().isNotEmpty())
        composeRule.onNodeWithTag("firebase_select_all_panels_btn").performScrollTo().performClick()
        composeRule.onNodeWithTag("start_bulk_xtream_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals("", lastCode)
        assertEquals(4, lastHosts.size) // 2 + 1 + 1 unique DNS across all 3 panels

        // 3. MANUAL DNS:Port mode
        composeRule.onNodeWithTag("bulk_xtream_source_manual").performScrollTo().performClick()
        composeRule.onNodeWithTag("bulk_xtream_manual_dns_input")
            .performScrollTo()
            .performTextInput("http://custom1.tv:8080\ncustom2.tv:2082")
        composeRule.onNodeWithTag("start_bulk_xtream_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals("", lastCode)
        assertEquals(listOf("http://custom1.tv:8080", "http://custom2.tv:2082"), lastHosts)
    }

    @Test
    fun bulkMagForm_supportsAll4Modes_codeDirectoryUnknownSelectAllAndManualDnsPort() {
        val panels = samplePanels()
        var lastPortals: List<String> = emptyList()
        var lastCode = ""
        var lastMacsCount = 0

        composeRule.setContent {
            KizilkanTheme(themeId = "netflix", isTvMode = false) {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    BulkMagScanForm(
                        state = MagBulkUiState(),
                        firebaseDirectory = panels,
                        workingProxyCount = 0,
                        isImporting = false,
                        onLoadFirebaseDirectory = {},
                        onStartScan = { portals, macs, _, _, _, _, _, _, _, _, code ->
                            lastPortals = portals
                            lastMacsCount = macs.size
                            lastCode = code
                        },
                        onTogglePause = {},
                        onStop = {},
                        onToggleCandidate = {},
                        onProceedSelectedCandidates = {},
                        onRetryUncertain = {},
                        onToggleResultSelection = {},
                        onSelectAllAddable = {},
                        onImportSelected = {},
                        onShowMessage = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // All 4 server selection chips must be present
        composeRule.onNodeWithTag("bulk_mag_source_code").assertIsDisplayed()
        composeRule.onNodeWithTag("bulk_mag_source_directory").assertIsDisplayed()
        composeRule.onNodeWithTag("bulk_mag_source_unknown").assertIsDisplayed()
        composeRule.onNodeWithTag("bulk_mag_source_manual").assertIsDisplayed()

        // Enter MAC list
        composeRule.onNodeWithTag("bulk_mag_macs_input").performScrollTo().performTextInput("00:1A:79:AA:BB:CC")
        composeRule.waitForIdle()

        // 1. CODE mode
        composeRule.onNodeWithTag("bulk_mag_source_code").performScrollTo().performClick()
        composeRule.onNodeWithTag("bulk_mag_code_input").performScrollTo().performTextInput("9002")
        composeRule.onNodeWithTag("start_bulk_mag_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(1, lastMacsCount)
        assertEquals("9002", lastCode)
        assertEquals(listOf("http://ege1.example.com:8080"), lastPortals)

        // 2. UNKNOWN ("Paneli Bilmiyorum") mode with full panel list + Select All
        composeRule.onNodeWithTag("bulk_mag_source_unknown").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("firebase_select_all_panels_btn").performScrollTo().performClick()
        composeRule.onNodeWithTag("start_bulk_mag_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals("", lastCode)
        assertEquals(4, lastPortals.size)

        // 3. MANUAL DNS:Port mode
        composeRule.onNodeWithTag("bulk_mag_source_manual").performScrollTo().performClick()
        composeRule.onNodeWithTag("bulk_mag_portals_input")
            .performScrollTo()
            .performTextInput("http://magportal.example.com:8080/c")
        composeRule.onNodeWithTag("start_bulk_mag_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals("", lastCode)
        assertEquals(listOf("http://magportal.example.com:8080/c"), lastPortals)
    }

    @Test
    fun bulkScanEngine_expandXtreamJobs_doesNotTruncateSelectedHostsOrDirectoryPanels() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val engine = BulkScanEngine(
                context = context,
                scanSessionDao = db.scanSessionDao(),
                proxyPoolManager = ProxyPoolManager(db.proxyDao())
            )
            // Build 40 panels x 2 DNS = 80 unique hosts (well above old 12/25 caps)
            val bigDirectory = (1..40).map { i ->
                DirectoryPanel(
                    panelName = "Panel_$i",
                    displayName = "Panel $i HD",
                    directoryKey = "panel_$i",
                    code = "%04d".format(i),
                    codes = listOf("%04d".format(i)),
                    hosts = listOf("http://p${i}a.example.com:8080", "http://p${i}b.example.com:8080")
                )
            }
            val candidate = XtreamBulkCandidate(
                id = "c1",
                displayName = "testuser",
                host = "",
                username = "testuser",
                password = "secret"
            )

            // Selected all 80 hosts (e.g., via Select All) -> must produce ALL 80 jobs (not truncated to 12!)
            val all80Hosts = bigDirectory.flatMap { it.hosts }
            val expandedSelected = engine.expandXtreamJobsWithFirebase(
                candidates = listOf(candidate),
                directory = bigDirectory,
                selectedDirectoryHosts = all80Hosts
            )
            assertEquals("All 80 selected DNS hosts must be expanded without truncation", 80, expandedSelected.size)
            assertEquals("Panel 1 HD", expandedSelected.first().panelCodeOrName)

            // Unknown mode with empty selected hosts -> must expand ALL 80 directory hosts (not truncated to 25!)
            val expandedAll = engine.expandXtreamJobsWithFirebase(
                candidates = listOf(candidate),
                directory = bigDirectory,
                selectedDirectoryHosts = emptyList()
            )
            assertEquals("All 80 directory DNS hosts must be expanded without truncation", 80, expandedAll.size)

            // Pure resolver check for DirectoryScope + Manual DNS:port
            val manualRes = BulkServerTargetResolver.resolveTargets(
                mode = BulkServerSourceMode.MANUAL,
                serverCode = "",
                manualHostsText = "panel.one.tv:8080\nhttps://panel.two.tv:8443",
                directory = bigDirectory,
                scope = DirectoryScope.ALL,
                selectedPanels = emptyList(),
                selectedHostsOverride = null
            )
            assertEquals(listOf("http://panel.one.tv:8080", "https://panel.two.tv:8443"), manualRes.hosts)
        } finally {
            db.close()
        }
    }
}
