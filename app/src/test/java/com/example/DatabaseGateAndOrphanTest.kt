package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.AppDatabase
import com.example.data.db.DatabaseGate
import com.example.data.db.DatabaseGateState
import com.example.data.db.MediaItemEntity
import com.example.data.db.PlaylistEntity
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DatabaseGateAndOrphanTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        AppDatabase.closeAndClearInstance()
        val mainDb = context.getDatabasePath(AppDatabase.DB_NAME)
        listOf("", "-wal", "-shm", "-journal").forEach { suffix ->
            val f = File(mainDb.absolutePath + suffix)
            if (f.exists()) f.delete()
        }
    }

    @After
    fun tearDown() {
        AppDatabase.closeAndClearInstance()
    }

    @Test
    fun h3_freshDatabase_opensReady() = runBlocking {
        val state = DatabaseGate.verify(context)
        assertTrue("Fresh database must open cleanly", state is DatabaseGateState.Ready)
    }

    @Test
    fun h3_incompatibleOlderSchema_failsWithoutWipingUserData_andBackupResetRecoversCleanly() = runBlocking {
        // Create an incompatible SQLite DB at version 1 with user data inside
        val dbFile = context.getDatabasePath(AppDatabase.DB_NAME)
        dbFile.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { sqlite ->
            sqlite.execSQL("CREATE TABLE legacy_user_data (id INTEGER PRIMARY KEY, note TEXT)")
            sqlite.execSQL("INSERT INTO legacy_user_data (note) VALUES ('keep-me-safe')")
            sqlite.version = 1
        }
        val originalLength = dbFile.length()
        assertTrue(originalLength > 0L)

        // Pre-flight verification MUST fail and MUST NOT delete or truncate the existing DB file
        val failState = DatabaseGate.verify(context)
        assertTrue("Incompatible older DB must return Failed state", failState is DatabaseGateState.Failed)
        assertTrue("User DB file must remain intact on failure", dbFile.exists() && dbFile.length() == originalLength)

        // Backup-and-reset must copy and verify the backup first, then recover into a clean Ready DB
        val backupRes = DatabaseGate.backupAndReset(context)
        assertTrue("backupAndReset must succeed: ${backupRes.exceptionOrNull()}", backupRes.isSuccess)
        val backupDir = backupRes.getOrThrow()
        val copiedDb = File(backupDir, AppDatabase.DB_NAME)
        assertTrue("Backup DB file must exist", copiedDb.exists())
        assertEquals("Backup DB size must match original", originalLength, copiedDb.length())

        val recovered = DatabaseGate.verify(context)
        assertTrue("Database must open Ready after backupAndReset", recovered is DatabaseGateState.Ready)
    }

    @Test
    fun orphanedCatalogItems_countedAndDeletedWithoutTouchingValidPlaylists() = runBlocking {
        assertTrue(DatabaseGate.verify(context) is DatabaseGateState.Ready)
        val db = AppDatabase.getInstance(context)
        val validPl = PlaylistEntity(
            id = "pl_valid_1",
            name = "Valid Playlist",
            source = "xtream",
            url = "http://valid.example.com:8080"
        )
        db.playlistDao().upsert(validPl)

        db.mediaItemDao().insertBatch(
            listOf(
                MediaItemEntity(playlistId = "pl_valid_1", kind = "live", itemId = "1", name = "TRT 1", normalizedName = "trt 1", categoryName = "Ulusal", streamUrl = "http://valid/1.ts"),
                MediaItemEntity(playlistId = "pl_valid_1", kind = "live", itemId = "2", name = "TRT Haber", normalizedName = "trt haber", categoryName = "Haber", streamUrl = "http://valid/2.ts"),
                MediaItemEntity(playlistId = "pl_deleted_ghost", kind = "live", itemId = "9", name = "Ghost 1", normalizedName = "ghost 1", categoryName = "Genel", streamUrl = "http://ghost/9.ts"),
                MediaItemEntity(playlistId = "pl_deleted_ghost", kind = "vod", itemId = "10", name = "Ghost 2", normalizedName = "ghost 2", categoryName = "Film", streamUrl = "http://ghost/10.mp4"),
                MediaItemEntity(playlistId = "pl_deleted_ghost2", kind = "series", itemId = "11", name = "Ghost 3", normalizedName = "ghost 3", categoryName = "Dizi", streamUrl = "http://ghost/11")
            )
        )

        assertEquals(3, db.mediaItemDao().countOrphanedItems())
        val deleted = db.mediaItemDao().deleteOrphanedItems()
        assertEquals(3, deleted)
        assertEquals(0, db.mediaItemDao().countOrphanedItems())
        val validLiveCount = db.mediaItemDao().getKindCounts("pl_valid_1").firstOrNull { it.kind == "live" }?.count ?: 0
        assertEquals(2, validLiveCount)
    }
}
