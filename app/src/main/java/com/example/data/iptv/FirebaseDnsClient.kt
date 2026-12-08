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
    private const val DIRECTORY_TIMEOUT_MS = 9_000L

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

    private suspend fun fetchSingleSourceDirectory(
        context: Context,
        baseUrl: String,
        forceRefresh: Boolean
    ): List<DirectoryPanel> = withContext(Dispatchers.IO) {
        val cleanBase = FirebaseDnsDirectory.trimBase(baseUrl)
        if (cleanBase.isBlank()) return@withContext emptyList()
        val isMaster = cleanBase.equals(FirebaseDnsDirectory.MASTERIPTV_SOURCE, ignoreCase = true)
        val (codesFile, serversFile) = cacheFiles(context, cleanBase)

        val hasCache = serversFile.exists() && serversFile.length() > 2
        val fresh = hasCache && (System.currentTimeMillis() - serversFile.lastModified() <= CACHE_MAX_AGE_MS)

        if (!forceRefresh && fresh) {
            // Serve immediately from 24h cache and refresh atomically in background
            CoroutineScope(Dispatchers.IO).launch {
                runCatching {
                    val (cJson, sJson) = fetchSourceRemotePair(cleanBase, isMaster)
                    if (sJson.length > 2) {
                        codesFile.writeText(cJson)
                        serversFile.writeText(sJson)
                    }
                }
            }
            val cachedCodes = if (codesFile.exists()) codesFile.readText() else "{}"
            val cachedServers = serversFile.readText()
            val parsed = FirebaseDnsDirectory.parseRtdbDirectoryJson(cleanBase, cachedCodes, cachedServers)
            if (parsed.isNotEmpty()) return@withContext parsed
        }

        try {
            val (cJson, sJson) = fetchSourceRemotePair(cleanBase, isMaster)
            val parsed = FirebaseDnsDirectory.parseRtdbDirectoryJson(cleanBase, cJson, sJson)
            if (parsed.isNotEmpty()) {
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
                val parsed = FirebaseDnsDirectory.parseRtdbDirectoryJson(cleanBase, cachedCodes, serversFile.readText())
                if (parsed.isNotEmpty()) return@withContext parsed
            }
            throw t
        }
    }

    private suspend fun fetchSourceRemotePair(cleanBase: String, isMaster: Boolean): Pair<String, String> = coroutineScope {
        val codesDeferred = async {
            if (isMaster) "{}"
            else runCatching { getJsonText("$cleanBase/Master/zeroWebServers.json") }.getOrDefault("{}")
        }
        val serversDeferred = async {
            getJsonText("$cleanBase/Master/Servers.json")
        }
        codesDeferred.await() to serversDeferred.await()
    }

    /**
     * Fetches and merges Splayer (or custom URL) + MasterIPTV directories in parallel.
     */
    suspend fun fetchPanelDirectory(
        context: Context,
        customCodeSource: String = FirebaseDnsDirectory.DEFAULT_CODE_SOURCE,
        forceRefresh: Boolean = false
    ): List<DirectoryPanel> = coroutineScope {
        val primary = FirebaseDnsDirectory.trimBase(customCodeSource)
            .ifBlank { FirebaseDnsDirectory.DEFAULT_CODE_SOURCE }
        val sources = linkedSetOf(primary, FirebaseDnsDirectory.MASTERIPTV_SOURCE).toList()
        val deferreds = sources.map { src ->
            async { runCatching { fetchSingleSourceDirectory(context, src, forceRefresh) }.getOrNull() }
        }
        val allItems = deferreds.awaitAll().filterNotNull().flatten()
        if (allItems.isEmpty()) {
            throw IOException("Firebase panel kaynaklarına erişilemedi ve yerel önbellek bulunamadı.")
        }
        FirebaseDnsDirectory.mergeDirectory(allItems)
    }

    suspend fun resolvePanelName(baseUrl: String, code: String): String {
        val cleanBase = FirebaseDnsDirectory.trimBase(baseUrl).ifBlank { FirebaseDnsDirectory.DEFAULT_CODE_SOURCE }
        val cleanCode = code.trim()
        require(cleanCode.isNotEmpty()) { "Panel kodu boş." }
        val encoded = URLEncoder.encode(cleanCode, "UTF-8").replace("+", "%20")
        val raw = getJsonText("$cleanBase/Master/zeroWebServers/$encoded.json")
        val value = SimpleJson.parse(raw) as? String
        if (value.isNullOrBlank()) throw IOException("Panel kodu ($cleanCode) bulunamadı.")
        return value.trim()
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
            else -> emptyList()
        }
        val valid = FirebaseDnsDirectory.validPanelHosts(values)
        if (valid.isEmpty()) throw IOException("Panel için geçerli DNS adresi bulunamadı.")
        return valid
    }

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
        timeoutMs: Long
    ): XtreamProbeOutcome = withContext(Dispatchers.IO) {
        val base = FirebaseDnsDirectory.canonicalPanelHost(host) ?: return@withContext XtreamProbeOutcome(ProbeState.TEMPORARY)
        val u = URLEncoder.encode(username, "UTF-8")
        val p = URLEncoder.encode(password, "UTF-8")
        val url = "$base/player_api.php?username=$u&password=$p"
        val client = clientWithTimeout(timeoutMs)
        try {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", HttpClients.DEFAULT_UA)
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
     * Single-account Xtream discovery across chosen Firebase panels/hosts.
     * Supports Code, Panel Directory (+ optional DNS filter), and Auto ("Paneli bilmiyorum").
     * Never stops on first match in multi-host/multi-panel scans so user chooses exact subscription.
     */
    suspend fun discoverSingleXtream(
        panels: List<DirectoryPanel>,
        username: String,
        password: String,
        speed: ScanSpeedProfile,
        isPaused: () -> Boolean = { false },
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
                    val outcome = probeXtreamHost(cand.host, cleanUser, cleanPass, speed.timeoutMs)
                    if (outcome.state == ProbeState.PROTECTED) {
                        protectedPanels.add(cand.panel.directoryKey)
                    } else if (outcome.state == ProbeState.VALID && outcome.info != null) {
                        matches.add(
                            XtreamDiscoveryMatch(
                                panelName = cand.panel.panelName,
                                code = cand.panel.code,
                                server = cand.host,
                                sources = cand.panel.sources,
                                status = outcome.info.status,
                                expDate = outcome.info.expDate,
                                createdAt = outcome.info.createdAt,
                                maxConnections = outcome.info.maxConnections,
                                activeConnections = outcome.info.activeConnections
                            )
                        )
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
     */
    suspend fun discoverSingleStb(
        panels: List<DirectoryPanel>,
        macAddress: String,
        profile: String = "MAG254",
        speed: ScanSpeedProfile,
        isPaused: () -> Boolean = { false },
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
                        StalkerClient.handshake(cand.host, cleanMac, profile)
                    }.onSuccess { session ->
                        matches.add(
                            StbDiscoveryMatch(
                                panelName = cand.panel.panelName,
                                code = cand.panel.code,
                                portalBase = cand.host,
                                resolvedEndpoint = session.portalEndpoint,
                                mac = session.mac,
                                profile = session.profile,
                                sources = cand.panel.sources,
                                expDate = session.expDate,
                                createdAt = session.createdAt
                            )
                        )
                    }.onFailure { err ->
                        val msg = err.message.orEmpty()
                        if (msg.contains("HTTP 401") || msg.contains("HTTP 403") || msg.contains("HTTP 429")) {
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
     * Fetches fresh DNS candidates for a bound panel while strictly enforcing panel-name identity lock.
     */
    private suspend fun fetchFreshBoundHosts(binding: ServerCodeBinding): List<String> = coroutineScope {
        val origins = binding.sources.ifEmpty {
            listOf(PanelOrigin(DirectorySource.SPLAYER, binding.codeSource, binding.panelName, binding.code.takeIf { it.isNotBlank() }))
        }
        val fetched = origins.map { origin ->
            async { runCatching { resolveHosts(origin.baseUrl, origin.panelName) }.getOrDefault(emptyList()) }
        }.awaitAll().flatten()

        if (fetched.isNotEmpty()) return@coroutineScope FirebaseDnsDirectory.validPanelHosts(fetched)

        // Fallback: check code, but refuse switching if code now belongs to a different panel name!
        if (binding.code.isNotBlank()) {
            val currentName = runCatching { resolvePanelName(binding.codeSource, binding.code) }.getOrNull()
            if (!currentName.isNullOrBlank()) {
                if (FirebaseDnsDirectory.panelNameKey(currentName) != FirebaseDnsDirectory.panelNameKey(binding.panelName)) {
                    throw IOException("Sunucu kodu artık farklı bir panele ($currentName) ait; güvenlik için otomatik geçiş yapılmadı.")
                }
                return@coroutineScope runCatching { resolveHosts(binding.codeSource, currentName) }.getOrDefault(emptyList())
            }
        }
        emptyList()
    }

    /**
     * Automatic DNS Self-Heal for Firebase-bound Xtream playlists.
     */
    suspend fun resolveBoundXtreamDns(
        binding: ServerCodeBinding,
        currentHost: String,
        username: String,
        password: String,
        customHeaders: Map<String, String> = emptyMap()
    ): SelfHealXtreamResult {
        val freshHosts = fetchFreshBoundHosts(binding)
        val ordered = FirebaseDnsDirectory.orderDnsSelfHealCandidates(binding, freshHosts)
            .ifEmpty { listOf(currentHost) }

        var lastErr: Throwable? = null
        for (candidate in ordered) {
            currentCoroutineContext().ensureActive()
            try {
                val info = XtreamClient.authenticate(candidate, username, password, customHeaders)
                val updated = binding.copy(
                    preferredServer = candidate,
                    validatedHosts = (listOf(candidate) + binding.validatedHosts).distinctBy { it.lowercase(Locale.US) }
                )
                val swapped = !FirebaseDnsDirectory.trimBase(candidate)
                    .equals(FirebaseDnsDirectory.trimBase(currentHost), ignoreCase = true)
                return SelfHealXtreamResult(candidate, info, updated, swapped)
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                val msg = t.message.orEmpty()
                if (msg.contains("HTTP 401") || msg.contains("HTTP 403") || msg.contains("HTTP 429")) {
                    throw t
                }
                lastErr = t
            }
        }
        throw lastErr ?: IOException("Bağlı panelin güncel Firebase DNS adreslerinden hiçbiri yanıt vermedi.")
    }

    /**
     * Automatic DNS Self-Heal for Firebase-bound STB (MAG) playlists.
     */
    suspend fun resolveBoundStbDns(
        binding: ServerCodeBinding,
        currentPortal: String,
        currentResolvedEndpoint: String,
        mac: String,
        profile: String
    ): SelfHealStbResult {
        val freshHosts = fetchFreshBoundHosts(binding)
        val orderedBases = FirebaseDnsDirectory.orderDnsSelfHealCandidates(binding, freshHosts)
            .ifEmpty { listOf(currentPortal) }

        var lastErr: Throwable? = null
        for (base in orderedBases) {
            currentCoroutineContext().ensureActive()
            val mappedEndpoint = if (currentResolvedEndpoint.isNotBlank()) {
                FirebaseDnsDirectory.magDnsCandidate(base, currentResolvedEndpoint)
            } else {
                base
            }
            val targets = listOf(mappedEndpoint, base).distinct()
            for (target in targets) {
                try {
                    val session = StalkerClient.handshake(target, mac, profile)
                    val updated = binding.copy(
                        preferredServer = base,
                        validatedHosts = (listOf(base) + binding.validatedHosts).distinctBy { it.lowercase(Locale.US) }
                    )
                    val swapped = !FirebaseDnsDirectory.trimBase(base)
                        .equals(FirebaseDnsDirectory.trimBase(currentPortal), ignoreCase = true)
                    return SelfHealStbResult(base, session, updated, swapped)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    val msg = t.message.orEmpty()
                    if (msg.contains("HTTP 401") || msg.contains("HTTP 403") || msg.contains("HTTP 429")) {
                        throw t
                    }
                    lastErr = t
                }
            }
        }
        throw lastErr ?: IOException("Bağlı MAG panelinin güncel Firebase DNS adreslerinden hiçbiri yanıt vermedi.")
    }
}
