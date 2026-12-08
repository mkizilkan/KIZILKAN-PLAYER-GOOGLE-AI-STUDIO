package com.example

import com.example.player.ActiveEngine
import com.example.player.PlaybackCoordinator
import com.example.player.TimeshiftTeeWriter
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * Verifies H4 single-connection live recording:
 * - Recording path selection across MPV, Timeshift Tee, Forced Tee (1-connection Media3), and Direct (>=2 connections)
 * - TimeshiftTeeWriter concatenates queued TS segments byte-for-byte on graceful finish()
 */
class SingleConnectionRecordingTest {

    @Test
    fun chooseRecordingPath_enforcesSingleConnectionRule() {
        assertEquals(
            PlaybackCoordinator.RecordingPath.MPV,
            PlaybackCoordinator.chooseRecordingPath(
                engine = ActiveEngine.MPV,
                hasMpvView = true,
                timeshiftRunning = false,
                maxConnections = 1
            )
        )
        assertEquals(
            PlaybackCoordinator.RecordingPath.TEE,
            PlaybackCoordinator.chooseRecordingPath(
                engine = ActiveEngine.MEDIA3,
                hasMpvView = false,
                timeshiftRunning = true,
                maxConnections = 1
            )
        )
        // Media3 + 1-connection + timeshift OFF => must force Timeshift Tee (NOT direct 2nd socket)
        assertEquals(
            PlaybackCoordinator.RecordingPath.TEE_FORCED,
            PlaybackCoordinator.chooseRecordingPath(
                engine = ActiveEngine.MEDIA3,
                hasMpvView = false,
                timeshiftRunning = false,
                maxConnections = 1
            )
        )
        assertEquals(
            PlaybackCoordinator.RecordingPath.TEE_FORCED,
            PlaybackCoordinator.chooseRecordingPath(
                engine = ActiveEngine.MEDIA3,
                hasMpvView = false,
                timeshiftRunning = false,
                maxConnections = 0 // unknown defaults to safe single-connection
            )
        )
        // Media3 + >= 2 connections + timeshift OFF => Direct allowed
        assertEquals(
            PlaybackCoordinator.RecordingPath.DIRECT,
            PlaybackCoordinator.chooseRecordingPath(
                engine = ActiveEngine.MEDIA3,
                hasMpvView = false,
                timeshiftRunning = false,
                maxConnections = 2
            )
        )
    }

    @Test
    fun timeshiftTeeWriter_concatenatesSegmentsByteForByteOnGracefulFinish() = runBlocking {
        val tempDir = Files.createTempDirectory("kizilkan_tee_test").toFile()
        try {
            val s1 = File(tempDir, "seg_0001.ts").apply { writeBytes(byteArrayOf(0x47, 0x01, 0x02, 0x03)) }
            val s2 = File(tempDir, "seg_0002.ts").apply { writeBytes(byteArrayOf(0x47, 0x04, 0x05, 0x06, 0x07)) }
            val s3 = File(tempDir, "seg_0003.ts").apply { writeBytes(byteArrayOf(0x47, 0x08, 0x09)) }
            val out = File(tempDir, "recording.ts")

            var lastBytes = 0L
            var err: Throwable? = null
            val writer = TimeshiftTeeWriter(
                outputFile = out,
                scope = this,
                onBytesWritten = { lastBytes = it },
                onError = { err = it }
            )
            writer.offer(s1)
            writer.offer(s2)
            writer.offer(s3)
            writer.finish()
            writer.job.join()

            assertNull(err)
            val expected = s1.readBytes() + s2.readBytes() + s3.readBytes()
            assertEquals(expected.size.toLong(), lastBytes)
            assertArrayEquals(expected, out.readBytes())
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
