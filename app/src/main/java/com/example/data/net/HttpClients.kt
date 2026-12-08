package com.example.data.net

import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Protocol
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.util.concurrent.TimeUnit

object HttpClients {
    const val DEFAULT_UA = "KIZILKANPlayer/19.0 (Linux; Android)"

    val M3U_FALLBACK_UAS = listOf(
        "IPTVSmartersPro",
        "VLC/3.0.20 LibVLC/3.0.20",
        "Mozilla/5.0 (Linux; Android 13; SM-S918B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36",
        "Lavf/60.16.100"
    )

    private val sharedPool = ConnectionPool(12, 5, TimeUnit.MINUTES)

    val apiClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectionPool(sharedPool)
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }

    /** Dedicated M3U downloader forcing HTTP/1.1 + generous read timeout to prevent Cloudflare HTTP 520 mismatches. */
    val m3uHttp1Client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .protocols(listOf(Protocol.HTTP_1_1))
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }

    val m3uDownloadClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectionPool(sharedPool)
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }

    val mediaClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectionPool(sharedPool)
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }

    val probeClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectionPool(sharedPool)
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(false)
            .build()
    }

    fun normalizeBaseUrl(raw: String): String {
        val trimmed = raw.trim().removeSuffix("/")
        if (trimmed.isEmpty()) return ""
        return if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            "http://$trimmed"
        }
    }

    fun canonicalEndpointKey(raw: String): String {
        val normalized = normalizeBaseUrl(raw).lowercase()
        return try {
            val uri = URI(normalized)
            val host = uri.host ?: return normalized
            val port = if (uri.port > 0) ":${uri.port}" else ""
            val path = uri.path?.removeSuffix("/").orEmpty()
            "${uri.scheme ?: "http"}://$host$port$path"
        } catch (_: Throwable) {
            normalized
        }
    }

    fun replaceHostPreservingPath(streamUrl: String, newBaseHost: String): String {
        return try {
            val orig = URI(streamUrl)
            val next = URI(normalizeBaseUrl(newBaseHost))
            val scheme = next.scheme ?: orig.scheme ?: "http"
            val host = next.host ?: return streamUrl
            val portPart = if (next.port > 0) ":${next.port}" else ""
            val path = orig.rawPath.orEmpty()
            val query = if (!orig.rawQuery.isNullOrBlank()) "?${orig.rawQuery}" else ""
            "$scheme://$host$portPart$path$query"
        } catch (_: Throwable) {
            streamUrl
        }
    }

    fun parseStringList(json: String): List<String> {
        if (json.isBlank()) return emptyList()
        return try {
            val arr = JSONArray(json)
            (0 until arr.length()).mapNotNull { idx ->
                arr.optString(idx).trim().takeIf { it.isNotEmpty() }
            }.distinct()
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun encodeStringList(items: List<String>): String {
        val arr = JSONArray()
        items.map { it.trim() }.filter { it.isNotEmpty() }.distinct().forEach { arr.put(it) }
        return arr.toString()
    }

    fun parseHeadersMap(json: String): Map<String, String> {
        if (json.isBlank()) return emptyMap()
        return try {
            val obj = JSONObject(json)
            val map = linkedMapOf<String, String>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = obj.optString(k).trim()
                if (k.isNotBlank() && v.isNotBlank()) map[k] = v
            }
            map
        } catch (_: Throwable) {
            emptyMap()
        }
    }

    fun encodeHeadersMap(headers: Map<String, String>): String {
        val obj = JSONObject()
        headers.forEach { (k, v) ->
            if (k.isNotBlank() && v.isNotBlank()) obj.put(k.trim(), v.trim())
        }
        return obj.toString()
    }
}
