package com.example

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.example.data.db.PlaylistEntity
import com.example.data.iptv.DirectoryPanel
import com.example.data.iptv.FirebaseDnsDirectory
import com.example.ui.screens.PlaylistSelectScreen
import com.example.ui.theme.KizilkanTheme
import com.example.ui.tv.tvFocusSurface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FirebaseF1F4UiGuardsTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun f1_sanitizersRejectUnsafeSchemesAndOrderIndependentMergePreservesFields() {
        // Unsafe URL schemes must be rejected
        assertEquals("", FirebaseDnsDirectory.sanitizeHttpUrl("javascript:alert(1)"))
        assertEquals("", FirebaseDnsDirectory.sanitizeHttpUrl("file:///etc/passwd"))
        assertEquals("", FirebaseDnsDirectory.sanitizeHttpUrl("content://media/external/1"))
        assertEquals("https://cdn.example.com/logo.png", FirebaseDnsDirectory.sanitizeHttpUrl("https://cdn.example.com/logo.png"))

        assertEquals("", FirebaseDnsDirectory.sanitizeWebOrTgUrl("javascript:void(0)"))
        assertEquals("tg://resolve?domain=kizilkan", FirebaseDnsDirectory.sanitizeWebOrTgUrl("tg://resolve?domain=kizilkan"))

        // Hex color validation
        assertEquals("", FirebaseDnsDirectory.sanitizeHexColor("red"))
        assertEquals("", FirebaseDnsDirectory.sanitizeHexColor("#12345"))
        assertEquals("#E30A17", FirebaseDnsDirectory.sanitizeHexColor("#e30a17"))

        // Order-independent merge preserves non-empty themeColor, logoUrl, links
        val a = DirectoryPanel(
            panelName = "MegaPanel",
            directoryKey = "megapanel",
            hosts = listOf("http://a.example.com:8080"),
            logoUrl = "",
            themeColor = "",
            links = emptyMap()
        )
        val b = DirectoryPanel(
            panelName = "MegaPanel",
            directoryKey = "megapanel",
            hosts = listOf("http://b.example.com:8080"),
            logoUrl = "https://cdn.example.com/mega.png",
            themeColor = "#10B981",
            links = mapOf("telegram" to "https://t.me/megapanel")
        )

        val mergedAB = FirebaseDnsDirectory.mergeDirectory(listOf(a, b)).single()
        val mergedBA = FirebaseDnsDirectory.mergeDirectory(listOf(b, a)).single()
        assertEquals("https://cdn.example.com/mega.png", mergedAB.logoUrl)
        assertEquals("https://cdn.example.com/mega.png", mergedBA.logoUrl)
        assertEquals("#10B981", mergedAB.themeColor)
        assertEquals("#10B981", mergedBA.themeColor)
        assertEquals(mergedAB.hosts.toSet(), mergedBA.hosts.toSet())
    }

    @Test
    fun f4_findHostsByNormalizedName_matchesNormalizedPanelOnly() {
        val serversJson = """
            {
              "İSTANBUL TV": {
                "Hosts": ["http://istanbul1.example.com:8080", "http://istanbul2.example.com:8080"],
                "UserAgent": "IstanbulUA/2.0"
              },
              "BaskaPanel": {
                "Hosts": ["http://baska.example.com:8080"]
              }
            }
        """.trimIndent()

        val (hosts, ua) = FirebaseDnsDirectory.findHostsByNormalizedName(serversJson, "istanbul tv")
        assertEquals("IstanbulUA/2.0", ua)
        assertEquals(2, hosts.size)
        assertTrue(hosts.none { it.contains("baska.example.com") })

        val (noneHosts, noneUa) = FirebaseDnsDirectory.findHostsByNormalizedName(serversJson, "OlmayanPanel")
        assertTrue(noneHosts.isEmpty())
        assertEquals("", noneUa)
    }

    @Test
    @Config(sdk = [36], qualifiers = "w320dp-h800dp")
    fun y2_playlistSelectScreen_deleteRequiresConfirmationAndTouchTargetsAtLeast48dp() {
        val sample = PlaylistEntity(
            id = "pl_1",
            name = "Test IPTV",
            source = "xtream",
            url = "http://panel.example.com:8080",
            liveCount = 120,
            vodCount = 50,
            seriesCount = 20
        )
        var deletedId: String? = null

        composeRule.setContent {
            KizilkanTheme {
                PlaylistSelectScreen(
                    playlists = listOf(sample),
                    activePlaylistId = "pl_1",
                    onClose = {},
                    onSelect = {},
                    onEdit = {},
                    onRefresh = {},
                    onDelete = { deletedId = it },
                    onAddNew = {},
                    onRunHealthCheck = {}
                )
            }
        }

        // Verify primary buttons meet >= 48dp touch target on narrow 320dp screen
        composeRule.onNodeWithTag("select_pl_pl_1").assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("info_pl_pl_1").assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("delete_pl_pl_1").assertHeightIsAtLeast(48.dp)

        // Single tap on delete MUST open confirmation dialog and NOT delete immediately
        composeRule.onNodeWithTag("delete_pl_pl_1").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("confirm_delete_playlist_dialog").assertIsDisplayed()
        assertEquals(null, deletedId)

        // Confirming in dialog executes delete
        composeRule.onNodeWithTag("confirm_delete_playlist_btn").performClick()
        composeRule.waitForIdle()
        assertEquals("pl_1", deletedId)
    }

    @Test
    fun t7_tvFocusSurface_exposesSingleFocusTarget() {
        composeRule.setContent {
            KizilkanTheme {
                Box(
                    modifier = Modifier
                        .size(80.dp)
                        .tvFocusSurface(onClick = {})
                        .testTag("single_focus_box")
                )
            }
        }
        val node = composeRule.onNodeWithTag("single_focus_box").fetchSemanticsNode()
        assertTrue(node.config.contains(SemanticsProperties.Focused))
        assertEquals("tvFocusSurface must not create nested duplicate focus children", 0, node.children.size)
    }
}
