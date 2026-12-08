package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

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
    version = 3,
    exportSchema = false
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
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "kizilkan_player_native.db"
                )
                    .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
