package com.example.data.iptv

import java.net.IDN
import java.net.URI
import java.text.Normalizer
import java.util.Locale

enum class DirectorySource(val key: String, val label: String) {
    SPLAYER("splayer", "Splayer"),
    MASTERIPTV("masteriptv", "MasterIPTV"),
    PARTNER("partner", "Ek Kataloglar"),
    CUSTOM("custom", "Özel Kaynak");

    companion object {
        fun fromKey(k: String?): DirectorySource = entries.firstOrNull { it.key.equals(k, true) } ?: SPLAYER
    }
}

enum class DirectoryScope(val key: String, val label: String) {
    ALL("all", "Tüm Kaynaklar"),
    SPLAYER("splayer", "Splayer"),
    MASTERIPTV("masteriptv", "MasterIPTV"),
    CODED("coded", "Kodlular")
}

enum class SingleDiscoveryMode(val key: String, val label: String) {
    CODE("code", "Kodum var"),
    DIRECTORY("directory", "Paneli biliyorum"),
    AUTO("auto", "Paneli bilmiyorum")
}

enum class StbAddMode(val key: String, val label: String) {
    MANUAL("manual", "Manuel Portal / DNS:Port"),
    CODE("code", "Kodum var"),
    DIRECTORY("directory", "Paneli biliyorum"),
    AUTO("auto", "Paneli bilmiyorum (Tek MAC Otomatik)")
}

enum class BulkServerSourceMode(val key: String, val label: String) {
    CODE("code", "Sunucu Kodum Var"),
    DIRECTORY("directory", "Paneli Biliyorum"),
    UNKNOWN("unknown", "Paneli Bilmiyorum"),
    MANUAL("manual", "Manuel DNS:Port")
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
    val announcement: String = "",
    val displayName: String = "",
    val expireRaw: String = "",
    val isExpired: Boolean = false,
    val isUnlimitedExpire: Boolean = false,
    val defaultAndroidPlayer: String = "",
    val allowDownload: Boolean = false,
    val canSelectDns: Boolean? = null,
    val downloadUrl: String = "",
    val links: Map<String, String> = emptyMap(),
    val offersCount: Int = 0,
    val notificationsCount: Int = 0,
    val isZeroWeb: Boolean = false,
    val isWeb: Boolean = false,
    val hostsLimit: Int? = null,
    val themeColor: String = ""
) {
    fun effectiveTitle(): String = displayName.ifBlank { panelName }
}

data class DirectoryStatsSummary(
    val rawPanelCount: Int = 0,
    val skippedNoHostsCount: Int = 0,
    val uniquePanelCount: Int = 0,
    val mergedOverlapCount: Int = 0,
    val totalUniqueHostsCount: Int = 0,
    val customUaCount: Int = 0,
    val expiredPanelCount: Int = 0,
    val closedPanelCount: Int = 0,
    val codedPanelCount: Int = 0,
    val activeSourceCount: Int = 0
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
    const val PLAYER_FAEBA_SOURCE = "https://player-faeba-default-rtdb.europe-west1.firebasedatabase.app"
    const val VAR_PLAYER_SOURCE = "https://var-player-default-rtdb.europe-west1.firebasedatabase.app"
    const val CINEMA_CENTER_SOURCE = "https://cinema-center-c2106-default-rtdb.europe-west1.firebasedatabase.app"
    const val SHARK_SOURCE = "https://shark-fd0b8-default-rtdb.europe-west1.firebasedatabase.app"
    const val BELL_PRO_SOURCE = "https://bell-pro-default-rtdb.europe-west1.firebasedatabase.app"
    const val HULK_SOURCE = "https://hulk-iptv-default-rtdb.europe-west1.firebasedatabase.app"

    /**
     * Public sister Firebase RTDB catalogs in the SPlayer/MasterIPTV ecosystem sharing the
     * `/Master/Servers.json` schema. Merging these alongside Splayer + MasterIPTV brings
     * the unified directory to ~1,200+ unique panels and 1,100+ server codes.
     */
    val EXTRA_CATALOG_SOURCES: List<String> = listOf(
        PLAYER_FAEBA_SOURCE,
        VAR_PLAYER_SOURCE,
        CINEMA_CENTER_SOURCE,
        SHARK_SOURCE,
        BELL_PRO_SOURCE,
        HULK_SOURCE
    )

    fun isCodeKeyedSource(baseUrl: String): Boolean =
        trimBase(baseUrl).equals(PLAYER_FAEBA_SOURCE, ignoreCase = true)

    fun isPartnerCatalogSource(baseUrl: String): Boolean {
        val clean = trimBase(baseUrl)
        return EXTRA_CATALOG_SOURCES.any { it.equals(clean, ignoreCase = true) }
    }

    fun hasZeroWebServers(baseUrl: String): Boolean {
        val clean = trimBase(baseUrl)
        if (clean.equals(MASTERIPTV_SOURCE, ignoreCase = true)) return false
        if (isPartnerCatalogSource(clean)) return false
        return true
    }

    private val trLocale = Locale.forLanguageTag("tr-TR")
    private val sentinelWordRegex = Regex("""\b(?:removed|deleted|sentinel|undefined)\b""", RegexOption.IGNORE_CASE)
    private val sentinelTokenRegex = Regex("^(?:removed|deleted|sentinel|undefined|null)$", RegexOption.IGNORE_CASE)
    private val invisibleCharsRegex = Regex("[\\u200B-\\u200F\\u202A-\\u202E\\u2060\\uFEFF]")
    private val badCharsRegex = Regex("""[\\<>"']""")
    private val labelRegex = Regex("^[a-zA-Z0-9](?:[a-zA-Z0-9-]*[a-zA-Z0-9])?$")
    private val explicitPortRegex = Regex("""^[a-zA-Z]+://(?:\[[^\]]+]|[^/:?#]+):\d+(?:[/?#]|$)""")
    private val semicolonPortRegex = Regex(""":?([a-zA-Z0-9.-]+);(\d{1,5})(/|$)""")

    fun trimBase(url: String?): String = url?.trim()?.trimEnd('/').orEmpty()

    fun panelNameKey(value: String): String =
        Normalizer.normalize(value.trim(), Normalizer.Form.NFC).lowercase(trLocale)

    private fun readCleanMetaString(map: Map<*, *>?, vararg keys: String): String {
        if (map == null) return ""
        for (k in keys) {
            val raw = map[k]?.toString()?.trim().orEmpty()
            if (raw.isNotBlank() && !sentinelTokenRegex.matches(raw) && !raw.equals("none", true)) {
                return raw
            }
        }
        return ""
    }

    private fun readMetaBooleanNullable(map: Map<*, *>?, vararg keys: String): Boolean? {
        if (map == null) return null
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
        return null
    }

    private fun readMetaBoolean(map: Map<*, *>?, vararg keys: String): Boolean =
        readMetaBooleanNullable(map, *keys) ?: false

    fun extractRecordUserAgent(recMap: Map<*, *>): String {
        val infoMap = (recMap["Information"] ?: recMap["information"]) as? Map<*, *>
        return readCleanMetaString(infoMap, "user_agent", "userAgent", "UserAgent", "User-Agent", "ua")
            .ifBlank { readCleanMetaString(recMap, "user_agent", "userAgent", "UserAgent", "User-Agent", "ua") }
    }

    fun extractRecordIsClosed(recMap: Map<*, *>): Boolean {
        val infoMap = (recMap["Information"] ?: recMap["information"]) as? Map<*, *>
        return readMetaBooleanNullable(infoMap, "isClosed", "is_closed", "closed")
            ?: readMetaBoolean(recMap, "isClosed", "is_closed", "closed")
    }

    private val hexColorRegex = Regex("^#[0-9A-Fa-f]{6}$")

    /**
     * F1: Allows only http:// or https:// URLs with a valid host. Rejects javascript:, file:, data:, intent:.
     */
    fun sanitizeHttpUrl(raw: String?): String {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isBlank() || sentinelTokenRegex.matches(trimmed) || badCharsRegex.containsMatchIn(trimmed)) return ""
        return runCatching {
            val uri = URI(trimmed)
            val scheme = uri.scheme?.lowercase(Locale.ROOT).orEmpty()
            if (scheme != "http" && scheme != "https") return ""
            if (uri.host.isNullOrBlank()) return ""
            trimmed
        }.getOrDefault("")
    }

    /**
     * F1: Allows only http://, https://, or tg:// links (plus bare t.me / wa.me upgraded to https://).
     */
    fun sanitizeWebOrTgUrl(raw: String?): String {
        var trimmed = raw?.trim().orEmpty()
        if (trimmed.isBlank() || sentinelTokenRegex.matches(trimmed) || badCharsRegex.containsMatchIn(trimmed)) return ""
        val lower = trimmed.lowercase(Locale.ROOT)
        if (lower.startsWith("t.me/") || lower.startsWith("wa.me/") || lower.startsWith("www.")) {
            trimmed = "https://$trimmed"
        }
        return runCatching {
            val uri = URI(trimmed)
            val scheme = uri.scheme?.lowercase(Locale.ROOT).orEmpty()
            if (scheme == "http" || scheme == "https") {
                if (uri.host.isNullOrBlank()) return ""
                trimmed
            } else if (scheme == "tg") {
                if (uri.schemeSpecificPart.isNullOrBlank()) return ""
                trimmed
            } else {
                ""
            }
        }.getOrDefault("")
    }

    /**
     * F1/F7: Validates #RRGGBB hex color strings; returns empty string for invalid values.
     */
    fun sanitizeHexColor(raw: String?): String {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isBlank() || sentinelTokenRegex.matches(trimmed)) return ""
        val normalized = if (trimmed.length == 6 && trimmed.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) {
            "#$trimmed"
        } else {
            trimmed
        }
        return if (hexColorRegex.matches(normalized)) normalized.uppercase(Locale.ROOT) else ""
    }

    /**
     * F4: Finds hosts and optional custom User-Agent for [panelName] inside a full Master/Servers.json
     * payload using exact key match first, then Turkish-normalized panelNameKey match on the SAME panel only.
     */
    fun findHostsByNormalizedName(serversJson: String, panelName: String): Pair<List<String>, String> {
        val target = panelName.trim()
        if (target.isBlank() || serversJson.isBlank()) return emptyList<String>() to ""
        val serversObj = SimpleJson.parse(serversJson) as? Map<*, *> ?: return emptyList<String>() to ""
        val targetNorm = panelNameKey(target)

        fun extractFromRecord(recMap: Map<*, *>): Pair<List<String>, String> {
            val hostsRaw = recMap["Hosts"] ?: recMap["hosts"]
            val values: List<String?> = when (hostsRaw) {
                is Map<*, *> -> hostsRaw.values.map { it as? String }
                is List<*> -> hostsRaw.map { it as? String }
                is String -> listOf(hostsRaw)
                else -> emptyList()
            }
            return validPanelHosts(values) to extractRecordUserAgent(recMap)
        }

        val exact = serversObj[target] as? Map<*, *>
        if (exact != null) {
            val res = extractFromRecord(exact)
            if (res.first.isNotEmpty()) return res
        }
        for ((kObj, vObj) in serversObj) {
            val key = (kObj as? String)?.trim().orEmpty()
            val recMap = vObj as? Map<*, *> ?: continue
            val recName = readCleanMetaString(recMap, "Name", "name")
            if ((key.isNotBlank() && panelNameKey(key) == targetNorm) ||
                (recName.isNotBlank() && panelNameKey(recName) == targetNorm)
            ) {
                val res = extractFromRecord(recMap)
                if (res.first.isNotEmpty()) return res
            }
        }
        return emptyList<String>() to ""
    }

    private fun extractRecordLinks(recMap: Map<*, *>): Map<String, String> {
        val raw = (recMap["Links"] ?: recMap["links"]) as? Map<*, *> ?: return emptyMap()
        val out = linkedMapOf<String, String>()
        for ((k, v) in raw) {
            val label = k?.toString()?.trim().orEmpty()
            val cleanUrl = sanitizeWebOrTgUrl(v?.toString())
            if (label.isNotBlank() && cleanUrl.isNotBlank()) {
                out[label] = cleanUrl
            }
        }
        return out
    }

    private fun countContainerEntries(raw: Any?): Int = when (raw) {
        is Map<*, *> -> raw.size
        is List<*> -> raw.size
        is String -> if (raw.isNotBlank() && !sentinelTokenRegex.matches(raw.trim())) 1 else 0
        else -> 0
    }

    /**
     * Canonicalizes and validates a Firebase RTDB panel host entry:
     * - Strips invisible BiDi/BOM marks (e.g. \u200F) and accidental whitespace
     * - Fixes common RTDB typos (`https:/host`, `http//host`, `host;80`)
     * - Converts Unicode IDN domains (e.g. `.みんな`) to ASCII Punycode via IDN.toASCII
     * - Strips query strings (?...) & /get.php / /player_api.php suffixes from full links
     * - Rejects sentinel tokens (removed/deleted/sentinel/undefined/null) as whole values or
     *   whole domain labels without falsely blocking legitimate domains containing those words.
     */
    fun canonicalPanelHost(raw: String?): String? {
        if (raw == null) return null
        var value = raw
            .replace(invisibleCharsRegex, "")
            .trim()
            .replace(Regex("\\s+"), "")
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
        } else if (Regex("^https?:/[^/]", RegexOption.IGNORE_CASE).containsMatchIn(value)) {
            value = value.replaceFirst(Regex("^(https?):/", RegexOption.IGNORE_CASE), "$1://")
        }
        if (!Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://").containsMatchIn(value)) {
            value = "http://$value"
        }
        if (value.contains(';')) {
            value = value.replace(semicolonPortRegex, "$1:$2$3")
        }
        // Convert non-ASCII hostnames (IDN) to Punycode before java.net.URI parsing
        if (value.any { it.code > 127 }) {
            val schemeEnd = value.indexOf("://")
            if (schemeEnd > 0) {
                val schemePart = value.substring(0, schemeEnd + 3)
                val rest = value.substring(schemeEnd + 3)
                val pathIdx = rest.indexOf('/')
                val authority = if (pathIdx >= 0) rest.substring(0, pathIdx) else rest
                val tail = if (pathIdx >= 0) rest.substring(pathIdx) else ""
                val colonIdx = authority.lastIndexOf(':')
                val hostRaw = if (colonIdx > 0 && !authority.startsWith("[")) authority.substring(0, colonIdx) else authority
                val portRaw = if (colonIdx > 0 && !authority.startsWith("[")) authority.substring(colonIdx) else ""
                val asciiHost = runCatching { IDN.toASCII(hostRaw) }.getOrNull() ?: return null
                value = "$schemePart$asciiHost$portRaw$tail"
            }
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
                if (labels.size < 2) return null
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

    data class ParsedSourceResult(
        val panels: List<DirectoryPanel>,
        val rawCount: Int,
        val skippedNoHostsCount: Int
    )

    /**
     * Parses Firebase RTDB REST JSON responses:
     * - codesJson: `{ "0001": "Panel Adı", ... }` (empty `{}` for MasterIPTV)
     * - serversJson: `{ "Panel Adı": { "Hosts": {...}, "Information": { "user_agent": "...", "isClosed": "no", ... }, "expire": "...", "Links": {...}, ... } }`
     */
    fun parseRtdbDirectoryDetailed(
        baseUrl: String,
        codesJson: String,
        serversJson: String,
        nowMs: Long = System.currentTimeMillis()
    ): ParsedSourceResult {
        val cleanBase = trimBase(baseUrl)
        val isMaster = cleanBase.equals(MASTERIPTV_SOURCE, ignoreCase = true)
        val isCodeKeyed = isCodeKeyedSource(cleanBase)
        val isPartner = isPartnerCatalogSource(cleanBase)
        val sourceType = when {
            isMaster -> DirectorySource.MASTERIPTV
            cleanBase.equals(DEFAULT_CODE_SOURCE, ignoreCase = true) -> DirectorySource.SPLAYER
            isPartner -> DirectorySource.PARTNER
            else -> DirectorySource.CUSTOM
        }

        val codesByExact = linkedMapOf<String, MutableList<String>>()
        val codesByNorm = linkedMapOf<String, MutableList<String>>()
        if (!isMaster && !isPartner && codesJson.isNotBlank()) {
            val codesObj = SimpleJson.parse(codesJson) as? Map<*, *>
            codesObj?.forEach { (k, v) ->
                val code = (k as? String)?.trim().orEmpty()
                val pName = (v as? String)?.trim().orEmpty()
                if (code.isNotBlank() && pName.isNotBlank()) {
                    codesByExact.getOrPut(pName) { mutableListOf() }.add(code)
                    codesByNorm.getOrPut(panelNameKey(pName)) { mutableListOf() }.add(code)
                }
            }
        }

        val serversObj = SimpleJson.parse(serversJson) as? Map<*, *>
            ?: return ParsedSourceResult(emptyList(), 0, 0)
        val out = mutableListOf<DirectoryPanel>()
        var rawCount = 0
        var skippedNoHosts = 0
        for ((keyObj, recObj) in serversObj) {
            val rawKey = (keyObj as? String)?.trim().orEmpty()
            if (rawKey.isBlank()) continue
            val recMap = recObj as? Map<*, *> ?: continue
            rawCount++
            val hostsRaw = recMap["Hosts"] ?: recMap["hosts"]
            val rawValues: List<String?> = when (hostsRaw) {
                is Map<*, *> -> hostsRaw.values.map { it as? String }
                is List<*> -> hostsRaw.map { it as? String }
                is String -> listOf(hostsRaw)
                else -> emptyList()
            }
            val hosts = validPanelHosts(rawValues)
            if (hosts.isEmpty()) {
                skippedNoHosts++
                continue
            }
            val infoMap = (recMap["Information"] ?: recMap["information"]) as? Map<*, *>
            val userAgent = extractRecordUserAgent(recMap)
            val isClosed = extractRecordIsClosed(recMap)
            val nameField = readCleanMetaString(recMap, "Name", "name")
            // In code-keyed RTDBs (e.g. player-faeba), the RTDB key is the server code ("001", "7up")
            // and rec["Name"] is the real human-readable panel name ("Plus 4K", "7UP TV").
            val panelName = if (isCodeKeyed && nameField.isNotBlank()) nameField else rawKey
            val displayName = if (isCodeKeyed) "" else nameField
            val logoUrl = sanitizeHttpUrl(readCleanMetaString(recMap, "Icon", "icon", "logo", "Logo", "logoUrl"))
            val announcement = readCleanMetaString(infoMap, "message", "announcement", "notice")
                .ifBlank { readCleanMetaString(recMap, "announcement", "Announcement", "notice", "message") }
            val expireRaw = readCleanMetaString(recMap, "expire", "exprie", "expireDate", "exp_date")
                .ifBlank { readCleanMetaString(infoMap, "expire", "expireDate") }
            val isUnlimitedExpire = PlaylistExpiry.isUnlimited(expireRaw)
            val expireMs = if (isUnlimitedExpire) null else PlaylistExpiry.parseMs(expireRaw)
            val isExpired = expireMs != null && expireMs < nowMs
            val defaultAndroidPlayer = readCleanMetaString(recMap, "DefaultAndroidPlayer", "defaultAndroidPlayer")
            val allowDownload = readMetaBoolean(recMap, "allowDownload")
            val canSelectDns = readMetaBooleanNullable(infoMap, "can_select_dns", "canSelectDns")
            val downloadUrl = sanitizeHttpUrl(readCleanMetaString(infoMap, "Download", "download"))
            val links = extractRecordLinks(recMap)
            val offersCount = countContainerEntries(recMap["Offers"] ?: recMap["Offer"] ?: recMap["offers"])
            val notificationsCount = countContainerEntries(recMap["notifications"] ?: recMap["Notifications"])
            val isZeroWeb = readMetaBoolean(recMap, "isZeroWeb", "isZero")
            val isWeb = readMetaBoolean(recMap, "isWeb")
            val hostsLimit = recMap["hosts_limit"]?.toString()?.trim()?.toIntOrNull()
            val themeColor = sanitizeHexColor(
                readCleanMetaString(infoMap, "theme_color", "themeColor", "color", "primaryColor")
                    .ifBlank { readCleanMetaString(recMap, "theme_color", "themeColor", "Color", "color") }
            )

            val normKey = panelNameKey(panelName)
            val displayNormKey = if (displayName.isNotBlank()) panelNameKey(displayName) else ""
            val realCodes = (
                (if (isCodeKeyed) listOf(rawKey) else emptyList()) +
                    codesByExact[panelName].orEmpty() +
                    codesByNorm[normKey].orEmpty() +
                    (if (displayNormKey.isNotBlank()) codesByNorm[displayNormKey].orEmpty() else emptyList())
                ).distinct()

            val origins = (realCodes.ifEmpty { listOf(null) }).map { rc ->
                PanelOrigin(
                    source = sourceType,
                    baseUrl = cleanBase,
                    panelName = rawKey,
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
                    directoryKey = normKey,
                    code = realCodes.firstOrNull().orEmpty(),
                    codes = realCodes,
                    hosts = hosts,
                    sources = origins,
                    userAgent = userAgent,
                    isClosed = isClosed,
                    logoUrl = logoUrl,
                    announcement = announcement,
                    displayName = if (displayName.equals(panelName, ignoreCase = false)) "" else displayName,
                    expireRaw = expireRaw,
                    isExpired = isExpired,
                    isUnlimitedExpire = isUnlimitedExpire,
                    defaultAndroidPlayer = defaultAndroidPlayer,
                    allowDownload = allowDownload,
                    canSelectDns = canSelectDns,
                    downloadUrl = downloadUrl,
                    links = links,
                    offersCount = offersCount,
                    notificationsCount = notificationsCount,
                    isZeroWeb = isZeroWeb,
                    isWeb = isWeb,
                    hostsLimit = hostsLimit,
                    themeColor = themeColor
                )
            )
        }
        return ParsedSourceResult(
            panels = out.sortedWith(compareBy({ panelNameKey(it.panelName) }, { it.code })),
            rawCount = rawCount,
            skippedNoHostsCount = skippedNoHosts
        )
    }

    fun parseRtdbDirectoryJson(
        baseUrl: String,
        codesJson: String,
        serversJson: String
    ): List<DirectoryPanel> = parseRtdbDirectoryDetailed(baseUrl, codesJson, serversJson).panels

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
            val mergedLinks = LinkedHashMap<String, String>().apply {
                prev?.links?.let { putAll(it) }
                item.links.forEach { (lk, lv) -> if (!containsKey(lk)) put(lk, lv) }
            }
            val mergedUnlimited = (prev?.isUnlimitedExpire == true) || item.isUnlimitedExpire
            val mergedExpired = when {
                mergedUnlimited -> false
                prev == null -> item.isExpired
                prev.expireRaw.isNotBlank() && !prev.isExpired -> false
                item.expireRaw.isNotBlank() && !item.isExpired -> false
                else -> prev.isExpired || item.isExpired
            }
            val mergedExpireRaw = when {
                prev == null -> item.expireRaw
                prev.expireRaw.isNotBlank() && !prev.isExpired -> prev.expireRaw
                item.expireRaw.isNotBlank() && !item.isExpired -> item.expireRaw
                else -> prev.expireRaw.ifBlank { item.expireRaw }
            }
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
                announcement = prev?.announcement?.ifBlank { item.announcement } ?: item.announcement,
                displayName = prev?.displayName?.ifBlank { item.displayName } ?: item.displayName,
                expireRaw = mergedExpireRaw,
                isExpired = mergedExpired,
                isUnlimitedExpire = mergedUnlimited,
                defaultAndroidPlayer = prev?.defaultAndroidPlayer?.ifBlank { item.defaultAndroidPlayer }
                    ?: item.defaultAndroidPlayer,
                allowDownload = (prev?.allowDownload == true) || item.allowDownload,
                canSelectDns = prev?.canSelectDns ?: item.canSelectDns,
                downloadUrl = prev?.downloadUrl?.ifBlank { item.downloadUrl } ?: item.downloadUrl,
                links = mergedLinks,
                offersCount = maxOf(prev?.offersCount ?: 0, item.offersCount),
                notificationsCount = maxOf(prev?.notificationsCount ?: 0, item.notificationsCount),
                isZeroWeb = (prev?.isZeroWeb == true) || item.isZeroWeb,
                isWeb = (prev?.isWeb == true) || item.isWeb,
                hostsLimit = prev?.hostsLimit ?: item.hostsLimit,
                themeColor = prev?.themeColor?.ifBlank { item.themeColor } ?: item.themeColor
            )
        }
        return merged.values.sortedBy { panelNameKey(it.panelName) }
    }

    fun computeDirectoryStats(
        rawResults: List<ParsedSourceResult>,
        merged: List<DirectoryPanel>
    ): DirectoryStatsSummary {
        val rawTotal = rawResults.sumOf { it.rawCount }
        val skippedNoHosts = rawResults.sumOf { it.skippedNoHostsCount }
        val validRawTotal = rawResults.sumOf { it.panels.size }
        val overlap = (validRawTotal - merged.size).coerceAtLeast(0)
        return DirectoryStatsSummary(
            rawPanelCount = rawTotal,
            skippedNoHostsCount = skippedNoHosts,
            uniquePanelCount = merged.size,
            mergedOverlapCount = overlap,
            totalUniqueHostsCount = merged.sumOf { it.hosts.size },
            customUaCount = merged.count { it.userAgent.isNotBlank() },
            expiredPanelCount = merged.count { it.isExpired },
            closedPanelCount = merged.count { it.isClosed },
            codedPanelCount = merged.count { it.codes.isNotEmpty() },
            activeSourceCount = rawResults.count { it.panels.isNotEmpty() }
        )
    }

    /**
     * Scope filter + optional expired/custom-UA toggles + multi-word Turkish search across
     * panelName, displayName, codes, DNS hosts, userAgent, and source labels.
     */
    fun filterDirectory(
        items: List<DirectoryPanel>,
        scope: DirectoryScope = DirectoryScope.ALL,
        query: String = "",
        hideExpired: Boolean = false,
        onlyWithUserAgent: Boolean = false
    ): List<DirectoryPanel> {
        val scoped = items.mapNotNull { item ->
            if (hideExpired && item.isExpired) return@mapNotNull null
            if (onlyWithUserAgent && item.userAgent.isBlank()) return@mapNotNull null
            when (scope) {
                DirectoryScope.ALL -> item
                DirectoryScope.CODED -> if (item.codes.isNotEmpty()) item else null
                DirectoryScope.SPLAYER, DirectoryScope.MASTERIPTV -> {
                    if (item.sources.isEmpty()) return@mapNotNull item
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
        }
        val cleanQ = panelNameKey(query)
        if (cleanQ.isBlank()) return scoped
        val terms = cleanQ.split(Regex("\\s+")).filter { it.isNotBlank() }
        return scoped.filter { p ->
            val hay = buildString {
                append(p.panelName).append(' ')
                if (p.displayName.isNotBlank()) append(p.displayName).append(' ')
                p.codes.forEach { append(it).append(' ') }
                p.hosts.forEach { append(it).append(' ') }
                if (p.userAgent.isNotBlank()) append(p.userAgent).append(' ')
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
