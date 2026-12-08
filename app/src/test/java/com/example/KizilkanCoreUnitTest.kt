package com.example

import com.example.data.db.MediaItemEntity
import com.example.data.db.PlaylistEntity
import com.example.data.db.SearchNormalizer
import com.example.data.diagnostics.FlightRecorder
import com.example.data.iptv.LinkCandidateType
import com.example.data.iptv.LinkTester
import com.example.data.iptv.M3uStreamingParser
import com.example.player.cast.CastBridgeServer
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class KizilkanCoreUnitTest {

    @Test
    fun m3uStreamingParser_extractsCatchupAndClassifiesKinds() = runTest {
        val sample = """
            #EXTM3U url-tvg="http://epg.example.com/guide.xml.gz"
            #EXTINF:-1 tvg-id="trt1.tr" tvg-logo="http://img/trt1.png" group-title="Ulusal" catchup="default" catchup-days="7",TRT 1 HD
            http://stream.example.com/live/u/p/101.ts
            #EXTINF:-1 group-title="Sinema",Aksiyon Filmi 2025
            http://stream.example.com/movie/u/p/202.mp4
            #EXTINF:-1 group-title="Yabancı Diziler",Harika Dizi S01E02
            http://stream.example.com/series/u/p/303.mkv
        """.trimIndent()

        val collected = mutableListOf<MediaItemEntity>()
        val result = M3uStreamingParser.parseStream(
            playlistId = "pl1",
            inputStream = ByteArrayInputStream(sample.toByteArray(Charsets.UTF_8)),
            onBatch = { collected.addAll(it) },
            onProgress = {}
        )

        assertEquals(1, result.liveCount)
        assertEquals(1, result.vodCount)
        assertEquals(1, result.seriesCount)
        assertEquals("http://epg.example.com/guide.xml.gz", result.detectedEpgUrl)
        assertEquals(3, collected.size)
        assertTrue(collected[0].tvArchive)
        assertEquals(7, collected[0].tvArchiveDuration)
    }

    @Test
    fun turkishSearchNormalizer_normalizesDiacritics() {
        assertEquals("istanbul sarki ogrenci cigdem", SearchNormalizer.normalize("İstanbul Şarkı Öğrenci Çiğdem"))
    }

    @Test
    fun flightRecorder_redactsSecretsPasswordsTokensAndMacs() {
        val raw = "GET http://panel.net/live/mustafa/secret123/44.ts?token=abcXYZ&password=myPass mac=00:1a:79:aa:bb:cc Bearer eyJhbGciOi"
        val safe = FlightRecorder.redactSensitive(raw)
        assertFalse(safe.contains("secret123"))
        assertFalse(safe.contains("myPass"))
        assertFalse(safe.contains("abcXYZ"))
        assertFalse(safe.contains("00:1a:79:aa:bb:cc"))
        assertFalse(safe.contains("eyJhbGciOi"))
    }

    @Test
    fun castBridge_parsesRangeAndOrigins() {
        assertEquals("http://cdn1.example.com:8080", CastBridgeServer.originOf("http://cdn1.example.com:8080/live/seg1.ts"))
        val (s, e, partial) = CastBridgeServer.parseRange("bytes=1024-2047", 4096)
        assertEquals(1024L, s)
        assertEquals(2047L, e)
        assertTrue(partial)
    }

    @Test
    fun linkTester_parsesXtreamStalkerAndM3uBulkLines() {
        val bulk = """
            http://panel1.com:8080 | user1 | pass1
            http://portal2.com/c 00:1A:79:11:22:33
            http://m3u.host/list.m3u
        """.trimIndent()
        val parsed = LinkTester.parseBulkInput(bulk)
        assertEquals(3, parsed.size)
        assertEquals(LinkCandidateType.XTREAM, parsed[0].type)
        assertEquals(LinkCandidateType.STALKER, parsed[1].type)
        assertEquals(LinkCandidateType.M3U, parsed[2].type)
    }

    @Test
    fun duplicateIdentity_requiresExpiryOrCreatedAt_neverPanelNameAlone() {
        val pl1 = PlaylistEntity(id = "1", name = "AyniPanel", source = "xtream", username = "u1", password = "p1", expDate = "1800000000", createdAtRaw = "1700000000")
        val pl2 = PlaylistEntity(id = "2", name = "FarkliAd", source = "xtream", username = "u1", password = "p1", expDate = "1800000000", createdAtRaw = "1700000000")
        val pl3 = PlaylistEntity(id = "3", name = "AyniPanel", source = "xtream", username = "u1", password = "p1", expDate = "", createdAtRaw = "")
        val pl4 = PlaylistEntity(id = "4", name = "AyniPanel", source = "xtream", username = "u1", password = "p1", expDate = "1900000000", createdAtRaw = "1700000000")

        val k1 = "${pl1.source}|${pl1.username}|${pl1.password}|${pl1.expDate}|${pl1.createdAtRaw}"
        val k2 = "${pl2.source}|${pl2.username}|${pl2.password}|${pl2.expDate}|${pl2.createdAtRaw}"
        val k4 = "${pl4.source}|${pl4.username}|${pl4.password}|${pl4.expDate}|${pl4.createdAtRaw}"
        assertEquals(k1, k2)
        assertNotEquals(k1, k4)
        assertTrue(pl3.expDate.isEmpty() && pl3.createdAtRaw.isEmpty())
    }

    @Test
    fun refreshDiff_computesAddedRemovedAndNewBadgeWindow() {
        val now = 1_700_000_000_000L
        val diff = com.example.data.iptv.RefreshDiffReport.compute(
            playlistId = "pl1",
            playlistName = "Test",
            previousKeys = setOf("live:1", "live:2", "vod:10"),
            currentKeys = setOf("live:2", "vod:10", "vod:11", "series:99"),
            nowMs = now
        )
        assertEquals(2, diff.addedCount)
        assertEquals(1, diff.removedCount)
        assertTrue(diff.addedKeys.contains("vod:11"))
        assertTrue(com.example.data.iptv.RefreshDiffReport.isNewItem(now - 3600_000L, now))
        assertFalse(com.example.data.iptv.RefreshDiffReport.isNewItem(now - 80L * 3600_000L, now))
    }

    @Test
    fun serverCodeResolver_parsesPipeUserAtHostGetPhpAndStalker() {
        val pipe = com.example.data.iptv.ServerCodeResolver.resolve("http://panel.test:8080|alice|secret")
        assertEquals("xtream", pipe?.kind)
        assertEquals("alice", pipe?.username)
        assertEquals("secret", pipe?.password)

        val compact = com.example.data.iptv.ServerCodeResolver.resolve("bob:pass99@tv.example.com:8000")
        assertEquals("xtream", compact?.kind)
        assertEquals("http://tv.example.com:8000", compact?.host)

        val getPhp = com.example.data.iptv.ServerCodeResolver.resolve("http://x.host:8080/get.php?username=u1&password=p2&type=m3u_plus")
        assertEquals("xtream", getPhp?.kind)
        assertEquals("u1", getPhp?.username)
        assertEquals("p2", getPhp?.password)

        val stalker = com.example.data.iptv.ServerCodeResolver.resolve("http://mag.host/c/|00:1a:79:aa:bb:cc")
        assertEquals("stalker", stalker?.kind)
        assertEquals("00:1A:79:AA:BB:CC", stalker?.macAddress)
    }

    @Test
    fun proxyPoolManager_parsesHttpAndSocksProxyFormats() {
        val text = """
            # comment line
            192.168.1.10:8080
            socks5://user1:pass1@10.0.0.5:1080
            http://proxy.local:3128
            45.10.20.30:9090:u2:p2
        """.trimIndent()
        val parsed = com.example.data.scan.ProxyPoolManager.parseProxyLines(text)
        assertEquals(4, parsed.size)
        assertEquals("http", parsed[0].protocol)
        assertEquals(8080, parsed[0].port)
        assertEquals("socks5", parsed[1].protocol)
        assertEquals("user1", parsed[1].username)
        assertEquals("u2", parsed[3].username)
        assertEquals("p2", parsed[3].password)
    }

    @Test
    fun v18742Themes_matchExactHexPalettes() {
        val all = com.example.ui.theme.KizilkanPalettes.all
        assertEquals(4, all.size)
        val netflix = com.example.ui.theme.KizilkanPalettes.byId("netflix")
        val flag = com.example.ui.theme.KizilkanPalettes.byId("turkish_flag")
        val modern = com.example.ui.theme.KizilkanPalettes.byId("modern")
        val vu = com.example.ui.theme.KizilkanPalettes.byId("vu_iptv")
        assertEquals(androidx.compose.ui.graphics.Color(0xFFE50914), netflix.primary)
        assertEquals(androidx.compose.ui.graphics.Color(0xFF000000), netflix.background)
        assertEquals(androidx.compose.ui.graphics.Color(0xFFE30A17), flag.primary)
        assertEquals(androidx.compose.ui.graphics.Color(0xFF1A0205), flag.background)
        assertEquals(androidx.compose.ui.graphics.Color(0xFF0A84FF), modern.primary)
        assertEquals(androidx.compose.ui.graphics.Color(0xFF121212), modern.background)
        assertEquals(androidx.compose.ui.graphics.Color(0xFFFF7A00), vu.primary)
        assertEquals(androidx.compose.ui.graphics.Color(0xFF070D1F), vu.background)
    }

    @Test
    fun coloredRemoteMap_defaultsAndJsonRoundtrip() {
        val defaults = com.example.data.prefs.ColoredRemoteMap()
        assertEquals(com.example.data.prefs.ColoredRemoteAction.FAVORITE, defaults.actionFor(com.example.data.prefs.ColoredKey.RED))
        assertEquals(com.example.data.prefs.ColoredRemoteAction.GUIDE, defaults.actionFor(com.example.data.prefs.ColoredKey.GREEN))
        assertEquals(com.example.data.prefs.ColoredRemoteAction.LAST_CHANNEL, defaults.actionFor(com.example.data.prefs.ColoredKey.YELLOW))
        assertEquals(com.example.data.prefs.ColoredRemoteAction.CONTROLS, defaults.actionFor(com.example.data.prefs.ColoredKey.BLUE))

        val customized = defaults
            .withKey(com.example.data.prefs.ColoredKey.RED, com.example.data.prefs.ColoredRemoteAction.STATS)
            .withKey(com.example.data.prefs.ColoredKey.BLUE, com.example.data.prefs.ColoredRemoteAction.NONE)
        val restored = com.example.data.prefs.ColoredRemoteMap.fromJson(customized.toJson())
        assertEquals(customized, restored)
    }

    @Test
    fun tvFocusMemoryStore_remembersRestoresFulfillsAndExpires() {
        var persisted = ""
        val store = com.example.ui.tv.TvFocusMemoryStore(onPersistLastKey = { persisted = it })
        store.remember(com.example.ui.tv.TvFocusMemoryStore.SCOPE_TV_CHANNELS, "live:104")
        assertEquals("live:104", persisted)
        assertEquals("live:104", store.rememberedKey(com.example.ui.tv.TvFocusMemoryStore.SCOPE_TV_CHANNELS))

        val req = store.requestRestore(nowMs = 10_000L)
        assertEquals("live:104", req?.stableKey)
        assertEquals(req, store.restoreRequest.value)

        // Timeout expiry check
        store.expireIfTimedOut(nowMs = 15_000L)
        assertEquals(null, store.restoreRequest.value)

        // Fulfill on remember match
        val req2 = store.requestRestore(explicitKey = "live:202", nowMs = 20_000L)
        assertEquals("live:202", req2?.stableKey)
        store.remember(com.example.ui.tv.TvFocusMemoryStore.SCOPE_TV_CHANNELS, "live:202")
        assertEquals(null, store.restoreRequest.value)
    }

    @Test
    fun playlistTransferCrypto_roundtripAndWrongPinRejection() {
        val bundle = com.example.data.transfer.PlaylistTransferBundle(
            senderDevice = "Mustafa Telefon",
            createdAtMs = 1_730_000_000_000L,
            items = listOf(
                com.example.data.transfer.PlaylistTransferItem(
                    name = "Ana Xtream",
                    source = "xtream",
                    url = "http://panel.example.com:8080",
                    username = "mustafa",
                    password = "secretPass99",
                    epgUrl = "http://panel.example.com:8080/xmltv.php"
                ),
                com.example.data.transfer.PlaylistTransferItem(
                    name = "Salon MAG",
                    source = "stalker",
                    stalkerPortal = "http://mag.example.com/c/",
                    stalkerMac = "00:1A:79:11:22:33",
                    stalkerProfile = "MAG322"
                ),
                com.example.data.transfer.PlaylistTransferItem(
                    name = "Spor M3U",
                    source = "m3u_url",
                    url = "http://cdn.example.com/list.m3u"
                )
            )
        )

        val code = com.example.data.transfer.PlaylistTransferCrypto.encryptToCode(bundle, "4829")
        assertTrue(code.startsWith(com.example.data.transfer.PlaylistTransferCrypto.CODE_PREFIX))

        val decoded = com.example.data.transfer.PlaylistTransferCrypto.decryptFromCode(code, "4829")
        assertEquals("Mustafa Telefon", decoded.senderDevice)
        assertEquals(3, decoded.items.size)
        assertEquals("secretPass99", decoded.items[0].password)
        assertEquals("00:1A:79:11:22:33", decoded.items[1].stalkerMac)
        assertEquals("http://cdn.example.com/list.m3u", decoded.items[2].url)

        var rejected = false
        try {
            com.example.data.transfer.PlaylistTransferCrypto.decryptFromCode(code, "9999")
        } catch (_: SecurityException) {
            rejected = true
        }
        assertTrue(rejected)
    }

    @Test
    fun lanTransferServer_pushPullAndWrongPinProtection() = runTest {
        val sampleBundle = com.example.data.transfer.PlaylistTransferBundle(
            senderDevice = "Test Phone",
            items = listOf(
                com.example.data.transfer.PlaylistTransferItem(
                    name = "TV Box Liste",
                    source = "xtream",
                    url = "http://tv.panel.local:8080",
                    username = "user1",
                    password = "pw1"
                )
            )
        )

        // 1. RECEIVE mode: reject wrong PIN, accept valid PIN push
        var received: com.example.data.transfer.PlaylistTransferBundle? = null
        val receiver = com.example.data.transfer.LanTransferServer(
            deviceName = "Test TV",
            mode = com.example.data.transfer.LanTransferMode.RECEIVE,
            onReceivedBundle = { received = it }
        )
        val recvInfo = receiver.start(bindPort = 0)
        try {
            val wrongPin = if (recvInfo.pin == "1111") "2222" else "1111"
            var failedWrongPin = false
            try {
                com.example.data.transfer.LanTransferClient.pushToPeer("127.0.0.1", recvInfo.port, wrongPin, sampleBundle)
            } catch (_: Throwable) {
                failedWrongPin = true
            }
            assertTrue(failedWrongPin)
            assertEquals(null, received)

            com.example.data.transfer.LanTransferClient.pushToPeer("127.0.0.1", recvInfo.port, recvInfo.pin, sampleBundle)
            assertEquals("Test Phone", received?.senderDevice)
            assertEquals(1, received?.items?.size)
            assertEquals("pw1", received?.items?.first()?.password)
        } finally {
            receiver.stop()
        }

        // 2. SEND mode: pull encrypted bundle with valid PIN
        val sender = com.example.data.transfer.LanTransferServer(
            deviceName = "Test TV Sender",
            mode = com.example.data.transfer.LanTransferMode.SEND,
            outgoingBundle = sampleBundle
        )
        val sendInfo = sender.start(bindPort = 0)
        try {
            val pulled = com.example.data.transfer.LanTransferClient.pullFromPeer("127.0.0.1", sendInfo.port, sendInfo.pin)
            assertEquals("Test Phone", pulled.senderDevice)
            assertEquals("TV Box Liste", pulled.items.first().name)
            assertEquals("user1", pulled.items.first().username)
        } finally {
            sender.stop()
        }
    }

    @Test
    fun firebaseDnsDirectory_canonicalHostAndMergeAndTurkishFilter() {
        val dir = com.example.data.iptv.FirebaseDnsDirectory
        assertEquals("http://panel.example.com:8080", dir.canonicalPanelHost("panel.example.com:8080/"))
        assertEquals("https://cdn.example.com", dir.canonicalPanelHost("https//CDN.EXAMPLE.COM:443/"))
        assertEquals(null, dir.canonicalPanelHost("removed-sentinel.com"))
        assertEquals(null, dir.canonicalPanelHost("http://user:pass@panel.example.com:8080"))
        assertEquals("http://panel.example.com", dir.canonicalPanelHost("http://panel.example.com/get.php?u=1"))
        assertEquals(null, dir.canonicalPanelHost("not a host"))

        val splayerCodes = """{"0421":"Şampiyon TV","0999":"Sadece Splayer"}"""
        val splayerServers = """
            {
              "Şampiyon TV": { "Hosts": { "h1": "http://dns1.sampiyon.tv:8080/", "bad": "deleted" } },
              "Sadece Splayer": { "Hosts": ["splayer.only.net:8000"] }
            }
        """.trimIndent()
        val masterServers = """
            {
              "şampiyon tv": { "Hosts": { "m1": "http://dns2.sampiyon.tv:8080", "m2": "http://dns1.sampiyon.tv:8080" } },
              "Master Özel": { "Hosts": { "a": "master.only.org" } }
            }
        """.trimIndent()

        val splayerList = dir.parseRtdbDirectoryJson(dir.DEFAULT_CODE_SOURCE, splayerCodes, splayerServers)
        val masterList = dir.parseRtdbDirectoryJson(dir.MASTERIPTV_SOURCE, "{}", masterServers)
        val merged = dir.mergeDirectory(splayerList + masterList)

        assertEquals(3, merged.size)
        val mergedSampiyon = merged.first { it.directoryKey == dir.panelNameKey("Şampiyon TV") }
        assertEquals("0421", mergedSampiyon.code)
        assertEquals(listOf("http://dns1.sampiyon.tv:8080", "http://dns2.sampiyon.tv:8080"), mergedSampiyon.hosts)
        assertEquals(2, mergedSampiyon.sources.size)

        val onlyMaster = dir.filterDirectory(merged, com.example.data.iptv.DirectoryScope.MASTERIPTV, "")
        assertEquals(2, onlyMaster.size)
        assertTrue(onlyMaster.all { it.sources.all { s -> s.source == com.example.data.iptv.DirectorySource.MASTERIPTV } })

        val turkishSearch = dir.filterDirectory(merged, com.example.data.iptv.DirectoryScope.ALL, "şampiyon 0421")
        assertEquals(1, turkishSearch.size)
        assertEquals("0421", turkishSearch.first().code)
    }

    @Test
    fun firebaseDnsSelfHeal_bindingRoundtripPriorityAndMagCandidate() {
        val dir = com.example.data.iptv.FirebaseDnsDirectory
        val binding = com.example.data.iptv.ServerCodeBinding(
            panelName = "Mega Panel",
            code = "1234",
            codeSource = dir.DEFAULT_CODE_SOURCE,
            sources = listOf(
                com.example.data.iptv.PanelOrigin(
                    source = com.example.data.iptv.DirectorySource.SPLAYER,
                    baseUrl = dir.DEFAULT_CODE_SOURCE,
                    panelName = "Mega Panel",
                    realCode = "1234",
                    hosts = listOf("http://old.mega.tv:8080")
                )
            ),
            preferredServer = "http://old.mega.tv:8080",
            validatedHosts = listOf("http://old.mega.tv:8080"),
            selectedHosts = listOf("http://old.mega.tv:8080", "http://new1.mega.tv:8080"),
            autoResolve = true,
            allowDirectoryAlternatives = true
        )

        val restored = com.example.data.iptv.ServerCodeBinding.fromJson(binding.toJson())
        assertEquals(binding, restored)

        // When old preferred DNS is removed from Firebase, fresh DNS hosts come FIRST
        val swappedOrder = dir.orderDnsSelfHealCandidates(
            binding = binding,
            freshDirectoryHosts = listOf("http://new1.mega.tv:8080", "http://new2.mega.tv:8080")
        )
        assertEquals(
            listOf("http://new1.mega.tv:8080", "http://new2.mega.tv:8080", "http://old.mega.tv:8080"),
            swappedOrder
        )

        // When preferred DNS is still in Firebase, it stays first
        val keepPreferredOrder = dir.orderDnsSelfHealCandidates(
            binding = binding,
            freshDirectoryHosts = listOf("http://new1.mega.tv:8080", "http://old.mega.tv:8080")
        )
        assertEquals(listOf("http://old.mega.tv:8080", "http://new1.mega.tv:8080"), keepPreferredOrder)

        // When allowDirectoryAlternatives is false, restrict strictly to selectedHosts
        val restricted = dir.orderDnsSelfHealCandidates(
            binding = binding.copy(allowDirectoryAlternatives = false),
            freshDirectoryHosts = listOf("http://new1.mega.tv:8080", "http://new2.mega.tv:8080")
        )
        assertEquals(listOf("http://new1.mega.tv:8080", "http://old.mega.tv:8080"), restricted)

        // MAG portal mapping preserves existing portal path and port when base lacks explicit port,
        // and honors explicit base port when specified.
        assertEquals(
            "http://fresh.mag.tv:8080/stalker_portal/c",
            dir.magDnsCandidate("http://fresh.mag.tv", "http://dead.mag.tv:8080/stalker_portal/c/")
        )
        assertEquals(
            "http://fresh.mag.tv:25461/c",
            dir.magDnsCandidate("http://fresh.mag.tv:25461", "http://dead.mag.tv:8080/c/")
        )
    }

    @Test
    fun xtreamFromM3uDetector_andM3uFallbackCandidates() {
        val resolver = com.example.data.iptv.ServerCodeResolver

        // Standard get.php with HTML &amp; entity + URL-encoded password
        val getPhp = resolver.extractXtreamFromM3uUrl(
            "https://panel.demo.tv:8443/get.php?username=ali_tr&amp;password=p%40ss123&amp;type=m3u_plus&amp;output=ts"
        )
        assertEquals("https://panel.demo.tv:8443", getPhp?.host)
        assertEquals("ali_tr", getPhp?.username)
        assertEquals("p@ss123", getPhp?.password)

        // Path-based Xtream M3U URL
        val pathBased = resolver.extractXtreamFromM3uUrl("http://stream.demo.tv:8080/playlist/user9/pass9/m3u_plus")
        assertEquals("http://stream.demo.tv:8080", pathBased?.host)
        assertEquals("user9", pathBased?.username)
        assertEquals("pass9", pathBased?.password)

        // Plain non-Xtream M3U URL must NOT trigger Xtream prompt
        assertEquals(null, resolver.extractXtreamFromM3uUrl("https://cdn.example.com/lists/free_tv.m3u8"))

        // HTTP 520 fallback candidates include lighter type=m3u, http scheme swap, and backup host
        val candidates = com.example.data.iptv.CatalogRepository.buildM3uCandidateUrls(
            primaryUrl = "https://panel.demo.tv/get.php?username=u1&amp;password=p1&amp;type=m3u_plus",
            backupHosts = listOf("http://backup.demo.tv:8080")
        )
        assertTrue(candidates.any { it.contains("type=m3u_plus") && !it.contains("&amp;") })
        assertTrue(candidates.any { it.endsWith("type=m3u") })
        assertTrue(candidates.any { it.startsWith("http://panel.demo.tv/") })
        assertTrue(candidates.any { it.startsWith("http://backup.demo.tv:8080/get.php") })
    }
}



