package com.example.data.watchlist

import com.example.model.Episode
import com.example.model.EpisodeType
import com.example.model.WatchStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Offline Room-backed repository for the user's personal watchlist ("My List") and episode progress.
 * Strictly separate from AniListRepository; stores only user-saved list entries and watched episodes.
 */
class WatchlistRepository(
    private val dao: WatchlistDao,
    private val coreGuideProvider: (Int) -> List<Episode> = { emptyList() },
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    val entries: Flow<List<ListEntryEntity>> = dao.observeAllEntries()

    val allWatchedEpisodes: Flow<List<WatchedEpisodeEntity>> = dao.observeAllWatchedEpisodes()

    fun observeEntry(anilistId: Int): Flow<ListEntryEntity?> = dao.observeEntry(anilistId)

    fun observeWatchedEpisodeNumbers(anilistId: Int): Flow<Set<Int>> {
        return dao.observeWatchedEpisodes(anilistId).map { rows ->
            rows.mapTo(HashSet(rows.size)) { it.episodeNumber }
        }
    }

    suspend fun saveWatchlistItem(
        target: WatchlistTarget,
        status: WatchStatus,
        rating: Int?,
        episodeProgress: Int,
        skipFillerEnabled: Boolean
    ) {
        if (status == WatchStatus.NONE) {
            removeWatchlistItem(target.anilistId)
            return
        }

        val now = clock()
        val existing = dao.getEntry(target.anilistId)
        val existingWatched = dao.getWatchedEpisodes(target.anilistId)
        val existingWatchedSet = existingWatched.mapTo(HashSet()) { it.episodeNumber }

        val cap = target.effectiveMaxEpisode
        val clampedEpisode = episodeProgress.coerceAtLeast(0).let { ep ->
            if (cap != null) ep.coerceAtMost(cap) else ep
        }

        val guide = target.guideEpisodes.ifEmpty { coreGuideProvider(target.anilistId) }
        val guideByNum = guide.associateBy { it.number }

        val oldEpisode = existing?.currentEpisode ?: 0
        val effectiveStatus = if (
            existing?.watchStatus == WatchStatus.COMPLETED &&
            status == WatchStatus.COMPLETED &&
            clampedEpisode < oldEpisode
        ) {
            WatchStatus.WATCHING
        } else {
            status
        }

        val maxExistingEp = maxOf(oldEpisode, existingWatchedSet.maxOrNull() ?: 0)
        val toInsert = mutableListOf<WatchedEpisodeEntity>()
        val deleteFrom: Int? = if (clampedEpisode < maxExistingEp) clampedEpisode + 1 else null

        if (clampedEpisode > 0 && (clampedEpisode != oldEpisode || existing == null || effectiveStatus == WatchStatus.COMPLETED)) {
            for (epNum in 1..clampedEpisode) {
                if (epNum !in existingWatchedSet) {
                    val epType = guideByNum[epNum]?.type ?: EpisodeType.CANON
                    val shouldSkip = skipFillerEnabled && guide.isNotEmpty() && epType != EpisodeType.CANON
                    if (!shouldSkip) {
                        toInsert += WatchedEpisodeEntity(
                            anilistId = target.anilistId,
                            episodeNumber = epNum,
                            watchedAt = now
                        )
                    }
                }
            }
        }

        val normalizedRating = rating?.takeIf { it in 1..10 }
        val startedAt = existing?.startedAt ?: if (effectiveStatus == WatchStatus.WATCHING || clampedEpisode > 0) now else null
        val completedAt = if (effectiveStatus == WatchStatus.COMPLETED) (existing?.completedAt ?: now) else null

        val updatedEntry = ListEntryEntity(
            anilistId = target.anilistId,
            title = target.title,
            coverImageUrl = target.coverImageUrl ?: existing?.coverImageUrl,
            accentColor = target.accentColor,
            totalEpisodes = target.totalEpisodes,
            status = effectiveStatus.name,
            currentEpisode = clampedEpisode,
            rating = normalizedRating,
            startedAt = startedAt,
            completedAt = completedAt,
            updatedAt = now
        )

        dao.saveEntryAndSyncEpisodes(
            entry = updatedEntry,
            episodesToInsert = toInsert,
            deleteFromEpisode = deleteFrom
        )
    }

    suspend fun removeWatchlistItem(anilistId: Int) {
        dao.removeEntryAndEpisodes(anilistId)
    }

    suspend fun markAsCompleted(anilistId: Int) {
        val now = clock()
        val existing = dao.getEntry(anilistId) ?: return
        dao.upsertEntry(
            existing.copy(
                status = WatchStatus.COMPLETED.name,
                completedAt = existing.completedAt ?: now,
                updatedAt = now
            )
        )
    }

    suspend fun advanceOneEpisode(
        target: WatchlistTarget,
        skipFillerEnabled: Boolean
    ): AdvanceResult {
        val now = clock()
        val existing = dao.getEntry(target.anilistId)
        val existingWatched = dao.getWatchedEpisodes(target.anilistId)
        val watchedSet = existingWatched.mapTo(HashSet()) { it.episodeNumber }
        val currentEp = existing?.currentEpisode ?: 0
        val cap = target.effectiveMaxEpisode
        val guide = target.guideEpisodes.ifEmpty { coreGuideProvider(target.anilistId) }

        val nextEpisodeNumber: Int
        val skippedCount: Int
        val isLastEpisode: Boolean

        if (guide.isNotEmpty()) {
            val nextGuideEp = if (skipFillerEnabled) {
                guide.firstOrNull { ep ->
                    ep.type == EpisodeType.CANON &&
                        ep.number !in watchedSet &&
                        (cap == null || ep.number <= cap)
                }
            } else {
                guide.firstOrNull { ep ->
                    ep.number !in watchedSet &&
                        (cap == null || ep.number <= cap)
                }
            }

            if (nextGuideEp == null) {
                val maxNum = cap ?: guide.maxOfOrNull { it.number } ?: currentEp
                return AdvanceResult.ReachedCap(
                    capEpisode = maxNum,
                    isAiringCap = target.totalEpisodes == null
                )
            }

            nextEpisodeNumber = nextGuideEp.number
            skippedCount = if (skipFillerEnabled) {
                guide.count { ep ->
                    ep.number in (currentEp + 1) until nextEpisodeNumber &&
                        ep.type != EpisodeType.CANON &&
                        ep.number !in watchedSet
                }
            } else {
                0
            }

            val updatedWatched = watchedSet + nextEpisodeNumber
            isLastEpisode = target.totalEpisodes != null &&
                existing?.watchStatus != WatchStatus.COMPLETED &&
                if (skipFillerEnabled) {
                    guide.none { it.type == EpisodeType.CANON && it.number !in updatedWatched }
                } else {
                    guide.none { it.number !in updatedWatched }
                }
        } else {
            val candidate = currentEp + 1
            if (cap != null && candidate > cap) {
                return AdvanceResult.ReachedCap(
                    capEpisode = cap,
                    isAiringCap = target.totalEpisodes == null
                )
            }
            nextEpisodeNumber = candidate
            skippedCount = 0
            isLastEpisode = target.totalEpisodes != null &&
                existing?.watchStatus != WatchStatus.COMPLETED &&
                nextEpisodeNumber >= target.totalEpisodes
        }

        val undoSnapshot = WatchlistUndoSnapshot(
            anilistId = target.anilistId,
            title = target.title,
            previousEntry = existing,
            previousWatchedEpisodes = existingWatched
        )

        val nextStatus = when (existing?.watchStatus) {
            null, WatchStatus.NONE, WatchStatus.PLAN_TO_WATCH -> WatchStatus.WATCHING
            else -> existing.watchStatus
        }

        val updatedEntry = ListEntryEntity(
            anilistId = target.anilistId,
            title = target.title,
            coverImageUrl = target.coverImageUrl ?: existing?.coverImageUrl,
            accentColor = target.accentColor,
            totalEpisodes = target.totalEpisodes,
            status = nextStatus.name,
            currentEpisode = maxOf(currentEp, nextEpisodeNumber),
            rating = existing?.rating,
            startedAt = existing?.startedAt ?: now,
            completedAt = existing?.completedAt,
            updatedAt = now
        )

        dao.saveEntryAndSyncEpisodes(
            entry = updatedEntry,
            episodesToInsert = listOf(
                WatchedEpisodeEntity(
                    anilistId = target.anilistId,
                    episodeNumber = nextEpisodeNumber,
                    watchedAt = now
                )
            ),
            deleteFromEpisode = null
        )

        return AdvanceResult.Success(
            markedEpisode = nextEpisodeNumber,
            skippedCount = skippedCount,
            isLastEpisode = isLastEpisode,
            undoSnapshot = undoSnapshot
        )
    }

    suspend fun markEpisodesUpTo(
        target: WatchlistTarget,
        targetEpisode: Int,
        skipFillerEnabled: Boolean
    ): MarkRangeResult {
        val now = clock()
        val existing = dao.getEntry(target.anilistId)
        val existingWatched = dao.getWatchedEpisodes(target.anilistId)
        val watchedSet = existingWatched.mapTo(HashSet()) { it.episodeNumber }

        val cap = target.effectiveMaxEpisode
        val clampedTarget = targetEpisode.coerceAtLeast(1).let { ep ->
            if (cap != null) ep.coerceAtMost(cap) else ep
        }

        val guide = target.guideEpisodes.ifEmpty { coreGuideProvider(target.anilistId) }
        val guideByNum = guide.associateBy { it.number }

        val toInsert = mutableListOf<WatchedEpisodeEntity>()
        var skippedCount = 0

        for (epNum in 1..clampedTarget) {
            val epType = guideByNum[epNum]?.type ?: EpisodeType.CANON
            val isExplicitTarget = epNum == clampedTarget
            val shouldSkip = skipFillerEnabled &&
                guide.isNotEmpty() &&
                !isExplicitTarget &&
                epType != EpisodeType.CANON

            if (shouldSkip) {
                if (epNum !in watchedSet) skippedCount++
            } else if (epNum !in watchedSet) {
                toInsert += WatchedEpisodeEntity(
                    anilistId = target.anilistId,
                    episodeNumber = epNum,
                    watchedAt = now
                )
            }
        }

        val updatedWatched = watchedSet + toInsert.map { it.episodeNumber }
        val isLastEpisode = target.totalEpisodes != null &&
            existing?.watchStatus != WatchStatus.COMPLETED &&
            if (guide.isNotEmpty()) {
                if (skipFillerEnabled) {
                    guide.none { it.type == EpisodeType.CANON && it.number !in updatedWatched }
                } else {
                    guide.none { it.number !in updatedWatched }
                }
            } else {
                clampedTarget >= target.totalEpisodes
            }

        val undoSnapshot = WatchlistUndoSnapshot(
            anilistId = target.anilistId,
            title = target.title,
            previousEntry = existing,
            previousWatchedEpisodes = existingWatched
        )

        val nextStatus = when (existing?.watchStatus) {
            null, WatchStatus.NONE, WatchStatus.PLAN_TO_WATCH -> WatchStatus.WATCHING
            else -> existing.watchStatus
        }

        val updatedEntry = ListEntryEntity(
            anilistId = target.anilistId,
            title = target.title,
            coverImageUrl = target.coverImageUrl ?: existing?.coverImageUrl,
            accentColor = target.accentColor,
            totalEpisodes = target.totalEpisodes,
            status = nextStatus.name,
            currentEpisode = maxOf(existing?.currentEpisode ?: 0, clampedTarget),
            rating = existing?.rating,
            startedAt = existing?.startedAt ?: now,
            completedAt = existing?.completedAt,
            updatedAt = now
        )

        dao.saveEntryAndSyncEpisodes(
            entry = updatedEntry,
            episodesToInsert = toInsert,
            deleteFromEpisode = null
        )

        return MarkRangeResult(
            markedUpTo = clampedTarget,
            skippedCount = skippedCount,
            isLastEpisode = isLastEpisode,
            undoSnapshot = undoSnapshot
        )
    }

    suspend fun unmarkFromEpisode(
        target: WatchlistTarget,
        fromEpisode: Int
    ): UnmarkResult {
        val now = clock()
        val existing = dao.getEntry(target.anilistId)
        val existingWatched = dao.getWatchedEpisodes(target.anilistId)
        val remaining = existingWatched.filter { it.episodeNumber < fromEpisode }
        val newCurrent = remaining.maxOfOrNull { it.episodeNumber } ?: 0

        val undoSnapshot = WatchlistUndoSnapshot(
            anilistId = target.anilistId,
            title = target.title,
            previousEntry = existing,
            previousWatchedEpisodes = existingWatched
        )

        if (existing != null) {
            val nextStatus = if (existing.watchStatus == WatchStatus.COMPLETED) {
                WatchStatus.WATCHING
            } else {
                existing.watchStatus
            }
            val updatedEntry = existing.copy(
                currentEpisode = newCurrent,
                status = nextStatus.name,
                completedAt = if (nextStatus == WatchStatus.COMPLETED) existing.completedAt else null,
                updatedAt = now
            )
            dao.saveEntryAndSyncEpisodes(
                entry = updatedEntry,
                episodesToInsert = emptyList(),
                deleteFromEpisode = fromEpisode
            )
        } else {
            dao.deleteWatchedEpisodesFrom(target.anilistId, fromEpisode)
        }

        return UnmarkResult(
            unmarkedFromEpisode = fromEpisode,
            newCurrentEpisode = newCurrent,
            undoSnapshot = undoSnapshot
        )
    }

    suspend fun setEpisodeStep(
        target: WatchlistTarget,
        newEpisode: Int,
        skipFillerEnabled: Boolean
    ): StepResult {
        val now = clock()
        val existing = dao.getEntry(target.anilistId)
        val existingWatched = dao.getWatchedEpisodes(target.anilistId)
        val watchedSet = existingWatched.mapTo(HashSet()) { it.episodeNumber }
        val cap = target.effectiveMaxEpisode
        val clamped = newEpisode.coerceAtLeast(0).let { ep ->
            if (cap != null) ep.coerceAtMost(cap) else ep
        }

        val undoSnapshot = WatchlistUndoSnapshot(
            anilistId = target.anilistId,
            title = target.title,
            previousEntry = existing,
            previousWatchedEpisodes = existingWatched
        )

        val guide = target.guideEpisodes.ifEmpty { coreGuideProvider(target.anilistId) }
        val guideByNum = guide.associateBy { it.number }

        val maxExistingEp = maxOf(existing?.currentEpisode ?: 0, watchedSet.maxOrNull() ?: 0)
        val toInsert = mutableListOf<WatchedEpisodeEntity>()
        val deleteFrom: Int? = if (clamped < maxExistingEp) clamped + 1 else null

        if (clamped > 0) {
            for (epNum in 1..clamped) {
                if (epNum !in watchedSet) {
                    val epType = guideByNum[epNum]?.type ?: EpisodeType.CANON
                    val shouldSkip = skipFillerEnabled && guide.isNotEmpty() && epType != EpisodeType.CANON
                    if (!shouldSkip) {
                        toInsert += WatchedEpisodeEntity(
                            anilistId = target.anilistId,
                            episodeNumber = epNum,
                            watchedAt = now
                        )
                    }
                }
            }
        }

        val nextStatus = when {
            existing == null || existing.watchStatus == WatchStatus.NONE -> WatchStatus.WATCHING
            existing.watchStatus == WatchStatus.PLAN_TO_WATCH && clamped > 0 -> WatchStatus.WATCHING
            existing.watchStatus == WatchStatus.COMPLETED && clamped < existing.currentEpisode -> WatchStatus.WATCHING
            existing.watchStatus == WatchStatus.COMPLETED && target.totalEpisodes != null && clamped < target.totalEpisodes -> WatchStatus.WATCHING
            else -> existing.watchStatus
        }

        val updatedEntry = ListEntryEntity(
            anilistId = target.anilistId,
            title = target.title,
            coverImageUrl = target.coverImageUrl ?: existing?.coverImageUrl,
            accentColor = target.accentColor,
            totalEpisodes = target.totalEpisodes,
            status = nextStatus.name,
            currentEpisode = clamped,
            rating = existing?.rating,
            startedAt = existing?.startedAt ?: if (clamped > 0 || nextStatus == WatchStatus.WATCHING) now else null,
            completedAt = if (nextStatus == WatchStatus.COMPLETED) (existing?.completedAt ?: now) else null,
            updatedAt = now
        )

        dao.saveEntryAndSyncEpisodes(
            entry = updatedEntry,
            episodesToInsert = toInsert,
            deleteFromEpisode = deleteFrom
        )

        val isLastEpisode = target.totalEpisodes != null &&
            nextStatus != WatchStatus.COMPLETED &&
            clamped >= target.totalEpisodes

        return StepResult(
            newEpisode = clamped,
            isLastEpisode = isLastEpisode,
            undoSnapshot = undoSnapshot
        )
    }

    suspend fun undo(snapshot: WatchlistUndoSnapshot) {
        dao.replaceEntryAndWatchedEpisodes(
            anilistId = snapshot.anilistId,
            entry = snapshot.previousEntry,
            watchedEpisodes = snapshot.previousWatchedEpisodes
        )
    }

    fun computeStats(
        entries: List<ListEntryEntity>,
        watchedEpisodes: List<WatchedEpisodeEntity>
    ): WatchlistStats {
        val watchedByAnime = watchedEpisodes.groupBy(
            keySelector = { it.anilistId },
            valueTransform = { it.episodeNumber }
        ).mapValues { (_, eps) -> eps.toSet() }

        var skippedFillerTotal = 0
        entries.forEach { entry ->
            val guide = coreGuideProvider(entry.anilistId)
            if (guide.isNotEmpty() && entry.currentEpisode > 0) {
                val watchedSet = watchedByAnime[entry.anilistId].orEmpty()
                val skippedForShow = guide.count { ep ->
                    ep.type != EpisodeType.CANON &&
                        ep.number <= entry.currentEpisode &&
                        ep.number !in watchedSet
                }
                skippedFillerTotal += skippedForShow
            }
        }

        val hoursSaved = (skippedFillerTotal * 23) / 60
        return WatchlistStats(
            totalEpisodesWatched = watchedEpisodes.size,
            totalFillerSkipped = skippedFillerTotal,
            totalHoursSaved = hoursSaved
        )
    }
}
