package com.example

import com.example.data.db.PlaylistEntity
import com.example.data.iptv.AccountMergeManager
import com.example.data.iptv.DirectorySource
import com.example.data.iptv.PanelOrigin
import com.example.data.iptv.ServerCodeBinding
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies H1 (multi-panel serverCodeSourcesJson merge on duplicate account combine)
 * and H6 (case-sensitive Xtream username identity).
 */
class AccountMergeServerCodeTest {

    @Test
    fun mergeServerCodeBindings_unionsOriginsDeduplicatesAndPreservesUserAgent() {
        val originA = PanelOrigin(
            source = DirectorySource.SPLAYER,
            baseUrl = "https://splayer.example.com",
            panelName = "PanelAlpha",
            realCode = "1001",
            hosts = listOf("http://a1.panel.com:8080"),
            userAgent = "CustomPanelUA/1.0"
        )
        val originADup = PanelOrigin(
            source = DirectorySource.SPLAYER,
            baseUrl = "https://splayer.example.com/",
            panelName = "panelalpha",
            realCode = "1001",
            hosts = listOf("http://a2.panel.com:8080"),
            userAgent = ""
        )
        val originB = PanelOrigin(
            source = DirectorySource.MASTERIPTV,
            baseUrl = "https://masteriptv.example.com",
            panelName = "PanelBeta",
            realCode = null,
            hosts = listOf("http://b1.panel.com:8080"),
            userAgent = ""
        )

        val b1 = ServerCodeBinding(
            code = "1001",
            panelName = "PanelAlpha",
            codeSource = "https://splayer.example.com",
            sources = listOf(originA),
            validatedHosts = listOf("http://a1.panel.com:8080"),
            selectedHosts = listOf("http://a1.panel.com:8080"),
            autoResolve = false,
            allowDirectoryAlternatives = false,
            userAgent = "CustomPanelUA/1.0"
        )
        val b2 = ServerCodeBinding(
            code = "1002",
            panelName = "PanelBeta",
            codeSource = "https://masteriptv.example.com",
            sources = listOf(originADup, originB),
            validatedHosts = listOf("http://a1.panel.com:8080", "http://b1.panel.com:8080"),
            selectedHosts = listOf("http://b1.panel.com:8080"),
            autoResolve = true,
            allowDirectoryAlternatives = true
        )

        val primary = PlaylistEntity(
            id = "p1",
            name = "Primary",
            source = "xtream",
            username = "Ali123",
            password = "pw",
            expDate = "1800000000",
            serverCodeSourcesJson = b1.toJson()
        )
        val dup = PlaylistEntity(
            id = "p2",
            name = "Duplicate",
            source = "xtream",
            username = "Ali123",
            password = "pw",
            expDate = "1800000000",
            serverCodeSourcesJson = b2.toJson()
        )

        val merged = AccountMergeManager.mergeServerCodeBindings(primary, listOf(dup))
        assertNotNull(merged)
        assertEquals(2, merged!!.sources.size)
        assertEquals(listOf("http://a1.panel.com:8080", "http://a2.panel.com:8080"), merged.sources[0].hosts)
        assertEquals("CustomPanelUA/1.0", merged.sources[0].userAgent)
        assertEquals("PanelBeta", merged.sources[1].panelName)
        assertEquals(listOf("http://a1.panel.com:8080", "http://b1.panel.com:8080"), merged.validatedHosts)
        assertEquals(listOf("http://a1.panel.com:8080", "http://b1.panel.com:8080"), merged.selectedHosts)
        assertTrue(merged.autoResolve)
        assertTrue(merged.allowDirectoryAlternatives)
        assertEquals("CustomPanelUA/1.0", merged.userAgent)
    }

    @Test
    fun mergeServerCodeBindings_derivesLegacyOriginWhenSourcesEmpty() {
        val legacy = ServerCodeBinding(
            code = "4242",
            panelName = "LegacyPanel",
            codeSource = "https://splayer.example.com",
            sources = emptyList()
        )
        val p1 = PlaylistEntity(id = "1", name = "P1", source = "xtream", serverCodeSourcesJson = "[]")
        val p2 = PlaylistEntity(id = "2", name = "P2", source = "xtream", serverCodeSourcesJson = legacy.toJson())

        val merged = AccountMergeManager.mergeServerCodeBindings(p1, listOf(p2))
        assertNotNull(merged)
        assertEquals(1, merged!!.sources.size)
        assertEquals("LegacyPanel", merged.sources.first().panelName)
        assertEquals("4242", merged.sources.first().realCode)
    }

    @Test
    fun mergeServerCodeBindings_returnsNullWhenNoMemberHasBinding() {
        val p1 = PlaylistEntity(id = "1", name = "P1", source = "xtream", serverCodeSourcesJson = "[]")
        val p2 = PlaylistEntity(id = "2", name = "P2", source = "xtream", serverCodeSourcesJson = "")
        assertNull(AccountMergeManager.mergeServerCodeBindings(p1, listOf(p2)))
    }

    @Test
    fun xtreamUsernameMatching_isCaseSensitive_whileMacIsCaseInsensitive() {
        val upper = PlaylistEntity(
            id = "u1",
            name = "Upper",
            source = "xtream",
            url = "http://dns1.com:8080",
            username = "Ali123",
            password = "secret",
            expDate = "1800000000"
        )
        val lower = PlaylistEntity(
            id = "u2",
            name = "Lower",
            source = "xtream",
            url = "http://dns2.com:8080",
            username = "ali123",
            password = "secret",
            expDate = "1800000000"
        )
        val sameExact = PlaylistEntity(
            id = "u3",
            name = "SameExact",
            source = "xtream",
            url = "http://dns3.com:8080",
            username = "Ali123",
            password = "secret",
            expDate = "1800000000"
        )

        // H6: Ali123 != ali123
        assertNull(
            AccountMergeManager.findDuplicateCandidateForAdd(
                existingPlaylists = listOf(upper),
                source = "xtream",
                username = "ali123",
                password = "secret"
            )
        )
        assertEquals(
            "u1",
            AccountMergeManager.findDuplicateCandidateForAdd(
                existingPlaylists = listOf(upper, lower),
                source = "xtream",
                username = "Ali123",
                password = "secret"
            )?.id
        )

        // MAG MAC remains case-insensitive
        val mag = PlaylistEntity(
            id = "m1",
            name = "MagBox",
            source = "stalker",
            stalkerPortal = "http://portal1.com/c",
            stalkerMac = "00:1A:79:AA:BB:CC"
        )
        assertEquals(
            "m1",
            AccountMergeManager.findDuplicateCandidateForAdd(
                existingPlaylists = listOf(mag),
                source = "stalker",
                mac = "00:1a:79:aa:bb:cc"
            )?.id
        )
        // Verify exact match also exists in list check
        assertEquals("Ali123", sameExact.username)
    }
}
