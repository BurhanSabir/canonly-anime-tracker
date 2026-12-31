package com.canonly.app.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.canonly.app.data.AnimeRepository
import com.canonly.app.data.ContentFilter
import com.canonly.app.data.ListWithEpisodes
import com.canonly.app.data.jikan.EpisodeGuideRepository
import com.canonly.app.data.observeListWithEpisodes
import com.canonly.app.data.watchlist.ListEntryEntity
import com.canonly.app.data.watchlist.WatchlistRepository
import com.canonly.app.data.watchlist.WatchlistUndoSnapshot
import com.canonly.app.data.watchlist.toWatchlistAnime
import com.canonly.app.data.watchlist.toWatchlistTarget
import com.canonly.app.model.Anime
import com.canonly.app.model.WatchStatus
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

enum class MyListTab(val label: String, val status: WatchStatus) {
    WATCHING("Watching", WatchStatus.WATCHING),
    PLAN_TO_WATCH("Plan to Watch", WatchStatus.PLAN_TO_WATCH),
    COMPLETED("Completed", WatchStatus.COMPLETED),
    ON_HOLD("On Hold", WatchStatus.ON_HOLD),
    DROPPED("Dropped", WatchStatus.DROPPED)
}

enum class MyListSort(val label: String) {
    RECENT("Last updated"),
    TITLE("Name (A to Z)"),
    RATING("My rating")
}

data class MyListUiState(
    val isLoading: Boolean = true,
    val selectedTab: MyListTab = MyListTab.WATCHING,
    val sort: MyListSort = MyListSort.RECENT,
    val shows: List<Anime> = emptyList(),
    val countByTab: Map<MyListTab, Int> = emptyMap(),
    val skipFillerEnabled: Boolean = true,
    val pendingCompletion: PendingCompletionPrompt? = null,
    val pendingRatingPrompt: PendingRatingPrompt? = null
) {
    val totalCount: Int get() = countByTab.values.sum()
}

class MyListViewModel(
    private val repository: AnimeRepository,
    private val watchlistRepository: WatchlistRepository,
    private val contentFilter: ContentFilter,
    episodeGuideRepository: EpisodeGuideRepository? = null,
    computeContext: CoroutineContext = EmptyCoroutineContext
) : ViewModel() {

    private val _events = MutableSharedFlow<ProgressSnackbarEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<ProgressSnackbarEvent> = _events.asSharedFlow()

    private val actions = WatchlistActions(
        scope = viewModelScope,
        watchlistRepository = watchlistRepository,
        isSkipFillerOn = { repository.preferences.value.skipFillerEnabled },
        showMessage = { _events.tryEmit(it) }
    )

    private val tabFlow = MutableStateFlow(MyListTab.WATCHING)
    private val sortFlow = MutableStateFlow(MyListSort.RECENT)

    /** Only the shows of the open tab are read with their episodes, and only those that need them. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val tabDataFlow: Flow<TabData> = combine(
        tabFlow.flatMapLatest { tab ->
            observeListWithEpisodes(watchlistRepository, episodeGuideRepository) { entry ->
                entry.watchStatus == tab.status && !entry.needsOnlyItsTotal
            }.map { list -> tab to list }
        },
        repository.animeCatalog,
        repository.cachedMaxAiredEpisodes
    ) { (tab, list), catalog, maxAired -> TabData(tab, list, catalog, maxAired) }

    val uiState: StateFlow<MyListUiState> = combine(
        combine(tabDataFlow, sortFlow) { data, sort -> Triple(data, sort, buildShows(data, sort)) },
        repository.preferences,
        actions.state
    ) { (data, sort, shows), prefs, actionState ->
        MyListUiState(
            isLoading = false,
            selectedTab = data.tab,
            sort = sort,
            shows = shows,
            countByTab = MyListTab.entries.associateWith { candidate ->
                data.list.entries.count { it.watchStatus == candidate.status }
            },
            skipFillerEnabled = prefs.skipFillerEnabled,
            pendingCompletion = actionState.pendingCompletion,
            pendingRatingPrompt = actionState.pendingRating
        )
    }.flowOn(computeContext)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MyListUiState())

    /** Such a cover says "24 episodes" and nothing else, so its episodes are not needed. */
    private val ListEntryEntity.needsOnlyItsTotal: Boolean
        get() = (totalEpisodes ?: 0) > 0 &&
            watchStatus != WatchStatus.WATCHING &&
            (watchStatus == WatchStatus.COMPLETED || currentEpisode == 0)

    private fun buildShows(data: TabData, sort: MyListSort): List<Anime> {
        val inTab = data.list.entries.filter { it.watchStatus == data.tab.status }
        val sorted = when (sort) {
            MyListSort.RECENT -> inTab // The list already has the newest change first
            MyListSort.TITLE -> inTab.sortedBy { it.title.lowercase() }
            MyListSort.RATING -> inTab.sortedByDescending { it.rating ?: 0 }
        }
        val sampleById = contentFilter.filterAnimeList(data.catalog)
            .filter { it.anilistId != null }
            .associateBy { it.anilistId }
        return sorted.map { entry ->
            val guide = data.list.guides[entry.anilistId].orEmpty()
            entry.toWatchlistAnime(
                watchedEpisodeNumbers = data.list.watchedNumbers[entry.anilistId].orEmpty(),
                sampleBase = sampleById[entry.anilistId],
                maxAiredEpisode = data.maxAired[entry.anilistId],
                guideEpisodes = guide,
                isMalGuideSource = guide.isNotEmpty()
            )
        }
    }

    fun selectTab(tab: MyListTab) {
        tabFlow.value = tab
    }

    fun selectSort(sort: MyListSort) {
        sortFlow.value = sort
    }

    fun markNextEpisodeWatched(anime: Anime) {
        actions.markNextEpisode(anime.toWatchlistTarget() ?: return)
    }

    fun undoProgress(snapshot: WatchlistUndoSnapshot) = actions.undo(snapshot)
    fun confirmMarkCompleted() = actions.confirmCompletion()
    fun dismissMarkCompleted() = actions.dismissCompletion()
    fun saveQuickRating(rating: Int) = actions.saveRating(rating)
    fun skipQuickRating() = actions.skipRating()

    private class TabData(
        val tab: MyListTab,
        val list: ListWithEpisodes,
        val catalog: List<Anime>,
        val maxAired: Map<Int, Int>
    )
}
