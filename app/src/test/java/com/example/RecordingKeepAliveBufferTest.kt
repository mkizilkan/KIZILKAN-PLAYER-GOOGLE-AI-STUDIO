package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.prefs.AutoRefreshIntervals
import com.example.data.prefs.BufferProfile
import com.example.data.prefs.BufferTuning
import com.example.player.ActiveEngine
import com.example.player.PlaybackCoordinator
import com.example.player.timeshift.LiveTimeshiftManager
import com.example.service.KeepAlive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RecordingKeepAliveBufferTest {

    @After
    fun tearDown() {
        KeepAlive.clearAllForTest()
    }

    @Test
    fun h4_liveRecording_strictlySingleConnection_neverDirectAndRejectsStoppedRelay() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val mgr = LiveTimeshiftManager(ctx)
        val tmpFile = File.createTempFile("kizilkan_tee_test", ".ts")
        try {
            assertFalse("startTee must return false when relay is not running", mgr.startTee(tmpFile))
        } finally {
            tmpFile.delete()
        }

        // Regardless of maxConnections, chooseLiveRecordingPath NEVER returns DIRECT
        val activePath = PlaybackCoordinator.chooseLiveRecordingPath(
            engine = ActiveEngine.MEDIA3,
            hasMpvView = false,
            timeshiftRunning = true
        )
        assertEquals(PlaybackCoordinator.RecordingPath.TEE, activePath)
        assertNotEquals(PlaybackCoordinator.RecordingPath.DIRECT, activePath)

        val inactivePath = PlaybackCoordinator.chooseLiveRecordingPath(
            engine = ActiveEngine.MEDIA3,
            hasMpvView = false,
            timeshiftRunning = false
        )
        assertEquals(PlaybackCoordinator.RecordingPath.TEE_FORCED, inactivePath)
        assertNotEquals(PlaybackCoordinator.RecordingPath.DIRECT, inactivePath)

        val mpvPath = PlaybackCoordinator.chooseLiveRecordingPath(
            engine = ActiveEngine.MPV,
            hasMpvView = true,
            timeshiftRunning = false
        )
        assertEquals(PlaybackCoordinator.RecordingPath.MPV, mpvPath)
    }

    @Test
    fun h5a_keepAlive_tokenRefCountingTracksConcurrentJobs() {
        KeepAlive.clearAllForTest()
        assertEquals(0, KeepAlive.activeCount())

        KeepAlive.acquire(context = null, token = "job_a", label = "Liste Güncelleniyor")
        assertEquals(1, KeepAlive.activeCount())
        assertEquals(listOf("Liste Güncelleniyor"), KeepAlive.labels.value)

        KeepAlive.acquire(context = null, token = "job_b", label = "İndirme Devam Ediyor")
        assertEquals(2, KeepAlive.activeCount())

        KeepAlive.update("job_a", "EPG Güncelleniyor")
        assertTrue(KeepAlive.labels.value.contains("EPG Güncelleniyor"))

        KeepAlive.release("job_a")
        assertEquals(1, KeepAlive.activeCount())
        assertEquals(listOf("İndirme Devam Ediyor"), KeepAlive.labels.value)

        KeepAlive.release("job_b")
        assertEquals(0, KeepAlive.activeCount())
        assertTrue(KeepAlive.labels.value.isEmpty())
    }

    @Test
    fun b4_bufferTuning_all8PresetsSatisfyMedia3LoadControlInvariants() {
        assertEquals(8, BufferTuning.FINE_PRESETS_SEC.size)
        for (sec in BufferTuning.FINE_PRESETS_SEC) {
            val cfg = BufferTuning.resolve(BufferProfile.FAST, sec)
            assertTrue("minBufferMs (${cfg.minBufferMs}) >= playbackMs (${cfg.playbackMs}) for $sec", cfg.minBufferMs >= cfg.playbackMs)
            assertTrue("minBufferMs (${cfg.minBufferMs}) >= rebufferMs (${cfg.rebufferMs}) for $sec", cfg.minBufferMs >= cfg.rebufferMs)
            assertTrue("maxBufferMs (${cfg.maxBufferMs}) >= minBufferMs (${cfg.minBufferMs}) for $sec", cfg.maxBufferMs >= cfg.minBufferMs)
            assertTrue("mpvReadaheadSec must be positive for $sec", cfg.mpvReadaheadSec > 0.0)
        }
        // Negative fineDelaySec falls back cleanly to profile defaults
        val fallback = BufferTuning.resolve(BufferProfile.STABLE, -1.0)
        assertEquals(BufferProfile.STABLE.minBufferMs, fallback.minBufferMs)
    }

    @Test
    fun b4_autoRefreshIntervals_respectGlobalAndPerPlaylistOverrides() {
        val overrides = mapOf(
            "pl_off" to AutoRefreshIntervals.MODE_OFF,
            "pl_fast" to 5,
            "pl_month" to 43200
        )

        // Global enabled (24h = 1440 min)
        assertEquals(1440 * 60_000L, AutoRefreshIntervals.effectiveIntervalMs("pl_default", true, 1440, overrides))
        assertNull(AutoRefreshIntervals.effectiveIntervalMs("pl_off", true, 1440, overrides))
        assertEquals(5 * 60_000L, AutoRefreshIntervals.effectiveIntervalMs("pl_fast", true, 1440, overrides))
        assertEquals(43200 * 60_000L, AutoRefreshIntervals.effectiveIntervalMs("pl_month", true, 1440, overrides))

        // Global disabled: default is null, explicit positive per-playlist override still works
        assertNull(AutoRefreshIntervals.effectiveIntervalMs("pl_default", false, 1440, overrides))
        assertEquals(5 * 60_000L, AutoRefreshIntervals.effectiveIntervalMs("pl_fast", false, 1440, overrides))
    }
}
