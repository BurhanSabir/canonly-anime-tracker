package com.canonly.app.notifications

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.canonly.app.data.CanonlyContainer
import com.canonly.app.model.EpisodeType
import com.canonly.app.model.WatchStatus
import kotlinx.coroutines.flow.first

class EpisodeRefreshWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        CanonlyContainer.init(applicationContext)
        val notifPrefs = CanonlyContainer.notificationPreferencesStore.getSnapshot()
        if (!notifPrefs.notificationsEnabled) {
            return Result.success()
        }

        val watchingEntries = CanonlyContainer.watchlistDao.getAllEntriesIncludingDeleted()
            .filter {
                !it.isDeleted &&
                    it.watchStatus == WatchStatus.WATCHING &&
                    it.anilistId !in notifPrefs.mutedAnilistIds
            }

        notifPrefs.mutedAnilistIds.forEach { mutedId ->
            NotificationScheduler.cancelForAnime(applicationContext, mutedId)
        }

        if (watchingEntries.isEmpty()) {
            return Result.success()
        }

        val watchingIds = watchingEntries.map { it.anilistId }
        val entriesById = watchingEntries.associateBy { it.anilistId }

        return try {
            val remoteMedia = CanonlyContainer.aniListDataSource.fetchNextAiringBatch(watchingIds)
            val nowMillis = System.currentTimeMillis()
            remoteMedia.forEach { media ->
                if (!CanonlyContainer.contentFilter.isAllowed(media)) return@forEach
                val next = media.nextAiringEpisode ?: return@forEach
                val airingAt = next.airingAt ?: return@forEach
                val title = media.title?.english?.takeIf { it.isNotBlank() }
                    ?: media.title?.romaji?.takeIf { it.isNotBlank() }
                    ?: entriesById[media.id]?.title
                    ?: "Anime #${media.id}"

                NotificationScheduler.scheduleEpisodeNotification(
                    context = applicationContext,
                    anilistId = media.id,
                    title = title,
                    episode = next.episode,
                    airingAtSeconds = airingAt,
                    nowMillis = nowMillis
                )
            }
            Result.success()
        } catch (_: Throwable) {
            Result.retry()
        }
    }
}

class EpisodeNotifyWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        CanonlyContainer.init(applicationContext)
        val anilistId = inputData.getInt(NotificationScheduler.KEY_ANILIST_ID, -1)
        val targetEpisode = inputData.getInt(NotificationScheduler.KEY_EPISODE, -1)
        val fallbackTitle = inputData.getString(NotificationScheduler.KEY_TITLE).orEmpty()
        if (anilistId <= 0 || targetEpisode <= 0) return Result.success()

        val notifPrefs = CanonlyContainer.notificationPreferencesStore.getSnapshot()
        if (!notifPrefs.notificationsEnabled || anilistId in notifPrefs.mutedAnilistIds) {
            return Result.success()
        }

        val localEntry = CanonlyContainer.watchlistDao.getEntry(anilistId)?.takeIf { !it.isDeleted }
            ?: return Result.success()
        if (localEntry.watchStatus != WatchStatus.WATCHING) {
            return Result.success()
        }

        val watchedSet = CanonlyContainer.watchlistDao.getWatchedEpisodes(anilistId)
            .mapTo(HashSet()) { it.episodeNumber }
        if (targetEpisode in watchedSet || localEntry.currentEpisode >= targetEpisode) {
            return Result.success()
        }

        val media = try {
            CanonlyContainer.aniListDataSource.fetchAnimeDetail(anilistId)
        } catch (_: Throwable) {
            return Result.retry()
        }

        val nowMillis = System.currentTimeMillis()
        when (
            val decision = NotificationLogic.evaluateEpisodeAirCheck(
                media = media,
                fallbackTitle = fallbackTitle.ifBlank { localEntry.title },
                targetEpisode = targetEpisode,
                nowMillis = nowMillis,
                contentFilter = CanonlyContainer.contentFilter
            )
        ) {
            EpisodeAirDecision.Skip -> return Result.success()

            is EpisodeAirDecision.Reschedule -> {
                NotificationScheduler.scheduleEpisodeNotification(
                    context = applicationContext,
                    anilistId = anilistId,
                    title = fallbackTitle.ifBlank { localEntry.title },
                    episode = targetEpisode,
                    airingAtSeconds = decision.newAiringAtSeconds,
                    nowMillis = nowMillis
                )
                return Result.success()
            }

            is EpisodeAirDecision.Notify -> {
                val appPrefs = CanonlyContainer.preferencesStore?.preferencesFlow?.first()
                    ?: CanonlyContainer.repository.preferences.value
                val guide = CanonlyContainer.episodeGuideRepository
                    ?.getMergedGuideEpisodes(anilistId)
                    .orEmpty()
                val episodeType = guide.firstOrNull { it.number == targetEpisode }?.type
                    ?: EpisodeType.CANON
                val isFillerOrRecap = episodeType != EpisodeType.CANON

                CanonlyNotifier.postEpisodeNotification(
                    context = applicationContext,
                    anilistId = anilistId,
                    title = decision.resolvedTitle,
                    episodeNumber = targetEpisode,
                    isFillerOrRecap = isFillerOrRecap,
                    skipFillerEnabled = appPrefs.skipFillerEnabled
                )
                return Result.success()
            }
        }
    }
}

class NewSeasonCheckWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        CanonlyContainer.init(applicationContext)
        val notifPrefs = CanonlyContainer.notificationPreferencesStore.getSnapshot()
        if (!notifPrefs.notificationsEnabled) {
            return Result.success()
        }

        val allEntries = CanonlyContainer.watchlistDao.getAllEntriesIncludingDeleted()
            .filter { !it.isDeleted }
        if (allEntries.isEmpty()) return Result.success()

        val sourceIds = allEntries
            .filter {
                it.watchStatus == WatchStatus.WATCHING || it.watchStatus == WatchStatus.COMPLETED
            }
            .map { it.anilistId }
        if (sourceIds.isEmpty()) return Result.success()

        val existingIds = allEntries.mapTo(HashSet()) { it.anilistId }

        return try {
            val parentMedia = CanonlyContainer.aniListDataSource.fetchAnimeRelationsBatch(sourceIds)
            val newSequels = NotificationLogic.findUnnotifiedSequels(
                parentMedia = parentMedia,
                existingWatchlistIds = existingIds,
                alreadyNotifiedSequelIds = notifPrefs.notifiedSequelIds,
                contentFilter = CanonlyContainer.contentFilter
            )

            val notifiedNow = mutableListOf<Int>()
            newSequels.forEach { sequel ->
                val posted = CanonlyNotifier.postNewSeasonNotification(
                    context = applicationContext,
                    sequelAnilistId = sequel.sequelAnilistId,
                    title = sequel.title
                )
                if (posted) {
                    notifiedNow += sequel.sequelAnilistId
                }
            }
            if (notifiedNow.isNotEmpty()) {
                CanonlyContainer.notificationPreferencesStore.markSequelsNotified(notifiedNow)
            }
            Result.success()
        } catch (_: Throwable) {
            Result.retry()
        }
    }
}
