package com.canonly.app.data

import android.content.Context
import com.canonly.app.data.anilist.RecommendationsRepository
import com.canonly.app.data.watchlist.ListEntryEntity
import com.canonly.app.data.watchlist.WatchlistDetailsRepair
import com.canonly.app.data.watchlist.WatchlistRepository
import com.canonly.app.model.WatchStatus
import com.canonly.app.notifications.CanonlyNotifier
import com.canonly.app.notifications.NotificationPreferencesStore
import com.canonly.app.notifications.NotificationScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Keeps other parts of the app in step with the list while the app is open: episode alerts, suggestions, and
 * covers that are still missing.
 */
@OptIn(FlowPreview::class)
class ListChangeWatcher(
    private val appContext: Context,
    private val watchlistRepository: WatchlistRepository,
    private val recommendationsRepository: RecommendationsRepository,
    private val notificationPreferencesStore: NotificationPreferencesStore,
    private val airedEpisodes: AiredEpisodes,
    private val detailsRepair: WatchlistDetailsRepair
) {
    fun start(scope: CoroutineScope) {
        scope.launch { planDailyJobs() }
        scope.launch { detailsRepair.watch() }
        scope.launch { keepAlertsUpToDate() }
        scope.launch { keepSuggestionsUpToDate() }
        scope.launch { keepAirTimesForWidget() }
    }

    private suspend fun planDailyJobs() {
        if (canAlert()) {
            NotificationScheduler.enqueuePeriodicEpisodeRefresh(appContext)
            NotificationScheduler.enqueuePeriodicNewSeasonCheck(appContext)
        } else if (!notificationPreferencesStore.getSnapshot().notificationsEnabled) {
            NotificationScheduler.cancelAllScheduledAlerts(appContext)
        }
    }

    /** Asks for new air times only when the watched shows change, not after every episode. */
    private suspend fun keepAlertsUpToDate() {
        watchlistRepository.entries
            .map { entries ->
                entries.filter { it.watchStatus == WatchStatus.WATCHING }.mapTo(HashSet()) { it.anilistId }
            }
            .distinctUntilChanged()
            .drop(1)
            .debounce(LIST_SETTLE_MS)
            .collect { if (canAlert()) NotificationScheduler.syncMasterSchedule(appContext, true) }
    }

    /** The widget shows the three shows watched last. Their air times are fetched while the phone is likely online. */
    private suspend fun keepAirTimesForWidget() {
        watchlistRepository.entries
            .map { entries ->
                entries.filter { it.watchStatus == WatchStatus.WATCHING }.take(WIDGET_SHOWS).mapTo(HashSet()) { it.anilistId }
            }
            .distinctUntilChanged()
            .debounce(LIST_SETTLE_MS)
            .collect { ids -> if (ids.isNotEmpty()) airedEpisodes.lastAired(ids) }
    }

    private suspend fun keepSuggestionsUpToDate() {
        var previous: Map<Int, ListEntryEntity>? = null
        watchlistRepository.entries.debounce(LIST_SETTLE_MS).collect { entries ->
            val before = previous
            previous = entries.associateBy { it.anilistId }
            if (before == null) return@collect
            val changes = entries.count { entry -> saysMoreAboutTaste(before[entry.anilistId], entry) }
            if (changes > 0) recommendationsRepository.recordWatchlistSignalMutation(entries, changes)
        }
    }

    private fun saysMoreAboutTaste(before: ListEntryEntity?, now: ListEntryEntity): Boolean {
        if (before == null) return true
        val isFinishedNow = before.watchStatus != WatchStatus.COMPLETED && now.watchStatus == WatchStatus.COMPLETED
        return isFinishedNow || (now.rating != null && now.rating != before.rating)
    }

    private suspend fun canAlert(): Boolean =
        notificationPreferencesStore.getSnapshot().notificationsEnabled &&
            CanonlyNotifier.hasNotificationPermission(appContext)

    private companion object {
        // Imports and first downloads change the list many times in a row. Wait until it settles.
        const val LIST_SETTLE_MS = 2_000L
        const val WIDGET_SHOWS = 3
    }
}
