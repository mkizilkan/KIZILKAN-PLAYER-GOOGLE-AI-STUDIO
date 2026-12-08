package com.example

import com.example.data.iptv.FirebaseDnsDirectory
import com.example.data.iptv.ServerCodeBinding
import com.example.data.iptv.StalkerClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies newly audited Firebase RTDB, DNS canonicalization, self-heal ordering,
 * and Stalker/MAG profile validation fixes.
 */
class FirebaseDnsAndMagValidationTest {

    @Test
    fun stalkerIsProfileBlocked_treatsNumericZeroAsActive_andOneOrBlockedAsBlocked() {
        // ELITE v18.7.7 proven rule: numeric status=0 in Stalker means ACTIVE!
        assertFalse(StalkerClient.isProfileBlocked(mapOf("status" to 0, "blocked" to 0)))
        assertFalse(StalkerClient.isProfileBlocked(mapOf("status" to "0", "blocked" to "0")))
        assertFalse(StalkerClient.isProfileBlocked(mapOf("status" to "active")))

        assertTrue(StalkerClient.isProfileBlocked(mapOf("status" to 0, "blocked" to 1)))
        assertTrue(StalkerClient.isProfileBlocked(mapOf("status" to 1)))
        assertTrue(StalkerClient.isProfileBlocked(mapOf("status" to "blocked")))
        assertTrue(StalkerClient.isProfileBlocked(mapOf("status" to "expired")))
        assertTrue(StalkerClient.isProfileBlocked(mapOf("blocked" to true)))
    }

    @Test
    fun stalkerExtractExpiryDate_prefersBillingAndEndDate_andIgnoresRealPhoneNumbers() {
        // Real phone number in phone field must NOT be shown as expiry date
        val realPhoneAcc = mapOf("phone" to "+905551234567")
        val profWithBilling = mapOf("expire_billing_date" to "2026-12-31 00:00:00")
        assertEquals(
            "2026-12-31 00:00:00",
            StalkerClient.extractExpiryDate(realPhoneAcc, profWithBilling)
        )

        // When only a real phone number exists, return empty instead of bogus expiry
        assertEquals("", StalkerClient.extractExpiryDate(mapOf("phone" to "+905321112233"), null))

        // When phone actually holds a Stalker date string (classic Ministra quirk), extract it
        assertEquals(
            "December 31, 2026, 11:59 pm",
            StalkerClient.extractExpiryDate(mapOf("phone" to "December 31, 2026, 11:59 pm"), null)
        )

        // Priority: account_info.end_date over phone
        assertEquals(
            "2027-03-15",
            StalkerClient.extractExpiryDate(
                mapOf("end_date" to "2027-03-15", "phone" to "2025-01-01"),
                null
            )
        )
    }

    @Test
    fun canonicalPanelHost_rescuesWhitespaceFullLinksAndNullSubstringDomains() {
        // Whitespace padded host rescued
        assertEquals(
            "http://my.panel.tv:8080",
            FirebaseDnsDirectory.canonicalPanelHost("  http:// my.panel.tv:8080  ")
        )
        // Full link with query string rescued to base host
        assertEquals(
            "http://stream.host.net:8080",
            FirebaseDnsDirectory.canonicalPanelHost("http://stream.host.net:8080/get.php?username=a&password=b")
        )
        assertEquals(
            "https://api.host.net",
            FirebaseDnsDirectory.canonicalPanelHost("https://api.host.net/player_api.php?username=u")
        )
        // Domain containing "null" as substring MUST NOT be falsely dropped
        assertEquals(
            "http://annullment.tv:8080",
            FirebaseDnsDirectory.canonicalPanelHost("http://annullment.tv:8080")
        )
        // True sentinel values MUST still be rejected
        assertNull(FirebaseDnsDirectory.canonicalPanelHost("null"))
        assertNull(FirebaseDnsDirectory.canonicalPanelHost("http://null.example.com"))
        assertNull(FirebaseDnsDirectory.canonicalPanelHost("removed"))
    }

    @Test
    fun rtdbDirectoryParser_readsCustomUserAgentIsClosedLogoAndAnnouncement() {
        val codesJson = """{"0100":"TestPanel"}"""
        val serversJson = """
            {
              "TestPanel": {
                "Hosts": {"0": "http://h1.test.tv:8080", "1": "http://h2.test.tv:8080"},
                "user_agent": "SmarthersPro/4.0",
                "isClosed": false,
                "logo": "https://cdn.test.tv/logo.png",
                "announcement": "Bakım yok"
              },
              "ClosedPanel": {
                "Hosts": ["http://dead.test.tv"],
                "isClosed": true
              }
            }
        """.trimIndent()

        val parsed = FirebaseDnsDirectory.parseRtdbDirectoryJson(
            baseUrl = "https://splayer.example.com",
            codesJson = codesJson,
            serversJson = serversJson
        )
        val openPanel = parsed.firstOrNull { it.panelName == "TestPanel" }
        val closedPanel = parsed.firstOrNull { it.panelName == "ClosedPanel" }

        assertNotNull(openPanel)
        assertEquals("0100", openPanel!!.code)
        assertEquals("SmarthersPro/4.0", openPanel.userAgent)
        assertFalse(openPanel.isClosed)
        assertEquals("https://cdn.test.tv/logo.png", openPanel.logoUrl)
        assertEquals("Bakım yok", openPanel.announcement)
        assertEquals(2, openPanel.hosts.size)

        assertNotNull(closedPanel)
        assertTrue(closedPanel!!.isClosed)
    }

    @Test
    fun orderDnsSelfHealCandidates_demotesFailedCurrentHost() {
        val binding = ServerCodeBinding(
            code = "0100",
            panelName = "TestPanel",
            preferredServer = "http://dead.test.tv:8080",
            validatedHosts = listOf("http://dead.test.tv:8080", "http://old.test.tv:8080")
        )
        val ordered = FirebaseDnsDirectory.orderDnsSelfHealCandidates(
            binding = binding,
            freshDirectoryHosts = listOf(
                "http://dead.test.tv:8080",
                "http://fresh1.test.tv:8080",
                "http://fresh2.test.tv:8080"
            ),
            excludeDeadHost = "http://dead.test.tv:8080"
        )
        assertEquals("http://fresh1.test.tv:8080", ordered.first())
        assertEquals("http://dead.test.tv:8080", ordered.last())
    }
}
