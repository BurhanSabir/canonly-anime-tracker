package com.canonly.app.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.canonly.app.data.AnimeRepository
import com.canonly.app.data.ContentFilter
import com.canonly.app.data.RecentSearchesStore
import com.canonly.app.data.anilist.AniListRateLimitException
import com.canonly.app.data.anilist.AniListSearchFilter
import com.canonly.app.data.jikan.EpisodeGuideRepository
import com.canonly.app.data.watchlist.ListEntryEntity
import com.canonly.app.data.watchlist.WatchlistRepository
import com.canonly.app.data.watchlist.resolveAniListIdOrNull
import com.canonly.app.data.watchlist.toWatchlistTarget
import com.canonly.app.model.Anime
import com.canonly.app.model.AppPreferences
import com.canonly.app.model.WatchStatus
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

enum class SearchFilterChip(
    val label: String,
    val apiFilter: AniListSearchFilter
) {
    ALL("All", AniListSearchFilter.ALL),
    TV("TV", AniListSearchFilter.TV),
    MOVIE("Movie", AniListSearchFilter.MOVIE),
    ACTION("Action", AniListSearchFilter.ACTION),
    ADVENTURE("Adventure", AniListSearchFilter.ADVENTURE),
    COMEDY("Comedy", AniListSearchFilter.COMEDY),
    DRAMA("Drama", AniListSearchFilter.DRAMA),
    FANTASY("Fantasy", AniListSearchFilter.FANTASY),
    MYSTERY("Mystery", AniListSearchFilter.MYSTERY),
    ROMANCE("Romance", AniListSearchFilter.ROMANCE),
    SCI_FI("Sci-Fi", AniListSearchFilter.SCI_FI),
    SLICE_OF_LIFE("Slice of Life", AniListSearchFilter.SLICE_OF_LIFE),
    SPORTS("Sports", AniListSearchFilter.SPORTS)
}

sealed interface SearchContentState {
    data object Loading : SearchContentState
    data class Success(
        val results: List<Anime>,
        val isTrending: Boolean,
        /** True while newer results are on the way. The old ones stay visible until then. */
        val isRefreshing: Boolean = false,
        /** The search that these results answer. The list starts from the top when it changes. */
        val searchKey: String = "",
        val hasMore: Boolean = false,
        val isLoadingMore: Boolean = false,
        val hasLoadMoreFailed: Boolean = false
    ) : SearchContentState
    data object Empty : SearchContentState
    data class Error(val message: String) : SearchContentState
}

data class SearchUiState(
    val query: String = "",
    val selectedChip: SearchFilterChip = SearchFilterChip.ALL,
    val contentState: SearchContentState = SearchContentState.Loading,
    val isNightMode: Boolean = false,
    val sheetState: WatchlistSheetState? = null,
    val pendingRatingPrompt: PendingRatingPrompt? = null,
    val recentSearches: List<String> = emptyList()
) {
    val isTrendingMode: Boolean
        get() = query.trim().isEmpty()
}

class SearchViewModel(
    private val repository: AnimeRepository,
    private val watchlistRepository: WatchlistRepository,
    private val contentFilter: ContentFilter,
    private val debounceMillis: Long = 400L,
    private val episodeGuideRepository: EpisodeGuideRepository? = null,
    private val recentSearchesStore: RecentSearchesStore = RecentSearchesStore(),
    computeContext: CoroutineContext = EmptyCoroutineContext
) : ViewModel() {

    private val queryFlow = MutableStateFlow("")
    private val chipFlow = MutableStateFlow(SearchFilterChip.ALL)
    private val retryTrigger = MutableStateFlow(0)
    private val actions = WatchlistActions(
        scope = viewModelScope,
        watchlistRepository = watchlistRepository,
        isSkipFillerOn = { repository.preferences.value.skipFillerEnabled }
    )
    // Carries how many results were on screen, so one scroll never loads two pages
    private val loadMoreRequests = MutableSharedFlow<Int>(extraBufferCapacity = 1)
    private var lastCompletedQuery: String = ""
    private var lastLoaded: LoadedSearch? = null

    @OptIn(ExperimentalCoroutinesApi::class)
    private val searchContentFlow: Flow<SearchContentState> =
        combine(queryFlow, chipFlow, retryTrigger) { query, chip, retry ->
            SearchKey(query.trim(), chip, retry)
        }.distinctUntilChanged().flatMapLatest(::searchContent)

    private fun searchContent(key: SearchKey): Flow<SearchContentState> = flow {
        // Coming back from a show page: keep all loaded pages, so the list stays where it was
        var loaded = lastLoaded?.takeIf { it.key == key } ?: run {
            val shouldDebounce = key.query.isNotEmpty() && key.query != lastCompletedQuery
            if (shouldDebounce && debounceMillis > 0L) {
                delay(debounceMillis)
            }
            // Keep the old results on screen, so the list does not flash while typing
            // Trending shows are not results, so they do not stay when a search starts
            val kept = lastLoaded?.content?.takeIf { !it.isTrending || key.query.isEmpty() }
            emit(kept?.copy(isRefreshing = true, hasMore = false) ?: SearchContentState.Loading)
            val first = loadPage(key, after = 0, shown = emptyList())
            lastCompletedQuery = key.query
            lastLoaded = null
            first.fold(
                onSuccess = { page ->
                    LoadedSearch(
                        key = key,
                        lastPage = page.number,
                        content = SearchContentState.Success(
                            results = page.items,
                            isTrending = key.query.isEmpty(),
                            searchKey = key.toString(),
                            hasMore = page.hasMore
                        )
                    )
                },
                onFailure = { error ->
                    val message = when (error) {
                        is AniListRateLimitException -> "Too many requests, try again in a moment"
                        else -> "No internet. Tap to retry"
                    }
                    emit(SearchContentState.Error(message))
                    return@flow
                }
            )
        }
        if (loaded.content.results.isEmpty()) {
            emit(SearchContentState.Empty)
            return@flow
        }
        lastLoaded = loaded
        emit(loaded.content)

        loadMoreRequests.collect { shownCount ->
            val content = loaded.content
            if (!content.hasMore || shownCount != content.results.size) return@collect
            emit(content.copy(isLoadingMore = true, hasLoadMoreFailed = false))
            loaded = loadPage(key, after = loaded.lastPage, shown = content.results).fold(
                onSuccess = { page ->
                    LoadedSearch(
                        key = key,
                        lastPage = page.number,
                        content = content.copy(
                            results = content.results + page.items,
                            hasMore = page.hasMore,
                            hasLoadMoreFailed = false
                        )
                    )
                },
                onFailure = { loaded.copy(content = content.copy(hasLoadMoreFailed = true)) }
            )
            lastLoaded = loaded
            emit(loaded.content)
        }
    }

    /** The next page that has something new. Pages can overlap when the order changes on AniList. */
    private suspend fun loadPage(key: SearchKey, after: Int, shown: List<Anime>): Result<LoadedPage> {
        val shownIds = shown.mapTo(HashSet()) { it.id }
        for (number in after + 1..after + MAX_PAGES_PER_REQUEST) {
            val page = repository.searchAnimePage(key.query, key.chip.apiFilter, number)
                .getOrElse { return Result.failure(it) }
            val newItems = contentFilter.filterAnimeList(page.items).filter { shownIds.add(it.id) }
            if (newItems.isNotEmpty() || !page.hasMore) {
                return Result.success(LoadedPage(newItems, number, page.hasMore))
            }
        }
        return Result.success(LoadedPage(emptyList(), after + MAX_PAGES_PER_REQUEST, hasMore = false))
    }

    /** The results, each with its filler guide when that is on this phone. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val contentWithGuidesFlow: Flow<SearchContentState> = searchContentFlow.flatMapLatest { content ->
        if (content !is SearchContentState.Success || episodeGuideRepository == null) return@flatMapLatest flowOf(content)
        val ids = content.results.mapNotNull { it.resolveAniListIdOrNull() }
        episodeGuideRepository.observeGuides(ids).map { guides ->
            content.copy(
                results = content.results.map { anime ->
                    val guide = guides[anime.resolveAniListIdOrNull()]
                    if (guide == null) anime else anime.copy(episodes = guide, isMalGuideSource = true)
                }
            )
        }
    }

    val uiState: StateFlow<SearchUiState> = combine(
        combine(contentWithGuidesFlow, watchlistRepository.entries) { content, entries ->
            content.withListStatus(entries) to entries
        },
        combine(repository.preferences, queryFlow, chipFlow, recentSearchesStore.searches, ::SearchInputs),
        actions.state
    ) { (content, entries), inputs, actionState ->
        SearchUiState(
            query = inputs.query,
            selectedChip = inputs.chip,
            contentState = content,
            isNightMode = inputs.preferences.isNightMode,
            sheetState = actionState.sheetWith(entries),
            pendingRatingPrompt = actionState.pendingRating,
            recentSearches = inputs.recent
        )
    }.flowOn(computeContext)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SearchUiState())

    private fun SearchContentState.withListStatus(entries: List<ListEntryEntity>): SearchContentState {
        if (this !is SearchContentState.Success) return this
        val entriesById = entries.associateBy { it.anilistId }
        return copy(
            results = results.map { anime ->
                val entry = entriesById[anime.resolveAniListIdOrNull()]
                anime.copy(
                    watchStatus = entry?.watchStatus ?: WatchStatus.NONE,
                    currentEpisode = entry?.currentEpisode ?: 0,
                    userRating = entry?.rating
                )
            }
        )
    }

    fun onQueryChange(newQuery: String) {
        queryFlow.value = newQuery
    }

    /** Remembers a search once the user acts on it, not on every letter. */
    fun rememberCurrentSearch() = recentSearchesStore.add(queryFlow.value)

    fun clearRecentSearches() = recentSearchesStore.clear()

    /** The end of the list is near. Also the "Try again" button below the list. */
    fun loadMore() {
        val content = uiState.value.contentState as? SearchContentState.Success ?: return
        if (content.hasMore && !content.isLoadingMore && !content.isRefreshing) {
            loadMoreRequests.tryEmit(content.results.size)
        }
    }

    private data class SearchKey(val query: String, val chip: SearchFilterChip, val retry: Int)

    private data class LoadedSearch(
        val key: SearchKey,
        val lastPage: Int,
        val content: SearchContentState.Success
    )

    private class LoadedPage(val items: List<Anime>, val number: Int, val hasMore: Boolean)

    private companion object {
        const val MAX_PAGES_PER_REQUEST = 3
    }

    private data class SearchInputs(
        val preferences: AppPreferences,
        val query: String,
        val chip: SearchFilterChip,
        val recent: List<String>
    )

    fun selectChip(chip: SearchFilterChip) {
        chipFlow.value = chip
    }

    fun retry() {
        retryTrigger.update { it + 1 }
    }

    fun openWatchlistSheet(anime: Anime) {
        actions.openSheet(anime.toWatchlistTarget() ?: return)
    }

    fun saveWatchlistSheet(status: WatchStatus, rating: Int?, episodeProgress: Int) =
        actions.saveSheet(status, rating, episodeProgress)
    fun requestRemoveFromSheet() = actions.requestRemove()
    fun confirmRemoveFromSheet() = actions.confirmRemove()
    fun dismissRemoveConfirm() = actions.dismissRemove()
    fun dismissWatchlistSheet() = actions.closeSheet()
    fun saveQuickRating(rating: Int) = actions.saveRating(rating)
    fun skipQuickRating() = actions.skipRating()

    fun toggleNightMode() = repository.toggleNightMode()
}
