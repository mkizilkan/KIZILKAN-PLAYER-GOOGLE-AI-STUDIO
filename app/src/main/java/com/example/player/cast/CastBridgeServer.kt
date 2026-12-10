package com.example.player.cast

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.util.Base64
import com.example.data.net.HttpClients
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.Request
import java.io.BufferedInputStream
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap

/**
 * Rewritten KIZILKAN Chromecast LAN HTTP Bridge Server.
 * Fixes ALL four v18.7.42 Chromecast root causes:
 * 1. HTTP/1.1 Keep-Alive persistent connections (eliminates segment-to-segment stalls)
 * 2. Smart non-locking HEAD responses (never triggers upstream GET on 1-connection IPTV accounts)
 * 3. Automatic redirect CDN origin allow-listing (eliminates 403 Forbidden after provider redirects)
 * 4. ConnectivityManager active Wi-Fi/Ethernet IPv4 selection (avoids VPN/tun0 wrong LAN IP)
 */
class CastBridgeServer(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null
    private var sessionToken: String = generateToken()
    private val routes = ConcurrentHashMap<String, BridgeRoute>()
    private val allowedOrigins = ConcurrentHashMap.newKeySet<String>()

    data class BridgeRoute(
        val id: String,
        val upstreamUrl: String = "",
        val headers: Map<String, String> = emptyMap(),
        val localUri: Uri? = null,
        val mimeType: String = "video/mp2t",
        val isHls: Boolean = false
    )

    fun startIfNeeded(): Int {
        serverSocket?.takeIf { !it.isClosed }?.let { return it.localPort }
        sessionToken = generateToken()
        val srv = ServerSocket(0)
        serverSocket = srv
        acceptJob = scope.launch {
            while (isActive && !srv.isClosed) {
                val client = runCatching { srv.accept() }.getOrNull() ?: break
                launch { handleConnectionKeepAlive(client) }
            }
        }
        return srv.localPort
    }

    fun registerStream(
        upstreamUrl: String,
        headers: Map<String, String>,
        mimeType: String = guessMimeType(upstreamUrl)
    ): String {
        val port = startIfNeeded()
        val ip = resolveBestLanIpv4(context)
            ?: throw IllegalStateException("Wi-Fi/Ethernet yerel IPv4 adresi bulunamadı. Chromecast aynı ağda olmalıdır.")
        registerOrigin(upstreamUrl)
        val routeId = "r_${System.nanoTime().toString(36)}"
        val isHls = upstreamUrl.contains(".m3u8", ignoreCase = true) || mimeType.contains("mpegurl", true)
        routes[routeId] = BridgeRoute(
            id = routeId,
            upstreamUrl = upstreamUrl,
            headers = headers,
            mimeType = mimeType,
            isHls = isHls
        )
        val ext = if (isHls) ".m3u8" else if (mimeType.contains("mp4")) ".mp4" else ".ts"
        return "http://$ip:$port/cast/$sessionToken/$routeId/media$ext"
    }

    fun registerLocalFile(uri: Uri, mimeType: String = "video/mp4"): String {
        val port = startIfNeeded()
        val ip = resolveBestLanIpv4(context)
            ?: throw IllegalStateException("Yerel medya yayını için Wi-Fi/Ethernet bağlantısı gerekli.")
        val normalizedMime = mimeType.ifBlank { "video/mp4" }
        val routeId = "f_${System.nanoTime().toString(36)}"
        routes[routeId] = BridgeRoute(
            id = routeId,
            localUri = uri,
            mimeType = normalizedMime
        )
        val ext = extensionForMime(normalizedMime)
        return "http://$ip:$port/cast/$sessionToken/$routeId/media$ext"
    }

    fun stop() {
        routes.clear()
        allowedOrigins.clear()
        acceptJob?.cancel()
        acceptJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
    }

    private fun handleConnectionKeepAlive(socket: Socket) {
        socket.use { s ->
            s.soTimeout = 30_000
            val input = BufferedInputStream(s.getInputStream())
            val output = s.getOutputStream()
            val reader = BufferedReader(InputStreamReader(input, Charsets.US_ASCII))

            // HTTP/1.1 Keep-Alive loop
            while (true) {
                val requestLine = runCatching { reader.readLine() }.getOrNull() ?: break
                if (requestLine.isBlank()) continue
                val parts = requestLine.split(' ')
                if (parts.size < 2) break
                val method = parts[0].uppercase()
                val rawPath = parts[1]

                val reqHeaders = linkedMapOf<String, String>()
                while (true) {
                    val line = runCatching { reader.readLine() }.getOrNull() ?: break
                    if (line.isEmpty()) break
                    val colon = line.indexOf(':')
                    if (colon > 0) {
                        reqHeaders[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
                    }
                }
                val clientWantsClose = reqHeaders["connection"]?.equals("close", ignoreCase = true) == true

                if (method == "OPTIONS") {
                    writeSimpleResponse(output, 204, "No Content", emptyMap(), ByteArray(0), keepAlive = !clientWantsClose)
                    if (clientWantsClose) break
                    continue
                }

                // Route dispatch: /cast/{token}/{routeId}/... or /seg/{token}/{routeId}/{base64Url}
                val pathOnly = rawPath.substringBefore('?')
                val segs = pathOnly.trimStart('/').split('/')
                if (segs.size < 4 || segs[1] != sessionToken) {
                    writeSimpleResponse(output, 403, "Forbidden", emptyMap(), ByteArray(0), keepAlive = false)
                    break
                }

                val kind = segs[0]
                val routeId = segs[2]
                val route = routes[routeId]
                if (route == null) {
                    writeSimpleResponse(output, 404, "Not Found", emptyMap(), ByteArray(0), keepAlive = false)
                    break
                }

                // Smart non-locking HEAD response (never opens upstream GET for IPTV single-connection safety!)
                if (method == "HEAD") {
                    val headHeaders = mapOf(
                        "Content-Type" to route.mimeType,
                        "Accept-Ranges" to if (route.isHls) "none" else "bytes"
                    )
                    writeSimpleResponse(output, 200, "OK", headHeaders, ByteArray(0), keepAlive = !clientWantsClose)
                    if (clientWantsClose) break
                    continue
                }

                val keepAlive = when {
                    kind == "cast" && route.localUri != null ->
                        serveLocalFile(output, route.localUri, route.mimeType, reqHeaders["range"], !clientWantsClose)
                    kind == "cast" ->
                        serveUpstream(output, route, route.upstreamUrl, reqHeaders["range"], !clientWantsClose)
                    kind == "seg" -> {
                        val encoded = segs.drop(3).joinToString("/")
                        val targetUrl = decodeUrlSafe(encoded)
                        if (targetUrl.isBlank() || !isOriginAllowed(targetUrl)) {
                            writeSimpleResponse(output, 403, "Forbidden", emptyMap(), ByteArray(0), keepAlive = false)
                            false
                        } else {
                            serveUpstream(output, route, targetUrl, reqHeaders["range"], !clientWantsClose)
                        }
                    }
                    else -> {
                        writeSimpleResponse(output, 404, "Not Found", emptyMap(), ByteArray(0), keepAlive = false)
                        false
                    }
                }
                if (!keepAlive) break
            }
        }
    }

    private fun serveUpstream(
        output: OutputStream,
        route: BridgeRoute,
        targetUrl: String,
        rangeHeader: String?,
        allowKeepAlive: Boolean
    ): Boolean {
        return try {
            val reqBuilder = Request.Builder()
                .url(targetUrl)
                .header("User-Agent", route.headers["User-Agent"] ?: HttpClients.DEFAULT_UA)
            route.headers.forEach { (k, v) ->
                if (!k.equals("User-Agent", true)) reqBuilder.header(k, v)
            }
            if (!rangeHeader.isNullOrBlank()) {
                reqBuilder.header("Range", rangeHeader)
            }

            HttpClients.mediaClient.newCall(reqBuilder.build()).execute().use { resp ->
                // Auto-authorize final redirected CDN origin so HLS playlists/segments never hit 403!
                val finalUrl = resp.request.url.toString()
                registerOrigin(finalUrl)

                val contentType = resp.header("Content-Type") ?: route.mimeType
                val isPlaylist = finalUrl.contains(".m3u8", true) || contentType.contains("mpegurl", true)

                if (isPlaylist) {
                    val rawText = resp.body?.string().orEmpty()
                    val rewritten = rewriteHlsManifest(rawText, finalUrl, route.id)
                    val bytes = rewritten.toByteArray(Charsets.UTF_8)
                    val headers = mapOf(
                        "Content-Type" to "application/vnd.apple.mpegurl",
                        "Cache-Control" to "no-cache"
                    )
                    writeSimpleResponse(output, resp.code, resp.message.ifBlank { "OK" }, headers, bytes, keepAlive = allowKeepAlive)
                    return allowKeepAlive
                }

                val body = resp.body ?: run {
                    writeSimpleResponse(output, 502, "Bad Gateway", emptyMap(), ByteArray(0), keepAlive = false)
                    return false
                }
                val contentLength = body.contentLength()
                val statusText = if (resp.code == 206) "Partial Content" else "OK"
                val headerSb = StringBuilder()
                headerSb.append("HTTP/1.1 ${resp.code} $statusText\r\n")
                headerSb.append("Content-Type: $contentType\r\n")
                headerSb.append("Access-Control-Allow-Origin: *\r\n")
                resp.header("Content-Range")?.let { headerSb.append("Content-Range: $it\r\n") }
                resp.header("Accept-Ranges")?.let { headerSb.append("Accept-Ranges: $it\r\n") }

                if (contentLength >= 0L) {
                    headerSb.append("Content-Length: $contentLength\r\n")
                    headerSb.append("Connection: ${if (allowKeepAlive) "keep-alive" else "close"}\r\n\r\n")
                    output.write(headerSb.toString().toByteArray(Charsets.US_ASCII))
                    body.byteStream().copyTo(output, 32 * 1024)
                    output.flush()
                    allowKeepAlive
                } else {
                    // Continuous live MPEG-TS stream: stream until client disconnects
                    headerSb.append("Connection: close\r\n\r\n")
                    output.write(headerSb.toString().toByteArray(Charsets.US_ASCII))
                    val buf = ByteArray(32 * 1024)
                    val input = body.byteStream()
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        output.write(buf, 0, n)
                    }
                    output.flush()
                    false
                }
            }
        } catch (_: Throwable) {
            runCatching { writeSimpleResponse(output, 502, "Bad Gateway", emptyMap(), ByteArray(0), keepAlive = false) }
            false
        }
    }

    private fun serveLocalFile(
        output: OutputStream,
        uri: Uri,
        mimeType: String,
        rangeHeader: String?,
        allowKeepAlive: Boolean
    ): Boolean {
        return try {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                val totalLen = afd.length
                if (totalLen <= 0L) {
                    // Fallback for SAF providers that report UNKNOWN_LENGTH (-1)
                    val sb = StringBuilder()
                    sb.append("HTTP/1.1 200 OK\r\n")
                    sb.append("Content-Type: $mimeType\r\n")
                    sb.append("Access-Control-Allow-Origin: *\r\n")
                    sb.append("Connection: close\r\n\r\n")
                    output.write(sb.toString().toByteArray(Charsets.US_ASCII))
                    afd.createInputStream().use { fis ->
                        fis.copyTo(output, 32 * 1024)
                    }
                    output.flush()
                    return false
                }
                val (start, end, isPartial) = parseRange(rangeHeader, totalLen)
                val lengthToSend = (end - start + 1).coerceAtLeast(0L)
                val statusLine = if (isPartial) "HTTP/1.1 206 Partial Content" else "HTTP/1.1 200 OK"
                val sb = StringBuilder()
                sb.append("$statusLine\r\n")
                sb.append("Content-Type: $mimeType\r\n")
                sb.append("Access-Control-Allow-Origin: *\r\n")
                sb.append("Accept-Ranges: bytes\r\n")
                if (isPartial && totalLen > 0) {
                    sb.append("Content-Range: bytes $start-$end/$totalLen\r\n")
                }
                sb.append("Content-Length: $lengthToSend\r\n")
                sb.append("Connection: ${if (allowKeepAlive) "keep-alive" else "close"}\r\n\r\n")
                output.write(sb.toString().toByteArray(Charsets.US_ASCII))

                afd.createInputStream().use { fis ->
                    if (start > 0) fis.skip(start)
                    var remaining = lengthToSend
                    val buf = ByteArray(32 * 1024)
                    while (remaining > 0) {
                        val toRead = minOf(buf.size.toLong(), remaining).toInt()
                        val n = fis.read(buf, 0, toRead)
                        if (n <= 0) break
                        output.write(buf, 0, n)
                        remaining -= n
                    }
                }
                output.flush()
                allowKeepAlive
            } ?: false
        } catch (_: Throwable) {
            false
        }
    }

    private fun rewriteHlsManifest(manifest: String, baseUrl: String, routeId: String): String {
        val baseUri = runCatching { URI(baseUrl) }.getOrNull() ?: return manifest
        val out = StringBuilder(manifest.length + 256)
        manifest.lineSequence().forEach { rawLine ->
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) {
                out.appendLine()
            } else if (trimmed.startsWith("#")) {
                // Rewrite URI="..." attributes inside #EXT-X-KEY or #EXT-X-MAP
                val rewrittenTag = Regex("""URI="([^"]+)"""").replace(trimmed) { match ->
                    val resolved = runCatching { baseUri.resolve(match.groupValues[1]).toString() }.getOrDefault(match.groupValues[1])
                    registerOrigin(resolved)
                    """URI="/seg/$sessionToken/$routeId/${encodeUrlSafe(resolved)}""""
                }
                out.appendLine(rewrittenTag)
            } else {
                val resolved = runCatching { baseUri.resolve(trimmed).toString() }.getOrDefault(trimmed)
                registerOrigin(resolved)
                out.appendLine("/seg/$sessionToken/$routeId/${encodeUrlSafe(resolved)}")
            }
        }
        return out.toString()
    }

    private fun writeSimpleResponse(
        output: OutputStream,
        code: Int,
        reason: String,
        headers: Map<String, String>,
        body: ByteArray,
        keepAlive: Boolean
    ) {
        val sb = StringBuilder()
        sb.append("HTTP/1.1 $code $reason\r\n")
        sb.append("Access-Control-Allow-Origin: *\r\n")
        sb.append("Access-Control-Allow-Methods: GET, HEAD, OPTIONS\r\n")
        sb.append("Access-Control-Allow-Headers: Range, Origin, Content-Type\r\n")
        headers.forEach { (k, v) -> sb.append("$k: $v\r\n") }
        sb.append("Content-Length: ${body.size}\r\n")
        sb.append("Connection: ${if (keepAlive) "keep-alive" else "close"}\r\n\r\n")
        output.write(sb.toString().toByteArray(Charsets.US_ASCII))
        if (body.isNotEmpty()) output.write(body)
        output.flush()
    }

    internal fun registerOrigin(url: String) {
        originOf(url)?.let { allowedOrigins.add(it) }
    }

    internal fun isOriginAllowed(url: String): Boolean {
        val origin = originOf(url) ?: return false
        return allowedOrigins.contains(origin)
    }

    companion object {
        fun originOf(url: String): String? {
            return runCatching {
                val uri = URI(url)
                val scheme = uri.scheme?.lowercase() ?: return null
                val host = uri.host?.lowercase() ?: return null
                val port = if (uri.port > 0) ":${uri.port}" else ""
                "$scheme://$host$port"
            }.getOrNull()
        }

        fun guessMimeType(url: String): String {
            val l = url.lowercase()
            return when {
                l.contains(".m3u8") -> "application/vnd.apple.mpegurl"
                l.contains(".mpd") -> "application/dash+xml"
                l.contains(".mp4") -> "video/mp4"
                l.contains(".mkv") -> "video/x-matroska"
                l.contains(".webm") -> "video/webm"
                l.contains(".mp3") -> "audio/mpeg"
                l.contains(".m4a") || l.contains(".aac") -> "audio/mp4"
                l.contains(".flac") -> "audio/flac"
                l.contains(".wav") -> "audio/wav"
                l.contains(".ogg") -> "audio/ogg"
                l.contains(".png") -> "image/png"
                l.contains(".webp") -> "image/webp"
                l.contains(".gif") -> "image/gif"
                l.contains(".jpg") || l.contains(".jpeg") -> "image/jpeg"
                else -> "video/mp2t"
            }
        }

        fun extensionForMime(mimeType: String): String {
            val l = mimeType.lowercase().substringBefore(';').trim()
            return when {
                l == "image/png" -> ".png"
                l == "image/webp" -> ".webp"
                l == "image/gif" -> ".gif"
                l.startsWith("image/") -> ".jpg"
                l == "audio/mpeg" || l == "audio/mp3" -> ".mp3"
                l == "audio/flac" -> ".flac"
                l == "audio/wav" || l == "audio/x-wav" -> ".wav"
                l == "audio/ogg" -> ".ogg"
                l.startsWith("audio/") -> ".m4a"
                l == "video/x-matroska" -> ".mkv"
                l == "video/webm" -> ".webm"
                l == "video/mp2t" -> ".ts"
                else -> ".mp4"
            }
        }

        fun resolveBestLanIpv4(context: Context): String? {
            // 1. Prefer ConnectivityManager active Wi-Fi or Ethernet non-VPN network
            runCatching {
                val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
                val active = cm.activeNetwork
                val caps = cm.getNetworkCapabilities(active)
                val isLan = caps != null &&
                    (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) &&
                    !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
                if (isLan) {
                    val lp = cm.getLinkProperties(active)
                    val v4 = lp?.linkAddresses
                        ?.map { it.address }
                        ?.firstOrNull { it is Inet4Address && !it.isLoopbackAddress && it.isSiteLocalAddress }
                    if (v4 != null) return v4.hostAddress
                }
            }
            // 2. Fallback: enumerate non-VPN site-local Wi-Fi/Ethernet interfaces
            return runCatching {
                NetworkInterface.getNetworkInterfaces()?.toList()
                    ?.filter { it.isUp && !it.isLoopback && !it.name.startsWith("tun") && !it.name.startsWith("ppp") }
                    ?.sortedByDescending { it.name.startsWith("wlan") || it.name.startsWith("eth") }
                    ?.flatMap { it.inetAddresses.toList() }
                    ?.firstOrNull { it is Inet4Address && !it.isLoopbackAddress && it.isSiteLocalAddress }
                    ?.hostAddress
            }.getOrNull()
        }

        fun parseRange(rangeHeader: String?, totalLen: Long): Triple<Long, Long, Boolean> {
            if (rangeHeader.isNullOrBlank() || !rangeHeader.startsWith("bytes=") || totalLen <= 0L) {
                return Triple(0L, (totalLen - 1).coerceAtLeast(0L), false)
            }
            val spec = rangeHeader.removePrefix("bytes=").substringBefore(',').trim()
            val dash = spec.indexOf('-')
            if (dash < 0) return Triple(0L, totalLen - 1, false)
            val start = spec.substring(0, dash).toLongOrNull() ?: 0L
            val end = spec.substring(dash + 1).toLongOrNull()?.coerceAtMost(totalLen - 1) ?: (totalLen - 1)
            return Triple(start.coerceAtLeast(0L), end.coerceAtLeast(start), true)
        }

        private fun encodeUrlSafe(value: String): String =
            Base64.encodeToString(value.toByteArray(Charsets.UTF_8), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

        private fun decodeUrlSafe(encoded: String): String =
            runCatching { String(Base64.decode(encoded, Base64.URL_SAFE), Charsets.UTF_8) }.getOrDefault("")

        private fun generateToken(): String {
            val bytes = ByteArray(12)
            SecureRandom().nextBytes(bytes)
            return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        }
    }
}
