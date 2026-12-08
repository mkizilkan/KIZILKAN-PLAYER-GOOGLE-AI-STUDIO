package com.example.data.transfer

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import com.example.data.iptv.ServerCodeResolver
import com.example.data.net.HttpClients
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.SecureRandom
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

enum class LanTransferMode(val wireName: String) {
    RECEIVE("receive"),
    SEND("send")
}

data class DiscoveredLanPeer(
    val serviceName: String,
    val displayName: String,
    val host: String,
    val port: Int,
    val mode: LanTransferMode,
    val itemCount: Int = 0
)

data class LanHostInfo(
    val ip: String,
    val port: Int,
    val pin: String,
    val mode: LanTransferMode,
    val expiresAtMs: Long
) {
    val url: String get() = "http://$ip:$port"
}

/**
 * Ephemeral, PIN-protected LAN HTTP transfer server.
 * - `GET /`: Serves a clean dark-mode mobile Web Form so any phone (even without the app installed!)
 *   can scan the TV QR code and submit Xtream, M3U URL, MAG/Stalker, or Server Code playlists.
 * - `GET /api/info`: Exposes non-sensitive device & mode metadata.
 * - `POST /api/push`: App-to-app E2E encrypted `KZK1:...` bundle push (decrypted & authenticated via 4-digit PIN).
 * - `POST /api/web-push`: Browser web form submission (PIN authenticated, supports Xtream/M3U/MAG/ServerCode).
 * - `GET /api/pull?pin=XXXX`: In SEND mode, returns the PIN-encrypted `KZK1:...` bundle for the receiving device.
 */
class LanTransferServer(
    private val deviceName: String,
    private val mode: LanTransferMode,
    private val outgoingBundle: PlaylistTransferBundle? = null,
    private val onReceivedBundle: (PlaylistTransferBundle) -> Unit = {},
    private val onPinRotated: (newPin: String, reason: String) -> Unit = { _, _ -> },
    private val sessionTtlMs: Long = DEFAULT_SESSION_TTL_MS
) {
    private val running = AtomicBoolean(false)
    private val failedAttempts = AtomicInteger(0)
    private val executor = Executors.newCachedThreadPool()
    private var serverSocket: ServerSocket? = null

    @Volatile
    var currentPin: String = generatePin()
        private set

    @Volatile
    var expiresAtMs: Long = 0L
        private set

    fun start(bindPort: Int = 0): LanHostInfo {
        stop()
        val ss = ServerSocket(bindPort)
        serverSocket = ss
        currentPin = generatePin()
        failedAttempts.set(0)
        expiresAtMs = System.currentTimeMillis() + sessionTtlMs
        running.set(true)

        executor.execute {
            while (running.get()) {
                try {
                    val client = ss.accept()
                    executor.execute { handleClient(client) }
                } catch (_: Throwable) {
                    if (!running.get()) break
                }
            }
        }

        val ip = detectLocalIpv4()
        return LanHostInfo(
            ip = ip,
            port = ss.localPort,
            pin = currentPin,
            mode = mode,
            expiresAtMs = expiresAtMs
        )
    }

    fun stop() {
        running.set(false)
        runCatching { serverSocket?.close() }
        serverSocket = null
    }

    private fun handleClient(socket: Socket) {
        socket.use { s ->
            s.soTimeout = 10_000
            val input = BufferedInputStream(s.getInputStream())
            val output = s.getOutputStream()

            val requestLine = readLineCrlf(input) ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) return
            val method = parts[0].uppercase()
            val fullTarget = parts[1]
            val path = fullTarget.substringBefore("?")
            val queryString = fullTarget.substringAfter("?", "")

            val headers = linkedMapOf<String, String>()
            while (true) {
                val line = readLineCrlf(input) ?: break
                if (line.isEmpty()) break
                val colon = line.indexOf(':')
                if (colon > 0) {
                    headers[line.substring(0, colon).trim().lowercase()] =
                        line.substring(colon + 1).trim()
                }
            }

            val contentLength = headers["content-length"]?.toIntOrNull()?.coerceIn(0, 512 * 1024) ?: 0
            val bodyBytes = if (contentLength > 0) readExact(input, contentLength) else ByteArray(0)
            val bodyText = bodyBytes.toString(Charsets.UTF_8)

            if (System.currentTimeMillis() > expiresAtMs) {
                writeResponse(output, 410, "application/json", """{"ok":false,"error":"Oturum süresi doldu. Yeni QR oluşturun."}""")
                return
            }

            when {
                method == "GET" && path == "/" -> {
                    writeResponse(output, 200, "text/html; charset=utf-8", renderWebPortalHtml())
                }
                method == "GET" && path == "/api/info" -> {
                    val count = outgoingBundle?.items?.size ?: 0
                    val safeName = escapeJson(deviceName)
                    writeResponse(
                        output,
                        200,
                        "application/json",
                        """{"ok":true,"device":"$safeName","mode":"${mode.wireName}","itemCount":$count,"version":1}"""
                    )
                }
                method == "POST" && path == "/api/push" -> {
                    handleEncryptedPush(bodyText, output)
                }
                method == "POST" && path == "/api/web-push" -> {
                    handleWebFormPush(bodyText, output)
                }
                method == "GET" && path == "/api/pull" -> {
                    handleEncryptedPull(queryString, output)
                }
                else -> {
                    writeResponse(output, 404, "application/json", """{"ok":false,"error":"Bulunamadı"}""")
                }
            }
        }
    }

    private fun handleEncryptedPush(bodyText: String, output: OutputStream) {
        if (mode != LanTransferMode.RECEIVE) {
            writeResponse(output, 405, "application/json", """{"ok":false,"error":"Bu cihaz alma modunda değil."}""")
            return
        }
        val pin = currentPin
        try {
            val bundle = PlaylistTransferCrypto.decryptFromCode(bodyText.trim(), pin)
            failedAttempts.set(0)
            onReceivedBundle(bundle)
            writeResponse(
                output,
                200,
                "application/json",
                """{"ok":true,"count":${bundle.items.size},"message":"${bundle.items.size} liste cihaza ulaştı."}"""
            )
        } catch (sec: SecurityException) {
            onFailedPinAttempt()
            writeResponse(output, 401, "application/json", """{"ok":false,"error":"${escapeJson(sec.message ?: "Hatalı PIN")}"}""")
        } catch (err: Exception) {
            writeResponse(output, 400, "application/json", """{"ok":false,"error":"${escapeJson(err.message ?: "Geçersiz paket")}"}""")
        }
    }

    private fun handleWebFormPush(bodyText: String, output: OutputStream) {
        if (mode != LanTransferMode.RECEIVE) {
            writeResponse(output, 405, "application/json", """{"ok":false,"error":"Bu cihaz alma modunda değil."}""")
            return
        }
        val fields = parseFormOrJsonFields(bodyText)
        val pin = fields["pin"].orEmpty().trim()
        if (pin != currentPin) {
            onFailedPinAttempt()
            writeResponse(output, 401, "application/json", """{"ok":false,"error":"4 haneli PIN hatalı!"}""")
            return
        }
        failedAttempts.set(0)

        val kind = fields["kind"].orEmpty().lowercase()
        val nameInput = fields["name"].orEmpty().trim()
        val item: PlaylistTransferItem? = when (kind) {
            "xtream" -> {
                val host = fields["host"].orEmpty().trim()
                val user = fields["username"].orEmpty().trim()
                val pass = fields["password"].orEmpty().trim()
                if (host.isBlank() || user.isBlank() || pass.isBlank()) null
                else PlaylistTransferItem(
                    name = nameInput.ifBlank { host.substringAfter("://").substringBefore("/") },
                    source = "xtream",
                    url = host,
                    username = user,
                    password = pass,
                    epgUrl = fields["epg"].orEmpty().trim()
                )
            }
            "m3u", "m3u_url" -> {
                val url = fields["url"].orEmpty().trim()
                if (url.isBlank()) null
                else PlaylistTransferItem(
                    name = nameInput.ifBlank { "M3U Liste" },
                    source = "m3u_url",
                    url = url,
                    epgUrl = fields["epg"].orEmpty().trim()
                )
            }
            "stalker", "mag" -> {
                val portal = fields["portal"].orEmpty().trim()
                val mac = fields["mac"].orEmpty().trim().uppercase()
                if (portal.isBlank() || mac.isBlank()) null
                else PlaylistTransferItem(
                    name = nameInput.ifBlank { "MAG ${mac.takeLast(5)}" },
                    source = "stalker",
                    stalkerPortal = portal,
                    stalkerMac = mac,
                    stalkerProfile = fields["profile"].orEmpty().ifBlank { "MAG254" }
                )
            }
            "code" -> {
                val rawCode = fields["code"].orEmpty().trim()
                if (rawCode.startsWith(PlaylistTransferCrypto.CODE_PREFIX, ignoreCase = true)) {
                    val codePass = fields["codePass"].orEmpty().trim().ifBlank { pin }
                    return try {
                        val decoded = PlaylistTransferCrypto.decryptFromCode(rawCode, codePass)
                        onReceivedBundle(decoded)
                        writeResponse(output, 200, "application/json", """{"ok":true,"count":${decoded.items.size},"message":"${decoded.items.size} liste TV'ye iletildi."}""")
                    } catch (e: Exception) {
                        writeResponse(output, 400, "application/json", """{"ok":false,"error":"${escapeJson(e.message ?: "Kod çözülemedi")}"}""")
                    }
                }
                val parsed = ServerCodeResolver.resolve(rawCode)
                if (parsed == null) null
                else when (parsed.kind) {
                    "xtream" -> PlaylistTransferItem(
                        name = nameInput.ifBlank { parsed.displayName },
                        source = "xtream",
                        url = parsed.host,
                        username = parsed.username,
                        password = parsed.password
                    )
                    "stalker" -> PlaylistTransferItem(
                        name = nameInput.ifBlank { parsed.displayName },
                        source = "stalker",
                        stalkerPortal = parsed.host,
                        stalkerMac = parsed.macAddress
                    )
                    else -> PlaylistTransferItem(
                        name = nameInput.ifBlank { parsed.displayName },
                        source = "m3u_url",
                        url = parsed.m3uUrl.ifBlank { parsed.host }
                    )
                }
            }
            else -> null
        }

        if (item == null) {
            writeResponse(output, 400, "application/json", """{"ok":false,"error":"Lütfen gerekli liste alanlarını doldurun."}""")
            return
        }

        val bundle = PlaylistTransferBundle(
            senderDevice = "Web Tarayıcı",
            items = listOf(item)
        )
        onReceivedBundle(bundle)
        writeResponse(
            output,
            200,
            "application/json",
            """{"ok":true,"count":1,"message":"${escapeJson(item.name)} TV ekranına iletildi. TV'den onaylayın."}"""
        )
    }

    private fun handleEncryptedPull(queryString: String, output: OutputStream) {
        if (mode != LanTransferMode.SEND || outgoingBundle == null || outgoingBundle.items.isEmpty()) {
            writeResponse(output, 405, "application/json", """{"ok":false,"error":"Bu cihazda paylaşılan liste yok."}""")
            return
        }
        val params = parseQueryParams(queryString)
        val pin = params["pin"].orEmpty().trim()
        if (pin != currentPin) {
            onFailedPinAttempt()
            writeResponse(output, 401, "application/json", """{"ok":false,"error":"4 haneli PIN hatalı!"}""")
            return
        }
        failedAttempts.set(0)
        val encrypted = PlaylistTransferCrypto.encryptToCode(outgoingBundle, pin)
        if (params["download"] == "1") {
            val header = "HTTP/1.1 200 OK\r\n" +
                "Content-Type: application/octet-stream\r\n" +
                "Content-Disposition: attachment; filename=\"kizilkan-listeler.kzlist\"\r\n" +
                "Content-Length: ${encrypted.toByteArray(Charsets.UTF_8).size}\r\n" +
                "Connection: close\r\n\r\n"
            output.write(header.toByteArray(Charsets.UTF_8))
            output.write(encrypted.toByteArray(Charsets.UTF_8))
            output.flush()
        } else {
            writeResponse(output, 200, "text/plain; charset=utf-8", encrypted)
        }
    }

    private fun onFailedPinAttempt() {
        val count = failedAttempts.incrementAndGet()
        if (count >= 3) {
            failedAttempts.set(0)
            val rotated = generatePin()
            currentPin = rotated
            onPinRotated(rotated, "3 hatalı PIN denemesi nedeniyle güvenlik PIN'i yenilendi.")
        }
    }

    private fun renderWebPortalHtml(): String {
        val safeTitle = deviceName.replace("<", "").replace(">", "")
        if (mode == LanTransferMode.SEND) {
            val count = outgoingBundle?.items?.size ?: 0
            return """
                <!DOCTYPE html><html lang="tr"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
                <title>KIZILKAN Player • Liste İndir</title>
                <style>
                body{margin:0;font-family:system-ui,-apple-system,sans-serif;background:#0D0F14;color:#F5F7FA;padding:20px;display:flex;justify-content:center}
                .card{width:100%;max-width:460px;background:#171A22;border:1px solid #2A303E;border-radius:16px;padding:20px}
                h1{font-size:20px;margin:0 0 6px;color:#E50914}p{font-size:13px;color:#A5AEBF;margin:0 0 16px}
                input,button{width:100%;box-sizing:border-box;padding:12px;border-radius:10px;border:1px solid #2F3646;font-size:15px;margin-bottom:12px}
                input{background:#0E1117;color:#FFF}button{background:#E50914;color:#FFF;border:none;font-weight:700;cursor:pointer}
                </style></head><body><div class="card">
                <h1>KIZILKAN Player</h1>
                <p><b>$safeTitle</b> cihazından <b>$count</b> oynatma listesi paylaşıma hazır. Şifreli .kzlist dosyasını indirmek için ekrandaki 4 haneli PIN'i girin.</p>
                <input id="pin" maxlength="4" inputmode="numeric" placeholder="4 Haneli PIN">
                <button onclick="var p=document.getElementById('pin').value.trim();if(p.length===4)location.href='/api/pull?download=1&pin='+encodeURIComponent(p);">Şifreli .kzlist Dosyasını İndir</button>
                </div></body></html>
            """.trimIndent()
        }

        return """
            <!DOCTYPE html><html lang="tr"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
            <title>KIZILKAN Player • TV'ye Liste Gönder</title>
            <style>
            body{margin:0;font-family:system-ui,-apple-system,sans-serif;background:#0D0F14;color:#F5F7FA;padding:18px;display:flex;justify-content:center}
            .card{width:100%;max-width:500px;background:#171A22;border:1px solid #2A303E;border-radius:16px;padding:20px}
            h1{font-size:20px;margin:0 0 4px;color:#E50914}.sub{font-size:13px;color:#A5AEBF;margin:0 0 16px}
            .tabs{display:grid;grid-template-columns:repeat(4,1fr);gap:6px;margin-bottom:14px}
            .tab{padding:9px 4px;border-radius:10px;border:1px solid #2F3646;background:#11141B;color:#C5CDD9;font-weight:600;font-size:12px;cursor:pointer}
            .tab.active{background:#E50914;border-color:#E50914;color:#FFF}
            label{display:block;font-size:12px;color:#A5AEBF;margin:8px 0 4px}
            input,textarea{width:100%;box-sizing:border-box;padding:11px;border-radius:10px;border:1px solid #2F3646;background:#0E1117;color:#FFF;font-size:14px}
            .btn{width:100%;margin-top:16px;padding:14px;border-radius:12px;border:none;background:#E50914;color:#FFF;font-size:15px;font-weight:700;cursor:pointer}
            .msg{margin-top:12px;padding:10px;border-radius:10px;font-size:13px;display:none}
            .ok{background:#123524;color:#7CE8A8;display:block}.err{background:#3A1418;color:#FF8B94;display:block}
            .pane{display:none}.pane.show{display:block}
            </style></head><body><div class="card">
            <h1>KIZILKAN Player • Wi-Fi Gönderici</h1>
            <p class="sub">Hedef cihaz: <b>$safeTitle</b> — Bilgileri girip ekrandaki 4 haneli PIN ile gönderin.</p>
            <div class="tabs">
              <button class="tab active" onclick="setKind('xtream',this)">Xtream</button>
              <button class="tab" onclick="setKind('m3u',this)">M3U URL</button>
              <button class="tab" onclick="setKind('stalker',this)">MAG</button>
              <button class="tab" onclick="setKind('code',this)">Hızlı Kod</button>
            </div>
            <label>4 Haneli Güvenlik PIN'i (TV ekranındaki)</label>
            <input id="pin" maxlength="4" inputmode="numeric" placeholder="Örn: 4829">
            <label>Liste Adı (isteğe bağlı)</label>
            <input id="name" placeholder="Örn: Ev IPTV">
            <div id="p-xtream" class="pane show">
              <label>Sunucu Adresi</label><input id="host" placeholder="http://sunucu:8080">
              <label>Kullanıcı Adı</label><input id="username" placeholder="kullanici">
              <label>Şifre</label><input id="password" type="password" placeholder="sifre">
            </div>
            <div id="p-m3u" class="pane">
              <label>M3U / M3U8 Adresi</label><input id="url" placeholder="http://.../playlist.m3u">
            </div>
            <div id="p-stalker" class="pane">
              <label>MAG Portal URL</label><input id="portal" placeholder="http://portal.com/c/">
              <label>MAC Adresi</label><input id="mac" placeholder="00:1A:79:XX:XX:XX">
            </div>
            <div id="p-code" class="pane">
              <label>Sunucu Kodu veya Şifreli KZK1:... Kodu</label>
              <textarea id="code" rows="3" placeholder="host|user|pass, get.php linki veya KZK1:..."></textarea>
            </div>
            <button class="btn" onclick="send()">Cihaza Gönder</button>
            <div id="msg" class="msg"></div>
            </div>
            <script>
            var kind='xtream';
            function setKind(k,el){kind=k;document.querySelectorAll('.tab').forEach(b=>b.classList.remove('active'));el.classList.add('active');document.querySelectorAll('.pane').forEach(p=>p.classList.remove('show'));document.getElementById('p-'+k).classList.add('show');}
            async function send(){
              var m=document.getElementById('msg');m.className='msg';m.textContent='';
              var fd=new URLSearchParams({kind:kind,pin:v('pin'),name:v('name'),host:v('host'),username:v('username'),password:v('password'),url:v('url'),portal:v('portal'),mac:v('mac'),code:v('code')});
              try{
                var r=await fetch('/api/web-push',{method:'POST',headers:{'Content-Type':'application/x-www-form-urlencoded'},body:fd.toString()});
                var j=await r.json();
                m.textContent=j.message||j.error||'İşlem tamamlandı.';
                m.className='msg '+(j.ok?'ok':'err');
              }catch(e){m.textContent='Bağlantı hatası: '+e;m.className='msg err';}
            }
            function v(id){var e=document.getElementById(id);return e?e.value.trim():'';}
            </script></body></html>
        """.trimIndent()
    }

    private fun readLineCrlf(input: BufferedInputStream): String? {
        val baos = ByteArrayOutputStream()
        var prev = -1
        while (true) {
            val b = input.read()
            if (b == -1) return if (baos.size() == 0) null else baos.toString("UTF-8")
            if (b == '\n'.code) {
                val bytes = baos.toByteArray()
                val len = if (prev == '\r'.code && bytes.isNotEmpty()) bytes.size - 1 else bytes.size
                return String(bytes, 0, len, Charsets.UTF_8)
            }
            baos.write(b)
            prev = b
        }
    }

    private fun readExact(input: BufferedInputStream, len: Int): ByteArray {
        val buf = ByteArray(len)
        var readTotal = 0
        while (readTotal < len) {
            val r = input.read(buf, readTotal, len - readTotal)
            if (r <= 0) break
            readTotal += r
        }
        return if (readTotal == len) buf else buf.copyOf(readTotal)
    }

    private fun writeResponse(output: OutputStream, status: Int, contentType: String, body: String) {
        val statusText = when (status) {
            200 -> "OK"
            400 -> "Bad Request"
            401 -> "Unauthorized"
            404 -> "Not Found"
            405 -> "Method Not Allowed"
            410 -> "Gone"
            else -> "Error"
        }
        val bodyBytes = body.toByteArray(Charsets.UTF_8)
        val header = "HTTP/1.1 $status $statusText\r\n" +
            "Content-Type: $contentType\r\n" +
            "Content-Length: ${bodyBytes.size}\r\n" +
            "Cache-Control: no-store\r\n" +
            "Connection: close\r\n\r\n"
        output.write(header.toByteArray(Charsets.UTF_8))
        output.write(bodyBytes)
        output.flush()
    }

    companion object {
        const val DEFAULT_SESSION_TTL_MS = 5 * 60_000L
        private val random = SecureRandom()

        fun generatePin(): String = (1000 + random.nextInt(9000)).toString()

        fun detectLocalIpv4(): String {
            return runCatching {
                val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                val candidates = mutableListOf<Pair<Int, String>>()
                for (nif in interfaces) {
                    if (!nif.isUp || nif.isLoopback || nif.isVirtual) continue
                    val name = nif.name.lowercase()
                    val priority = when {
                        name.startsWith("wlan") -> 1
                        name.startsWith("eth") -> 2
                        name.startsWith("en") -> 3
                        else -> 4
                    }
                    for (addr in nif.inetAddresses.toList()) {
                        if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                            candidates.add(priority to (addr.hostAddress ?: continue))
                        }
                    }
                }
                candidates.minByOrNull { it.first }?.second ?: "127.0.0.1"
            }.getOrDefault("127.0.0.1")
        }

        private fun parseQueryParams(query: String): Map<String, String> {
            if (query.isBlank()) return emptyMap()
            return query.split("&").mapNotNull { pair ->
                val idx = pair.indexOf('=')
                if (idx <= 0) null
                else URLDecoder.decode(pair.substring(0, idx), "UTF-8") to
                    URLDecoder.decode(pair.substring(idx + 1), "UTF-8")
            }.toMap()
        }

        private fun parseFormOrJsonFields(body: String): Map<String, String> {
            val trimmed = body.trim()
            if (trimmed.startsWith("{")) {
                val regex = Regex(""""([^"]+)"\s*:\s*"((?:\\.|[^"\\])*)"""")
                return regex.findAll(trimmed).associate { m ->
                    m.groupValues[1] to m.groupValues[2].replace("\\\"", "\"").replace("\\\\", "\\")
                }
            }
            return parseQueryParams(trimmed)
        }

        private fun escapeJson(raw: String): String =
            raw.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ").replace("\r", " ")
    }
}

/**
 * LAN HTTP client for pushing or pulling encrypted playlist bundles directly between phones and TVs.
 */
object LanTransferClient {
    private val infoRegex = Regex(""""(device|mode|itemCount)"\s*:\s*(?:"([^"]*)"|(\d+))""")

    suspend fun probePeer(host: String, port: Int): DiscoveredLanPeer? = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("http://$host:$port/api/info").get().build()
            HttpClients.probeClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val body = resp.body?.string().orEmpty()
                val map = infoRegex.findAll(body).associate { m ->
                    m.groupValues[1] to (m.groupValues[2].ifEmpty { m.groupValues[3] })
                }
                val device = map["device"].orEmpty().ifBlank { host }
                val mode = if (map["mode"] == LanTransferMode.SEND.wireName) LanTransferMode.SEND else LanTransferMode.RECEIVE
                val count = map["itemCount"]?.toIntOrNull() ?: 0
                DiscoveredLanPeer(
                    serviceName = "$host:$port",
                    displayName = device,
                    host = host,
                    port = port,
                    mode = mode,
                    itemCount = count
                )
            }
        }.getOrNull()
    }

    suspend fun pushToPeer(
        host: String,
        port: Int,
        pin: String,
        bundle: PlaylistTransferBundle
    ): String = withContext(Dispatchers.IO) {
        val encrypted = PlaylistTransferCrypto.encryptToCode(bundle, pin)
        val req = Request.Builder()
            .url("http://$host:$port/api/push")
            .post(encrypted.toRequestBody("text/plain; charset=utf-8".toMediaType()))
            .build()
        HttpClients.apiClient.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                val errMatch = Regex(""""error"\s*:\s*"([^"]*)"""").find(body)?.groupValues?.getOrNull(1)
                throw IllegalStateException(errMatch ?: "Gönderim başarısız (HTTP ${resp.code})")
            }
            "${bundle.items.size} oynatma listesi hedef cihaza gönderildi."
        }
    }

    suspend fun pullFromPeer(
        host: String,
        port: Int,
        pin: String
    ): PlaylistTransferBundle = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("http://$host:$port/api/pull?pin=${pin.trim()}")
            .get()
            .build()
        HttpClients.apiClient.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                val errMatch = Regex(""""error"\s*:\s*"([^"]*)"""").find(body)?.groupValues?.getOrNull(1)
                throw IllegalStateException(errMatch ?: "Alım başarısız (HTTP ${resp.code})")
            }
            PlaylistTransferCrypto.decryptFromCode(body.trim(), pin)
        }
    }
}

/**
 * Zero-permission Android NsdManager (mDNS) advertiser & discoverer for automatic
 * Phone <-> TV discovery on the same Wi-Fi network.
 */
class LanNsdDiscovery(context: Context) {
    private val nsdManager = context.applicationContext.getSystemService(Context.NSD_SERVICE) as? NsdManager
    private var registrationListener: NsdManager.RegistrationListener? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private var registeredServiceName: String? = null

    private val _peers = MutableStateFlow<List<DiscoveredLanPeer>>(emptyList())
    val peers: StateFlow<List<DiscoveredLanPeer>> = _peers.asStateFlow()

    fun registerService(deviceName: String, mode: LanTransferMode, port: Int) {
        unregisterService()
        val mgr = nsdManager ?: return
        val modeTag = if (mode == LanTransferMode.SEND) "S" else "R"
        val clean = deviceName.replace(Regex("[^A-Za-z0-9 _-]"), "").take(22).ifBlank { "KIZILKAN" }
        val info = NsdServiceInfo().apply {
            serviceName = "KZK_${modeTag}_$clean"
            serviceType = SERVICE_TYPE
            setPort(port)
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {
                registeredServiceName = serviceInfo.serviceName
            }
            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) {
                registeredServiceName = null
            }
            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
        }
        registrationListener = listener
        runCatching { mgr.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener) }
    }

    fun unregisterService() {
        val mgr = nsdManager ?: return
        registrationListener?.let { l -> runCatching { mgr.unregisterService(l) } }
        registrationListener = null
        registeredServiceName = null
    }

    fun startDiscovery() {
        stopDiscovery()
        val mgr = nsdManager ?: return
        _peers.value = emptyList()

        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) = Unit
            override fun onServiceFound(service: NsdServiceInfo) {
                if (service.serviceType != SERVICE_TYPE && !service.serviceType.contains("kizilkansync")) return
                if (service.serviceName == registeredServiceName) return
                resolvePeer(mgr, service)
            }
            override fun onServiceLost(service: NsdServiceInfo) {
                _peers.update { list -> list.filterNot { it.serviceName == service.serviceName } }
            }
            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
        }
        discoveryListener = listener
        runCatching { mgr.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener) }
    }

    @Suppress("DEPRECATION")
    private fun resolvePeer(mgr: NsdManager, service: NsdServiceInfo) {
        runCatching {
            mgr.resolveService(service, object : NsdManager.ResolveListener {
                override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
                override fun onServiceResolved(resolved: NsdServiceInfo) {
                    val host = resolved.host?.hostAddress ?: return
                    val port = resolved.port
                    if (port <= 0) return
                    val rawName = resolved.serviceName.orEmpty()
                    val mode = if (rawName.startsWith("KZK_S_")) LanTransferMode.SEND else LanTransferMode.RECEIVE
                    val display = rawName
                        .removePrefix("KZK_S_")
                        .removePrefix("KZK_R_")
                        .ifBlank { host }
                    val peer = DiscoveredLanPeer(
                        serviceName = rawName,
                        displayName = display,
                        host = host,
                        port = port,
                        mode = mode
                    )
                    _peers.update { list ->
                        (list.filterNot { it.host == host && it.port == port } + peer)
                    }
                }
            })
        }
    }

    fun stopDiscovery() {
        val mgr = nsdManager ?: return
        discoveryListener?.let { l -> runCatching { mgr.stopServiceDiscovery(l) } }
        discoveryListener = null
    }

    fun stopAll() {
        unregisterService()
        stopDiscovery()
    }

    companion object {
        const val SERVICE_TYPE = "_kizilkansync._tcp."

        fun friendlyDeviceName(): String {
            val manu = Build.MANUFACTURER.orEmpty().trim()
            val model = Build.MODEL.orEmpty().trim()
            return when {
                model.startsWith(manu, ignoreCase = true) -> model
                manu.isNotBlank() && model.isNotBlank() -> "$manu $model"
                else -> model.ifBlank { "KIZILKAN Cihaz" }
            }
        }
    }
}
