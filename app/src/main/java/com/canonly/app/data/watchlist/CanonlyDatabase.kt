package com.canonly.app.data.watchlist

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Local Room database for user watchlist entries and watched episode progress.
 * Uses explicit versioned migrations with exportSchema = true and NO fallbackToDestructiveMigration
 * so user data is never lost across updates.
 */
@Database(
    entities = [ListEntryEntity::class, WatchedEpisodeEntity::class, EpisodeGuideEntity::class],
    version = 4,
    exportSchema = true
)
abstract class CanonlyDatabase : RoomDatabase() {
    abstract fun watchlistDao(): WatchlistDao

    companion object {
        private const val DB_NAME = "canonly_watchlist.db"

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `WatchedEpisode_new` (
                        `anilistId` INTEGER NOT NULL,
                        `episodeNumber` INTEGER NOT NULL,
                        `watchedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`anilistId`, `episodeNumber`),
                        FOREIGN KEY(`anilistId`) REFERENCES `ListEntry`(`anilistId`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO `WatchedEpisode_new` (`anilistId`, `episodeNumber`, `watchedAt`)
                    SELECT `anilistId`, `episodeNumber`, `watchedAt`
                    FROM `WatchedEpisode`
                    WHERE `anilistId` IN (SELECT `anilistId` FROM `ListEntry`)
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `WatchedEpisode`")
                db.execSQL("ALTER TABLE `WatchedEpisode_new` RENAME TO `WatchedEpisode`")
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_WatchedEpisode_anilistId` ON `WatchedEpisode` (`anilistId`)"
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `ListEntry` ADD COLUMN `isDeleted` INTEGER NOT NULL DEFAULT 0"
                )
                db.execSQL(
                    "ALTER TABLE `ListEntry` ADD COLUMN `needsSync` INTEGER NOT NULL DEFAULT 0"
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `EpisodeGuide` (
                        `malId` INTEGER NOT NULL,
                        `anilistId` INTEGER NOT NULL,
                        `episodeNumber` INTEGER NOT NULL,
                        `title` TEXT NOT NULL,
                        `isFiller` INTEGER NOT NULL,
                        `isRecap` INTEGER NOT NULL,
                        `fetchedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`anilistId`, `episodeNumber`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_EpisodeGuide_anilistId` ON `EpisodeGuide` (`anilistId`)"
                )
            }
        }

        fun create(context: Context): CanonlyDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                CanonlyDatabase::class.java,
                DB_NAME
            )
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                .build()
        }
    }
}
