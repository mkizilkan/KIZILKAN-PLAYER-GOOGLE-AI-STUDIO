package com.example.data.iptv

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI

data class ServerCodeSource(
    val label: String,
    val host: String,
    val username: String = "",
    val password: String = "",
    val m3uUrl: String = "",
    val kind: String = "xtream"
)

data class ResolvedServerCode(
    val kind: String, // "xtream" | "m3u" | "stalker"
    val displayName: String,
    val host: String,
    val username: String = "",
    val password: String = "",
    val macAddress: String = "",
    val m3uUrl: String = ""
)

/**
 * Parses KIZILKAN / IPTV server codes in multiple community formats:
 * 1. Base64-encoded JSON or URL/pipe payload (prefix "KZ:" or raw base64)
 * 2. Pipe format: "http://host:8080|username|password" or "Name|http://host:8080|user|pass"
 * 3. Compact Xtream code: "user:pass@http://host:8080" or "user:pass@host:8080"
 * 4. Stalker MAC code: "http://portal.com/c/|00:1A:79:XX:XX:XX"
 * 5. Direct M3U / get.php URL
 */
object ServerCodeResolver {

    private val macRegex = Regex("""([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}""")

    fun resolve(rawInput: String): ResolvedServerCode? {
        val trimmed = rawInput.trim()
        if (trimmed.isBlank()) return null

        val decoded = tryDecodeBase64Payload(trimmed) ?: trimmed

        // 1. JSON object payload
        if (decoded.startsWith("{") && decoded.endsWith("}")) {
            runCatching {
                val obj = JSONObject(decoded)
                val host = obj.optString("host", "")
                val m3u = obj.optString("m3uUrl", "")
                val kind = obj.optString("kind", "").ifBlank { if (m3u.isNotBlank()) "m3u" else "xtream" }
                return ResolvedServerCode(
                    kind = kind,
                    displayName = obj.optString("label", "").ifBlank { extractHostLabel(host.ifBlank { m3u }) },
                    host = normalizeHttpUrl(host),
                    username = obj.optString("username", ""),
                    password = obj.optString("password", ""),
                    m3uUrl = m3u
                )
            }
        }

        // 2. Direct get.php URL with username/password query params -> Xtream
        if ((decoded.startsWith("http://", true) || decoded.startsWith("https://", true)) &&
            decoded.contains("get.php", ignoreCase = true) &&
            decoded.contains("username=", ignoreCase = true)
        ) {
            parseXtreamGetUrl(decoded)?.let { return it }
        }

        // 3. Pipe separated format: host|user|pass OR name|host|user|pass OR portal|mac
        if (decoded.contains("|")) {
            val parts = decoded.split("|").map { it.trim() }.filter { it.isNotEmpty() }
            if (parts.size == 2 && macRegex.matches(parts[1])) {
                val host = normalizeHttpUrl(parts[0])
                return ResolvedServerCode(
                    kind = "stalker",
                    displayName = extractHostLabel(host),
                    host = host,
                    macAddress = parts[1].uppercase()
                )
            }
            if (parts.size == 3) {
                val host = normalizeHttpUrl(parts[0])
                return ResolvedServerCode(
                    kind = "xtream",
                    displayName = extractHostLabel(host),
                    host = host,
                    username = parts[1],
                    password = parts[2]
                )
            }
            if (parts.size >= 4) {
                val host = normalizeHttpUrl(parts[1])
                return ResolvedServerCode(
                    kind = "xtream",
                    displayName = parts[0].ifBlank { extractHostLabel(host) },
                    host = host,
                    username = parts[2],
                    password = parts[3]
                )
            }
        }

        // 4. Compact user:pass@host format
        if (decoded.contains("@") && !decoded.startsWith("http", ignoreCase = true)) {
            val atIdx = decoded.lastIndexOf("@")
            val creds = decoded.substring(0, atIdx)
            val hostPart = decoded.substring(atIdx + 1)
            val colonIdx = creds.indexOf(':')
            if (colonIdx > 0 && hostPart.isNotBlank()) {
                val user = creds.substring(0, colonIdx).trim()
                val pass = creds.substring(colonIdx + 1).trim()
                val host = normalizeHttpUrl(hostPart)
                return ResolvedServerCode(
                    kind = "xtream",
                    displayName = extractHostLabel(host),
                    host = host,
                    username = user,
                    password = pass
                )
            }
        }

        // 5. Direct M3U / HTTP URL fallback
        if (decoded.startsWith("http://", true) || decoded.startsWith("https://", true)) {
            return ResolvedServerCode(
                kind = "m3u",
                displayName = extractHostLabel(decoded),
                host = decoded,
                m3uUrl = decoded
            )
        }

        return null
    }

    fun parseBackupHosts(rawJson: String): List<String> {
        if (rawJson.isBlank() || rawJson == "[]") return emptyList()
        return runCatching {
            val arr = JSONArray(rawJson)
            buildList {
                for (i in 0 until arr.length()) {
                    val v = arr.optString(i, "").trim()
                    if (v.isNotEmpty()) add(v)
                }
            }
        }.getOrElse {
            rawJson.split(",", "\n").map { it.trim() }.filter { it.isNotBlank() }
        }
    }

    fun encodeBackupHosts(hosts: List<String>): String {
        val arr = JSONArray()
        hosts.map { it.trim() }.filter { it.isNotBlank() }.distinct().forEach { arr.put(it) }
        return arr.toString()
    }

    private fun parseXtreamGetUrl(url: String): ResolvedServerCode? {
        return runCatching {
            val uri = URI(url)
            val query = uri.rawQuery ?: return null
            val params = query.split("&").mapNotNull { kv ->
                val parts = kv.split("=", limit = 2)
                if (parts.size == 2) parts[0].lowercase() to parts[1] else null
            }.toMap()
            val user = params["username"] ?: return null
            val pass = params["password"] ?: return null
            val portPart = if (uri.port > 0) ":${uri.port}" else ""
            val host = "${uri.scheme}://${uri.host}$portPart"
            ResolvedServerCode(
                kind = "xtream",
                displayName = extractHostLabel(host),
                host = host,
                username = user,
                password = pass
            )
        }.getOrNull()
    }

    private fun tryDecodeBase64Payload(input: String): String? {
        val raw = if (input.startsWith("KZ:", ignoreCase = true)) {
            input.substring(3).trim()
        } else if (!input.contains("://") && !input.contains("|") && !input.contains("@") && input.length >= 16) {
            input
        } else {
            return null
        }

        return runCatching {
            val bytes = runCatching {
                java.util.Base64.getDecoder().decode(raw)
            }.getOrElse {
                Base64.decode(raw, Base64.DEFAULT)
            }
            val text = String(bytes, Charsets.UTF_8).trim()
            if (text.contains("http", true) || text.contains("|") || text.startsWith("{")) text else null
        }.getOrNull()
    }

    private fun normalizeHttpUrl(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
        return if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
            trimmed
        } else {
            "http://$trimmed"
        }
    }

    private fun extractHostLabel(url: String): String {
        return runCatching {
            URI(normalizeHttpUrl(url)).host?.removePrefix("www.") ?: "Sunucu"
        }.getOrDefault("Sunucu")
    }
}
