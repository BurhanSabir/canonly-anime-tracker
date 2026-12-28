package com.canonly.app.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.canonly.app.data.CanonlyContainer
import com.canonly.app.data.jikan.EpisodeGuideRepository
import com.canonly.app.data.watchlist.AdvanceResult
import com.canonly.app.data.watchlist.WatchlistDao
import com.canonly.app.data.watchlist.WatchlistRepository
import com.canonly.app.data.watchlist.WatchlistTarget
import com.canonly.app.ui.theme.AnimeAccentColors
import androidx.compose.ui.graphics.toArgb
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MarkWatchedNotificationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != CanonlyNotifier.ACTION_MARK_WATCHED) return
        val anilistId = intent.getIntExtra(CanonlyNotifier.EXTRA_ANILIST_ID, -1)
        val title = intent.getStringExtra(CanonlyNotifier.EXTRA_ANIME_TITLE).orEmpty()
        val episodeNumber = intent.getIntExtra(CanonlyNotifier.EXTRA_EPISODE_NUMBER, -1)
        val notificationId = intent.getIntExtra(CanonlyNotifier.EXTRA_NOTIFICATION_ID, -1)
        if (anilistId <= 0) return

        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                CanonlyContainer.init(appContext)
                val skipFiller = CanonlyContainer.preferencesStore?.preferencesFlow?.first()
                    ?.skipFillerEnabled
                    ?: CanonlyContainer.repository.preferences.value.skipFillerEnabled

                MarkWatchedActionHandler.markEpisodeWatchedFromNotification(
                    anilistId = anilistId,
                    fallbackTitle = title,
                    notifiedEpisode = episodeNumber,
                    skipFillerEnabled = skipFiller,
                    dao = CanonlyContainer.watchlistDao,
                    watchlistRepository = CanonlyContainer.watchlistRepository,
                    episodeGuideRepository = CanonlyContainer.episodeGuideRepository
                )
            } finally {
                CanonlyNotifier.dismissNotification(appContext, notificationId)
                pendingResult.finish()
            }
        }
    }
}

object MarkWatchedActionHandler {
    suspend fun markEpisodeWatchedFromNotification(
        anilistId: Int,
        fallbackTitle: String,
        notifiedEpisode: Int,
        skipFillerEnabled: Boolean,
        dao: WatchlistDao,
        watchlistRepository: WatchlistRepository,
        episodeGuideRepository: EpisodeGuideRepository? = null
    ): AdvanceResult? {
        val existing = dao.getEntry(anilistId)?.takeIf { !it.isDeleted }
        val guide = episodeGuideRepository?.getMergedGuideEpisodes(anilistId).orEmpty()
        val effectiveCap = notifiedEpisode.takeIf { it > 0 }
        val target = WatchlistTarget(
            anilistId = anilistId,
            title = existing?.title ?: fallbackTitle.ifBlank { "Anime #$anilistId" },
            coverImageUrl = existing?.coverImageUrl,
            accentColor = existing?.accentColor ?: AnimeAccentColors.JujutsuKaisen.value.toLong().let {
                AnimeAccentColors.JujutsuKaisen.toArgb().toLong() and 0xFFFFFFFFL
            },
            totalEpisodes = existing?.totalEpisodes,
            maxAiredEpisode = effectiveCap,
            guideEpisodes = guide
        )
        // The button names one episode ("Mark Episode 12 watched"), so mark exactly up to that one.
        if (notifiedEpisode > 0) {
            val marked = watchlistRepository.markEpisodesUpTo(target, notifiedEpisode, skipFillerEnabled)
            return AdvanceResult.Success(
                markedEpisode = marked.markedUpTo,
                skippedCount = marked.skippedCount,
                isLastEpisode = marked.isLastEpisode,
                undoSnapshot = marked.undoSnapshot
            )
        }
        return watchlistRepository.advanceOneEpisode(
            target = target,
            skipFillerEnabled = skipFillerEnabled
        )
    }
}
