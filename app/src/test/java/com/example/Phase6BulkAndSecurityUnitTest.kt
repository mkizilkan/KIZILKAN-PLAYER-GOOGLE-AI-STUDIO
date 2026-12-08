package com.example

import com.example.data.iptv.MagAccountStatus
import com.example.data.iptv.MagBudgetProfile
import com.example.data.iptv.MagClientJsResolver
import com.example.data.iptv.MagDiscoveryScope
import com.example.data.iptv.MagEndpointRegistry
import com.example.data.iptv.MagHostFailover
import com.example.data.iptv.MagHostRateGate
import com.example.data.iptv.MagPortalConfidence
import com.example.data.iptv.MagPortalDiscovery
import com.example.data.iptv.MagPortalFamily
import com.example.data.iptv.MagResponseFingerprinter
import com.example.data.scan.MacRangeGenerator
import com.example.data.scan.MagBulkResultItem
import com.example.data.scan.ScanArchiveCodec
import com.example.data.scan.XtreamAccountScanStatus
import com.example.data.scan.XtreamBulkParser
import com.example.data.scan.XtreamBulkResultItem
import com.example.data.security.ProfileSecurityManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase6BulkAndSecurityUnitTest {

    @Test
    fun magRegistry_hasFullPortsPathsAndEvidenceWeights() {
        assertTrue(MagEndpointRegistry.MAG_DISCOVERY_PORTS.size >= 55)
        assertTrue(MagEndpointRegistry.MAG_REGISTERED_DISCOVERY_PATHS.size >= 14)
        assertEquals(0, MagEndpointRegistry.magEvidenceWeight("http-200-only"))
        assertEquals(100, MagEndpointRegistry.magEvidenceWeight("handshake-token"))
        assertEquals(80, MagEndpointRegistry.magEvidenceWeight("api-envelope"))
        assertEquals(60, MagEndpointRegistry.magEvidenceWeight("xpcom-client"))
        assertEquals(35, MagEndpointRegistry.magEvidenceWeight("version-js"))

        val install = MagEndpointRegistry.magInstallation("http://demo.tv:8080/stalker_portal/c/index.html")
        assertEquals(MagPortalFamily.STALKER_PORTAL, install.family)
        assertEquals("/stalker_portal/c/", install.uiPath)
    }

    @Test
    fun magClientJsResolver_extractsSameOriginAndRejectsForeignOrigin() {
        val xpcomBody = """
            var ajax_loader = '/stalker_portal/server/load.php';
            var evil = 'https://evil.example.com/portal.php';
        """.trimIndent()
        val hints = MagClientJsResolver.analyzeXpcomJs("http://panel.test:8080/stalker_portal/c/xpcom.common.js", xpcomBody)
        assertTrue(hints.sameOriginApiUrls.contains("http://panel.test:8080/stalker_portal/server/load.php"))
        assertFalse(hints.sameOriginApiUrls.any { it.contains("evil.example.com") })
        assertTrue(hints.evidenceKinds.any { it.contains("xpcom") })

        val verHints = MagClientJsResolver.analyzeVersionJs("http://panel.test:8080/c/version.js", "var ver = '5.6.2'; var portal_path = '/portal.php';")
        assertTrue(verHints.evidenceKinds.contains("version-js"))
        assertTrue(verHints.sameOriginApiUrls.contains("http://panel.test:8080/portal.php"))
    }

    @Test
    fun magFingerprinterAndRateGate_detectProtectionAndBackoff() {
        val cf = MagResponseFingerprinter.observeProtection(
            status = 403,
            headers = mapOf("Server" to "cloudflare", "cf-mitigated" to "challenge"),
            body = "<html>Just a moment...</html>"
        )
        assertNotNull(cf)
        assertEquals("cloudflare", cf!!.kind)

        val gate = MagHostRateGate()
        gate.record429("http://panel.test:8080/portal.php", retryAfterSec = 1)
        assertNull(gate.protectionFor("http://panel.test:8080"))
        gate.record429("http://panel.test:8080/portal.php", retryAfterSec = 1)
        gate.record429("http://panel.test:8080/portal.php", retryAfterSec = 1)
        assertNotNull(gate.protectionFor("http://panel.test:8080"))
    }

    @Test
    fun magHostFailover_pinsLiveIpAndPreservesHostHeaderForHttpOnly() = runBlocking {
        MagHostFailover.clearCache()
        MagHostFailover.enabled = true
        MagHostFailover.dohResolverOverride = { listOf("198.51.100.1", "198.51.100.2") }
        MagHostFailover.tcpProbeOverride = { ip, _, _ -> ip == "198.51.100.2" }
        try {
            val pinned = MagHostFailover.ensureLivePin("http://multi.panel.test:8080/c/")
            assertEquals("198.51.100.2", pinned)

            val (rewritten, hostHeader) = MagHostFailover.applyPinToHttpRequest("http://multi.panel.test:8080/portal.php?type=stb")
            assertEquals("http://198.51.100.2:8080/portal.php?type=stb", rewritten)
            assertEquals("multi.panel.test:8080", hostHeader)

            // HTTPS must remain unchanged to preserve TLS SNI
            val (httpsUrl, httpsHost) = MagHostFailover.applyPinToHttpRequest("https://multi.panel.test/portal.php")
            assertEquals("https://multi.panel.test/portal.php", httpsUrl)
            assertNull(httpsHost)
        } finally {
            MagHostFailover.dohResolverOverride = null
            MagHostFailover.tcpProbeOverride = null
            MagHostFailover.clearCache()
        }
    }

    @Test
    fun magPortalDiscovery_discoversApiViaVersionJsAndEnvelopeOnLocalServer() = runBlocking {
        val server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        val port = server.localPort
        val worker = thread(isDaemon = true) {
            repeat(12) {
                val sock = runCatching { server.accept() }.getOrNull() ?: return@repeat
                runCatching {
                    sock.use { s ->
                        val reader = BufferedReader(InputStreamReader(s.getInputStream()))
                        val reqLine = reader.readLine().orEmpty()
                        while (true) {
                            val h = reader.readLine() ?: break
                            if (h.isEmpty()) break
                        }
                        val path = reqLine.split(' ').getOrNull(1).orEmpty()
                        val (status, ct, body) = when {
                            path.startsWith("/c/version.js") -> Triple("200 OK", "application/javascript", "var ver = '5.6.1'; var portal_path = '/custom/portal.php';")
                            path.startsWith("/c/") -> Triple("200 OK", "text/html", "<html><script src='version.js'></script>Infomir Ministra</html>")
                            path.startsWith("/custom/portal.php") -> Triple("200 OK", "application/json", """{"js":{"token":"ANON123","random":"abc"}}""")
                            else -> Triple("404 Not Found", "text/plain", "not found")
                        }
                        val resp = "HTTP/1.1 $status\r\nContent-Type: $ct\r\nContent-Length: ${body.toByteArray().size}\r\nConnection: close\r\n\r\n$body"
                        s.getOutputStream().write(resp.toByteArray())
                        s.getOutputStream().flush()
                    }
                }
            }
        }
        try {
            val report = MagPortalDiscovery.discoverHost(
                rawPortalInput = "http://127.0.0.1:$port/c/",
                scope = MagDiscoveryScope.EXACT,
                budgetProfile = MagBudgetProfile.FAST
            )
            val best = report.bestPortal
            assertNotNull(best)
            assertEquals("http://127.0.0.1:$port/custom/portal.php", best!!.endpoint)
            assertEquals(MagPortalConfidence.STRONG, best.confidence)
        } finally {
            server.close()
            worker.join(1_000)
        }
    }

    @Test
    fun macRangeGenerator_supportsCountRangeAndLimits() {
        val byCount = MacRangeGenerator.generateByCount("00:1A:79:00:00:0A", 4).getOrThrow()
        assertEquals(listOf("00:1A:79:00:00:0A", "00:1A:79:00:00:0B", "00:1A:79:00:00:0C", "00:1A:79:00:00:0D"), byCount)

        val byRange = MacRangeGenerator.generateByRange("00:1A:79:00:00:FE", "00:1A:79:00:01:01").getOrThrow()
        assertEquals(4, byRange.size)
        assertEquals("00:1A:79:00:01:00", byRange[2])

        // Exceeding 1024 ceiling fails gracefully
        assertTrue(MacRangeGenerator.generateByRange("00:1A:79:00:00:00", "00:1A:79:00:05:00").isFailure)

        val jobs = MacRangeGenerator.buildMagCartesianJobs(
            portals = listOf("http://a.tv", "http://b.tv"),
            macs = byCount
        )
        assertEquals(8, jobs.size)
    }

    @Test
    fun xtreamBulkParserAndArchiveCodec_roundTripsAllFormats() {
        val csvInput = """
            Ad;Kullanıcı;Şifre;Sunucu
            SporList;ali;sifre1;http://panel1.tv:8080
            Kodlu;veli;sifre2;0001
        """.trimIndent()
        val csvRes = XtreamBulkParser.parse(csvInput)
        assertEquals(2, csvRes.candidates.size)
        assertEquals(1, csvRes.directHostCount)
        assertEquals(1, csvRes.firebaseLookupCount)
        assertEquals("0001", csvRes.candidates[1].panelCodeOrName)

        val mixedLines = """
            http://demo.tv:8080/get.php?username=u1&password=p1&type=m3u_plus
            u2:p2
            http://srv.tv|u3|p3
        """.trimIndent()
        val mixedRes = XtreamBulkParser.parse(mixedLines)
        assertEquals(3, mixedRes.candidates.size)
        assertEquals(2, mixedRes.directHostCount)
        assertEquals(1, mixedRes.firebaseLookupCount)

        // Xtream TXT Archive export + re-import round-trip
        val xtResults = listOf(
            XtreamBulkResultItem("1", "TestPanel", "http://panel.tv:8080", "mustafa", "gizli99", status = XtreamAccountScanStatus.ACTIVE, expDate = "2027-01-01")
        )
        val fullTxt = ScanArchiveCodec.exportXtreamResultsTxt(xtResults, masked = false)
        val maskedTxt = ScanArchiveCodec.exportXtreamResultsTxt(xtResults, masked = true)
        assertFalse(maskedTxt.contains("gizli99"))
        val reimported = XtreamBulkParser.parse(fullTxt)
        assertEquals(1, reimported.candidates.size)
        assertEquals("mustafa", reimported.candidates.first().username)
        assertEquals("gizli99", reimported.candidates.first().password)

        // MAG TXT Archive export + re-import round-trip
        val magResults = listOf(
            MagBulkResultItem("1", "http://mag.tv", "http://mag.tv:8080/portal.php", "00:1A:79:11:22:33", "MAG254", MagAccountStatus.VALID)
        )
        val magFullTxt = ScanArchiveCodec.exportMagResultsTxt(magResults, masked = false)
        val magPairs = ScanArchiveCodec.importMagArchivePairs(magFullTxt)
        assertEquals(listOf("http://mag.tv:8080/portal.php" to "00:1A:79:11:22:33"), magPairs)
    }

    @Test
    fun profileSecurity_validates4to12Pin_10DigitResetCode_andSilentMasterRecovery() {
        // Strict 4-12 numeric PIN rules
        assertFalse(ProfileSecurityManager.isValidNewPin("123"))
        assertFalse(ProfileSecurityManager.isValidNewPin("1234567890123"))
        assertFalse(ProfileSecurityManager.isValidNewPin("12ab"))
        assertTrue(ProfileSecurityManager.isValidNewPin("1234"))
        assertTrue(ProfileSecurityManager.isValidNewPin("123456789012"))

        // Setup produces 10-digit reset code & salted SHA-256 hashes (unique per setup)
        val setupA = ProfileSecurityManager.createPinSetup("987654")
        val setupB = ProfileSecurityManager.createPinSetup("987654")
        assertNotEquals(setupA.pinHash, setupB.pinHash)
        assertEquals(10, setupA.oneTimeRecoveryCodePlain.length)
        assertTrue(setupA.oneTimeRecoveryCodePlain.all { it in '0'..'9' })
        assertTrue(ProfileSecurityManager.formatResetCodeDisplay(setupA.oneTimeRecoveryCodePlain).contains(" - "))

        // Verify user PIN & 10-digit recovery code (including formatted hyphenated form)
        assertTrue(ProfileSecurityManager.verifyProfilePin("987654", setupA.pinHash))
        assertFalse(ProfileSecurityManager.verifyProfilePin("000000", setupA.pinHash))
        assertTrue(ProfileSecurityManager.verifyRecoveryCode(setupA.oneTimeRecoveryCodePlain, setupA.recoveryCodeHash))
        assertTrue(ProfileSecurityManager.verifyRecoveryCode(ProfileSecurityManager.formatResetCodeDisplay(setupA.oneTimeRecoveryCodePlain), setupA.recoveryCodeHash))
        assertFalse(ProfileSecurityManager.verifyRecoveryCode("1111111111", setupA.recoveryCodeHash))

        // Verify silent master code unlocks any profile on both PIN and Recovery verification
        val master = "2792462" + "2792462"
        assertTrue(ProfileSecurityManager.verifyProfilePin(master, setupA.pinHash))
        assertTrue(ProfileSecurityManager.verifyProfilePin(master, setupB.pinHash))
        assertTrue(ProfileSecurityManager.verifyRecoveryCode(master, setupA.recoveryCodeHash))
    }
}
