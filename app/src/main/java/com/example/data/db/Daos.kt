package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface ProfileDao {
    @Query("SELECT * FROM profiles ORDER BY createdAt ASC")
    fun observeAll(): Flow<List<ProfileEntity>>

    @Query("SELECT * FROM profiles ORDER BY createdAt ASC")
    suspend fun getAll(): List<ProfileEntity>

    @Query("SELECT * FROM profiles WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): ProfileEntity?

    @Upsert
    suspend fun upsert(profile: ProfileEntity)

    @Query("DELETE FROM profiles WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface PlaylistDao {
    @Query("SELECT * FROM playlists ORDER BY sortOrder ASC, lastUpdatedAt DESC")
    fun observeAll(): Flow<List<PlaylistEntity>>

    @Query("SELECT * FROM playlists ORDER BY sortOrder ASC, lastUpdatedAt DESC")
    suspend fun getAll(): List<PlaylistEntity>

    @Query("SELECT * FROM playlists WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): PlaylistEntity?

    @Upsert
    suspend fun upsert(playlist: PlaylistEntity)

    @Query("UPDATE playlists SET liveCount = :live, vodCount = :vod, seriesCount = :series, lastUpdatedAt = :updatedAt WHERE id = :id")
    suspend fun updateCounts(id: String, live: Int, vod: Int, series: Int, updatedAt: Long)

    @Query("UPDATE playlists SET sortOrder = :order WHERE id = :id")
    suspend fun updateSortOrder(id: String, order: Int)

    @Query("SELECT COALESCE(MAX(sortOrder), -1) FROM playlists")
    suspend fun maxSortOrder(): Int

    @Query("DELETE FROM playlists WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface MediaItemDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBatch(items: List<MediaItemEntity>)

    @Query("DELETE FROM media_items WHERE playlistId = :playlistId")
    suspend fun deleteByPlaylist(playlistId: String)

    @Query("DELETE FROM media_items WHERE playlistId = :playlistId AND kind = :kind")
    suspend fun deleteByPlaylistAndKind(playlistId: String, kind: String)

    @Query(
        """
        SELECT categoryName, COUNT(*) as count
        FROM media_items
        WHERE playlistId = :playlistId AND kind = :kind
        GROUP BY categoryName
        ORDER BY MIN(sortOrder) ASC, categoryName ASC
        """
    )
    suspend fun getCategories(playlistId: String, kind: String): List<CategorySummary>

    @Query(
        """
        SELECT DISTINCT categoryName
        FROM media_items
        WHERE playlistId = :playlistId AND categoryName != ''
        ORDER BY categoryName ASC
        """
    )
    suspend fun getAllCategoryNames(playlistId: String): List<String>

    @Query(
        """
        SELECT kind, COUNT(*) as count
        FROM media_items
        WHERE playlistId = :playlistId
        GROUP BY kind
        """
    )
    suspend fun getKindCounts(playlistId: String): List<KindCountSummary>

    @Query(
        """
        SELECT * FROM media_items
        WHERE playlistId = :playlistId AND kind = :kind
        ORDER BY sortOrder ASC
        LIMIT :limit OFFSET :offset
        """
    )
    suspend fun getItems(playlistId: String, kind: String, limit: Int = 500, offset: Int = 0): List<MediaItemEntity>

    @Query(
        """
        SELECT * FROM media_items
        WHERE playlistId = :playlistId AND kind = :kind AND categoryName = :categoryName
        ORDER BY sortOrder ASC
        LIMIT :limit OFFSET :offset
        """
    )
    suspend fun getItemsByCategory(
        playlistId: String,
        kind: String,
        categoryName: String,
        limit: Int = 500,
        offset: Int = 0
    ): List<MediaItemEntity>

    @Query(
        """
        SELECT * FROM media_items
        WHERE playlistId = :playlistId AND kind = :kind
          AND (:categoryName = '' OR categoryName = :categoryName)
          AND normalizedName LIKE '%' || :query || '%'
        ORDER BY sortOrder ASC
        LIMIT :limit
        """
    )
    suspend fun searchItems(
        playlistId: String,
        kind: String,
        categoryName: String,
        query: String,
        limit: Int = 250
    ): List<MediaItemEntity>

    @Query(
        """
        SELECT * FROM media_items
        WHERE normalizedName LIKE '%' || :query || '%'
        ORDER BY kind ASC, sortOrder ASC
        LIMIT :limit
        """
    )
    suspend fun globalSearch(query: String, limit: Int = 200): List<MediaItemEntity>

    @Query("SELECT * FROM media_items WHERE playlistId = :playlistId AND kind = :kind AND itemId = :itemId LIMIT 1")
    suspend fun getItem(playlistId: String, kind: String, itemId: String): MediaItemEntity?

    @Query("SELECT * FROM media_items WHERE playlistId = :playlistId AND kind = :kind AND itemId IN (:itemIds)")
    suspend fun getItemsByIds(playlistId: String, kind: String, itemIds: List<String>): List<MediaItemEntity>

    @Query("SELECT COUNT(*) FROM media_items WHERE playlistId = :playlistId")
    suspend fun countForPlaylist(playlistId: String): Int

    @Query("SELECT COUNT(*) FROM media_items WHERE playlistId NOT IN (SELECT id FROM playlists)")
    suspend fun countOrphanedItems(): Int

    @Query("DELETE FROM media_items WHERE playlistId NOT IN (SELECT id FROM playlists)")
    suspend fun deleteOrphanedItems(): Int

    @Query("SELECT kind || ':' || itemId FROM media_items WHERE playlistId = :playlistId")
    suspend fun getAllKeysForPlaylist(playlistId: String): List<String>

    @Query(
        """
        SELECT * FROM media_items
        WHERE playlistId = :playlistId AND kind = 'live' AND tvArchive = 1
        ORDER BY sortOrder ASC
        LIMIT :limit
        """
    )
    suspend fun getArchiveChannels(playlistId: String, limit: Int = 400): List<MediaItemEntity>

    @Query(
        """
        SELECT * FROM media_items
        WHERE kind = 'live' AND (:query = '' OR normalizedName LIKE '%' || :query || '%')
        ORDER BY playlistId ASC, sortOrder ASC
        LIMIT :limit
        """
    )
    suspend fun queryAllLiveChannels(query: String, limit: Int = 300): List<MediaItemEntity>

    @Transaction
    suspend fun replacePlaylistItems(playlistId: String, items: List<MediaItemEntity>) {
        deleteByPlaylist(playlistId)
        items.chunked(1000).forEach { chunk ->
            insertBatch(chunk)
        }
    }

    @Transaction
    suspend fun replaceKindItems(playlistId: String, kind: String, items: List<MediaItemEntity>) {
        deleteByPlaylistAndKind(playlistId, kind)
        items.chunked(1000).forEach { chunk ->
            insertBatch(chunk)
        }
    }
}

@Dao
interface LibraryStateDao {
    @Query("SELECT * FROM library_state WHERE profileId = :profileId AND isFavorite = 1 ORDER BY lastWatchedAt DESC, itemName ASC")
    fun observeFavorites(profileId: String): Flow<List<LibraryStateEntity>>

    @Query("SELECT * FROM library_state WHERE profileId = :profileId AND lastWatchedAt > 0 ORDER BY lastWatchedAt DESC LIMIT :limit")
    fun observeRecent(profileId: String, limit: Int = 60): Flow<List<LibraryStateEntity>>

    @Query("SELECT * FROM library_state WHERE profileId = :profileId")
    suspend fun getAllForProfile(profileId: String): List<LibraryStateEntity>

    @Query("SELECT * FROM library_state")
    suspend fun getAll(): List<LibraryStateEntity>

    @Query("SELECT * FROM library_state WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): LibraryStateEntity?

    @Upsert
    suspend fun upsert(state: LibraryStateEntity)

    @Upsert
    suspend fun upsertAll(states: List<LibraryStateEntity>)

    @Query("DELETE FROM library_state WHERE playlistId = :playlistId")
    suspend fun deleteByPlaylist(playlistId: String)

    @Query("SELECT * FROM library_state WHERE playlistId = :playlistId")
    suspend fun getByPlaylist(playlistId: String): List<LibraryStateEntity>
}

@Dao
interface EpgDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(programs: List<EpgProgramEntity>)

    @Query("DELETE FROM epg_programs WHERE playlistId = :playlistId")
    suspend fun deleteByPlaylist(playlistId: String)

    @Query("DELETE FROM epg_programs WHERE endEpochMs < :cutoffMs")
    suspend fun pruneExpired(cutoffMs: Long)

    @Query(
        """
        SELECT * FROM epg_programs
        WHERE playlistId = :playlistId
          AND channelKey IN (:channelKeys)
          AND endEpochMs >= :nowMs
          AND startEpochMs <= :windowEndMs
        ORDER BY channelKey ASC, startEpochMs ASC
        """
    )
    suspend fun getProgramsForChannels(
        playlistId: String,
        channelKeys: List<String>,
        nowMs: Long,
        windowEndMs: Long
    ): List<EpgProgramEntity>

    @Query(
        """
        SELECT * FROM epg_programs
        WHERE playlistId = :playlistId AND channelKey = :channelKey
        ORDER BY startEpochMs ASC
        LIMIT 80
        """
    )
    suspend fun getTimelineForChannel(playlistId: String, channelKey: String): List<EpgProgramEntity>
}

@Dao
interface EngineMemoDao {
    @Query("SELECT * FROM engine_memo WHERE id = :id LIMIT 1")
    suspend fun get(id: String): EngineMemoEntity?

    @Upsert
    suspend fun upsert(memo: EngineMemoEntity)

    @Query("DELETE FROM engine_memo WHERE playlistId = :playlistId")
    suspend fun deleteByPlaylist(playlistId: String)
}

@Dao
interface FlightEventDao {
    @Query("SELECT * FROM flight_events ORDER BY timestampMs DESC LIMIT :limit")
    fun observeRecent(limit: Int = 250): Flow<List<FlightEventEntity>>

    @Query("SELECT * FROM flight_events ORDER BY timestampMs DESC LIMIT :limit")
    suspend fun getRecent(limit: Int = 500): List<FlightEventEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(event: FlightEventEntity)

    @Query("DELETE FROM flight_events WHERE id NOT IN (SELECT id FROM flight_events ORDER BY timestampMs DESC LIMIT :keepCount)")
    suspend fun trimOld(keepCount: Int = 1500)

    @Query("DELETE FROM flight_events")
    suspend fun clearAll()
}

@Dao
interface ChannelOverrideDao {
    @Query("SELECT * FROM channel_overrides WHERE profileId = :profileId AND playlistId = :playlistId")
    fun observeForPlaylist(profileId: String, playlistId: String): Flow<List<ChannelOverrideEntity>>

    @Query("SELECT * FROM channel_overrides WHERE profileId = :profileId AND playlistId = :playlistId")
    suspend fun getForPlaylist(profileId: String, playlistId: String): List<ChannelOverrideEntity>

    @Query("SELECT * FROM channel_overrides")
    suspend fun getAll(): List<ChannelOverrideEntity>

    @Upsert
    suspend fun upsert(override: ChannelOverrideEntity)

    @Upsert
    suspend fun upsertAll(overrides: List<ChannelOverrideEntity>)

    @Query("DELETE FROM channel_overrides WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM channel_overrides WHERE playlistId = :playlistId")
    suspend fun deleteByPlaylist(playlistId: String)
}

@Dao
interface DownloadDao {
    @Query("SELECT * FROM downloads ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): DownloadEntity?

    @Upsert
    suspend fun upsert(download: DownloadEntity)

    @Query("UPDATE downloads SET downloadedBytes = :downloaded, totalBytes = :total, status = :status, errorMessage = :error WHERE id = :id")
    suspend fun updateProgress(id: String, downloaded: Long, total: Long, status: String, error: String = "")

    @Query("DELETE FROM downloads WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface ScanSessionDao {
    @Query("SELECT * FROM scan_sessions ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<ScanSessionEntity>>

    @Query("SELECT * FROM scan_sessions WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): ScanSessionEntity?

    @Upsert
    suspend fun upsert(session: ScanSessionEntity)

    @Query("DELETE FROM scan_sessions WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface WatchStatDao {
    @Query("SELECT * FROM watch_stats WHERE profileId = :profileId ORDER BY totalWatchSec DESC LIMIT 50")
    fun observeTopForProfile(profileId: String): Flow<List<WatchStatEntity>>

    @Query("SELECT * FROM watch_stats WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): WatchStatEntity?

    @Upsert
    suspend fun upsert(stat: WatchStatEntity)

    @Query("DELETE FROM watch_stats WHERE profileId = :profileId")
    suspend fun clearForProfile(profileId: String)
}

@Dao
interface ProxyDao {
    @Query("SELECT * FROM proxies ORDER BY isWorking DESC, latencyMs ASC")
    fun observeAll(): Flow<List<ProxyEntity>>

    @Query("SELECT * FROM proxies WHERE isWorking = 1 ORDER BY latencyMs ASC")
    suspend fun getWorking(): List<ProxyEntity>

    @Query("SELECT * FROM proxies")
    suspend fun getAll(): List<ProxyEntity>

    @Upsert
    suspend fun upsertAll(proxies: List<ProxyEntity>)

    @Upsert
    suspend fun upsert(proxy: ProxyEntity)

    @Query("DELETE FROM proxies WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM proxies")
    suspend fun clearAll()
}

@Dao
interface CustomGroupDao {
    @Query("SELECT * FROM custom_groups WHERE profileId = :profileId ORDER BY name ASC")
    fun observeGroups(profileId: String): Flow<List<CustomGroupEntity>>

    @Query("SELECT * FROM custom_groups")
    suspend fun getAllGroups(): List<CustomGroupEntity>

    @Query("SELECT * FROM custom_group_items WHERE profileId = :profileId ORDER BY addedAt DESC")
    fun observeMemberships(profileId: String): Flow<List<CustomGroupItemEntity>>

    @Query("SELECT * FROM custom_group_items")
    suspend fun getAllMemberships(): List<CustomGroupItemEntity>

    @Query("SELECT * FROM custom_group_items WHERE groupId = :groupId ORDER BY addedAt DESC")
    suspend fun getMembershipsForGroup(groupId: String): List<CustomGroupItemEntity>

    @Upsert
    suspend fun upsertGroup(group: CustomGroupEntity)

    @Upsert
    suspend fun upsertGroups(groups: List<CustomGroupEntity>)

    @Upsert
    suspend fun upsertMembership(item: CustomGroupItemEntity)

    @Upsert
    suspend fun upsertMemberships(items: List<CustomGroupItemEntity>)

    @Query("DELETE FROM custom_group_items WHERE id = :id")
    suspend fun deleteMembershipById(id: String)

    @Query("DELETE FROM custom_group_items WHERE groupId = :groupId")
    suspend fun deleteMembershipsByGroup(groupId: String)

    @Query("DELETE FROM custom_groups WHERE id = :groupId")
    suspend fun deleteGroupById(groupId: String)

    @Transaction
    suspend fun deleteGroupAndMembers(groupId: String) {
        deleteMembershipsByGroup(groupId)
        deleteGroupById(groupId)
    }
}
