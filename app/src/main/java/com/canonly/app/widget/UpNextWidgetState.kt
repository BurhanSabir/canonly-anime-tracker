package com.canonly.app.widget

import androidx.compose.ui.graphics.Color
import com.canonly.app.ui.theme.readableInk
import androidx.compose.ui.graphics.toArgb
import com.canonly.app.data.AniListRepository
import com.canonly.app.data.anilist.AniListTextUtils
import com.canonly.app.data.jikan.EpisodeGuideRepository
import com.canonly.app.data.watchlist.AdvanceResult
import com.canonly.app.data.watchlist.ListEntryEntity
import com.canonly.app.data.watchlist.WatchlistDao
import com.canonly.app.data.watchlist.WatchlistRepository
import com.canonly.app.data.watchlist.WatchlistTarget
import com.canonly.app.model.Episode
import com.canonly.app.model.EpisodeType
import com.canonly.app.model.WatchStatus
import com.canonly.app.model.findNextEpisodeNumber
import com.canonly.app.model.lowerEpisodeLimit
import com.canonly.app.data.watchlist.upToTotal

data class WidgetWatchingItem(
    val anilistId: Int,
    val canonicalAnimeId: String,
    val title: String,
    val monogram: String,
    val accentColorInt: Int,
    val inkColorInt: Int,
    val nextEpisodeNumber: Int?,
    val episodeBadgeLabel: String
)

data class UpNextWidgetState(
    val hero: WidgetWatchingItem? = null,
    val nextTwo: List<WidgetWatchingItem> = emptyList()
) {
    val isEmpty: Boolean get() = hero == null
}

object UpNextWidgetStateBuilder {

    suspend fun load(
        dao: WatchlistDao,
        skipFillerEnabled: Boolean,
        lastAiredProvider: suspend (List<Int>) -> Map<Int, Int> = { emptyMap() },
        guideProvider: suspend (Int) -> List<Episode>
    ): UpNextWidgetState {
        val watchingEntries = dao.getActiveEntries()
            .filter { it.watchStatus == WatchStatus.WATCHING }
            .take(3)

        if (watchingEntries.isEmpty()) {
            return UpNextWidgetState()
        }

        val lastAired = lastAiredProvider(watchingEntries.map { it.anilistId })
        val items = watchingEntries.map { entry ->
            val watchedSet = dao.getWatchedEpisodes(entry.anilistId)
                .mapTo(HashSet()) { it.episodeNumber }
            val guide = guideProvider(entry.anilistId)
            buildItem(
                entry = entry,
                watchedSet = watchedSet,
                guide = guide,
                skipFillerEnabled = skipFillerEnabled,
                lastAired = lastAired[entry.anilistId]
            )
        }

        return UpNextWidgetState(
            hero = items.firstOrNull(),
            nextTwo = items.drop(1).take(2)
        )
    }

    fun buildItem(
        entry: ListEntryEntity,
        watchedSet: Set<Int>,
        guide: List<Episode>,
        skipFillerEnabled: Boolean,
        lastAired: Int? = null
    ): WidgetWatchingItem {
        val accentColor = Color(entry.accentColor.toInt())
        val inkColor = accentColor.readableInk()

        // Never offer an episode that is not out yet
        val limit = lowerEpisodeLimit(entry.totalEpisodes?.takeIf { it > 0 }, lastAired)
        val nextEp: Episode?
        val nextNum: Int?
        if (guide.isNotEmpty()) {
            nextNum = findNextEpisodeNumber(
                guide = guide.upToTotal(entry.totalEpisodes),
                isWatched = { it.number in watchedSet },
                currentEpisode = entry.currentEpisode,
                limit = limit,
                skipFiller = skipFillerEnabled
            )
            nextEp = guide.firstOrNull { it.number == nextNum }
        } else {
            nextEp = null
            val candidate = entry.currentEpisode + 1
            nextNum = if (limit != null && candidate > limit) null else candidate
        }

        val badgeLabel = when {
            nextEp == null && nextNum == null -> "Up to date"
            nextEp?.type == EpisodeType.FILLER -> "Filler"
            nextEp?.type == EpisodeType.RECAP -> "Recap"
            nextEp?.type == EpisodeType.CANON -> "Canon"
            else -> "Up next" // No filler guide for this show, so do not claim it is canon
        }

        return WidgetWatchingItem(
            anilistId = entry.anilistId,
            canonicalAnimeId = AniListRepository.canonicalIdForAniList(entry.anilistId),
            title = entry.title,
            monogram = AniListTextUtils.buildMonogram(entry.title),
            accentColorInt = accentColor.toArgb(),
            inkColorInt = inkColor.toArgb(),
            nextEpisodeNumber = nextNum,
            episodeBadgeLabel = badgeLabel
        )
    }
}

object WidgetMarkWatchedHandler {
    suspend fun markNextWatched(
        anilistId: Int,
        skipFillerEnabled: Boolean,
        dao: WatchlistDao,
        watchlistRepository: WatchlistRepository,
        episodeGuideRepository: EpisodeGuideRepository? = null,
        lastAired: Int? = null,
        coreGuideProvider: (Int) -> List<Episode> = { emptyList() }
    ): AdvanceResult? {
        val existing = dao.getEntry(anilistId)?.takeIf { !it.isDeleted } ?: return null
        val guide = episodeGuideRepository?.getMergedGuideEpisodes(anilistId).orEmpty()
            .ifEmpty { coreGuideProvider(anilistId) }

        val target = WatchlistTarget(
            anilistId = anilistId,
            title = existing.title,
            coverImageUrl = existing.coverImageUrl,
            accentColor = existing.accentColor,
            totalEpisodes = existing.totalEpisodes,
            maxAiredEpisode = lastAired ?: existing.totalEpisodes,
            guideEpisodes = guide
        )

        val result = watchlistRepository.advanceOneEpisode(
            target = target,
            skipFillerEnabled = skipFillerEnabled
        )

        if (result is AdvanceResult.Success && result.isLastEpisode) {
            watchlistRepository.markAsCompleted(anilistId)
        } else if (result is AdvanceResult.ReachedCap && !result.isAiringCap && existing.watchStatus == WatchStatus.WATCHING) {
            watchlistRepository.markAsCompleted(anilistId)
        }

        return result
    }
}
