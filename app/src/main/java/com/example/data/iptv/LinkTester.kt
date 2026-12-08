package com.example.data.iptv

import com.example.data.net.HttpClients
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.net.URI

enum class LinkCandidateType { XTREAM, STALKER, M3U }

data class LinkCandidate(
    val id: String,
    val type: LinkCandidateType,
    val rawLine: String,
    val host: String,
    val username: String = "",
    val password: String = "",
    val mac: String = ""
)

data class LinkTestResult(
    val candidate: LinkCandidate,
    val isHit: Boolean,
    val statusText: String,
    val expDate: String = "",
    val maxConnections: Int = 1,
    val latencyMs: Long = 0L,
    val error: String = ""
)

object LinkTester {
    private val macRegex = Regex("""(?i)\b([0-9a-f]{2}:){5}[0-9a-f]{2}\b""")

    fun parseBulkInput(rawText: String): List<LinkCandidate> {
        val out = mutableListOf<LinkCandidate>()
        rawText.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .forEachIndexed { idx, line ->
                parseLine(idx, line)?.let { out.add(it) }
            }
        return out.distinctBy { "${it.type}|${it.host}|${it.username}|${it.password}|${it.mac}" }
    }

    private fun parseLine(idx: Int, line: String): LinkCandidate? {
        // 1. Stalker / MAG line: contains MAC address
        val macMatch = macRegex.find(line)
        if (macMatch != null) {
            val mac = macMatch.value.uppercase()
            val urlPart = line.replace(macMatch.value, " ")
                .split(Regex("""[\s|,;]+"""))
                .firstOrNull { it.contains('.') || it.startsWith("http", true) }
                ?.let { HttpClients.normalizeBaseUrl(it) }
            if (!urlPart.isNullOrBlank()) {
                return LinkCandidate("cand_$idx", LinkCandidateType.STALKER, line, urlPart, mac = mac)
            }
        }

        // 2. Pipe / whitespace separated Xtream: host | user | pass
        val parts = line.split(Regex("""\s*\|\s*|\s+""")).filter { it.isNotBlank() }
        if (parts.size >= 3 && (parts[0].startsWith("http", true) || parts[0].contains('.'))) {
            return LinkCandidate(
                id = "cand_$idx",
                type = LinkCandidateType.XTREAM,
                rawLine = line,
                host = HttpClients.normalizeBaseUrl(parts[0]),
                username = parts[1],
                password = parts[2]
            )
        }

        // 3. URL with username & password query params (Xtream get.php / player_api.php)
        if (line.startsWith("http://", true) || line.startsWith("https://", true)) {
            val uri = runCatching { URI(line) }.getOrNull()
            val query = uri?.rawQuery.orEmpty()
            val params = query.split('&').mapNotNull { kv ->
                val eq = kv.indexOf('=')
                if (eq > 0) kv.substring(0, eq).lowercase() to kv.substring(eq + 1) else null
            }.toMap()
            val user = params["username"].orEmpty()
            val pass = params["password"].orEmpty()
            if (user.isNotBlank() && pass.isNotBlank() && uri != null && !uri.host.isNullOrBlank()) {
                val portPart = if (uri.port > 0) ":${uri.port}" else ""
                val host = "${uri.scheme}://${uri.host}$portPart"
                return LinkCandidate("cand_$idx", LinkCandidateType.XTREAM, line, host, user, pass)
            }
            return LinkCandidate("cand_$idx", LinkCandidateType.M3U, line, line)
        }

        return null
    }

    suspend fun testAllParallel(
        candidates: List<LinkCandidate>,
        concurrency: Int = 10,
        onResult: suspend (LinkTestResult) -> Unit
    ): List<LinkTestResult> = withContext(Dispatchers.IO) {
        val sem = Semaphore(concurrency.coerceIn(1, 50))
        coroutineScope {
            candidates.map { candidate ->
                async {
                    sem.withPermit {
                        val res = testSingle(candidate)
                        onResult(res)
                        res
                    }
                }
            }.awaitAll()
        }
    }

    private suspend fun testSingle(candidate: LinkCandidate): LinkTestResult {
        val started = System.currentTimeMillis()
        return try {
            when (candidate.type) {
                LinkCandidateType.XTREAM -> {
                    val info = XtreamClient.authenticate(candidate.host, candidate.username, candidate.password)
                    val active = info.status.equals("Active", ignoreCase = true)
                    LinkTestResult(
                        candidate = candidate,
                        isHit = active,
                        statusText = info.status,
                        expDate = info.expDate,
                        maxConnections = info.maxConnections,
                        latencyMs = System.currentTimeMillis() - started
                    )
                }
                LinkCandidateType.STALKER -> {
                    val session = StalkerClient.handshake(candidate.host, candidate.mac)
                    LinkTestResult(
                        candidate = candidate,
                        isHit = true,
                        statusText = "MAG Aktif (${session.profile})",
                        expDate = session.expDate,
                        latencyMs = System.currentTimeMillis() - started
                    )
                }
                LinkCandidateType.M3U -> {
                    val req = Request.Builder()
                        .url(candidate.host)
                        .header("User-Agent", HttpClients.DEFAULT_UA)
                        .build()
                    HttpClients.probeClient.newCall(req).execute().use { resp ->
                        val ok = resp.isSuccessful
                        LinkTestResult(
                            candidate = candidate,
                            isHit = ok,
                            statusText = if (ok) "M3U HTTP ${resp.code}" else "HTTP ${resp.code}",
                            latencyMs = System.currentTimeMillis() - started,
                            error = if (ok) "" else "HTTP ${resp.code}"
                        )
                    }
                }
            }
        } catch (t: Throwable) {
            LinkTestResult(
                candidate = candidate,
                isHit = false,
                statusText = "Başarısız",
                latencyMs = System.currentTimeMillis() - started,
                error = t.message.orEmpty().take(120)
            )
        }
    }
}
