package com.example.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "profiles")
data class ProfileEntity(
    @PrimaryKey val id: String,
    val name: String,
    val isChild: Boolean = false,
    val pinHash: String = "",
    val recoveryCodeHash: String = "",
    val themeId: String = "netflix",
    val tvLayout: String = "columns",
    val tvPreviewEnabled: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey val id: String,
    val name: String,
    val source: String, // "m3u_url", "m3u_file", "xtream", "stalker"
    val url: String = "",
    val username: String = "",
    val password: String = "",
    val stalkerPortal: String = "",
    val stalkerMac: String = "",
    val stalkerProfile: String = "MAG254",
    val stalkerResolvedPortal: String = "",
    val expDate: String = "",
    val createdAtRaw: String = "",
    val maxConnections: Int = 1,
    val activeConnections: Int = 0,
    val status: String = "Active",
    val backupHostsJson: String = "[]",
    val serverCodeSourcesJson: String = "[]",
    val customHeadersJson: String = "{}",
    val liveCount: Int = 0,
    val vodCount: Int = 0,
    val seriesCount: Int = 0,
    val epgUrl: String = "",
    val lastUpdatedAt: Long = System.currentTimeMillis(),
    val sortOrder: Int = 0
)

/**
 * Compact normalized media item row.
 * Unlike v18.7.42, full raw JSON blobs are NOT duplicated per row, preventing
 * multi-gigabyte SQLite bloat and making 70k+ imports finish in seconds.
 */
@Entity(
    tableName = "media_items",
    indices = [
        Index(value = ["playlistId", "kind", "categoryName", "sortOrder"]),
        Index(value = ["playlistId", "kind", "normalizedName"]),
        Index(value = ["playlistId", "kind", "itemId"]),
        Index(value = ["epgChannelId"])
    ]
)
data class MediaItemEntity(
    @PrimaryKey(autoGenerate = true) val rowId: Long = 0,
    val playlistId: String,
    val kind: String, // "live", "vod", "series"
    val itemId: String,
    val name: String,
    val normalizedName: String,
    val categoryId: String = "",
    val categoryName: String = "Genel",
    val logoUrl: String = "",
    val streamUrl: String = "",
    val streamCmd: String = "",
    val containerExt: String = "",
    val epgChannelId: String = "",
    val tvArchive: Boolean = false,
    val tvArchiveDuration: Int = 0,
    val rating: String = "",
    val year: String = "",
    val plot: String = "",
    val castText: String = "",
    val director: String = "",
    val genre: String = "",
    val backdropUrl: String = "",
    val customHeadersJson: String = "",
    val sortOrder: Int = 0,
    val addedAtMs: Long = 0L
)

@Entity(
    tableName = "library_state",
    indices = [
        Index(value = ["profileId", "isFavorite"]),
        Index(value = ["profileId", "lastWatchedAt"]),
        Index(value = ["playlistId"])
    ]
)
data class LibraryStateEntity(
    @PrimaryKey val id: String, // "${profileId}|${playlistId}|${kind}|${itemId}"
    val profileId: String,
    val playlistId: String,
    val kind: String,
    val itemId: String,
    val itemName: String = "",
    val itemLogo: String = "",
    val categoryName: String = "",
    val isFavorite: Boolean = false,
    val lastWatchedAt: Long = 0L,
    val positionSec: Long = 0L,
    val durationSec: Long = 0L,
    val isWatched: Boolean = false,
    val lastEpisodeId: String = "",
    val lastSeasonNum: Int = 0,
    val lastEpisodeNum: Int = 0
)

@Entity(
    tableName = "epg_programs",
    indices = [
        Index(value = ["playlistId", "channelKey", "startEpochMs", "endEpochMs"]),
        Index(value = ["endEpochMs"])
    ]
)
data class EpgProgramEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val playlistId: String,
    val channelKey: String,
    val title: String,
    val description: String = "",
    val startEpochMs: Long,
    val endEpochMs: Long,
    val hasArchive: Boolean = false,
    val archiveCmd: String = ""
)

@Entity(tableName = "engine_memo")
data class EngineMemoEntity(
    @PrimaryKey val id: String, // "${playlistId}|${itemId}"
    val playlistId: String,
    val itemId: String,
    val engine: String, // "media3" or "mpv"
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "flight_events",
    indices = [Index(value = ["timestampMs"])]
)
data class FlightEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestampMs: Long = System.currentTimeMillis(),
    val category: String,
    val eventName: String,
    val severity: String = "INFO", // INFO, WARN, ERROR
    val message: String = "",
    val detailsJson: String = "{}"
)

/**
 * Channel or category hide, rename, and custom sort override per profile & playlist.
 */
@Entity(
    tableName = "channel_overrides",
    indices = [Index(value = ["profileId", "playlistId"])]
)
data class ChannelOverrideEntity(
    @PrimaryKey val id: String, // "${profileId}|${playlistId}|${targetType}|${targetKey}"
    val profileId: String,
    val playlistId: String,
    val targetType: String, // "category" or "item"
    val targetKey: String, // categoryName or "${kind}:${itemId}"
    val isHidden: Boolean = false,
    val customName: String = "",
    val customSortOrder: Int? = null,
    val updatedAt: Long = System.currentTimeMillis()
)

/**
 * Offline VOD / Series episode download task record.
 */
@Entity(
    tableName = "downloads",
    indices = [Index(value = ["status", "createdAt"])]
)
data class DownloadEntity(
    @PrimaryKey val id: String,
    val playlistId: String,
    val kind: String,
    val itemId: String,
    val title: String,
    val posterUrl: String = "",
    val sourceUrl: String,
    val headersJson: String = "{}",
    val localFilePath: String,
    val totalBytes: Long = 0L,
    val downloadedBytes: Long = 0L,
    val status: String = "QUEUED", // QUEUED, DOWNLOADING, PAUSED, COMPLETED, FAILED, CANCELED
    val errorMessage: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

/**
 * Persistent resumable background panel / combo scan session checkpoint.
 */
@Entity(tableName = "scan_sessions")
data class ScanSessionEntity(
    @PrimaryKey val id: String,
    val name: String,
    val scanType: String, // "panel_combo" or "mag_bulk"
    val totalCount: Int,
    val processedCount: Int,
    val hitCount: Int,
    val status: String, // RUNNING, PAUSED, COMPLETED, CANCELED
    val candidatesJson: String,
    val hitsJson: String = "[]",
    val concurrency: Int = 10,
    val useProxyPool: Boolean = false,
    val verifyFirstFrame: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis()
)

/**
 * Aggregated watch time statistics per profile & content item.
 */
@Entity(
    tableName = "watch_stats",
    indices = [Index(value = ["profileId", "totalWatchSec"])]
)
data class WatchStatEntity(
    @PrimaryKey val id: String, // "${profileId}|${playlistId}|${kind}|${itemId}"
    val profileId: String,
    val playlistId: String,
    val kind: String,
    val itemId: String,
    val itemName: String,
    val categoryName: String,
    val totalWatchSec: Long = 0L,
    val playCount: Int = 0,
    val lastPlayedAt: Long = System.currentTimeMillis()
)

/**
 * Proxy entry for HTTP / SOCKS4 / SOCKS5 scan proxy pool.
 */
@Entity(tableName = "proxies")
data class ProxyEntity(
    @PrimaryKey val id: String, // "${protocol}://${host}:${port}"
    val protocol: String, // "HTTP", "SOCKS4", "SOCKS5"
    val host: String,
    val port: Int,
    val username: String = "",
    val password: String = "",
    val isWorking: Boolean = false,
    val latencyMs: Long = -1L,
    val lastTestedAt: Long = 0L
)

/**
 * User-defined custom channel/media group per profile (v18.7.42 GroupDialog parity).
 */
@Entity(
    tableName = "custom_groups",
    indices = [Index(value = ["profileId", "name"], unique = true)]
)
data class CustomGroupEntity(
    @PrimaryKey val id: String,
    val profileId: String,
    val name: String,
    val createdAt: Long = System.currentTimeMillis()
)

/**
 * Membership mapping a media item into a user-defined custom group.
 */
@Entity(
    tableName = "custom_group_items",
    indices = [
        Index(value = ["groupId"]),
        Index(value = ["profileId", "playlistId", "kind", "itemId"])
    ]
)
data class CustomGroupItemEntity(
    @PrimaryKey val id: String, // "${groupId}|${playlistId}|${kind}|${itemId}"
    val groupId: String,
    val profileId: String,
    val playlistId: String,
    val kind: String,
    val itemId: String,
    val itemName: String = "",
    val itemLogo: String = "",
    val addedAt: Long = System.currentTimeMillis()
)

data class CategorySummary(
    val categoryName: String,
    val count: Int
)

data class KindCountSummary(
    val kind: String,
    val count: Int
)

object SearchNormalizer {
    fun normalize(input: String): String {
        if (input.isEmpty()) return ""
        val sb = StringBuilder(input.length)
        for (ch in input) {
            val mapped = when (ch) {
                'İ', 'I', 'ı', 'i' -> 'i'
                'Ğ', 'ğ' -> 'g'
                'Ü', 'ü' -> 'u'
                'Ş', 'ş' -> 's'
                'Ö', 'ö' -> 'o'
                'Ç', 'ç' -> 'c'
                else -> ch.lowercaseChar()
            }
            if (mapped.isLetterOrDigit() || mapped == ' ') {
                sb.append(mapped)
            } else {
                sb.append(' ')
            }
        }
        return sb.toString().trim().replace(Regex("\\s+"), " ")
    }
}
