package com.canonly.app.data.watchlist

import com.canonly.app.analytics.CanonlyAnalytics
import com.canonly.app.model.Episode
import com.canonly.app.model.EpisodeType
import com.canonly.app.model.WatchStatus
import com.canonly.app.model.findNextEpisodeNumber
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn

/**
 * Offline Room-backed repository for the user's personal watchlist ("My List") and episode progress.
 * Strictly separate from AniListRepository; stores only user-saved list entries and watched episodes.
 */
class WatchlistRepository(
    private val dao: WatchlistDao,
    coreGuideProvider: (Int) -> List<Episode> = { emptyList() },
    private val episodeGuideProvider: suspend (Int) -> List<Episode> = { anilistId -> coreGuideProvider(anilistId) },
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val onLocalMutation: () -> Unit = {},
    private val onEntryWatchlisted: (WatchlistTarget) -> Unit = {},
    /** The app passes a scope, so all screens and jobs share one query for [entries]. */
    sharingScope: CoroutineScope? = null
) {
    /** The whole list, newest change first. To read it once, use [getEntries]. */
    val entries: Flow<List<ListEntryEntity>> = dao.observeAllEntries().distinctUntilChanged().let { rows ->
        if (sharingScope == null) {
            rows
        } else {
            rows.shareIn(
                sharingScope,
                SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000, replayExpirationMillis = 0),
                replay = 1
            )
        }
    }

    val stats: Flow<WatchlistStats> = dao.observeStats().distinctUntilChanged()

    val pendingSyncCount: Flow<Int> = dao.observePendingSyncCount()

    suspend fun getEntries(): List<ListEntryEntity> = dao.getActiveEntries()

    suspend fun getEntry(anilistId: Int): ListEntryEntity? = dao.getEntry(anilistId)?.takeIf { !it.isDeleted }

    fun observeEntry(anilistId: Int): Flow<ListEntryEntity?> = dao.observeEntry(anilistId)

    fun observeWatchedEpisodeNumbers(anilistId: Int): Flow<Set<Int>> =
        observeWatchedEpisodeNumbers(listOf(anilistId)).map { it[anilistId].orEmpty() }

    /** The ticked episodes of these shows, by AniList ID. */
    fun observeWatchedEpisodeNumbers(anilistIds: Collection<Int>): Flow<Map<Int, Set<Int>>> =
        observeInParts(anilistIds, dao::observeWatchedEpisodesOf)
            .map { rows ->
                rows.groupBy({ it.anilistId }, { it.episodeNumber }).mapValues { (_, numbers) -> numbers.toSet() }
            }
            .distinctUntilChanged()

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
        val existingRow = dao.getEntry(target.anilistId)
        val activeExisting = existingRow?.takeIf { !it.isDeleted }
        val existingWatched = if (activeExisting != null) {
            dao.getWatchedEpisodes(target.anilistId)
        } else {
            emptyList()
        }
        val existingWatchedSet = existingWatched.mapTo(HashSet()) { it.episodeNumber }

        val cap = target.effectiveMaxEpisode
        val clampedEpisode = episodeProgress.coerceAtLeast(0).let { ep ->
            if (cap != null) ep.coerceAtMost(cap) else ep
        }

        val guide = guideFor(target)
        val guideByNum = guide.associateBy { it.number }

        val oldEpisode = activeExisting?.currentEpisode ?: 0
        val effectiveStatus = if (
            activeExisting?.watchStatus == WatchStatus.COMPLETED &&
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

        if (clampedEpisode > 0 && (clampedEpisode != oldEpisode || activeExisting == null || effectiveStatus == WatchStatus.COMPLETED)) {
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
        val startedAt = activeExisting?.startedAt ?: if (effectiveStatus == WatchStatus.WATCHING || clampedEpisode > 0) now else null
        val completedAt = if (effectiveStatus == WatchStatus.COMPLETED) (activeExisting?.completedAt ?: now) else null

        val updatedEntry = ListEntryEntity(
            anilistId = target.anilistId,
            title = target.title,
            coverImageUrl = target.coverImageUrl ?: activeExisting?.coverImageUrl,
            accentColor = target.accentColor,
            totalEpisodes = target.totalEpisodes,
            status = effectiveStatus.name,
            currentEpisode = clampedEpisode,
            rating = normalizedRating,
            startedAt = startedAt,
            completedAt = completedAt,
            updatedAt = now,
            isDeleted = false,
            needsSync = true
        )

        dao.saveEntryAndSyncEpisodes(
            entry = updatedEntry,
            episodesToInsert = toInsert,
            deleteFromEpisode = deleteFrom
        )
        if (activeExisting == null) {
            CanonlyAnalytics.logAddToList(effectiveStatus.name)
        }
        onEntryWatchlisted(target)
        onLocalMutation()
    }

    /** Adds the shows that are not in the list yet. Returns how many were added. */
    suspend fun importShows(shows: List<ImportedShow>): Int {
        val now = clock()
        return dao.addMissingShows(shows.filter { it.status != WatchStatus.NONE }.map { it.toListEntry(now) })
    }

    private fun ImportedShow.toListEntry(now: Long): ListEntryWithEpisodes {
        val total = target.totalEpisodes?.takeIf { it > 0 } ?: Int.MAX_VALUE
        val watched = episodeProgress.coerceIn(0, total)
        return ListEntryWithEpisodes(
            entry = ListEntryEntity(
                anilistId = target.anilistId,
                title = target.title,
                coverImageUrl = target.coverImageUrl,
                accentColor = target.accentColor,
                totalEpisodes = target.totalEpisodes,
                status = status.name,
                currentEpisode = watched,
                rating = rating?.takeIf { it in 1..10 },
                startedAt = now.takeIf { status == WatchStatus.WATCHING || watched > 0 },
                completedAt = now.takeIf { status == WatchStatus.COMPLETED },
                updatedAt = now,
                isDeleted = false,
                needsSync = true
            ),
            watchedEpisodes = (1..watched).map { WatchedEpisodeEntity(target.anilistId, it, watchedAt = now) }
        )
    }

    fun notifyWatchlistChanged() {
        onLocalMutation()
    }

    suspend fun removeWatchlistItem(anilistId: Int) {
        val existing = dao.getEntry(anilistId) ?: return
        if (existing.isDeleted) return
        dao.softDeleteEntryAndEpisodes(anilistId = anilistId, updatedAt = clock())
        onLocalMutation()
    }

    suspend fun markAsCompleted(anilistId: Int) {
        val now = clock()
        val existing = dao.getEntry(anilistId)?.takeIf { !it.isDeleted } ?: return
        dao.upsertEntry(
            existing.copy(
                status = WatchStatus.COMPLETED.name,
                completedAt = existing.completedAt ?: now,
                updatedAt = now,
                isDeleted = false,
                needsSync = true
            )
        )
        onLocalMutation()
    }

    suspend fun updateRating(anilistId: Int, rating: Int?) {
        val normalizedRating = rating?.takeIf { it in 1..10 } ?: return
        val existing = dao.getEntry(anilistId)?.takeIf { !it.isDeleted } ?: return
        if (existing.rating == normalizedRating) return
        val now = clock()
        dao.upsertEntry(
            existing.copy(
                rating = normalizedRating,
                updatedAt = now,
                isDeleted = false,
                needsSync = true
            )
        )
        onLocalMutation()
    }

    private suspend fun guideFor(target: WatchlistTarget): List<Episode> =
        target.guideEpisodes.ifEmpty { episodeGuideProvider(target.anilistId) }
            .upToTotal(target.totalEpisodes)

    /** An ongoing show is never finished, and a guide that is still incomplete proves nothing. */
    private fun finishesShow(
        target: WatchlistTarget,
        guide: List<Episode>,
        watched: Set<Int>,
        markedEpisode: Int,
        skipFiller: Boolean
    ): Boolean {
        val total = target.totalEpisodes ?: return false
        if (target.isLimitedByAiring) return false
        if (markedEpisode >= total) return true
        val guideIsComplete = guide.isNotEmpty() && guide.maxOf { it.number } >= total
        return guideIsComplete && guide.none { ep ->
            ep.number !in watched && (!skipFiller || ep.type == EpisodeType.CANON)
        }
    }

    suspend fun advanceOneEpisode(
        target: WatchlistTarget,
        skipFillerEnabled: Boolean
    ): AdvanceResult {
        val now = clock()
        val rawExisting = dao.getEntry(target.anilistId)
        val existing = rawExisting?.takeIf { !it.isDeleted }
        val existingWatched = if (existing != null) dao.getWatchedEpisodes(target.anilistId) else emptyList()
        val watchedSet = existingWatched.mapTo(HashSet()) { it.episodeNumber }
        val currentEp = existing?.currentEpisode ?: 0
        val cap = target.effectiveMaxEpisode
        val guide = guideFor(target)

        val nextEpisodeNumber: Int
        val skippedCount: Int
        val isLastEpisode: Boolean

        nextEpisodeNumber = findNextEpisodeNumber(
            guide = guide,
            isWatched = { it.number in watchedSet },
            currentEpisode = currentEp,
            limit = cap,
            skipFiller = skipFillerEnabled
        ) ?: return AdvanceResult.ReachedCap(
            capEpisode = cap ?: guide.maxOfOrNull { it.number } ?: currentEp,
            isAiringCap = target.isLimitedByAiring
        )
        skippedCount = if (skipFillerEnabled) {
            guide.count { ep ->
                ep.number in (currentEp + 1) until nextEpisodeNumber &&
                    ep.type != EpisodeType.CANON &&
                    ep.number !in watchedSet
            }
        } else {
            0
        }
        isLastEpisode = existing?.watchStatus != WatchStatus.COMPLETED &&
            finishesShow(target, guide, watchedSet + nextEpisodeNumber, nextEpisodeNumber, skipFillerEnabled)

        val undoSnapshot = WatchlistUndoSnapshot(
            anilistId = target.anilistId,
            title = target.title,
            previousEntry = rawExisting,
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
            updatedAt = now,
            isDeleted = false,
            needsSync = true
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
        if (existing == null) {
            onEntryWatchlisted(target)
        }
        CanonlyAnalytics.logMarkWatched()
        onLocalMutation()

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
        val rawExisting = dao.getEntry(target.anilistId)
        val existing = rawExisting?.takeIf { !it.isDeleted }
        val existingWatched = if (existing != null) dao.getWatchedEpisodes(target.anilistId) else emptyList()
        val watchedSet = existingWatched.mapTo(HashSet()) { it.episodeNumber }

        val cap = target.effectiveMaxEpisode
        val clampedTarget = targetEpisode.coerceAtLeast(1).let { ep ->
            if (cap != null) ep.coerceAtMost(cap) else ep
        }

        val guide = guideFor(target)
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
        val isLastEpisode = existing?.watchStatus != WatchStatus.COMPLETED &&
            finishesShow(target, guide, updatedWatched, clampedTarget, skipFillerEnabled)

        val undoSnapshot = WatchlistUndoSnapshot(
            anilistId = target.anilistId,
            title = target.title,
            previousEntry = rawExisting,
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
            updatedAt = now,
            isDeleted = false,
            needsSync = true
        )

        dao.saveEntryAndSyncEpisodes(
            entry = updatedEntry,
            episodesToInsert = toInsert,
            deleteFromEpisode = null
        )
        if (existing == null) {
            onEntryWatchlisted(target)
        }
        CanonlyAnalytics.logMarkWatched()
        onLocalMutation()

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
        val rawExisting = dao.getEntry(target.anilistId)
        val existing = rawExisting?.takeIf { !it.isDeleted }
        val existingWatched = if (existing != null) dao.getWatchedEpisodes(target.anilistId) else emptyList()
        val remaining = existingWatched.filter { it.episodeNumber < fromEpisode }
        val newCurrent = remaining.maxOfOrNull { it.episodeNumber } ?: 0

        val undoSnapshot = WatchlistUndoSnapshot(
            anilistId = target.anilistId,
            title = target.title,
            previousEntry = rawExisting,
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
                updatedAt = now,
                isDeleted = false,
                needsSync = true
            )
            dao.saveEntryAndSyncEpisodes(
                entry = updatedEntry,
                episodesToInsert = emptyList(),
                deleteFromEpisode = fromEpisode
            )
        } else {
            dao.deleteWatchedEpisodesFrom(target.anilistId, fromEpisode)
        }
        onLocalMutation()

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
        val rawExisting = dao.getEntry(target.anilistId)
        val existing = rawExisting?.takeIf { !it.isDeleted }
        val existingWatched = if (existing != null) dao.getWatchedEpisodes(target.anilistId) else emptyList()
        val watchedSet = existingWatched.mapTo(HashSet()) { it.episodeNumber }
        val cap = target.effectiveMaxEpisode
        val clamped = newEpisode.coerceAtLeast(0).let { ep ->
            if (cap != null) ep.coerceAtMost(cap) else ep
        }

        val undoSnapshot = WatchlistUndoSnapshot(
            anilistId = target.anilistId,
            title = target.title,
            previousEntry = rawExisting,
            previousWatchedEpisodes = existingWatched
        )

        val guide = guideFor(target)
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
            updatedAt = now,
            isDeleted = false,
            needsSync = true
        )

        dao.saveEntryAndSyncEpisodes(
            entry = updatedEntry,
            episodesToInsert = toInsert,
            deleteFromEpisode = deleteFrom
        )
        if (existing == null) {
            onEntryWatchlisted(target)
        }
        if (clamped > (existing?.currentEpisode ?: 0)) {
            CanonlyAnalytics.logMarkWatched()
        }
        onLocalMutation()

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
        val now = clock()
        if (snapshot.previousEntry == null) {
            if (dao.getEntry(snapshot.anilistId) != null) {
                dao.softDeleteEntryAndEpisodes(snapshot.anilistId, updatedAt = now)
            }
        } else {
            dao.replaceEntryAndWatchedEpisodes(
                anilistId = snapshot.anilistId,
                entry = snapshot.previousEntry.copy(
                    updatedAt = now,
                    needsSync = true
                ),
                watchedEpisodes = snapshot.previousWatchedEpisodes
            )
        }
        onLocalMutation()
    }

    /**
     * Fills in a show that was added before its details had loaded: cover, colour, name and length.
     * Its place in the list, status and rating stay as they are.
     */
    suspend fun completeDetails(
        anilistId: Int,
        title: String,
        coverImageUrl: String,
        accentColor: Long,
        totalEpisodes: Int?
    ) {
        val entry = dao.getEntry(anilistId)
            ?.takeIf { !it.isDeleted && it.coverImageUrl.isNullOrBlank() } ?: return
        val isPastTheEnd = totalEpisodes != null && entry.currentEpisode > totalEpisodes
        dao.saveEntryAndSyncEpisodes(
            entry = entry.copy(
                title = title,
                coverImageUrl = coverImageUrl,
                accentColor = accentColor,
                totalEpisodes = totalEpisodes,
                currentEpisode = if (isPastTheEnd) totalEpisodes!! else entry.currentEpisode,
                needsSync = true
            ),
            episodesToInsert = emptyList(),
            deleteFromEpisode = if (isPastTheEnd) totalEpisodes!! + 1 else null
        )
        onLocalMutation()
    }

    suspend fun hasPendingSync(): Boolean = dao.getPendingSyncCount() > 0

    suspend fun getPendingSyncPayloads(): List<PendingSyncPayload> = dao.getPendingSyncShows().map { show ->
        PendingSyncPayload(show.entry, show.watchedEpisodes.map { it.episodeNumber })
    }

    /** Call this with the entries as they were uploaded. One that changed since then stays on the waiting list. */
    suspend fun markSynced(uploaded: List<ListEntryEntity>) = dao.clearNeedsSyncIfUnchanged(uploaded)

    /** Takes over what is newer in the backup, in one save. Returns true when this phone has something to upload. */
    suspend fun applyCloudSnapshot(
        cloudEntries: List<CloudWatchlistRecord>,
        markLocalOnlyForUpload: Boolean
    ): Boolean {
        if (cloudEntries.isEmpty() && !markLocalOnlyForUpload) return false
        val localById = dao.getAllEntriesIncludingDeleted().associateBy { it.anilistId }
        val downloads = mutableListOf<ListEntryWithEpisodes>()
        val uploads = mutableSetOf<Int>()

        for (cloud in cloudEntries) {
            val local = localById[cloud.anilistId]
            // Copies from an old app version have no server time. Upload them again, so they get one.
            val needsServerTime = !cloud.hasPendingWrites && cloud.serverUpdatedAtMillis == null
            if (local == null || cloud.updatedAt > local.updatedAt) {
                downloads += cloud.toListEntry(needsSync = needsServerTime)
                if (needsServerTime) uploads += cloud.anilistId
            } else if (local.updatedAt > cloud.updatedAt || needsServerTime) {
                uploads += cloud.anilistId
            }
        }

        var hasUploads = uploads.isNotEmpty()
        if (markLocalOnlyForUpload) {
            val cloudIds = cloudEntries.mapTo(HashSet()) { it.anilistId }
            val downloaded = downloads.mapTo(HashSet()) { it.entry.anilistId }
            uploads += localById.keys - cloudIds
            hasUploads = uploads.isNotEmpty() || localById.values.any { it.needsSync && it.anilistId !in downloaded }
        }

        if (downloads.isNotEmpty()) dao.replaceOlderShows(downloads)
        val notMarkedYet = uploads.filter { localById[it]?.needsSync == false }
        if (notMarkedYet.isNotEmpty()) dao.markAllNeedSync(notMarkedYet)
        if (hasUploads) onLocalMutation()
        return hasUploads
    }

    private fun CloudWatchlistRecord.toListEntry(needsSync: Boolean): ListEntryWithEpisodes {
        val watchedAt = updatedAt.takeIf { it > 0L } ?: clock()
        val numbers = if (isDeleted) emptyList() else watchedEpisodes.distinct().sorted()
        return ListEntryWithEpisodes(
            entry = ListEntryEntity(
                anilistId = anilistId,
                title = title,
                coverImageUrl = coverImageUrl,
                accentColor = accentColor,
                totalEpisodes = totalEpisodes,
                status = WatchStatus.fromStored(status).let {
                    if (it == WatchStatus.NONE) WatchStatus.PLAN_TO_WATCH else it
                }.name,
                currentEpisode = currentEpisode.coerceAtLeast(0),
                rating = rating?.takeIf { it in 1..10 },
                startedAt = startedAt,
                completedAt = completedAt,
                updatedAt = updatedAt,
                isDeleted = isDeleted,
                needsSync = needsSync
            ),
            watchedEpisodes = numbers.map { WatchedEpisodeEntity(anilistId, it, watchedAt) }
        )
    }

    suspend fun clearAllLocalWatchlist() {
        dao.clearAllLocalData()
    }
}
