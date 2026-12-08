package com.example.data.iptv

import kotlinx.coroutines.delay
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Shared credential-free MAG / Stalker / Ministra endpoint registry,
 * evidence scoring, client JS asset parser, response fingerprinter,
 * protection observer, discovery budget, and per-host 429/WAF rate gate.
 */
enum class MagPortalFamily(val key: String) {
    CLASSIC("classic"),
    STALKER_PORTAL("stalker-portal"),
    MINISTRA("ministra"),
    C_SUBPATH("c-subpath"),
    UNKNOWN("unknown")
}

enum class MagPortalConfidence(val key: String, val label: String) {
    NONE("none", "Yok"),
    WEAK("weak", "Zayıf"),
    FINGERPRINT("fingerprint", "Portal İzi"),
    STRONG("strong", "Güçlü API"),
    VERIFIED("verified", "Doğrulandı")
}

enum class MagDiscoveryScope(val key: String, val label: String, val description: String) {
    EXACT("exact", "Yalnız Girilen", "Sadece girilen port ve kurulum ailesini kontrol eder"),
    FALLBACK("fallback", "Otomatik Yedekli", "Önce girilen adresi dener, çalışmazsa port ve yolları keşfeder"),
    ALL("all", "Kapsamlı Tara", "55+ port ve 14+ kayıtlı yolda tüm adayları keşfeder")
}

enum class MagBudgetProfile(val key: String, val label: String, val maxMs: Long, val maxRequests: Int) {
    FAST("fast", "Hızlı (12 sn)", 12_000L, 96),
    BALANCED("balanced", "Dengeli (25 sn)", 25_000L, 144),
    SLOW("slow", "Derin (40 sn)", 40_000L, 192)
}

data class MagEvidence(val kind: String, val weight: Int)

data class ResolvedMagPortal(
    val inputUrl: String,
    val origin: String,
    val uiPath: String,
    val apiPath: String,
    val endpoint: String,
    val family: MagPortalFamily,
    val confidence: MagPortalConfidence,
    val resolvedBy: String, // input, redirect, version, xpcom, html, api, handshake
    val evidence: List<MagEvidence>,
    val compatProfileId: String = "",
    val endpointLocked: Boolean = confidence == MagPortalConfidence.VERIFIED || confidence == MagPortalConfidence.STRONG,
    val discoveredAtMs: Long = System.currentTimeMillis()
) {
    val maxScore: Int get() = evidence.maxOfOrNull { it.weight } ?: 0
}

data class MagResponseFingerprint(
    val status: Int,
    val contentType: String,
    val length: Int,
    val bodyHash: String
)

data class MagProtectionSignal(
    val kind: String, // cloudflare, captcha, waf, rate-limit
    val status: Int,
    val retryAfterSec: Int? = null,
    val detail: String = ""
)

data class MagInstallationInfo(
    val origin: String,
    val base: String,
    val uiPath: String,
    val family: MagPortalFamily
)

data class MagRegistryEntry(
    val family: MagPortalFamily,
    val base: String,
    val ui: String,
    val api: List<String>
)

object MagEndpointRegistry {

    /** Priority-ordered 55+ port list matching v18.7.42 MAG discovery. */
    val MAG_DISCOVERY_PORTS: List<Int> = listOf(
        8080, 80, 443, 8000, 2082, 2052, 2086, 2095, 25461, 8880, 8888,
        2083, 2087, 2096, 2053, 8443,
        8081, 8082, 8083, 8084, 8085, 8086, 8087, 8088, 8089, 8090, 8095, 8096,
        8001, 8002, 8005, 8008, 8010, 8020,
        25462, 25463, 25464, 25465,
        2090, 2091, 2092, 2093, 2094,
        3000, 3001, 4000, 5000, 6000, 7000, 7080, 9000, 9080, 9090,
        81, 82, 83, 84, 85, 88, 89
    )

    val MAG_ENDPOINT_REGISTRY: List<MagRegistryEntry> = listOf(
        MagRegistryEntry(
            family = MagPortalFamily.CLASSIC,
            base = "",
            ui = "/c/",
            api = listOf("/portal.php", "/server/load.php", "/server/portal.php", "/load.php", "/c/portal.php", "/c/server/load.php")
        ),
        MagRegistryEntry(
            family = MagPortalFamily.STALKER_PORTAL,
            base = "/stalker_portal",
            ui = "/c/",
            api = listOf("/server/load.php", "/server/portal.php", "/portal.php")
        ),
        MagRegistryEntry(
            family = MagPortalFamily.MINISTRA,
            base = "/ministra",
            ui = "/c/",
            api = listOf("/portal.php", "/server/load.php", "/server/portal.php")
        ),
        MagRegistryEntry(
            family = MagPortalFamily.MINISTRA,
            base = "/ministra/portal",
            ui = "/c/",
            api = listOf("/portal.php", "/server/load.php")
        )
    )

    val MAG_REGISTERED_DISCOVERY_PATHS: List<String> = listOf(
        "/c/",
        "/portal.php",
        "/stalker_portal/c/",
        "/stalker_portal/server/load.php",
        "/stalker_portal/server/",
        "/stalker_portal/",
        "/server/load.php",
        "/portal/",
        "/load.php",
        "/c/portal.php",
        "/ministra/c/",
        "/ministra/portal/c/",
        "/ministra/portal/",
        "/ministra/"
    )

    val MAG_LEGACY_API_PATHS: List<String> = listOf(
        "/portal.php",
        "/load.php",
        "/stalker_portal/server/load.php",
        "/stalker_portal/server/portal.php",
        "/server/load.php",
        "/server/portal.php",
        "/c/portal.php"
    )

    fun extractOrigin(uri: URI): String {
        val scheme = (uri.scheme ?: "http").lowercase()
        val host = uri.host.orEmpty().lowercase()
        val defaultPort = if (scheme == "https") 443 else 80
        val portPart = if (uri.port > 0 && uri.port != defaultPort) ":${uri.port}" else ""
        return "$scheme://$host$portPart"
    }

    fun magInstallation(url: String): MagInstallationInfo {
        val uri = URI(url)
        val origin = extractOrigin(uri)
        var base = (uri.rawPath ?: "").trimEnd('/')
            .replace(Regex("""/[^/]+\.(?:php|html?|js)$""", RegexOption.IGNORE_CASE), "")
        base = base.replace(Regex("""/(?:c|server)$""", RegexOption.IGNORE_CASE), "")
        val known = MAG_ENDPOINT_REGISTRY.asReversed().firstOrNull { entry ->
            entry.base.isNotEmpty() && (base.equals(entry.base, true) || base.lowercase().endsWith(entry.base.lowercase()))
        }
        val family = known?.family ?: if (base.isNotEmpty()) MagPortalFamily.C_SUBPATH else MagPortalFamily.CLASSIC
        return MagInstallationInfo(
            origin = origin,
            base = base,
            uiPath = "$base/c/",
            family = family
        )
    }

    fun magFamilyEndpoints(url: String): List<String> {
        val uri = URI(url)
        val origin = extractOrigin(uri)
        val rawPath = uri.rawPath.orEmpty().ifBlank { "/" }
        if (rawPath.endsWith(".php", ignoreCase = true)) {
            return listOf(origin + rawPath)
        }
        val install = magInstallation(url)
        val reg = MAG_ENDPOINT_REGISTRY.firstOrNull { it.family == install.family } ?: MAG_ENDPOINT_REGISTRY.first()
        val paths = linkedSetOf<String>()
        paths.add(rawPath)
        paths.add(install.uiPath)
        paths.add("${install.base}/c/index.html")
        reg.api.forEach { paths.add(install.base + it) }
        return paths.map { origin + it }
    }

    fun magClientAssetUrls(url: String): Pair<String, String> {
        val install = magInstallation(url)
        val xpcom = install.origin + install.uiPath + "xpcom.common.js"
        val version = install.origin + install.uiPath + "version.js"
        return xpcom to version
    }

    /** HTTP 200 alone is never portal evidence (weight 0). */
    fun magEvidenceWeight(kind: String): Int = when {
        Regex("""handshake-token|discovered-by-handshake""").containsMatchIn(kind) -> 100
        Regex("""anonymous-stb-token|stb-field|api-envelope""").containsMatchIn(kind) -> 80
        Regex("""xpcom""").containsMatchIn(kind) -> 60
        Regex("""version-js""").containsMatchIn(kind) -> 35
        Regex("""brand|client-marker|api-link""").containsMatchIn(kind) -> 25
        Regex("""redirect""").containsMatchIn(kind) -> 15
        else -> 0
    }

    fun resolveMagPortal(
        inputUrl: String,
        endpoint: String,
        kinds: Collection<String>,
        resolvedBy: String = "input",
        compatProfileId: String = ""
    ): ResolvedMagPortal {
        val inputUri = URI(inputUrl)
        val endUri = URI(endpoint)
        val proto = (endUri.scheme ?: "").lowercase()
        require(proto == "http" || proto == "https") { "Geçersiz portal şeması" }
        require(endUri.userInfo.isNullOrEmpty() && inputUri.userInfo.isNullOrEmpty()) { "Kimlik bilgili URL reddedildi" }
        require(endUri.host.equals(inputUri.host, ignoreCase = true)) { "Farklı hosta yönlendirme reddedildi" }

        val install = magInstallation(endpoint)
        val evidence = kinds.distinct().map { MagEvidence(it, magEvidenceWeight(it)) }
        val score = evidence.maxOfOrNull { it.weight } ?: 0
        val confidence = when {
            score >= 100 -> MagPortalConfidence.VERIFIED
            score >= 80 -> MagPortalConfidence.STRONG
            score >= 25 -> MagPortalConfidence.FINGERPRINT
            score > 0 -> MagPortalConfidence.WEAK
            else -> MagPortalConfidence.NONE
        }
        val cleanEndpoint = extractOrigin(endUri) + (endUri.rawPath ?: "").trimEnd('/')
        return ResolvedMagPortal(
            inputUrl = extractOrigin(inputUri) + (inputUri.rawPath ?: ""),
            origin = extractOrigin(endUri),
            uiPath = install.uiPath,
            apiPath = endUri.rawPath ?: "",
            endpoint = cleanEndpoint,
            family = install.family,
            confidence = confidence,
            resolvedBy = resolvedBy,
            evidence = evidence,
            compatProfileId = compatProfileId,
            endpointLocked = confidence == MagPortalConfidence.VERIFIED || confidence == MagPortalConfidence.STRONG
        )
    }

    fun preferResolvedMagPortal(current: ResolvedMagPortal?, next: ResolvedMagPortal): ResolvedMagPortal {
        if (current == null) return next
        return if (next.maxScore > current.maxScore) next else current
    }
}

/**
 * Literal regex-based client JS asset resolver (never executes remote JS).
 * Extracts same-origin portal_path / portal_ip / .php endpoints from version.js & xpcom.common.js.
 */
object MagClientJsResolver {
    private val versionVarRegex = Regex("""(?i)\b(?:var|let|const)?\s*ver\s*=\s*['"]([^'"]{1,80})['"]""")
    private val portalPathRegex = Regex("""(?i)(?:portal_path|ajax_loader|server_path|portal_url)\s*[:=]\s*['"]([^'"]{1,180})['"]""")
    private val phpPathRegex = Regex("""['"]([./a-zA-Z0-9_-]{0,120}/?(?:portal|load|server/load|server/portal)\.php)['"]""")
    private val htmlApiLinkRegex = Regex("""(?i)(?:href|src|action)\s*=\s*['"]([^'"]*(?:xpcom\.common\.js|version\.js|portal\.php|server/load\.php|load\.php))['"]""")
    private val brandMarkerRegex = Regex("""(?i)(?:infomir|stalker_portal|ministra|mag25\d|stb_lang|gSTB|stb\.Set|xpcom\.common\.js)""")

    data class JsHintResult(
        val sameOriginApiUrls: List<String>,
        val evidenceKinds: List<String>
    )

    fun analyzeVersionJs(pageUrl: String, body: String): JsHintResult {
        val snippet = body.take(65_536)
        val evidence = mutableListOf<String>()
        if (versionVarRegex.containsMatchIn(snippet)) evidence.add("version-js")
        if (brandMarkerRegex.containsMatchIn(snippet)) evidence.add("brand-marker")
        val urls = extractSameOriginPhpUrls(pageUrl, snippet)
        if (urls.isNotEmpty()) evidence.add("version-js-api")
        return JsHintResult(urls, evidence.distinct())
    }

    fun analyzeXpcomJs(pageUrl: String, body: String): JsHintResult {
        val snippet = body.take(65_536)
        val evidence = mutableListOf<String>()
        if (snippet.contains("ajax_loader", ignoreCase = true) ||
            snippet.contains("load.php", ignoreCase = true) ||
            snippet.contains("portal.php", ignoreCase = true) ||
            snippet.contains("gSTB", ignoreCase = false)
        ) {
            evidence.add("xpcom-client")
        }
        val urls = extractSameOriginPhpUrls(pageUrl, snippet)
        if (urls.isNotEmpty()) evidence.add("xpcom-api-path")
        return JsHintResult(urls, evidence.distinct())
    }

    fun analyzeHtml(pageUrl: String, body: String): JsHintResult {
        val snippet = body.take(65_536)
        val evidence = mutableListOf<String>()
        if (brandMarkerRegex.containsMatchIn(snippet)) evidence.add("client-marker")
        val urls = linkedSetOf<String>()
        val baseUri = runCatching { URI(pageUrl) }.getOrNull() ?: return JsHintResult(emptyList(), evidence)
        val baseOrigin = MagEndpointRegistry.extractOrigin(baseUri)
        htmlApiLinkRegex.findAll(snippet).forEach { m ->
            val raw = m.groupValues[1].trim()
            if (raw.endsWith(".php", ignoreCase = true)) {
                resolveSameOrigin(baseUri, baseOrigin, raw)?.let {
                    urls.add(it)
                    evidence.add("api-link")
                }
            } else if (raw.contains("xpcom", true) || raw.contains("version.js", true)) {
                evidence.add("client-marker")
            }
        }
        extractSameOriginPhpUrls(pageUrl, snippet).forEach { urls.add(it) }
        return JsHintResult(urls.toList(), evidence.distinct())
    }

    fun extractSameOriginPhpUrls(pageUrl: String, snippet: String): List<String> {
        val baseUri = runCatching { URI(pageUrl) }.getOrNull() ?: return emptyList()
        val baseOrigin = MagEndpointRegistry.extractOrigin(baseUri)
        val out = linkedSetOf<String>()
        portalPathRegex.findAll(snippet).forEach { m ->
            val raw = m.groupValues[1].trim()
            if (raw.contains(".php", ignoreCase = true)) {
                resolveSameOrigin(baseUri, baseOrigin, raw)?.let { out.add(it) }
            }
        }
        phpPathRegex.findAll(snippet).forEach { m ->
            val raw = m.groupValues[1].trim()
            resolveSameOrigin(baseUri, baseOrigin, raw)?.let { out.add(it) }
        }
        return out.toList()
    }

    private fun resolveSameOrigin(baseUri: URI, baseOrigin: String, rawRef: String): String? {
        if (rawRef.isBlank() || rawRef.startsWith("javascript:", true) || rawRef.startsWith("data:", true)) return null
        val cleaned = rawRef.substringBefore('?').substringBefore('#').trim()
        val resolved = runCatching { baseUri.resolve(cleaned) }.getOrNull() ?: return null
        val scheme = (resolved.scheme ?: "").lowercase()
        if (scheme != "http" && scheme != "https") return null
        if (!resolved.host.equals(baseUri.host, ignoreCase = true)) return null
        if (resolved.userInfo != null) return null
        val resOrigin = MagEndpointRegistry.extractOrigin(resolved)
        if (!resOrigin.equals(baseOrigin, ignoreCase = true)) return null
        val path = resolved.rawPath.orEmpty()
        if (!path.endsWith(".php", ignoreCase = true)) return null
        return resOrigin + path
    }
}

object MagResponseFingerprinter {
    const val MAX_INSPECT_BYTES = 65_536

    fun fingerprint(status: Int, headers: Map<String, String>, body: String): MagResponseFingerprint {
        val text = body.take(MAX_INSPECT_BYTES).trim().replace(Regex("""\s+"""), " ")
        var hash = 2166136261L
        for (i in text.indices) {
            hash = hash xor text[i].code.toLong()
            hash = (hash * 16777619L) and 0xFFFFFFFFL
        }
        val ct = headers.entries.firstOrNull { it.key.equals("content-type", true) }
            ?.value?.substringBefore(';')?.trim()?.lowercase().orEmpty()
        return MagResponseFingerprint(
            status = status,
            contentType = ct,
            length = text.length,
            bodyHash = hash.toString(16)
        )
    }

    fun observeProtection(status: Int, headers: Map<String, String>, body: String): MagProtectionSignal? {
        val headerMap = headers.mapKeys { it.key.lowercase() }
        val retryAfter = headerMap["retry-after"]?.trim()?.toIntOrNull()
        if (status == 429) {
            return MagProtectionSignal("rate-limit", status, retryAfter, "HTTP 429 hız sınırı")
        }
        val cfMitigated = headerMap["cf-mitigated"].orEmpty()
        val server = headerMap["server"].orEmpty().lowercase()
        val snippet = body.take(8192).lowercase()
        if (cfMitigated.contains("challenge", true) ||
            snippet.contains("cf-browser-verification") ||
            snippet.contains("just a moment...") ||
            snippet.contains("attention required! | cloudflare") ||
            (status in setOf(403, 503) && server.contains("cloudflare") && snippet.contains("challenge"))
        ) {
            return MagProtectionSignal("cloudflare", status, retryAfter, "Cloudflare koruması (HTTP $status)")
        }
        if (snippet.contains("g-recaptcha") || snippet.contains("hcaptcha") || snippet.contains("turnstile") || snippet.contains("captcha")) {
            return MagProtectionSignal("captcha", status, retryAfter, "CAPTCHA doğrulaması (HTTP $status)")
        }
        if (status in setOf(403, 406, 451) && (
                snippet.contains("access denied") ||
                snippet.contains("mod_security") ||
                snippet.contains("sucuri") ||
                snippet.contains("ddos-guard") ||
                snippet.contains("web application firewall")
            )
        ) {
            return MagProtectionSignal("waf", status, retryAfter, "WAF engellemesi (HTTP $status)")
        }
        return null
    }

    fun isStalkerApiEnvelope(body: String): List<String> {
        val trimmed = body.trim()
        if (!trimmed.startsWith("{") && !trimmed.startsWith("[")) return emptyList()
        val evidence = mutableListOf<String>()
        if (Regex(""""js"\s*:\s*\{""").containsMatchIn(trimmed)) {
            evidence.add("api-envelope")
            if (Regex(""""token"\s*:\s*"[^"]+"""").containsMatchIn(trimmed)) {
                evidence.add("anonymous-stb-token")
            }
            if (Regex(""""(?:random|not_valid|mac|stb_type|cmd|phone|fname)"""").containsMatchIn(trimmed)) {
                evidence.add("stb-field")
            }
        } else if (Regex(""""js"\s*:\s*(?:false|true|\[\s*\])""").containsMatchIn(trimmed)) {
            evidence.add("api-envelope")
        }
        return evidence
    }
}

/** Shared discovery budget across a single host scan (thread-safe). */
class MagDiscoveryBudget(
    val profile: MagBudgetProfile = MagBudgetProfile.BALANCED,
    customMaxMs: Long? = null,
    customMaxRequests: Int? = null
) {
    private val startedAtMs = System.currentTimeMillis()
    private val deadlineMs = AtomicLong(startedAtMs + (customMaxMs ?: profile.maxMs))
    private val maxRequests = AtomicInteger(customMaxRequests ?: profile.maxRequests)
    private val usedRequests = AtomicInteger(0)

    fun remainingMs(): Long = (deadlineMs.get() - System.currentTimeMillis()).coerceAtLeast(0L)
    fun remainingRequests(): Int = (maxRequests.get() - usedRequests.get()).coerceAtLeast(0)
    fun used(): Int = usedRequests.get()

    fun isExhausted(): Boolean = remainingMs() <= 0L || remainingRequests() <= 0

    fun tryConsumeRequest(): Boolean {
        if (remainingMs() <= 0L) return false
        while (true) {
            val cur = usedRequests.get()
            if (cur >= maxRequests.get()) return false
            if (usedRequests.compareAndSet(cur, cur + 1)) return true
        }
    }

    /** Grant bonus budget when client JS (version.js/xpcom.common.js) reveals a real API path. */
    fun grant(extraMs: Long = 6_000L, extraRequests: Int = 12) {
        deadlineMs.addAndGet(extraMs.coerceIn(0L, 15_000L))
        maxRequests.addAndGet(extraRequests.coerceIn(0, 32))
    }
}

/**
 * Per-host rate-limit gate with 429 exponential backoff and WAF/Cloudflare halt state.
 */
class MagHostRateGate {
    private data class HostState(
        val nextAllowedAtMs: AtomicLong = AtomicLong(0L),
        val consecutive429: AtomicInteger = AtomicInteger(0),
        @Volatile var protectedSignal: MagProtectionSignal? = null
    )

    private val states = ConcurrentHashMap<String, HostState>()

    private fun keyOf(hostOrUrl: String): String {
        val lower = hostOrUrl.trim().lowercase()
        return runCatching {
            val uri = URI(if (lower.startsWith("http")) lower else "http://$lower")
            (uri.host ?: lower).lowercase()
        }.getOrDefault(lower)
    }

    fun protectionFor(hostOrUrl: String): MagProtectionSignal? = states[keyOf(hostOrUrl)]?.protectedSignal

    suspend fun awaitPermit(hostOrUrl: String) {
        val state = states.computeIfAbsent(keyOf(hostOrUrl)) { HostState() }
        val waitMs = state.nextAllowedAtMs.get() - System.currentTimeMillis()
        if (waitMs > 0L) {
            delay(waitMs.coerceAtMost(10_000L))
        }
    }

    fun recordSuccess(hostOrUrl: String) {
        states[keyOf(hostOrUrl)]?.consecutive429?.set(0)
    }

    fun record429(hostOrUrl: String, retryAfterSec: Int? = null): MagProtectionSignal {
        val state = states.computeIfAbsent(keyOf(hostOrUrl)) { HostState() }
        val strikes = state.consecutive429.incrementAndGet()
        val backoffMs = if (retryAfterSec != null && retryAfterSec > 0) {
            (retryAfterSec * 1000L).coerceAtMost(15_000L)
        } else {
            (500L shl (strikes - 1).coerceAtMost(4)).coerceAtMost(8_000L)
        }
        state.nextAllowedAtMs.set(System.currentTimeMillis() + backoffMs)
        val sig = MagProtectionSignal("rate-limit", 429, retryAfterSec, "HTTP 429 hız sınırı ($strikes. uyarı)")
        if (strikes >= 3) {
            state.protectedSignal = sig
        }
        return sig
    }

    fun recordProtection(hostOrUrl: String, signal: MagProtectionSignal) {
        val state = states.computeIfAbsent(keyOf(hostOrUrl)) { HostState() }
        if (signal.kind == "rate-limit") {
            record429(hostOrUrl, signal.retryAfterSec)
        } else {
            state.protectedSignal = signal
            state.nextAllowedAtMs.set(System.currentTimeMillis() + 10_000L)
        }
    }

    fun clear() = states.clear()
}
