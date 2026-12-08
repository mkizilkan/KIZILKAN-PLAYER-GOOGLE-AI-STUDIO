package com.example.data.scan

import com.example.data.db.ProxyDao
import com.example.data.db.ProxyEntity
import com.example.data.net.HttpClients
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetSocketAddress
import java.net.Proxy
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

data class ParsedProxy(
    val protocol: String, // "http", "socks4", "socks5"
    val host: String,
    val port: Int,
    val username: String = "",
    val password: String = ""
)

/**
 * Manages user-configured HTTP/SOCKS4/SOCKS5 network proxies for IPTV diagnostics
 * and regional stream routing, with parallel latency testing and round-robin selection.
 */
class ProxyPoolManager(private val proxyDao: ProxyDao) {

    val proxiesFlow: Flow<List<ProxyEntity>> = proxyDao.observeAll()
    private val roundRobinIdx = AtomicInteger(0)

    suspend fun importProxies(rawText: String): Int = withContext(Dispatchers.IO) {
        val parsed = parseProxyLines(rawText)
        if (parsed.isEmpty()) return@withContext 0
        val entities = parsed.map { p ->
            ProxyEntity(
                id = "px_${UUID.randomUUID().toString().take(10)}",
                protocol = p.protocol,
                host = p.host,
                port = p.port,
                username = p.username,
                password = p.password
            )
        }
        proxyDao.upsertAll(entities)
        entities.size
    }

    suspend fun clearAll() = withContext(Dispatchers.IO) {
        proxyDao.clearAll()
    }

    suspend fun deleteProxy(id: String) = withContext(Dispatchers.IO) {
        proxyDao.deleteById(id)
    }

    suspend fun testAllProxies(
        testEndpoint: String = "https://www.google.com/generate_204",
        concurrency: Int = 10
    ): Pair<Int, Int> = coroutineScope {
        val all = withContext(Dispatchers.IO) { proxyDao.getAll() }
        val sem = Semaphore(concurrency.coerceIn(1, 20))
        val results = all.map { proxy ->
            async(Dispatchers.IO) {
                sem.withPermit {
                    val start = System.currentTimeMillis()
                    val ok = runCatching {
                        val client = buildClientForProxy(proxy, timeoutSec = 5L)
                        val req = Request.Builder().url(testEndpoint).get().build()
                        client.newCall(req).execute().use { it.code in 200..399 }
                    }.getOrDefault(false)
                    val latency = (System.currentTimeMillis() - start).coerceAtLeast(1L)
                    proxyDao.upsert(
                        proxy.copy(
                            isWorking = ok,
                            latencyMs = if (ok) latency else -1L,
                            lastTestedAt = System.currentTimeMillis()
                        )
                    )
                    ok
                }
            }
        }.awaitAll()
        val working = results.count { it }
        working to all.size
    }

    suspend fun nextWorkingProxy(): ProxyEntity? = withContext(Dispatchers.IO) {
        val list = proxyDao.getWorking()
        if (list.isEmpty()) return@withContext null
        val idx = Math.floorMod(roundRobinIdx.getAndIncrement(), list.size)
        list[idx]
    }

    fun buildClientForProxy(proxy: ProxyEntity?, timeoutSec: Long = 8L): OkHttpClient {
        if (proxy == null) {
            return HttpClients.probeClient.newBuilder()
                .connectTimeout(timeoutSec, TimeUnit.SECONDS)
                .readTimeout(timeoutSec, TimeUnit.SECONDS)
                .build()
        }
        val javaType = when (proxy.protocol.lowercase()) {
            "socks4", "socks5", "socks" -> Proxy.Type.SOCKS
            else -> Proxy.Type.HTTP
        }
        val builder = HttpClients.probeClient.newBuilder()
            .proxy(Proxy(javaType, InetSocketAddress(proxy.host, proxy.port)))
            .connectTimeout(timeoutSec, TimeUnit.SECONDS)
            .readTimeout(timeoutSec, TimeUnit.SECONDS)

        if (proxy.username.isNotBlank() && javaType == Proxy.Type.HTTP) {
            val credential = Credentials.basic(proxy.username, proxy.password)
            builder.proxyAuthenticator { _, response ->
                if (response.request.header("Proxy-Authorization") != null) null
                else response.request.newBuilder().header("Proxy-Authorization", credential).build()
            }
        }
        return builder.build()
    }

    companion object {
        fun parseProxyLines(rawText: String): List<ParsedProxy> {
            return rawText.lineSequence()
                .map { it.trim() }
                .filter { it.isNotBlank() && !it.startsWith("#") }
                .mapNotNull { parseSingleLine(it) }
                .distinctBy { "${it.protocol}://${it.host}:${it.port}" }
                .toList()
        }

        private fun parseSingleLine(line: String): ParsedProxy? {
            var working = line
            var protocol = "http"
            val schemeIdx = working.indexOf("://")
            if (schemeIdx > 0) {
                val scheme = working.substring(0, schemeIdx).lowercase()
                protocol = when (scheme) {
                    "socks5" -> "socks5"
                    "socks4" -> "socks4"
                    "socks" -> "socks5"
                    else -> "http"
                }
                working = working.substring(schemeIdx + 3)
            }

            var user = ""
            var pass = ""
            if (working.contains("@")) {
                val at = working.lastIndexOf("@")
                val auth = working.substring(0, at)
                working = working.substring(at + 1)
                val colon = auth.indexOf(':')
                if (colon > 0) {
                    user = auth.substring(0, colon)
                    pass = auth.substring(colon + 1)
                }
            }

            val parts = working.split(":")
            return when {
                parts.size == 2 -> {
                    val port = parts[1].toIntOrNull() ?: return null
                    if (parts[0].isBlank() || port !in 1..65535) return null
                    ParsedProxy(protocol, parts[0].trim(), port, user, pass)
                }
                parts.size >= 4 && user.isBlank() -> {
                    val port = parts[1].toIntOrNull() ?: return null
                    if (parts[0].isBlank() || port !in 1..65535) return null
                    ParsedProxy(protocol, parts[0].trim(), port, parts[2].trim(), parts[3].trim())
                }
                else -> null
            }
        }
    }
}
