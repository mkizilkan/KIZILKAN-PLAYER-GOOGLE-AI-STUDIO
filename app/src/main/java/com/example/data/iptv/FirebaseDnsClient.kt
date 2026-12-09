package com.example.data.iptv

import android.content.Context
import com.example.data.net.HttpClients
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

data class SelfHealXtreamResult(
    val resolvedHost: String,
    val accountInfo: XtreamAccountInfo,
    val updatedBinding: ServerCodeBinding,
    val swapped: Boolean
)

data class SelfHealStbResult(
    val resolvedPortalBase: String,
    val session: StalkerSession,
    val updatedBinding: ServerCodeBinding,
    val swapped: Boolean
)

/**
 * Direct HTTPS Firebase RTDB REST directory client + single-account Xtream & STB (MAG)
 * discovery and automatic DNS Self-Heal engine.
 *
 * Privacy contract: User credentials (username, password, MAC) are NEVER sent to Firebase.
 * Only public panel names, server codes, and DNS hosts are read from RTDB REST endpoints.
 */
object FirebaseDnsClient {
    private const val CACHE_MAX_AGE_MS = 24L * 60L * 60L * 1000L
    private const val DIRECTORY_TIMEOUT_MS = 12_000L

    private fun withFirebaseTimeout(url: String, timeoutMs: Long): String {
        val sec = ((timeoutMs + 999L) / 1000L).coerceIn(1L, 15L)
        return "$url${if (url.contains("?")) "&" else "?"}timeout=${sec}s"
    }

    private fun clientWithTimeout(timeoutMs: Long): OkHttpClient =
        HttpClients.apiClient.newBuilder()
            .connectTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .readTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .followRedirects(false)
            .build()

    private suspend fun getJsonText(url: String, timeoutMs: Long = DIRECTORY_TIMEOUT_MS, retries: Int = 1): String =
        withContext(Dispatchers.IO) {
            var lastErr: Throwable? = null
            val client = clientWithTimeout(timeoutMs)
            for (attempt in 0..retries) {
                currentCoroutineContext().ensureActive()
                try {
                    val req = Request.Builder()
                        .url(withFirebaseTimeout(url, timeoutMs))
                        .header("Accept", "application/json")
                        .get()
                        .build()
                    client.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) throw IOException("Firebase kaynak yanıtı hatalı (HTTP ${resp.code})")
                        return@withContext resp.body?.string().orEmpty()
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    lastErr = t
                    if (attempt < retries) delay(350L * (attempt + 1))
                }
            }
            throw lastErr ?: IOException("Firebase panel rehberine ulaşılamadı.")
        }

    private fun cacheFiles(context: Context, baseUrl: String): Pair<File, File> {
        val safeKey = baseUrl.hashCode().toUInt().toString(16)
        val dir = File(context.cacheDir, "firebase_dns_dir").apply { mkdirs() }
        return File(dir, "codes_$safeKey.json") to File(dir, "servers_$safeKey.json")
    }

    private suspend fun fetchSingleSourceDirectoryDetailed(
        context: Context,
        baseUrl: String,
        forceRefresh: Boolean
    ): FirebaseDnsDirectory.ParsedSourceResult = withContext(Dispatchers.IO) {
        val cleanBase = FirebaseDnsDirectory.trimBase(baseUrl)
        if (cleanBase.isBlank()) return@withContext FirebaseDnsDirectory.ParsedSourceResult(emptyList(), 0, 0)
        val fetchCodes = FirebaseDnsDirectory.hasZeroWebServers(cleanBase)
        val (codesFile, serversFile) = cacheFiles(context, cleanBase)

        val hasCache = serversFile.exists() && serversFile.length() > 2
        val fresh = hasCache && (System.currentTimeMillis() - serversFile.lastModified() <= CACHE_MAX_AGE_MS)

        if (!forceRefresh && fresh) {
            CoroutineScope(Dispatchers.IO).launch {
                runCatching {
                    val (cJson, sJson) = fetchSourceRemotePair(cleanBase, fetchCodes)
                    if (sJson.length > 2) {
                        codesFile.writeText(cJson)
                        serversFile.writeText(sJson)
                    }
                }
            }
            val cachedCodes = if (codesFile.exists()) codesFile.readText() else "{}"
            val cachedServers = serversFile.readText()
            val parsed = FirebaseDnsDirectory.parseRtdbDirectoryDetailed(cleanBase, cachedCodes, cachedServers)
            if (parsed.panels.isNotEmpty()) return@withContext parsed
        }

        try {
            val (cJson, sJson) = fetchSourceRemotePair(cleanBase, fetchCodes)
            val parsed = FirebaseDnsDirectory.parseRtdbDirectoryDetailed(cleanBase, cJson, sJson)
            if (parsed.panels.isNotEmpty()) {
                codesFile.writeText(cJson)
                serversFile.writeText(sJson)
                return@withContext parsed
            }
            throw IOException("Panel rehberinde kullanılabilir kayıt bulunamadı.")
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            if (hasCache) {
                val cachedCodes = if (codesFile.exists()) codesFile.readText() else "{}"
                val parsed = FirebaseDnsDirectory.parseRtdbDirectoryDetailed(cleanBase, cachedCodes, serversFile.readText())
                if (parsed.panels.isNotEmpty()) return@withContext parsed
            }
            throw t
        }
    }

    private suspend fun fetchSourceRemotePair(cleanBase: String, fetchCodes: Boolean): Pair<String, String> = coroutineScope {
        val codesDeferred = async {
            if (!fetchCodes) "{}"
            else runCatching { getJsonText("$cleanBase/Master/zeroWebServers.json") }.getOrDefault("{}")
        }
        val serversDeferred = async {
            getJsonText("$cleanBase/Master/Servers.json")
        }
        codesDeferred.await() to serversDeferred.await()
    }

    /**
     * Fetches and merges Splayer (or custom URL), MasterIPTV, and verified sister Firebase RTDB
     * catalogs in parallel, returning both the merged panels and detailed directory statistics.
     */
    suspend fun fetchPanelDirectoryWithStats(
        context: Context,
        customCodeSource: String = FirebaseDnsDirectory.DEFAULT_CODE_SOURCE,
        forceRefresh: Boolean = false
    ): Pair<List<DirectoryPanel>, DirectoryStatsSummary> = coroutineScope {
        val primary = FirebaseDnsDirectory.trimBase(customCodeSource)
            .ifBlank { FirebaseDnsDirectory.DEFAULT_CODE_SOURCE }
        val sources = linkedSetOf<String>().apply {
            add(primary)
            add(FirebaseDnsDirectory.DEFAULT_CODE_SOURCE)
            add(FirebaseDnsDirectory.MASTERIPTV_SOURCE)
            addAll(FirebaseDnsDirectory.EXTRA_CATALOG_SOURCES)
        }.toList()
        val deferreds = sources.map { src ->
            async { runCatching { fetchSingleSourceDirectoryDetailed(context, src, forceRefresh) }.getOrNull() }
        }
        val results = deferreds.awaitAll().filterNotNull()
        val allItems = results.flatMap { it.panels }
        if (allItems.isEmpty()) {
            throw IOException("Firebase panel kaynaklarına erişilemedi ve yerel önbellek bulunamadı.")
        }
        val merged = FirebaseDnsDirectory.mergeDirectory(allItems)
        val stats = FirebaseDnsDirectory.computeDirectoryStats(results, merged)
        merged to stats
    }

    suspend fun fetchPanelDirectory(
        context: Context,
        customCodeSource: String = FirebaseDnsDirectory.DEFAULT_CODE_SOURCE,
        forceRefresh: Boolean = false
    ): List<DirectoryPanel> = fetchPanelDirectoryWithStats(context, customCodeSource, forceRefresh).first

    suspend fun resolvePanelName(baseUrl: String, code: String): String {
        val cleanBase = FirebaseDnsDirectory.trimBase(baseUrl).ifBlank { FirebaseDnsDirectory.DEFAULT_CODE_SOURCE }
        val cleanCode = code.trim()
        require(cleanCode.isNotEmpty()) { "Panel kodu boş." }
        val encoded = URLEncoder.encode(cleanCode, "UTF-8").replace("+", "%20")
        val primaryName = runCatching {
            val raw = getJsonText("$cleanBase/Master/zeroWebServers/$encoded.json")
            (SimpleJson.parse(raw) as? String)?.trim()?.takeIf { it.isNotBlank() }
        }.getOrNull()
        if (!primaryName.isNullOrBlank()) return primaryName
        val partnerRecordName = runCatching {
            val raw = getJsonText("${FirebaseDnsDirectory.PLAYER_FAEBA_SOURCE}/Master/Servers/$encoded.json")
            val obj = SimpleJson.parse(raw) as? Map<*, *>
            val hosts = obj?.get("Hosts") ?: obj?.get("hosts")
            if (obj != null && hosts != null) {
                (obj["Name"] as? String)?.trim()?.takeIf { it.isNotBlank() } ?: cleanCode
            } else {
                null
            }
        }.getOrNull()
        if (!partnerRecordName.isNullOrBlank()) return partnerRecordName
        throw IOException("Panel kodu ($cleanCode) bulunamadı.")
    }

    suspend fun resolveHosts(baseUrl: String, panelName: String): List<String> {
        val cleanBase = FirebaseDnsDirectory.trimBase(baseUrl).ifBlank { FirebaseDnsDirectory.DEFAULT_CODE_SOURCE }
        val encoded = URLEncoder.encode(panelName.trim(), "UTF-8").replace("+", "%20")
        val raw = getJsonText("$cleanBase/Master/Servers/$encoded.json")
        val obj = SimpleJson.parse(raw) as? Map<*, *>
            ?: throw IOException("Panel için sunucu kaydı bulunamadı.")
        val hostsRaw = obj["Hosts"] ?: obj["hosts"]
        val values: List<String?> = when (hostsRaw) {
            is Map<*, *> -> hostsRaw.values.map { it as? String }
            is List<*> -> hostsRaw.map { it as? String }
            is String -> listOf(hostsRaw)
            else -> emptyList()
        }
        val valid = FirebaseDnsDirectory.validPanelHosts(values)
        if (valid.isEmpty()) throw IOException("Panel için geçerli DNS adresi bulunamadı.")
        return valid
    }

    suspend fun resolvePanelRecordMeta(baseUrl: String, panelName: String): Pair<List<String>, String> {
        val cleanBase = FirebaseDnsDirectory.trimBase(baseUrl).ifBlank { FirebaseDnsDirectory.DEFAULT_CODE_SOURCE }
        val encoded = URLEncoder.encode(panelName.trim(), "UTF-8").replace("+", "%20")
        val raw = getJsonText("$cleanBase/Master/Servers/$encoded.json")
        val obj = SimpleJson.parse(raw) as? Map<*, *>
            ?: throw IOException("Panel için sunucu kaydı bulunamadı.")
        val hostsRaw = obj["Hosts"] ?: obj["hosts"]
        val values: List<String?> = when (hostsRaw) {
            is Map<*, *> -> hostsRaw.values.map { it as? String }
            is List<*> -> hostsRaw.map { it as? String }
            is String -> listOf(hostsRaw)
            else -> emptyList()
        }
        val valid = FirebaseDnsDirectory.validPanelHosts(values)
        if (valid.isEmpty()) throw IOException("Panel için geçerli DNS adresi bulunamadı.")
        val ua = FirebaseDnsDirectory.extractRecordUserAgent(obj)
        return valid to ua
    }

    /**
     * F4: Resolves hosts & custom UA by exact RTDB key first; if missing, scans Master/Servers.json
     * for a normalized match on the SAME panel name only.
     */
    suspend fun resolvePanelRecordMetaNormalized(baseUrl: String, panelName: String): Pair<List<String>, String> {
        val exact = runCatching { resolvePanelRecordMeta(baseUrl, panelName) }.getOrNull()
        if (exact != null && exact.first.isNotEmpty()) return exact
        val cleanBase = FirebaseDnsDirectory.trimBase(baseUrl).ifBlank { FirebaseDnsDirectory.DEFAULT_CODE_SOURCE }
        val allServersJson = getJsonText("$cleanBase/Master/Servers.json")
        val fallback = FirebaseDnsDirectory.findHostsByNormalizedName(allServersJson, panelName)
        if (fallback.first.isEmpty()) throw IOException("Panel için geçerli DNS adresi bulunamadı.")
        return fallback
    }

    suspend fun resolveHostsNormalized(baseUrl: String, panelName: String): List<String> =
        resolvePanelRecordMetaNormalized(baseUrl, panelName).first

    /**
     * Credential-free HTTP HEAD reachability & latency measurement for PanelDnsPicker.
     * Stops further probes immediately if WAF/Cloudflare challenge or rate limit is observed.
     */
    suspend fun measureDnsReachability(
        hosts: List<String>,
        onResult: (DnsReachabilityResult) -> Unit
    ) = coroutineScope {
        val client = clientWithTimeout(6_000L)
        val sem = Semaphore(3)
        val protectionSeen = AtomicBoolean(false)
        hosts.map { host ->
            async(Dispatchers.IO) {
                sem.withPermit {
                    if (protectionSeen.get()) return@withPermit
                    currentCoroutineContext().ensureActive()
                    val started = System.currentTimeMillis()
                    val result = try {
                        val req = Request.Builder()
                            .url(host)
                            .head()
                            .header("User-Agent", HttpClients.DEFAULT_UA)
                            .build()
                        client.newCall(req).execute().use { resp ->
                            val ms = System.currentTimeMillis() - started
                            val cf = resp.header("cf-mitigated")?.equals("challenge", true) == true
                            if (cf || resp.code in listOf(401, 403, 429)) {
                                protectionSeen.set(true)
                            }
                            val note = when {
                                cf -> "Doğrulama gerekiyor (WAF)"
                                resp.code == 429 -> "İstek sınırı (429)"
                                else -> "HTTP ${resp.code} · hesap sınanmadı"
                            }
                            DnsReachabilityResult(host, ms, resp.code, cf || resp.code == 429, note)
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: Throwable) {
                        DnsReachabilityResult(host, null, null, false, "Erişim belirlenemedi")
                    }
                    onResult(result)
                }
            }
        }.awaitAll()
    }

    private enum class ProbeState { VALID, REJECTED, PROTECTED, TEMPORARY }
    private data class XtreamProbeOutcome(val state: ProbeState, val info: XtreamAccountInfo? = null)

    private suspend fun probeXtreamHost(
        host: String,
        username: String,
        password: String,
        timeoutMs: Long,
        customUserAgent: String = ""
    ): XtreamProbeOutcome = withContext(Dispatchers.IO) {
        val base = FirebaseDnsDirectory.canonicalPanelHost(host) ?: return@withContext XtreamProbeOutcome(ProbeState.TEMPORARY)
        val u = URLEncoder.encode(username, "UTF-8")
        val p = URLEncoder.encode(password, "UTF-8")
        val url = "$base/player_api.php?username=$u&password=$p"
        val client = clientWithTimeout(timeoutMs)
        try {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", customUserAgent.ifBlank { HttpClients.DEFAULT_UA })
                .header("Accept", "application/json")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                val cf = resp.header("cf-mitigated")?.equals("challenge", true) == true
                if (cf || resp.code in listOf(401, 403, 429)) {
                    return@withContext XtreamProbeOutcome(ProbeState.PROTECTED)
                }
                if (!resp.isSuccessful) {
                    return@withContext XtreamProbeOutcome(ProbeState.TEMPORARY)
                }
                val body = resp.body?.string().orEmpty()
                if (body.length > 1_048_576 || body.isBlank()) {
                    return@withContext XtreamProbeOutcome(ProbeState.TEMPORARY)
                }
                val root = SimpleJson.parse(body) as? Map<*, *>
                    ?: return@withContext XtreamProbeOutcome(ProbeState.TEMPORARY)
                val ui = root["user_info"] as? Map<*, *>
                    ?: return@withContext XtreamProbeOutcome(ProbeState.TEMPORARY)
                val authVal = ui["auth"]
                val isAuthTrue = when (authVal) {
                    is Number -> authVal.toInt() == 1
                    is String -> authVal == "1" || authVal.equals("true", true)
                    is Boolean -> authVal
                    else -> false
                }
                val isAuthFalse = when (authVal) {
                    is Number -> authVal.toInt() == 0
                    is String -> authVal == "0" || authVal.equals("false", true)
                    is Boolean -> !authVal
                    else -> false
                }
                if (isAuthFalse) return@withContext XtreamProbeOutcome(ProbeState.REJECTED)
                if (!isAuthTrue) return@withContext XtreamProbeOutcome(ProbeState.TEMPORARY)

                val status = (ui["status"] as? String)?.ifBlank { "Active" } ?: "Active"
                val expDate = ui["exp_date"]?.toString()?.takeUnless { it == "null" }.orEmpty()
                val createdAt = ui["created_at"]?.toString()?.takeUnless { it == "null" }.orEmpty()
                val maxConn = ui["max_connections"]?.toString()?.toIntOrNull() ?: 1
                val activeConn = ui["active_cons"]?.toString()?.toIntOrNull() ?: 0
                val formats = (ui["allowed_output_formats"] as? List<*>)
                    ?.mapNotNull { it?.toString()?.takeIf { s -> s.isNotBlank() } }
                    .orEmpty()
                XtreamProbeOutcome(
                    ProbeState.VALID,
                    XtreamAccountInfo(status, expDate, createdAt, maxConn, activeConn, formats)
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            XtreamProbeOutcome(ProbeState.TEMPORARY)
        }
    }

    /**
     * Streaming JSON top-level object counter for Xtream array endpoints (`get_live_streams`,
     * `get_vod_streams`, `get_series`). Counts elements directly from Reader without loading
     * huge payloads into memory.
     */
    private fun countTopLevelJsonObjects(reader: java.io.Reader): Int? {
        val buf = CharArray(8192)
        var startedArray = false
        var depth = 0
        var inString = false
        var escaped = false
        var count = 0
        while (true) {
            val read = reader.read(buf)
            if (read <= 0) break
            for (i in 0 until read) {
                val c = buf[i]
                if (!startedArray) {
                    if (c.isWhitespace()) continue
                    if (c == '[') {
                        startedArray = true
                        continue
                    } else {
                        return null
                    }
                }
                if (inString) {
                    if (escaped) {
                        escaped = false
                    } else if (c == '\\') {
                        escaped = true
                    } else if (c == '"') {
                        inString = false
                    }
                    continue
                }
                when (c) {
                    '"' -> inString = true
                    '{' -> {
                        if (depth == 0) count++
                        depth++
                    }
                    '}' -> if (depth > 0) depth--
                    ']' -> if (depth == 0) return count
                }
            }
        }
        return if (startedArray) count else null
    }

    private suspend fun fetchQuickXtreamCounts(
        host: String,
        username: String,
        password: String,
        customUserAgent: String = "",
        timeoutMs: Long = 7_500L
    ): Triple<Int?, Int?, Int?> = coroutineScope {
        val base = FirebaseDnsDirectory.canonicalPanelHost(host) ?: return@coroutineScope Triple(null, null, null)
        val u = URLEncoder.encode(username, "UTF-8")
        val p = URLEncoder.encode(password, "UTF-8")
        val ua = customUserAgent.ifBlank { HttpClients.DEFAULT_UA }
        val client = clientWithTimeout(timeoutMs)

        suspend fun queryActionCount(action: String): Int? = withContext(Dispatchers.IO) {
            runCatching {
                val url = "$base/player_api.php?username=$u&password=$p&action=$action"
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", ua)
                    .header("Accept", "application/json")
                    .get()
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@runCatching null
                    val body = resp.body ?: return@runCatching null
                    body.charStream().buffered().use { reader ->
                        countTopLevelJsonObjects(reader)
                    }
                }
            }.getOrNull()
        }

        val liveDef = async { queryActionCount("get_live_streams") }
        val vodDef = async { queryActionCount("get_vod_streams") }
        val seriesDef = async { queryActionCount("get_series") }
        Triple(liveDef.await(), vodDef.await(), seriesDef.await())
    }

    /**
     * Single-account Xtream discovery across chosen Firebase panels/hosts.
     * Supports Code, Panel Directory (+ optional DNS filter), and Auto ("Paneli bilmiyorum").
     * Streams matches live via [onMatchFound] and enriches Live/VOD/Series counts via [onMatchUpdated].
     */
    suspend fun discoverSingleXtream(
        panels: List<DirectoryPanel>,
        username: String,
        password: String,
        speed: ScanSpeedProfile,
        isPaused: () -> Boolean = { false },
        onMatchFound: (XtreamDiscoveryMatch) -> Unit = {},
        onMatchUpdated: (XtreamDiscoveryMatch) -> Unit = {},
        onProgress: (DiscoveryProgress) -> Unit
    ): List<XtreamDiscoveryMatch> = coroutineScope {
        val cleanUser = username.trim()
        val cleanPass = password.trim()
        require(cleanUser.isNotEmpty() && cleanPass.isNotEmpty()) { "Kullanıcı adı ve şifre gereklidir." }

        data class Candidate(val panel: DirectoryPanel, val host: String)
        val candidates = mutableListOf<Candidate>()
        val seen = HashSet<String>()
        for (p in panels) {
            for (h in FirebaseDnsDirectory.validPanelHosts(p.hosts)) {
                val key = "${p.directoryKey}|${h.lowercase(Locale.US)}"
                if (seen.add(key)) candidates.add(Candidate(p, h))
            }
        }
        if (candidates.isEmpty()) throw IOException("Denenebilecek geçerli DNS adresi bulunamadı.")

        val total = candidates.size
        val panelTotal = candidates.map { it.panel.directoryKey }.distinct().size
        val tested = AtomicInteger(0)
        val panelRemaining = ConcurrentHashMap<String, AtomicInteger>()
        candidates.forEach { c ->
            panelRemaining.computeIfAbsent(c.panel.directoryKey) { AtomicInteger(0) }.incrementAndGet()
        }
        val panelTested = AtomicInteger(0)
        val protectedPanels = ConcurrentHashMap.newKeySet<String>()
        val matches = java.util.Collections.synchronizedList(mutableListOf<XtreamDiscoveryMatch>())
        val sem = Semaphore(speed.concurrency.coerceIn(1, 20))

        candidates.map { cand ->
            async(Dispatchers.IO) {
                while (isPaused()) {
                    currentCoroutineContext().ensureActive()
                    onProgress(
                        DiscoveryProgress(
                            tested = tested.get(),
                            total = total,
                            panelTested = panelTested.get(),
                            panelTotal = panelTotal,
                            found = matches.size,
                            currentLabel = "${cand.panel.panelName} (Duraklatıldı)",
                            isPaused = true
                        )
                    )
                    delay(250)
                }
                currentCoroutineContext().ensureActive()
                if (protectedPanels.contains(cand.panel.directoryKey)) {
                    val done = tested.incrementAndGet()
                    if (panelRemaining[cand.panel.directoryKey]?.decrementAndGet() == 0) panelTested.incrementAndGet()
                    onProgress(DiscoveryProgress(done, total, panelTested.get(), panelTotal, matches.size, cand.panel.panelName))
                    return@async
                }
                sem.withPermit {
                    if (protectedPanels.contains(cand.panel.directoryKey)) return@withPermit
                    currentCoroutineContext().ensureActive()
                    val outcome = probeXtreamHost(cand.host, cleanUser, cleanPass, speed.timeoutMs, cand.panel.userAgent)
                    if (outcome.state == ProbeState.PROTECTED) {
                        protectedPanels.add(cand.panel.directoryKey)
                    } else if (outcome.state == ProbeState.VALID && outcome.info != null) {
                        val initial = XtreamDiscoveryMatch(
                            panelName = cand.panel.panelName,
                            code = cand.panel.code,
                            server = cand.host,
                            sources = cand.panel.sources,
                            status = outcome.info.status,
                            expDate = outcome.info.expDate,
                            createdAt = outcome.info.createdAt,
                            maxConnections = outcome.info.maxConnections,
                            activeConnections = outcome.info.activeConnections,
                            userAgent = cand.panel.userAgent
                        )
                        matches.add(initial)
                        onMatchFound(initial)

                        // Fetch Kanal / Film / Dizi counts quickly for this valid account
                        val (liveC, vodC, seriesC) = runCatching {
                            fetchQuickXtreamCounts(cand.host, cleanUser, cleanPass, cand.panel.userAgent)
                        }.getOrDefault(Triple(null, null, null))
                        val enriched = initial.copy(
                            liveCount = liveC,
                            vodCount = vodC,
                            seriesCount = seriesC
                        )
                        synchronized(matches) {
                            val idx = matches.indexOfFirst {
                                it.panelName == initial.panelName && it.server.equals(initial.server, ignoreCase = true)
                            }
                            if (idx >= 0) matches[idx] = enriched
                        }
                        onMatchUpdated(enriched)
                    }
                    val done = tested.incrementAndGet()
                    if (panelRemaining[cand.panel.directoryKey]?.decrementAndGet() == 0) {
                        panelTested.incrementAndGet()
                    }
                    onProgress(
                        DiscoveryProgress(
                            tested = done,
                            total = total,
                            panelTested = panelTested.get(),
                            panelTotal = panelTotal,
                            found = matches.size,
                            currentLabel = cand.panel.panelName,
                            isPaused = false
                        )
                    )
                }
            }
        }.awaitAll()

        if (matches.isEmpty() && protectedPanels.isNotEmpty()) {
            throw IOException("Panel koruma/istek sınırı algılandı; denemeler güvenlik için durduruldu.")
        }
        matches.sortedWith(compareBy({ FirebaseDnsDirectory.panelNameKey(it.panelName) }, { it.server }))
    }

    /**
     * Single-account STB (MAG) discovery across chosen Firebase panels/hosts for ONE MAC address.
     * Supports Code, Panel Directory (+ optional DNS filter), and Single-MAC Auto discovery.
     * Streams matches live via [onMatchFound] and enriches Kanal/Film/Dizi counts via [onMatchUpdated].
     */
    suspend fun discoverSingleStb(
        panels: List<DirectoryPanel>,
        macAddress: String,
        profile: String = "MAG254",
        speed: ScanSpeedProfile,
        isPaused: () -> Boolean = { false },
        onMatchFound: (StbDiscoveryMatch) -> Unit = {},
        onMatchUpdated: (StbDiscoveryMatch) -> Unit = {},
        onProgress: (DiscoveryProgress) -> Unit
    ): List<StbDiscoveryMatch> = coroutineScope {
        val cleanMac = macAddress.trim().uppercase(Locale.US)
        require(cleanMac.length >= 17) { "Geçerli bir MAC adresi girin (örn: 00:1A:79:XX:XX:XX)." }

        data class Candidate(val panel: DirectoryPanel, val host: String)
        val candidates = mutableListOf<Candidate>()
        val seen = HashSet<String>()
        for (p in panels) {
            for (h in FirebaseDnsDirectory.validPanelHosts(p.hosts)) {
                val key = "${p.directoryKey}|${h.lowercase(Locale.US)}"
                if (seen.add(key)) candidates.add(Candidate(p, h))
            }
        }
        if (candidates.isEmpty()) throw IOException("Denenebilecek geçerli DNS adresi bulunamadı.")

        val total = candidates.size
        val panelTotal = candidates.map { it.panel.directoryKey }.distinct().size
        val tested = AtomicInteger(0)
        val panelRemaining = ConcurrentHashMap<String, AtomicInteger>()
        candidates.forEach { c ->
            panelRemaining.computeIfAbsent(c.panel.directoryKey) { AtomicInteger(0) }.incrementAndGet()
        }
        val panelTested = AtomicInteger(0)
        val protectedPanels = ConcurrentHashMap.newKeySet<String>()
        val matches = java.util.Collections.synchronizedList(mutableListOf<StbDiscoveryMatch>())
        // STB portals are stricter on rate limits; cap concurrency safely
        val sem = Semaphore(speed.concurrency.coerceIn(1, 8))

        candidates.map { cand ->
            async(Dispatchers.IO) {
                while (isPaused()) {
                    currentCoroutineContext().ensureActive()
                    onProgress(
                        DiscoveryProgress(
                            tested = tested.get(),
                            total = total,
                            panelTested = panelTested.get(),
                            panelTotal = panelTotal,
                            found = matches.size,
                            currentLabel = "${cand.panel.panelName} (Duraklatıldı)",
                            isPaused = true
                        )
                    )
                    delay(250)
                }
                currentCoroutineContext().ensureActive()
                if (protectedPanels.contains(cand.panel.directoryKey)) {
                    val done = tested.incrementAndGet()
                    if (panelRemaining[cand.panel.directoryKey]?.decrementAndGet() == 0) panelTested.incrementAndGet()
                    onProgress(DiscoveryProgress(done, total, panelTested.get(), panelTotal, matches.size, cand.panel.panelName))
                    return@async
                }
                sem.withPermit {
                    if (protectedPanels.contains(cand.panel.directoryKey)) return@withPermit
                    currentCoroutineContext().ensureActive()
                    runCatching {
                        StalkerClient.handshake(
                            portalInput = cand.host,
                            macInput = cleanMac,
                            preferredProfile = profile,
                            customUserAgent = cand.panel.userAgent
                        )
                    }.onSuccess { session ->
                        if (!session.accountStatus.equals("Blocked", ignoreCase = true)) {
                            val initial = StbDiscoveryMatch(
                                panelName = cand.panel.panelName,
                                code = cand.panel.code,
                                portalBase = cand.host,
                                resolvedEndpoint = session.portalEndpoint,
                                mac = session.mac,
                                profile = session.profile,
                                sources = cand.panel.sources,
                                expDate = session.expDate,
                                createdAt = session.createdAt,
                                userAgent = cand.panel.userAgent,
                                status = session.accountStatus.ifBlank { "Active" },
                                maxConnections = 1,
                                activeConnections = 0
                            )
                            matches.add(initial)
                            onMatchFound(initial)

                            val (liveC, vodC, seriesC) = runCatching {
                                StalkerClient.fetchQuickCatalogCounts(session, cand.panel.userAgent)
                            }.getOrDefault(Triple(null, null, null))
                            val enriched = initial.copy(
                                liveCount = liveC,
                                vodCount = vodC,
                                seriesCount = seriesC
                            )
                            synchronized(matches) {
                                val idx = matches.indexOfFirst {
                                    it.panelName == initial.panelName && it.portalBase.equals(initial.portalBase, ignoreCase = true)
                                }
                                if (idx >= 0) matches[idx] = enriched
                            }
                            onMatchUpdated(enriched)
                        }
                    }.onFailure { err ->
                        val msg = err.message.orEmpty()
                        if (msg.contains("HTTP 429")) {
                            protectedPanels.add(cand.panel.directoryKey)
                        }
                    }
                    val done = tested.incrementAndGet()
                    if (panelRemaining[cand.panel.directoryKey]?.decrementAndGet() == 0) {
                        panelTested.incrementAndGet()
                    }
                    onProgress(
                        DiscoveryProgress(
                            tested = done,
                            total = total,
                            panelTested = panelTested.get(),
                            panelTotal = panelTotal,
                            found = matches.size,
                            currentLabel = cand.panel.panelName,
                            isPaused = false
                        )
                    )
                }
            }
        }.awaitAll()

        if (matches.isEmpty() && protectedPanels.isNotEmpty()) {
            throw IOException("MAG portal koruma/istek sınırı algılandı; denemeler durduruldu.")
        }
        matches.sortedWith(compareBy({ FirebaseDnsDirectory.panelNameKey(it.panelName) }, { it.portalBase }))
    }

    /**
     * Fetches fresh DNS candidates + optional custom User-Agent for a bound panel
     * while strictly enforcing panel-name identity lock.
     */
    private suspend fun fetchFreshBoundInfo(binding: ServerCodeBinding): Pair<List<String>, String> = coroutineScope {
        val origins = binding.sources.ifEmpty {
            listOf(PanelOrigin(DirectorySource.SPLAYER, binding.codeSource, binding.panelName, binding.code.takeIf { it.isNotBlank() }))
        }
        val fetched = origins.map { origin ->
            async {
                runCatching {
                    resolvePanelRecordMetaNormalized(origin.baseUrl, origin.panelName)
                }.getOrDefault(emptyList<String>() to "")
            }
        }.awaitAll()

        val allHosts = FirebaseDnsDirectory.validPanelHosts(fetched.flatMap { it.first })
        val freshUa = fetched.firstOrNull { it.second.isNotBlank() }?.second ?: binding.effectiveUserAgent()
        if (allHosts.isNotEmpty()) return@coroutineScope allHosts to freshUa

        // Fallback: check code, but refuse switching if code now belongs to a different panel name!
        if (binding.code.isNotBlank()) {
            val currentName = runCatching { resolvePanelName(binding.codeSource, binding.code) }.getOrNull()
            if (!currentName.isNullOrBlank()) {
                if (FirebaseDnsDirectory.panelNameKey(currentName) != FirebaseDnsDirectory.panelNameKey(binding.panelName)) {
                    throw IOException("Sunucu kodu artık farklı bir panele ($currentName) ait; güvenlik için otomatik geçiş yapılmadı.")
                }
                val (hosts, ua) = runCatching { resolvePanelRecordMetaNormalized(binding.codeSource, currentName) }
                    .getOrDefault(emptyList<String>() to "")
                return@coroutineScope hosts to ua.ifBlank { freshUa }
            }
        }
        emptyList<String>() to freshUa
    }

    /**
     * Automatic DNS Self-Heal for Firebase-bound Xtream playlists.
     * - Demotes the just-failed [currentHost] so dead DNS is not tried first.
     * - Probes candidates in controlled parallel batches (concurrency = 4) for fast recovery across 100+ hosts.
     * - Never aborts the entire search on a single mirror's 401/403/429; skips that mirror and continues.
     * - Applies Firebase panel custom User-Agent when no explicit User-Agent header is configured.
     */
    suspend fun resolveBoundXtreamDns(
        binding: ServerCodeBinding,
        currentHost: String,
        username: String,
        password: String,
        customHeaders: Map<String, String> = emptyMap()
    ): SelfHealXtreamResult = coroutineScope {
        val (freshHosts, freshUa) = fetchFreshBoundInfo(binding)
        val ordered = FirebaseDnsDirectory.orderDnsSelfHealCandidates(
            binding = binding,
            freshDirectoryHosts = freshHosts,
            excludeDeadHost = currentHost
        ).ifEmpty { listOf(currentHost) }

        val effectiveHeaders = LinkedHashMap(customHeaders)
        if (freshUa.isNotBlank() && effectiveHeaders.keys.none { it.equals("User-Agent", ignoreCase = true) }) {
            effectiveHeaders["User-Agent"] = freshUa
        }

        var lastErr: Throwable? = null
        val batchSize = 4
        for (batch in ordered.chunked(batchSize)) {
            currentCoroutineContext().ensureActive()
            val outcomes = batch.map { candidate ->
                async(Dispatchers.IO) {
                    try {
                        val info = XtreamClient.authenticate(candidate, username, password, effectiveHeaders)
                        Result.success(candidate to info)
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (t: Throwable) {
                        Result.failure(t)
                    }
                }
            }.awaitAll()

            val firstSuccess = outcomes.firstNotNullOfOrNull { it.getOrNull() }
            if (firstSuccess != null) {
                val (candidate, info) = firstSuccess
                val updated = binding.copy(
                    preferredServer = candidate,
                    validatedHosts = (listOf(candidate) + binding.validatedHosts).distinctBy { it.lowercase(Locale.US) },
                    userAgent = freshUa.ifBlank { binding.userAgent }
                )
                val swapped = !FirebaseDnsDirectory.trimBase(candidate)
                    .equals(FirebaseDnsDirectory.trimBase(currentHost), ignoreCase = true)
                return@coroutineScope SelfHealXtreamResult(candidate, info, updated, swapped)
            }
            outcomes.forEach { res -> res.exceptionOrNull()?.let { lastErr = it } }
        }
        throw lastErr ?: IOException("Bağlı panelin güncel Firebase DNS adreslerinden hiçbiri yanıt vermedi.")
    }

    /**
     * Automatic DNS Self-Heal for Firebase-bound STB (MAG) playlists.
     * - Demotes failed [currentPortal].
     * - Probes candidates in parallel batches (concurrency = 3).
     * - Skips single-mirror 401/403/429 instead of aborting the whole list.
     * - Verifies real MAG account/categories (not just a bare handshake token).
     */
    suspend fun resolveBoundStbDns(
        binding: ServerCodeBinding,
        currentPortal: String,
        currentResolvedEndpoint: String,
        mac: String,
        profile: String
    ): SelfHealStbResult = coroutineScope {
        val (freshHosts, freshUa) = fetchFreshBoundInfo(binding)
        val orderedBases = FirebaseDnsDirectory.orderDnsSelfHealCandidates(
            binding = binding,
            freshDirectoryHosts = freshHosts,
            excludeDeadHost = currentPortal
        ).ifEmpty { listOf(currentPortal) }

        var lastErr: Throwable? = null
        val batchSize = 3
        for (batch in orderedBases.chunked(batchSize)) {
            currentCoroutineContext().ensureActive()
            val outcomes = batch.map { base ->
                async(Dispatchers.IO) {
                    val mappedEndpoint = if (currentResolvedEndpoint.isNotBlank()) {
                        FirebaseDnsDirectory.magDnsCandidate(base, currentResolvedEndpoint)
                    } else {
                        base
                    }
                    val targets = listOf(mappedEndpoint, base).distinct()
                    var localErr: Throwable? = null
                    for (target in targets) {
                        try {
                            val session = StalkerClient.handshake(
                                portalInput = target,
                                macInput = mac,
                                preferredProfile = profile,
                                customUserAgent = freshUa
                            )
                            if (session.accountStatus.equals("Blocked", ignoreCase = true)) {
                                localErr = IOException("MAG hesabı bu aynada engelli")
                                continue
                            }
                            // Verify real portal genres/profile beyond bare token handshake
                            val verify = StalkerClient.verifyAccountRich(
                                endpoint = session.portalEndpoint,
                                macInput = mac,
                                preferredProfile = session.profile,
                                fetchCategoryPreview = true,
                                resolveSampleLiveUrl = false,
                                customUserAgent = freshUa
                            )
                            if (verify.status == MagAccountStatus.VALID || verify.status == MagAccountStatus.PROBABLE) {
                                return@async Result.success(base to session)
                            }
                            localErr = IOException("MAG doğrulama başarısız: ${verify.status.label} (${verify.detail})")
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (t: Throwable) {
                            localErr = t
                        }
                    }
                    Result.failure(localErr ?: IOException("MAG hedef yanıt vermedi"))
                }
            }.awaitAll()

            val firstSuccess = outcomes.firstNotNullOfOrNull { it.getOrNull() }
            if (firstSuccess != null) {
                val (base, session) = firstSuccess
                val updated = binding.copy(
                    preferredServer = base,
                    validatedHosts = (listOf(base) + binding.validatedHosts).distinctBy { it.lowercase(Locale.US) },
                    userAgent = freshUa.ifBlank { binding.userAgent }
                )
                val swapped = !FirebaseDnsDirectory.trimBase(base)
                    .equals(FirebaseDnsDirectory.trimBase(currentPortal), ignoreCase = true)
                return@coroutineScope SelfHealStbResult(base, session, updated, swapped)
            }
            outcomes.forEach { res -> res.exceptionOrNull()?.let { lastErr = it } }
        }
        throw lastErr ?: IOException("Bağlı MAG panelinin güncel Firebase DNS adreslerinden hiçbiri yanıt vermedi.")
    }
}
