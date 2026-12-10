package com.example.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.appPrefsDataStore: DataStore<Preferences> by preferencesDataStore(name = "kizilkan_prefs")

enum class TvModeOverride(val key: String, val label: String) {
    AUTO("auto", "Otomatik"),
    TV("tv", "Her Zaman TV Box"),
    MOBILE("mobile", "Her Zaman Mobil");

    companion object {
        fun fromKey(k: String?) = entries.firstOrNull { it.key == k } ?: AUTO
    }
}

enum class TvLayoutMode(val key: String, val label: String, val subtitle: String) {
    COLUMNS("columns", "TiviMate Sütunlu", "Sol menü, kategori sütunu, canlı önizleme ve EPG"),
    CLASSIC("classic", "Klasik Izgara", "Smarters/IBO tarzı üst sekme ve kart ızgarası"),
    CINEMATIC("cinematic", "Sinematik Vitrin", "Netflix/Stremio tarzı büyük kapak ve yatay raflar"),
    EPG_GUIDE("epg_guide", "Klasik TV Rehberi", "Televizo/OTT tarzı önizleme + saat çizelgeli EPG"),
    MINIMAL_PANEL("minimal_panel", "Minimalist Panel", "Sparkle/Plex tarzı açılır ikon menü ve geniş duvar"),
    VU_DASHBOARD("vu_dashboard", "Vu Pano", "Vu IPTV tarzı büyük cam kartlı ana giriş panosu");

    companion object {
        fun fromKey(k: String?) = entries.firstOrNull { it.key == k } ?: COLUMNS
    }
}

enum class PosterGridDensity(
    val key: String,
    val label: String,
    val shortLabel: String,
    val targetItemsPerScreen: Int
) {
    D4("d4", "4'lü (Büyük)", "4", 4),
    D8("d8", "8'li (Orta)", "8", 8),
    D12("d12", "12'li (Sıkı)", "12", 12),
    D16("d16", "16'lı (Ultra)", "16", 16);

    fun next(): PosterGridDensity {
        val list = entries
        return list[(ordinal + 1) % list.size]
    }

    companion object {
        fun fromKey(k: String?) = entries.firstOrNull { it.key == k } ?: D4
    }
}

enum class BufferProfile(
    val key: String,
    val label: String,
    val playbackMs: Int,
    val rebufferMs: Int,
    val minBufferMs: Int,
    val maxBufferMs: Int,
    val mpvReadaheadSec: Double
) {
    FAST("fast", "Hızlı (Düşük Gecikme)", 350, 900, 1500, 12000, 0.45),
    BALANCED("balanced", "Dengeli", 1200, 2500, 4000, 24000, 1.5),
    STABLE("stable", "Kararlı (Zayıf Ağ)", 3200, 5000, 8000, 45000, 4.0);

    companion object {
        fun fromKey(k: String?) = entries.firstOrNull { it.key == k } ?: FAST
    }
}

enum class PreferredEngine(val key: String, val label: String) {
    AUTO("auto", "Otomatik (Media3 → MPV)"),
    MEDIA3("media3", "Media3 ExoPlayer"),
    MPV("mpv", "LibMPV (Geniş Codec)");

    companion object {
        fun fromKey(k: String?) = entries.firstOrNull { it.key == k } ?: AUTO
    }
}

enum class TimeshiftMode(val key: String, val label: String) {
    ON_PAUSE("on_pause", "Duraklatınca Başlat"),
    ALWAYS("always", "Her Zaman Kaydet"),
    OFF("off", "Kapalı");

    companion object {
        fun fromKey(k: String?) = entries.firstOrNull { it.key == k } ?: ON_PAUSE
    }
}

enum class AspectRatioMode(val key: String, val label: String) {
    FIT("fit", "Sığdır"),
    FILL("fill", "Doldur"),
    ZOOM("zoom", "Yakınlaştır");

    companion object {
        fun fromKey(k: String?) = entries.firstOrNull { it.key == k } ?: FIT
    }
}

enum class ColoredKey(val key: String, val label: String) {
    RED("red", "Kırmızı"),
    GREEN("green", "Yeşil"),
    YELLOW("yellow", "Sarı"),
    BLUE("blue", "Mavi")
}

enum class ColoredRemoteAction(val key: String, val label: String) {
    FAVORITE("favorite", "Favori"),
    GUIDE("guide", "EPG / Rehber"),
    LAST_CHANNEL("lastChannel", "Son Kanal"),
    CONTROLS("controls", "Kontroller"),
    STATS("stats", "Yayın Bilgisi"),
    NONE("none", "Atanmamış");

    companion object {
        fun fromKey(k: String?) = entries.firstOrNull { it.key == k }
    }
}

data class ColoredRemoteMap(
    val red: ColoredRemoteAction = ColoredRemoteAction.FAVORITE,
    val green: ColoredRemoteAction = ColoredRemoteAction.GUIDE,
    val yellow: ColoredRemoteAction = ColoredRemoteAction.LAST_CHANNEL,
    val blue: ColoredRemoteAction = ColoredRemoteAction.CONTROLS
) {
    fun actionFor(key: ColoredKey): ColoredRemoteAction = when (key) {
        ColoredKey.RED -> red
        ColoredKey.GREEN -> green
        ColoredKey.YELLOW -> yellow
        ColoredKey.BLUE -> blue
    }

    fun withKey(key: ColoredKey, action: ColoredRemoteAction): ColoredRemoteMap = when (key) {
        ColoredKey.RED -> copy(red = action)
        ColoredKey.GREEN -> copy(green = action)
        ColoredKey.YELLOW -> copy(yellow = action)
        ColoredKey.BLUE -> copy(blue = action)
    }

    fun toJson(): String =
        """{"red":"${red.key}","green":"${green.key}","yellow":"${yellow.key}","blue":"${blue.key}"}"""

    companion object {
        private val fieldRegex = Regex(""""(red|green|yellow|blue)"\s*:\s*"([a-zA-Z0-9_]+)"""")

        fun fromJson(raw: String): ColoredRemoteMap {
            if (raw.isBlank()) return ColoredRemoteMap()
            return runCatching {
                val map = fieldRegex.findAll(raw).associate { it.groupValues[1] to it.groupValues[2] }
                ColoredRemoteMap(
                    red = ColoredRemoteAction.fromKey(map["red"]) ?: ColoredRemoteAction.FAVORITE,
                    green = ColoredRemoteAction.fromKey(map["green"]) ?: ColoredRemoteAction.GUIDE,
                    yellow = ColoredRemoteAction.fromKey(map["yellow"]) ?: ColoredRemoteAction.LAST_CHANNEL,
                    blue = ColoredRemoteAction.fromKey(map["blue"]) ?: ColoredRemoteAction.CONTROLS
                )
            }.getOrDefault(ColoredRemoteMap())
        }
    }
}

/**
 * Fine-grained live/VOD buffer tuning (4b: 0 / 0.3 / 0.45 / 1 / 1.5 / 2.5 / 4 / 6 sn).
 * Guarantees Media3 DefaultLoadControl invariants:
 *   minBufferMs >= playbackMs && minBufferMs >= rebufferMs && maxBufferMs >= minBufferMs
 */
data class ResolvedBufferConfig(
    val label: String,
    val playbackMs: Int,
    val rebufferMs: Int,
    val minBufferMs: Int,
    val maxBufferMs: Int,
    val mpvReadaheadSec: Double
)

object BufferTuning {
    val FINE_PRESETS_SEC: List<Double> = listOf(0.0, 0.3, 0.45, 1.0, 1.5, 2.5, 4.0, 6.0)

    fun formatSec(sec: Double): String = when {
        sec <= 0.0 -> "0 sn"
        sec == 0.3 -> "0,3 sn"
        sec == 0.45 -> "0,45 sn"
        sec == 1.5 -> "1,5 sn"
        sec == 2.5 -> "2,5 sn"
        else -> "${sec.toInt()} sn"
    }

    fun resolve(profile: BufferProfile, fineDelaySec: Double?): ResolvedBufferConfig {
        val raw = fineDelaySec ?: -1.0
        if (raw < 0.0) {
            return ResolvedBufferConfig(
                label = profile.label,
                playbackMs = profile.playbackMs,
                rebufferMs = profile.rebufferMs,
                minBufferMs = profile.minBufferMs,
                maxBufferMs = profile.maxBufferMs,
                mpvReadaheadSec = profile.mpvReadaheadSec
            )
        }
        val clampedSec = raw.coerceIn(0.0, 6.0)
        val playbackMs = (clampedSec * 1000.0).toInt().coerceAtLeast(0)
        val rebufferMs = if (playbackMs == 0) 250 else (playbackMs * 1.5).toInt().coerceAtLeast(playbackMs + 250)
        val minBufferMs = maxOf(rebufferMs, playbackMs + 1000, 1500)
        val maxBufferMs = maxOf(minBufferMs * 3, minBufferMs + 10_000, 15_000)
        val mpvSec = if (clampedSec <= 0.0) 0.25 else clampedSec
        return ResolvedBufferConfig(
            label = formatSec(clampedSec),
            playbackMs = playbackMs,
            rebufferMs = rebufferMs,
            minBufferMs = minBufferMs,
            maxBufferMs = maxBufferMs,
            mpvReadaheadSec = mpvSec
        )
    }
}

/**
 * Per-playlist auto-refresh interval encoding stored in DataStore JSON map:
 * -1 = Use Global setting, 0 = Disabled, >0 = interval in minutes (5, 15, 30, 60, 360, 720, 1440, 10080, 43200).
 */
object AutoRefreshIntervals {
    const val MODE_GLOBAL = -1
    const val MODE_OFF = 0

    val GLOBAL_CHOICES_MIN: List<Pair<Int, String>> = listOf(
        5 to "5 dk",
        15 to "15 dk",
        30 to "30 dk",
        60 to "1 saat",
        360 to "6 saat",
        720 to "12 saat",
        1440 to "24 saat",
        10080 to "7 gün",
        43200 to "1 ay"
    )

    val PLAYLIST_CHOICES_MIN: List<Pair<Int, String>> = listOf(
        MODE_GLOBAL to "Genel",
        MODE_OFF to "Kapalı"
    ) + GLOBAL_CHOICES_MIN

    fun labelForMinutes(minutes: Int): String =
        PLAYLIST_CHOICES_MIN.firstOrNull { it.first == minutes }?.second
            ?: if (minutes >= 60 && minutes % 60 == 0) "${minutes / 60} saat" else "$minutes dk"

    fun parsePerPlaylistMap(rawJson: String): Map<String, Int> {
        val parsed = com.example.data.iptv.SimpleJson.parse(rawJson) as? Map<*, *> ?: return emptyMap()
        val out = linkedMapOf<String, Int>()
        parsed.forEach { (k, v) ->
            val key = k?.toString()?.trim().orEmpty()
            val mins = when (v) {
                is Number -> v.toInt()
                is String -> v.trim().toIntOrNull()
                else -> null
            }
            if (key.isNotBlank() && mins != null) out[key] = mins
        }
        return out
    }

    fun encodePerPlaylistMap(map: Map<String, Int>): String {
        val sb = StringBuilder("{")
        map.entries.forEachIndexed { idx, (k, v) ->
            if (idx > 0) sb.append(',')
            sb.append(com.example.data.iptv.SimpleJson.quote(k)).append(':').append(v)
        }
        sb.append('}')
        return sb.toString()
    }

    fun effectiveIntervalMs(
        playlistId: String,
        globalEnabled: Boolean,
        globalIntervalMinutes: Int,
        perPlaylistMap: Map<String, Int>
    ): Long? {
        val override = perPlaylistMap[playlistId] ?: MODE_GLOBAL
        val effectiveMin = when (override) {
            MODE_OFF -> return null
            MODE_GLOBAL -> if (globalEnabled) globalIntervalMinutes.coerceAtLeast(5) else return null
            else -> override.coerceAtLeast(5)
        }
        return effectiveMin * 60_000L
    }
}

data class UserSettings(
    val activeProfileId: String = "default",
    val activePlaylistId: String = "",
    val tvModeOverride: TvModeOverride = TvModeOverride.AUTO,
    val tvLayoutMode: TvLayoutMode = TvLayoutMode.COLUMNS,
    val posterGridDensity: PosterGridDensity = PosterGridDensity.D4,
    val bufferProfile: BufferProfile = BufferProfile.FAST,
    val fineBufferDelaySec: Double = -1.0,
    val preferredEngine: PreferredEngine = PreferredEngine.AUTO,
    val timeshiftMode: TimeshiftMode = TimeshiftMode.ON_PAUSE,
    val aspectRatioMode: AspectRatioMode = AspectRatioMode.FIT,
    val openLastChannelOnStart: Boolean = false,
    val lastChannelPlaylistId: String = "",
    val lastChannelKind: String = "live",
    val lastChannelItemId: String = "",
    val parentalEnabled: Boolean = false,
    val parentalPinHash: String = "",
    val parentalBlockedKeywords: String = "adult,xxx,18+,erotic,porno",
    val hideAdultEnabled: Boolean = false,
    val sleepTimerMinutes: Int = 0,
    val defaultUserAgent: String = "KIZILKANPlayer/19.0 (Android)",
    val themeId: String = "netflix",
    val tvPreviewEnabled: Boolean = true,
    val onboardingCompleted: Boolean = false,
    val coloredRemoteJson: String = "",
    val tvLastFocusKey: String = "",
    val googleDriveClientId: String = "",
    val bulkAccountAddEnabled: Boolean = true,
    val firebaseCodeSourceUrl: String = com.example.data.iptv.FirebaseDnsDirectory.DEFAULT_CODE_SOURCE,
    val playlistSortMode: String = "manual",
    val playlistPinnedFirst: Boolean = true,
    val playlistPinnedIds: Set<String> = emptySet(),
    val playlistLocalMetaJson: String = "{}",
    val playlistOrderMigratedV1: Boolean = false,
    val localMediaJson: String = "[]",
    val localMediaFoldersJson: String = "[]",
    val backgroundPlaybackEnabled: Boolean = false,
    val autoRefreshEnabled: Boolean = false,
    val autoRefreshIntervalHours: Int = 24,
    val autoRefreshIntervalMinutes: Int = 1440,
    val playlistAutoRefreshJson: String = "{}",
    val lastAutoRefreshAt: Long = 0L,
    val parentalLockedCategories: Set<String> = emptySet(),
    val homeShortcutsEnabled: Boolean = true
) {
    val coloredRemoteMap: ColoredRemoteMap
        get() = ColoredRemoteMap.fromJson(coloredRemoteJson)

    val resolvedBufferConfig: ResolvedBufferConfig
        get() = BufferTuning.resolve(bufferProfile, fineBufferDelaySec)
}

class AppPreferences(private val context: Context) {
    private object Keys {
        val ACTIVE_PROFILE_ID = stringPreferencesKey("active_profile_id")
        val ACTIVE_PLAYLIST_ID = stringPreferencesKey("active_playlist_id")
        val TV_MODE_OVERRIDE = stringPreferencesKey("tv_mode_override")
        val TV_LAYOUT_MODE = stringPreferencesKey("tv_layout_mode")
        val POSTER_GRID_DENSITY = stringPreferencesKey("poster_grid_density")
        val BUFFER_PROFILE = stringPreferencesKey("buffer_profile")
        val FINE_BUFFER_DELAY_SEC = stringPreferencesKey("fine_buffer_delay_sec")
        val PREFERRED_ENGINE = stringPreferencesKey("preferred_engine")
        val TIMESHIFT_MODE = stringPreferencesKey("timeshift_mode")
        val ASPECT_RATIO_MODE = stringPreferencesKey("aspect_ratio_mode")
        val OPEN_LAST_CHANNEL = booleanPreferencesKey("open_last_channel")
        val LAST_CHANNEL_PLAYLIST = stringPreferencesKey("last_channel_playlist")
        val LAST_CHANNEL_KIND = stringPreferencesKey("last_channel_kind")
        val LAST_CHANNEL_ITEM = stringPreferencesKey("last_channel_item")
        val PARENTAL_ENABLED = booleanPreferencesKey("parental_enabled")
        val PARENTAL_PIN_HASH = stringPreferencesKey("parental_pin_hash")
        val PARENTAL_KEYWORDS = stringPreferencesKey("parental_keywords")
        val HIDE_ADULT_ENABLED = booleanPreferencesKey("hide_adult_enabled")
        val SLEEP_TIMER_MIN = intPreferencesKey("sleep_timer_min")
        val DEFAULT_UA = stringPreferencesKey("default_ua")
        val THEME_ID = stringPreferencesKey("theme_id")
        val TV_PREVIEW_ENABLED = booleanPreferencesKey("tv_preview_enabled")
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val COLORED_REMOTE_JSON = stringPreferencesKey("colored_remote_json")
        val TV_LAST_FOCUS_KEY = stringPreferencesKey("tv_last_focus_key")
        val GOOGLE_DRIVE_CLIENT_ID = stringPreferencesKey("google_drive_client_id")
        val BULK_ACCOUNT_ADD_ENABLED = booleanPreferencesKey("bulk_account_add_enabled")
        val FIREBASE_CODE_SOURCE_URL = stringPreferencesKey("firebase_code_source_url")
        val PLAYLIST_SORT_MODE = stringPreferencesKey("playlist_sort_mode")
        val PLAYLIST_PINNED_FIRST = booleanPreferencesKey("playlist_pinned_first")
        val PLAYLIST_PINNED_IDS = stringSetPreferencesKey("playlist_pinned_ids")
        val PLAYLIST_LOCAL_META_JSON = stringPreferencesKey("playlist_local_meta_json")
        val PLAYLIST_ORDER_MIGRATED_V1 = booleanPreferencesKey("playlist_order_migrated_v1")
        val LOCAL_MEDIA_JSON = stringPreferencesKey("local_media_json")
        val LOCAL_MEDIA_FOLDERS_JSON = stringPreferencesKey("local_media_folders_json")
        val BACKGROUND_PLAYBACK_ENABLED = booleanPreferencesKey("background_playback_enabled")
        val AUTO_REFRESH_ENABLED = booleanPreferencesKey("auto_refresh_enabled")
        val AUTO_REFRESH_INTERVAL_HOURS = intPreferencesKey("auto_refresh_interval_hours")
        val AUTO_REFRESH_INTERVAL_MINUTES = intPreferencesKey("auto_refresh_interval_minutes")
        val PLAYLIST_AUTO_REFRESH_JSON = stringPreferencesKey("playlist_auto_refresh_json")
        val LAST_AUTO_REFRESH_AT = longPreferencesKey("last_auto_refresh_at")
        val PARENTAL_LOCKED_CATEGORIES = stringSetPreferencesKey("parental_locked_categories")
        val HOME_SHORTCUTS_ENABLED = booleanPreferencesKey("home_shortcuts_enabled")
    }

    private fun readFrom(p: Preferences): UserSettings {
        val hours = (p[Keys.AUTO_REFRESH_INTERVAL_HOURS] ?: 24).coerceIn(1, 720)
        val minutes = (p[Keys.AUTO_REFRESH_INTERVAL_MINUTES] ?: (hours * 60)).coerceIn(5, 43200)
        return UserSettings(
            activeProfileId = p[Keys.ACTIVE_PROFILE_ID] ?: "default",
            activePlaylistId = p[Keys.ACTIVE_PLAYLIST_ID] ?: "",
            tvModeOverride = TvModeOverride.fromKey(p[Keys.TV_MODE_OVERRIDE]),
            tvLayoutMode = TvLayoutMode.fromKey(p[Keys.TV_LAYOUT_MODE]),
            posterGridDensity = PosterGridDensity.fromKey(p[Keys.POSTER_GRID_DENSITY]),
            bufferProfile = BufferProfile.fromKey(p[Keys.BUFFER_PROFILE]),
            fineBufferDelaySec = p[Keys.FINE_BUFFER_DELAY_SEC]?.toDoubleOrNull() ?: -1.0,
            preferredEngine = PreferredEngine.fromKey(p[Keys.PREFERRED_ENGINE]),
            timeshiftMode = TimeshiftMode.fromKey(p[Keys.TIMESHIFT_MODE]),
            aspectRatioMode = AspectRatioMode.fromKey(p[Keys.ASPECT_RATIO_MODE]),
            openLastChannelOnStart = p[Keys.OPEN_LAST_CHANNEL] ?: false,
            lastChannelPlaylistId = p[Keys.LAST_CHANNEL_PLAYLIST] ?: "",
            lastChannelKind = p[Keys.LAST_CHANNEL_KIND] ?: "live",
            lastChannelItemId = p[Keys.LAST_CHANNEL_ITEM] ?: "",
            parentalEnabled = p[Keys.PARENTAL_ENABLED] ?: false,
            parentalPinHash = p[Keys.PARENTAL_PIN_HASH] ?: "",
            parentalBlockedKeywords = p[Keys.PARENTAL_KEYWORDS] ?: "adult,xxx,18+,erotic,porno",
            hideAdultEnabled = p[Keys.HIDE_ADULT_ENABLED] ?: false,
            sleepTimerMinutes = p[Keys.SLEEP_TIMER_MIN] ?: 0,
            defaultUserAgent = p[Keys.DEFAULT_UA] ?: "KIZILKANPlayer/19.0 (Android)",
            themeId = p[Keys.THEME_ID] ?: "netflix",
            tvPreviewEnabled = p[Keys.TV_PREVIEW_ENABLED] ?: true,
            onboardingCompleted = p[Keys.ONBOARDING_COMPLETED] ?: false,
            coloredRemoteJson = p[Keys.COLORED_REMOTE_JSON] ?: "",
            tvLastFocusKey = p[Keys.TV_LAST_FOCUS_KEY] ?: "",
            googleDriveClientId = p[Keys.GOOGLE_DRIVE_CLIENT_ID] ?: "",
            bulkAccountAddEnabled = p[Keys.BULK_ACCOUNT_ADD_ENABLED] ?: true,
            firebaseCodeSourceUrl = p[Keys.FIREBASE_CODE_SOURCE_URL]
                ?.takeIf { it.isNotBlank() }
                ?: com.example.data.iptv.FirebaseDnsDirectory.DEFAULT_CODE_SOURCE,
            playlistSortMode = p[Keys.PLAYLIST_SORT_MODE] ?: "manual",
            playlistPinnedFirst = p[Keys.PLAYLIST_PINNED_FIRST] ?: true,
            playlistPinnedIds = p[Keys.PLAYLIST_PINNED_IDS] ?: emptySet(),
            playlistLocalMetaJson = p[Keys.PLAYLIST_LOCAL_META_JSON] ?: "{}",
            playlistOrderMigratedV1 = p[Keys.PLAYLIST_ORDER_MIGRATED_V1] ?: false,
            localMediaJson = p[Keys.LOCAL_MEDIA_JSON] ?: "[]",
            localMediaFoldersJson = p[Keys.LOCAL_MEDIA_FOLDERS_JSON] ?: "[]",
            backgroundPlaybackEnabled = p[Keys.BACKGROUND_PLAYBACK_ENABLED] ?: false,
            autoRefreshEnabled = p[Keys.AUTO_REFRESH_ENABLED] ?: false,
            autoRefreshIntervalHours = hours,
            autoRefreshIntervalMinutes = minutes,
            playlistAutoRefreshJson = p[Keys.PLAYLIST_AUTO_REFRESH_JSON] ?: "{}",
            lastAutoRefreshAt = p[Keys.LAST_AUTO_REFRESH_AT] ?: 0L,
            parentalLockedCategories = p[Keys.PARENTAL_LOCKED_CATEGORIES] ?: emptySet(),
            homeShortcutsEnabled = p[Keys.HOME_SHORTCUTS_ENABLED] ?: true
        )
    }

    val settingsFlow: Flow<UserSettings> = context.appPrefsDataStore.data.map { readFrom(it) }

    suspend fun update(transform: (UserSettings) -> UserSettings) {
        context.appPrefsDataStore.edit { p ->
            val next = transform(readFrom(p))
            p[Keys.ACTIVE_PROFILE_ID] = next.activeProfileId
            p[Keys.ACTIVE_PLAYLIST_ID] = next.activePlaylistId
            p[Keys.TV_MODE_OVERRIDE] = next.tvModeOverride.key
            p[Keys.TV_LAYOUT_MODE] = next.tvLayoutMode.key
            p[Keys.POSTER_GRID_DENSITY] = next.posterGridDensity.key
            p[Keys.BUFFER_PROFILE] = next.bufferProfile.key
            p[Keys.FINE_BUFFER_DELAY_SEC] = next.fineBufferDelaySec.toString()
            p[Keys.PREFERRED_ENGINE] = next.preferredEngine.key
            p[Keys.TIMESHIFT_MODE] = next.timeshiftMode.key
            p[Keys.ASPECT_RATIO_MODE] = next.aspectRatioMode.key
            p[Keys.OPEN_LAST_CHANNEL] = next.openLastChannelOnStart
            p[Keys.LAST_CHANNEL_PLAYLIST] = next.lastChannelPlaylistId
            p[Keys.LAST_CHANNEL_KIND] = next.lastChannelKind
            p[Keys.LAST_CHANNEL_ITEM] = next.lastChannelItemId
            p[Keys.PARENTAL_ENABLED] = next.parentalEnabled
            p[Keys.PARENTAL_PIN_HASH] = next.parentalPinHash
            p[Keys.PARENTAL_KEYWORDS] = next.parentalBlockedKeywords
            p[Keys.HIDE_ADULT_ENABLED] = next.hideAdultEnabled
            p[Keys.SLEEP_TIMER_MIN] = next.sleepTimerMinutes
            p[Keys.DEFAULT_UA] = next.defaultUserAgent
            p[Keys.THEME_ID] = next.themeId
            p[Keys.TV_PREVIEW_ENABLED] = next.tvPreviewEnabled
            p[Keys.ONBOARDING_COMPLETED] = next.onboardingCompleted
            p[Keys.COLORED_REMOTE_JSON] = next.coloredRemoteJson
            p[Keys.TV_LAST_FOCUS_KEY] = next.tvLastFocusKey
            p[Keys.GOOGLE_DRIVE_CLIENT_ID] = next.googleDriveClientId
            p[Keys.BULK_ACCOUNT_ADD_ENABLED] = next.bulkAccountAddEnabled
            p[Keys.FIREBASE_CODE_SOURCE_URL] = next.firebaseCodeSourceUrl
            p[Keys.PLAYLIST_SORT_MODE] = next.playlistSortMode
            p[Keys.PLAYLIST_PINNED_FIRST] = next.playlistPinnedFirst
            p[Keys.PLAYLIST_PINNED_IDS] = next.playlistPinnedIds
            p[Keys.PLAYLIST_LOCAL_META_JSON] = next.playlistLocalMetaJson
            p[Keys.PLAYLIST_ORDER_MIGRATED_V1] = next.playlistOrderMigratedV1
            p[Keys.LOCAL_MEDIA_JSON] = next.localMediaJson
            p[Keys.LOCAL_MEDIA_FOLDERS_JSON] = next.localMediaFoldersJson
            p[Keys.BACKGROUND_PLAYBACK_ENABLED] = next.backgroundPlaybackEnabled
            p[Keys.AUTO_REFRESH_ENABLED] = next.autoRefreshEnabled
            p[Keys.AUTO_REFRESH_INTERVAL_HOURS] = next.autoRefreshIntervalHours
            p[Keys.AUTO_REFRESH_INTERVAL_MINUTES] = next.autoRefreshIntervalMinutes
            p[Keys.PLAYLIST_AUTO_REFRESH_JSON] = next.playlistAutoRefreshJson
            p[Keys.LAST_AUTO_REFRESH_AT] = next.lastAutoRefreshAt
            p[Keys.PARENTAL_LOCKED_CATEGORIES] = next.parentalLockedCategories
            p[Keys.HOME_SHORTCUTS_ENABLED] = next.homeShortcutsEnabled
        }
    }
}
