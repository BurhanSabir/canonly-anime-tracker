package com.example.data.watchlist

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.model.Episode
import com.example.model.WatchStatus

@Entity(tableName = "ListEntry")
data class ListEntryEntity(
    @PrimaryKey
    val anilistId: Int,
    val title: String,
    val coverImageUrl: String?,
    val accentColor: Long,
    val totalEpisodes: Int?,
    val status: String,
    val currentEpisode: Int,
    val rating: Int?,
    val startedAt: Long?,
    val completedAt: Long?,
    val updatedAt: Long
) {
    val watchStatus: WatchStatus
        get() = WatchStatus.fromStored(status)
}

@Entity(
    tableName = "WatchedEpisode",
    primaryKeys = ["anilistId", "episodeNumber"],
    foreignKeys = [
        ForeignKey(
            entity = ListEntryEntity::class,
            parentColumns = ["anilistId"],
            childColumns = ["anilistId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["anilistId"])]
)
data class WatchedEpisodeEntity(
    val anilistId: Int,
    val episodeNumber: Int,
    val watchedAt: Long
)

data class WatchlistTarget(
    val anilistId: Int,
    val title: String,
    val coverImageUrl: String?,
    val accentColor: Long,
    val totalEpisodes: Int?,
    val maxAiredEpisode: Int? = null,
    val guideEpisodes: List<Episode> = emptyList(),
    val durationMinutes: Int = 23
) {
    val effectiveMaxEpisode: Int?
        get() = totalEpisodes ?: maxAiredEpisode
}

data class WatchlistUndoSnapshot(
    val anilistId: Int,
    val title: String,
    val previousEntry: ListEntryEntity?,
    val previousWatchedEpisodes: List<WatchedEpisodeEntity>
)

sealed interface AdvanceResult {
    data class Success(
        val markedEpisode: Int,
        val skippedCount: Int,
        val isLastEpisode: Boolean,
        val undoSnapshot: WatchlistUndoSnapshot
    ) : AdvanceResult

    data class ReachedCap(
        val capEpisode: Int,
        val isAiringCap: Boolean
    ) : AdvanceResult
}

data class MarkRangeResult(
    val markedUpTo: Int,
    val skippedCount: Int,
    val isLastEpisode: Boolean,
    val undoSnapshot: WatchlistUndoSnapshot
)

data class UnmarkResult(
    val unmarkedFromEpisode: Int,
    val newCurrentEpisode: Int,
    val undoSnapshot: WatchlistUndoSnapshot
)

data class StepResult(
    val newEpisode: Int,
    val isLastEpisode: Boolean,
    val undoSnapshot: WatchlistUndoSnapshot
)

data class WatchlistStats(
    val totalEpisodesWatched: Int = 0,
    val totalFillerSkipped: Int = 0,
    val totalHoursSaved: Int = 0
)
