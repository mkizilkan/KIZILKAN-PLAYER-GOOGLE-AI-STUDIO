package com.example.ui.screens

import com.example.data.db.PlaylistEntity
import com.example.data.iptv.PlaylistExpiry
import com.example.data.iptv.SimpleJson

/**
 * All 15 saved-playlist sorting modes (L3).
 */
enum class PlaylistSortMode(val key: String, val label: String) {
    MANUAL("manual", "Özel sıra (manuel)"),
    NAME_ASC("name-asc", "Ada göre (A→Z)"),
    NAME_DESC("name-desc", "Ada göre (Z→A)"),
    TYPE("type", "Türe göre (Xtream / MAG / M3U)"),
    TOTAL_DESC("total-desc", "Toplam içerik (çoktan aza)"),
    TOTAL_ASC("total-asc", "Toplam içerik (azdan çoğa)"),
    LIVE_DESC("live-desc", "Canlı kanal (çoktan aza)"),
    VOD_DESC("vod-desc", "Film sayısı (çoktan aza)"),
    SERIES_DESC("series-desc", "Dizi sayısı (çoktan aza)"),
    EXPIRY_ASC("expiry-asc", "Bitiş tarihi (yakından uzağa)"),
    EXPIRY_DESC("expiry-desc", "Bitiş tarihi (uzaktan yakına)"),
    ADDED_DESC("added-desc", "Eklenme tarihi (en yeni)"),
    ADDED_ASC("added-asc", "Eklenme tarihi (en eski)"),
    LAST_USED_DESC("last-used-desc", "Son açılana göre"),
    LAST_UPDATED_DESC("last-updated-desc", "Son yenilenene göre");

    companion object {
        fun fromKey(key: String?): PlaylistSortMode =
            entries.firstOrNull { it.key == key } ?: MANUAL
    }
}

/**
 * Local-only playlist timestamps persisted in DataStore (no Room schema change required).
 */
data class PlaylistLocalMeta(
    val addedAt: Long = 0L,
    val lastUsedAt: Long = 0L
)

/**
 * Pure-Kotlin saved-playlist sorting engine (L3, L4) with deterministic 29-letter
 * Turkish alphabet collation (A B C Ç D E F G Ğ H I İ J K L M N O Ö P Q R S Ş T U Ü V W X Y Z).
 */
object PlaylistSorting {

    private val trAlphabetOrder: Map<Char, Int> = buildMap {
        val letters = listOf(
            'a' to 'A', 'b' to 'B', 'c' to 'C', 'ç' to 'Ç', 'd' to 'D',
            'e' to 'E', 'f' to 'F', 'g' to 'G', 'ğ' to 'Ğ', 'h' to 'H',
            'ı' to 'I', 'i' to 'İ', 'j' to 'J', 'k' to 'K', 'l' to 'L',
            'm' to 'M', 'n' to 'N', 'o' to 'O', 'ö' to 'Ö', 'p' to 'P',
            'q' to 'Q', 'r' to 'R', 's' to 'S', 'ş' to 'Ş', 't' to 'T',
            'u' to 'U', 'ü' to 'Ü', 'v' to 'V', 'w' to 'W', 'x' to 'X',
            'y' to 'Y', 'z' to 'Z'
        )
        letters.forEachIndexed { idx, (lower, upper) ->
            val rank = 100 + idx
            put(lower, rank)
            put(upper, rank)
        }
    }

    /**
     * Deterministic Turkish case-insensitive comparison:
     * guarantees Cem < Çağ < Dora, Işık < İzmir, Ozan < Ömer < Pınar,
     * Sena < Şule < Tuna, Uğur < Ümit < Veli across every Android/JVM locale build.
     */
    fun compareTr(a: String, b: String): Int {
        val sa = a.trim()
        val sb = b.trim()
        val len = minOf(sa.length, sb.length)
        for (i in 0 until len) {
            val ca = sa[i]
            val cb = sb[i]
            if (ca == cb) continue
            val ra = trRank(ca)
            val rb = trRank(cb)
            if (ra != rb) return ra.compareTo(rb)
        }
        if (sa.length != sb.length) return sa.length.compareTo(sb.length)
        return sa.compareTo(sb)
    }

    private fun trRank(ch: Char): Int {
        trAlphabetOrder[ch]?.let { return it }
        return when {
            ch.isWhitespace() -> 1
            ch in '0'..'9' -> 20 + (ch - '0')
            else -> 1000 + ch.code
        }
    }

    fun sourceTypeRank(source: String): Int = when (source.lowercase()) {
        "xtream" -> 0
        "stalker", "mag" -> 1
        "m3u_url" -> 2
        "m3u_file" -> 3
        else -> 4
    }

    fun totalItems(pl: PlaylistEntity): Int =
        (pl.liveCount + pl.vodCount + pl.seriesCount).coerceAtLeast(0)

    /**
     * Sorts [playlists] using [mode], optional [pinnedFirst] partitioning, and [localMeta].
     * Unknown/invalid expiry dates always sort to the end for both EXPIRY_ASC and EXPIRY_DESC.
     */
    fun sortPlaylists(
        playlists: List<PlaylistEntity>,
        mode: PlaylistSortMode,
        pinnedFirst: Boolean,
        pinnedIds: Set<String>,
        localMeta: Map<String, PlaylistLocalMeta> = emptyMap(),
        nowMs: Long = System.currentTimeMillis()
    ): List<PlaylistEntity> {
        if (playlists.size <= 1) return playlists

        val comparator = Comparator<PlaylistEntity> { a, b ->
            if (pinnedFirst) {
                val pa = pinnedIds.contains(a.id)
                val pb = pinnedIds.contains(b.id)
                if (pa != pb) return@Comparator if (pa) -1 else 1
            }

            val primary = when (mode) {
                PlaylistSortMode.MANUAL -> a.sortOrder.compareTo(b.sortOrder)
                PlaylistSortMode.NAME_ASC -> compareTr(a.name, b.name)
                PlaylistSortMode.NAME_DESC -> compareTr(b.name, a.name)
                PlaylistSortMode.TYPE -> sourceTypeRank(a.source).compareTo(sourceTypeRank(b.source))
                PlaylistSortMode.TOTAL_DESC -> totalItems(b).compareTo(totalItems(a))
                PlaylistSortMode.TOTAL_ASC -> totalItems(a).compareTo(totalItems(b))
                PlaylistSortMode.LIVE_DESC -> b.liveCount.compareTo(a.liveCount)
                PlaylistSortMode.VOD_DESC -> b.vodCount.compareTo(a.vodCount)
                PlaylistSortMode.SERIES_DESC -> b.seriesCount.compareTo(a.seriesCount)
                PlaylistSortMode.EXPIRY_ASC -> compareExpiry(a.expDate, b.expDate, ascending = true)
                PlaylistSortMode.EXPIRY_DESC -> compareExpiry(a.expDate, b.expDate, ascending = false)
                PlaylistSortMode.ADDED_DESC -> {
                    val ta = localMeta[a.id]?.addedAt ?: a.lastUpdatedAt
                    val tb = localMeta[b.id]?.addedAt ?: b.lastUpdatedAt
                    tb.compareTo(ta)
                }
                PlaylistSortMode.ADDED_ASC -> {
                    val ta = localMeta[a.id]?.addedAt ?: a.lastUpdatedAt
                    val tb = localMeta[b.id]?.addedAt ?: b.lastUpdatedAt
                    ta.compareTo(tb)
                }
                PlaylistSortMode.LAST_USED_DESC -> {
                    val ta = localMeta[a.id]?.lastUsedAt ?: 0L
                    val tb = localMeta[b.id]?.lastUsedAt ?: 0L
                    tb.compareTo(ta)
                }
                PlaylistSortMode.LAST_UPDATED_DESC -> b.lastUpdatedAt.compareTo(a.lastUpdatedAt)
            }
            if (primary != 0) return@Comparator primary
            val byManual = a.sortOrder.compareTo(b.sortOrder)
            if (byManual != 0) return@Comparator byManual
            val byName = compareTr(a.name, b.name)
            if (byName != 0) return@Comparator byName
            a.id.compareTo(b.id)
        }

        // Suppress unused parameter warning while keeping nowMs available for callers/tests
        @Suppress("UNUSED_EXPRESSION")
        nowMs
        return playlists.sortedWith(comparator)
    }

    private fun compareExpiry(rawA: String?, rawB: String?, ascending: Boolean): Int {
        val catA = expiryBucket(rawA)
        val catB = expiryBucket(rawB)
        // Unknown (bucket 2) ALWAYS goes last regardless of ascending/descending!
        if (catA == 2 && catB == 2) return 0
        if (catA == 2) return 1
        if (catB == 2) return -1

        // Unlimited (bucket 1) vs Finite date (bucket 0)
        if (catA != catB) {
            return if (ascending) {
                // Near -> Far: finite dates first, then unlimited
                catA.compareTo(catB)
            } else {
                // Far -> Near: unlimited first (furthest possible), then finite dates descending
                catB.compareTo(catA)
            }
        }
        if (catA == 1) return 0 // both unlimited

        val msA = PlaylistExpiry.parseMs(rawA) ?: 0L
        val msB = PlaylistExpiry.parseMs(rawB) ?: 0L
        return if (ascending) msA.compareTo(msB) else msB.compareTo(msA)
    }

    /** 0 = finite valid date, 1 = unlimited, 2 = unknown/invalid */
    private fun expiryBucket(raw: String?): Int = when {
        PlaylistExpiry.isUnlimited(raw) -> 1
        PlaylistExpiry.parseMs(raw) != null -> 0
        else -> 2
    }

    fun encodeLocalMeta(meta: Map<String, PlaylistLocalMeta>): String {
        val sb = StringBuilder("{")
        var first = true
        for ((id, m) in meta) {
            if (!first) sb.append(',')
            first = false
            sb.append(SimpleJson.quote(id)).append(":{\"addedAt\":")
                .append(m.addedAt).append(",\"lastUsedAt\":")
                .append(m.lastUsedAt).append('}')
        }
        sb.append('}')
        return sb.toString()
    }

    fun decodeLocalMeta(raw: String?): Map<String, PlaylistLocalMeta> {
        val trimmed = raw?.trim().orEmpty()
        if (!trimmed.startsWith("{")) return emptyMap()
        val root = SimpleJson.parse(trimmed) as? Map<*, *> ?: return emptyMap()
        val out = LinkedHashMap<String, PlaylistLocalMeta>()
        for ((k, v) in root) {
            val id = k as? String ?: continue
            val m = v as? Map<*, *> ?: continue
            val addedAt = (m["addedAt"] as? Number)?.toLong() ?: 0L
            val lastUsedAt = (m["lastUsedAt"] as? Number)?.toLong() ?: 0L
            out[id] = PlaylistLocalMeta(addedAt = addedAt, lastUsedAt = lastUsedAt)
        }
        return out
    }
}
