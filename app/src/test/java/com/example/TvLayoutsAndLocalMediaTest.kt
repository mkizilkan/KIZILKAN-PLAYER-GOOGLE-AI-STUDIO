package com.example

import android.net.Uri
import com.example.data.media.LocalAudioQueueState
import com.example.data.media.LocalMediaFolder
import com.example.data.media.LocalMediaScanner
import com.example.data.prefs.PosterGridDensity
import com.example.data.prefs.TvLayoutMode
import com.example.player.cast.CastBridgeServer
import com.example.ui.common.GridDensityCalculator
import com.example.ui.viewmodel.LocalMediaEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TvLayoutsAndLocalMediaTest {

    @Test
    fun tvLayoutMode_hasAllSixDistinctModesAndRoundTrips() {
        assertEquals(6, TvLayoutMode.entries.size)
        TvLayoutMode.entries.forEach { mode ->
            assertEquals(mode, TvLayoutMode.fromKey(mode.key))
            assertTrue(mode.label.isNotBlank())
            assertTrue(mode.subtitle.isNotBlank())
        }
        assertEquals(TvLayoutMode.VU_DASHBOARD, TvLayoutMode.fromKey("vu_dashboard"))
        assertEquals(TvLayoutMode.CINEMATIC, TvLayoutMode.fromKey("cinematic"))
        assertEquals(TvLayoutMode.EPG_GUIDE, TvLayoutMode.fromKey("epg_guide"))
        assertEquals(TvLayoutMode.MINIMAL_PANEL, TvLayoutMode.fromKey("minimal_panel"))
        assertEquals(TvLayoutMode.COLUMNS, TvLayoutMode.fromKey("unknown"))
    }

    @Test
    fun posterGridDensity_cyclesAndAdaptsAcrossPortraitLandscapeAndTv() {
        assertEquals(PosterGridDensity.D8, PosterGridDensity.D4.next())
        assertEquals(PosterGridDensity.D12, PosterGridDensity.D8.next())
        assertEquals(PosterGridDensity.D16, PosterGridDensity.D12.next())
        assertEquals(PosterGridDensity.D4, PosterGridDensity.D16.next())

        // Portrait phone (390x800)
        val p4 = GridDensityCalculator.calculate(390f, 800f, PosterGridDensity.D4, isTvMode = false)
        val p8 = GridDensityCalculator.calculate(390f, 800f, PosterGridDensity.D8, isTvMode = false)
        val p12 = GridDensityCalculator.calculate(390f, 800f, PosterGridDensity.D12, isTvMode = false)
        val p16 = GridDensityCalculator.calculate(390f, 800f, PosterGridDensity.D16, isTvMode = false)
        assertEquals(2, p4.columns)
        assertEquals(3, p8.columns)
        assertEquals(4, p12.columns)
        assertTrue(p16.columns >= 4 && p16.isUltraCompact)

        // Landscape phone (800x390)
        val l4 = GridDensityCalculator.calculate(800f, 390f, PosterGridDensity.D4, isTvMode = false)
        val l16 = GridDensityCalculator.calculate(800f, 390f, PosterGridDensity.D16, isTvMode = false)
        assertTrue(l16.columns > l4.columns)

        // TV Box (960x540)
        val tv4 = GridDensityCalculator.calculate(960f, 540f, PosterGridDensity.D4, isTvMode = true)
        val tv8 = GridDensityCalculator.calculate(960f, 540f, PosterGridDensity.D8, isTvMode = true)
        val tv12 = GridDensityCalculator.calculate(960f, 540f, PosterGridDensity.D12, isTvMode = true)
        val tv16 = GridDensityCalculator.calculate(960f, 540f, PosterGridDensity.D16, isTvMode = true)
        assertEquals(4, tv4.columns)
        assertEquals(5, tv8.columns)
        assertEquals(6, tv12.columns)
        assertEquals(8, tv16.columns)
    }

    @Test
    fun formatCompactCount_preventsMultiLineBadgeWrap() {
        assertEquals("950", GridDensityCalculator.formatCompactCount(950))
        assertEquals("6.1K", GridDensityCalculator.formatCompactCount(6132))
        assertEquals("43.1K", GridDensityCalculator.formatCompactCount(43095))
        assertEquals("4K", GridDensityCalculator.formatCompactCount(4000))
        assertEquals("125K", GridDensityCalculator.formatCompactCount(125400))
    }

    @Test
    fun castBridgeServer_resolvesAccurateExtensionsForLocalVideoAudioAndPhoto() {
        assertEquals(".jpg", CastBridgeServer.extensionForMime("image/jpeg"))
        assertEquals(".png", CastBridgeServer.extensionForMime("image/png"))
        assertEquals(".webp", CastBridgeServer.extensionForMime("image/webp"))
        assertEquals(".mp3", CastBridgeServer.extensionForMime("audio/mpeg"))
        assertEquals(".flac", CastBridgeServer.extensionForMime("audio/flac"))
        assertEquals(".m4a", CastBridgeServer.extensionForMime("audio/mp4"))
        assertEquals(".mkv", CastBridgeServer.extensionForMime("video/x-matroska"))
        assertEquals(".mp4", CastBridgeServer.extensionForMime("video/mp4"))
    }

    @Test
    fun localMediaScanner_classifiesAndSerializesFoldersAndAudioQueue() {
        assertEquals("video/x-matroska", LocalMediaScanner.classifyMimeType(null, "movie.mkv"))
        assertEquals("audio/mpeg", LocalMediaScanner.classifyMimeType(null, "song.mp3"))
        assertEquals("image/png", LocalMediaScanner.classifyMimeType(null, "poster.png"))
        assertEquals("1.5 MB", LocalMediaScanner.formatFileSize(1_572_864L))

        val folder = LocalMediaFolder(
            treeUri = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3AMovies"),
            displayName = "Filmlerim",
            itemCount = 12,
            lastScannedAtMs = 1700000000000L
        )
        val encoded = LocalMediaScanner.encodeFolders(listOf(folder))
        val decoded = LocalMediaScanner.decodeFolders(encoded)
        assertEquals(1, decoded.size)
        assertEquals("Filmlerim", decoded[0].displayName)
        assertEquals(12, decoded[0].itemCount)

        val tracks = (1..3).map { i ->
            LocalMediaEntry(Uri.parse("content://local/track_$i.mp3"), "Track $i", "audio/mpeg")
        }
        val queue = LocalAudioQueueState(tracks = tracks, currentIndex = 2, shuffle = false, repeatAll = true)
        assertEquals(0, queue.nextIndex())
        assertEquals(1, queue.previousIndex())

        val noRepeat = queue.copy(repeatAll = false)
        assertEquals(-1, noRepeat.nextIndex())
        assertFalse(noRepeat.shuffle)

        val shuffled = queue.copy(shuffle = true)
        assertNotEquals(2, shuffled.nextIndex(randomSeed = 7))
    }
}
