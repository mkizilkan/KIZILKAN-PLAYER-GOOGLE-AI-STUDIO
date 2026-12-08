package com.example.data.iptv

import androidx.room.withTransaction
import com.example.data.db.AppDatabase
import com.example.data.db.LibraryStateEntity
import com.example.data.db.PlaylistEntity
import com.example.data.diagnostics.FlightRecorder
import com.example.data.net.HttpClients

data class DuplicateAccountGroup(
    val identityKey: String,
    val primary: PlaylistEntity,
    val duplicates: List<PlaylistEntity>,
    val mergedHostsPreview: List<String>,
    val estimatedRowsSaved: Int
)

data class MergeExecutionResult(
    val primaryPlaylistId: String,
    val mergedDuplicateCount: Int,
    val totalBackupHosts: Int,
    val migratedLibraryRows: Int
)

/**
 * Duplicate IPTV account detection and safe merging.
 * Strictly matches identity via credentials (user+pass or MAC) + account expiry/creation dates
 * (expDate + createdAtRaw). Never groups solely by panel name.
 */
class AccountMergeManager(
    private val db: AppDatabase,
    private val flightRecorder: FlightRecorder
) {

    fun computeIdentityKey(pl: PlaylistEntity): String? {
        val exp = pl.expDate.trim()
        val created = pl.createdAtRaw.trim()
        if (exp.isEmpty() && created.isEmpty()) return null

        return when (pl.source) {
            "xtream" -> {
                val u = pl.username.trim().lowercase()
                val p = pl.password.trim()
                if (u.isEmpty() || p.isEmpty()) null
                else "xtream|$u|$p|$exp|$created"
            }
            "stalker" -> {
                val mac = pl.stalkerMac.trim().uppercase()
                if (mac.isEmpty()) null
                else "stalker|$mac|$exp|$created"
            }
            else -> null
        }
    }

    suspend fun findDuplicateGroups(): List<DuplicateAccountGroup> {
        val all = db.playlistDao().getAll()
        val grouped = all.mapNotNull { pl ->
            computeIdentityKey(pl)?.let { key -> key to pl }
        }.groupBy({ it.first }, { it.second })

        return grouped.mapNotNull { (key, members) ->
            if (members.size < 2) return@mapNotNull null
            val sorted = members.sortedByDescending { it.liveCount + it.vodCount + it.seriesCount }
            val primary = sorted.first()
            val dups = sorted.drop(1)
            val allHosts = collectDistinctHosts(members)
            val savedRows = dups.sumOf { it.liveCount + it.vodCount + it.seriesCount }
            DuplicateAccountGroup(
                identityKey = key,
                primary = primary,
                duplicates = dups,
                mergedHostsPreview = allHosts,
                estimatedRowsSaved = savedRows
            )
        }
    }

    suspend fun executeMerge(
        primaryId: String,
        duplicateIds: List<String>
    ): MergeExecutionResult {
        val primary = db.playlistDao().getById(primaryId)
            ?: throw IllegalArgumentException("Birincil liste bulunamadı.")
        val duplicates = duplicateIds.mapNotNull { id ->
            if (id == primaryId) null else db.playlistDao().getById(id)
        }
        if (duplicates.isEmpty()) {
            return MergeExecutionResult(primaryId, 0, HttpClients.parseStringList(primary.backupHostsJson).size, 0)
        }

        val allMembers = listOf(primary) + duplicates
        val primaryHost = HttpClients.canonicalEndpointKey(
            if (primary.source == "stalker") primary.stalkerPortal else primary.url
        )
        val mergedBackupHosts = collectDistinctHosts(allMembers)
            .filter { HttpClients.canonicalEndpointKey(it) != primaryHost }

        val mergedServerCodes = allMembers
            .flatMap { HttpClients.parseStringList(it.serverCodeSourcesJson) }
            .distinct()

        var migratedRows = 0

        db.withTransaction {
            val updatedPrimary = primary.copy(
                backupHostsJson = HttpClients.encodeStringList(mergedBackupHosts),
                serverCodeSourcesJson = HttpClients.encodeStringList(mergedServerCodes),
                lastUpdatedAt = System.currentTimeMillis()
            )
            db.playlistDao().upsert(updatedPrimary)

            for (dup in duplicates) {
                val dupLibrary = db.libraryStateDao().getByPlaylist(dup.id)
                val migrated = dupLibrary.map { state ->
                    val newId = "${state.profileId}|${primary.id}|${state.kind}|${state.itemId}"
                    val existing = db.libraryStateDao().getById(newId)
                    if (existing != null) {
                        existing.copy(
                            isFavorite = existing.isFavorite || state.isFavorite,
                            isWatched = existing.isWatched || state.isWatched,
                            lastWatchedAt = maxOf(existing.lastWatchedAt, state.lastWatchedAt),
                            positionSec = maxOf(existing.positionSec, state.positionSec),
                            durationSec = maxOf(existing.durationSec, state.durationSec),
                            lastEpisodeId = existing.lastEpisodeId.ifBlank { state.lastEpisodeId }
                        )
                    } else {
                        LibraryStateEntity(
                            id = newId,
                            profileId = state.profileId,
                            playlistId = primary.id,
                            kind = state.kind,
                            itemId = state.itemId,
                            itemName = state.itemName,
                            itemLogo = state.itemLogo,
                            categoryName = state.categoryName,
                            isFavorite = state.isFavorite,
                            lastWatchedAt = state.lastWatchedAt,
                            positionSec = state.positionSec,
                            durationSec = state.durationSec,
                            isWatched = state.isWatched,
                            lastEpisodeId = state.lastEpisodeId,
                            lastSeasonNum = state.lastSeasonNum,
                            lastEpisodeNum = state.lastEpisodeNum
                        )
                    }
                }
                if (migrated.isNotEmpty()) {
                    db.libraryStateDao().upsertAll(migrated)
                    migratedRows += migrated.size
                }
                db.libraryStateDao().deleteByPlaylist(dup.id)
                db.mediaItemDao().deleteByPlaylist(dup.id)
                db.epgDao().deleteByPlaylist(dup.id)
                db.engineMemoDao().deleteByPlaylist(dup.id)
                db.playlistDao().deleteById(dup.id)
            }
        }

        flightRecorder.log(
            category = "account",
            eventName = "DUPLICATE_MERGE_OK",
            message = "${duplicates.size} kopya hesap birleştirildi (${mergedBackupHosts.size} yedek DNS, $migratedRows kütüphane kaydı aktarıldı).",
            details = mapOf("primaryId" to primary.id, "mergedCount" to duplicates.size)
        )

        return MergeExecutionResult(
            primaryPlaylistId = primary.id,
            mergedDuplicateCount = duplicates.size,
            totalBackupHosts = mergedBackupHosts.size,
            migratedLibraryRows = migratedRows
        )
    }

    private fun collectDistinctHosts(members: List<PlaylistEntity>): List<String> {
        val seen = LinkedHashMap<String, String>()
        members.forEach { pl ->
            val primaryUrl = if (pl.source == "stalker") pl.stalkerPortal else pl.url
            if (primaryUrl.isNotBlank()) {
                seen.putIfAbsent(HttpClients.canonicalEndpointKey(primaryUrl), HttpClients.normalizeBaseUrl(primaryUrl))
            }
            HttpClients.parseStringList(pl.backupHostsJson).forEach { host ->
                seen.putIfAbsent(HttpClients.canonicalEndpointKey(host), HttpClients.normalizeBaseUrl(host))
            }
        }
        return seen.values.toList()
    }
}
