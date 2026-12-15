package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AnimeBlockedException
import com.example.data.AnimeRepository
import com.example.data.ContentFilter
import com.example.data.anilist.AniListRateLimitException
import com.example.data.anilist.AniListSearchFilter
import com.example.data.watchlist.AdvanceResult
import com.example.data.watchlist.ListEntryEntity
import com.example.data.watchlist.WatchlistRepository
import com.example.data.watchlist.WatchlistTarget
import com.example.data.watchlist.WatchlistUndoSnapshot
import com.example.data.watchlist.resolveAniListIdOrNull
import com.example.data.watchlist.toWatchlistAnime
import com.example.data.watchlist.toWatchlistTarget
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
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// ============================================================================
// SHARED WATCHLIST SHEET & SNACKBAR MODELS
// ============================================================================

data class WatchlistSheetState(
    val target: WatchlistTarget,
    val existingEntry: ListEntryEntity? = null,
    val showRemoveConfirm: Boolean = false
)

data class PendingCompletionPrompt(
    val anilistId: Int,
    val title: String
)

sealed interface ProgressSnackbarEvent {
    data class Undoable(
        val message: String,
        val snapshot: WatchlistUndoSnapshot
    ) : ProgressSnackbarEvent

    data class Info(val message: String) : ProgressSnackbarEvent
}

// ============================================================================
// HOME VIEWMODEL (Room-driven Up Next & Secondary Watching + Sample Strips)
// ============================================================================

data class HomeUiState(
    val heroAnime: Anime? = null,
    val secondaryWatching: List<Anime> = emptyList(),
    val isListEmpty: Boolean = true,
    val hasAnyWatchlistEntries: Boolean = false,
    val recommendations: List<Anime> = emptyList(),
    val airingPreviewDays: List<AiringDay> = emptyList(),
    val narutoFillerCount: Int = 91,
    val narutoHoursSaved: Int = 35,
    val preferences: AppPreferences = AppPreferences(),
    val sheetState: WatchlistSheetState? = null,
    val pendingCompletion: PendingCompletionPrompt? = null
)

class HomeViewModel(
    private val repository: AnimeRepository,
    private val watchlistRepository: WatchlistRepository,
    private val contentFilter: ContentFilter
) : ViewModel() {

    private val sheetTargetFlow = MutableStateFlow<WatchlistTarget?>(null)
    private val showRemoveConfirmFlow = MutableStateFlow(false)
    private val pendingCompletionFlow = MutableStateFlow<PendingCompletionPrompt?>(null)

    private val _events = MutableSharedFlow<ProgressSnackbarEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<ProgressSnackbarEvent> = _events.asSharedFlow()

    val uiState: StateFlow<HomeUiState> = combine(
        combine(
            watchlistRepository.entries,
            watchlistRepository.allWatchedEpisodes,
            repository.animeCatalog
        ) { entries, watched, catalog ->
            Triple(entries, watched, catalog)
        },
        combine(
            repository.airingWeek,
            repository.preferences,
            repository.cachedMaxAiredEpisodes
        ) { airingDays, prefs, maxAiredMap ->
            Triple(airingDays, prefs, maxAiredMap)
        },
        combine(
            sheetTargetFlow,
            showRemoveConfirmFlow,
            pendingCompletionFlow
        ) { sheetTarget, showRemove, completion ->
            Triple(sheetTarget, showRemove, completion)
        }
    ) { (entries, watchedEpisodes, rawCatalog), (airingDays, prefs, maxAiredMap), (sheetTarget, showRemove, completion) ->
        val safeCatalog = contentFilter.filterAnimeList(rawCatalog)
        val allowedIds = safeCatalog.map { it.id }.toSet()
        val safeAiring = contentFilter.filterAiringSchedule(airingDays, allowedIds)

        val entriesByAniId = entries.associateBy { it.anilistId }
        val watchedByAnime = watchedEpisodes.groupBy(
            keySelector = { it.anilistId },
            valueTransform = { it.episodeNumber }
        ).mapValues { (_, eps) -> eps.toSet() }
        val sampleByAniId = safeCatalog.mapNotNull { anime ->
            anime.anilistId?.let { id -> id to anime }
        }.toMap()

        // Room entries are ordered by updatedAt DESC -> first Watching is the most recently updated
        val watchingAnime = entries
            .filter { it.watchStatus == WatchStatus.WATCHING }
            .map { entry ->
                entry.toWatchlistAnime(
                    watchedEpisodeNumbers = watchedByAnime[entry.anilistId].orEmpty(),
                    sampleBase = sampleByAniId[entry.anilistId],
                    maxAiredEpisode = maxAiredMap[entry.anilistId]
                )
            }

        val hero = watchingAnime.firstOrNull()
        val secondary = watchingAnime.drop(1)

        val recs = safeCatalog
            .filter { it.id in setOf("hunter_x_hunter", "steins_gate", "vinland_saga", "jujutsu_kaisen") }
            .map { rec ->
                val matchedEntry = rec.anilistId?.let { entriesByAniId[it] }
                if (matchedEntry != null) {
                    rec.copy(
                        watchStatus = matchedEntry.watchStatus,
                        currentEpisode = matchedEntry.currentEpisode,
                        userRating = matchedEntry.rating
                    )
                } else {
                    rec
                }
            }

        val previewDays = safeAiring.filter { it.isToday || it.id in setOf("fri", "sat", "sun") }
        val naruto = safeCatalog.firstOrNull { it.id == "naruto" }

        val activeSheet = sheetTarget?.let { target ->
            WatchlistSheetState(
                target = target,
                existingEntry = entriesByAniId[target.anilistId],
                showRemoveConfirm = showRemove
            )
        }

        HomeUiState(
            heroAnime = hero,
            secondaryWatching = secondary,
            isListEmpty = entries.isEmpty(),
            hasAnyWatchlistEntries = entries.isNotEmpty(),
            recommendations = recs,
            airingPreviewDays = previewDays,
            narutoFillerCount = naruto?.skippableCount ?: 91,
            narutoHoursSaved = naruto?.hoursSaved ?: 35,
            preferences = prefs,
            sheetState = activeSheet,
            pendingCompletion = completion
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    fun markNextEpisodeWatched(anime: Anime) {
        val target = anime.toWatchlistTarget() ?: return
        val skipFiller = uiState.value.preferences.skipFillerEnabled
        viewModelScope.launch {
            when (val result = watchlistRepository.advanceOneEpisode(target, skipFiller)) {
                is AdvanceResult.Success -> {
                    val skippedNote = if (result.skippedCount > 0) {
                        " · ${result.skippedCount} filler skipped"
                    } else {
                        ""
                    }
                    _events.tryEmit(
                        ProgressSnackbarEvent.Undoable(
                            message = "Marked Ep ${result.markedEpisode} watched$skippedNote",
                            snapshot = result.undoSnapshot
                        )
                    )
                    if (result.isLastEpisode) {
                        pendingCompletionFlow.value = PendingCompletionPrompt(
                            anilistId = target.anilistId,
                            title = target.title
                        )
                    }
                }
                is AdvanceResult.ReachedCap -> {
                    val msg = if (result.isAiringCap) {
                        "Aired up to Ep ${result.capEpisode}"
                    } else {
                        "All ${result.capEpisode} episodes watched"
                    }
                    _events.tryEmit(ProgressSnackbarEvent.Info(msg))
                }
            }
        }
    }

    fun undoProgress(snapshot: WatchlistUndoSnapshot) {
        viewModelScope.launch {
            watchlistRepository.undo(snapshot)
        }
    }

    fun confirmMarkCompleted() {
        val pending = pendingCompletionFlow.value ?: return
        pendingCompletionFlow.value = null
        viewModelScope.launch {
            watchlistRepository.markAsCompleted(pending.anilistId)
        }
    }

    fun dismissMarkCompleted() {
        pendingCompletionFlow.value = null
    }

    fun openWatchlistSheet(anime: Anime) {
        val target = anime.toWatchlistTarget() ?: return
        showRemoveConfirmFlow.value = false
        sheetTargetFlow.value = target
    }

    fun saveWatchlistSheet(status: WatchStatus, rating: Int?, episodeProgress: Int) {
        val target = sheetTargetFlow.value ?: return
        val skipFiller = uiState.value.preferences.skipFillerEnabled
        sheetTargetFlow.value = null
        showRemoveConfirmFlow.value = false
        viewModelScope.launch {
            watchlistRepository.saveWatchlistItem(
                target = target,
                status = status,
                rating = rating,
                episodeProgress = episodeProgress,
                skipFillerEnabled = skipFiller
            )
        }
    }

    fun requestRemoveFromSheet() {
        showRemoveConfirmFlow.value = true
    }

    fun confirmRemoveFromSheet() {
        val target = sheetTargetFlow.value ?: return
        showRemoveConfirmFlow.value = false
        sheetTargetFlow.value = null
        viewModelScope.launch {
            watchlistRepository.removeWatchlistItem(target.anilistId)
        }
    }

    fun dismissRemoveConfirm() {
        showRemoveConfirmFlow.value = false
    }

    fun dismissWatchlistSheet() {
        showRemoveConfirmFlow.value = false
        sheetTargetFlow.value = null
    }

    fun toggleSkipFiller() = repository.toggleSkipFiller()
    fun toggleNightMode() = repository.toggleNightMode()
}

// ============================================================================
// SEARCH VIEWMODEL (AniList Trending & Debounced Search + Room Watchlist Sheet)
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
    val isNightMode: Boolean = false,
    val sheetState: WatchlistSheetState? = null
) {
    val isTrendingMode: Boolean
        get() = query.trim().isEmpty()
}

class SearchViewModel(
    private val repository: AnimeRepository,
    private val watchlistRepository: WatchlistRepository,
    private val contentFilter: ContentFilter,
    private val debounceMillis: Long = 400L
) : ViewModel() {

    private val queryFlow = MutableStateFlow("")
    private val chipFlow = MutableStateFlow(SearchFilterChip.ALL)
    private val retryTrigger = MutableStateFlow(0)
    private val sheetTargetFlow = MutableStateFlow<WatchlistTarget?>(null)
    private val showRemoveConfirmFlow = MutableStateFlow(false)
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
        combine(searchContentFlow, watchlistRepository.entries) { content, entries ->
            content to entries
        },
        combine(repository.preferences, queryFlow, chipFlow) { prefs, query, chip ->
            Triple(prefs, query, chip)
        },
        combine(sheetTargetFlow, showRemoveConfirmFlow) { target, showRemove ->
            target to showRemove
        }
    ) { (content, entries), (prefs, query, chip), (sheetTarget, showRemove) ->
        val entriesByAniId = entries.associateBy { it.anilistId }
        val enrichedContent = when (content) {
            is SearchContentState.Success -> {
                val mergedResults = content.results.map { anime ->
                    val entry = anime.resolveAniListIdOrNull()?.let { entriesByAniId[it] }
                    if (entry != null) {
                        anime.copy(
                            watchStatus = entry.watchStatus,
                            currentEpisode = entry.currentEpisode,
                            userRating = entry.rating
                        )
                    } else {
                        anime.copy(watchStatus = WatchStatus.NONE, currentEpisode = 0, userRating = null)
                    }
                }
                content.copy(results = mergedResults)
            }
            else -> content
        }

        val activeSheet = sheetTarget?.let { target ->
            WatchlistSheetState(
                target = target,
                existingEntry = entriesByAniId[target.anilistId],
                showRemoveConfirm = showRemove
            )
        }

        SearchUiState(
            query = query,
            selectedChip = chip,
            contentState = enrichedContent,
            isNightMode = prefs.isNightMode,
            sheetState = activeSheet
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SearchUiState())

    private val currentPreferences: AppPreferences
        get() = repository.preferences.value

    fun onQueryChange(newQuery: String) {
        queryFlow.value = newQuery
    }

    fun selectChip(chip: SearchFilterChip) {
        chipFlow.value = chip
    }

    fun retry() {
        retryTrigger.update { it + 1 }
    }

    fun openWatchlistSheet(anime: Anime) {
        val target = anime.toWatchlistTarget() ?: return
        showRemoveConfirmFlow.value = false
        sheetTargetFlow.value = target
    }

    fun saveWatchlistSheet(status: WatchStatus, rating: Int?, episodeProgress: Int) {
        val target = sheetTargetFlow.value ?: return
        sheetTargetFlow.value = null
        showRemoveConfirmFlow.value = false
        viewModelScope.launch {
            watchlistRepository.saveWatchlistItem(
                target = target,
                status = status,
                rating = rating,
                episodeProgress = episodeProgress,
                skipFillerEnabled = currentPreferences.skipFillerEnabled
            )
        }
    }

    fun requestRemoveFromSheet() {
        showRemoveConfirmFlow.value = true
    }

    fun confirmRemoveFromSheet() {
        val target = sheetTargetFlow.value ?: return
        showRemoveConfirmFlow.value = false
        sheetTargetFlow.value = null
        viewModelScope.launch {
            watchlistRepository.removeWatchlistItem(target.anilistId)
        }
    }

    fun dismissRemoveConfirm() {
        showRemoveConfirmFlow.value = false
    }

    fun dismissWatchlistSheet() {
        showRemoveConfirmFlow.value = false
        sheetTargetFlow.value = null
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
    val isNightMode: Boolean = false,
    val sheetState: WatchlistSheetState? = null
)

class BotViewModel(
    private val repository: AnimeRepository,
    private val watchlistRepository: WatchlistRepository
) : ViewModel() {

    private val draftFlow = MutableStateFlow("")
    private val sheetTargetFlow = MutableStateFlow<WatchlistTarget?>(null)
    private val showRemoveConfirmFlow = MutableStateFlow(false)

    val uiState: StateFlow<BotUiState> = combine(
        combine(repository.botMessages, repository.botQuestionsRemaining) { msgs, remaining ->
            msgs to remaining
        },
        combine(repository.animeCatalog, watchlistRepository.entries) { catalog, entries ->
            catalog to entries
        },
        combine(repository.preferences, draftFlow) { prefs, draft ->
            prefs to draft
        },
        combine(sheetTargetFlow, showRemoveConfirmFlow) { target, showRemove ->
            target to showRemove
        }
    ) { (msgs, remaining), (catalog, entries), (prefs, draft), (sheetTarget, showRemove) ->
        val entriesByAniId = entries.associateBy { it.anilistId }
        val inListIds = buildSet {
            entries.forEach { entry ->
                add("anilist_${entry.anilistId}")
                catalog.firstOrNull { it.anilistId == entry.anilistId }?.let { add(it.id) }
            }
        }
        val activeSheet = sheetTarget?.let { target ->
            WatchlistSheetState(
                target = target,
                existingEntry = entriesByAniId[target.anilistId],
                showRemoveConfirm = showRemove
            )
        }
        BotUiState(
            messages = msgs,
            questionsRemaining = remaining,
            draftInput = draft,
            addedAnimeIds = inListIds,
            isNightMode = prefs.isNightMode,
            sheetState = activeSheet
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

    fun openRecommendationSheet(animeId: String) {
        val sample = repository.animeCatalog.value.firstOrNull { it.id == animeId } ?: return
        val target = sample.toWatchlistTarget() ?: return
        showRemoveConfirmFlow.value = false
        sheetTargetFlow.value = target
    }

    fun saveWatchlistSheet(status: WatchStatus, rating: Int?, episodeProgress: Int) {
        val target = sheetTargetFlow.value ?: return
        sheetTargetFlow.value = null
        showRemoveConfirmFlow.value = false
        viewModelScope.launch {
            watchlistRepository.saveWatchlistItem(
                target = target,
                status = status,
                rating = rating,
                episodeProgress = episodeProgress,
                skipFillerEnabled = repository.preferences.value.skipFillerEnabled
            )
        }
    }

    fun requestRemoveFromSheet() {
        showRemoveConfirmFlow.value = true
    }

    fun confirmRemoveFromSheet() {
        val target = sheetTargetFlow.value ?: return
        showRemoveConfirmFlow.value = false
        sheetTargetFlow.value = null
        viewModelScope.launch {
            watchlistRepository.removeWatchlistItem(target.anilistId)
        }
    }

    fun dismissRemoveConfirm() {
        showRemoveConfirmFlow.value = false
    }

    fun dismissWatchlistSheet() {
        showRemoveConfirmFlow.value = false
        sheetTargetFlow.value = null
    }

    fun toggleNightMode() = repository.toggleNightMode()
}

// ============================================================================
// PROFILE VIEWMODEL (5 Status Tabs & Stats Computed Strictly From Room)
// ============================================================================

enum class ProfileListTab(
    val label: String,
    val status: WatchStatus
) {
    WATCHING("Watching", WatchStatus.WATCHING),
    COMPLETED("Completed", WatchStatus.COMPLETED),
    PLAN_TO_WATCH("Plan to Watch", WatchStatus.PLAN_TO_WATCH),
    ON_HOLD("On Hold", WatchStatus.ON_HOLD),
    DROPPED("Dropped", WatchStatus.DROPPED)
}

data class ProfileUiState(
    val selectedTab: ProfileListTab = ProfileListTab.WATCHING,
    val watchlistAnime: List<Anime> = emptyList(),
    val totalWatchlistCount: Int = 0,
    val totalEpisodesWatched: Int = 0,
    val totalFillerSkipped: Int = 0,
    val totalHoursSaved: Int = 0,
    val preferences: AppPreferences = AppPreferences()
)

class ProfileViewModel(
    private val repository: AnimeRepository,
    private val watchlistRepository: WatchlistRepository,
    private val contentFilter: ContentFilter
) : ViewModel() {

    private val tabFlow = MutableStateFlow(ProfileListTab.WATCHING)

    val uiState: StateFlow<ProfileUiState> = combine(
        watchlistRepository.entries,
        watchlistRepository.allWatchedEpisodes,
        repository.animeCatalog,
        repository.preferences,
        tabFlow
    ) { entries, watchedEpisodes, rawCatalog, prefs, tab ->
        val safeCatalog = contentFilter.filterAnimeList(rawCatalog)
        val sampleByAniId = safeCatalog.mapNotNull { anime ->
            anime.anilistId?.let { id -> id to anime }
        }.toMap()
        val watchedByAnime = watchedEpisodes.groupBy(
            keySelector = { it.anilistId },
            valueTransform = { it.episodeNumber }
        ).mapValues { (_, eps) -> eps.toSet() }

        val stats = watchlistRepository.computeStats(entries, watchedEpisodes)

        val tabAnime = entries
            .filter { it.watchStatus == tab.status }
            .map { entry ->
                entry.toWatchlistAnime(
                    watchedEpisodeNumbers = watchedByAnime[entry.anilistId].orEmpty(),
                    sampleBase = sampleByAniId[entry.anilistId]
                )
            }

        ProfileUiState(
            selectedTab = tab,
            watchlistAnime = tabAnime,
            totalWatchlistCount = entries.size,
            totalEpisodesWatched = stats.totalEpisodesWatched,
            totalFillerSkipped = stats.totalFillerSkipped,
            totalHoursSaved = stats.totalHoursSaved,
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
// ANIME DETAIL VIEWMODEL (AniList + Room Watchlist Sheet, Range/Unmark, Stepper)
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
    val preferences: AppPreferences = AppPreferences(),
    val sheetState: WatchlistSheetState? = null,
    val pendingMarkRangeEpisode: Int? = null,
    val pendingUnmarkFromEpisode: Int? = null,
    val pendingCompletion: PendingCompletionPrompt? = null
)

class AnimeDetailViewModel(
    private val animeId: String,
    private val repository: AnimeRepository,
    private val watchlistRepository: WatchlistRepository,
    private val contentFilter: ContentFilter = ContentFilter()
) : ViewModel() {

    private val expandedBlocksFlow = MutableStateFlow<Set<Int>>(emptySet())
    private val showGuideDialogFlow = MutableStateFlow(false)
    private val isLoadingFlow = MutableStateFlow(true)
    private val isBlockedFlow = MutableStateFlow(false)
    private val errorMessageFlow = MutableStateFlow<String?>(null)

    private val sheetTargetFlow = MutableStateFlow<WatchlistTarget?>(null)
    private val showRemoveConfirmFlow = MutableStateFlow(false)
    private val pendingMarkRangeFlow = MutableStateFlow<Int?>(null)
    private val pendingUnmarkFromFlow = MutableStateFlow<Int?>(null)
    private val pendingCompletionFlow = MutableStateFlow<PendingCompletionPrompt?>(null)

    private val _events = MutableSharedFlow<ProgressSnackbarEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<ProgressSnackbarEvent> = _events.asSharedFlow()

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
        combine(
            repository.observeAnime(animeId),
            watchlistRepository.entries,
            watchlistRepository.allWatchedEpisodes
        ) { observedAnime, entries, watchedRows ->
            Triple(observedAnime, entries, watchedRows)
        },
        combine(
            repository.preferences,
            expandedBlocksFlow,
            showGuideDialogFlow
        ) { prefs, expanded, showGuide ->
            Triple(prefs, expanded, showGuide)
        },
        combine(
            isLoadingFlow,
            isBlockedFlow,
            errorMessageFlow
        ) { loading, blocked, error ->
            Triple(loading, blocked, error)
        },
        combine(
            sheetTargetFlow,
            showRemoveConfirmFlow,
            pendingMarkRangeFlow,
            pendingUnmarkFromFlow,
            pendingCompletionFlow
        ) { sheetTarget, showRemove, markRangeEp, unmarkFromEp, completion ->
            DetailDialogHolders(sheetTarget, showRemove, markRangeEp, unmarkFromEp, completion)
        }
    ) { (observedAnime, entries, watchedRows), (prefs, expandedStarts, showDialog), (loading, blocked, error), dialogs ->
        val failsFilter = observedAnime != null && !contentFilter.isAllowed(observedAnime)
        val effectiveBlocked = blocked || failsFilter
        val baseAnime = if (effectiveBlocked) null else observedAnime

        val resolvedAniId = baseAnime?.resolveAniListIdOrNull()
        val matchedEntry = resolvedAniId?.let { id -> entries.firstOrNull { it.anilistId == id } }
        val watchedSet = if (resolvedAniId != null) {
            watchedRows.filter { it.anilistId == resolvedAniId }.mapTo(HashSet()) { it.episodeNumber }
        } else {
            emptySet()
        }

        val enrichedAnime = baseAnime?.let { anime ->
            val updatedEpisodes = if (anime.hasSampleFillerGuide) {
                anime.episodes.map { ep -> ep.copy(isWatched = ep.number in watchedSet) }
            } else {
                anime.episodes
            }
            anime.copy(
                episodes = updatedEpisodes,
                watchStatus = matchedEntry?.watchStatus ?: WatchStatus.NONE,
                currentEpisode = matchedEntry?.currentEpisode ?: 0,
                userRating = matchedEntry?.rating
            )
        }

        val rows = if (enrichedAnime != null && enrichedAnime.hasSampleFillerGuide) {
            buildEpisodeRows(
                anime = enrichedAnime,
                skipFillerEnabled = prefs.skipFillerEnabled,
                expandedStarts = expandedStarts
            )
        } else {
            emptyList()
        }

        val activeSheet = dialogs.sheetTarget?.let { target ->
            WatchlistSheetState(
                target = target,
                existingEntry = entries.firstOrNull { it.anilistId == target.anilistId },
                showRemoveConfirm = dialogs.showRemove
            )
        }

        AnimeDetailUiState(
            anime = enrichedAnime,
            isLoading = loading && !effectiveBlocked,
            isBlocked = effectiveBlocked,
            errorMessage = if (effectiveBlocked) null else error,
            displayRows = rows,
            expandedBlockStarts = expandedStarts,
            showFillerGuideDialog = showDialog,
            preferences = prefs,
            sheetState = activeSheet,
            pendingMarkRangeEpisode = dialogs.markRangeEp,
            pendingUnmarkFromEpisode = dialogs.unmarkFromEp,
            pendingCompletion = dialogs.completion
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

    fun onEpisodeClicked(episodeNumber: Int) {
        val anime = uiState.value.anime ?: return
        val episode = anime.episodes.firstOrNull { it.number == episodeNumber }
        if (episode?.isWatched == true) {
            pendingUnmarkFromFlow.value = episodeNumber
        } else {
            pendingMarkRangeFlow.value = episodeNumber
        }
    }

    fun confirmMarkEpisodesRange() {
        val episodeNumber = pendingMarkRangeFlow.value ?: return
        pendingMarkRangeFlow.value = null
        val anime = uiState.value.anime ?: return
        val target = anime.toWatchlistTarget() ?: return
        val skipFiller = uiState.value.preferences.skipFillerEnabled

        viewModelScope.launch {
            val result = watchlistRepository.markEpisodesUpTo(
                target = target,
                targetEpisode = episodeNumber,
                skipFillerEnabled = skipFiller
            )
            val skipNote = if (result.skippedCount > 0) {
                " · ${result.skippedCount} filler skipped"
            } else {
                ""
            }
            _events.tryEmit(
                ProgressSnackbarEvent.Undoable(
                    message = "Marked 1-${result.markedUpTo} watched$skipNote",
                    snapshot = result.undoSnapshot
                )
            )
            if (result.isLastEpisode) {
                pendingCompletionFlow.value = PendingCompletionPrompt(
                    anilistId = target.anilistId,
                    title = target.title
                )
            }
        }
    }

    fun dismissMarkEpisodesRange() {
        pendingMarkRangeFlow.value = null
    }

    fun confirmUnmarkFromEpisode() {
        val fromEp = pendingUnmarkFromFlow.value ?: return
        pendingUnmarkFromFlow.value = null
        val anime = uiState.value.anime ?: return
        val target = anime.toWatchlistTarget() ?: return

        viewModelScope.launch {
            val result = watchlistRepository.unmarkFromEpisode(target, fromEp)
            _events.tryEmit(
                ProgressSnackbarEvent.Undoable(
                    message = "Unmarked from Ep ${result.unmarkedFromEpisode}",
                    snapshot = result.undoSnapshot
                )
            )
        }
    }

    fun dismissUnmarkFromEpisode() {
        pendingUnmarkFromFlow.value = null
    }

    fun markNextEpisodeWatched() {
        val anime = uiState.value.anime ?: return
        val target = anime.toWatchlistTarget() ?: return
        val skipFiller = uiState.value.preferences.skipFillerEnabled

        viewModelScope.launch {
            when (val result = watchlistRepository.advanceOneEpisode(target, skipFiller)) {
                is AdvanceResult.Success -> {
                    val skippedNote = if (result.skippedCount > 0) {
                        " · ${result.skippedCount} filler skipped"
                    } else {
                        ""
                    }
                    _events.tryEmit(
                        ProgressSnackbarEvent.Undoable(
                            message = "Marked Ep ${result.markedEpisode} watched$skippedNote",
                            snapshot = result.undoSnapshot
                        )
                    )
                    if (result.isLastEpisode) {
                        pendingCompletionFlow.value = PendingCompletionPrompt(
                            anilistId = target.anilistId,
                            title = target.title
                        )
                    }
                }
                is AdvanceResult.ReachedCap -> {
                    val msg = if (result.isAiringCap) {
                        "Aired up to Ep ${result.capEpisode}"
                    } else {
                        "All ${result.capEpisode} episodes watched"
                    }
                    _events.tryEmit(ProgressSnackbarEvent.Info(msg))
                }
            }
        }
    }

    fun stepEpisode(delta: Int) {
        val anime = uiState.value.anime ?: return
        val target = anime.toWatchlistTarget() ?: return
        val skipFiller = uiState.value.preferences.skipFillerEnabled
        val current = anime.currentEpisode
        val desired = (current + delta).coerceAtLeast(0)
        val cap = target.effectiveMaxEpisode
        if (cap != null && desired > cap && delta > 0) {
            val msg = if (target.totalEpisodes == null) {
                "Aired up to Ep $cap"
            } else {
                "All $cap episodes watched"
            }
            _events.tryEmit(ProgressSnackbarEvent.Info(msg))
            return
        }

        viewModelScope.launch {
            val result = watchlistRepository.setEpisodeStep(
                target = target,
                newEpisode = desired,
                skipFillerEnabled = skipFiller
            )
            if (result.isLastEpisode) {
                pendingCompletionFlow.value = PendingCompletionPrompt(
                    anilistId = target.anilistId,
                    title = target.title
                )
            }
        }
    }

    fun undoProgress(snapshot: WatchlistUndoSnapshot) {
        viewModelScope.launch {
            watchlistRepository.undo(snapshot)
        }
    }

    fun confirmMarkCompleted() {
        val pending = pendingCompletionFlow.value ?: return
        pendingCompletionFlow.value = null
        viewModelScope.launch {
            watchlistRepository.markAsCompleted(pending.anilistId)
        }
    }

    fun dismissMarkCompleted() {
        pendingCompletionFlow.value = null
    }

    fun openStatusSheet() {
        val anime = uiState.value.anime ?: return
        val target = anime.toWatchlistTarget() ?: return
        showRemoveConfirmFlow.value = false
        sheetTargetFlow.value = target
    }

    fun saveWatchlistSheet(status: WatchStatus, rating: Int?, episodeProgress: Int) {
        val target = sheetTargetFlow.value ?: return
        sheetTargetFlow.value = null
        showRemoveConfirmFlow.value = false
        viewModelScope.launch {
            watchlistRepository.saveWatchlistItem(
                target = target,
                status = status,
                rating = rating,
                episodeProgress = episodeProgress,
                skipFillerEnabled = uiState.value.preferences.skipFillerEnabled
            )
        }
    }

    fun requestRemoveFromSheet() {
        showRemoveConfirmFlow.value = true
    }

    fun confirmRemoveFromSheet() {
        val target = sheetTargetFlow.value ?: return
        showRemoveConfirmFlow.value = false
        sheetTargetFlow.value = null
        viewModelScope.launch {
            watchlistRepository.removeWatchlistItem(target.anilistId)
        }
    }

    fun dismissRemoveConfirm() {
        showRemoveConfirmFlow.value = false
    }

    fun dismissStatusSheet() {
        showRemoveConfirmFlow.value = false
        sheetTargetFlow.value = null
    }

    fun toggleBlockExpanded(startNumber: Int) {
        expandedBlocksFlow.update { current ->
            if (startNumber in current) current - startNumber else current + startNumber
        }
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

    private data class DetailDialogHolders(
        val sheetTarget: WatchlistTarget?,
        val showRemove: Boolean,
        val markRangeEp: Int?,
        val unmarkFromEp: Int?,
        val completion: PendingCompletionPrompt?
    )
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
