package com.canonly.app.data.watchlist

import androidx.compose.ui.graphics.toArgb
import com.canonly.app.data.ContentFilter
import com.canonly.app.data.anilist.AniListDataSource
import com.canonly.app.data.anilist.AniListTextUtils
import java.io.IOException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * A show can be added before AniList has answered, on a slow connection. It then has no cover. This
 * finds such shows in the list and gets their details, also for lists from an older app version.
 */
class WatchlistDetailsRepair(
    private val remoteDataSource: AniListDataSource,
    private val watchlistRepository: WatchlistRepository,
    private val contentFilter: ContentFilter = ContentFilter()
) {
    /** Runs for as long as the app does. */
    suspend fun watch() {
        watchlistRepository.entries
            .map { entries ->
                entries.filter { !it.isDeleted && it.coverImageUrl.isNullOrBlank() }.map { it.anilistId }.sorted()
            }
            .distinctUntilChanged()
            .conflate()
            .collect { ids ->
                if (ids.isEmpty()) return@collect
                for (wait in RETRY_WAITS_MS) {
                    delay(wait)
                    try {
                        repair(ids)
                        return@collect
                    } catch (_: IOException) {
                        // Offline or too many requests: try again after the next wait
                    }
                }
            }
    }

    suspend fun repair(ids: List<Int>) {
        remoteDataSource.fetchMediaByIdsBatch(ids).filter { contentFilter.isAllowed(it) }.forEach { media ->
            val cover = media.coverImage?.extraLarge ?: media.coverImage?.large ?: return@forEach
            val title = media.title?.english?.takeIf { it.isNotBlank() }
                ?: media.title?.romaji?.takeIf { it.isNotBlank() }
                ?: return@forEach
            watchlistRepository.completeDetails(
                anilistId = media.id,
                title = title,
                coverImageUrl = cover,
                accentColor = AniListTextUtils.parseAniListColor(media.coverImage?.color, media.id)
                    .toArgb().toLong() and 0xFFFFFFFFL,
                totalEpisodes = media.episodes
            )
        }
    }

    private companion object {
        val RETRY_WAITS_MS = listOf(500L, 15_000L, 60_000L)
    }
}
