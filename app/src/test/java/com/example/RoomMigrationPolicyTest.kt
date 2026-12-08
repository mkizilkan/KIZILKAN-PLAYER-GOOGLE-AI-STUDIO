package com.example

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.AppDatabase
import com.example.data.db.PlaylistEntity
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Verifies H3 non-destructive Room policy:
 * - exportSchema = true
 * - NO fallbackToDestructiveMigration() anywhere in AppDatabase.kt
 * - MIGRATION_3_4 preserves existing profiles rows and adds recoveryCodeHash
 * - PlaylistDao.updateSortOrder and maxSortOrder work without schema changes
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RoomMigrationPolicyTest {

    @Test
    fun appDatabaseSource_forbidsDestructiveMigration_andExportsSchema() {
        val candidates = listOf(
            File("src/main/java/com/example/data/db/AppDatabase.kt"),
            File("app/src/main/java/com/example/data/db/AppDatabase.kt")
        )
        val sourceFile = candidates.firstOrNull { it.exists() }
        assertTrue("AppDatabase.kt source file must exist", sourceFile != null)
        val text = sourceFile!!.readText()
        assertTrue("exportSchema = true must be enabled", text.contains("exportSchema = true"))
        assertFalse(
            "fallbackToDestructiveMigration must NEVER be called in AppDatabase.kt",
            text.contains("fallbackToDestructiveMigration(")
        )
    }

    @Test
    fun migration3To4_preservesProfileRowsAndAddsRecoveryCodeHash() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "test_migration_3_4_${System.nanoTime()}.db"
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbName)
            .callback(object : SupportSQLiteOpenHelper.Callback(3) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS profiles (
                            id TEXT NOT NULL PRIMARY KEY,
                            name TEXT NOT NULL,
                            avatarColor TEXT NOT NULL,
                            isChild INTEGER NOT NULL,
                            pinHash TEXT NOT NULL,
                            createdAt INTEGER NOT NULL
                        )
                        """.trimIndent()
                    )
                    db.execSQL(
                        "INSERT INTO profiles (id, name, avatarColor, isChild, pinHash, createdAt) " +
                            "VALUES ('p1', 'Mustafa', '#E50914', 0, 'hash123', 1700000000000)"
                    )
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()

        val helper = FrameworkSQLiteOpenHelperFactory().create(config)
        val sqlDb = helper.writableDatabase
        try {
            AppDatabase.MIGRATION_3_4.migrate(sqlDb)
            sqlDb.query("SELECT id, name, pinHash, recoveryCodeHash FROM profiles WHERE id = 'p1'").use { cursor ->
                assertTrue("Migrated profile row must survive", cursor.moveToFirst())
                assertEquals("p1", cursor.getString(0))
                assertEquals("Mustafa", cursor.getString(1))
                assertEquals("hash123", cursor.getString(2))
                assertEquals("", cursor.getString(3))
            }
        } finally {
            helper.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun playlistDao_updateSortOrderAndMaxSortOrder_persistWithoutSchemaChange() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = db.playlistDao()
            assertEquals(-1, dao.maxSortOrder())

            dao.upsert(PlaylistEntity(id = "a", name = "Alpha", source = "xtream", sortOrder = 0))
            dao.upsert(PlaylistEntity(id = "b", name = "Beta", source = "stalker", sortOrder = 1))
            assertEquals(1, dao.maxSortOrder())

            dao.updateSortOrder("a", 5)
            assertEquals(5, dao.maxSortOrder())
            assertEquals(5, dao.getById("a")?.sortOrder)
        } finally {
            db.close()
        }
    }
}
