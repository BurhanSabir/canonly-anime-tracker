package com.canonly.app.notifications

import android.content.Context
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import java.util.concurrent.TimeUnit
import kotlin.random.Random

object NotificationScheduler {

    const val PERIODIC_EPISODE_REFRESH_WORK = "canonly_episode_refresh_periodic"
    const val IMMEDIATE_EPISODE_REFRESH_WORK = "canonly_episode_refresh_now"
    const val PERIODIC_NEW_SEASON_WORK = "canonly_new_season_periodic"
    const val TAG_EPISODE_NOTIFY = "canonly_episode_notify"

    const val KEY_ANILIST_ID = "anilist_id"
    const val KEY_TITLE = "title"
    const val KEY_EPISODE = "episode"
    const val KEY_AIRING_AT_SECONDS = "airing_at_seconds"

    fun animeWorkTag(anilistId: Int): String = "anime_notify_$anilistId"

    fun syncMasterSchedule(context: Context, enabled: Boolean) {
        if (enabled) {
            CanonlyNotifier.ensureChannelsCreated(context)
            enqueuePeriodicEpisodeRefresh(context)
            enqueuePeriodicNewSeasonCheck(context)
            triggerImmediateEpisodeRefresh(context)
        } else {
            cancelAllScheduledAlerts(context)
        }
    }

    fun enqueuePeriodicEpisodeRefresh(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val request = PeriodicWorkRequestBuilder<EpisodeRefreshWorker>(12, TimeUnit.HOURS)
            .setConstraints(constraints)
            .build()

        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            PERIODIC_EPISODE_REFRESH_WORK,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    fun enqueuePeriodicNewSeasonCheck(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val request = PeriodicWorkRequestBuilder<NewSeasonCheckWorker>(24, TimeUnit.HOURS)
            .setConstraints(constraints)
            .build()

        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            PERIODIC_NEW_SEASON_WORK,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    fun triggerImmediateEpisodeRefresh(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val request = OneTimeWorkRequestBuilder<EpisodeRefreshWorker>()
            .setConstraints(constraints)
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            IMMEDIATE_EPISODE_REFRESH_WORK,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    fun scheduleEpisodeNotification(
        context: Context,
        anilistId: Int,
        title: String,
        episode: Int,
        airingAtSeconds: Long,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        if (anilistId <= 0 || episode <= 0 || airingAtSeconds <= 0L) return
        if (NotificationLogic.isStalePastEpisode(airingAtSeconds, nowMillis)) return

        val delayMillis = NotificationLogic.computeInitialDelayMillis(
            airingAtSeconds = airingAtSeconds,
            nowMillis = nowMillis
        ) + Random.nextLong(NotificationLogic.ALERT_SPREAD_MS)
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val request = OneTimeWorkRequestBuilder<EpisodeNotifyWorker>()
            .setInitialDelay(delayMillis, TimeUnit.MILLISECONDS)
            .setConstraints(constraints)
            .addTag(TAG_EPISODE_NOTIFY)
            .addTag(animeWorkTag(anilistId))
            .setInputData(
                workDataOf(
                    KEY_ANILIST_ID to anilistId,
                    KEY_TITLE to title,
                    KEY_EPISODE to episode,
                    KEY_AIRING_AT_SECONDS to airingAtSeconds
                )
            )
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            NotificationLogic.uniqueEpisodeWorkName(anilistId, episode),
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    fun cancelForAnime(context: Context, anilistId: Int) {
        WorkManager.getInstance(context).cancelAllWorkByTag(animeWorkTag(anilistId))
    }

    fun cancelAllScheduledAlerts(context: Context) {
        val wm = WorkManager.getInstance(context)
        wm.cancelUniqueWork(PERIODIC_EPISODE_REFRESH_WORK)
        wm.cancelUniqueWork(IMMEDIATE_EPISODE_REFRESH_WORK)
        wm.cancelUniqueWork(PERIODIC_NEW_SEASON_WORK)
        wm.cancelAllWorkByTag(TAG_EPISODE_NOTIFY)
        NotificationManagerCompat.from(context).cancelAll()
    }
}
