package com.example.data.backup

import android.util.Base64
import androidx.room.withTransaction
import com.example.data.db.AppDatabase
import com.example.data.db.LibraryStateEntity
import com.example.data.db.PlaylistEntity
import com.example.data.db.ProfileEntity
import com.example.data.prefs.AppPreferences
import com.example.data.prefs.AspectRatioMode
import com.example.data.prefs.BufferProfile
import com.example.data.prefs.PreferredEngine
import com.example.data.prefs.TimeshiftMode
import com.example.data.prefs.PosterGridDensity
import com.example.data.prefs.TvLayoutMode
import com.example.data.prefs.TvModeOverride
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

data class BackupSelection(
    val includeProfiles: Boolean = true,
    val includePlaylists: Boolean = true,
    val includeLibrary: Boolean = true,
    val includeOverrides: Boolean = true,
    val includeGroups: Boolean = true,
    val includeSettings: Boolean = true
)

data class RestoreSummary(
    val profilesCount: Int,
    val playlistsCount: Int,
    val libraryCount: Int,
    val overridesCount: Int = 0,
    val groupsCount: Int = 0
)

/**
 * AES-256-GCM encrypted backup and atomic validated restore with partial BackupSelection support.
 * Validates schema and decrypts fully before touching Room or DataStore.
 */
class BackupCryptoManager(
    private val db: AppDatabase,
    private val prefs: AppPreferences
) {
    suspend fun createEncryptedBackup(
        passphrase: String,
        selection: BackupSelection = BackupSelection()
    ): String = withContext(Dispatchers.IO) {
        require(passphrase.length >= 4) { "Yedekleme parolası en az 4 karakter olmalıdır." }

        val profiles = if (selection.includeProfiles) db.profileDao().getAll() else emptyList()
        val playlists = if (selection.includePlaylists) db.playlistDao().getAll() else emptyList()
        val library = if (selection.includeLibrary) db.libraryStateDao().getAll() else emptyList()
        val overrides = if (selection.includeOverrides) db.channelOverrideDao().getAll() else emptyList()
        val customGroups = if (selection.includeGroups) db.customGroupDao().getAllGroups() else emptyList()
        val customGroupItems = if (selection.includeGroups) db.customGroupDao().getAllMemberships() else emptyList()
        val settings = if (selection.includeSettings) prefs.settingsFlow.first() else null

        val payload = JSONObject().apply {
            put("schemaVersion", 3)
            put("app", "KIZILKAN_PLAYER_NATIVE")
            put("exportedAt", System.currentTimeMillis())

            put("profiles", JSONArray().apply {
                profiles.forEach { p ->
                    put(JSONObject().apply {
                        put("id", p.id)
                        put("name", p.name)
                        put("isChild", p.isChild)
                        put("pinHash", p.pinHash)
                        put("recoveryCodeHash", p.recoveryCodeHash)
                        put("themeId", p.themeId)
                        put("tvLayout", p.tvLayout)
                        put("tvPreviewEnabled", p.tvPreviewEnabled)
                        put("createdAt", p.createdAt)
                    })
                }
            })

            put("playlists", JSONArray().apply {
                playlists.forEach { pl ->
                    put(JSONObject().apply {
                        put("id", pl.id)
                        put("name", pl.name)
                        put("source", pl.source)
                        put("url", pl.url)
                        put("username", pl.username)
                        put("password", pl.password)
                        put("stalkerPortal", pl.stalkerPortal)
                        put("stalkerMac", pl.stalkerMac)
                        put("stalkerProfile", pl.stalkerProfile)
                        put("stalkerResolvedPortal", pl.stalkerResolvedPortal)
                        put("expDate", pl.expDate)
                        put("createdAtRaw", pl.createdAtRaw)
                        put("maxConnections", pl.maxConnections)
                        put("status", pl.status)
                        put("backupHostsJson", pl.backupHostsJson)
                        put("serverCodeSourcesJson", pl.serverCodeSourcesJson)
                        put("customHeadersJson", pl.customHeadersJson)
                        put("epgUrl", pl.epgUrl)
                        put("sortOrder", pl.sortOrder)
                    })
                }
            })

            put("library", JSONArray().apply {
                library.forEach { l ->
                    put(JSONObject().apply {
                        put("id", l.id)
                        put("profileId", l.profileId)
                        put("playlistId", l.playlistId)
                        put("kind", l.kind)
                        put("itemId", l.itemId)
                        put("itemName", l.itemName)
                        put("itemLogo", l.itemLogo)
                        put("categoryName", l.categoryName)
                        put("isFavorite", l.isFavorite)
                        put("lastWatchedAt", l.lastWatchedAt)
                        put("positionSec", l.positionSec)
                        put("durationSec", l.durationSec)
                        put("isWatched", l.isWatched)
                        put("lastEpisodeId", l.lastEpisodeId)
                        put("lastSeasonNum", l.lastSeasonNum)
                        put("lastEpisodeNum", l.lastEpisodeNum)
                    })
                }
            })

            put("overrides", JSONArray().apply {
                overrides.forEach { ov ->
                    put(JSONObject().apply {
                        put("id", ov.id)
                        put("profileId", ov.profileId)
                        put("playlistId", ov.playlistId)
                        put("targetType", ov.targetType)
                        put("targetKey", ov.targetKey)
                        put("isHidden", ov.isHidden)
                        put("customName", ov.customName)
                        ov.customSortOrder?.let { put("customSortOrder", it) }
                    })
                }
            })

            put("customGroups", JSONArray().apply {
                customGroups.forEach { g ->
                    put(JSONObject().apply {
                        put("id", g.id)
                        put("profileId", g.profileId)
                        put("name", g.name)
                        put("createdAt", g.createdAt)
                    })
                }
            })

            put("customGroupItems", JSONArray().apply {
                customGroupItems.forEach { m ->
                    put(JSONObject().apply {
                        put("id", m.id)
                        put("groupId", m.groupId)
                        put("profileId", m.profileId)
                        put("playlistId", m.playlistId)
                        put("kind", m.kind)
                        put("itemId", m.itemId)
                        put("itemName", m.itemName)
                        put("itemLogo", m.itemLogo)
                        put("addedAt", m.addedAt)
                    })
                }
            })

            if (settings != null) {
                put("settings", JSONObject().apply {
                    put("activeProfileId", settings.activeProfileId)
                    put("activePlaylistId", settings.activePlaylistId)
                    put("tvModeOverride", settings.tvModeOverride.key)
                    put("tvLayoutMode", settings.tvLayoutMode.key)
                    put("posterGridDensity", settings.posterGridDensity.key)
                    put("bufferProfile", settings.bufferProfile.key)
                    put("preferredEngine", settings.preferredEngine.key)
                    put("timeshiftMode", settings.timeshiftMode.key)
                    put("aspectRatioMode", settings.aspectRatioMode.key)
                    put("openLastChannelOnStart", settings.openLastChannelOnStart)
                    put("parentalEnabled", settings.parentalEnabled)
                    put("parentalPinHash", settings.parentalPinHash)
                    put("parentalBlockedKeywords", settings.parentalBlockedKeywords)
                    put("themeId", settings.themeId)
                    put("tvPreviewEnabled", settings.tvPreviewEnabled)
                    put("coloredRemoteJson", settings.coloredRemoteJson)
                })
            }
        }

        encryptEnvelope(payload.toString(), passphrase)
    }

    suspend fun restoreEncryptedBackup(
        envelopeText: String,
        passphrase: String,
        selection: BackupSelection = BackupSelection()
    ): RestoreSummary =
        withContext(Dispatchers.IO) {
            val plaintext = decryptEnvelope(envelopeText, passphrase)
            val root = JSONObject(plaintext)
            require(root.optString("app") == "KIZILKAN_PLAYER_NATIVE") {
                "Geçersiz KIZILKAN yedek dosyası."
            }

            val profiles = mutableListOf<ProfileEntity>()
            if (selection.includeProfiles) {
                val profilesArr = root.optJSONArray("profiles") ?: JSONArray()
                for (i in 0 until profilesArr.length()) {
                    val o = profilesArr.getJSONObject(i)
                    profiles.add(
                        ProfileEntity(
                            id = o.getString("id"),
                            name = o.getString("name"),
                            isChild = o.optBoolean("isChild", false),
                            pinHash = o.optString("pinHash", ""),
                            recoveryCodeHash = o.optString("recoveryCodeHash", ""),
                            themeId = o.optString("themeId", "netflix"),
                            tvLayout = o.optString("tvLayout", "columns"),
                            tvPreviewEnabled = o.optBoolean("tvPreviewEnabled", true),
                            createdAt = o.optLong("createdAt", System.currentTimeMillis())
                        )
                    )
                }
            }

            val playlists = mutableListOf<PlaylistEntity>()
            if (selection.includePlaylists) {
                val playlistsArr = root.optJSONArray("playlists") ?: JSONArray()
                for (i in 0 until playlistsArr.length()) {
                    val o = playlistsArr.getJSONObject(i)
                    playlists.add(
                        PlaylistEntity(
                            id = o.getString("id"),
                            name = o.getString("name"),
                            source = o.getString("source"),
                            url = o.optString("url", ""),
                            username = o.optString("username", ""),
                            password = o.optString("password", ""),
                            stalkerPortal = o.optString("stalkerPortal", ""),
                            stalkerMac = o.optString("stalkerMac", ""),
                            stalkerProfile = o.optString("stalkerProfile", "MAG254"),
                            stalkerResolvedPortal = o.optString("stalkerResolvedPortal", ""),
                            expDate = o.optString("expDate", ""),
                            createdAtRaw = o.optString("createdAtRaw", ""),
                            maxConnections = o.optInt("maxConnections", 1),
                            status = o.optString("status", "Active"),
                            backupHostsJson = o.optString("backupHostsJson", "[]"),
                            serverCodeSourcesJson = o.optString("serverCodeSourcesJson", "[]"),
                            customHeadersJson = o.optString("customHeadersJson", "{}"),
                            epgUrl = o.optString("epgUrl", ""),
                            sortOrder = o.optInt("sortOrder", i)
                        )
                    )
                }
            }

            val library = mutableListOf<LibraryStateEntity>()
            if (selection.includeLibrary) {
                val libArr = root.optJSONArray("library") ?: JSONArray()
                for (i in 0 until libArr.length()) {
                    val o = libArr.getJSONObject(i)
                    library.add(
                        LibraryStateEntity(
                            id = o.getString("id"),
                            profileId = o.getString("profileId"),
                            playlistId = o.getString("playlistId"),
                            kind = o.getString("kind"),
                            itemId = o.getString("itemId"),
                            itemName = o.optString("itemName", ""),
                            itemLogo = o.optString("itemLogo", ""),
                            categoryName = o.optString("categoryName", ""),
                            isFavorite = o.optBoolean("isFavorite", false),
                            lastWatchedAt = o.optLong("lastWatchedAt", 0L),
                            positionSec = o.optLong("positionSec", 0L),
                            durationSec = o.optLong("durationSec", 0L),
                            isWatched = o.optBoolean("isWatched", false),
                            lastEpisodeId = o.optString("lastEpisodeId", ""),
                            lastSeasonNum = o.optInt("lastSeasonNum", 0),
                            lastEpisodeNum = o.optInt("lastEpisodeNum", 0)
                        )
                    )
                }
            }

            val overrides = mutableListOf<com.example.data.db.ChannelOverrideEntity>()
            if (selection.includeOverrides) {
                val ovArr = root.optJSONArray("overrides") ?: JSONArray()
                for (i in 0 until ovArr.length()) {
                    val o = ovArr.getJSONObject(i)
                    overrides.add(
                        com.example.data.db.ChannelOverrideEntity(
                            id = o.getString("id"),
                            profileId = o.getString("profileId"),
                            playlistId = o.getString("playlistId"),
                            targetType = o.getString("targetType"),
                            targetKey = o.getString("targetKey"),
                            isHidden = o.optBoolean("isHidden", false),
                            customName = o.optString("customName", ""),
                            customSortOrder = if (o.has("customSortOrder")) o.optInt("customSortOrder") else null
                        )
                    )
                }
            }

            val customGroups = mutableListOf<com.example.data.db.CustomGroupEntity>()
            val customGroupItems = mutableListOf<com.example.data.db.CustomGroupItemEntity>()
            if (selection.includeGroups) {
                val gArr = root.optJSONArray("customGroups") ?: JSONArray()
                for (i in 0 until gArr.length()) {
                    val o = gArr.getJSONObject(i)
                    customGroups.add(
                        com.example.data.db.CustomGroupEntity(
                            id = o.getString("id"),
                            profileId = o.getString("profileId"),
                            name = o.getString("name"),
                            createdAt = o.optLong("createdAt", System.currentTimeMillis())
                        )
                    )
                }
                val mArr = root.optJSONArray("customGroupItems") ?: JSONArray()
                for (i in 0 until mArr.length()) {
                    val o = mArr.getJSONObject(i)
                    customGroupItems.add(
                        com.example.data.db.CustomGroupItemEntity(
                            id = o.getString("id"),
                            groupId = o.getString("groupId"),
                            profileId = o.getString("profileId"),
                            playlistId = o.getString("playlistId"),
                            kind = o.getString("kind"),
                            itemId = o.getString("itemId"),
                            itemName = o.optString("itemName", ""),
                            itemLogo = o.optString("itemLogo", ""),
                            addedAt = o.optLong("addedAt", System.currentTimeMillis())
                        )
                    )
                }
            }

            // Atomic transaction after full decryption and schema validation
            db.withTransaction {
                profiles.forEach { db.profileDao().upsert(it) }
                playlists.forEach { db.playlistDao().upsert(it) }
                if (library.isNotEmpty()) db.libraryStateDao().upsertAll(library)
                if (overrides.isNotEmpty()) db.channelOverrideDao().upsertAll(overrides)
                if (customGroups.isNotEmpty()) db.customGroupDao().upsertGroups(customGroups)
                if (customGroupItems.isNotEmpty()) db.customGroupDao().upsertMemberships(customGroupItems)
            }

            if (selection.includeSettings) {
                root.optJSONObject("settings")?.let { s ->
                    prefs.update { cur ->
                        cur.copy(
                            activeProfileId = s.optString("activeProfileId", cur.activeProfileId),
                            activePlaylistId = s.optString("activePlaylistId", cur.activePlaylistId),
                            tvModeOverride = TvModeOverride.fromKey(s.optString("tvModeOverride")),
                            tvLayoutMode = TvLayoutMode.fromKey(s.optString("tvLayoutMode")),
                            posterGridDensity = PosterGridDensity.fromKey(s.optString("posterGridDensity", cur.posterGridDensity.key)),
                            bufferProfile = BufferProfile.fromKey(s.optString("bufferProfile")),
                            preferredEngine = PreferredEngine.fromKey(s.optString("preferredEngine")),
                            timeshiftMode = TimeshiftMode.fromKey(s.optString("timeshiftMode")),
                            aspectRatioMode = AspectRatioMode.fromKey(s.optString("aspectRatioMode")),
                            openLastChannelOnStart = s.optBoolean("openLastChannelOnStart", cur.openLastChannelOnStart),
                            parentalEnabled = s.optBoolean("parentalEnabled", cur.parentalEnabled),
                            parentalPinHash = s.optString("parentalPinHash", cur.parentalPinHash),
                            parentalBlockedKeywords = s.optString("parentalBlockedKeywords", cur.parentalBlockedKeywords),
                            themeId = s.optString("themeId", cur.themeId),
                            tvPreviewEnabled = s.optBoolean("tvPreviewEnabled", cur.tvPreviewEnabled),
                            coloredRemoteJson = s.optString("coloredRemoteJson", cur.coloredRemoteJson)
                        )
                    }
                }
            }

            RestoreSummary(profiles.size, playlists.size, library.size, overrides.size, customGroups.size)
        }

    companion object {
        private const val PBKDF2_ITERATIONS = 100_000

        fun encryptEnvelope(plaintext: String, passphrase: String): String {
            val rnd = SecureRandom()
            val salt = ByteArray(16).also { rnd.nextBytes(it) }
            val iv = ByteArray(12).also { rnd.nextBytes(it) }
            val key = deriveKey(passphrase, salt)

            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
            val encrypted = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))

            return JSONObject().apply {
                put("format", "KIZILKAN_AES256_GCM_V1")
                put("iterations", PBKDF2_ITERATIONS)
                put("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
                put("iv", Base64.encodeToString(iv, Base64.NO_WRAP))
                put("ciphertext", Base64.encodeToString(encrypted, Base64.NO_WRAP))
            }.toString(2)
        }

        fun decryptEnvelope(envelopeText: String, passphrase: String): String {
            val env = JSONObject(envelopeText)
            require(env.optString("format") == "KIZILKAN_AES256_GCM_V1") {
                "Desteklenmeyen yedek biçimi."
            }
            val salt = Base64.decode(env.getString("salt"), Base64.NO_WRAP)
            val iv = Base64.decode(env.getString("iv"), Base64.NO_WRAP)
            val ciphertext = Base64.decode(env.getString("ciphertext"), Base64.NO_WRAP)
            val iterations = env.optInt("iterations", PBKDF2_ITERATIONS).coerceIn(10_000, 300_000)

            val key = deriveKey(passphrase, salt, iterations)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            val plainBytes = try {
                cipher.doFinal(ciphertext)
            } catch (_: Throwable) {
                throw IllegalArgumentException("Parola hatalı veya yedek dosyası bozulmuş.")
            }
            return String(plainBytes, Charsets.UTF_8)
        }

        private fun deriveKey(passphrase: String, salt: ByteArray, iterations: Int = PBKDF2_ITERATIONS): SecretKeySpec {
            val spec = PBEKeySpec(passphrase.toCharArray(), salt, iterations, 256)
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            val secret = factory.generateSecret(spec).encoded
            return SecretKeySpec(secret, "AES")
        }
    }
}
