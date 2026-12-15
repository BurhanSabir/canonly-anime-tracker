package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AnimeBlockedException
import com.example.data.AnimeRepository
import com.example.data.ContentFilter
import com.example.data.anilist.AniListRateLimitException
import com.example.data.anilist.AniListSearchFilter
import com.example.model.AiringDay
import com.example.model.Anime
import com.example.model.AppPreferences
import com.example.model.BotMessage
import com.example.model.Episode
import com.example.model.EpisodeType
import com.example.model.WatchOrderEntry
import com.example.model.WatchOrderKind
import com.example.model.WatchStatus
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// ============================================================================
// HOME VIEWMODEL
// ============================================================================

data class HomeUiState(
    val heroAnime: Anime? = null,
    val secondaryWatching: List<Anime> = emptyList(),
    val recommendations: List<Anime> = emptyList(),
    val airingPreviewDays: List<AiringDay> = emptyList(),
    val narutoFillerCount: Int = 91,
    val narutoHoursSaved: Int = 35,
    val preferences: AppPreferences = AppPreferences()
)

class HomeViewModel(
    private val repository: AnimeRepository,
    private val contentFilter: ContentFilter
) : ViewModel() {

    val uiState: StateFlow<HomeUiState> = combine(
        repository.animeCatalog,
        repository.airingWeek,
        repository.preferences
    ) { rawCatalog, airingDays, prefs ->
        val safeCatalog = contentFilter.filterAnimeList(rawCatalog)
        val allowedIds = safeCatalog.map { it.id }.toSet()
        val safeAiring = contentFilter.filterAiringSchedule(airingDays, allowedIds)

        val watching = safeCatalog.filter { it.watchStatus == WatchStatus.WATCHING && it.isCoreCatalog }
        val hero = watching.firstOrNull { it.id == "hunter_x_hunter" } ?: watching.firstOrNull()
        val secondary = watching.filter { it.id != hero?.id }.take(2)

        val recs = safeCatalog.filter {
            it.id in setOf("hunter_x_hunter", "steins_gate", "vinland_saga", "jujutsu_kaisen")
        }
        val previewDays = safeAiring.filter { it.isToday || it.id in setOf("fri", "sat", "sun") }
        val naruto = safeCatalog.firstOrNull { it.id == "naruto" }

        HomeUiState(
            heroAnime = hero,
            secondaryWatching = secondary,
            recommendations = recs,
            airingPreviewDays = previewDays,
            narutoFillerCount = naruto?.skippableCount ?: 91,
            narutoHoursSaved = naruto?.hoursSaved ?: 35,
            preferences = prefs
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    fun markNextEpisodeWatched(animeId: String) = repository.markNextEpisodeWatched(animeId)
    fun toggleSkipFiller() = repository.toggleSkipFiller()
    fun toggleAddToList(animeId: String) = repository.cycleWatchStatus(animeId)
    fun toggleNightMode() = repository.toggleNightMode()
}

// ============================================================================
// SEARCH VIEWMODEL (AniList Trending & 400ms Debounced Search via flatMapLatest)
// ============================================================================

enum class SearchFilterChip(
    val label: String,
    val apiFilter: AniListSearchFilter
) {
    ALL("All", AniListSearchFilter.ALL),
    TV("TV", AniListSearchFilter.TV),
    MOVIE("Movie", AniListSearchFilter.MOVIE),
    ACTION("Action", AniListSearchFilter.ACTION),
    ADVENTURE("Adventure", AniListSearchFilter.ADVENTURE)
}

sealed interface SearchContentState {
    data object Loading : SearchContentState
    data class Success(
        val results: List<Anime>,
        val isTrending: Boolean
    ) : SearchContentState
    data object Empty : SearchContentState
    data class Error(val message: String) : SearchContentState
}

data class SearchUiState(
    val query: String = "",
    val selectedChip: SearchFilterChip = SearchFilterChip.ALL,
    val contentState: SearchContentState = SearchContentState.Loading,
    val isNightMode: Boolean = false
) {
    val isTrendingMode: Boolean
        get() = query.trim().isEmpty()
}

class SearchViewModel(
    private val repository: AnimeRepository,
    private val contentFilter: ContentFilter,
    private val debounceMillis: Long = 400L
) : ViewModel() {

    private val queryFlow = MutableStateFlow("")
    private val chipFlow = MutableStateFlow(SearchFilterChip.ALL)
    private val retryTrigger = MutableStateFlow(0)
    private var lastCompletedQuery: String = ""

    @OptIn(ExperimentalCoroutinesApi::class)
    private val searchContentFlow: Flow<SearchContentState> =
        combine(queryFlow, chipFlow, retryTrigger) { query, chip, retry ->
            Triple(query, chip, retry)
        }.flatMapLatest { (query, chip, _) ->
            flow {
                val trimmed = query.trim()
                val shouldDebounce = trimmed.isNotEmpty() && trimmed != lastCompletedQuery
                if (shouldDebounce && debounceMillis > 0L) {
                    delay(debounceMillis)
                }
                emit(SearchContentState.Loading)
                val result = repository.searchAnime(trimmed, chip.apiFilter)
                lastCompletedQuery = trimmed
                result.fold(
                    onSuccess = { items ->
                        val safeItems = contentFilter.filterAnimeList(items)
                        if (safeItems.isEmpty()) {
                            emit(SearchContentState.Empty)
                        } else {
                            emit(
                                SearchContentState.Success(
                                    results = safeItems,
                                    isTrending = trimmed.isEmpty()
                                )
                            )
                        }
                    },
                    onFailure = { error ->
                        val message = when (error) {
                            is AniListRateLimitException -> "Too many requests, try again in a moment"
                            else -> "No internet. Tap to retry"
                        }
                        emit(SearchContentState.Error(message))
                    }
                )
            }
        }

    val uiState: StateFlow<SearchUiState> = combine(
        searchContentFlow,
        repository.preferences,
        queryFlow,
        chipFlow
    ) { content, prefs, query, chip ->
        SearchUiState(
            query = query,
            selectedChip = chip,
            contentState = content,
            isNightMode = prefs.isNightMode
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SearchUiState())

    fun onQueryChange(newQuery: String) {
        queryFlow.value = newQuery
    }

    fun selectChip(chip: SearchFilterChip) {
        chipFlow.value = chip
    }

    fun retry() {
        retryTrigger.update { it + 1 }
    }

    fun toggleNightMode() = repository.toggleNightMode()
}

// ============================================================================
// CALENDAR VIEWMODEL
// ============================================================================

data class CalendarUiState(
    val days: List<AiringDay> = emptyList(),
    val selectedDayId: String = "sun",
    val selectedDay: AiringDay? = null,
    val isNightMode: Boolean = false
)

class CalendarViewModel(
    private val repository: AnimeRepository,
    private val contentFilter: ContentFilter
) : ViewModel() {

    private val selectedDayIdFlow = MutableStateFlow("sun")

    val uiState: StateFlow<CalendarUiState> = combine(
        repository.animeCatalog,
        repository.airingWeek,
        repository.preferences,
        selectedDayIdFlow
    ) { rawCatalog, days, prefs, selectedId ->
        val safeCatalog = contentFilter.filterAnimeList(rawCatalog)
        val allowedIds = safeCatalog.map { it.id }.toSet()
        val safeDays = contentFilter.filterAiringSchedule(days, allowedIds)
        val currentDay = safeDays.firstOrNull { it.id == selectedId } ?: safeDays.lastOrNull()

        CalendarUiState(
            days = safeDays,
            selectedDayId = currentDay?.id ?: selectedId,
            selectedDay = currentDay,
            isNightMode = prefs.isNightMode
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CalendarUiState())

    fun selectDay(dayId: String) {
        selectedDayIdFlow.value = dayId
    }

    fun toggleReminder(entryId: String) = repository.toggleAiringReminder(entryId)
    fun toggleNightMode() = repository.toggleNightMode()
}

// ============================================================================
// ANIMEBOT VIEWMODEL
// ============================================================================

data class BotUiState(
    val messages: List<BotMessage> = emptyList(),
    val questionsRemaining: Int = 3,
    val draftInput: String = "",
    val addedAnimeIds: Set<String> = emptySet(),
    val isNightMode: Boolean = false
)

class BotViewModel(
    private val repository: AnimeRepository
) : ViewModel() {

    private val draftFlow = MutableStateFlow("")

    val uiState: StateFlow<BotUiState> = combine(
        repository.botMessages,
        repository.botQuestionsRemaining,
        repository.animeCatalog,
        repository.preferences,
        draftFlow
    ) { msgs, remaining, catalog, prefs, draft ->
        val inListIds = catalog
            .filter { it.watchStatus != WatchStatus.NONE }
            .map { it.id }
            .toSet()
        BotUiState(
            messages = msgs,
            questionsRemaining = remaining,
            draftInput = draft,
            addedAnimeIds = inListIds,
            isNightMode = prefs.isNightMode
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BotUiState())

    fun onDraftChange(value: String) {
        draftFlow.value = value
    }

    fun sendCurrentDraft() {
        val text = draftFlow.value.trim()
        if (text.isNotEmpty()) {
            repository.askAnimeBot(text)
            draftFlow.value = ""
        }
    }

    fun sendSuggestion(prompt: String) {
        repository.askAnimeBot(prompt)
    }

    fun addRecommendedAnime(animeId: String) {
        repository.addToWatchList(animeId)
    }

    fun toggleNightMode() = repository.toggleNightMode()
}

// ============================================================================
// PROFILE VIEWMODEL
// ============================================================================

enum class ProfileListTab(val label: String) {
    ALL("All"),
    WATCHING("Watching"),
    COMPLETED("Completed"),
    PLAN_TO_WATCH("Plan")
}

data class ProfileUiState(
    val selectedTab: ProfileListTab = ProfileListTab.ALL,
    val watchlistAnime: List<Anime> = emptyList(),
    val totalEpisodesWatched: Int = 0,
    val totalFillerSkipped: Int = 0,
    val totalHoursSaved: Int = 0,
    val preferences: AppPreferences = AppPreferences()
)

class ProfileViewModel(
    private val repository: AnimeRepository,
    private val contentFilter: ContentFilter
) : ViewModel() {

    private val tabFlow = MutableStateFlow(ProfileListTab.ALL)

    val uiState: StateFlow<ProfileUiState> = combine(
        repository.animeCatalog,
        repository.preferences,
        tabFlow
    ) { rawCatalog, prefs, tab ->
        val safeCatalog = contentFilter.filterAnimeList(rawCatalog)
        val tracked = safeCatalog.filter { it.watchStatus != WatchStatus.NONE }
        val filteredTab = when (tab) {
            ProfileListTab.ALL -> tracked
            ProfileListTab.WATCHING -> tracked.filter { it.watchStatus == WatchStatus.WATCHING }
            ProfileListTab.COMPLETED -> tracked.filter { it.watchStatus == WatchStatus.COMPLETED }
            ProfileListTab.PLAN_TO_WATCH -> tracked.filter { it.watchStatus == WatchStatus.PLAN_TO_WATCH }
        }
        val watchedEps = tracked.sumOf { it.watchedCount }
        val skippable = tracked.filter { it.watchStatus != WatchStatus.PLAN_TO_WATCH }.sumOf { it.skippableCount }
        val hoursSaved = (skippable * 23) / 60

        ProfileUiState(
            selectedTab = tab,
            watchlistAnime = filteredTab,
            totalEpisodesWatched = watchedEps,
            totalFillerSkipped = skippable,
            totalHoursSaved = hoursSaved,
            preferences = prefs
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProfileUiState())

    fun selectTab(tab: ProfileListTab) {
        tabFlow.value = tab
    }

    fun toggleNightMode() = repository.toggleNightMode()
    fun toggleSkipFiller() = repository.toggleSkipFiller()
    fun toggleHideEpisodeTitles() = repository.toggleHideEpisodeTitles()
}

// ============================================================================
// ANIME DETAIL VIEWMODEL
// ============================================================================

sealed interface EpisodeDisplayRow {
    data class SingleEpisode(
        val episode: Episode,
        val isUpNext: Boolean
    ) : EpisodeDisplayRow

    data class FoldedFillerBlock(
        val startNumber: Int,
        val endNumber: Int,
        val episodes: List<Episode>
    ) : EpisodeDisplayRow
}

data class AnimeDetailUiState(
    val anime: Anime? = null,
    val isLoading: Boolean = true,
    val isBlocked: Boolean = false,
    val errorMessage: String? = null,
    val displayRows: List<EpisodeDisplayRow> = emptyList(),
    val expandedBlockStarts: Set<Int> = emptySet(),
    val showFillerGuideDialog: Boolean = false,
    val preferences: AppPreferences = AppPreferences()
)

class AnimeDetailViewModel(
    private val animeId: String,
    private val repository: AnimeRepository,
    private val contentFilter: ContentFilter = ContentFilter()
) : ViewModel() {

    private val expandedBlocksFlow = MutableStateFlow<Set<Int>>(emptySet())
    private val showGuideDialogFlow = MutableStateFlow(false)
    private val isLoadingFlow = MutableStateFlow(true)
    private val isBlockedFlow = MutableStateFlow(false)
    private val errorMessageFlow = MutableStateFlow<String?>(null)

    init {
        refreshDetail()
    }

    fun refreshDetail() {
        viewModelScope.launch {
            isLoadingFlow.value = true
            isBlockedFlow.value = false
            errorMessageFlow.value = null
            val result = repository.fetchAnimeDetail(animeId)
            isLoadingFlow.value = false
            result.fold(
                onSuccess = { fetched ->
                    if (fetched != null && !contentFilter.isAllowed(fetched)) {
                        isBlockedFlow.value = true
                    }
                },
                onFailure = { error ->
                    when (error) {
                        is AnimeBlockedException -> isBlockedFlow.value = true
                        is AniListRateLimitException ->
                            errorMessageFlow.value = "Too many requests, try again in a moment"
                        else ->
                            errorMessageFlow.value = "No internet. Tap to retry"
                    }
                }
            )
        }
    }

    val uiState: StateFlow<AnimeDetailUiState> = combine(
        repository.observeAnime(animeId),
        repository.preferences,
        expandedBlocksFlow,
        showGuideDialogFlow,
        combine(isLoadingFlow, isBlockedFlow, errorMessageFlow) { loading, blocked, error ->
            Triple(loading, blocked, error)
        }
    ) { observedAnime, prefs, expandedStarts, showDialog, (loading, blocked, error) ->
        val failsFilter = observedAnime != null && !contentFilter.isAllowed(observedAnime)
        val effectiveBlocked = blocked || failsFilter
        val safeAnime = if (effectiveBlocked) null else observedAnime

        val rows = if (safeAnime != null && safeAnime.hasSampleFillerGuide) {
            buildEpisodeRows(
                anime = safeAnime,
                skipFillerEnabled = prefs.skipFillerEnabled,
                expandedStarts = expandedStarts
            )
        } else {
            emptyList()
        }

        AnimeDetailUiState(
            anime = safeAnime,
            isLoading = loading && !effectiveBlocked,
            isBlocked = effectiveBlocked,
            errorMessage = if (effectiveBlocked) null else error,
            displayRows = rows,
            expandedBlockStarts = expandedStarts,
            showFillerGuideDialog = showDialog,
            preferences = prefs
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AnimeDetailUiState())

    private fun buildEpisodeRows(
        anime: Anime,
        skipFillerEnabled: Boolean,
        expandedStarts: Set<Int>
    ): List<EpisodeDisplayRow> {
        val episodes = anime.episodes
        if (episodes.isEmpty()) return emptyList()

        val upNextNum = if (skipFillerEnabled) {
            anime.nextCanonEpisode?.number ?: anime.nextAnyEpisode?.number
        } else {
            anime.nextAnyEpisode?.number
        }

        if (!skipFillerEnabled) {
            return episodes.map { ep ->
                EpisodeDisplayRow.SingleEpisode(ep, isUpNext = ep.number == upNextNum)
            }
        }

        val rows = mutableListOf<EpisodeDisplayRow>()
        var idx = 0
        while (idx < episodes.size) {
            val ep = episodes[idx]
            if (ep.type == EpisodeType.CANON) {
                rows.add(EpisodeDisplayRow.SingleEpisode(ep, isUpNext = ep.number == upNextNum))
                idx++
            } else {
                var end = idx
                while (end + 1 < episodes.size && episodes[end + 1].type != EpisodeType.CANON) {
                    end++
                }
                val block = episodes.subList(idx, end + 1)
                val startNum = block.first().number
                if (startNum in expandedStarts) {
                    block.forEach { fillerEp ->
                        rows.add(EpisodeDisplayRow.SingleEpisode(fillerEp, isUpNext = false))
                    }
                } else {
                    rows.add(
                        EpisodeDisplayRow.FoldedFillerBlock(
                            startNumber = startNum,
                            endNumber = block.last().number,
                            episodes = block
                        )
                    )
                }
                idx = end + 1
            }
        }
        return rows
    }

    fun toggleEpisodeWatched(episodeNumber: Int) {
        repository.toggleEpisodeWatched(animeId, episodeNumber)
    }

    fun toggleBlockExpanded(startNumber: Int) {
        expandedBlocksFlow.update { current ->
            if (startNumber in current) current - startNumber else current + startNumber
        }
    }

    fun cycleWatchStatus() {
        repository.cycleWatchStatus(animeId)
    }

    fun showFillerGuideDialog() {
        showGuideDialogFlow.value = true
    }

    fun dismissFillerGuideDialog() {
        showGuideDialogFlow.value = false
    }

    fun askBotAboutAnime() {
        val title = uiState.value.anime?.title ?: return
        repository.askAnimeBot("Tell me the filler guide and watch order for $title")
    }

    fun toggleNightMode() = repository.toggleNightMode()
}

// ============================================================================
// WATCH ORDER VIEWMODEL
// ============================================================================

data class WatchOrderUiState(
    val anime: Anime? = null,
    val includeSideStories: Boolean = false,
    val visibleSteps: List<WatchOrderEntry> = emptyList(),
    val completedMainCount: Int = 0,
    val totalMainCount: Int = 0,
    val nextContinueLabel: String = "Continue",
    val isNightMode: Boolean = false
)

class WatchOrderViewModel(
    private val animeId: String,
    private val repository: AnimeRepository
) : ViewModel() {

    private val includeSideFlow = MutableStateFlow(false)

    val uiState: StateFlow<WatchOrderUiState> = combine(
        repository.observeAnime(animeId),
        repository.preferences,
        includeSideFlow
    ) { anime, prefs, includeSide ->
        val allSteps = anime?.watchOrder.orEmpty()
        val visible = if (includeSide) {
            allSteps
        } else {
            allSteps.filter { it.kind != WatchOrderKind.SIDE_STORY }
        }
        val mainSteps = allSteps.filter { it.kind == WatchOrderKind.MAIN }
        val completedMain = mainSteps.count { it.isCompleted }
        val currentOrNext = mainSteps.firstOrNull { it.isCurrent } ?: mainSteps.firstOrNull { !it.isCompleted }
        val continueText = if (currentOrNext != null) {
            "Continue: ${currentOrNext.title}"
        } else {
            "All main parts completed!"
        }

        WatchOrderUiState(
            anime = anime,
            includeSideStories = includeSide,
            visibleSteps = visible,
            completedMainCount = completedMain,
            totalMainCount = mainSteps.size,
            nextContinueLabel = continueText,
            isNightMode = prefs.isNightMode
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), WatchOrderUiState())

    fun setIncludeSideStories(include: Boolean) {
        includeSideFlow.value = include
    }

    fun toggleStep(stepId: String) {
        repository.toggleWatchOrderStep(animeId, stepId)
    }

    fun advanceNext() {
        repository.advanceWatchOrder(animeId)
    }

    fun toggleNightMode() = repository.toggleNightMode()
}
