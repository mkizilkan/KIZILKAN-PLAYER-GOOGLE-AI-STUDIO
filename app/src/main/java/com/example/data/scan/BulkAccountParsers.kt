package com.example.data.scan

import com.example.data.iptv.MagAccountStatus
import com.example.data.iptv.ServerCodeResolver
import com.example.data.net.HttpClients
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI

/**
 * Multi-format parsers and archive codecs matching v18.7.42 bulkAccounts.ts & magBulk.ts:
 * - MAC range generator (Start..End & Start+Count, 1024 MAC cap, 8192 Cartesian jobs cap)
 * - Rich Xtream bulk parser (JSON, CSV/TSV/semicolon/pipe with TR/EN headers,
 *   name|user|pass|host-or-code, host|user|pass, get.php/player_api.php,
 *   headerless user:pass combos for Firebase DNS lookup, KIZILKAN TXT archives)
 * - Human-readable + re-importable KIZILKAN TXT (Full & Masked) and JSON archive export/import
 */
object MacRangeGenerator {
    const val MAX_GENERATED_MACS = 1024
    const val MAX_BULK_MAG_JOBS = 8192

    private val macRegex = Regex("""(?i)\b([0-9a-f]{2}[:-]){5}[0-9a-f]{2}\b""")

    fun normalizeMac(raw: String): String? {
        val hex = raw.trim().uppercase().replace(Regex("""[^0-9A-F]"""), "")
        if (hex.length != 12) return null
        return hex.chunked(2).joinToString(":")
    }

    fun macToLong(mac: String): Long? {
        val norm = normalizeMac(mac) ?: return null
        return norm.replace(":", "").toLongOrNull(16)
    }

    fun longToMac(value: Long): String {
        val clamped = value and 0xFFFFFFFFFFFFL
        val hex = clamped.toString(16).uppercase().padStart(12, '0')
        return hex.chunked(2).joinToString(":")
    }

    fun extractMacsFromText(rawText: String, maxCount: Int = MAX_GENERATED_MACS): List<String> {
        val out = linkedSetOf<String>()
        macRegex.findAll(rawText).forEach { m ->
            normalizeMac(m.value)?.let { out.add(it) }
            if (out.size >= maxCount) return out.toList()
        }
        rawText.lineSequence().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.length == 12 && trimmed.all { it.isDigit() || it.uppercaseChar() in 'A'..'F' }) {
                normalizeMac(trimmed)?.let { out.add(it) }
            }
            if (out.size >= maxCount) return out.toList()
        }
        return out.toList()
    }

    fun generateByRange(startMac: String, endMac: String, maxCount: Int = MAX_GENERATED_MACS): Result<List<String>> {
        val start = macToLong(startMac)
            ?: return Result.failure(IllegalArgumentException("Başlangıç MAC geçersiz (örn: 00:1A:79:00:00:01)"))
        val end = macToLong(endMac)
            ?: return Result.failure(IllegalArgumentException("Bitiş MAC geçersiz (örn: 00:1A:79:00:00:50)"))
        if (end < start) {
            return Result.failure(IllegalArgumentException("Bitiş MAC adresi başlangıçtan küçük olamaz."))
        }
        val span = (end - start) + 1L
        val limit = maxCount.coerceIn(1, MAX_GENERATED_MACS)
        if (span > limit) {
            return Result.failure(IllegalArgumentException("MAC aralığı en fazla $limit adres üretebilir (istenen: $span)."))
        }
        return Result.success((0 until span.toInt()).map { i -> longToMac(start + i) })
    }

    fun generateByCount(startMac: String, count: Int, maxCount: Int = MAX_GENERATED_MACS): Result<List<String>> {
        val start = macToLong(startMac)
            ?: return Result.failure(IllegalArgumentException("Başlangıç MAC geçersiz (örn: 00:1A:79:00:00:01)"))
        val limit = maxCount.coerceIn(1, MAX_GENERATED_MACS)
        val safeCount = count.coerceIn(1, limit)
        return Result.success((0 until safeCount).map { i -> longToMac(start + i) })
    }

    fun extractPortalUrls(rawText: String): List<String> {
        val out = linkedSetOf<String>()
        rawText.lineSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() && !it.startsWith("#") && !it.startsWith("//") && !it.startsWith("===") }
            .forEach { line ->
                // Strip any inline MAC from a "portal MAC" line
                val withoutMac = macRegex.replace(line, " ").trim()
                val token = withoutMac
                    .removePrefix("Portal:").removePrefix("portal:").removePrefix("URL:").removePrefix("url:")
                    .trim()
                    .split(Regex("""[\s|,;]+"""))
                    .firstOrNull { tok -> tok.startsWith("http", true) || (tok.contains('.') && !tok.contains('@')) }
                if (!token.isNullOrBlank()) {
                    val norm = HttpClients.normalizeBaseUrl(token)
                    if (runCatching { URI(norm).host }.getOrNull()?.isNotBlank() == true) {
                        out.add(norm)
                    }
                }
            }
        return out.toList()
    }

    fun buildMagCartesianJobs(
        portals: List<String>,
        macs: List<String>,
        explicitPairs: List<Pair<String, String>> = emptyList(),
        maxJobs: Int = MAX_BULK_MAG_JOBS
    ): List<Pair<String, String>> {
        val out = linkedSetOf<Pair<String, String>>()
        explicitPairs.forEach { (p, m) ->
            val np = HttpClients.normalizeBaseUrl(p)
            val nm = normalizeMac(m)
            if (np.isNotBlank() && nm != null && out.size < maxJobs) {
                out.add(np to nm)
            }
        }
        val cleanPortals = portals.map { HttpClients.normalizeBaseUrl(it) }.filter { it.isNotBlank() }.distinct()
        val cleanMacs = macs.mapNotNull { normalizeMac(it) }.distinct()
        outer@ for (portal in cleanPortals) {
            for (mac in cleanMacs) {
                if (out.size >= maxJobs) break@outer
                out.add(portal to mac)
            }
        }
        return out.toList()
    }
}

data class XtreamBulkCandidate(
    val id: String,
    val displayName: String,
    val host: String, // empty when server must be resolved via Firebase DNS / panel code
    val username: String,
    val password: String,
    val panelCodeOrName: String = "",
    val sourceFormat: String = "line" // json, csv, pipe, url, combo, archive
) {
    val needsFirebaseLookup: Boolean get() = host.isBlank()
}

data class XtreamParseSummary(
    val candidates: List<XtreamBulkCandidate>,
    val directHostCount: Int,
    val firebaseLookupCount: Int,
    val skippedLines: Int
)

object XtreamBulkParser {
    private val userHeaders = setOf("user", "username", "kullanici", "kullanıcı", "kullanici_adi", "kullanıcı_adı", "login", "hesap")
    private val passHeaders = setOf("pass", "password", "sifre", "şifre", "parola", "pwd")
    private val hostHeaders = setOf("host", "server", "url", "dns", "sunucu", "adres", "portal", "server_url", "sunucu_adresi")
    private val nameHeaders = setOf("name", "ad", "title", "isim", "liste", "baslik", "başlık")
    private val codeHeaders = setOf("code", "kod", "panel", "panel_code", "panel_name", "sunucu_kodu", "panel_adi", "panel_adı")

    fun parse(rawText: String, maxEntries: Int = 5_000): XtreamParseSummary {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) return XtreamParseSummary(emptyList(), 0, 0, 0)

        // 1. JSON array or KIZILKAN JSON archive
        if (trimmed.startsWith("[") || trimmed.startsWith("{")) {
            val fromJson = parseJson(trimmed, maxEntries)
            if (fromJson.isNotEmpty()) return summarize(fromJson, 0)
        }

        // 2. KIZILKAN TXT archive (contains embedded JSON block or structured key/value blocks)
        if (trimmed.contains("KIZILKAN_ARCHIVE_JSON_BEGIN") || trimmed.contains("Sunucu:") && trimmed.contains("Kullanıcı:")) {
            val fromArchive = parseKizilkanTxtArchive(trimmed, maxEntries)
            if (fromArchive.isNotEmpty()) return summarize(fromArchive, 0)
        }

        val lines = trimmed.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") && !it.startsWith("//") }
            .toList()
        if (lines.isEmpty()) return XtreamParseSummary(emptyList(), 0, 0, 0)

        // 3. Headered CSV / TSV / semicolon / pipe table
        val delimiter = detectDelimiter(lines.first())
        if (delimiter != null) {
            val headerTokens = splitDelimited(lines.first(), delimiter).map { normalizeHeader(it) }
            val userIdx = headerTokens.indexOfFirst { it in userHeaders }
            val passIdx = headerTokens.indexOfFirst { it in passHeaders }
            if (userIdx >= 0 && passIdx >= 0) {
                val hostIdx = headerTokens.indexOfFirst { it in hostHeaders }
                val nameIdx = headerTokens.indexOfFirst { it in nameHeaders }
                val codeIdx = headerTokens.indexOfFirst { it in codeHeaders }
                val out = mutableListOf<XtreamBulkCandidate>()
                var skipped = 0
                lines.drop(1).forEachIndexed { idx, line ->
                    if (out.size >= maxEntries) return@forEachIndexed
                    val cols = splitDelimited(line, delimiter)
                    val user = cols.getOrNull(userIdx)?.trim().orEmpty()
                    val pass = cols.getOrNull(passIdx)?.trim().orEmpty()
                    if (user.isBlank() || pass.isBlank()) {
                        skipped++
                        return@forEachIndexed
                    }
                    val rawHostOrCode = cols.getOrNull(hostIdx)?.trim().orEmpty()
                    val explicitCode = cols.getOrNull(codeIdx)?.trim().orEmpty()
                    val (resolvedHost, resolvedCode) = classifyHostOrCode(rawHostOrCode, explicitCode)
                    val displayName = cols.getOrNull(nameIdx)?.trim().orEmpty()
                        .ifBlank { resolvedCode.ifBlank { user } }
                    out.add(
                        XtreamBulkCandidate(
                            id = "xt_${idx}_${user.hashCode()}",
                            displayName = displayName,
                            host = resolvedHost,
                            username = user,
                            password = pass,
                            panelCodeOrName = resolvedCode,
                            sourceFormat = "csv"
                        )
                    )
                }
                return summarize(deduplicate(out), skipped)
            }
        }

        // 4. Line-by-line flexible parser (URLs, pipe/tab/semicolon, user:pass@host, headerless user:pass)
        val out = mutableListOf<XtreamBulkCandidate>()
        var skipped = 0
        lines.forEachIndexed { idx, line ->
            if (out.size >= maxEntries) return@forEachIndexed
            val parsed = parseSingleLine(idx, line)
            if (parsed != null) out.add(parsed) else skipped++
        }
        return summarize(deduplicate(out), skipped)
    }

    private fun parseSingleLine(idx: Int, line: String): XtreamBulkCandidate? {
        // A. Xtream URL (get.php, player_api.php, xmltv.php, /m3u/user/pass)
        if (line.startsWith("http://", true) || line.startsWith("https://", true)) {
            val extracted = ServerCodeResolver.extractXtreamFromM3uUrl(line)
            if (extracted != null) {
                return XtreamBulkCandidate(
                    id = "xt_url_$idx",
                    displayName = extracted.displayName.ifBlank { extracted.username },
                    host = extracted.host,
                    username = extracted.username,
                    password = extracted.password,
                    sourceFormat = "url"
                )
            }
        }

        // B. user:pass@host
        if (line.contains('@') && !line.contains('|') && !line.contains(' ')) {
            val at = line.lastIndexOf('@')
            val left = line.substring(0, at)
            val right = line.substring(at + 1)
            val colon = left.indexOf(':')
            if (colon > 0 && right.contains('.')) {
                val u = left.substring(0, colon).trim()
                val p = left.substring(colon + 1).trim()
                if (u.isNotBlank() && p.isNotBlank()) {
                    return XtreamBulkCandidate(
                        id = "xt_at_$idx",
                        displayName = u,
                        host = HttpClients.normalizeBaseUrl(right),
                        username = u,
                        password = p,
                        sourceFormat = "combo"
                    )
                }
            }
        }

        // C. Pipe / tab / semicolon separated
        val delim = when {
            line.contains('|') -> '|'
            line.contains('\t') -> '\t'
            line.contains(';') -> ';'
            else -> null
        }
        if (delim != null) {
            val cols = line.split(delim).map { it.trim() }.filter { it.isNotEmpty() }
            if (cols.size >= 4) {
                // Format: name | user | pass | host-or-code  OR  host | user | pass | name
                return if (looksLikeHost(cols[0])) {
                    XtreamBulkCandidate(
                        id = "xt_p4a_$idx",
                        displayName = cols[3].ifBlank { cols[1] },
                        host = HttpClients.normalizeBaseUrl(cols[0]),
                        username = cols[1],
                        password = cols[2],
                        sourceFormat = "pipe"
                    )
                } else {
                    val (host, code) = classifyHostOrCode(cols[3], "")
                    XtreamBulkCandidate(
                        id = "xt_p4b_$idx",
                        displayName = cols[0].ifBlank { cols[1] },
                        host = host,
                        username = cols[1],
                        password = cols[2],
                        panelCodeOrName = code,
                        sourceFormat = "pipe"
                    )
                }
            }
            if (cols.size == 3) {
                return if (looksLikeHost(cols[0])) {
                    XtreamBulkCandidate(
                        id = "xt_p3a_$idx",
                        displayName = cols[1],
                        host = HttpClients.normalizeBaseUrl(cols[0]),
                        username = cols[1],
                        password = cols[2],
                        sourceFormat = "pipe"
                    )
                } else {
                    val (host, code) = classifyHostOrCode(cols[2], "")
                    if (host.isNotBlank() || code.isNotBlank()) {
                        XtreamBulkCandidate(
                            id = "xt_p3b_$idx",
                            displayName = cols[0],
                            host = host,
                            username = cols[0],
                            password = cols[1],
                            panelCodeOrName = code,
                            sourceFormat = "pipe"
                        )
                    } else null
                }
            }
            if (cols.size == 2) {
                return XtreamBulkCandidate(
                    id = "xt_p2_$idx",
                    displayName = cols[0],
                    host = "",
                    username = cols[0],
                    password = cols[1],
                    sourceFormat = "combo"
                )
            }
        }

        // D. Whitespace separated: host user pass
        val ws = line.split(Regex("""\s+""")).filter { it.isNotBlank() }
        if (ws.size >= 3 && looksLikeHost(ws[0])) {
            return XtreamBulkCandidate(
                id = "xt_ws_$idx",
                displayName = ws[1],
                host = HttpClients.normalizeBaseUrl(ws[0]),
                username = ws[1],
                password = ws[2],
                sourceFormat = "line"
            )
        }

        // E. Headerless combo: username:password (needs Firebase DNS / panel lookup)
        if (!line.startsWith("http", true) && line.count { it == ':' } == 1 && !line.contains(' ')) {
            val colon = line.indexOf(':')
            val u = line.substring(0, colon).trim()
            val p = line.substring(colon + 1).trim()
            if (u.isNotBlank() && p.isNotBlank()) {
                return XtreamBulkCandidate(
                    id = "xt_cb_$idx",
                    displayName = u,
                    host = "",
                    username = u,
                    password = p,
                    sourceFormat = "combo"
                )
            }
        }

        return null
    }

    private fun parseJson(raw: String, maxEntries: Int): List<XtreamBulkCandidate> {
        val arr: JSONArray = runCatching {
            if (raw.startsWith("[")) JSONArray(raw)
            else {
                val obj = JSONObject(raw)
                obj.optJSONArray("accounts")
                    ?: obj.optJSONArray("results")
                    ?: obj.optJSONArray("items")
                    ?: JSONArray()
            }
        }.getOrNull() ?: return emptyList()

        val out = mutableListOf<XtreamBulkCandidate>()
        for (i in 0 until minOf(arr.length(), maxEntries)) {
            val o = arr.optJSONObject(i) ?: continue
            val user = o.optString("username").ifBlank { o.optString("user") }.trim()
            val pass = o.optString("password").ifBlank { o.optString("pass") }.trim()
            if (user.isBlank() || pass.isBlank()) continue
            val rawHost = o.optString("host").ifBlank { o.optString("server").ifBlank { o.optString("url") } }.trim()
            val code = o.optString("panelCode").ifBlank { o.optString("panelName").ifBlank { o.optString("code") } }.trim()
            val (host, panelCode) = classifyHostOrCode(rawHost, code)
            val name = o.optString("name").ifBlank { o.optString("displayName") }.trim().ifBlank { panelCode.ifBlank { user } }
            out.add(
                XtreamBulkCandidate(
                    id = "xt_js_$i",
                    displayName = name,
                    host = host,
                    username = user,
                    password = pass,
                    panelCodeOrName = panelCode,
                    sourceFormat = "json"
                )
            )
        }
        return deduplicate(out)
    }

    private fun parseKizilkanTxtArchive(raw: String, maxEntries: Int): List<XtreamBulkCandidate> {
        val startMarker = "KIZILKAN_ARCHIVE_JSON_BEGIN"
        val endMarker = "KIZILKAN_ARCHIVE_JSON_END"
        val sIdx = raw.indexOf(startMarker)
        val eIdx = raw.indexOf(endMarker)
        if (sIdx >= 0 && eIdx > sIdx) {
            val jsonPart = raw.substring(sIdx + startMarker.length, eIdx).trim()
            val parsed = parseJson(jsonPart, maxEntries)
            if (parsed.isNotEmpty()) return parsed.map { it.copy(sourceFormat = "archive") }
        }
        // Fallback: parse "Sunucu: ... / Kullanıcı: ... / Şifre: ..." blocks
        val out = mutableListOf<XtreamBulkCandidate>()
        var curHost = ""
        var curUser = ""
        var curPass = ""
        var curName = ""
        fun flush() {
            if (curUser.isNotBlank() && curPass.isNotBlank() && curPass != "****") {
                out.add(
                    XtreamBulkCandidate(
                        id = "xt_arc_${out.size}",
                        displayName = curName.ifBlank { curUser },
                        host = if (curHost.isNotBlank()) HttpClients.normalizeBaseUrl(curHost) else "",
                        username = curUser,
                        password = curPass,
                        sourceFormat = "archive"
                    )
                )
            }
            curHost = ""; curUser = ""; curPass = ""; curName = ""
        }
        raw.lineSequence().forEach { line ->
            val t = line.trim()
            when {
                t.startsWith("Ad:", true) -> curName = t.substringAfter(':').trim()
                t.startsWith("Sunucu:", true) || t.startsWith("Host:", true) -> {
                    if (curUser.isNotBlank()) flush()
                    curHost = t.substringAfter(':').trim()
                }
                t.startsWith("Kullanıcı:", true) || t.startsWith("User:", true) -> curUser = t.substringAfter(':').trim()
                t.startsWith("Şifre:", true) || t.startsWith("Parola:", true) || t.startsWith("Pass:", true) -> curPass = t.substringAfter(':').trim()
                t.startsWith("---") -> flush()
            }
        }
        flush()
        return deduplicate(out.take(maxEntries))
    }

    private fun looksLikeHost(token: String): Boolean {
        val t = token.trim()
        return t.startsWith("http://", true) || t.startsWith("https://", true) ||
            (t.contains('.') && !t.contains(' ') && !t.contains('@'))
    }

    private fun classifyHostOrCode(rawHostOrCode: String, explicitCode: String): Pair<String, String> {
        if (rawHostOrCode.isBlank()) return "" to explicitCode
        return if (looksLikeHost(rawHostOrCode)) {
            HttpClients.normalizeBaseUrl(rawHostOrCode) to explicitCode
        } else {
            "" to explicitCode.ifBlank { rawHostOrCode }
        }
    }

    private fun detectDelimiter(headerLine: String): Char? = when {
        headerLine.contains('\t') -> '\t'
        headerLine.contains(';') -> ';'
        headerLine.contains('|') -> '|'
        headerLine.contains(',') -> ','
        else -> null
    }

    private fun splitDelimited(line: String, delimiter: Char): List<String> =
        line.split(delimiter).map { it.trim().trim('"') }

    private fun normalizeHeader(raw: String): String =
        raw.trim().lowercase().replace(' ', '_').replace('-', '_')

    private fun deduplicate(list: List<XtreamBulkCandidate>): List<XtreamBulkCandidate> =
        list.distinctBy { "${it.host.lowercase()}|${it.panelCodeOrName.lowercase()}|${it.username}|${it.password}" }

    private fun summarize(list: List<XtreamBulkCandidate>, skipped: Int): XtreamParseSummary =
        XtreamParseSummary(
            candidates = list,
            directHostCount = list.count { !it.needsFirebaseLookup },
            firebaseLookupCount = list.count { it.needsFirebaseLookup },
            skippedLines = skipped
        )
}

/**
 * Exports and re-imports human-readable + machine-structured KIZILKAN TXT & JSON scan archives.
 */
object ScanArchiveCodec {

    fun exportMagResultsTxt(results: List<MagBulkResultItem>, masked: Boolean = false): String {
        val sb = StringBuilder()
        sb.appendLine("====================================================")
        sb.appendLine("KIZILKAN PLAYER — ÇOKLU MAG (STB) TARAMA ARŞİVİ")
        sb.appendLine("Toplam Kayıt: ${results.size} • Geçerli: ${results.count { it.status == MagAccountStatus.VALID }}")
        sb.appendLine("====================================================")
        results.forEachIndexed { idx, r ->
            val macOut = if (masked) maskMac(r.mac) else r.mac
            sb.appendLine("#${idx + 1} [${r.status.label}]")
            sb.appendLine("Portal: ${r.endpoint}")
            sb.appendLine("MAC: $macOut")
            sb.appendLine("Profil: ${r.profile}")
            if (r.expDate.isNotBlank()) sb.appendLine("Bitiş: ${r.expDate}")
            sb.appendLine("Kategoriler: Canlı ${r.liveCategories} | Film ${r.vodCategories} | Dizi ${r.seriesCategories}")
            if (r.frameVerified != null) {
                sb.appendLine("İlk Kare: ${if (r.frameVerified) "Doğrulandı" else "Başarısız (${r.frameReason})"}")
            }
            sb.appendLine("---")
        }
        if (!masked) {
            sb.appendLine("KIZILKAN_ARCHIVE_JSON_BEGIN")
            sb.appendLine(exportMagResultsJson(results))
            sb.appendLine("KIZILKAN_ARCHIVE_JSON_END")
        }
        return sb.toString()
    }

    fun exportMagResultsJson(results: List<MagBulkResultItem>): String {
        val arr = JSONArray()
        results.forEach { r ->
            arr.put(JSONObject().apply {
                put("endpoint", r.endpoint)
                put("inputPortal", r.inputPortal)
                put("mac", r.mac)
                put("profile", r.profile)
                put("status", r.status.key)
                put("expDate", r.expDate)
                put("liveCategories", r.liveCategories)
                put("vodCategories", r.vodCategories)
                put("seriesCategories", r.seriesCategories)
                put("detail", r.detail)
                if (r.frameVerified != null) put("frameVerified", r.frameVerified)
            })
        }
        return JSONObject().apply {
            put("type", "KIZILKAN_MAG_ARCHIVE")
            put("version", 1)
            put("results", arr)
        }.toString(2)
    }

    fun importMagArchivePairs(rawText: String): List<Pair<String, String>> {
        val trimmed = rawText.trim()
        val jsonBlock = if (trimmed.contains("KIZILKAN_ARCHIVE_JSON_BEGIN")) {
            val s = trimmed.indexOf("KIZILKAN_ARCHIVE_JSON_BEGIN") + "KIZILKAN_ARCHIVE_JSON_BEGIN".length
            val e = trimmed.indexOf("KIZILKAN_ARCHIVE_JSON_END").takeIf { it > s } ?: trimmed.length
            trimmed.substring(s, e).trim()
        } else if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            trimmed
        } else ""

        if (jsonBlock.isNotBlank()) {
            val pairs = runCatching {
                val arr = if (jsonBlock.startsWith("[")) JSONArray(jsonBlock)
                else JSONObject(jsonBlock).optJSONArray("results") ?: JSONArray()
                (0 until arr.length()).mapNotNull { i ->
                    val o = arr.optJSONObject(i) ?: return@mapNotNull null
                    val ep = o.optString("endpoint").ifBlank { o.optString("inputPortal") }.trim()
                    val mac = MacRangeGenerator.normalizeMac(o.optString("mac")) ?: return@mapNotNull null
                    if (ep.isNotBlank()) ep to mac else null
                }
            }.getOrDefault(emptyList())
            if (pairs.isNotEmpty()) return pairs.distinct()
        }

        // Plain text fallback: extract portal + MAC blocks
        val out = mutableListOf<Pair<String, String>>()
        var curPortal = ""
        trimmed.lineSequence().forEach { line ->
            val t = line.trim()
            when {
                t.startsWith("Portal:", true) -> curPortal = t.substringAfter(':').trim()
                t.startsWith("MAC:", true) -> {
                    val m = MacRangeGenerator.normalizeMac(t.substringAfter(':').trim())
                    if (curPortal.isNotBlank() && m != null) out.add(curPortal to m)
                }
            }
        }
        return out.distinct()
    }

    fun exportXtreamResultsTxt(results: List<XtreamBulkResultItem>, masked: Boolean = false): String {
        val sb = StringBuilder()
        sb.appendLine("====================================================")
        sb.appendLine("KIZILKAN PLAYER — ÇOKLU XTREAM TARAMA ARŞİVİ")
        sb.appendLine("Toplam Kayıt: ${results.size} • Aktif: ${results.count { it.status == XtreamAccountScanStatus.ACTIVE }}")
        sb.appendLine("====================================================")
        results.forEachIndexed { idx, r ->
            val passOut = if (masked) "****" else r.password
            sb.appendLine("#${idx + 1} [${r.status.label}]")
            sb.appendLine("Ad: ${r.displayName}")
            sb.appendLine("Sunucu: ${r.resolvedHost}")
            sb.appendLine("Kullanıcı: ${r.username}")
            sb.appendLine("Şifre: $passOut")
            if (r.expDate.isNotBlank()) sb.appendLine("Bitiş: ${r.expDate}")
            sb.appendLine("Bağlantı: ${r.activeConnections}/${r.maxConnections}")
            if (r.frameVerified != null) {
                sb.appendLine("İlk Kare: ${if (r.frameVerified) "Doğrulandı" else "Başarısız (${r.frameReason})"}")
            }
            sb.appendLine("---")
        }
        if (!masked) {
            sb.appendLine("KIZILKAN_ARCHIVE_JSON_BEGIN")
            sb.appendLine(exportXtreamResultsJson(results))
            sb.appendLine("KIZILKAN_ARCHIVE_JSON_END")
        }
        return sb.toString()
    }

    fun exportXtreamResultsJson(results: List<XtreamBulkResultItem>): String {
        val arr = JSONArray()
        results.forEach { r ->
            arr.put(JSONObject().apply {
                put("name", r.displayName)
                put("host", r.resolvedHost)
                put("username", r.username)
                put("password", r.password)
                put("panelName", r.panelName)
                put("status", r.status.key)
                put("expDate", r.expDate)
                put("maxConnections", r.maxConnections)
                put("detail", r.detail)
                if (r.frameVerified != null) put("frameVerified", r.frameVerified)
            })
        }
        return JSONObject().apply {
            put("type", "KIZILKAN_XTREAM_ARCHIVE")
            put("version", 1)
            put("accounts", arr)
        }.toString(2)
    }

    private fun maskMac(mac: String): String {
        val parts = mac.split(':')
        return if (parts.size == 6) "${parts[0]}:${parts[1]}:${parts[2]}:XX:XX:${parts[5]}" else "XX:XX:XX:XX:XX:XX"
    }
}
