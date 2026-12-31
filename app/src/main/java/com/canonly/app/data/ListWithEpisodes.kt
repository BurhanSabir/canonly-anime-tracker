package com.canonly.app.data

import com.canonly.app.data.jikan.EpisodeGuideRepository
import com.canonly.app.data.watchlist.ListEntryEntity
import com.canonly.app.data.watchlist.WatchlistRepository
import com.canonly.app.model.Episode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/** The user's list, with the ticks and the filler guides of only those shows that a screen needs. */
class ListWithEpisodes(
    val entries: List<ListEntryEntity>,
    val watchedNumbers: Map<Int, Set<Int>>,
    val guides: Map<Int, List<Episode>>
)

/**
 * Home and My list read the list through this. Loading the episodes of every show made each tick slower
 * as the list grew: with 500 shows it was more than 50,000 rows.
 */
@OptIn(ExperimentalCoroutinesApi::class)
fun observeListWithEpisodes(
    watchlistRepository: WatchlistRepository,
    guideRepository: EpisodeGuideRepository?,
    needsEpisodes: (ListEntryEntity) -> Boolean
): Flow<ListWithEpisodes> {
    fun idsIn(entries: List<ListEntryEntity>): Set<Int> =
        entries.filter(needsEpisodes).mapTo(HashSet()) { it.anilistId }

    val episodes = watchlistRepository.entries.map(::idsIn).distinctUntilChanged().flatMapLatest { ids ->
        combine(
            watchlistRepository.observeWatchedEpisodeNumbers(ids),
            guideRepository?.observeGuides(ids) ?: flowOf(emptyMap())
        ) { watched, guides -> Triple(ids, watched, guides) }
    }
    return combine(watchlistRepository.entries, episodes) { entries, (ids, watched, guides) ->
        // After a change the list can be here before the episodes. Wait for them, or a show that was just
        // moved to Watching would first show a wrong next episode.
        ListWithEpisodes(entries, watched, guides).takeIf { ids.containsAll(idsIn(entries)) }
    }.filterNotNull()
}
