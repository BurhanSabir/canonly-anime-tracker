package com.example.data.watchlist

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface WatchlistDao {
    @Query("SELECT * FROM ListEntry ORDER BY updatedAt DESC")
    fun observeAllEntries(): Flow<List<ListEntryEntity>>

    @Query("SELECT * FROM ListEntry WHERE anilistId = :anilistId LIMIT 1")
    fun observeEntry(anilistId: Int): Flow<ListEntryEntity?>

    @Query("SELECT * FROM WatchedEpisode ORDER BY episodeNumber ASC")
    fun observeAllWatchedEpisodes(): Flow<List<WatchedEpisodeEntity>>

    @Query("SELECT * FROM WatchedEpisode WHERE anilistId = :anilistId ORDER BY episodeNumber ASC")
    fun observeWatchedEpisodes(anilistId: Int): Flow<List<WatchedEpisodeEntity>>

    @Query("SELECT * FROM ListEntry WHERE anilistId = :anilistId LIMIT 1")
    suspend fun getEntry(anilistId: Int): ListEntryEntity?

    @Query("SELECT * FROM WatchedEpisode WHERE anilistId = :anilistId ORDER BY episodeNumber ASC")
    suspend fun getWatchedEpisodes(anilistId: Int): List<WatchedEpisodeEntity>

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

    @Transaction
    suspend fun removeEntryAndEpisodes(anilistId: Int) {
        deleteEntry(anilistId)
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
            deleteEntry(anilistId)
        } else {
            upsertEntry(entry)
            deleteAllWatchedEpisodes(anilistId)
            if (watchedEpisodes.isNotEmpty()) {
                insertWatchedEpisodes(watchedEpisodes)
            }
        }
    }
}
