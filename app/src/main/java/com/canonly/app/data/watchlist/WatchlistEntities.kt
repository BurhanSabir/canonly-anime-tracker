package com.canonly.app.data.watchlist

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.canonly.app.model.Episode
import com.canonly.app.model.WatchStatus
import com.canonly.app.model.lowerEpisodeLimit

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
    val updatedAt: Long,
    @ColumnInfo(defaultValue = "0")
    val isDeleted: Boolean = false,
    @ColumnInfo(defaultValue = "0")
    val needsSync: Boolean = false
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

@Entity(
    tableName = "EpisodeGuide",
    primaryKeys = ["anilistId", "episodeNumber"],
    indices = [Index(value = ["anilistId"])]
)
data class EpisodeGuideEntity(
    val malId: Int,
    val anilistId: Int,
    val episodeNumber: Int,
    val title: String,
    val isFiller: Boolean,
    val isRecap: Boolean,
    val fetchedAt: Long
)

/** A show and the episodes ticked in it. They are always written together. */
class ListEntryWithEpisodes(
    val entry: ListEntryEntity,
    val watchedEpisodes: List<WatchedEpisodeEntity>
)

/** One show from a list that the user imports. */
class ImportedShow(
    val target: WatchlistTarget,
    val status: WatchStatus,
    val rating: Int?,
    val episodeProgress: Int
)

data class CloudWatchlistRecord(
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
    val updatedAt: Long,
    val isDeleted: Boolean,
    val watchedEpisodes: List<Int>,
    val serverUpdatedAtMillis: Long? = null,
    val hasPendingWrites: Boolean = false
)

data class PendingSyncPayload(
    val entry: ListEntryEntity,
    val watchedEpisodes: List<Int>
)

data class WatchlistTarget(
    val anilistId: Int,
    val title: String,
    val coverImageUrl: String?,
    val accentColor: Long,
    val totalEpisodes: Int?,
    val maxAiredEpisode: Int? = null,
    val guideEpisodes: List<Episode> = emptyList(),
    val durationMinutes: Int = 23,
    val malId: Int? = null,
    val format: String? = null
) {
    val effectiveMaxEpisode: Int?
        get() = lowerEpisodeLimit(totalEpisodes, maxAiredEpisode)

    /** True when the limit comes from what has aired, not from the length of the show. */
    val isLimitedByAiring: Boolean
        get() = totalEpisodes == null || (maxAiredEpisode != null && maxAiredEpisode < totalEpisodes)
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
    val totalFillerSkipped: Int = 0
) {
    val totalHoursSaved: Int
        get() = totalFillerSkipped * USUAL_EPISODE_MINUTES / 60
}

private const val USUAL_EPISODE_MINUTES = 23
