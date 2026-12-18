package com.canonly.app.data.watchlist

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface WatchlistDao {
    @Query("SELECT * FROM ListEntry WHERE isDeleted = 0 ORDER BY updatedAt DESC")
    fun observeAllEntries(): Flow<List<ListEntryEntity>>

    @Query("SELECT * FROM ListEntry WHERE anilistId = :anilistId AND isDeleted = 0 LIMIT 1")
    fun observeEntry(anilistId: Int): Flow<ListEntryEntity?>

    @Query("SELECT * FROM WatchedEpisode ORDER BY episodeNumber ASC")
    fun observeAllWatchedEpisodes(): Flow<List<WatchedEpisodeEntity>>

    @Query("SELECT * FROM WatchedEpisode WHERE anilistId = :anilistId ORDER BY episodeNumber ASC")
    fun observeWatchedEpisodes(anilistId: Int): Flow<List<WatchedEpisodeEntity>>

    @Query("SELECT * FROM EpisodeGuide ORDER BY anilistId ASC, episodeNumber ASC")
    fun observeAllEpisodeGuides(): Flow<List<EpisodeGuideEntity>>

    @Query("SELECT * FROM EpisodeGuide WHERE anilistId = :anilistId ORDER BY episodeNumber ASC")
    fun observeEpisodeGuides(anilistId: Int): Flow<List<EpisodeGuideEntity>>

    @Query("SELECT COUNT(*) FROM ListEntry WHERE needsSync = 1")
    fun observePendingSyncCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM ListEntry WHERE needsSync = 1")
    suspend fun getPendingSyncCount(): Int

    @Query("SELECT * FROM ListEntry WHERE needsSync = 1")
    suspend fun getPendingSyncEntries(): List<ListEntryEntity>

    @Query("SELECT * FROM ListEntry")
    suspend fun getAllEntriesIncludingDeleted(): List<ListEntryEntity>

    @Query("SELECT * FROM ListEntry WHERE anilistId = :anilistId LIMIT 1")
    suspend fun getEntry(anilistId: Int): ListEntryEntity?

    @Query("SELECT * FROM WatchedEpisode WHERE anilistId = :anilistId ORDER BY episodeNumber ASC")
    suspend fun getWatchedEpisodes(anilistId: Int): List<WatchedEpisodeEntity>

    @Query("SELECT * FROM EpisodeGuide WHERE anilistId = :anilistId ORDER BY episodeNumber ASC")
    suspend fun getEpisodeGuides(anilistId: Int): List<EpisodeGuideEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertEntry(entry: ListEntryEntity)

    @Update
    suspend fun updateEntry(entry: ListEntryEntity)

    @Transaction
    suspend fun upsertEntry(entry: ListEntryEntity) {
        if (getEntry(entry.anilistId) == null) {
            insertEntry(entry)
        } else {
            updateEntry(entry)
        }
    }

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertWatchedEpisodes(episodes: List<WatchedEpisodeEntity>)

    @Query("DELETE FROM WatchedEpisode WHERE anilistId = :anilistId AND episodeNumber >= :fromEpisode")
    suspend fun deleteWatchedEpisodesFrom(anilistId: Int, fromEpisode: Int)

    @Query("DELETE FROM WatchedEpisode WHERE anilistId = :anilistId")
    suspend fun deleteAllWatchedEpisodes(anilistId: Int)

    @Query("DELETE FROM ListEntry WHERE anilistId = :anilistId")
    suspend fun deleteEntry(anilistId: Int)

    @Query("UPDATE ListEntry SET needsSync = 1 WHERE anilistId = :anilistId")
    suspend fun markNeedsSync(anilistId: Int)

    @Query("UPDATE ListEntry SET needsSync = 0 WHERE anilistId = :anilistId AND updatedAt = :syncedUpdatedAt")
    suspend fun clearNeedsSyncIfUnchanged(anilistId: Int, syncedUpdatedAt: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEpisodeGuides(episodes: List<EpisodeGuideEntity>)

    @Query("DELETE FROM EpisodeGuide WHERE anilistId = :anilistId")
    suspend fun deleteEpisodeGuides(anilistId: Int)

    @Query("DELETE FROM EpisodeGuide")
    suspend fun deleteAllEpisodeGuidesGlobal()

    @Transaction
    suspend fun saveEpisodeGuidesIfWatchlisted(
        anilistId: Int,
        episodes: List<EpisodeGuideEntity>
    ): Boolean {
        val activeEntry = getEntry(anilistId)?.takeIf { !it.isDeleted } ?: return false
        deleteEpisodeGuides(activeEntry.anilistId)
        if (episodes.isNotEmpty()) {
            insertEpisodeGuides(episodes)
        }
        return true
    }

    @Query("DELETE FROM WatchedEpisode")
    suspend fun deleteAllWatchedEpisodesGlobal()

    @Query("DELETE FROM ListEntry")
    suspend fun deleteAllEntriesGlobal()

    @Transaction
    suspend fun clearAllLocalData() {
        deleteAllEpisodeGuidesGlobal()
        deleteAllWatchedEpisodesGlobal()
        deleteAllEntriesGlobal()
    }

    @Transaction
    suspend fun softDeleteEntryAndEpisodes(anilistId: Int, updatedAt: Long) {
        val existing = getEntry(anilistId) ?: return
        updateEntry(
            existing.copy(
                currentEpisode = 0,
                rating = null,
                startedAt = null,
                completedAt = null,
                updatedAt = updatedAt,
                isDeleted = true,
                needsSync = true
            )
        )
        deleteAllWatchedEpisodes(anilistId)
        deleteEpisodeGuides(anilistId)
    }

    @Transaction
    suspend fun saveEntryAndSyncEpisodes(
        entry: ListEntryEntity,
        episodesToInsert: List<WatchedEpisodeEntity>,
        deleteFromEpisode: Int?
    ) {
        upsertEntry(entry)
        if (deleteFromEpisode != null) {
            deleteWatchedEpisodesFrom(entry.anilistId, deleteFromEpisode)
        }
        if (episodesToInsert.isNotEmpty()) {
            insertWatchedEpisodes(episodesToInsert)
        }
    }

    @Transaction
    suspend fun replaceEntryAndWatchedEpisodes(
        anilistId: Int,
        entry: ListEntryEntity?,
        watchedEpisodes: List<WatchedEpisodeEntity>
    ) {
        if (entry == null) {
            deleteEpisodeGuides(anilistId)
            deleteEntry(anilistId)
        } else {
            upsertEntry(entry)
            deleteAllWatchedEpisodes(anilistId)
            if (entry.isDeleted) {
                deleteEpisodeGuides(anilistId)
            } else if (watchedEpisodes.isNotEmpty()) {
                insertWatchedEpisodes(watchedEpisodes)
            }
        }
    }
}
