package com.example.data.transfer

import com.example.data.db.PlaylistEntity
import okio.ByteString.Companion.decodeBase64
import okio.ByteString.Companion.toByteString
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.security.SecureRandom
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

data class PlaylistTransferItem(
    val name: String,
    val source: String, // "xtream" | "m3u_url" | "stalker"
    val url: String = "",
    val username: String = "",
    val password: String = "",
    val stalkerPortal: String = "",
    val stalkerMac: String = "",
    val stalkerProfile: String = "MAG254",
    val backupHostsJson: String = "[]",
    val customHeadersJson: String = "{}",
    val epgUrl: String = ""
)

data class PlaylistTransferBundle(
    val version: Int = 1,
    val senderDevice: String = "KIZILKAN Cihaz",
    val createdAtMs: Long = System.currentTimeMillis(),
    val items: List<PlaylistTransferItem> = emptyList()
)

/**
 * End-to-end encrypted playlist transfer codec (PBKDF2-HMAC-SHA256 + AES-256-GCM + GZIP).
 * Uses compact binary framing + Okio Base64Url so codes are short, shareable as single-line
 * `KZK1:...` strings or `.kzlist` files, compatible with minSdk 24+, and 100% pure-JVM testable.
 */
object PlaylistTransferCrypto {
    const val CODE_PREFIX = "KZK1:"
    private const val FORMAT_MAGIC = 0x4B5A5431 // "KZT1"
    private const val SALT_LEN = 16
    private const val IV_LEN = 12
    private const val PBKDF2_ITERATIONS = 45_000
    private val secureRandom = SecureRandom()

    fun fromPlaylists(
        playlists: List<PlaylistEntity>,
        senderDevice: String
    ): PlaylistTransferBundle {
        val transferable = playlists
            .filter { it.source in listOf("xtream", "m3u_url", "stalker") }
            .map { pl ->
                PlaylistTransferItem(
                    name = pl.name,
                    source = pl.source,
                    url = pl.url,
                    username = pl.username,
                    password = pl.password,
                    stalkerPortal = pl.stalkerPortal,
                    stalkerMac = pl.stalkerMac,
                    stalkerProfile = pl.stalkerProfile.ifBlank { "MAG254" },
                    backupHostsJson = pl.backupHostsJson,
                    customHeadersJson = pl.customHeadersJson,
                    epgUrl = pl.epgUrl
                )
            }
        return PlaylistTransferBundle(
            version = 1,
            senderDevice = senderDevice.ifBlank { "KIZILKAN Cihaz" },
            createdAtMs = System.currentTimeMillis(),
            items = transferable
        )
    }

    fun encryptToCode(bundle: PlaylistTransferBundle, secret: String): String {
        val cleanSecret = secret.trim()
        require(cleanSecret.length >= 4) { "Aktarım PIN'i veya parolası en az 4 karakter olmalıdır." }
        require(bundle.items.isNotEmpty()) { "Aktarılacak en az bir oynatma listesi seçin." }

        val plainBytes = serializeAndGzip(bundle)
        val salt = ByteArray(SALT_LEN).also { secureRandom.nextBytes(it) }
        val iv = ByteArray(IV_LEN).also { secureRandom.nextBytes(it) }
        val key = deriveKey(cleanSecret, salt)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        val cipherBytes = cipher.doFinal(plainBytes)

        val combined = ByteArray(SALT_LEN + IV_LEN + cipherBytes.size)
        System.arraycopy(salt, 0, combined, 0, SALT_LEN)
        System.arraycopy(iv, 0, combined, SALT_LEN, IV_LEN)
        System.arraycopy(cipherBytes, 0, combined, SALT_LEN + IV_LEN, cipherBytes.size)

        return CODE_PREFIX + combined.toByteString().base64Url().trimEnd('=')
    }

    fun decryptFromCode(rawInput: String, secret: String): PlaylistTransferBundle {
        val cleanSecret = secret.trim()
        require(cleanSecret.length >= 4) { "PIN veya parola en az 4 karakter olmalıdır." }

        val trimmed = rawInput.trim()
        val payloadB64 = when {
            trimmed.startsWith(CODE_PREFIX, ignoreCase = true) -> trimmed.substring(CODE_PREFIX.length).trim()
            else -> throw IllegalArgumentException("Geçersiz aktarım kodu biçimi (KZK1: ile başlamalıdır).")
        }

        // Convert base64url to standard base64 for Okio decodeBase64
        val stdB64 = buildString(payloadB64.length + 4) {
            payloadB64.forEach { ch ->
                when (ch) {
                    '-' -> append('+')
                    '_' -> append('/')
                    else -> if (!ch.isWhitespace()) append(ch)
                }
            }
            val rem = length % 4
            if (rem == 2) append("==")
            else if (rem == 3) append("=")
        }
        val combined = stdB64.decodeBase64()?.toByteArray()
            ?: throw IllegalArgumentException("Aktarım kodu bozuk veya eksik.")
        require(combined.size > SALT_LEN + IV_LEN + 16) { "Aktarım paketi eksik." }

        val salt = combined.copyOfRange(0, SALT_LEN)
        val iv = combined.copyOfRange(SALT_LEN, SALT_LEN + IV_LEN)
        val cipherBytes = combined.copyOfRange(SALT_LEN + IV_LEN, combined.size)

        val key = deriveKey(cleanSecret, salt)
        val plainBytes = try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            cipher.doFinal(cipherBytes)
        } catch (_: Exception) {
            throw SecurityException("PIN / parola hatalı veya aktarım paketi doğrulanamadı.")
        }

        return gunzipAndDeserialize(plainBytes)
    }

    private fun deriveKey(secret: String, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(secret.toCharArray(), salt, PBKDF2_ITERATIONS, 256)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        return SecretKeySpec(factory.generateSecret(spec).encoded, "AES")
    }

    private fun serializeAndGzip(bundle: PlaylistTransferBundle): ByteArray {
        val baos = ByteArrayOutputStream()
        GZIPOutputStream(baos).use { gz ->
            DataOutputStream(gz).use { out ->
                out.writeInt(FORMAT_MAGIC)
                out.writeInt(bundle.version)
                out.writeUTF(bundle.senderDevice)
                out.writeLong(bundle.createdAtMs)
                out.writeInt(bundle.items.size)
                bundle.items.forEach { item ->
                    out.writeUTF(item.name)
                    out.writeUTF(item.source)
                    out.writeUTF(item.url)
                    out.writeUTF(item.username)
                    out.writeUTF(item.password)
                    out.writeUTF(item.stalkerPortal)
                    out.writeUTF(item.stalkerMac)
                    out.writeUTF(item.stalkerProfile)
                    out.writeUTF(item.backupHostsJson)
                    out.writeUTF(item.customHeadersJson)
                    out.writeUTF(item.epgUrl)
                }
            }
        }
        return baos.toByteArray()
    }

    private fun gunzipAndDeserialize(bytes: ByteArray): PlaylistTransferBundle {
        GZIPInputStream(ByteArrayInputStream(bytes)).use { gz ->
            DataInputStream(gz).use { inp ->
                val magic = inp.readInt()
                require(magic == FORMAT_MAGIC) { "Bilinmeyen aktarım paketi başlığı." }
                val version = inp.readInt()
                val sender = inp.readUTF()
                val created = inp.readLong()
                val count = inp.readInt().coerceIn(0, 200)
                val items = buildList(count) {
                    repeat(count) {
                        add(
                            PlaylistTransferItem(
                                name = inp.readUTF(),
                                source = inp.readUTF(),
                                url = inp.readUTF(),
                                username = inp.readUTF(),
                                password = inp.readUTF(),
                                stalkerPortal = inp.readUTF(),
                                stalkerMac = inp.readUTF(),
                                stalkerProfile = inp.readUTF(),
                                backupHostsJson = inp.readUTF(),
                                customHeadersJson = inp.readUTF(),
                                epgUrl = inp.readUTF()
                            )
                        )
                    }
                }
                return PlaylistTransferBundle(
                    version = version,
                    senderDevice = sender,
                    createdAtMs = created,
                    items = items
                )
            }
        }
    }
}
