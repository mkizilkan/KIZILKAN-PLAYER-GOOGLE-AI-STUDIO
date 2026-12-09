package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ProfileEntity::class,
        PlaylistEntity::class,
        MediaItemEntity::class,
        LibraryStateEntity::class,
        EpgProgramEntity::class,
        EngineMemoEntity::class,
        FlightEventEntity::class,
        ChannelOverrideEntity::class,
        DownloadEntity::class,
        ScanSessionEntity::class,
        WatchStatEntity::class,
        ProxyEntity::class,
        CustomGroupEntity::class,
        CustomGroupItemEntity::class
    ],
    version = AppDatabase.CURRENT_VERSION,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun profileDao(): ProfileDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun mediaItemDao(): MediaItemDao
    abstract fun libraryStateDao(): LibraryStateDao
    abstract fun epgDao(): EpgDao
    abstract fun engineMemoDao(): EngineMemoDao
    abstract fun flightEventDao(): FlightEventDao
    abstract fun channelOverrideDao(): ChannelOverrideDao
    abstract fun downloadDao(): DownloadDao
    abstract fun scanSessionDao(): ScanSessionDao
    abstract fun watchStatDao(): WatchStatDao
    abstract fun proxyDao(): ProxyDao
    abstract fun customGroupDao(): CustomGroupDao

    companion object {
        const val CURRENT_VERSION = 4
        const val DB_NAME = "kizilkan_player_native.db"

        /**
         * Şema Politikası (H3):
         * Yeni Entity alanı = version+1 + MIGRATION_x_y + addMigrations(...).
         * Destructive migration fallback kesinlikle YASAKTIR; kullanıcı verileri asla sessizce silinmez.
         */
        @Volatile
        private var INSTANCE: AppDatabase? = null

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE profiles ADD COLUMN recoveryCodeHash TEXT NOT NULL DEFAULT ''")
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    DB_NAME
                )
                    .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                    .addMigrations(MIGRATION_3_4)
                    .build()
                    .also { INSTANCE = it }
            }
        }

        fun closeAndClearInstance() {
            synchronized(this) {
                runCatching { INSTANCE?.close() }
                INSTANCE = null
            }
        }
    }
}
