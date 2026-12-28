package com.canonly.app.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.canonly.app.data.AnimeRepository
import com.canonly.app.data.ContentFilter
import com.canonly.app.data.jikan.EpisodeGuideRepository
import com.canonly.app.data.watchlist.AdvanceResult
import com.canonly.app.data.watchlist.ListEntryEntity
import com.canonly.app.data.watchlist.WatchedEpisodeEntity
import com.canonly.app.data.watchlist.WatchlistRepository
import com.canonly.app.data.watchlist.WatchlistUndoSnapshot
import com.canonly.app.data.watchlist.toWatchlistAnime
import com.canonly.app.data.watchlist.toWatchlistTarget
import com.canonly.app.model.Anime
import com.canonly.app.model.Episode
import com.canonly.app.model.WatchStatus
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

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

    private val tabFlow = MutableStateFlow(MyListTab.WATCHING)
    private val sortFlow = MutableStateFlow(MyListSort.RECENT)
    private val pendingCompletionFlow = MutableStateFlow<PendingCompletionPrompt?>(null)
    private val pendingRatingFlow = MutableStateFlow<PendingRatingPrompt?>(null)

    private val _events = MutableSharedFlow<ProgressSnackbarEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<ProgressSnackbarEvent> = _events.asSharedFlow()

    private val listDataFlow = combine(
        watchlistRepository.entries,
        watchlistRepository.allWatchedEpisodes,
        repository.animeCatalog,
        episodeGuideRepository?.watchlistGuidesByAnimeFlow ?: flowOf(emptyMap()),
        repository.cachedMaxAiredEpisodes
    ) { entries, watched, catalog, guides, maxAired -> ListData(entries, watched, catalog, guides, maxAired) }

    val uiState: StateFlow<MyListUiState> = combine(
        listDataFlow,
        combine(tabFlow, sortFlow) { tab, sort -> tab to sort },
        repository.preferences,
        combine(pendingCompletionFlow, pendingRatingFlow) { completion, rating -> completion to rating }
    ) { data, (tab, sort), prefs, (completion, rating) ->
        MyListUiState(
            isLoading = false,
            selectedTab = tab,
            sort = sort,
            shows = buildShows(data, tab, sort),
            countByTab = MyListTab.entries.associateWith { candidate ->
                data.entries.count { it.watchStatus == candidate.status }
            },
            skipFillerEnabled = prefs.skipFillerEnabled,
            pendingCompletion = completion,
            pendingRatingPrompt = rating
        )
    }.flowOn(computeContext)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MyListUiState())

    private fun buildShows(data: ListData, tab: MyListTab, sort: MyListSort): List<Anime> {
        val inTab = data.entries.filter { it.watchStatus == tab.status }
        val sorted = when (sort) {
            MyListSort.RECENT -> inTab.sortedByDescending { it.updatedAt }
            MyListSort.TITLE -> inTab.sortedBy { it.title.lowercase() }
            MyListSort.RATING -> inTab.sortedByDescending { it.rating ?: 0 }
        }
        val idsInTab = inTab.mapTo(HashSet()) { it.anilistId }
        val watchedByAnime = data.watched
            .filter { it.anilistId in idsInTab }
            .groupBy({ it.anilistId }, { it.episodeNumber })
        val sampleById = contentFilter.filterAnimeList(data.catalog)
            .filter { it.anilistId != null }
            .associateBy { it.anilistId }
        return sorted.map { entry ->
            val guide = data.guides[entry.anilistId].orEmpty()
            entry.toWatchlistAnime(
                watchedEpisodeNumbers = watchedByAnime[entry.anilistId].orEmpty().toSet(),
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
        val target = anime.toWatchlistTarget() ?: return
        viewModelScope.launch {
            val skipFiller = repository.preferences.value.skipFillerEnabled
            when (val result = watchlistRepository.advanceOneEpisode(target, skipFiller)) {
                is AdvanceResult.Success -> {
                    val skippedNote = if (result.skippedCount > 0) " · ${result.skippedCount} filler skipped" else ""
                    _events.tryEmit(
                        ProgressSnackbarEvent.Undoable(
                            message = "Marked Ep ${result.markedEpisode} watched$skippedNote",
                            snapshot = result.undoSnapshot
                        )
                    )
                    if (result.isLastEpisode) {
                        pendingCompletionFlow.value = PendingCompletionPrompt(target.anilistId, target.title)
                    }
                }
                is AdvanceResult.ReachedCap -> {
                    val message = if (result.isAiringCap) {
                        "Aired up to Ep ${result.capEpisode}"
                    } else {
                        "All ${result.capEpisode} episodes watched"
                    }
                    _events.tryEmit(ProgressSnackbarEvent.Info(message))
                }
            }
        }
    }

    fun undoProgress(snapshot: WatchlistUndoSnapshot) {
        viewModelScope.launch { watchlistRepository.undo(snapshot) }
    }

    fun confirmMarkCompleted() {
        val pending = pendingCompletionFlow.value ?: return
        pendingCompletionFlow.value = null
        viewModelScope.launch {
            val entry = watchlistRepository.entries.first().firstOrNull { it.anilistId == pending.anilistId } ?: return@launch
            watchlistRepository.markAsCompleted(pending.anilistId)
            pendingRatingFlow.value = PendingRatingPrompt(
                anilistId = pending.anilistId,
                title = pending.title,
                coverImageUrl = entry.coverImageUrl,
                accentColor = entry.accentColor,
                initialRating = entry.rating
            )
        }
    }

    fun dismissMarkCompleted() {
        pendingCompletionFlow.value = null
    }

    fun saveQuickRating(rating: Int) {
        val prompt = pendingRatingFlow.value ?: return
        pendingRatingFlow.value = null
        viewModelScope.launch { watchlistRepository.updateRating(prompt.anilistId, rating) }
    }

    fun skipQuickRating() {
        pendingRatingFlow.value = null
    }

    private class ListData(
        val entries: List<ListEntryEntity>,
        val watched: List<WatchedEpisodeEntity>,
        val catalog: List<Anime>,
        val guides: Map<Int, List<Episode>>,
        val maxAired: Map<Int, Int>
    )
}
