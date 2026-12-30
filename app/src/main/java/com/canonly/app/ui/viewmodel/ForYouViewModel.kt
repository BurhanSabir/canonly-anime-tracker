package com.canonly.app.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.canonly.app.data.AnimeRepository
import com.canonly.app.data.anilist.DiscoveryState
import com.canonly.app.data.anilist.ForYouFetchState
import com.canonly.app.data.anilist.RecommendationEngine
import com.canonly.app.data.anilist.RecommendationsRepository
import com.canonly.app.data.watchlist.ListEntryEntity
import com.canonly.app.data.watchlist.WatchlistRepository
import com.canonly.app.data.watchlist.toWatchlistTarget
import com.canonly.app.model.Anime
import com.canonly.app.model.RecommendedAnimeItem
import com.canonly.app.model.WatchStatus
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ForYouUiState(
    val positiveWatchlistCount: Int = 0,
    val isNewUser: Boolean = true,
    val forYouItems: List<RecommendedAnimeItem> = emptyList(),
    val isForYouLoading: Boolean = false,
    val forYouErrorMessage: String? = null,
    val popularThisSeason: List<RecommendedAnimeItem> = emptyList(),
    val allTimeFavourites: List<RecommendedAnimeItem> = emptyList(),
    val isDiscoveryLoading: Boolean = false,
    val discoveryErrorMessage: String? = null,
    val isNightMode: Boolean = false,
    val sheetState: WatchlistSheetState? = null,
    val pendingRatingPrompt: PendingRatingPrompt? = null
)

class ForYouViewModel(
    private val repository: AnimeRepository,
    private val watchlistRepository: WatchlistRepository,
    private val recommendationsRepository: RecommendationsRepository,
    computeContext: CoroutineContext = EmptyCoroutineContext
) : ViewModel() {

    private val actions = WatchlistActions(
        scope = viewModelScope,
        watchlistRepository = watchlistRepository,
        isSkipFillerOn = { repository.preferences.value.skipFillerEnabled }
    )

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events: SharedFlow<String> = _events.asSharedFlow()

    init {
        viewModelScope.launch {
            watchlistRepository.entries.collect { entries ->
                val positiveCount = RecommendationEngine.countPositiveWatchlistEntries(entries)
                if (positiveCount >= RecommendationEngine.MIN_POSITIVE_ENTRIES_FOR_FOR_YOU) {
                    recommendationsRepository.ensureForYouFresh(entries)
                } else {
                    recommendationsRepository.ensureDiscoveryLoaded()
                }
            }
        }
    }

    val uiState: StateFlow<ForYouUiState> = combine(
        combine(
            watchlistRepository.entries,
            recommendationsRepository.observeForYouItems(watchlistRepository.entries),
            recommendationsRepository.forYouFetchState,
            recommendationsRepository.observeDiscoveryState(watchlistRepository.entries),
            ::ForYouSourceData
        ),
        repository.preferences,
        actions.state
    ) { source, prefs, actionState ->
        val positiveCount = RecommendationEngine.countPositiveWatchlistEntries(source.entries)
        val isNewUser = positiveCount < RecommendationEngine.MIN_POSITIVE_ENTRIES_FOR_FOR_YOU
        ForYouUiState(
            positiveWatchlistCount = positiveCount,
            isNewUser = isNewUser,
            forYouItems = source.forYouItems,
            isForYouLoading = source.fetchState.isLoading && source.forYouItems.isEmpty(),
            forYouErrorMessage = if (source.forYouItems.isEmpty()) source.fetchState.errorMessage else null,
            popularThisSeason = source.discovery.popularThisSeason,
            allTimeFavourites = source.discovery.allTimeFavourites,
            isDiscoveryLoading = source.discovery.isLoading &&
                source.discovery.popularThisSeason.isEmpty() &&
                source.discovery.allTimeFavourites.isEmpty(),
            discoveryErrorMessage = if (
                source.discovery.popularThisSeason.isEmpty() &&
                source.discovery.allTimeFavourites.isEmpty()
            ) {
                source.discovery.errorMessage
            } else {
                null
            },
            isNightMode = prefs.isNightMode,
            sheetState = actionState.sheetWith(source.entries),
            pendingRatingPrompt = actionState.pendingRating
        )
    }.flowOn(computeContext)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ForYouUiState())

    fun refresh() {
        viewModelScope.launch {
            val entries = watchlistRepository.getEntries()
            val positiveCount = RecommendationEngine.countPositiveWatchlistEntries(entries)
            if (positiveCount >= RecommendationEngine.MIN_POSITIVE_ENTRIES_FOR_FOR_YOU) {
                recommendationsRepository.ensureForYouFresh(entries, force = true)
            } else {
                recommendationsRepository.ensureDiscoveryLoaded(force = true)
            }
        }
    }

    fun dismissNotInterested(anilistId: Int) {
        viewModelScope.launch {
            recommendationsRepository.markNotInterested(anilistId)
            _events.tryEmit("Hidden from For You")
        }
    }

    fun openWatchlistSheet(anime: Anime) {
        actions.openSheet(anime.toWatchlistTarget() ?: return)
    }

    fun saveWatchlistSheet(status: WatchStatus, rating: Int?, episodeProgress: Int) =
        actions.saveSheet(status, rating, episodeProgress) { target ->
            _events.tryEmit("Added ${target.title} to ${status.label}")
        }
    fun requestRemoveFromSheet() = actions.requestRemove()
    fun confirmRemoveFromSheet() = actions.confirmRemove()
    fun dismissRemoveConfirm() = actions.dismissRemove()
    fun dismissWatchlistSheet() = actions.closeSheet()
    fun skipQuickRating() = actions.skipRating()
    fun saveQuickRating(rating: Int) = actions.saveRating(rating) { prompt ->
        _events.tryEmit("Saved $rating/10 for ${prompt.title}")
    }

    fun toggleNightMode() = repository.toggleNightMode()

    private class ForYouSourceData(
        val entries: List<ListEntryEntity>,
        val forYouItems: List<RecommendedAnimeItem>,
        val fetchState: ForYouFetchState,
        val discovery: DiscoveryState
    )
}
