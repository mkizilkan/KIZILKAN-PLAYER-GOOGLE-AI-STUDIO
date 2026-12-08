package com.example.data.iptv

import java.net.URI
import java.text.Normalizer
import java.util.Locale

enum class DirectorySource(val key: String, val label: String) {
    SPLAYER("splayer", "Splayer"),
    MASTERIPTV("masteriptv", "MasterIPTV"),
    CUSTOM("custom", "Özel Kaynak");

    companion object {
        fun fromKey(k: String?): DirectorySource = entries.firstOrNull { it.key.equals(k, true) } ?: SPLAYER
    }
}

enum class DirectoryScope(val key: String, val label: String) {
    ALL("all", "Tüm Kaynaklar"),
    SPLAYER("splayer", "Splayer"),
    MASTERIPTV("masteriptv", "MasterIPTV")
}

enum class SingleDiscoveryMode(val key: String, val label: String) {
    CODE("code", "Kodum var"),
    DIRECTORY("directory", "Paneli biliyorum"),
    AUTO("auto", "Paneli bilmiyorum")
}

enum class StbAddMode(val key: String, val label: String) {
    MANUAL("manual", "Manuel Portal"),
    CODE("code", "Kodum var"),
    DIRECTORY("directory", "Paneli biliyorum"),
    AUTO("auto", "Tek MAC Otomatik")
}

enum class ScanSpeedProfile(
    val key: String,
    val label: String,
    val hint: String,
    val concurrency: Int,
    val timeoutMs: Long
) {
    VERY_SAFE("very_safe", "Çok Güvenli", "En uzun timeout", 2, 14_000L),
    SAFE("safe", "Güvenli", "Yavaş sunucuları kaçırmaz", 3, 12_000L),
    BALANCED("balanced", "Dengeli", "Önerilen", 6, 8_500L),
    FAST("fast", "Hızlı", "Yüksek paralellik", 12, 6_500L),
    TURBO("turbo", "Turbo", "En hızlı kontrollü tarama", 20, 5_000L)
}

data class PanelOrigin(
    val source: DirectorySource,
    val baseUrl: String,
    val panelName: String,
    val realCode: String? = null,
    val hosts: List<String> = emptyList(),
    val userAgent: String = "",
    val isClosed: Boolean = false,
    val logoUrl: String = "",
    val announcement: String = ""
)

data class DirectoryPanel(
    val panelName: String,
    val directoryKey: String,
    val code: String = "",
    val codes: List<String> = emptyList(),
    val hosts: List<String> = emptyList(),
    val sources: List<PanelOrigin> = emptyList(),
    val userAgent: String = "",
    val isClosed: Boolean = false,
    val logoUrl: String = "",
    val announcement: String = ""
)

data class DnsReachabilityResult(
    val host: String,
    val latencyMs: Long? = null,
    val httpStatus: Int? = null,
    val guarded: Boolean = false,
    val note: String = ""
)

data class XtreamDiscoveryMatch(
    val panelName: String,
    val code: String,
    val server: String,
    val sources: List<PanelOrigin>,
    val status: String,
    val expDate: String,
    val createdAt: String,
    val maxConnections: Int,
    val activeConnections: Int,
    val userAgent: String = "",
    val liveCount: Int? = null,
    val vodCount: Int? = null,
    val seriesCount: Int? = null
)

data class StbDiscoveryMatch(
    val panelName: String,
    val code: String,
    val portalBase: String,
    val resolvedEndpoint: String,
    val mac: String,
    val profile: String,
    val sources: List<PanelOrigin>,
    val expDate: String,
    val createdAt: String,
    val userAgent: String = "",
    val status: String = "Active",
    val maxConnections: Int = 1,
    val activeConnections: Int = 0,
    val liveCount: Int? = null,
    val vodCount: Int? = null,
    val seriesCount: Int? = null
)

data class DiscoveryProgress(
    val tested: Int = 0,
    val total: Int = 0,
    val panelTested: Int = 0,
    val panelTotal: Int = 0,
    val found: Int = 0,
    val currentLabel: String = "",
    val isPaused: Boolean = false
)

/**
 * Stored in PlaylistEntity.serverCodeSourcesJson (backward-compatible with legacy "[]").
 * Keeps exact panel identity, Firebase RTDB source origins, panel metadata (custom User-Agent),
 * and validated DNS history for automatic DNS Self-Heal on refresh.
 */
data class ServerCodeBinding(
    val panelName: String,
    val code: String = "",
    val codeSource: String = FirebaseDnsDirectory.DEFAULT_CODE_SOURCE,
    val sources: List<PanelOrigin> = emptyList(),
    val preferredServer: String = "",
    val validatedHosts: List<String> = emptyList(),
    val selectedHosts: List<String> = emptyList(),
    val autoResolve: Boolean = true,
    val allowDirectoryAlternatives: Boolean = true,
    val userAgent: String = "",
    val isClosed: Boolean = false,
    val logoUrl: String = "",
    val announcement: String = ""
) {
    fun effectiveUserAgent(): String =
        userAgent.trim().ifBlank { sources.firstOrNull { it.userAgent.isNotBlank() }?.userAgent?.trim().orEmpty() }

    fun toJson(): String {
        val sb = StringBuilder(256)
        sb.append("{")
        sb.append("\"v\":2,")
        sb.append("\"panelName\":").append(SimpleJson.quote(panelName)).append(",")
        sb.append("\"code\":").append(SimpleJson.quote(code)).append(",")
        sb.append("\"codeSource\":").append(SimpleJson.quote(codeSource)).append(",")
        sb.append("\"preferredServer\":").append(SimpleJson.quote(preferredServer)).append(",")
        sb.append("\"autoResolve\":").append(autoResolve).append(",")
        sb.append("\"allowDirectoryAlternatives\":").append(allowDirectoryAlternatives).append(",")
        if (userAgent.isNotBlank()) sb.append("\"userAgent\":").append(SimpleJson.quote(userAgent)).append(",")
        if (isClosed) sb.append("\"isClosed\":true,")
        if (logoUrl.isNotBlank()) sb.append("\"logoUrl\":").append(SimpleJson.quote(logoUrl)).append(",")
        if (announcement.isNotBlank()) sb.append("\"announcement\":").append(SimpleJson.quote(announcement)).append(",")
        sb.append("\"validatedHosts\":[").append(validatedHosts.joinToString(",") { SimpleJson.quote(it) }).append("],")
        sb.append("\"selectedHosts\":[").append(selectedHosts.joinToString(",") { SimpleJson.quote(it) }).append("],")
        sb.append("\"sources\":[")
        sources.forEachIndexed { idx, origin ->
            if (idx > 0) sb.append(",")
            sb.append("{")
            sb.append("\"source\":").append(SimpleJson.quote(origin.source.key)).append(",")
            sb.append("\"baseUrl\":").append(SimpleJson.quote(origin.baseUrl)).append(",")
            sb.append("\"panelName\":").append(SimpleJson.quote(origin.panelName)).append(",")
            sb.append("\"realCode\":").append(origin.realCode?.let { SimpleJson.quote(it) } ?: "null").append(",")
            if (origin.userAgent.isNotBlank()) sb.append("\"userAgent\":").append(SimpleJson.quote(origin.userAgent)).append(",")
            if (origin.isClosed) sb.append("\"isClosed\":true,")
            if (origin.logoUrl.isNotBlank()) sb.append("\"logoUrl\":").append(SimpleJson.quote(origin.logoUrl)).append(",")
            if (origin.announcement.isNotBlank()) sb.append("\"announcement\":").append(SimpleJson.quote(origin.announcement)).append(",")
            sb.append("\"hosts\":[").append(origin.hosts.joinToString(",") { SimpleJson.quote(it) }).append("]")
            sb.append("}")
        }
        sb.append("]}")
        return sb.toString()
    }

    companion object {
        fun fromJson(raw: String?): ServerCodeBinding? {
            val trimmed = raw?.trim().orEmpty()
            if (!trimmed.startsWith("{")) return null
            val obj = SimpleJson.parse(trimmed) as? Map<*, *> ?: return null
            val panelName = (obj["panelName"] as? String)?.trim().orEmpty()
            if (panelName.isBlank()) return null

            val sourcesList = (obj["sources"] as? List<*>)?.mapNotNull { entry ->
                val m = entry as? Map<*, *> ?: return@mapNotNull null
                val baseUrl = (m["baseUrl"] as? String)?.trim().orEmpty()
                val pName = (m["panelName"] as? String)?.trim().orEmpty().ifBlank { panelName }
                if (baseUrl.isBlank()) return@mapNotNull null
                PanelOrigin(
                    source = DirectorySource.fromKey(m["source"] as? String),
                    baseUrl = baseUrl,
                    panelName = pName,
                    realCode = (m["realCode"] as? String)?.takeIf { it.isNotBlank() },
                    hosts = (m["hosts"] as? List<*>)?.mapNotNull { it as? String } ?: emptyList(),
                    userAgent = (m["userAgent"] as? String)?.trim().orEmpty(),
                    isClosed = (m["isClosed"] as? Boolean) ?: false,
                    logoUrl = (m["logoUrl"] as? String)?.trim().orEmpty(),
                    announcement = (m["announcement"] as? String)?.trim().orEmpty()
                )
            } ?: emptyList()

            return ServerCodeBinding(
                panelName = panelName,
                code = (obj["code"] as? String)?.trim().orEmpty(),
                codeSource = (obj["codeSource"] as? String)?.trim().orEmpty()
                    .ifBlank { FirebaseDnsDirectory.DEFAULT_CODE_SOURCE },
                sources = sourcesList,
                preferredServer = (obj["preferredServer"] as? String)?.trim().orEmpty(),
                validatedHosts = (obj["validatedHosts"] as? List<*>)?.mapNotNull { it as? String } ?: emptyList(),
                selectedHosts = (obj["selectedHosts"] as? List<*>)?.mapNotNull { it as? String } ?: emptyList(),
                autoResolve = (obj["autoResolve"] as? Boolean) ?: true,
                allowDirectoryAlternatives = (obj["allowDirectoryAlternatives"] as? Boolean) ?: true,
                userAgent = (obj["userAgent"] as? String)?.trim().orEmpty(),
                isClosed = (obj["isClosed"] as? Boolean) ?: false,
                logoUrl = (obj["logoUrl"] as? String)?.trim().orEmpty(),
                announcement = (obj["announcement"] as? String)?.trim().orEmpty()
            )
        }
    }
}

/**
 * Pure-Kotlin domain logic for KIZILKAN v18.7.42 Firebase RTDB DNS Directory & DNS Self-Heal.
 * Zero Android dependencies so every parsing, merge, filter, and failover rule runs in JUnit4.
 */
object FirebaseDnsDirectory {
    const val DEFAULT_CODE_SOURCE = "https://splayer-747601f.asia-southeast1.firebasedatabase.app"
    const val MASTERIPTV_SOURCE = "https://masteriptv-61b16-default-rtdb.europe-west1.firebasedatabase.app"

    private val trLocale = Locale.forLanguageTag("tr-TR")
    private val sentinelWordRegex = Regex("""\b(?:removed|deleted|sentinel|undefined)\b""", RegexOption.IGNORE_CASE)
    private val sentinelTokenRegex = Regex("^(?:removed|deleted|sentinel|undefined|null)$", RegexOption.IGNORE_CASE)
    private val badCharsRegex = Regex("""[\\<>"']""")
    private val labelRegex = Regex("^[a-zA-Z0-9](?:[a-zA-Z0-9-]*[a-zA-Z0-9])?$")
    private val explicitPortRegex = Regex("""^[a-zA-Z]+://(?:\[[^\]]+]|[^/:?#]+):\d+(?:[/?#]|$)""")

    fun trimBase(url: String?): String = url?.trim()?.trimEnd('/').orEmpty()

    fun panelNameKey(value: String): String =
        Normalizer.normalize(value.trim(), Normalizer.Form.NFC).lowercase(trLocale)

    private fun readCleanMetaString(map: Map<*, *>, vararg keys: String): String {
        for (k in keys) {
            val raw = map[k]?.toString()?.trim().orEmpty()
            if (raw.isNotBlank() && !sentinelTokenRegex.matches(raw) && !raw.equals("none", true)) {
                return raw
            }
        }
        return ""
    }

    private fun readMetaBoolean(map: Map<*, *>, vararg keys: String): Boolean {
        for (k in keys) {
            val v = map[k] ?: continue
            when (v) {
                is Boolean -> return v
                is Number -> return v.toInt() != 0
                is String -> {
                    val s = v.trim().lowercase(Locale.US)
                    if (s == "true" || s == "1" || s == "yes") return true
                    if (s == "false" || s == "0" || s == "no") return false
                }
            }
        }
        return false
    }

    /**
     * Canonicalizes and validates a Firebase RTDB panel host entry:
     * - Strips accidental whitespace inside URLs (rescues whitespace-padded DNS entries)
     * - Strips query strings (?...) & /get.php / /player_api.php suffixes from full links
     * - Rejects sentinel words (removed/deleted/sentinel/undefined) on word boundaries and
     *   "null" only as a standalone value or whole domain label, so valid domains containing
     *   "null" as a substring pass.
     */
    fun canonicalPanelHost(raw: String?): String? {
        if (raw == null) return null
        var value = raw.trim().replace(Regex("\\s+"), "")
        if (value.isEmpty() || badCharsRegex.containsMatchIn(value) ||
            sentinelTokenRegex.matches(value) || sentinelWordRegex.containsMatchIn(value)
        ) {
            return null
        }
        // Strip query/fragment from full links entered by mistake (e.g. get.php?username=...)
        val qIdx = value.indexOf('?')
        if (qIdx >= 0) value = value.substring(0, qIdx)
        val fIdx = value.indexOf('#')
        if (fIdx >= 0) value = value.substring(0, fIdx)
        if (value.isEmpty() || sentinelTokenRegex.matches(value) || sentinelWordRegex.containsMatchIn(value)) {
            return null
        }

        if (Regex("^https?//", RegexOption.IGNORE_CASE).containsMatchIn(value)) {
            value = value.replaceFirst(Regex("^(https?)//", RegexOption.IGNORE_CASE), "$1://")
        }
        if (!Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://").containsMatchIn(value)) {
            value = "http://$value"
        }
        return runCatching {
            val uri = URI(value)
            val scheme = uri.scheme?.lowercase(Locale.US) ?: return null
            if (scheme != "http" && scheme != "https") return null
            if (!uri.userInfo.isNullOrEmpty()) return null
            val host = uri.host ?: return null
            if (sentinelTokenRegex.matches(host) || sentinelWordRegex.containsMatchIn(host)) return null
            val isIpv6 = host.startsWith("[") && host.endsWith("]")
            if (!isIpv6) {
                if (!host.contains(".")) return null
                val labels = host.split(".")
                if (labels.any { !labelRegex.matches(it) || sentinelTokenRegex.matches(it) }) return null
            }
            val portPart = if (uri.port > 0 && !((scheme == "http" && uri.port == 80) || (scheme == "https" && uri.port == 443))) {
                ":${uri.port}"
            } else {
                ""
            }
            var cleanPath = (uri.rawPath ?: "").trimEnd('/')
            if (cleanPath.endsWith("/get.php", ignoreCase = true) ||
                cleanPath.endsWith("/player_api.php", ignoreCase = true) ||
                cleanPath.endsWith("/xmltv.php", ignoreCase = true)
            ) {
                cleanPath = cleanPath.substringBeforeLast('/')
            }
            if (cleanPath.split('/').any { sentinelTokenRegex.matches(it) }) return null
            "$scheme://${host.lowercase(Locale.US)}$portPart$cleanPath"
        }.getOrNull()
    }

    fun validPanelHosts(values: Collection<String?>): List<String> =
        values.mapNotNull { canonicalPanelHost(it) }.distinct()

    /**
     * Parses Firebase RTDB REST JSON responses:
     * - codesJson: `{ "0001": "Panel Adı", ... }` (empty `{}` for MasterIPTV)
     * - serversJson: `{ "Panel Adı": { "Hosts": {...}, "user_agent": "...", "isClosed": false, ... }, ... }`
     */
    fun parseRtdbDirectoryJson(
        baseUrl: String,
        codesJson: String,
        serversJson: String
    ): List<DirectoryPanel> {
        val cleanBase = trimBase(baseUrl)
        val isMaster = cleanBase.equals(MASTERIPTV_SOURCE, ignoreCase = true)
        val sourceType = when {
            isMaster -> DirectorySource.MASTERIPTV
            cleanBase.equals(DEFAULT_CODE_SOURCE, ignoreCase = true) -> DirectorySource.SPLAYER
            else -> DirectorySource.CUSTOM
        }

        val codesByPanel = linkedMapOf<String, MutableList<String>>()
        if (!isMaster && codesJson.isNotBlank()) {
            val codesObj = SimpleJson.parse(codesJson) as? Map<*, *>
            codesObj?.forEach { (k, v) ->
                val code = (k as? String)?.trim().orEmpty()
                val pName = (v as? String)?.trim().orEmpty()
                if (code.isNotBlank() && pName.isNotBlank()) {
                    codesByPanel.getOrPut(pName) { mutableListOf() }.add(code)
                }
            }
        }

        val serversObj = SimpleJson.parse(serversJson) as? Map<*, *> ?: return emptyList()
        val out = mutableListOf<DirectoryPanel>()
        for ((keyObj, recObj) in serversObj) {
            val panelName = (keyObj as? String)?.trim().orEmpty()
            if (panelName.isBlank()) continue
            val recMap = recObj as? Map<*, *> ?: continue
            val hostsRaw = recMap["Hosts"] ?: recMap["hosts"] ?: continue
            val rawValues: List<String?> = when (hostsRaw) {
                is Map<*, *> -> hostsRaw.values.map { it as? String }
                is List<*> -> hostsRaw.map { it as? String }
                else -> emptyList()
            }
            val hosts = validPanelHosts(rawValues)
            if (hosts.isEmpty()) continue
            val userAgent = readCleanMetaString(recMap, "user_agent", "userAgent", "UserAgent", "User-Agent", "ua")
            val isClosed = readMetaBoolean(recMap, "isClosed", "is_closed", "closed")
            val logoUrl = readCleanMetaString(recMap, "logo", "Logo", "logoUrl", "icon")
            val announcement = readCleanMetaString(recMap, "announcement", "Announcement", "notice", "message")
            val realCodes = codesByPanel[panelName]?.distinct().orEmpty()
            val origins = (realCodes.ifEmpty { listOf(null) }).map { rc ->
                PanelOrigin(
                    source = sourceType,
                    baseUrl = cleanBase,
                    panelName = panelName,
                    realCode = rc,
                    hosts = hosts,
                    userAgent = userAgent,
                    isClosed = isClosed,
                    logoUrl = logoUrl,
                    announcement = announcement
                )
            }
            out.add(
                DirectoryPanel(
                    panelName = panelName,
                    directoryKey = panelNameKey(panelName),
                    code = realCodes.firstOrNull().orEmpty(),
                    codes = realCodes,
                    hosts = hosts,
                    sources = origins,
                    userAgent = userAgent,
                    isClosed = isClosed,
                    logoUrl = logoUrl,
                    announcement = announcement
                )
            )
        }
        return out.sortedWith(compareBy({ panelNameKey(it.panelName) }, { it.code }))
    }

    /**
     * Merges panels across Splayer + MasterIPTV (and custom sources) using normalized Turkish panel key.
     */
    fun mergeDirectory(items: List<DirectoryPanel>): List<DirectoryPanel> {
        val merged = linkedMapOf<String, DirectoryPanel>()
        for (item in items) {
            val key = item.directoryKey.ifBlank { panelNameKey(item.panelName) }
            val prev = merged[key]
            val codes = ((prev?.codes.orEmpty()) + item.codes + listOfNotNull(item.code.takeIf { it.isNotBlank() }))
                .distinct()
            val hosts = validPanelHosts(prev?.hosts.orEmpty() + item.hosts)
            if (hosts.isEmpty()) continue
            merged[key] = DirectoryPanel(
                panelName = prev?.panelName ?: item.panelName,
                directoryKey = key,
                code = codes.firstOrNull().orEmpty(),
                codes = codes,
                hosts = hosts,
                sources = prev?.sources.orEmpty() + item.sources,
                userAgent = prev?.userAgent?.ifBlank { item.userAgent } ?: item.userAgent,
                isClosed = if (prev != null) (prev.isClosed && item.isClosed) else item.isClosed,
                logoUrl = prev?.logoUrl?.ifBlank { item.logoUrl } ?: item.logoUrl,
                announcement = prev?.announcement?.ifBlank { item.announcement } ?: item.announcement
            )
        }
        return merged.values.sortedBy { panelNameKey(it.panelName) }
    }

    /**
     * Scope filter + multi-word Turkish search across panelName, codes, DNS hosts, and source labels.
     */
    fun filterDirectory(
        items: List<DirectoryPanel>,
        scope: DirectoryScope = DirectoryScope.ALL,
        query: String = ""
    ): List<DirectoryPanel> {
        val scoped = items.mapNotNull { item ->
            if (scope == DirectoryScope.ALL || item.sources.isEmpty()) {
                item
            } else {
                val want = if (scope == DirectoryScope.SPLAYER) DirectorySource.SPLAYER else DirectorySource.MASTERIPTV
                val filteredSources = item.sources.filter {
                    it.source == want || (want == DirectorySource.SPLAYER && it.source == DirectorySource.CUSTOM)
                }
                if (filteredSources.isEmpty()) return@mapNotNull null
                val hosts = validPanelHosts(filteredSources.flatMap { it.hosts })
                if (hosts.isEmpty()) return@mapNotNull null
                val codes = filteredSources.mapNotNull { it.realCode }.distinct()
                item.copy(
                    code = codes.firstOrNull().orEmpty(),
                    codes = codes,
                    hosts = hosts,
                    sources = filteredSources
                )
            }
        }
        val cleanQ = panelNameKey(query)
        if (cleanQ.isBlank()) return scoped
        val terms = cleanQ.split(Regex("\\s+")).filter { it.isNotBlank() }
        return scoped.filter { p ->
            val hay = buildString {
                append(p.panelName).append(' ')
                p.codes.forEach { append(it).append(' ') }
                p.hosts.forEach { append(it).append(' ') }
                p.sources.forEach { append(it.source.key).append(' ') }
            }.let { panelNameKey(it) }
            terms.all { hay.contains(it) }
        }
    }

    /**
     * DNS Self-Heal candidate ordering:
     * - If preferredServer is STILL in fresh Firebase directory -> try preferred first, then other fresh hosts.
     * - If preferredServer was REMOVED from Firebase -> try fresh Firebase hosts FIRST, old hosts only as fallback.
     * - If [excludeDeadHost] is supplied (the host that just failed), demote it to the end so dead DNS
     *   is never re-tried first during failover.
     * - Respects allowDirectoryAlternatives == false by constraining to selectedHosts.
     */
    fun orderDnsSelfHealCandidates(
        binding: ServerCodeBinding,
        freshDirectoryHosts: List<String>,
        excludeDeadHost: String = ""
    ): List<String> {
        val preferred = canonicalPanelHost(binding.preferredServer) ?: trimBase(binding.preferredServer).takeIf { it.isNotBlank() }
        val validated = binding.validatedHosts.mapNotNull { canonicalPanelHost(it) ?: trimBase(it).takeIf { s -> s.isNotBlank() } }
        val fresh = validPanelHosts(freshDirectoryHosts)
        val freshLower = fresh.map { it.lowercase(Locale.US) }.toSet()

        val preferredIsCurrent = preferred != null && freshLower.contains(preferred.lowercase(Locale.US))
        val currentOrdered = if (preferredIsCurrent) {
            listOf(preferred) + fresh.filterNot { it.equals(preferred, ignoreCase = true) }
        } else {
            fresh
        }
        val legacyFallbacks = (listOfNotNull(preferred) + validated)
            .filterNot { freshLower.contains(it.lowercase(Locale.US)) }

        val allowed: Set<String>? = if (!binding.allowDirectoryAlternatives && binding.selectedHosts.isNotEmpty()) {
            binding.selectedHosts.mapNotNull { canonicalPanelHost(it) ?: trimBase(it).takeIf { s -> s.isNotBlank() } }
                .map { it.lowercase(Locale.US) }
                .toSet()
        } else {
            null
        }

        val combined = (currentOrdered + legacyFallbacks).distinctBy { it.lowercase(Locale.US) }
        val filtered = if (allowed != null) {
            combined.filter { allowed.contains(it.lowercase(Locale.US)) }
        } else {
            combined
        }
        val deadNorm = (canonicalPanelHost(excludeDeadHost) ?: trimBase(excludeDeadHost)).lowercase(Locale.US)
        if (deadNorm.isBlank() || filtered.size <= 1) return filtered
        val others = filtered.filterNot { it.lowercase(Locale.US) == deadNorm }
        val deadItems = filtered.filter { it.lowercase(Locale.US) == deadNorm }
        return others + deadItems
    }

    /**
     * Exact panelDnsFailover.ts `magDnsCandidate(base, currentEndpoint)`:
     * Maps a fresh Firebase panel base DNS onto an existing Stalker portal's path and port
     * without triggering a broad port sweep.
     */
    fun magDnsCandidate(baseHost: String, currentEndpoint: String): String {
        val normBase = canonicalPanelHost(baseHost) ?: trimBase(baseHost)
        val normCurr = currentEndpoint.trim()
        return runCatching {
            val target = URI(normBase)
            val current = URI(normCurr)
            val hasExplicitPort = explicitPortRegex.containsMatchIn(normBase)
            val effectivePort = when {
                hasExplicitPort -> target.port
                target.port > 0 -> target.port
                current.port > 0 -> current.port
                else -> -1
            }
            val scheme = target.scheme?.lowercase(Locale.US) ?: "http"
            val host = target.host?.lowercase(Locale.US) ?: return normBase
            val portStr = if (effectivePort > 0 && !((scheme == "http" && effectivePort == 80) || (scheme == "https" && effectivePort == 443))) {
                ":$effectivePort"
            } else {
                ""
            }
            val path = (current.rawPath ?: "").trimEnd('/')
            "$scheme://$host$portStr$path"
        }.getOrDefault(normBase)
    }
}

/**
 * Compact pure-Kotlin RFC-8259 JSON parser & serializer (no org.json dependency -> pure-JVM JUnit4 safe).
 */
object SimpleJson {
    fun quote(value: String): String = buildString(value.length + 2) {
        append('"')
        for (ch in value) {
            when (ch) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (ch.code < 0x20) append("\\u%04x".format(ch.code)) else append(ch)
            }
        }
        append('"')
    }

    fun parse(text: String): Any? {
        val p = Parser(text)
        p.skipWs()
        if (p.eof()) return null
        return runCatching { p.readValue() }.getOrNull()
    }

    private class Parser(private val s: String) {
        private var i = 0
        fun eof() = i >= s.length
        fun skipWs() {
            while (i < s.length && s[i] <= ' ') i++
        }

        fun readValue(): Any? {
            skipWs()
            if (eof()) return null
            return when (s[i]) {
                '{' -> readObject()
                '[' -> readArray()
                '"' -> readString()
                't' -> { i += 4; true }
                'f' -> { i += 5; false }
                'n' -> { i += 4; null }
                else -> readNumber()
            }
        }

        private fun readObject(): Map<String, Any?> {
            val map = LinkedHashMap<String, Any?>()
            i++ // '{'
            skipWs()
            if (!eof() && s[i] == '}') { i++; return map }
            while (!eof()) {
                skipWs()
                val key = readString()
                skipWs()
                if (!eof() && s[i] == ':') i++
                val value = readValue()
                map[key] = value
                skipWs()
                if (!eof() && s[i] == ',') { i++; continue }
                if (!eof() && s[i] == '}') { i++; break }
                break
            }
            return map
        }

        private fun readArray(): List<Any?> {
            val list = ArrayList<Any?>()
            i++ // '['
            skipWs()
            if (!eof() && s[i] == ']') { i++; return list }
            while (!eof()) {
                list.add(readValue())
                skipWs()
                if (!eof() && s[i] == ',') { i++; continue }
                if (!eof() && s[i] == ']') { i++; break }
                break
            }
            return list
        }

        private fun readString(): String {
            val sb = StringBuilder()
            if (!eof() && s[i] == '"') i++
            while (!eof()) {
                val ch = s[i++]
                if (ch == '"') break
                if (ch == '\\' && !eof()) {
                    when (val esc = s[i++]) {
                        '"' -> sb.append('"')
                        '\\' -> sb.append('\\')
                        '/' -> sb.append('/')
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            if (i + 4 <= s.length) {
                                val hex = s.substring(i, i + 4)
                                i += 4
                                hex.toIntOrNull(16)?.let { sb.append(it.toChar()) }
                            }
                        }
                        else -> sb.append(esc)
                    }
                } else {
                    sb.append(ch)
                }
            }
            return sb.toString()
        }

        private fun readNumber(): Number {
            val start = i
            while (!eof() && s[i] in "-+0123456789.eE") i++
            val token = s.substring(start, i)
            return token.toLongOrNull() ?: token.toDoubleOrNull() ?: 0L
        }
    }
}
