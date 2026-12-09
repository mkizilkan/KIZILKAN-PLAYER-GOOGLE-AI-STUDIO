package com.example

import android.app.Application
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.PlaylistEntity
import com.example.data.db.ProfileEntity
import com.example.data.iptv.AccountMergeManager
import com.example.data.iptv.DirectorySource
import com.example.data.iptv.PanelOrigin
import com.example.data.iptv.ServerCodeBinding
import com.example.data.prefs.ParentalPolicy
import com.example.data.security.ProfileSecurityManager
import com.example.ui.screens.HiddenManagerScreen
import com.example.ui.screens.ProfileSelectScreen
import com.example.ui.theme.KizilkanTheme
import com.example.ui.viewmodel.LocalMediaEntry
import com.example.ui.viewmodel.MainViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UltimateSecurityAndMergeTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun h1_mergeServerCodeSources_preservesBindingFieldsAndLegacyArrays() {
        val bindingA = ServerCodeBinding(
            code = "TR99",
            panelName = "AnadoluPanel",
            preferredServer = "http://dns1.example.com:8080",
            sources = listOf(
                PanelOrigin(DirectorySource.SPLAYER, "https://rtdb1.example.com", "AnadoluPanel", "TR99", listOf("http://dns1.example.com:8080"))
            ),
            userAgent = "KizilkanUA/1.0"
        )
        val bindingB = ServerCodeBinding(
            code = "",
            panelName = "AnadoluPanel",
            preferredServer = "http://dns2.example.com:8080",
            sources = listOf(
                PanelOrigin(DirectorySource.MASTERIPTV, "https://rtdb2.example.com", "AnadoluPanel", null, listOf("http://dns2.example.com:8080"))
            )
        )

        val plWithA = PlaylistEntity(id = "p1", name = "P1", source = "xtream", url = "http://dns1.example.com:8080", serverCodeSourcesJson = bindingA.toJson())
        val plBlank = PlaylistEntity(id = "p2", name = "P2", source = "xtream", url = "http://dns2.example.com:8080", serverCodeSourcesJson = "")
        val plWithB = PlaylistEntity(id = "p3", name = "P3", source = "xtream", url = "http://dns2.example.com:8080", serverCodeSourcesJson = bindingB.toJson())
        val plLegacyArray = PlaylistEntity(
            id = "p4",
            name = "P4",
            source = "xtream",
            url = "http://dns3.example.com:8080",
            serverCodeSourcesJson = """["https://legacy-rtdb.example.com"]"""
        )

        // Scenario 1: Primary has binding, duplicate is blank -> preserved
        val s1 = ServerCodeBinding.fromJson(AccountMergeManager.mergeServerCodeSources(plWithA, listOf(plBlank)))
        assertNotNull(s1)
        assertEquals("TR99", s1!!.code)
        assertEquals("http://dns1.example.com:8080", s1.preferredServer)

        // Scenario 2: Both have structured bindings -> sources merged, non-blank code preserved
        val s2 = ServerCodeBinding.fromJson(AccountMergeManager.mergeServerCodeSources(plWithB, listOf(plWithA)))
        assertNotNull(s2)
        assertEquals("TR99", s2!!.code)
        assertTrue(s2.sources.size >= 2)

        // Scenario 3: Legacy string array fallback merged cleanly with structured binding
        val s3 = ServerCodeBinding.fromJson(AccountMergeManager.mergeServerCodeSources(plWithA, listOf(plLegacyArray)))
        assertNotNull(s3)
        assertEquals("TR99", s3!!.code)
        assertTrue(s3.sources.any { it.baseUrl.contains("legacy-rtdb.example.com") })

        // Scenario 4: Both blank -> empty string
        assertEquals("", AccountMergeManager.mergeServerCodeSources(plBlank, listOf(plBlank.copy(id = "p5"))))
    }

    @Test
    fun h6_xtreamIdentityKey_isCaseSensitiveOnUsername() {
        val plUpper = PlaylistEntity(
            id = "u1",
            name = "Upper",
            source = "xtream",
            url = "http://host1.example.com:8080",
            username = "AliVeli",
            password = "secret",
            expDate = "1800000000",
            createdAtRaw = "1700000000"
        )
        val plLower = plUpper.copy(id = "u2", url = "http://host2.example.com:8080", username = "aliveli")
        val plExactSameUserDiffDns = plUpper.copy(id = "u3", url = "http://host3.example.com:8080")

        val keyUpper = AccountMergeManager.computeIdentityKey(plUpper)
        val keyLower = AccountMergeManager.computeIdentityKey(plLower)
        val keySame = AccountMergeManager.computeIdentityKey(plExactSameUserDiffDns)

        assertNotNull(keyUpper)
        assertNotEquals("Different username casing must NOT collapse into same account", keyUpper, keyLower)
        assertEquals("Same exact username + password + dates across backup DNS MUST match", keyUpper, keySame)
    }

    @Test
    fun h7_localMediaCodec_roundTripAndMalformedJsonSafe() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = MainViewModel(app)
        val entries = (1..5).map { idx ->
            LocalMediaEntry(
                uri = Uri.parse("content://com.example.provider/video_$idx.mp4"),
                name = "Video $idx.mp4",
                mimeType = "video/mp4"
            )
        }
        val encoded = vm.encodeLocalMediaEntries(entries)
        val decoded = vm.decodeLocalMediaEntries(encoded)
        assertEquals(5, decoded.size)
        assertEquals("Video 1.mp4", decoded.first().name)
        assertEquals(emptyList<LocalMediaEntry>(), vm.decodeLocalMediaEntries("{corrupt-json"))
        assertEquals(emptyList<LocalMediaEntry>(), vm.decodeLocalMediaEntries(""))
    }

    @Test
    fun s3_startupProfileGate_requiresPinEvenOnActiveLockedProfile() {
        val pinRec = ProfileSecurityManager.createPinSetup("2580")
        val lockedActive = ProfileEntity(
            id = "default",
            name = "Baba",
            isChild = false,
            pinHash = pinRec.pinHash,
            recoveryCodeHash = pinRec.recoveryCodeHash
        )
        var selectedId: String? = null

        composeRule.setContent {
            KizilkanTheme {
                ProfileSelectScreen(
                    profiles = listOf(lockedActive),
                    activeProfileId = "default",
                    isStartupGate = true,
                    onClose = {},
                    onSelectProfile = { selectedId = it },
                    onCreateProfile = { _, _, _ -> },
                    onVerifyProfilePin = { prof, input ->
                        ProfileSecurityManager.verifyProfilePin(input, prof.pinHash)
                    },
                    onDeleteProfile = {}
                )
            }
        }

        // Tapping the ALREADY-ACTIVE locked profile in Startup Gate mode must NOT bypass PIN
        composeRule.onNodeWithTag("profile_card_default").performClick()
        composeRule.waitForIdle()
        assertEquals("Active locked profile in startup gate must not bypass PIN", null, selectedId)
    }

    @Test
    fun a4_1_hiddenManagerScreen_rejectsWrongPinAndUnlocksOnCorrectPin() {
        composeRule.setContent {
            KizilkanTheme {
                HiddenManagerScreen(
                    overrides = emptyList(),
                    categories = listOf("Ulusal", "Spor"),
                    requirePin = true,
                    onVerifyPin = { it == "4321" },
                    onClose = {},
                    onToggleCategoryHidden = { _, _ -> },
                    onRenameTarget = { _, _ -> },
                    onDeleteOverride = {}
                )
            }
        }

        // Wrong PIN shows error and keeps content locked
        composeRule.onNodeWithTag("hidden_pin_input").performTextInput("9999")
        composeRule.onNodeWithTag("hidden_pin_submit_btn").performClick()
        composeRule.onNodeWithTag("hidden_pin_error").assertIsDisplayed()

        // Clear and enter correct PIN in the same composition to unlock management list
        composeRule.onNodeWithTag("hidden_pin_input").performTextClearance()
        composeRule.onNodeWithTag("hidden_pin_input").performTextInput("4321")
        composeRule.onNodeWithTag("hidden_pin_submit_btn").performClick()
        composeRule.onNodeWithTag("hidden_mgr_content").assertIsDisplayed()
    }

    @Test
    fun a4_2_and_4b_parentalPolicy_standaloneAdultToggleAndSessionUnlock() {
        // Standalone +18 toggle works even with parentalEnabled = false
        assertTrue(
            ParentalPolicy.isCategoryBlocked(
                categoryName = "XXX +18 Yetişkin",
                parentalEnabled = false,
                blockedKeywordsRaw = "",
                lockedCategories = emptySet(),
                hideAdultEnabled = true
            )
        )
        assertFalse(
            ParentalPolicy.isCategoryBlocked(
                categoryName = "Ulusal Kanallar",
                parentalEnabled = false,
                blockedKeywordsRaw = "",
                lockedCategories = emptySet(),
                hideAdultEnabled = true
            )
        )

        // Explicitly locked category blocks when parental control is enabled until unlocked in session
        assertTrue(
            ParentalPolicy.isCategoryBlocked(
                categoryName = "Sinema VIP",
                parentalEnabled = true,
                blockedKeywordsRaw = "",
                lockedCategories = setOf("Sinema VIP"),
                sessionUnlockedCategories = emptySet()
            )
        )
        assertFalse(
            ParentalPolicy.isCategoryBlocked(
                categoryName = "Sinema VIP",
                parentalEnabled = true,
                blockedKeywordsRaw = "",
                lockedCategories = setOf("Sinema VIP"),
                sessionUnlockedCategories = setOf("sinema vip")
            )
        )
    }
}
