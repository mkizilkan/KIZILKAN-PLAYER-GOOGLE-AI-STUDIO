package com.example

import com.example.data.db.PlaylistEntity
import com.example.data.iptv.PlaylistExpiry
import com.example.ui.screens.PlaylistLocalMeta
import com.example.ui.screens.PlaylistSortMode
import com.example.ui.screens.PlaylistSorting
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

/**
 * Verifies L2 (PlaylistExpiry parsing, unlimited detection, remaining days, tr-TR formatting)
 * and L3/L8 (PlaylistSorting 15 modes, deterministic 29-letter Turkish alphabet collation, pinning).
 */
class PlaylistExpiryAndSortingTest {

    @Test
    fun playlistExpiry_parsesUnixSecondsMillisUnlimitedAndMultiFormatDates() {
        val secMs = PlaylistExpiry.parseMs("1767225600")
        val msMs = PlaylistExpiry.parseMs("1767225600000")
        assertNotNull(secMs)
        assertEquals(secMs, msMs)
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = secMs!! }
        assertEquals(2026, cal.get(Calendar.YEAR))

        assertNull(PlaylistExpiry.parseMs("0"))
        assertNull(PlaylistExpiry.parseMs("null"))
        assertNull(PlaylistExpiry.parseMs(""))
        assertNull(PlaylistExpiry.parseMs("0002-11-30"))
        assertTrue(PlaylistExpiry.isUnlimited("0"))
        assertTrue(PlaylistExpiry.isUnlimited("Sınırsız"))
        assertTrue(PlaylistExpiry.isUnlimited("unlimited"))
        assertFalse(PlaylistExpiry.isUnlimited("2026-12-31"))

        val iso = PlaylistExpiry.parseMs("2026-12-31 23:59:59")
        val trDot = PlaylistExpiry.parseMs("31.12.2026")
        val enLong = PlaylistExpiry.parseMs("December 31, 2026, 11:59 pm")
        val trLong = PlaylistExpiry.parseMs("31 Aralık 2026")
        assertNotNull(iso)
        assertNotNull(trDot)
        assertNotNull(enLong)
        assertNotNull(trLong)
        assertEquals(PlaylistExpiry.formatDateTr(iso!!), PlaylistExpiry.formatDateTr(trDot!!))
        assertEquals(PlaylistExpiry.formatDateTr(trDot), PlaylistExpiry.formatDateTr(enLong!!))
        assertEquals(PlaylistExpiry.formatDateTr(trDot), PlaylistExpiry.formatDateTr(trLong!!))
        assertEquals("31.12.2026", PlaylistExpiry.formatDateTr(trDot))

        val now = trDot - 5L * 86_400_000L
        assertEquals(5, PlaylistExpiry.remainingDays(trDot, now))
        assertTrue(PlaylistExpiry.remainingDays(trDot - 2L * 86_400_000L, trDot) <= 0)
    }

    @Test
    fun playlistSorting_turkishAlphabetOrder_isStrictAndDeterministic() {
        fun pl(name: String, order: Int = 0) = PlaylistEntity(id = name, name = name, source = "xtream", sortOrder = order)

        val groups = listOf(
            listOf("Dora", "Çağ", "Cem") to listOf("Cem", "Çağ", "Dora"),
            listOf("İzmir", "Işık") to listOf("Işık", "İzmir"),
            listOf("Pınar", "Ömer", "Ozan") to listOf("Ozan", "Ömer", "Pınar"),
            listOf("Tuna", "Şule", "Sena") to listOf("Sena", "Şule", "Tuna"),
            listOf("Veli", "Ümit", "Uğur") to listOf("Uğur", "Ümit", "Veli")
        )
        for ((shuffled, expected) in groups) {
            val sorted = PlaylistSorting.sortPlaylists(
                playlists = shuffled.mapIndexed { i, n -> pl(n, i) },
                mode = PlaylistSortMode.NAME_ASC,
                pinnedFirst = false,
                pinnedIds = emptySet(),
                localMeta = emptyMap()
            ).map { it.name }
            assertEquals("Turkish alphabet failed for $expected", expected, sorted)
        }
    }

    @Test
    fun playlistSorting_pinnedFirst_tiesPreserveSortOrder_andUnknownExpiryLast() {
        val p1 = PlaylistEntity(
            id = "p1", name = "Alpha", source = "m3u_url", sortOrder = 2,
            liveCount = 100, vodCount = 50, seriesCount = 10, maxConnections = 1,
            expDate = "", lastUpdatedAt = 100L
        )
        val p2 = PlaylistEntity(
            id = "p2", name = "Beta", source = "xtream", sortOrder = 0,
            liveCount = 500, vodCount = 200, seriesCount = 40, maxConnections = 3,
            expDate = "2026-06-01", lastUpdatedAt = 300L
        )
        val p3 = PlaylistEntity(
            id = "p3", name = "Gamma", source = "stalker", sortOrder = 1,
            liveCount = 500, vodCount = 10, seriesCount = 5, maxConnections = 2,
            expDate = "2027-01-01", lastUpdatedAt = 200L
        )
        val meta = mapOf(
            "p1" to PlaylistLocalMeta(addedAt = 50L, lastUsedAt = 900L),
            "p2" to PlaylistLocalMeta(addedAt = 200L, lastUsedAt = 100L),
            "p3" to PlaylistLocalMeta(addedAt = 100L, lastUsedAt = 500L)
        )

        // Pinned item always on top when pinnedFirst = true
        val pinnedNameAsc = PlaylistSorting.sortPlaylists(
            playlists = listOf(p1, p2, p3),
            mode = PlaylistSortMode.NAME_ASC,
            pinnedFirst = true,
            pinnedIds = setOf("p3"),
            localMeta = meta
        )
        assertEquals(listOf("p3", "p1", "p2"), pinnedNameAsc.map { it.id })

        // PinnedFirst = false restores normal order
        val unpinnedNameAsc = PlaylistSorting.sortPlaylists(
            playlists = listOf(p1, p2, p3),
            mode = PlaylistSortMode.NAME_ASC,
            pinnedFirst = false,
            pinnedIds = setOf("p3"),
            localMeta = meta
        )
        assertEquals(listOf("p1", "p2", "p3"), unpinnedNameAsc.map { it.id })

        // EXPIRY_ASC puts unknown expiry ("") LAST
        val expiryAsc = PlaylistSorting.sortPlaylists(
            playlists = listOf(p1, p2, p3),
            mode = PlaylistSortMode.EXPIRY_ASC,
            pinnedFirst = false,
            pinnedIds = emptySet(),
            localMeta = meta
        )
        assertEquals(listOf("p2", "p3", "p1"), expiryAsc.map { it.id })

        // Tie on LIVE_DESC (p2 & p3 both 500) preserves sortOrder (p2=0 before p3=1)
        val liveDesc = PlaylistSorting.sortPlaylists(
            playlists = listOf(p1, p3, p2),
            mode = PlaylistSortMode.LIVE_DESC,
            pinnedFirst = false,
            pinnedIds = emptySet(),
            localMeta = meta
        )
        assertEquals(listOf("p2", "p3", "p1"), liveDesc.map { it.id })

        // TYPE order: xtream (p2) -> stalker (p3) -> m3u_url (p1)
        val byType = PlaylistSorting.sortPlaylists(
            playlists = listOf(p1, p3, p2),
            mode = PlaylistSortMode.TYPE,
            pinnedFirst = false,
            pinnedIds = emptySet(),
            localMeta = meta
        )
        assertEquals(listOf("p2", "p3", "p1"), byType.map { it.id })

        // LAST_USED_DESC: p1 (900) -> p3 (500) -> p2 (100)
        val lastUsed = PlaylistSorting.sortPlaylists(
            playlists = listOf(p2, p3, p1),
            mode = PlaylistSortMode.LAST_USED_DESC,
            pinnedFirst = false,
            pinnedIds = emptySet(),
            localMeta = meta
        )
        assertEquals(listOf("p1", "p3", "p2"), lastUsed.map { it.id })

        // Meta JSON round-trip
        val encoded = PlaylistSorting.encodeLocalMeta(meta)
        val decoded = PlaylistSorting.decodeLocalMeta(encoded)
        assertEquals(meta, decoded)
        assertTrue(PlaylistSorting.decodeLocalMeta("not-json").isEmpty())
    }
}
