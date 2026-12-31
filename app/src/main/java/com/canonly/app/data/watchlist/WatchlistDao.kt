package com.canonly.app.data.watchlist

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf

/**
 * A long list has hundreds of shows but tens of thousands of episodes. So a query may read every show, but it
 * must never read every episode: ask for the shows that the screen needs, or let the database count.
 */
@Dao
interface WatchlistDao {
    @Query("SELECT * FROM ListEntry WHERE isDeleted = 0 ORDER BY updatedAt DESC")
    fun observeAllEntries(): Flow<List<ListEntryEntity>>

    @Query("SELECT * FROM ListEntry WHERE isDeleted = 0 ORDER BY updatedAt DESC")
    suspend fun getActiveEntries(): List<ListEntryEntity>

    @Query("SELECT * FROM ListEntry WHERE anilistId = :anilistId AND isDeleted = 0 LIMIT 1")
    fun observeEntry(anilistId: Int): Flow<ListEntryEntity?>

    /** At most [MAX_IDS_PER_QUERY] shows. */
    @Query("SELECT * FROM WatchedEpisode WHERE anilistId IN (:anilistIds) ORDER BY anilistId, episodeNumber")
    fun observeWatchedEpisodesOf(anilistIds: List<Int>): Flow<List<WatchedEpisodeEntity>>

    @Query("SELECT * FROM WatchedEpisode WHERE anilistId = :anilistId ORDER BY episodeNumber ASC")
    fun observeWatchedEpisodes(anilistId: Int): Flow<List<WatchedEpisodeEntity>>

    /** At most [MAX_IDS_PER_QUERY] shows. */
    @Query("SELECT * FROM EpisodeGuide WHERE anilistId IN (:anilistIds) ORDER BY anilistId, episodeNumber")
    fun observeEpisodeGuidesOf(anilistIds: List<Int>): Flow<List<EpisodeGuideEntity>>

    /** Filler counts as skipped when the user is past it and did not tick it. */
    @Query(
        """
        SELECT
            (SELECT COUNT(*) FROM WatchedEpisode AS w
                INNER JOIN ListEntry AS e ON e.anilistId = w.anilistId
                WHERE e.isDeleted = 0) AS totalEpisodesWatched,
            (SELECT COUNT(*) FROM EpisodeGuide AS g
                INNER JOIN ListEntry AS e ON e.anilistId = g.anilistId
                WHERE e.isDeleted = 0
                    AND (g.isFiller = 1 OR g.isRecap = 1)
                    AND g.episodeNumber <= e.currentEpisode
                    AND NOT EXISTS (
                        SELECT 1 FROM WatchedEpisode AS w
                        WHERE w.anilistId = g.anilistId AND w.episodeNumber = g.episodeNumber
                    )) AS totalFillerSkipped
        """
    )
    fun observeStats(): Flow<WatchlistStats>

    @Query("SELECT * FROM EpisodeGuide WHERE anilistId = :anilistId ORDER BY episodeNumber ASC")
    fun observeEpisodeGuides(anilistId: Int): Flow<List<EpisodeGuideEntity>>

    @Query("SELECT COUNT(*) FROM ListEntry WHERE needsSync = 1")
    fun observePendingSyncCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM ListEntry WHERE needsSync = 1")
    suspend fun getPendingSyncCount(): Int

    @Query("SELECT * FROM ListEntry WHERE needsSync = 1")
    suspend fun getPendingSyncEntries(): List<ListEntryEntity>

    @Query(
        """
        SELECT w.* FROM WatchedEpisode AS w
        INNER JOIN ListEntry AS e ON e.anilistId = w.anilistId
        WHERE e.needsSync = 1 AND e.isDeleted = 0
        ORDER BY w.anilistId, w.episodeNumber
        """
    )
    suspend fun getPendingSyncWatchedEpisodes(): List<WatchedEpisodeEntity>

    /** Everything that waits for the backup, read at one moment. */
    @Transaction
    suspend fun getPendingSyncShows(): List<ListEntryWithEpisodes> {
        val episodes = getPendingSyncWatchedEpisodes().groupBy { it.anilistId }
        return getPendingSyncEntries().map { ListEntryWithEpisodes(it, episodes[it.anilistId].orEmpty()) }
    }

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

    @Transaction
    suspend fun markAllNeedSync(anilistIds: Collection<Int>) {
        anilistIds.forEach { markNeedsSync(it) }
    }

    @Transaction
    suspend fun clearNeedsSyncIfUnchanged(uploaded: Collection<ListEntryEntity>) {
        uploaded.forEach { clearNeedsSyncIfUnchanged(it.anilistId, syncedUpdatedAt = it.updatedAt) }
    }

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

    /** Saves shows from the backup in one go. A show that changed on this phone in the meantime stays as it is. */
    @Transaction
    suspend fun replaceOlderShows(shows: List<ListEntryWithEpisodes>) {
        shows.forEach { show ->
            val local = getEntry(show.entry.anilistId)
            if (local == null || local.updatedAt < show.entry.updatedAt) {
                replaceEntryAndWatchedEpisodes(show.entry.anilistId, show.entry, show.watchedEpisodes)
            }
        }
    }

    /** Adds shows in one go and leaves out those that are already in the list. Returns how many it added. */
    @Transaction
    suspend fun addMissingShows(shows: List<ListEntryWithEpisodes>): Int = shows.count { show ->
        val isMissing = getEntry(show.entry.anilistId)?.isDeleted != false
        if (isMissing) replaceEntryAndWatchedEpisodes(show.entry.anilistId, show.entry, show.watchedEpisodes)
        isMissing
    }
}

/** Android phones before version 11 take at most 999 values in one query. */
const val MAX_IDS_PER_QUERY = 900

/** Runs [query] for any number of shows. */
internal fun <T> observeInParts(anilistIds: Collection<Int>, query: (List<Int>) -> Flow<List<T>>): Flow<List<T>> {
    val parts = anilistIds.distinct().chunked(MAX_IDS_PER_QUERY).map(query)
    return when (parts.size) {
        0 -> flowOf(emptyList())
        1 -> parts.single()
        else -> combine(parts) { rows -> rows.flatMap { it } }
    }
}
