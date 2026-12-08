package com.example.data.iptv

import com.example.data.net.HttpClients
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Multi-IP DNS-over-HTTPS (DoH) failover and live IP pinning for MAG portals.
 * Resolves all IPv4 A records when a panel returns multiple IPs (some dead, one alive),
 * probes TCP reachability in parallel, and pins the responsive IP per origin for 5 minutes.
 * HTTP requests connect to the pinned IP while preserving the original Host header;
 * HTTPS requests preserve native OkHttp SNI via hostname.
 */
object MagHostFailover {
    private const val PIN_TTL_MS = 5 * 60_000L
    private const val ADDR_TTL_MS = 3 * 60_000L
    private const val MAX_CACHE_ENTRIES = 512

    private data class PinnedIp(val ip: String, val expiresAtMs: Long)
    private data class CachedAddresses(val ips: List<String>, val expiresAtMs: Long)

    private val pins = ConcurrentHashMap<String, PinnedIp>()
    private val addressCache = ConcurrentHashMap<String, CachedAddresses>()

    @Volatile
    var enabled: Boolean = true

    /** Injectable DoH fetcher for deterministic unit testing. */
    @Volatile
    var dohResolverOverride: (suspend (String) -> List<String>)? = null

    /** Injectable TCP probe for deterministic unit testing. */
    @Volatile
    var tcpProbeOverride: (suspend (String, Int, Int) -> Boolean)? = null

    private val dohClient: OkHttpClient by lazy {
        HttpClients.probeClient.newBuilder()
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(3, TimeUnit.SECONDS)
            .build()
    }

    fun isIpLiteral(host: String): Boolean {
        val h = host.trim()
        if (Regex("""^(?:\d{1,3}\.){3}\d{1,3}$""").matches(h)) {
            return h.split('.').all { it.toIntOrNull()?.let { n -> n in 0..255 } == true }
        }
        return h.contains(':')
    }

    fun clearCache() {
        pins.clear()
        addressCache.clear()
    }

    fun getPinnedIp(originKey: String): String? {
        val pin = pins[originKey.lowercase()] ?: return null
        if (System.currentTimeMillis() > pin.expiresAtMs) {
            pins.remove(originKey.lowercase())
            return null
        }
        return pin.ip
    }

    /**
     * Resolves all IPv4 A records via DoH (Google DNS -> Cloudflare DNS -> system InetAddress fallback).
     */
    suspend fun resolveAllIpv4(hostname: String): List<String> = withContext(Dispatchers.IO) {
        val clean = hostname.trim().lowercase().trimEnd('.')
        if (clean.isBlank() || isIpLiteral(clean)) return@withContext emptyList()

        val now = System.currentTimeMillis()
        addressCache[clean]?.let { cached ->
            if (now < cached.expiresAtMs) return@withContext cached.ips
        }

        dohResolverOverride?.let { custom ->
            val ips = custom(clean).filter { isIpLiteral(it) && !it.contains(':') }.distinct()
            cacheAddresses(clean, ips)
            return@withContext ips
        }

        val ips = linkedSetOf<String>()
        // 1. Google DoH JSON
        runCatching {
            val req = Request.Builder()
                .url("https://dns.google/resolve?name=$clean&type=A")
                .header("Accept", "application/dns-json")
                .build()
            dohClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    parseDohJsonIps(resp.body?.string().orEmpty()).forEach { ips.add(it) }
                }
            }
        }
        // 2. Cloudflare DoH JSON fallback
        if (ips.isEmpty()) {
            runCatching {
                val req = Request.Builder()
                    .url("https://cloudflare-dns.com/dns-query?name=$clean&type=A")
                    .header("Accept", "application/dns-json")
                    .build()
                dohClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        parseDohJsonIps(resp.body?.string().orEmpty()).forEach { ips.add(it) }
                    }
                }
            }
        }
        // 3. System DNS fallback
        if (ips.isEmpty()) {
            runCatching {
                InetAddress.getAllByName(clean)
                    .filterIsInstance<Inet4Address>()
                    .mapNotNull { it.hostAddress }
                    .forEach { ips.add(it) }
            }
        }
        val list = ips.toList()
        cacheAddresses(clean, list)
        list
    }

    /**
     * Ensures a live IP is pinned for an HTTP origin when multiple A records exist.
     * Returns pinned IP if multi-IP failover found a live candidate, or null if unnecessary.
     */
    suspend fun ensureLivePin(url: String, timeoutMs: Int = 2200): String? = withContext(Dispatchers.IO) {
        if (!enabled) return@withContext null
        val uri = runCatching { URI(url) }.getOrNull() ?: return@withContext null
        val host = uri.host?.lowercase() ?: return@withContext null
        if (isIpLiteral(host)) return@withContext null
        val scheme = (uri.scheme ?: "http").lowercase()
        val port = if (uri.port > 0) uri.port else if (scheme == "https") 443 else 80
        val originKey = "$scheme://$host:$port"

        getPinnedIp(originKey)?.let { return@withContext it }

        val ips = resolveAllIpv4(host)
        if (ips.size <= 1) return@withContext null

        val liveIp = coroutineScope {
            ips.take(8).map { ip ->
                async {
                    val reachable = tcpProbeOverride?.invoke(ip, port, timeoutMs) ?: tcpProbe(ip, port, timeoutMs)
                    if (reachable) ip else null
                }
            }.awaitAll().firstOrNull { it != null }
        }
        if (liveIp != null) {
            trimIfNeeded()
            pins[originKey] = PinnedIp(liveIp, System.currentTimeMillis() + PIN_TTL_MS)
        }
        liveIp
    }

    /**
     * Rewrites an HTTP request URL to its pinned IP while preserving the logical Host header.
     * HTTPS URLs are returned unchanged to keep TLS SNI intact.
     */
    fun applyPinToHttpRequest(url: String): Pair<String, String?> {
        if (!enabled) return url to null
        val uri = runCatching { URI(url) }.getOrNull() ?: return url to null
        val scheme = (uri.scheme ?: "http").lowercase()
        if (scheme != "http") return url to null
        val host = uri.host ?: return url to null
        if (isIpLiteral(host)) return url to null
        val port = if (uri.port > 0) uri.port else 80
        val pinned = getPinnedIp("$scheme://${host.lowercase()}:$port") ?: return url to null
        val portPart = if (uri.port > 0) ":${uri.port}" else ""
        val path = uri.rawPath.orEmpty()
        val query = if (!uri.rawQuery.isNullOrBlank()) "?${uri.rawQuery}" else ""
        val hostHeader = if (uri.port > 0 && uri.port != 80) "$host:${uri.port}" else host
        return "http://$pinned$portPart$path$query" to hostHeader
    }

    internal fun parseDohJsonIps(json: String): List<String> {
        if (json.isBlank()) return emptyList()
        return runCatching {
            val root = JSONObject(json)
            val answers = root.optJSONArray("Answer") ?: return@runCatching emptyList()
            val list = mutableListOf<String>()
            for (i in 0 until answers.length()) {
                val ans = answers.optJSONObject(i) ?: continue
                if (ans.optInt("type", -1) == 1) {
                    val data = ans.optString("data").trim()
                    if (isIpLiteral(data) && !data.contains(':')) list.add(data)
                }
            }
            list.distinct()
        }.getOrDefault(emptyList())
    }

    private fun tcpProbe(ip: String, port: Int, timeoutMs: Int): Boolean {
        return runCatching {
            Socket().use { s ->
                s.connect(InetSocketAddress(ip, port), timeoutMs)
                true
            }
        }.getOrDefault(false)
    }

    private fun cacheAddresses(host: String, ips: List<String>) {
        trimIfNeeded()
        addressCache[host] = CachedAddresses(ips, System.currentTimeMillis() + ADDR_TTL_MS)
    }

    private fun trimIfNeeded() {
        if (pins.size > MAX_CACHE_ENTRIES) pins.clear()
        if (addressCache.size > MAX_CACHE_ENTRIES) addressCache.clear()
    }
}
