package com.example.data.watchlist

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/**
 * Local Room database for user watchlist entries and watched episode progress.
 * Version 1 with exportSchema = true and NO fallbackToDestructiveMigration so user data is never lost.
 */
@Database(
    entities = [ListEntryEntity::class, WatchedEpisodeEntity::class],
    version = 1,
    exportSchema = true
)
abstract class CanonlyDatabase : RoomDatabase() {
    abstract fun watchlistDao(): WatchlistDao

    companion object {
        private const val DB_NAME = "canonly_watchlist.db"

        fun create(context: Context): CanonlyDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                CanonlyDatabase::class.java,
                DB_NAME
            ).build()
        }
    }
}
