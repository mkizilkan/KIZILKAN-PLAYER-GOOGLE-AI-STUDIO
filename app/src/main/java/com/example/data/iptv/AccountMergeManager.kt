package com.example.data.iptv

import androidx.room.withTransaction
import com.example.data.db.AppDatabase
import com.example.data.db.LibraryStateEntity
import com.example.data.db.PlaylistEntity
import com.example.data.diagnostics.FlightRecorder
import com.example.data.net.HttpClients
import java.util.Locale

data class DuplicateAccountGroup(
    val identityKey: String,
    val primary: PlaylistEntity,
    val duplicates: List<PlaylistEntity>,
    val mergedHostsPreview: List<String>,
    val estimatedRowsSaved: Int,
    val serverCodeSourceCount: Int = 0
)

data class MergeExecutionResult(
    val primaryPlaylistId: String,
    val mergedDuplicateCount: Int,
    val totalBackupHosts: Int,
    val migratedLibraryRows: Int,
    val mergedServerCodeSources: Int = 0
)

/**
 * Duplicate IPTV account detection and safe merging.
 * - H1: Preserves and merges structured ServerCodeBinding JSON objects across all members.
 * - H6: Preserves case sensitivity on Xtream usernames (never lowercases username).
 * Strictly matches identity via credentials (user+pass or MAC) + account expiry/creation dates
 * (expDate + createdAtRaw). Never groups solely by panel name.
 */
class AccountMergeManager(
    private val db: AppDatabase,
    private val flightRecorder: FlightRecorder
) {

    fun computeIdentityKey(pl: PlaylistEntity): String? =
        Companion.computeIdentityKey(pl)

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
            val mergedBinding = mergeServerCodeBindings(primary, dups)
            DuplicateAccountGroup(
                identityKey = key,
                primary = primary,
                duplicates = dups,
                mergedHostsPreview = allHosts,
                estimatedRowsSaved = savedRows,
                serverCodeSourceCount = mergedBinding?.sources?.size ?: 0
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

        val mergedServerCodeJson = mergeServerCodeSources(primary, duplicates)
        val mergedBinding = ServerCodeBinding.fromJson(mergedServerCodeJson)

        var migratedRows = 0

        db.withTransaction {
            val updatedPrimary = primary.copy(
                backupHostsJson = HttpClients.encodeStringList(mergedBackupHosts),
                serverCodeSourcesJson = mergedServerCodeJson,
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

        val sourceCount = mergedBinding?.sources?.size ?: 0
        flightRecorder.log(
            category = "account",
            eventName = "DUPLICATE_MERGE_OK",
            message = "${duplicates.size} kopya hesap birleştirildi (${mergedBackupHosts.size} yedek DNS, $sourceCount sunucu kodu kaynağı, $migratedRows kütüphane kaydı aktarıldı).",
            details = mapOf(
                "primaryId" to primary.id,
                "mergedCount" to duplicates.size,
                "serverCodeSources" to sourceCount
            )
        )

        return MergeExecutionResult(
            primaryPlaylistId = primary.id,
            mergedDuplicateCount = duplicates.size,
            totalBackupHosts = mergedBackupHosts.size,
            migratedLibraryRows = migratedRows,
            mergedServerCodeSources = sourceCount
        )
    }

    /**
     * Merges a newly entered DNS host (and optional ServerCodeBinding) into an existing playlist
     * as a backup DNS without creating a duplicate playlist row.
     */
    suspend fun appendBackupDnsToExisting(
        existingId: String,
        newHost: String,
        newBinding: ServerCodeBinding? = null
    ): PlaylistEntity {
        val existing = db.playlistDao().getById(existingId)
            ?: throw IllegalArgumentException("Mevcut liste bulunamadı.")
        val cleanNew = HttpClients.normalizeBaseUrl(newHost)
        val primaryKey = HttpClients.canonicalEndpointKey(
            if (existing.source == "stalker") existing.stalkerPortal else existing.url
        )
        val currentBackups = HttpClients.parseStringList(existing.backupHostsJson)
        val nextBackups = (currentBackups + listOfNotNull(cleanNew.takeIf {
            it.isNotBlank() && HttpClients.canonicalEndpointKey(it) != primaryKey
        })).distinctBy { HttpClients.canonicalEndpointKey(it) }

        val mergedBinding = if (newBinding != null) {
            val synthetic = existing.copy(id = "tmp_new_binding", serverCodeSourcesJson = newBinding.toJson())
            mergeServerCodeBindings(existing, listOf(synthetic))
        } else {
            ServerCodeBinding.fromJson(existing.serverCodeSourcesJson)
        }

        val updated = existing.copy(
            backupHostsJson = HttpClients.encodeStringList(nextBackups),
            serverCodeSourcesJson = mergedBinding?.toJson() ?: existing.serverCodeSourcesJson,
            lastUpdatedAt = System.currentTimeMillis()
        )
        db.playlistDao().upsert(updated)
        flightRecorder.log(
            category = "account",
            eventName = "BACKUP_DNS_APPENDED",
            message = "${existing.name} hesabına yedek DNS eklendi (toplam ${nextBackups.size} yedek).",
            details = mapOf("playlistId" to existing.id, "backupCount" to nextBackups.size)
        )
        return updated
    }

    suspend fun findDuplicateCandidateForAdd(
        source: String,
        newHost: String,
        username: String = "",
        password: String = "",
        mac: String = ""
    ): PlaylistEntity? {
        val all = db.playlistDao().getAll()
        val match = Companion.findDuplicateCandidateForAdd(
            existingPlaylists = all,
            source = source,
            username = username,
            password = password,
            mac = mac
        ) ?: return null
        // Even if same or different DNS, warn user so they can append as backup DNS or add separately
        return match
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

    companion object {
        fun computeIdentityKey(pl: PlaylistEntity): String? {
            val exp = pl.expDate.trim()
            val created = pl.createdAtRaw.trim()
            if (exp.isEmpty() && created.isEmpty()) return null

            return when (pl.source) {
                "xtream" -> {
                    // H6: Xtream usernames are case-sensitive on most panels. Never lowercase.
                    val u = pl.username.trim()
                    val p = pl.password.trim()
                    if (u.isEmpty() || p.isEmpty()) null
                    else "xtream|$u|$p|$exp|$created"
                }
                "stalker" -> {
                    val mac = pl.stalkerMac.trim().uppercase(Locale.ROOT)
                    if (mac.isEmpty()) null
                    else "stalker|$mac|$exp|$created"
                }
                else -> null
            }
        }

        /**
         * Finds an existing playlist matching the same Xtream (case-sensitive user + pass)
         * or MAG (uppercase MAC) credentials regardless of DNS host.
         */
        fun findDuplicateCandidateForAdd(
            existingPlaylists: List<PlaylistEntity>,
            source: String,
            username: String = "",
            password: String = "",
            mac: String = ""
        ): PlaylistEntity? {
            return when (source) {
                "xtream" -> {
                    val u = username.trim()
                    val p = password.trim()
                    if (u.isEmpty() || p.isEmpty()) null
                    else existingPlaylists.firstOrNull {
                        it.source == "xtream" && it.username.trim() == u && it.password.trim() == p
                    }
                }
                "stalker" -> {
                    val m = mac.trim().uppercase(Locale.ROOT)
                    if (m.isEmpty()) null
                    else existingPlaylists.firstOrNull {
                        it.source == "stalker" && it.stalkerMac.trim().uppercase(Locale.ROOT) == m
                    }
                }
                else -> null
            }
        }

        private fun originKey(o: PanelOrigin): String =
            listOf(
                HttpClients.canonicalEndpointKey(o.baseUrl),
                o.panelName.trim().lowercase(Locale.ROOT),
                o.realCode?.trim().orEmpty()
            ).joinToString("|")

        /**
         * H1: Merges ServerCodeBinding JSON objects across primary and duplicate playlists.
         * - Seed: primary's binding (or first valid binding).
         * - sources: deduplicated union by (baseUrl|panelName|realCode), merging hosts & preserving userAgent.
         * - Legacy bindings without sources derive a PanelOrigin from codeSource + panelName.
         * - validatedHosts & selectedHosts: order-preserving distinct union.
         * - autoResolve = true, allowDirectoryAlternatives = true.
         * Returns null if NO member has a valid binding.
         */
        fun mergeServerCodeBindings(primary: PlaylistEntity, others: List<PlaylistEntity>): ServerCodeBinding? {
            val members = listOf(primary) + others
            val bindings = members.mapNotNull { ServerCodeBinding.fromJson(it.serverCodeSourcesJson) }
            if (bindings.isEmpty()) return null
            val seed = ServerCodeBinding.fromJson(primary.serverCodeSourcesJson) ?: bindings.first()

            val origins = LinkedHashMap<String, PanelOrigin>()
            for (b in bindings) {
                val list = b.sources.ifEmpty {
                    if (b.codeSource.isNotBlank() && b.panelName.isNotBlank()) {
                        listOf(
                            PanelOrigin(
                                source = if (b.codeSource.contains("masteriptv", ignoreCase = true)) {
                                    DirectorySource.MASTERIPTV
                                } else {
                                    DirectorySource.SPLAYER
                                },
                                baseUrl = b.codeSource,
                                panelName = b.panelName,
                                realCode = b.code.takeIf { it.isNotBlank() },
                                hosts = emptyList(),
                                userAgent = b.userAgent
                            )
                        )
                    } else emptyList()
                }
                for (o in list) {
                    val k = originKey(o)
                    val prev = origins[k]
                    origins[k] = if (prev == null) {
                        o
                    } else {
                        prev.copy(
                            hosts = (prev.hosts + o.hosts).distinct(),
                            userAgent = prev.userAgent.ifBlank { o.userAgent }
                        )
                    }
                }
            }
            for (member in members) {
                if (ServerCodeBinding.fromJson(member.serverCodeSourcesJson) == null) {
                    val legacyUrls = HttpClients.parseStringList(member.serverCodeSourcesJson)
                    for (legacyUrl in legacyUrls) {
                        val trimmed = legacyUrl.trim()
                        if (trimmed.isBlank()) continue
                        val o = PanelOrigin(
                            source = if (trimmed.contains("masteriptv", ignoreCase = true)) {
                                DirectorySource.MASTERIPTV
                            } else {
                                DirectorySource.SPLAYER
                            },
                            baseUrl = trimmed,
                            panelName = seed.panelName.ifBlank { member.name },
                            realCode = seed.code.takeIf { it.isNotBlank() },
                            hosts = emptyList(),
                            userAgent = ""
                        )
                        val k = originKey(o)
                        if (!origins.containsKey(k)) {
                            origins[k] = o
                        }
                    }
                }
            }
            val mergedUa = bindings.firstNotNullOfOrNull { it.userAgent.takeIf { ua -> ua.isNotBlank() } }.orEmpty()
            val mergedCode = seed.code.ifBlank { bindings.firstOrNull { it.code.isNotBlank() }?.code.orEmpty() }
            val mergedPreferred = seed.preferredServer.ifBlank {
                bindings.firstOrNull { it.preferredServer.isNotBlank() }?.preferredServer.orEmpty()
            }
            val mergedValidated = LinkedHashMap<String, String>().apply {
                (listOf(seed) + bindings).flatMap { it.validatedHosts }.forEach { h ->
                    if (h.isNotBlank()) putIfAbsent(HttpClients.canonicalEndpointKey(h), h)
                }
            }.values.toList()
            val mergedSelected = LinkedHashMap<String, String>().apply {
                (listOf(seed) + bindings).flatMap { it.selectedHosts }.forEach { h ->
                    if (h.isNotBlank()) putIfAbsent(HttpClients.canonicalEndpointKey(h), h)
                }
            }.values.toList()
            return seed.copy(
                code = mergedCode,
                preferredServer = mergedPreferred,
                sources = origins.values.toList(),
                validatedHosts = mergedValidated,
                selectedHosts = mergedSelected,
                autoResolve = true,
                allowDirectoryAlternatives = true,
                userAgent = seed.userAgent.ifBlank { mergedUa }
            )
        }

        /**
         * H1 full merger: merges structured ServerCodeBinding JSON objects across primary and duplicates.
         * If no member has a structured binding, falls back to merging legacy plain string arrays;
         * if none exist either, leaves primary.serverCodeSourcesJson untouched.
         */
        fun mergeServerCodeSources(primary: PlaylistEntity, duplicates: List<PlaylistEntity>): String {
            val structured = mergeServerCodeBindings(primary, duplicates)
            if (structured != null) return structured.toJson()
            val members = listOf(primary) + duplicates
            val legacy = members.flatMap { HttpClients.parseStringList(it.serverCodeSourcesJson) }.distinct()
            return if (legacy.isNotEmpty()) HttpClients.encodeStringList(legacy) else primary.serverCodeSourcesJson
        }
    }
}
