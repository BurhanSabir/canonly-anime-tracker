package com.canonly.app.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.canonly.app.data.AnimeRepository
import com.canonly.app.data.ContentFilter
import com.canonly.app.data.ListWithEpisodes
import com.canonly.app.data.anilist.AiringScheduleRepository
import com.canonly.app.data.anilist.AiringScheduleState
import com.canonly.app.data.anilist.AniListTextUtils
import com.canonly.app.data.anilist.BecauseFinishedState
import com.canonly.app.data.anilist.DiscoveryState
import com.canonly.app.data.anilist.ForYouFetchState
import com.canonly.app.data.anilist.RecommendationEngine
import com.canonly.app.data.anilist.RecommendationsRepository
import com.canonly.app.data.jikan.EpisodeGuideRepository
import com.canonly.app.data.observeListWithEpisodes
import com.canonly.app.data.sync.AccountSyncController
import com.canonly.app.data.sync.GoogleAuthResult
import com.canonly.app.data.sync.NoOpAccountSyncController
import com.canonly.app.data.watchlist.ListEntryEntity
import com.canonly.app.data.watchlist.WatchlistRepository
import com.canonly.app.data.watchlist.WatchlistUndoSnapshot
import com.canonly.app.data.watchlist.toWatchlistAnime
import com.canonly.app.data.watchlist.toWatchlistTarget
import com.canonly.app.data.watchlist.upToTotal
import com.canonly.app.model.AiringDay
import com.canonly.app.model.AiringPick
import com.canonly.app.model.Anime
import com.canonly.app.model.AppPreferences
import com.canonly.app.model.CalendarFilterMode
import com.canonly.app.model.RecommendedAnimeItem
import com.canonly.app.model.WatchStatus
import com.canonly.app.notifications.NotificationPreferences
import com.canonly.app.notifications.NotificationPreferencesStore
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class HomeUiState(
    val heroAnime: Anime? = null,
    val secondaryWatching: List<Anime> = emptyList(),
    val isListEmpty: Boolean = true,
    val hasAnyWatchlistEntries: Boolean = false,
    val showSyncBanner: Boolean = false,
    val isAuthBusy: Boolean = false,
    val positiveWatchlistCount: Int = 0,
    val isNewUserForSuggestions: Boolean = true,
    val forYouItems: List<RecommendedAnimeItem> = emptyList(),
    val isForYouLoading: Boolean = false,
    val forYouErrorMessage: String? = null,
    val popularThisSeason: List<RecommendedAnimeItem> = emptyList(),
    val allTimeFavourites: List<RecommendedAnimeItem> = emptyList(),
    val isDiscoveryLoading: Boolean = false,
    val discoveryErrorMessage: String? = null,
    val becauseFinishedTitle: String? = null,
    val becauseFinishedItems: List<RecommendedAnimeItem> = emptyList(),
    val isBecauseFinishedLoading: Boolean = false,
    /** Well-known shows for the front page while there is nothing to continue. */
    val discoverShows: List<Anime> = emptyList(),
    val airingPicks: List<AiringPick> = emptyList(),
    val isAiringPreviewLoading: Boolean = false,
    val skippableEpisodeCount: Int = 0,
    val skippableHours: Int = 0,
    val preferences: AppPreferences = AppPreferences(),
    val sheetState: WatchlistSheetState? = null,
    val pendingCompletion: PendingCompletionPrompt? = null,
    val pendingRatingPrompt: PendingRatingPrompt? = null
)

private fun Anime.withAirTime(airTimes: Map<Pair<Int, Int>, Long>): Anime {
    val airing = nextAiringEpisode ?: return this
    val id = anilistId ?: return this
    val airingAt = airTimes[id to airing.episode] ?: return this
    return copy(nextAiringEpisode = airing.copy(airingAtSeconds = airingAt))
}

/** The user watches this show or plans to. */
private val ListEntryEntity.isFollowed: Boolean
    get() = !isDeleted && (watchStatus == WatchStatus.WATCHING || watchStatus == WatchStatus.PLAN_TO_WATCH)

/**
 * The few episodes worth a place on Home: the user's own shows first, then the best known ones.
 * More than a hundred shows air in a week, so a full list belongs in the calendar.
 */
internal fun homeAiringPicks(
    days: List<AiringDay>,
    entries: List<ListEntryEntity>,
    nowSeconds: Long = System.currentTimeMillis() / 1_000L,
    limit: Int = 10
): List<AiringPick> {
    val myShowIds = entries.filter { it.isFollowed }.mapTo(HashSet()) { it.anilistId }
    val upcoming = days
        .flatMap { day ->
            day.entries.map { entry ->
                val dayName = day.shortDay.lowercase().replaceFirstChar { it.uppercase() }
                AiringPick(entry, listOf(dayName, entry.airTimeLabel).filter { it.isNotBlank() }.joinToString(" "))
            }
        }
        .filter { pick -> pick.entry.airingAtSeconds.let { it == null || it > nowSeconds } }
        .distinctBy { it.entry.anilistId ?: it.entry.id }
    val (mine, others) = upcoming.partition { it.entry.anilistId in myShowIds }
    val wellKnown = others.sortedByDescending { it.entry.popularity }
        .take((limit - mine.size).coerceAtLeast(0))
        .sortedBy { it.entry.airingAtSeconds ?: 0L }
    return mine.take(limit) + wellKnown
}

class HomeViewModel(
    private val repository: AnimeRepository,
    private val watchlistRepository: WatchlistRepository,
    private val contentFilter: ContentFilter,
    private val accountSyncController: AccountSyncController = NoOpAccountSyncController,
    private val episodeGuideRepository: EpisodeGuideRepository? = null,
    private val airingScheduleRepository: AiringScheduleRepository? = null,
    private val notificationPreferencesStore: NotificationPreferencesStore? = null,
    private val recommendationsRepository: RecommendationsRepository? = null,
    // The app passes a background dispatcher so list building never blocks scrolling.
    // Do not do this in a ViewModel that feeds a text field: typing would lag.
    private val computeContext: CoroutineContext = EmptyCoroutineContext
) : ViewModel() {

    private val bannerDismissedFlow = MutableStateFlow(false)

    private val _events = MutableSharedFlow<ProgressSnackbarEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<ProgressSnackbarEvent> = _events.asSharedFlow()

    private val actions = WatchlistActions(
        scope = viewModelScope,
        watchlistRepository = watchlistRepository,
        isSkipFillerOn = { repository.preferences.value.skipFillerEnabled },
        showMessage = { _events.tryEmit(it) }
    )

    private var watchingCheckedAt = 0L

    init {
        viewModelScope.launch {
            watchlistRepository.entries
                .map { entries -> watchingIds(entries) }
                .distinctUntilChanged()
                .collectLatest { ids -> refreshWatchingShows(ids) }
        }
        if (airingScheduleRepository != null) {
            viewModelScope.launch {
                airingScheduleRepository.refreshWeek()
            }
        }
        if (recommendationsRepository != null) {
            viewModelScope.launch {
                watchlistRepository.entries.collect { entries ->
                    val positiveCount = RecommendationEngine.countPositiveWatchlistEntries(entries)
                    if (positiveCount >= RecommendationEngine.MIN_POSITIVE_ENTRIES_FOR_FOR_YOU) {
                        recommendationsRepository.ensureForYouFresh(entries)
                    } else {
                        recommendationsRepository.ensureDiscoveryLoaded()
                    }
                    if (RecommendationEngine.mostRecentCompletedEntry(entries) != null) {
                        recommendationsRepository.ensureRecentCompletedLoaded(entries)
                    }
                }
            }
        }
    }

    private val scheduleFlow: Flow<AiringScheduleState> =
        airingScheduleRepository?.state ?: flowOf(AiringScheduleState())

    /** The exact time of each episode of the week, by show and episode number. */
    private val airTimesFlow: Flow<Map<Pair<Int, Int>, Long>> = scheduleFlow
        .map { it.items }
        .distinctUntilChanged()
        .map { items -> items.associate { (it.anilistId to it.episodeNumber) to it.airingAtSeconds } }

    // Each part of Home has its own flow, so ticking an episode does not also build the row of airing shows again.
    private val showsFlow: Flow<HomeShows> = combine(
        observeListWithEpisodes(watchlistRepository, episodeGuideRepository) { it.watchStatus == WatchStatus.WATCHING },
        repository.animeCatalog,
        repository.cachedMaxAiredEpisodes,
        airTimesFlow,
        transform = ::buildShows
    )

    private val airingFlow: Flow<HomeAiring> = combine(
        scheduleFlow,
        // The row only cares which shows the user follows, not how far they are
        watchlistRepository.entries.distinctUntilChangedBy { entries ->
            entries.filter { it.isFollowed }.mapTo(HashSet()) { it.anilistId to it.watchStatus }
        },
        notificationPreferencesStore?.preferencesFlow ?: flowOf(NotificationPreferences()),
        transform = ::buildAiring
    )

    private val suggestionsFlow: Flow<HomeSuggestions> = if (recommendationsRepository == null) {
        flowOf(HomeSuggestions())
    } else {
        combine(
            recommendationsRepository.observeForYouItems(watchlistRepository.entries),
            recommendationsRepository.forYouFetchState,
            recommendationsRepository.observeDiscoveryState(watchlistRepository.entries),
            recommendationsRepository.observeBecauseFinished(watchlistRepository.entries),
            ::HomeSuggestions
        )
    }

    private val accountFlow: Flow<HomeAccount> = combine(
        accountSyncController.authUser.map { it != null },
        accountSyncController.isAuthBusy,
        bannerDismissedFlow,
        ::HomeAccount
    )

    val uiState: StateFlow<HomeUiState> = combine(
        combine(showsFlow, airingFlow, ::Pair),
        suggestionsFlow,
        accountFlow,
        repository.preferences,
        actions.state
    ) { (shows, airing), suggestions, account, prefs, actionState ->
        val entries = shows.entries
        val positiveCount = RecommendationEngine.countPositiveWatchlistEntries(entries)
        val isNewUser = positiveCount < RecommendationEngine.MIN_POSITIVE_ENTRIES_FOR_FOR_YOU
        val discovery = suggestions.discovery
        val hasNoDiscovery = discovery.popularThisSeason.isEmpty() && discovery.allTimeFavourites.isEmpty()

        HomeUiState(
            // The list is ordered by the newest change, so the first one is what the user watched last
            heroAnime = shows.watching.firstOrNull(),
            secondaryWatching = shows.watching.drop(1),
            isListEmpty = entries.isEmpty(),
            hasAnyWatchlistEntries = entries.isNotEmpty(),
            showSyncBanner = entries.size >= 3 && !account.isSignedIn && !account.isBannerDismissed,
            isAuthBusy = account.isBusy,
            positiveWatchlistCount = positiveCount,
            isNewUserForSuggestions = isNewUser,
            forYouItems = suggestions.forYou,
            isForYouLoading = suggestions.forYouFetch.isLoading && suggestions.forYou.isEmpty(),
            forYouErrorMessage = suggestions.forYouFetch.errorMessage.takeIf { suggestions.forYou.isEmpty() },
            popularThisSeason = discovery.popularThisSeason,
            allTimeFavourites = discovery.allTimeFavourites,
            isDiscoveryLoading = discovery.isLoading && hasNoDiscovery,
            discoveryErrorMessage = discovery.errorMessage.takeIf { hasNoDiscovery },
            becauseFinishedTitle = suggestions.becauseFinished.seedTitle,
            becauseFinishedItems = suggestions.becauseFinished.items,
            isBecauseFinishedLoading = suggestions.becauseFinished.isLoading,
            discoverShows = if (isNewUser) {
                discovery.starterShows
            } else {
                suggestions.forYou.take(DISCOVER_DECK_SIZE).map { it.anime }
            }.map { show ->
                val guide = shows.samples[show.anilistId]?.episodes.orEmpty()
                if (guide.isEmpty()) show else show.copy(episodes = guide.upToTotal(show.knownTotalEpisodes))
            },
            airingPicks = airing.picks,
            isAiringPreviewLoading = airing.isLoading && airing.picks.isEmpty(),
            skippableEpisodeCount = shows.watching.sumOf { it.skippableCount },
            skippableHours = shows.watching.sumOf { it.hoursSaved },
            preferences = prefs,
            sheetState = actionState.sheetWith(entries),
            pendingCompletion = actionState.pendingCompletion,
            pendingRatingPrompt = actionState.pendingRating
        )
    }.flowOn(computeContext)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    private fun buildShows(
        list: ListWithEpisodes,
        catalog: List<Anime>,
        lastAired: Map<Int, Int>,
        airTimes: Map<Pair<Int, Int>, Long>
    ): HomeShows {
        val samples = contentFilter.filterAnimeList(catalog).filter { it.anilistId != null }.associateBy { it.anilistId }
        val watching = list.entries.filter { it.watchStatus == WatchStatus.WATCHING }.map { entry ->
            val guide = list.guides[entry.anilistId].orEmpty()
            entry.toWatchlistAnime(
                watchedEpisodeNumbers = list.watchedNumbers[entry.anilistId].orEmpty(),
                sampleBase = samples[entry.anilistId],
                maxAiredEpisode = lastAired[entry.anilistId],
                guideEpisodes = guide,
                isMalGuideSource = guide.isNotEmpty()
            ).withAirTime(airTimes)
        }
        return HomeShows(list.entries, watching, samples)
    }

    private fun buildAiring(
        schedule: AiringScheduleState,
        entries: List<ListEntryEntity>,
        notificationPrefs: NotificationPreferences
    ): HomeAiring {
        val days = airingScheduleRepository?.buildAiringDays(
            items = schedule.items,
            watchlistEntries = entries,
            filterMode = CalendarFilterMode.ALL_AIRING,
            mutedAnilistIds = notificationPrefs.mutedAnilistIds,
            notificationsEnabled = notificationPrefs.notificationsEnabled
        ).orEmpty()
        return HomeAiring(homeAiringPicks(days, entries), schedule.isLoading)
    }

    /** Called each time Home comes back on screen, so a day-old Home never shows old episodes. */
    fun onScreenShown() {
        viewModelScope.launch { airingScheduleRepository?.refreshWeek() }
        if (System.currentTimeMillis() - watchingCheckedAt > WATCHING_CHECK_INTERVAL_MS) {
            viewModelScope.launch {
                refreshWatchingShows(watchingIds(watchlistRepository.getEntries()))
            }
        }
    }

    private fun watchingIds(entries: List<ListEntryEntity>): List<Int> = entries
        .filter { !it.isDeleted && it.watchStatus == WatchStatus.WATCHING }
        .map { it.anilistId }
        .sorted()

    /** Learns which episodes have aired, and loads filler guides that are missing on this phone. */
    private suspend fun refreshWatchingShows(ids: List<Int>) {
        if (ids.isEmpty()) return
        watchingCheckedAt = System.currentTimeMillis()
        try {
            repository.refreshAiringInfo(ids).take(MAX_GUIDES_TO_LOAD).forEach { media ->
                episodeGuideRepository?.ensureGuideLoaded(
                    anilistId = media.id,
                    malId = media.idMal,
                    format = AniListTextUtils.formatMediaFormat(media.format),
                    knownTotalEpisodes = media.episodes,
                    durationMinutes = media.duration
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            watchingCheckedAt = 0L // Offline: try again next time Home is opened
        }
    }

    fun markNextEpisodeWatched(anime: Anime) {
        actions.markNextEpisode(anime.toWatchlistTarget() ?: return)
    }

    /** Asks whether a show with nothing left to watch should move to Completed. */
    fun offerCompletion(anime: Anime) {
        actions.offerCompletion(anime.toWatchlistTarget() ?: return)
    }

    fun openWatchlistSheet(anime: Anime) {
        actions.openSheet(anime.toWatchlistTarget() ?: return)
    }

    fun undoProgress(snapshot: WatchlistUndoSnapshot) = actions.undo(snapshot)
    fun confirmMarkCompleted() = actions.confirmCompletion()
    fun dismissMarkCompleted() = actions.dismissCompletion()
    fun saveWatchlistSheet(status: WatchStatus, rating: Int?, episodeProgress: Int) =
        actions.saveSheet(status, rating, episodeProgress)
    fun requestRemoveFromSheet() = actions.requestRemove()
    fun confirmRemoveFromSheet() = actions.confirmRemove()
    fun dismissRemoveConfirm() = actions.dismissRemove()
    fun dismissWatchlistSheet() = actions.closeSheet()
    fun skipQuickRating() = actions.skipRating()
    fun saveQuickRating(rating: Int) = actions.saveRating(rating) { prompt ->
        _events.tryEmit(ProgressSnackbarEvent.Info("Saved $rating/10 for ${prompt.title}"))
    }

    fun dismissRecommendation(anilistId: Int) {
        val repo = recommendationsRepository ?: return
        viewModelScope.launch {
            repo.markNotInterested(anilistId)
            _events.tryEmit(ProgressSnackbarEvent.Info("Hidden from suggestions"))
        }
    }

    fun retrySuggestions() {
        val repo = recommendationsRepository ?: return
        viewModelScope.launch {
            val entries = watchlistRepository.getEntries()
            val positiveCount = RecommendationEngine.countPositiveWatchlistEntries(entries)
            if (positiveCount >= RecommendationEngine.MIN_POSITIVE_ENTRIES_FOR_FOR_YOU) {
                repo.ensureForYouFresh(entries, force = true)
            } else {
                repo.ensureDiscoveryLoaded(force = true)
            }
            if (RecommendationEngine.mostRecentCompletedEntry(entries) != null) {
                repo.ensureRecentCompletedLoaded(entries)
            }
        }
    }

    fun dismissSyncBanner() {
        bannerDismissedFlow.value = true
    }

    fun signInWithGoogle(activityContext: Context) {
        viewModelScope.launch {
            when (val result = accountSyncController.signInWithGoogle(activityContext)) {
                is GoogleAuthResult.Error -> _events.tryEmit(ProgressSnackbarEvent.Info(result.message))
                is GoogleAuthResult.Success, GoogleAuthResult.Cancelled -> Unit
            }
        }
    }

    fun toggleSkipFiller() = repository.toggleSkipFiller()
    fun toggleNightMode() = repository.toggleNightMode()

    private class HomeShows(
        val entries: List<ListEntryEntity>,
        val watching: List<Anime>,
        val samples: Map<Int?, Anime>
    )

    private class HomeAiring(val picks: List<AiringPick>, val isLoading: Boolean)

    private class HomeSuggestions(
        val forYou: List<RecommendedAnimeItem> = emptyList(),
        val forYouFetch: ForYouFetchState = ForYouFetchState(),
        val discovery: DiscoveryState = DiscoveryState(),
        val becauseFinished: BecauseFinishedState = BecauseFinishedState()
    )

    private class HomeAccount(val isSignedIn: Boolean, val isBusy: Boolean, val isBannerDismissed: Boolean)

    private companion object {
        const val WATCHING_CHECK_INTERVAL_MS = 30L * 60L * 1_000L
        const val MAX_GUIDES_TO_LOAD = 20
        const val DISCOVER_DECK_SIZE = 8
    }
}
