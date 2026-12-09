package com.example

import com.example.data.iptv.DirectoryScope
import com.example.data.iptv.FirebaseDnsDirectory
import com.example.data.iptv.PlaylistExpiry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FirebaseDirectoryExtendedTest {

    @Test
    fun `parseRtdbDirectoryDetailed extracts nested Information fields, expire, player, links and case-insensitive codes`() {
        val serversJson = """
            {
              "AlphaPanel": {
                "Name": "Alpha Display",
                "Hosts": ["http://alpha1.example.com:8080", "http://alpha2.example.com:8080"],
                "expire": "29/4/2027",
                "DefaultAndroidPlayer": "ExoPlayer",
                "allowDownload": true,
                "isZeroWeb": true,
                "hosts_limit": 5,
                "Links": { "Telegram": "https://t.me/alpha_support" },
                "Offers": [{ "title": "Promo" }],
                "notifications": [{ "msg": "Hello" }],
                "Information": {
                  "user_agent": "AlphaCustomUA/2.0",
                  "isClosed": false,
                  "can_select_dns": true,
                  "Download": "https://alpha.example.com/app.apk",
                  "message": "Hoş geldiniz"
                }
              },
              "ClosedExpiredPanel": {
                "Hosts": "http://closed.example.com:8080",
                "expire": "15/01/2020",
                "Information": {
                  "isClosed": true
                }
              },
              "UnlimitedTypoPanel": {
                "Hosts": ["http://unlim.example.com:8080"],
                "expire": "ulimited"
              },
              "NoHostsRecord": {
                "Name": "Empty"
              }
            }
        """.trimIndent()
        val codesJson = """{ "1001": "alphapanel" }"""

        val parsed = FirebaseDnsDirectory.parseRtdbDirectoryDetailed(
            baseUrl = FirebaseDnsDirectory.DEFAULT_CODE_SOURCE,
            codesJson = codesJson,
            serversJson = serversJson
        )

        assertEquals(4, parsed.rawCount)
        assertEquals(1, parsed.skippedNoHostsCount)
        assertEquals(3, parsed.panels.size)

        val alpha = parsed.panels.first { it.panelName == "AlphaPanel" }
        assertEquals("Alpha Display", alpha.displayName)
        assertEquals("AlphaCustomUA/2.0", alpha.userAgent)
        assertFalse(alpha.isClosed)
        assertFalse(alpha.isExpired)
        assertEquals("ExoPlayer", alpha.defaultAndroidPlayer)
        assertTrue(alpha.allowDownload)
        assertEquals(true, alpha.canSelectDns)
        assertEquals("https://alpha.example.com/app.apk", alpha.downloadUrl)
        assertEquals("Hoş geldiniz", alpha.announcement)
        assertEquals(mapOf("Telegram" to "https://t.me/alpha_support"), alpha.links)
        assertEquals(1, alpha.offersCount)
        assertEquals(1, alpha.notificationsCount)
        assertEquals(5, alpha.hostsLimit)
        assertEquals("1001", alpha.code)
        assertTrue(alpha.codes.contains("1001"))

        val closed = parsed.panels.first { it.panelName == "ClosedExpiredPanel" }
        assertTrue(closed.isClosed)
        assertTrue(closed.isExpired)
        assertEquals(1, closed.hosts.size)

        val unlim = parsed.panels.first { it.panelName == "UnlimitedTypoPanel" }
        assertTrue(unlim.isUnlimitedExpire)
        assertFalse(unlim.isExpired)
    }

    @Test
    fun `filterDirectory supports CODED scope, hideExpired, and onlyWithUserAgent`() {
        val serversJson = """
            {
              "ActiveCoded": {
                "Hosts": ["http://a.example.com:8080"],
                "expire": "31/12/2030",
                "Information": { "user_agent": "CustomUA" }
              },
              "ExpiredPanel": {
                "Hosts": ["http://b.example.com:8080"],
                "expire": "01/01/2021"
              }
            }
        """.trimIndent()
        val parsed = FirebaseDnsDirectory.parseRtdbDirectoryDetailed(
            baseUrl = FirebaseDnsDirectory.DEFAULT_CODE_SOURCE,
            codesJson = """{ "777": "ActiveCoded" }""",
            serversJson = serversJson
        )
        val merged = FirebaseDnsDirectory.mergeDirectory(parsed.panels)

        val codedOnly = FirebaseDnsDirectory.filterDirectory(merged, DirectoryScope.CODED, "")
        assertEquals(1, codedOnly.size)
        assertEquals("ActiveCoded", codedOnly.first().panelName)

        val activeOnly = FirebaseDnsDirectory.filterDirectory(merged, DirectoryScope.ALL, "", hideExpired = true)
        assertEquals(1, activeOnly.size)
        assertEquals("ActiveCoded", activeOnly.first().panelName)

        val uaOnly = FirebaseDnsDirectory.filterDirectory(merged, DirectoryScope.ALL, "", onlyWithUserAgent = true)
        assertEquals(1, uaOnly.size)
        assertEquals("CustomUA", uaOnly.first().userAgent)
    }

    @Test
    fun `PlaylistExpiry parses slash dates and ulimited typo accurately`() {
        assertTrue(PlaylistExpiry.isUnlimited("ulimited"))
        assertTrue(PlaylistExpiry.isUnlimited("unlimited"))
        assertNotNull(PlaylistExpiry.parseMs("29/4/2027"))
        assertNotNull(PlaylistExpiry.parseMs("2027/04/29"))
        assertNotNull(PlaylistExpiry.parseMs("29.04.2027"))
    }

    @Test
    fun `code-keyed partner RTDB catalog parses Name as panelName and key as server code and merges with splayer`() {
        val splayerServers = """
            {
              "Bell Tv": {
                "Hosts": { "0": "http://splayer-bell.example.com:8080" }
              }
            }
        """.trimIndent()
        val faebaServers = """
            {
              "1": {
                "Name": "Bell Tv",
                "Hosts": { "0": "bellhulk.site:80", "1": "ali5g30.top:8080" }
              },
              "001": {
                "Name": "Plus 4K",
                "Hosts": { "0": "http://0106262.xyz:80" }
              }
            }
        """.trimIndent()

        val sp = FirebaseDnsDirectory.parseRtdbDirectoryDetailed(
            baseUrl = FirebaseDnsDirectory.DEFAULT_CODE_SOURCE,
            codesJson = """{"900":"Bell Tv"}""",
            serversJson = splayerServers
        )
        val pf = FirebaseDnsDirectory.parseRtdbDirectoryDetailed(
            baseUrl = FirebaseDnsDirectory.PLAYER_FAEBA_SOURCE,
            codesJson = "{}",
            serversJson = faebaServers
        )
        val merged = FirebaseDnsDirectory.mergeDirectory(sp.panels + pf.panels)
        val stats = FirebaseDnsDirectory.computeDirectoryStats(listOf(sp, pf), merged)

        assertEquals(2, merged.size)
        assertEquals(2, stats.activeSourceCount)
        assertEquals(1, stats.mergedOverlapCount)

        val bell = merged.first { it.panelName.equals("Bell Tv", ignoreCase = true) }
        assertTrue(bell.codes.contains("900"))
        assertTrue(bell.codes.contains("1"))
        assertEquals(3, bell.hosts.size)

        val plus4k = merged.first { it.panelName == "Plus 4K" }
        assertEquals("001", plus4k.code)
        assertEquals(listOf("http://0106262.xyz"), plus4k.hosts)
    }

    @Test
    fun `canonicalPanelHost rescues BiDi marks, IDN punycode, single-slash, and semicolon port while rejecting sentinels`() {
        // Invisible RTL mark \u200f stripped
        assertEquals(
            "http://j11.hv66532u.top",
            FirebaseDnsDirectory.canonicalPanelHost("\u200fhttp://j11.hv66532u.top:80")
        )
        // Single-slash scheme typo fixed
        assertEquals(
            "https://toolbag.kings.miami",
            FirebaseDnsDirectory.canonicalPanelHost("https:/toolbag.kings.miami:443")
        )
        // Semicolon port typo fixed
        assertEquals(
            "http://aro4us.com",
            FirebaseDnsDirectory.canonicalPanelHost("aro4us.com;80")
        )
        // Punycode and Unicode IDN rescued
        assertEquals(
            "http://000000000000.xn--lg3bu3ogrh.xn--t60b56a:81",
            FirebaseDnsDirectory.canonicalPanelHost("000000000000.xn--lg3bu3ogrh.xn--t60b56a:81")
        )
        assertEquals(
            "http://g4h45b2n.pulsex.xn--q9jyb4c",
            FirebaseDnsDirectory.canonicalPanelHost("g4h45b2n.pulsex.みんな")
        )
        // Sentinels rejected
        assertEquals(null, FirebaseDnsDirectory.canonicalPanelHost("sentinel"))
        assertEquals(null, FirebaseDnsDirectory.canonicalPanelHost("removed-sentinel.com"))
        assertEquals(null, FirebaseDnsDirectory.canonicalPanelHost("deleted"))
        assertEquals(null, FirebaseDnsDirectory.canonicalPanelHost("delete this after adding first dns"))
    }
}
