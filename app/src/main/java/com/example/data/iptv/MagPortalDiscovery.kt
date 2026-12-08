package com.example.data.iptv

import com.example.data.net.HttpClients
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.URI
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

enum class MagPortStatus { OPEN, UNKNOWN, CLOSED }

enum class MagCandidateKind(val label: String) {
    API("API Doğrulandı"),
    FINGERPRINT("Portal İzi"),
    PROTECTED("Korumalı / WAF")
}

data class MagDiscoveryCandidate(
    val id: String,
    val inputUrl: String,
    val endpoint: String,
    val origin: String,
    val port: Int,
    val kind: MagCandidateKind,
    val confidence: MagPortalConfidence,
    val family: MagPortalFamily,
    val resolvedBy: String,
    val evidence: List<MagEvidence>,
    val protection: MagProtectionSignal? = null
) {
    val score: Int get() = evidence.maxOfOrNull { it.weight } ?: 0
}

data class MagHostDiscoveryReport(
    val inputUrl: String,
    val hostname: String,
    val candidates: List<MagDiscoveryCandidate>,
    val bestPortal: ResolvedMagPortal?,
    val protection: MagProtectionSignal?,
    val openPorts: List<Int>,
    val wildcardPortCount: Int,
    val requestsUsed: Int,
    val elapsedMs: Long,
    val message: String
)

data class MagDiscoveryProgress(
    val host: String,
    val stage: String,
    val openPortsCount: Int = 0,
    val checkedPaths: Int = 0,
    val foundCandidates: Int = 0
)

/**
 * Credential-free, MAC-independent 2-stage MAG / Stalker / Ministra portal discovery engine:
 * Stage 0: DoH multi-IP failover & live IP pinning
 * Stage 1: Gate-free parallel 55+ port classification (OPEN / UNKNOWN / CLOSED — timeout is NEVER closed)
 * Stage 2: Path-first sweep across OPEN ports (fallback to UNKNOWN), soft-404 baseline,
 *          version.js / xpcom.common.js API unshift + 6s budget grant, wildcard-responder filtering,
 *          and WAF/Cloudflare/429 protection separation.
 */
object MagPortalDiscovery {

    private data class HttpFetchOutcome(
        val status: Int = 0,
        val finalUrl: String = "",
        val headers: Map<String, String> = emptyMap(),
        val body: String = "",
        val networkError: String = "",
        val isDefiniteClosed: Boolean = false,
        val isTimeout: Boolean = false
    )

    suspend fun discoverHost(
        rawPortalInput: String,
        scope: MagDiscoveryScope = MagDiscoveryScope.FALLBACK,
        budgetProfile: MagBudgetProfile = MagBudgetProfile.BALANCED,
        client: OkHttpClient = HttpClients.probeClient,
        rateGate: MagHostRateGate? = null,
        onCandidate: (suspend (MagDiscoveryCandidate) -> Unit)? = null,
        onProgress: (suspend (MagDiscoveryProgress) -> Unit)? = null
    ): MagHostDiscoveryReport = withContext(Dispatchers.IO) {
        val startedAt = System.currentTimeMillis()
        val normalized = HttpClients.normalizeBaseUrl(rawPortalInput)
        val parsedUri = runCatching { URI(normalized) }.getOrNull()
            ?: return@withContext MagHostDiscoveryReport(
                inputUrl = rawPortalInput,
                hostname = rawPortalInput,
                candidates = emptyList(),
                bestPortal = null,
                protection = null,
                openPorts = emptyList(),
                wildcardPortCount = 0,
                requestsUsed = 0,
                elapsedMs = 0L,
                message = "Geçersiz portal adresi"
            )

        val hostname = parsedUri.host.orEmpty().lowercase()
        if (hostname.isBlank()) {
            return@withContext MagHostDiscoveryReport(
                inputUrl = rawPortalInput,
                hostname = "",
                candidates = emptyList(),
                bestPortal = null,
                protection = null,
                openPorts = emptyList(),
                wildcardPortCount = 0,
                requestsUsed = 0,
                elapsedMs = 0L,
                message = "Portal sunucu adı boş"
            )
        }

        val budget = MagDiscoveryBudget(budgetProfile)
        val primaryScheme = (parsedUri.scheme ?: "http").lowercase()
        val explicitPort = parsedUri.port
        val defaultPort = if (primaryScheme == "https") 443 else 80
        val inputPort = if (explicitPort > 0) explicitPort else defaultPort

        onProgress?.invoke(MagDiscoveryProgress(hostname, "DoH çoklu-IP kontrol ediliyor…"))
        runCatching { MagHostFailover.ensureLivePin(normalized) }

        val candidatesByEndpoint = linkedMapOf<String, MagDiscoveryCandidate>()
        var bestPortal: ResolvedMagPortal? = null
        var hostProtection: MagProtectionSignal? = null
        val portFingerprints = ConcurrentHashMap<Int, MagResponseFingerprint>()

        suspend fun registerCandidate(cand: MagDiscoveryCandidate) {
            val existing = candidatesByEndpoint[cand.endpoint]
            if (existing == null || cand.score > existing.score) {
                candidatesByEndpoint[cand.endpoint] = cand
                onCandidate?.invoke(cand)
            }
            if (cand.kind != MagCandidateKind.PROTECTED && cand.confidence != MagPortalConfidence.NONE) {
                runCatching {
                    val resolved = MagEndpointRegistry.resolveMagPortal(
                        inputUrl = normalized,
                        endpoint = cand.endpoint,
                        kinds = cand.evidence.map { it.kind },
                        resolvedBy = cand.resolvedBy
                    )
                    bestPortal = MagEndpointRegistry.preferResolvedMagPortal(bestPortal, resolved)
                }
            }
        }

        // Fast-path: check entered URL & its immediate installation family first
        onProgress?.invoke(MagDiscoveryProgress(hostname, "Girilen adres ve kurulum ailesi deneniyor…"))
        val fastPathProt = probeOriginPaths(
            inputUrl = normalized,
            origin = MagEndpointRegistry.extractOrigin(parsedUri),
            port = inputPort,
            pathsToTry = buildPriorityPathsForOrigin(parsedUri.rawPath.orEmpty(), includeAllRegistered = scope != MagDiscoveryScope.EXACT),
            client = client,
            budget = budget,
            rateGate = rateGate,
            stopOnStrongApi = scope != MagDiscoveryScope.ALL,
            onFound = { registerCandidate(it) },
            onProtection = { hostProtection = it }
        )
        if (fastPathProt != null && hostProtection == null) hostProtection = fastPathProt

        // If EXACT scope or FALLBACK already verified strong API, return immediately
        val hasStrongApi = candidatesByEndpoint.values.any {
            it.kind == MagCandidateKind.API && (it.confidence == MagPortalConfidence.STRONG || it.confidence == MagPortalConfidence.VERIFIED)
        }
        if (scope == MagDiscoveryScope.EXACT || (scope == MagDiscoveryScope.FALLBACK && hasStrongApi)) {
            val list = candidatesByEndpoint.values.sortedByDescending { it.score }
            return@withContext MagHostDiscoveryReport(
                inputUrl = normalized,
                hostname = hostname,
                candidates = list,
                bestPortal = bestPortal,
                protection = hostProtection,
                openPorts = listOf(inputPort),
                wildcardPortCount = 0,
                requestsUsed = budget.used(),
                elapsedMs = System.currentTimeMillis() - startedAt,
                message = buildSummaryMessage(list, hostProtection, bestPortal)
            )
        }

        // Stage 1: Gate-free parallel port scan across 55+ priority ports
        val portsToScan = buildList {
            if (explicitPort > 0) add(explicitPort)
            MagEndpointRegistry.MAG_DISCOVERY_PORTS.forEach { p -> if (!contains(p)) add(p) }
        }
        onProgress?.invoke(MagDiscoveryProgress(hostname, "${portsToScan.size} port paralel yoklanıyor…"))
        val portStates = classifyPortsParallel(
            hostname = hostname,
            primaryScheme = primaryScheme,
            ports = portsToScan,
            client = client,
            budget = budget,
            fingerprintsOut = portFingerprints
        )

        val openPorts = portStates.filterValues { it == MagPortStatus.OPEN }.keys.toList()
        val unknownPorts = portStates.filterValues { it == MagPortStatus.UNKNOWN }.keys.toList()

        // Wildcard-responder detection: if 3+ open ports return identical non-empty body hash
        val wildcardHashes = portFingerprints.values
            .filter { it.length > 0 }
            .groupingBy { "${it.status}|${it.bodyHash}" }
            .eachCount()
            .filterValues { it >= 3 }
            .keys
        val wildcardPortCount = portFingerprints.values.count { "${it.status}|${it.bodyHash}" in wildcardHashes }
        val nonWildcardOpen = openPorts.filter { p ->
            val fp = portFingerprints[p]
            fp == null || "${fp.status}|${fp.bodyHash}" !in wildcardHashes
        }
        val orderedTargetPorts = (nonWildcardOpen + openPorts.filter { it !in nonWildcardOpen }).distinct()

        onProgress?.invoke(
            MagDiscoveryProgress(
                host = hostname,
                stage = "${openPorts.size} açık port bulundu, yollar taranıyor…",
                openPortsCount = openPorts.size,
                foundCandidates = candidatesByEndpoint.size
            )
        )

        // Stage 2A: Sweep OPEN ports first
        var checkedPaths = 0
        for (port in orderedTargetPorts) {
            currentCoroutineContext().ensureActive()
            if (budget.isExhausted()) break
            if (scope == MagDiscoveryScope.FALLBACK && candidatesByEndpoint.values.any { it.confidence == MagPortalConfidence.STRONG || it.confidence == MagPortalConfidence.VERIFIED }) {
                break
            }
            val scheme = schemeForPort(port, primaryScheme)
            val origin = buildOrigin(scheme, hostname, port)
            val portProt = probeOriginPaths(
                inputUrl = normalized,
                origin = origin,
                port = port,
                pathsToTry = buildPriorityPathsForOrigin(parsedUri.rawPath.orEmpty(), includeAllRegistered = true),
                client = client,
                budget = budget,
                rateGate = rateGate,
                stopOnStrongApi = scope != MagDiscoveryScope.ALL,
                onFound = { registerCandidate(it) },
                onProtection = { hostProtection = it }
            )
            checkedPaths++
            onProgress?.invoke(
                MagDiscoveryProgress(
                    host = hostname,
                    stage = "Port $port yolları kontrol edildi",
                    openPortsCount = openPorts.size,
                    checkedPaths = checkedPaths,
                    foundCandidates = candidatesByEndpoint.size
                )
            )
            if (portProt != null && hostProtection == null) hostProtection = portProt
        }

        // Stage 2B: Fallback to UNKNOWN ports (timeouts) only if no strong API yet
        if (candidatesByEndpoint.values.none { it.kind == MagCandidateKind.API } && !budget.isExhausted()) {
            for (port in unknownPorts.take(8)) {
                currentCoroutineContext().ensureActive()
                if (budget.isExhausted()) break
                val scheme = schemeForPort(port, primaryScheme)
                val origin = buildOrigin(scheme, hostname, port)
                probeOriginPaths(
                    inputUrl = normalized,
                    origin = origin,
                    port = port,
                    pathsToTry = listOf("/portal.php", "/c/", "/stalker_portal/server/load.php"),
                    client = client,
                    budget = budget,
                    rateGate = rateGate,
                    stopOnStrongApi = true,
                    onFound = { registerCandidate(it) },
                    onProtection = { hostProtection = it }
                )
                if (candidatesByEndpoint.values.any { it.kind == MagCandidateKind.API }) break
            }
        }

        val finalList = candidatesByEndpoint.values.sortedByDescending { it.score }
        MagHostDiscoveryReport(
            inputUrl = normalized,
            hostname = hostname,
            candidates = finalList,
            bestPortal = bestPortal,
            protection = hostProtection,
            openPorts = openPorts,
            wildcardPortCount = wildcardPortCount,
            requestsUsed = budget.used(),
            elapsedMs = System.currentTimeMillis() - startedAt,
            message = buildSummaryMessage(finalList, hostProtection, bestPortal)
        )
    }

    private suspend fun classifyPortsParallel(
        hostname: String,
        primaryScheme: String,
        ports: List<Int>,
        client: OkHttpClient,
        budget: MagDiscoveryBudget,
        fingerprintsOut: ConcurrentHashMap<Int, MagResponseFingerprint>
    ): Map<Int, MagPortStatus> = coroutineScope {
        val probeFastClient = client.newBuilder()
            .connectTimeout(2200, TimeUnit.MILLISECONDS)
            .readTimeout(2500, TimeUnit.MILLISECONDS)
            .followRedirects(false)
            .build()
        val sem = Semaphore(16)
        val results = ports.map { port ->
            async {
                sem.withPermit {
                    currentCoroutineContext().ensureActive()
                    if (budget.isExhausted()) return@withPermit port to MagPortStatus.UNKNOWN
                    val scheme = schemeForPort(port, primaryScheme)
                    val firstUrl = "${buildOrigin(scheme, hostname, port)}/c/"
                    var outcome = fetchPassive(firstUrl, probeFastClient, budget)
                    // 1-time scheme swap (http <-> https) if primary fails
                    if (outcome.status == 0 && !outcome.isDefiniteClosed && !budget.isExhausted()) {
                        val altScheme = if (scheme == "https") "http" else "https"
                        outcome = fetchPassive("${buildOrigin(altScheme, hostname, port)}/c/", probeFastClient, budget)
                    }
                    when {
                        outcome.status > 0 -> {
                            fingerprintsOut[port] = MagResponseFingerprinter.fingerprint(outcome.status, outcome.headers, outcome.body)
                            port to MagPortStatus.OPEN
                        }
                        outcome.isDefiniteClosed -> port to MagPortStatus.CLOSED
                        else -> port to MagPortStatus.UNKNOWN // Timeout is NEVER classified as CLOSED
                    }
                }
            }
        }.awaitAll()
        results.toMap()
    }

    private suspend fun probeOriginPaths(
        inputUrl: String,
        origin: String,
        port: Int,
        pathsToTry: List<String>,
        client: OkHttpClient,
        budget: MagDiscoveryBudget,
        rateGate: MagHostRateGate?,
        stopOnStrongApi: Boolean,
        onFound: suspend (MagDiscoveryCandidate) -> Unit,
        onProtection: (MagProtectionSignal) -> Unit
    ): MagProtectionSignal? {
        val queue = ArrayDeque<String>()
        val visited = hashSetOf<String>()
        pathsToTry.forEach { p ->
            val cleanPath = if (p.startsWith("/")) p else "/$p"
            queue.addLast(origin + cleanPath)
        }

        // Soft-404 baseline on random nonexistent path
        val soft404Fp = if (!budget.isExhausted()) {
            val baseOutcome = fetchPassive("$origin/__kzk_404_check_${System.nanoTime() and 0xFFFF}", client, budget, rateGate)
            if (baseOutcome.status in 200..299 && baseOutcome.body.isNotBlank()) {
                MagResponseFingerprinter.fingerprint(baseOutcome.status, baseOutcome.headers, baseOutcome.body)
            } else null
        } else null

        var detectedProtection: MagProtectionSignal? = null
        var jsGranted = false

        while (queue.isNotEmpty() && !budget.isExhausted()) {
            currentCoroutineContext().ensureActive()
            val url = queue.removeFirst()
            if (!visited.add(url)) continue

            val isPhp = url.substringBefore('?').endsWith(".php", ignoreCase = true)
            val probeUrl = if (isPhp) "$url?type=stb&action=handshake&token=&JsHttpRequest=1-xml" else url
            val outcome = fetchPassive(probeUrl, client, budget, rateGate)
            if (outcome.status == 0) continue

            // Check WAF / Cloudflare / 429 protection
            val prot = MagResponseFingerprinter.observeProtection(outcome.status, outcome.headers, outcome.body)
            if (prot != null) {
                detectedProtection = prot
                rateGate?.recordProtection(origin, prot)
                onProtection(prot)
                val install = MagEndpointRegistry.magInstallation(url)
                onFound(
                    MagDiscoveryCandidate(
                        id = "prot_${url.hashCode()}",
                        inputUrl = inputUrl,
                        endpoint = url,
                        origin = origin,
                        port = port,
                        kind = MagCandidateKind.PROTECTED,
                        confidence = MagPortalConfidence.WEAK,
                        family = install.family,
                        resolvedBy = "protection",
                        evidence = emptyList(),
                        protection = prot
                    )
                )
                continue
            }

            // Skip soft-404 identical matches
            if (soft404Fp != null && outcome.status == soft404Fp.status) {
                val fp = MagResponseFingerprinter.fingerprint(outcome.status, outcome.headers, outcome.body)
                if (fp.bodyHash == soft404Fp.bodyHash && fp.length == soft404Fp.length) continue
            }

            if (isPhp) {
                val apiEvidence = MagResponseFingerprinter.isStalkerApiEnvelope(outcome.body)
                if (apiEvidence.isNotEmpty()) {
                    val install = MagEndpointRegistry.magInstallation(url)
                    val evList = apiEvidence.map { MagEvidence(it, MagEndpointRegistry.magEvidenceWeight(it)) }
                    val conf = if (evList.any { it.weight >= 80 }) MagPortalConfidence.STRONG else MagPortalConfidence.FINGERPRINT
                    onFound(
                        MagDiscoveryCandidate(
                            id = "api_${url.hashCode()}",
                            inputUrl = inputUrl,
                            endpoint = url,
                            origin = origin,
                            port = port,
                            kind = MagCandidateKind.API,
                            confidence = conf,
                            family = install.family,
                            resolvedBy = "api",
                            evidence = evList
                        )
                    )
                    if (stopOnStrongApi && conf == MagPortalConfidence.STRONG) {
                        return detectedProtection
                    }
                }
            } else {
                // UI path: inspect HTML + version.js + xpcom.common.js
                val htmlHints = MagClientJsResolver.analyzeHtml(url, outcome.body)
                val combinedEvidence = htmlHints.evidenceKinds.toMutableList()
                val discoveredPhpUrls = linkedSetOf<String>()
                discoveredPhpUrls.addAll(htmlHints.sameOriginApiUrls)

                if (url.endsWith("/c/") || url.endsWith("/c") || htmlHints.evidenceKinds.isNotEmpty()) {
                    val (xpcomUrl, versionUrl) = MagEndpointRegistry.magClientAssetUrls(url)
                    if (!budget.isExhausted() && visited.add(versionUrl)) {
                        val verOut = fetchPassive(versionUrl, client, budget, rateGate)
                        if (verOut.status in 200..299 && verOut.body.isNotBlank()) {
                            val vh = MagClientJsResolver.analyzeVersionJs(versionUrl, verOut.body)
                            combinedEvidence.addAll(vh.evidenceKinds)
                            discoveredPhpUrls.addAll(vh.sameOriginApiUrls)
                        }
                    }
                    if (!budget.isExhausted() && visited.add(xpcomUrl)) {
                        val xpOut = fetchPassive(xpcomUrl, client, budget, rateGate)
                        if (xpOut.status in 200..299 && xpOut.body.isNotBlank()) {
                            val xh = MagClientJsResolver.analyzeXpcomJs(xpcomUrl, xpOut.body)
                            combinedEvidence.addAll(xh.evidenceKinds)
                            discoveredPhpUrls.addAll(xh.sameOriginApiUrls)
                        }
                    }
                }

                // Unshift discovered same-origin PHP API URLs to front of queue + grant +6s bonus budget
                if (discoveredPhpUrls.isNotEmpty()) {
                    if (!jsGranted) {
                        budget.grant(extraMs = 6_000L, extraRequests = 12)
                        jsGranted = true
                    }
                    discoveredPhpUrls.toList().asReversed().forEach { apiUrl ->
                        if (apiUrl !in visited) queue.addFirst(apiUrl)
                    }
                }

                if (combinedEvidence.isNotEmpty()) {
                    val install = MagEndpointRegistry.magInstallation(url)
                    val evList = combinedEvidence.distinct().map { MagEvidence(it, MagEndpointRegistry.magEvidenceWeight(it)) }
                    val bestFamilyApi = MagEndpointRegistry.magFamilyEndpoints(url)
                        .firstOrNull { it.endsWith(".php", true) } ?: "$origin/portal.php"
                    onFound(
                        MagDiscoveryCandidate(
                            id = "fp_${url.hashCode()}",
                            inputUrl = inputUrl,
                            endpoint = discoveredPhpUrls.firstOrNull() ?: bestFamilyApi,
                            origin = origin,
                            port = port,
                            kind = MagCandidateKind.FINGERPRINT,
                            confidence = MagPortalConfidence.FINGERPRINT,
                            family = install.family,
                            resolvedBy = if (combinedEvidence.any { it.contains("xpcom") }) "xpcom"
                            else if (combinedEvidence.any { it.contains("version") }) "version" else "html",
                            evidence = evList
                        )
                    )
                    // Enqueue family API paths immediately if not already visited
                    MagEndpointRegistry.magFamilyEndpoints(url)
                        .filter { it.endsWith(".php", true) && it !in visited }
                        .asReversed()
                        .forEach { queue.addFirst(it) }
                }
            }
        }
        return detectedProtection
    }

    private suspend fun fetchPassive(
        url: String,
        client: OkHttpClient,
        budget: MagDiscoveryBudget,
        rateGate: MagHostRateGate? = null
    ): HttpFetchOutcome {
        if (!budget.tryConsumeRequest()) return HttpFetchOutcome(networkError = "budget")
        rateGate?.awaitPermit(url)
        val (effectiveUrl, hostHeader) = MagHostFailover.applyPinToHttpRequest(url)
        val reqBuilder = Request.Builder()
            .url(effectiveUrl)
            .header("User-Agent", "Mozilla/5.0 (QtEmbedded; U; Linux; C) AppleWebKit/533.3 (KHTML, like Gecko) MAG200 stbapp ver: 2 rev: 250 Safari/533.3")
            .header("Accept", "*/*")
        if (!hostHeader.isNullOrBlank()) {
            reqBuilder.header("Host", hostHeader)
        }
        return try {
            client.newCall(reqBuilder.build()).execute().use { resp ->
                val headersMap = linkedMapOf<String, String>()
                resp.headers.names().forEach { name ->
                    resp.header(name)?.let { headersMap[name] = it }
                }
                val bodyBytes = resp.body?.source()?.let { src ->
                    src.request(MagResponseFingerprinter.MAX_INSPECT_BYTES.toLong())
                    val buf = src.buffer
                    val len = buf.size.coerceAtMost(MagResponseFingerprinter.MAX_INSPECT_BYTES.toLong())
                    buf.clone().readByteArray(len)
                } ?: ByteArray(0)
                val bodyText = String(bodyBytes, Charsets.UTF_8)
                if (resp.code == 429) {
                    rateGate?.record429(url, resp.header("Retry-After")?.toIntOrNull())
                } else if (resp.code in 200..399) {
                    rateGate?.recordSuccess(url)
                }
                HttpFetchOutcome(
                    status = resp.code,
                    finalUrl = resp.request.url.toString(),
                    headers = headersMap,
                    body = bodyText
                )
            }
        } catch (t: Throwable) {
            val definiteClosed = t is ConnectException || t is NoRouteToHostException || t is UnknownHostException
            val isTimeout = t is SocketTimeoutException
            HttpFetchOutcome(
                networkError = t.message ?: t.javaClass.simpleName,
                isDefiniteClosed = definiteClosed,
                isTimeout = isTimeout
            )
        }
    }

    private fun buildPriorityPathsForOrigin(userRawPath: String, includeAllRegistered: Boolean): List<String> {
        val out = linkedSetOf<String>()
        val cleanUser = userRawPath.trim()
        if (cleanUser.isNotBlank() && cleanUser != "/") {
            out.add(cleanUser)
            if (!cleanUser.endsWith(".php", true)) {
                val base = cleanUser.trimEnd('/').removeSuffix("/c")
                out.add("$base/c/")
                out.add("$base/portal.php")
                out.add("$base/server/load.php")
                out.add("$base/load.php")
            }
        }
        out.add("/c/")
        out.add("/portal.php")
        out.add("/stalker_portal/c/")
        out.add("/stalker_portal/server/load.php")
        if (includeAllRegistered) {
            MagEndpointRegistry.MAG_REGISTERED_DISCOVERY_PATHS.forEach { out.add(it) }
            MagEndpointRegistry.MAG_LEGACY_API_PATHS.forEach { out.add(it) }
        }
        return out.toList()
    }

    private fun schemeForPort(port: Int, primaryScheme: String): String = when (port) {
        443, 8443, 2053, 2083, 2087, 2096 -> "https"
        80, 8080, 8000, 2052, 2082, 2086, 2095, 25461, 8880 -> "http"
        else -> primaryScheme
    }

    private fun buildOrigin(scheme: String, hostname: String, port: Int): String {
        val defaultPort = if (scheme == "https") 443 else 80
        val portPart = if (port == defaultPort) "" else ":$port"
        return "$scheme://$hostname$portPart"
    }

    private fun buildSummaryMessage(
        candidates: List<MagDiscoveryCandidate>,
        protection: MagProtectionSignal?,
        best: ResolvedMagPortal?
    ): String = when {
        best != null && (best.confidence == MagPortalConfidence.STRONG || best.confidence == MagPortalConfidence.VERIFIED) ->
            "MAG API doğrulandı: ${best.endpoint} (${best.family.key})"
        candidates.any { it.kind == MagCandidateKind.FINGERPRINT } ->
            "${candidates.size} portal izi bulundu (seçilerek doğrulanabilir)"
        protection != null ->
            "Portal koruması algılandı: ${protection.detail}"
        else ->
            "Bu kapsamda MAG API doğrulanamadı. Portal adresini, portunu ve yolunu kontrol edin."
    }
}
