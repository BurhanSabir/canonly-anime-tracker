package com.canonly.app.ui.viewmodel

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.canonly.app.ai.AnimeBotGateway
import com.canonly.app.ai.AnimeBotSessionStore
import com.canonly.app.ai.BotRemoteConfig
import com.canonly.app.ai.BotRemoteConfigProvider
import com.canonly.app.ai.BotUsageRepository
import com.canonly.app.ai.FirebaseAnimeBotGateway
import com.canonly.app.ai.StaticBotRemoteConfigProvider
import com.canonly.app.analytics.CanonlyAnalytics
import com.canonly.app.data.AniListRepository
import com.canonly.app.data.AnimeBlockedException
import com.canonly.app.data.AnimeRepository
import com.canonly.app.data.ContentFilter
import com.canonly.app.data.RecentSearchesStore
import com.canonly.app.data.anilist.AiringScheduleRepository
import com.canonly.app.data.anilist.AiringScheduleState
import com.canonly.app.data.anilist.AniListRateLimitException
import com.canonly.app.data.anilist.AniListSearchFilter
import com.canonly.app.data.anilist.AniListTextUtils
import com.canonly.app.data.anilist.BecauseFinishedState
import com.canonly.app.data.anilist.DiscoveryState
import com.canonly.app.data.anilist.ForYouFetchState
import com.canonly.app.data.anilist.RecommendationEngine
import com.canonly.app.data.anilist.RecommendationsRepository
import com.canonly.app.data.anilist.WatchOrderRepository
import com.canonly.app.data.importing.ListImportWorker
import com.canonly.app.data.jikan.EpisodeGuideRepository
import com.canonly.app.data.jikan.EpisodeGuideSnapshot
import com.canonly.app.data.sync.AccountSyncController
import com.canonly.app.data.sync.AuthUser
import com.canonly.app.data.sync.DeleteAccountResult
import com.canonly.app.data.sync.GoogleAuthResult
import com.canonly.app.data.sync.NoOpAccountSyncController
import com.canonly.app.data.sync.SyncState
import com.canonly.app.data.watchlist.AdvanceResult
import com.canonly.app.data.watchlist.ListEntryEntity
import com.canonly.app.data.watchlist.WatchlistRepository
import com.canonly.app.data.watchlist.WatchlistTarget
import com.canonly.app.data.watchlist.WatchlistUndoSnapshot
import com.canonly.app.data.watchlist.resolveAniListIdOrNull
import com.canonly.app.data.watchlist.toAccentColor
import com.canonly.app.data.watchlist.toWatchlistAnime
import com.canonly.app.data.watchlist.toWatchlistTarget
import com.canonly.app.data.watchlist.upToTotal
import com.canonly.app.data.watchlist.withMissingEpisodes
import com.canonly.app.model.AiringDay
import com.canonly.app.model.AiringEntry
import com.canonly.app.model.AiringPick
import com.canonly.app.model.Anime
import com.canonly.app.model.AppPreferences
import com.canonly.app.model.BotAnimeCard
import com.canonly.app.model.BotMessage
import com.canonly.app.model.BotSender
import com.canonly.app.model.CalendarFilterMode
import com.canonly.app.model.Episode
import com.canonly.app.model.EpisodeType
import com.canonly.app.model.FranchiseWatchOrder
import com.canonly.app.model.RecommendedAnimeItem
import com.canonly.app.model.WatchOrderAlternative
import com.canonly.app.model.WatchOrderEntry
import com.canonly.app.model.WatchOrderKind
import com.canonly.app.model.WatchOrderMode
import com.canonly.app.model.WatchOrderNodeItem
import com.canonly.app.model.WatchStatus
import com.canonly.app.notifications.CanonlyNotifier
import com.canonly.app.notifications.NotificationPreferences
import com.canonly.app.notifications.NotificationPreferencesStore
import com.canonly.app.notifications.NotificationScheduler
import java.io.File
import java.util.UUID
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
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

data class PendingRatingPrompt(
    val anilistId: Int,
    val title: String,
    val coverImageUrl: String?,
    val accentColor: Long,
    val initialRating: Int? = null
)

sealed interface ProgressSnackbarEvent {
    data class Undoable(
        val message: String,
        val snapshot: WatchlistUndoSnapshot
    ) : ProgressSnackbarEvent

    data class Info(val message: String) : ProgressSnackbarEvent
}

// ============================================================================
// HOME VIEWMODEL (Room-driven Up Next, Airing, Real Recommendations & For You)
// ============================================================================

data class HomeUiState(
    val heroAnime: Anime? = null,
    val secondaryWatching: List<Anime> = emptyList(),
    val isListEmpty: Boolean = true,
    val hasAnyWatchlistEntries: Boolean = false,
    val showSyncBanner: Boolean = false,
    val isAuthBusy: Boolean = false,
    val recommendations: List<Anime> = emptyList(),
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
    val myShowIds = entries
        .filter {
            !it.isDeleted &&
                (it.watchStatus == WatchStatus.WATCHING || it.watchStatus == WatchStatus.PLAN_TO_WATCH)
        }
        .mapTo(HashSet()) { it.anilistId }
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

    private val sheetTargetFlow = MutableStateFlow<WatchlistTarget?>(null)
    private val showRemoveConfirmFlow = MutableStateFlow(false)
    private val pendingCompletionFlow = MutableStateFlow<PendingCompletionPrompt?>(null)
    private val pendingRatingPromptFlow = MutableStateFlow<PendingRatingPrompt?>(null)
    private val bannerDismissedFlow = MutableStateFlow(false)

    private val _events = MutableSharedFlow<ProgressSnackbarEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<ProgressSnackbarEvent> = _events.asSharedFlow()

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

    val uiState: StateFlow<HomeUiState> = combine(
        combine(
            watchlistRepository.entries,
            watchlistRepository.allWatchedEpisodes,
            repository.animeCatalog,
            episodeGuideRepository?.watchlistGuidesByAnimeFlow ?: flowOf(emptyMap())
        ) { entries, watched, catalog, guidesByAnime ->
            HomeCatalogData(entries, watched, catalog, guidesByAnime)
        },
        combine(
            repository.airingWeek,
            repository.preferences,
            repository.cachedMaxAiredEpisodes,
            airingScheduleRepository?.state ?: flowOf<AiringScheduleState?>(null),
            notificationPreferencesStore?.preferencesFlow ?: flowOf(NotificationPreferences())
        ) { airingDays, prefs, maxAiredMap, liveAiringState, notifPrefs ->
            HomeEnvData(airingDays, prefs, maxAiredMap, liveAiringState, notifPrefs)
        },
        combine(
            recommendationsRepository?.observeForYouItems(watchlistRepository.entries) ?: flowOf(emptyList()),
            recommendationsRepository?.forYouFetchState ?: flowOf(ForYouFetchState()),
            recommendationsRepository?.observeDiscoveryState(watchlistRepository.entries) ?: flowOf(DiscoveryState()),
            recommendationsRepository?.observeBecauseFinished(watchlistRepository.entries) ?: flowOf(BecauseFinishedState())
        ) { forYou, forYouFetch, discovery, becauseFinished ->
            HomeRecData(forYou, forYouFetch, discovery, becauseFinished)
        },
        combine(
            sheetTargetFlow,
            showRemoveConfirmFlow,
            pendingCompletionFlow,
            pendingRatingPromptFlow
        ) { sheetTarget, showRemove, completion, ratingPrompt ->
            HomeOverlayData(sheetTarget, showRemove, completion, ratingPrompt)
        },
        combine(
            accountSyncController.authUser,
            accountSyncController.isAuthBusy,
            bannerDismissedFlow
        ) { authUser, isAuthBusy, bannerDismissed ->
            Triple(authUser, isAuthBusy, bannerDismissed)
        }
    ) { catalogData, envData, recData, overlays, (authUser, isAuthBusy, bannerDismissed) ->
        val sheetTarget = overlays.sheetTarget
        val showRemove = overlays.showRemove
        val completion = overlays.completion
        val ratingPrompt = overlays.ratingPrompt
        val entries = catalogData.entries
        val watchedEpisodes = catalogData.watched
        val guidesByAnime = catalogData.guidesByAnime
        val prefs = envData.prefs
        val maxAiredMap = envData.maxAiredMap
        val safeCatalog = contentFilter.filterAnimeList(catalogData.catalog)
        val allowedIds = safeCatalog.map { it.id }.toSet()
        val safeAiring = contentFilter.filterAiringSchedule(envData.airingDays, allowedIds)

        val entriesByAniId = entries.associateBy { it.anilistId }
        val watchedByAnime = watchedEpisodes.groupBy(
            keySelector = { it.anilistId },
            valueTransform = { it.episodeNumber }
        ).mapValues { (_, eps) -> eps.toSet() }
        val sampleByAniId = safeCatalog.mapNotNull { anime ->
            anime.anilistId?.let { id -> id to anime }
        }.toMap()

        // The week's schedule knows the exact time of the next episode
        val airTimes = envData.liveAiringState?.items.orEmpty()
            .associate { (it.anilistId to it.episodeNumber) to it.airingAtSeconds }

        // Room entries are ordered by updatedAt DESC -> first Watching is the most recently updated
        val watchingAnime = entries
            .filter { it.watchStatus == WatchStatus.WATCHING }
            .map { entry ->
                val dynamicGuide = guidesByAnime[entry.anilistId].orEmpty()
                entry.toWatchlistAnime(
                    watchedEpisodeNumbers = watchedByAnime[entry.anilistId].orEmpty(),
                    sampleBase = sampleByAniId[entry.anilistId],
                    maxAiredEpisode = maxAiredMap[entry.anilistId],
                    guideEpisodes = dynamicGuide,
                    isMalGuideSource = dynamicGuide.isNotEmpty()
                ).withAirTime(airTimes)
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

        val liveAiring = envData.liveAiringState
        val airingDays = if (airingScheduleRepository != null && liveAiring != null) {
            airingScheduleRepository.buildAiringDays(
                items = liveAiring.items,
                watchlistEntries = entries,
                filterMode = CalendarFilterMode.ALL_AIRING,
                mutedAnilistIds = envData.notifPrefs.mutedAnilistIds,
                notificationsEnabled = envData.notifPrefs.notificationsEnabled
            )
        } else {
            safeAiring
        }
        val airingPicks = homeAiringPicks(airingDays, entries)

        val activeSheet = sheetTarget?.let { target ->
            WatchlistSheetState(
                target = target,
                existingEntry = entriesByAniId[target.anilistId],
                showRemoveConfirm = showRemove
            )
        }

        val showBanner = entries.size >= 3 && authUser == null && !bannerDismissed

        val positiveCount = RecommendationEngine.countPositiveWatchlistEntries(entries)
        val isNewUserForSuggestions = positiveCount < RecommendationEngine.MIN_POSITIVE_ENTRIES_FOR_FOR_YOU

        HomeUiState(
            heroAnime = hero,
            secondaryWatching = secondary,
            isListEmpty = entries.isEmpty(),
            hasAnyWatchlistEntries = entries.isNotEmpty(),
            showSyncBanner = showBanner,
            isAuthBusy = isAuthBusy,
            recommendations = recs,
            positiveWatchlistCount = positiveCount,
            isNewUserForSuggestions = isNewUserForSuggestions,
            forYouItems = recData.forYou,
            isForYouLoading = recData.forYouFetch.isLoading && recData.forYou.isEmpty(),
            forYouErrorMessage = if (recData.forYou.isEmpty()) recData.forYouFetch.errorMessage else null,
            popularThisSeason = recData.discovery.popularThisSeason,
            allTimeFavourites = recData.discovery.allTimeFavourites,
            isDiscoveryLoading = recData.discovery.isLoading &&
                recData.discovery.popularThisSeason.isEmpty() &&
                recData.discovery.allTimeFavourites.isEmpty(),
            discoveryErrorMessage = if (
                recData.discovery.popularThisSeason.isEmpty() &&
                recData.discovery.allTimeFavourites.isEmpty()
            ) {
                recData.discovery.errorMessage
            } else {
                null
            },
            becauseFinishedTitle = recData.becauseFinished.seedTitle,
            becauseFinishedItems = recData.becauseFinished.items,
            isBecauseFinishedLoading = recData.becauseFinished.isLoading,
            discoverShows = if (isNewUserForSuggestions) {
                recData.discovery.starterShows
            } else {
                recData.forYou.take(DISCOVER_DECK_SIZE).map { it.anime }
            }.map { show ->
                val guide = sampleByAniId[show.anilistId]?.episodes.orEmpty()
                if (guide.isEmpty()) show else show.copy(episodes = guide.upToTotal(show.knownTotalEpisodes))
            },
            airingPicks = airingPicks,
            isAiringPreviewLoading = liveAiring?.isLoading == true && airingPicks.isEmpty(),
            skippableEpisodeCount = watchingAnime.sumOf { it.skippableCount },
            skippableHours = watchingAnime.sumOf { it.hoursSaved },
            preferences = prefs,
            sheetState = activeSheet,
            pendingCompletion = completion,
            pendingRatingPrompt = ratingPrompt
        )
    }.flowOn(computeContext)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    /** Called each time Home comes back on screen, so a day-old Home never shows old episodes. */
    fun onScreenShown() {
        viewModelScope.launch { airingScheduleRepository?.refreshWeek() }
        if (System.currentTimeMillis() - watchingCheckedAt > WATCHING_CHECK_INTERVAL_MS) {
            viewModelScope.launch {
                refreshWatchingShows(watchingIds(watchlistRepository.entries.first()))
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

    /** Asks whether a show with nothing left to watch should move to Completed. */
    fun offerCompletion(anime: Anime) {
        val target = anime.toWatchlistTarget() ?: return
        pendingCompletionFlow.value = PendingCompletionPrompt(anilistId = target.anilistId, title = target.title)
    }

    fun undoProgress(snapshot: WatchlistUndoSnapshot) {
        viewModelScope.launch {
            watchlistRepository.undo(snapshot)
        }
    }

    fun confirmMarkCompleted() {
        val pending = pendingCompletionFlow.value ?: return
        pendingCompletionFlow.value = null
        val currentState = uiState.value
        val heroMatch = currentState.heroAnime?.takeIf { it.resolveAniListIdOrNull() == pending.anilistId }
            ?: currentState.secondaryWatching.firstOrNull { it.resolveAniListIdOrNull() == pending.anilistId }
        viewModelScope.launch {
            val existing = watchlistRepository.entries.first().firstOrNull { it.anilistId == pending.anilistId }
            watchlistRepository.markAsCompleted(pending.anilistId)
            pendingRatingPromptFlow.value = PendingRatingPrompt(
                anilistId = pending.anilistId,
                title = pending.title,
                coverImageUrl = existing?.coverImageUrl ?: heroMatch?.coverImageUrl,
                accentColor = existing?.accentColor
                    ?: heroMatch?.accentColor?.let { it.toArgb().toLong() and 0xFFFFFFFFL }
                    ?: 0xFFE63946L,
                initialRating = existing?.rating
            )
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
        val sheet = uiState.value.sheetState ?: return
        val target = sheet.target
        val previousStatus = sheet.existingEntry?.watchStatus ?: WatchStatus.NONE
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
            if (status == WatchStatus.COMPLETED && previousStatus != WatchStatus.COMPLETED && rating == null) {
                pendingRatingPromptFlow.value = PendingRatingPrompt(
                    anilistId = target.anilistId,
                    title = target.title,
                    coverImageUrl = target.coverImageUrl,
                    accentColor = target.accentColor,
                    initialRating = null
                )
            }
        }
    }

    fun saveQuickRating(rating: Int) {
        val prompt = pendingRatingPromptFlow.value ?: return
        pendingRatingPromptFlow.value = null
        viewModelScope.launch {
            watchlistRepository.updateRating(prompt.anilistId, rating)
            _events.tryEmit(ProgressSnackbarEvent.Info("Saved $rating/10 for ${prompt.title}"))
        }
    }

    fun skipQuickRating() {
        pendingRatingPromptFlow.value = null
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
            val entries = watchlistRepository.entries.first()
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

    private data class HomeCatalogData(
        val entries: List<ListEntryEntity>,
        val watched: List<com.canonly.app.data.watchlist.WatchedEpisodeEntity>,
        val catalog: List<Anime>,
        val guidesByAnime: Map<Int, List<Episode>>
    )

    private data class HomeEnvData(
        val airingDays: List<AiringDay>,
        val prefs: AppPreferences,
        val maxAiredMap: Map<Int, Int>,
        val liveAiringState: AiringScheduleState?,
        val notifPrefs: NotificationPreferences
    )

    private data class HomeRecData(
        val forYou: List<RecommendedAnimeItem>,
        val forYouFetch: ForYouFetchState,
        val discovery: DiscoveryState,
        val becauseFinished: BecauseFinishedState
    )

    private data class HomeOverlayData(
        val sheetTarget: WatchlistTarget?,
        val showRemove: Boolean,
        val completion: PendingCompletionPrompt?,
        val ratingPrompt: PendingRatingPrompt?
    )

    private companion object {
        const val WATCHING_CHECK_INTERVAL_MS = 30L * 60L * 1_000L
        const val MAX_GUIDES_TO_LOAD = 20
        const val DISCOVER_DECK_SIZE = 8
    }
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
    private val sheetTargetFlow = MutableStateFlow<WatchlistTarget?>(null)
    private val showRemoveConfirmFlow = MutableStateFlow(false)
    private val pendingRatingPromptFlow = MutableStateFlow<PendingRatingPrompt?>(null)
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

    val uiState: StateFlow<SearchUiState> = combine(
        combine(
            searchContentFlow,
            watchlistRepository.entries,
            episodeGuideRepository?.watchlistGuidesByAnimeFlow ?: flowOf(emptyMap())
        ) { content, entries, guidesByAnime ->
            Triple(content, entries, guidesByAnime)
        },
        combine(repository.preferences, queryFlow, chipFlow, recentSearchesStore.searches) { prefs, query, chip, recent ->
            SearchInputs(prefs, query, chip, recent)
        },
        combine(
            sheetTargetFlow,
            showRemoveConfirmFlow,
            pendingRatingPromptFlow
        ) { target, showRemove, ratingPrompt ->
            Triple(target, showRemove, ratingPrompt)
        }
    ) { (content, entries, guidesByAnime), (prefs, query, chip, recent), (sheetTarget, showRemove, ratingPrompt) ->
        val entriesByAniId = entries.associateBy { it.anilistId }
        val enrichedContent = when (content) {
            is SearchContentState.Success -> {
                val mergedResults = content.results.map { anime ->
                    val aniId = anime.resolveAniListIdOrNull()
                    val entry = aniId?.let { entriesByAniId[it] }
                    val guide = aniId?.let { guidesByAnime[it] }.orEmpty()
                    val resolvedEpisodes = if (guide.isNotEmpty()) guide else anime.episodes
                    val isMalSource = guide.isNotEmpty() || anime.isMalGuideSource
                    if (entry != null) {
                        anime.copy(
                            episodes = resolvedEpisodes,
                            isMalGuideSource = isMalSource,
                            watchStatus = entry.watchStatus,
                            currentEpisode = entry.currentEpisode,
                            userRating = entry.rating
                        )
                    } else {
                        anime.copy(
                            episodes = resolvedEpisodes,
                            isMalGuideSource = isMalSource,
                            watchStatus = WatchStatus.NONE,
                            currentEpisode = 0,
                            userRating = null
                        )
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
            sheetState = activeSheet,
            pendingRatingPrompt = ratingPrompt,
            recentSearches = recent
        )
    }.flowOn(computeContext)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SearchUiState())

    private val currentPreferences: AppPreferences
        get() = repository.preferences.value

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
        val target = anime.toWatchlistTarget() ?: return
        showRemoveConfirmFlow.value = false
        sheetTargetFlow.value = target
    }

    fun saveWatchlistSheet(status: WatchStatus, rating: Int?, episodeProgress: Int) {
        val sheet = uiState.value.sheetState ?: return
        val target = sheet.target
        val previousStatus = sheet.existingEntry?.watchStatus ?: WatchStatus.NONE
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
            if (status == WatchStatus.COMPLETED && previousStatus != WatchStatus.COMPLETED && rating == null) {
                pendingRatingPromptFlow.value = PendingRatingPrompt(
                    anilistId = target.anilistId,
                    title = target.title,
                    coverImageUrl = target.coverImageUrl,
                    accentColor = target.accentColor,
                    initialRating = null
                )
            }
        }
    }

    fun saveQuickRating(rating: Int) {
        val prompt = pendingRatingPromptFlow.value ?: return
        pendingRatingPromptFlow.value = null
        viewModelScope.launch {
            watchlistRepository.updateRating(prompt.anilistId, rating)
        }
    }

    fun skipQuickRating() {
        pendingRatingPromptFlow.value = null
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
// CALENDAR VIEWMODEL (AniList airing for up to four weeks + Local Notifications)
// ============================================================================

data class CalendarUiState(
    val days: List<AiringDay> = emptyList(),
    val selectedDayId: String = "",
    val selectedDay: AiringDay? = null,
    val filterMode: CalendarFilterMode = CalendarFilterMode.ALL_AIRING,
    val dateRangeLabel: String = "",
    val totalEntriesInFilter: Int = 0,
    val isLoading: Boolean = true,
    val isLoadingMoreDays: Boolean = false,
    val canLoadMoreDays: Boolean = false,
    val errorMessage: String? = null,
    val notificationsEnabled: Boolean = true,
    val isNightMode: Boolean = false
)

class CalendarViewModel(
    private val repository: AnimeRepository,
    private val watchlistRepository: WatchlistRepository,
    private val airingScheduleRepository: AiringScheduleRepository,
    private val notificationPreferencesStore: NotificationPreferencesStore,
    private val appContext: Context? = null
) : ViewModel() {

    private val selectedDayIdFlow = MutableStateFlow("")
    private val explicitFilterModeFlow = MutableStateFlow<CalendarFilterMode?>(null)

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events: SharedFlow<String> = _events.asSharedFlow()

    init {
        retry(force = false)
    }

    fun retry(force: Boolean = true) {
        viewModelScope.launch {
            airingScheduleRepository.loadDays(FIRST_DAYS, force = force)
        }
    }

    /** The user is near the end of the row of days: get one more week, up to four weeks. */
    fun loadMoreDays() {
        val state = airingScheduleRepository.state.value
        if (state.isLoading || state.daysLoaded == 0 || state.daysLoaded >= AiringScheduleRepository.MAX_DAYS) return
        viewModelScope.launch {
            airingScheduleRepository.loadDays(state.daysLoaded + AiringScheduleRepository.DAYS_PER_LOAD)
        }
    }

    private companion object {
        const val FIRST_DAYS = 14
    }

    val uiState: StateFlow<CalendarUiState> = combine(
        combine(
            airingScheduleRepository.state,
            watchlistRepository.entries,
            notificationPreferencesStore.preferencesFlow
        ) { scheduleState, entries, notifPrefs ->
            Triple(scheduleState, entries, notifPrefs)
        },
        combine(
            repository.preferences,
            selectedDayIdFlow,
            explicitFilterModeFlow
        ) { prefs, selectedDayId, explicitFilter ->
            Triple(prefs, selectedDayId, explicitFilter)
        }
    ) { (scheduleState, entries, notifPrefs), (prefs, selectedId, explicitFilter) ->
        val hasWatching = entries.any { !it.isDeleted && it.watchStatus == WatchStatus.WATCHING }
        val activeFilter = explicitFilter ?: if (hasWatching) {
            CalendarFilterMode.MY_SHOWS
        } else {
            CalendarFilterMode.ALL_AIRING
        }

        val dayCount = scheduleState.daysLoaded.coerceAtLeast(AiringScheduleRepository.DAYS_PER_LOAD)
        val days = airingScheduleRepository.buildAiringDays(
            items = scheduleState.items,
            watchlistEntries = entries,
            filterMode = activeFilter,
            mutedAnilistIds = notifPrefs.mutedAnilistIds,
            notificationsEnabled = notifPrefs.notificationsEnabled,
            dayCount = dayCount
        )
        val currentDay = days.firstOrNull { it.id == selectedId } ?: days.firstOrNull()
        val totalEntries = days.sumOf { it.entries.size }

        CalendarUiState(
            days = days,
            selectedDayId = currentDay?.id ?: selectedId,
            selectedDay = currentDay,
            filterMode = activeFilter,
            dateRangeLabel = airingScheduleRepository.formatDateRangeLabel(dayCount),
            totalEntriesInFilter = totalEntries,
            isLoading = scheduleState.isLoading && scheduleState.items.isEmpty(),
            isLoadingMoreDays = scheduleState.isLoading && scheduleState.items.isNotEmpty(),
            canLoadMoreDays = scheduleState.daysLoaded in 1 until AiringScheduleRepository.MAX_DAYS,
            errorMessage = if (scheduleState.items.isEmpty()) scheduleState.errorMessage else null,
            notificationsEnabled = notifPrefs.notificationsEnabled,
            isNightMode = prefs.isNightMode
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CalendarUiState())

    fun selectDay(dayId: String) {
        selectedDayIdFlow.value = dayId
    }

    fun selectFilterMode(mode: CalendarFilterMode) {
        explicitFilterModeFlow.value = mode
    }

    /** The user tapped a bell and then allowed notifications: alerts must end up on. */
    fun enableBellForEntry(entry: AiringEntry) {
        val aniId = entry.anilistId ?: return
        viewModelScope.launch {
            notificationPreferencesStore.setNotificationsEnabled(true)
            notificationPreferencesStore.setMuted(aniId, false)
            appContext?.let { NotificationScheduler.syncMasterSchedule(it, true) }
            _events.tryEmit("Episode alerts enabled for ${entry.title}")
        }
    }

    fun toggleBellForEntry(entry: AiringEntry) {
        val aniId = entry.anilistId ?: return
        viewModelScope.launch {
            val prefs = notificationPreferencesStore.getSnapshot()
            if (!prefs.notificationsEnabled) {
                notificationPreferencesStore.setNotificationsEnabled(true)
                notificationPreferencesStore.setMuted(aniId, false)
                appContext?.let { NotificationScheduler.syncMasterSchedule(it, true) }
                _events.tryEmit("Episode alerts enabled for ${entry.title}")
            } else {
                val isNowMuted = notificationPreferencesStore.toggleMuted(aniId)
                if (isNowMuted) {
                    appContext?.let { NotificationScheduler.cancelForAnime(it, aniId) }
                    _events.tryEmit("Notifications muted for ${entry.title}")
                } else {
                    appContext?.let { NotificationScheduler.syncMasterSchedule(it, true) }
                    _events.tryEmit("Episode alerts enabled for ${entry.title}")
                }
            }
        }
    }

    fun onNotificationPermissionDenied() {
        _events.tryEmit("Allow notifications in Settings to receive episode alerts")
    }

    fun toggleNightMode() = repository.toggleNightMode()
}

// ============================================================================
// ANIMEBOT VIEWMODEL
// ============================================================================

data class BotUiState(
    val messages: List<BotMessage> = emptyList(),
    val questionsRemaining: Int = BotRemoteConfig.DEFAULT_BOT_DAILY_LIMIT,
    val dailyLimit: Int = BotRemoteConfig.DEFAULT_BOT_DAILY_LIMIT,
    val botEnabled: Boolean = true,
    val isSignedIn: Boolean = false,
    val isAuthBusy: Boolean = false,
    val isSending: Boolean = false,
    val draftInput: String = "",
    val addedAnimeIds: Set<String> = emptySet(),
    val isNightMode: Boolean = false,
    val sheetState: WatchlistSheetState? = null,
    val pendingRatingPrompt: PendingRatingPrompt? = null
)

class BotViewModel(
    private val repository: AnimeRepository,
    private val watchlistRepository: WatchlistRepository,
    private val accountSyncController: AccountSyncController = NoOpAccountSyncController,
    private val botUsageRepository: BotUsageRepository,
    private val remoteConfigProvider: BotRemoteConfigProvider = StaticBotRemoteConfigProvider(),
    private val botGateway: AnimeBotGateway,
    private val sessionStore: AnimeBotSessionStore = AnimeBotSessionStore()
) : ViewModel() {

    private val draftFlow = MutableStateFlow("")
    private val isSendingFlow = MutableStateFlow(false)
    private val sheetTargetFlow = MutableStateFlow<WatchlistTarget?>(null)
    private val showRemoveConfirmFlow = MutableStateFlow(false)
    private val pendingRatingPromptFlow = MutableStateFlow<PendingRatingPrompt?>(null)
    private var queuedPromptAfterSignIn: String? = null

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events: SharedFlow<String> = _events.asSharedFlow()

    private val usedTodayFlow: Flow<Int> = botUsageRepository.observeUsedToday(
        accountSyncController.authUser.map { it?.uid }
    )

    init {
        viewModelScope.launch {
            remoteConfigProvider.refresh()
        }
        viewModelScope.launch {
            accountSyncController.authUser
                .map { it?.uid }
                .distinctUntilChanged()
                .collect { uid ->
                    if (!uid.isNullOrBlank()) {
                        botUsageRepository.getUsedToday(uid)
                        val queued = queuedPromptAfterSignIn
                        if (!queued.isNullOrBlank()) {
                            queuedPromptAfterSignIn = null
                            sendQuestion(queued)
                        }
                    }
                }
        }
        viewModelScope.launch {
            sessionStore.pendingPrompt.collect { pending ->
                if (pending != null) {
                    val consumed = sessionStore.consumePendingPrompt() ?: return@collect
                    val currentUser = accountSyncController.authUser.value
                    if (currentUser != null) {
                        sendQuestion(consumed.text)
                    } else {
                        queuedPromptAfterSignIn = consumed.text
                    }
                }
            }
        }
    }

    val uiState: StateFlow<BotUiState> = combine(
        combine(
            sessionStore.messages,
            remoteConfigProvider.configFlow,
            usedTodayFlow,
            isSendingFlow
        ) { msgs, remoteCfg, usedToday, isSending ->
            BotCoreData(msgs, remoteCfg, usedToday, isSending)
        },
        combine(
            accountSyncController.authUser,
            accountSyncController.isAuthBusy,
            repository.animeCatalog,
            watchlistRepository.entries
        ) { authUser, isAuthBusy, catalog, entries ->
            BotAccountData(authUser, isAuthBusy, catalog, entries)
        },
        combine(repository.preferences, draftFlow) { prefs, draft ->
            prefs to draft
        },
        combine(sheetTargetFlow, showRemoveConfirmFlow, pendingRatingPromptFlow) { target, showRemove, ratingPrompt ->
            Triple(target, showRemove, ratingPrompt)
        }
    ) { core, account, (prefs, draft), (sheetTarget, showRemove, ratingPrompt) ->
        val entriesByAniId = account.entries.associateBy { it.anilistId }
        val inListIds = buildSet {
            account.entries.forEach { entry ->
                add("anilist_${entry.anilistId}")
                account.catalog.firstOrNull { it.anilistId == entry.anilistId }?.let { add(it.id) }
            }
        }
        val activeSheet = sheetTarget?.let { target ->
            WatchlistSheetState(
                target = target,
                existingEntry = entriesByAniId[target.anilistId],
                showRemoveConfirm = showRemove
            )
        }
        val limit = core.remoteCfg.dailyLimit.coerceAtLeast(1)
        val remaining = (limit - core.usedToday).coerceAtLeast(0)
        BotUiState(
            messages = core.messages,
            questionsRemaining = remaining,
            dailyLimit = limit,
            botEnabled = core.remoteCfg.botEnabled,
            isSignedIn = account.authUser != null,
            isAuthBusy = account.isAuthBusy,
            isSending = core.isSending,
            draftInput = draft,
            addedAnimeIds = inListIds,
            isNightMode = prefs.isNightMode,
            sheetState = activeSheet,
            pendingRatingPrompt = ratingPrompt
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BotUiState())

    fun onDraftChange(value: String) {
        draftFlow.value = value
    }

    fun signInWithGoogle(activityContext: Context) {
        viewModelScope.launch {
            when (val result = accountSyncController.signInWithGoogle(activityContext)) {
                is GoogleAuthResult.Error -> _events.tryEmit(result.message)
                is GoogleAuthResult.Success, GoogleAuthResult.Cancelled -> Unit
            }
        }
    }

    fun sendCurrentDraft() {
        val text = draftFlow.value.trim()
        if (text.isNotEmpty() && !isSendingFlow.value) {
            draftFlow.value = ""
            sendQuestion(text)
        }
    }

    fun sendSuggestion(prompt: String) {
        sendQuestion(prompt)
    }

    private fun sendQuestion(rawQuestion: String) {
        val trimmed = rawQuestion.trim()
        if (trimmed.isEmpty() || isSendingFlow.value) return

        val currentUser = accountSyncController.authUser.value ?: return
        botUsageRepository.refreshDayBoundary()

        // Set before any network call, so a double tap cannot send the question twice.
        isSendingFlow.value = true
        viewModelScope.launch {
            try {
                val remoteCfg = remoteConfigProvider.refresh()
                val usedToday = if (remoteCfg.botEnabled) botUsageRepository.getUsedToday(currentUser.uid) else 0
                when {
                    !remoteCfg.botEnabled -> _events.tryEmit("AnimeBot is resting, back soon")
                    usedToday >= remoteCfg.dailyLimit -> _events.tryEmit("Daily limit reached — resets at midnight")
                    else -> askGateway(trimmed, currentUser.uid, remoteCfg)
                }
            } finally {
                isSendingFlow.value = false
            }
        }
    }

    private suspend fun askGateway(question: String, uid: String, remoteCfg: BotRemoteConfig) {
        val historyForModel = sessionStore.getHistoryForModel()
        sessionStore.appendMessage(
            BotMessage(id = "user_${System.nanoTime()}", sender = BotSender.USER, text = question)
        )
        CanonlyAnalytics.logBotMessage()
        try {
            val entries = watchlistRepository.entries.first()
            val contextNote = buildUserContextNote(entries)
            val hideTitles = repository.preferences.value.hideEpisodeTitles
            val reply = botGateway.ask(
                userMessage = question,
                recentHistory = historyForModel,
                hideEpisodeTitles = hideTitles,
                userContextNote = contextNote,
                remoteConfig = remoteCfg
            )
            sessionStore.appendMessage(
                BotMessage(
                    id = "bot_${System.nanoTime()}",
                    sender = BotSender.BOT,
                    text = reply.text,
                    animeCards = reply.animeCards
                )
            )
            botUsageRepository.recordSuccessfulReply(uid)
        } catch (e: TimeoutCancellationException) {
            sessionStore.appendMessage(
                BotMessage(
                    id = "bot_err_${System.nanoTime()}",
                    sender = BotSender.BOT,
                    text = FirebaseAnimeBotGateway.toFriendlyErrorMessage(e),
                    isError = true
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            sessionStore.appendMessage(
                BotMessage(
                    id = "bot_err_${System.nanoTime()}",
                    sender = BotSender.BOT,
                    text = FirebaseAnimeBotGateway.toFriendlyErrorMessage(e),
                    isError = true
                )
            )
        }
    }

    private fun buildUserContextNote(entries: List<ListEntryEntity>): String? {
        val active = entries.filter { !it.isDeleted }
        if (active.isEmpty()) return null
        val prioritized = (active.filter { it.watchStatus == WatchStatus.WATCHING } +
            active.filter { it.watchStatus == WatchStatus.COMPLETED })
            .distinctBy { it.anilistId }
            .take(3)
        if (prioritized.isEmpty()) return null
        return prioritized.joinToString("; ") { entry ->
            "${entry.title} (anilistId=${entry.anilistId}, status=${entry.watchStatus.name}, ep=${entry.currentEpisode})"
        }
    }

    fun openAnimeCardSheet(card: BotAnimeCard) {
        viewModelScope.launch {
            val existingAnime = repository.observeAnime(card.animeId).first()
            val target = existingAnime?.toWatchlistTarget() ?: WatchlistTarget(
                anilistId = card.anilistId,
                malId = card.malId,
                title = card.title,
                coverImageUrl = card.coverImageUrl,
                accentColor = card.accentColor.toArgb().toLong() and 0xFFFFFFFFL,
                totalEpisodes = card.knownTotalEpisodes,
                format = card.format,
                durationMinutes = card.episodeDurationMinutes ?: 23
            )
            showRemoveConfirmFlow.value = false
            sheetTargetFlow.value = target
        }
    }

    fun openRecommendationSheet(animeId: String) {
        val sample = repository.animeCatalog.value.firstOrNull { it.id == animeId } ?: return
        val target = sample.toWatchlistTarget() ?: return
        showRemoveConfirmFlow.value = false
        sheetTargetFlow.value = target
    }

    fun saveWatchlistSheet(status: WatchStatus, rating: Int?, episodeProgress: Int) {
        val sheet = uiState.value.sheetState ?: return
        val target = sheet.target
        val previousStatus = sheet.existingEntry?.watchStatus ?: WatchStatus.NONE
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
            if (status == WatchStatus.COMPLETED && previousStatus != WatchStatus.COMPLETED && rating == null) {
                pendingRatingPromptFlow.value = PendingRatingPrompt(
                    anilistId = target.anilistId,
                    title = target.title,
                    coverImageUrl = target.coverImageUrl,
                    accentColor = target.accentColor,
                    initialRating = null
                )
            }
        }
    }

    fun saveQuickRating(rating: Int) {
        val prompt = pendingRatingPromptFlow.value ?: return
        pendingRatingPromptFlow.value = null
        viewModelScope.launch {
            watchlistRepository.updateRating(prompt.anilistId, rating)
            _events.tryEmit("Saved $rating/10 for ${prompt.title}")
        }
    }

    fun skipQuickRating() {
        pendingRatingPromptFlow.value = null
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

    private data class BotCoreData(
        val messages: List<BotMessage>,
        val remoteCfg: BotRemoteConfig,
        val usedToday: Int,
        val isSending: Boolean
    )

    private data class BotAccountData(
        val authUser: AuthUser?,
        val isAuthBusy: Boolean,
        val catalog: List<Anime>,
        val entries: List<ListEntryEntity>
    )
}

// ============================================================================
// PROFILE VIEWMODEL (5 Status Tabs & Stats Computed Strictly From Room)
// ============================================================================

enum class ImportSourceTab(val label: String) {
    ANILIST("AniList"),
    MYANIMELIST("MyAnimeList")
}

data class ListImportUiState(
    val isSheetOpen: Boolean = false,
    val selectedSource: ImportSourceTab = ImportSourceTab.ANILIST,
    val anilistUsername: String = "",
    val selectedMalFileName: String? = null,
    val selectedMalUriString: String? = null,
    val isRunning: Boolean = false,
    val processedCount: Int = 0,
    val totalCount: Int = 0,
    val phaseText: String = "",
    val summaryMessage: String? = null,
    val errorMessage: String? = null
) {
    val showBanner: Boolean
        get() = !isSheetOpen && (isRunning || summaryMessage != null || errorMessage != null)
}

data class ProfileUiState(
    val totalWatchlistCount: Int = 0,
    val totalEpisodesWatched: Int = 0,
    val totalFillerSkipped: Int = 0,
    val totalHoursSaved: Int = 0,
    val preferences: AppPreferences = AppPreferences(),
    val notificationsEnabled: Boolean = true,
    val authUser: AuthUser? = null,
    val syncState: SyncState = SyncState.IDLE,
    val isAuthBusy: Boolean = false,
    val showSignOutUnsyncedDialog: Boolean = false,
    val showDeleteAccountDialog: Boolean = false,
    val importState: ListImportUiState = ListImportUiState()
)

class ProfileViewModel(
    private val repository: AnimeRepository,
    private val watchlistRepository: WatchlistRepository,
    private val contentFilter: ContentFilter,
    private val accountSyncController: AccountSyncController = NoOpAccountSyncController,
    private val episodeGuideRepository: EpisodeGuideRepository? = null,
    private val notificationPreferencesStore: NotificationPreferencesStore? = null,
    private val appContext: Context? = null
) : ViewModel() {

    private val showSignOutUnsyncedFlow = MutableStateFlow(false)
    private val showDeleteAccountFlow = MutableStateFlow(false)
    private val importUiFlow = MutableStateFlow(ListImportUiState())
    private var trackedImportWorkId: UUID? = null

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events: SharedFlow<String> = _events.asSharedFlow()

    val uiState: StateFlow<ProfileUiState> = combine(
        combine(
            watchlistRepository.entries,
            watchlistRepository.allWatchedEpisodes,
            episodeGuideRepository?.watchlistGuidesByAnimeFlow ?: flowOf(emptyMap())
        ) { entries, watched, guidesByAnime ->
            Triple(entries, watched, guidesByAnime)
        },
        combine(
            repository.preferences,
            notificationPreferencesStore?.preferencesFlow ?: flowOf(NotificationPreferences())
        ) { prefs, notifPrefs ->
            prefs to notifPrefs
        },
        combine(
            accountSyncController.authUser,
            accountSyncController.syncState,
            accountSyncController.isAuthBusy
        ) { authUser, syncState, isAuthBusy ->
            Triple(authUser, syncState, isAuthBusy)
        },
        combine(
            showSignOutUnsyncedFlow,
            showDeleteAccountFlow,
            importUiFlow
        ) { showSignOut, showDelete, importState ->
            Triple(showSignOut, showDelete, importState)
        }
    ) { (entries, watchedEpisodes, guidesByAnime), (prefs, notifPrefs), (authUser, syncState, isAuthBusy), (showSignOut, showDelete, importState) ->
        val stats = watchlistRepository.computeStats(entries, watchedEpisodes, guidesByAnime)

        ProfileUiState(
            totalWatchlistCount = entries.size,
            totalEpisodesWatched = stats.totalEpisodesWatched,
            totalFillerSkipped = stats.totalFillerSkipped,
            totalHoursSaved = stats.totalHoursSaved,
            preferences = prefs,
            notificationsEnabled = notifPrefs.notificationsEnabled,
            authUser = authUser,
            syncState = syncState,
            isAuthBusy = isAuthBusy,
            showSignOutUnsyncedDialog = showSignOut,
            showDeleteAccountDialog = showDelete,
            importState = importState
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProfileUiState())

    init {
        observeListImportWork()
    }

    private fun observeListImportWork() {
        val ctx = appContext ?: return
        val wm = runCatching { WorkManager.getInstance(ctx.applicationContext) }.getOrNull() ?: return
        viewModelScope.launch {
            wm.getWorkInfosForUniqueWorkFlow(ListImportWorker.UNIQUE_WORK_NAME).collect { workInfos ->
                val info = workInfos.firstOrNull() ?: return@collect
                if (info.state == WorkInfo.State.ENQUEUED || info.state == WorkInfo.State.RUNNING) {
                    trackedImportWorkId = info.id
                }
                if (trackedImportWorkId != info.id) return@collect

                when (info.state) {
                    WorkInfo.State.ENQUEUED,
                    WorkInfo.State.BLOCKED -> {
                        importUiFlow.update {
                            it.copy(
                                isRunning = true,
                                phaseText = "Preparing import\u2026",
                                summaryMessage = null,
                                errorMessage = null
                            )
                        }
                    }
                    WorkInfo.State.RUNNING -> {
                        val processed = info.progress.getInt(ListImportWorker.KEY_PROCESSED, 0)
                        val total = info.progress.getInt(ListImportWorker.KEY_TOTAL, 0)
                        val phase = info.progress.getString(ListImportWorker.KEY_PHASE).orEmpty()
                        importUiFlow.update {
                            it.copy(
                                isRunning = true,
                                processedCount = processed,
                                totalCount = total,
                                phaseText = phase.ifBlank {
                                    if (total > 0) "Importing $processed of $total" else "Importing\u2026"
                                },
                                summaryMessage = null,
                                errorMessage = null
                            )
                        }
                    }
                    WorkInfo.State.SUCCEEDED -> {
                        val summary = info.outputData.getString(ListImportWorker.KEY_SUMMARY)
                            ?: "Import complete"
                        importUiFlow.update {
                            it.copy(
                                isRunning = false,
                                processedCount = it.totalCount,
                                summaryMessage = summary,
                                errorMessage = null
                            )
                        }
                    }
                    WorkInfo.State.FAILED -> {
                        val error = info.outputData.getString(ListImportWorker.KEY_ERROR_MESSAGE)
                            ?: "Import failed. Try again."
                        importUiFlow.update {
                            it.copy(
                                isRunning = false,
                                errorMessage = error
                            )
                        }
                    }
                    WorkInfo.State.CANCELLED -> {
                        importUiFlow.update {
                            it.copy(
                                isRunning = false
                            )
                        }
                    }
                }
            }
        }
    }

    fun openImportSheet() {
        importUiFlow.update { it.copy(isSheetOpen = true) }
    }

    fun dismissImportSheet() {
        importUiFlow.update { it.copy(isSheetOpen = false) }
    }

    fun dismissImportBanner() {
        importUiFlow.update {
            it.copy(
                summaryMessage = null,
                errorMessage = null
            )
        }
    }

    fun selectImportSource(source: ImportSourceTab) {
        importUiFlow.update {
            it.copy(selectedSource = source, errorMessage = null)
        }
    }

    fun onAniListUsernameChanged(username: String) {
        importUiFlow.update {
            it.copy(anilistUsername = username, errorMessage = null)
        }
    }

    fun onMalFilePicked(uri: Uri?) {
        val ctx = appContext ?: return
        if (uri == null) return
        val fileName = resolveDisplayName(ctx, uri)
        val lowerName = fileName.orEmpty().lowercase()
        val uriLower = uri.toString().lowercase()
        val isXmlOrGzip = lowerName.endsWith(".xml") ||
            lowerName.endsWith(".xml.gz") ||
            lowerName.endsWith(".gz") ||
            uriLower.endsWith(".xml") ||
            uriLower.endsWith(".xml.gz") ||
            (ctx.contentResolver.getType(uri)?.let { mime ->
                mime.contains("xml", ignoreCase = true) || mime.contains("gzip", ignoreCase = true)
            } == true)

        if (!isXmlOrGzip) {
            importUiFlow.update {
                it.copy(
                    errorMessage = "Choose a MyAnimeList .xml or .xml.gz export file",
                    selectedMalFileName = fileName,
                    selectedMalUriString = null
                )
            }
            return
        }

        importUiFlow.update {
            it.copy(
                selectedMalFileName = fileName ?: "mal_export.xml",
                selectedMalUriString = uri.toString(),
                errorMessage = null,
                summaryMessage = null
            )
        }
    }

    fun startAniListImport() {
        val ctx = appContext ?: return
        val username = importUiFlow.value.anilistUsername.trim()
        if (username.isEmpty()) {
            importUiFlow.update { it.copy(errorMessage = "Enter your AniList username") }
            return
        }
        importUiFlow.update {
            it.copy(
                isRunning = true,
                processedCount = 0,
                totalCount = 0,
                phaseText = "Fetching AniList list\u2026",
                summaryMessage = null,
                errorMessage = null
            )
        }
        trackedImportWorkId = ListImportWorker.enqueueAniListImport(ctx, username)
    }

    fun startMalImport() {
        val ctx = appContext ?: return
        val state = importUiFlow.value
        val uriStr = state.selectedMalUriString ?: run {
            importUiFlow.update { it.copy(errorMessage = "Pick your MAL .xml or .xml.gz file first") }
            return
        }
        val uri = Uri.parse(uriStr)
        val fileName = state.selectedMalFileName

        importUiFlow.update {
            it.copy(
                isRunning = true,
                processedCount = 0,
                totalCount = 0,
                phaseText = "Preparing MyAnimeList file\u2026",
                summaryMessage = null,
                errorMessage = null
            )
        }

        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val tempFile = copyUriToTempImportFile(ctx, uri, fileName)
            if (tempFile == null) {
                importUiFlow.update {
                    it.copy(
                        isRunning = false,
                        errorMessage = "Could not open the selected file. Try picking it again."
                    )
                }
                return@launch
            }
            trackedImportWorkId = ListImportWorker.enqueueMalImport(
                context = ctx,
                tempFilePath = tempFile.absolutePath,
                fileUriString = uriStr,
                fileNameHint = fileName
            )
        }
    }

    private fun copyUriToTempImportFile(context: Context, uri: Uri, fileName: String?): File? {
        return runCatching {
            val dir = File(context.cacheDir, "imports").apply { mkdirs() }
            val ext = if (fileName?.endsWith(".gz", ignoreCase = true) == true) ".xml.gz" else ".xml"
            val outFile = File(dir, "mal_import_${System.currentTimeMillis()}$ext")
            context.contentResolver.openInputStream(uri)?.use { input ->
                outFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            } ?: return null
            outFile
        }.getOrNull()
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) cursor.getString(idx) else null
                    } else null
                }
        }.getOrNull() ?: uri.lastPathSegment
    }

    fun signInWithGoogle(activityContext: Context) {
        viewModelScope.launch {
            when (val result = accountSyncController.signInWithGoogle(activityContext)) {
                is GoogleAuthResult.Error -> _events.tryEmit(result.message)
                is GoogleAuthResult.Success, GoogleAuthResult.Cancelled -> Unit
            }
        }
    }

    fun requestSignOut() {
        viewModelScope.launch {
            if (watchlistRepository.hasPendingSync()) {
                showSignOutUnsyncedFlow.value = true
            } else {
                accountSyncController.signOut()
            }
        }
    }

    fun confirmSignOutAnyway() {
        showSignOutUnsyncedFlow.value = false
        viewModelScope.launch {
            accountSyncController.signOut()
        }
    }

    fun dismissSignOutDialog() {
        showSignOutUnsyncedFlow.value = false
    }

    fun requestDeleteAccount() {
        showDeleteAccountFlow.value = true
    }

    fun confirmDeleteAccount(activityContext: Context) {
        showDeleteAccountFlow.value = false
        viewModelScope.launch {
            when (val result = accountSyncController.deleteAccount(activityContext)) {
                DeleteAccountResult.Success -> _events.tryEmit("Account and local list deleted")
                DeleteAccountResult.Cancelled -> _events.tryEmit("Account not deleted")
                is DeleteAccountResult.Error -> _events.tryEmit(result.message)
            }
        }
    }

    fun dismissDeleteAccountDialog() {
        showDeleteAccountFlow.value = false
    }

    fun retrySyncNow() {
        accountSyncController.triggerManualSync()
    }

    fun toggleNightMode() = repository.toggleNightMode()
    fun toggleSkipFiller() = repository.toggleSkipFiller()
    fun toggleHideEpisodeTitles() = repository.toggleHideEpisodeTitles()

    fun setEpisodeNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            notificationPreferencesStore?.setNotificationsEnabled(enabled)
            appContext?.let { NotificationScheduler.syncMasterSchedule(it, enabled) }
        }
    }

    fun onNotificationPermissionDenied() {
        viewModelScope.launch {
            notificationPreferencesStore?.setNotificationsEnabled(false)
            appContext?.let { NotificationScheduler.cancelAllScheduledAlerts(it) }
            _events.tryEmit("Allow notifications in Settings to receive episode alerts")
        }
    }

    fun sendDebugTestNotification() {
        val ctx = appContext ?: return
        if (!CanonlyNotifier.hasNotificationPermission(ctx)) {
            _events.tryEmit("Allow notifications in Settings to receive episode alerts")
            return
        }
        viewModelScope.launch {
            val entries = watchlistRepository.entries.first()
            val targetEntry = entries.firstOrNull { !it.isDeleted && it.watchStatus == WatchStatus.WATCHING }
                ?: entries.firstOrNull { !it.isDeleted }
            val anilistId = targetEntry?.anilistId ?: 113415
            val title = targetEntry?.title ?: "Jujutsu Kaisen"
            val nextEp = (targetEntry?.currentEpisode ?: 4) + 1
            val guide = episodeGuideRepository?.getMergedGuideEpisodes(anilistId).orEmpty()
            val epType = guide.firstOrNull { it.number == nextEp }?.type ?: EpisodeType.CANON
            val skipFiller = uiState.value.preferences.skipFillerEnabled
            val posted = CanonlyNotifier.postEpisodeNotification(
                context = ctx,
                anilistId = anilistId,
                title = title,
                episodeNumber = nextEp,
                isFillerOrRecap = epType != EpisodeType.CANON,
                skipFillerEnabled = skipFiller
            )
            if (posted) {
                _events.tryEmit("Test notification sent for $title · Ep $nextEp")
            }
        }
    }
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
    /** Plain episode list, shown while there is no filler guide. */
    val basicEpisodes: List<Episode> = emptyList(),
    val isGuideLoading: Boolean = false,
    val hasGuideFailed: Boolean = false,
    val anime: Anime? = null,
    val isLoading: Boolean = true,
    val isBlocked: Boolean = false,
    val errorMessage: String? = null,
    val displayRows: List<EpisodeDisplayRow> = emptyList(),
    val expandedBlockStarts: Set<Int> = emptySet(),
    /** Filler is folded away in the episode list. */
    val isStoryOnly: Boolean = true,
    val showFillerGuideDialog: Boolean = false,
    val showReportMistakeDialog: Boolean = false,
    val preferences: AppPreferences = AppPreferences(),
    val notificationsEnabled: Boolean = true,
    val isNotificationMuted: Boolean = false,
    val fansAlsoLiked: List<RecommendedAnimeItem> = emptyList(),
    val isFansAlsoLikedLoading: Boolean = false,
    val sheetState: WatchlistSheetState? = null,
    val pendingMarkRangeEpisode: Int? = null,
    val pendingUnmarkFromEpisode: Int? = null,
    val pendingCompletion: PendingCompletionPrompt? = null,
    val pendingRatingPrompt: PendingRatingPrompt? = null
)

class AnimeDetailViewModel(
    private val animeId: String,
    private val repository: AnimeRepository,
    private val watchlistRepository: WatchlistRepository,
    private val contentFilter: ContentFilter = ContentFilter(),
    private val episodeGuideRepository: EpisodeGuideRepository? = null,
    private val notificationPreferencesStore: NotificationPreferencesStore? = null,
    private val recommendationsRepository: RecommendationsRepository? = null,
    private val botSessionStore: AnimeBotSessionStore? = null,
    private val appContext: Context? = null,
    // The app passes a background dispatcher so list building never blocks scrolling.
    // Do not do this in a ViewModel that feeds a text field: typing would lag.
    private val computeContext: CoroutineContext = EmptyCoroutineContext
) : ViewModel() {

    private val expandedBlocksFlow = MutableStateFlow<Set<Int>>(emptySet())
    // What the user picked on this page. Null follows the Skip filler setting.
    private val storyOnlyChoiceFlow = MutableStateFlow<Boolean?>(null)
    private val showGuideDialogFlow = MutableStateFlow(false)
    private val showReportMistakeFlow = MutableStateFlow(false)
    private val isLoadingFlow = MutableStateFlow(true)
    private val isBlockedFlow = MutableStateFlow(false)
    private val errorMessageFlow = MutableStateFlow<String?>(null)
    private val fansAlsoLikedRawFlow = MutableStateFlow<List<RecommendedAnimeItem>>(emptyList())
    private val isFansAlsoLikedLoadingFlow = MutableStateFlow(false)

    private val sheetTargetFlow = MutableStateFlow<WatchlistTarget?>(null)
    private val showRemoveConfirmFlow = MutableStateFlow(false)
    private val pendingMarkRangeFlow = MutableStateFlow<Int?>(null)
    private val pendingUnmarkFromFlow = MutableStateFlow<Int?>(null)
    private val pendingCompletionFlow = MutableStateFlow<PendingCompletionPrompt?>(null)
    private val pendingRatingPromptFlow = MutableStateFlow<PendingRatingPrompt?>(null)

    private val _events = MutableSharedFlow<ProgressSnackbarEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<ProgressSnackbarEvent> = _events.asSharedFlow()

    private val localAnilistId: Int? =
        AniListRepository.coreSampleToAniListId[animeId] ?: AniListRepository.extractAniListId(animeId)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val guideSnapshotFlow: Flow<EpisodeGuideSnapshot> =
        repository.observeAnime(animeId).flatMapLatest { observed ->
            val resolvedId = observed?.resolveAniListIdOrNull() ?: localAnilistId
            if (resolvedId != null && episodeGuideRepository != null) {
                episodeGuideRepository.observeGuideSnapshot(resolvedId)
            } else {
                flowOf(EpisodeGuideSnapshot())
            }
        }

    init {
        refreshDetail()
        if (episodeGuideRepository != null) {
            viewModelScope.launch {
                repository.observeAnime(animeId)
                    .map { observed ->
                        if (observed != null && contentFilter.isAllowed(observed)) {
                            observed.resolveAniListIdOrNull()?.let { aniId ->
                                GuideLoadKey(
                                    anilistId = aniId,
                                    malId = observed.malId,
                                    format = observed.format,
                                    knownTotalEpisodes = observed.knownTotalEpisodes,
                                    durationMinutes = observed.episodeDurationMinutes
                                )
                            }
                        } else {
                            null
                        }
                    }
                    .distinctUntilChanged()
                    .collect { key ->
                        if (key != null) {
                            episodeGuideRepository.requestGuideLoadAsync(
                                anilistId = key.anilistId,
                                malId = key.malId,
                                format = key.format,
                                knownTotalEpisodes = key.knownTotalEpisodes,
                                durationMinutes = key.durationMinutes
                            )
                        }
                    }
            }
        }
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
                    } else {
                        val aniId = fetched?.resolveAniListIdOrNull()
                        if (aniId != null) {
                            loadFansAlsoLiked(aniId)
                        }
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

    private fun loadFansAlsoLiked(anilistId: Int) {
        val repo = recommendationsRepository ?: return
        viewModelScope.launch {
            isFansAlsoLikedLoadingFlow.value = true
            try {
                fansAlsoLikedRawFlow.value = repo.fetchFansAlsoLikedForDetail(
                    anilistId = anilistId,
                    watchlistIds = emptySet()
                )
            } finally {
                isFansAlsoLikedLoadingFlow.value = false
            }
        }
    }

    val uiState: StateFlow<AnimeDetailUiState> = combine(
        combine(
            repository.observeAnime(animeId),
            watchlistRepository.entries,
            watchlistRepository.allWatchedEpisodes,
            guideSnapshotFlow,
            notificationPreferencesStore?.preferencesFlow ?: flowOf(NotificationPreferences())
        ) { observedAnime, entries, watchedRows, guideSnapshot, notifPrefs ->
            DetailSourceData(observedAnime, entries, watchedRows, guideSnapshot, notifPrefs)
        },
        combine(
            repository.preferences,
            expandedBlocksFlow,
            showGuideDialogFlow,
            showReportMistakeFlow,
            storyOnlyChoiceFlow
        ) { prefs, expanded, showGuide, showReport, storyOnlyChoice ->
            DetailUiPrefs(prefs, expanded, showGuide, showReport, storyOnlyChoice ?: prefs.skipFillerEnabled)
        },
        combine(
            isLoadingFlow,
            isBlockedFlow,
            errorMessageFlow,
            fansAlsoLikedRawFlow,
            isFansAlsoLikedLoadingFlow
        ) { loading, blocked, error, rawFans, fansLoading ->
            DetailLoadAndRecs(loading, blocked, error, rawFans, fansLoading)
        },
        combine(
            sheetTargetFlow,
            showRemoveConfirmFlow,
            pendingMarkRangeFlow,
            pendingUnmarkFromFlow,
            pendingCompletionFlow
        ) { sheetTarget, showRemove, markRangeEp, unmarkFromEp, completion ->
            DetailDialogHolders(sheetTarget, showRemove, markRangeEp, unmarkFromEp, completion)
        },
        pendingRatingPromptFlow
    ) { sourceData, uiPrefs, loadRecs, dialogs, ratingPrompt ->
        val loading = loadRecs.loading
        val blocked = loadRecs.blocked
        val error = loadRecs.error
        val observedAnime = sourceData.observedAnime
        val entries = sourceData.entries
        val watchedRows = sourceData.watchedRows
        val guideSnapshot = sourceData.guideSnapshot
        val notifPrefs = sourceData.notifPrefs

        val failsFilter = observedAnime != null && !contentFilter.isAllowed(observedAnime)
        val effectiveBlocked = blocked || failsFilter
        // A show from the user's own list opens at once, also without internet
        val savedAnime = if (observedAnime == null) {
            entries.firstOrNull { it.anilistId == localAnilistId && !it.isDeleted }
                ?.toWatchlistAnime(watchedEpisodeNumbers = emptySet())
        } else {
            null
        }
        val baseAnime = if (effectiveBlocked) null else observedAnime ?: savedAnime

        val resolvedAniId = baseAnime?.resolveAniListIdOrNull()
        val matchedEntry = resolvedAniId?.let { id -> entries.firstOrNull { it.anilistId == id } }
        val watchedSet = if (resolvedAniId != null) {
            watchedRows.filter { it.anilistId == resolvedAniId }.mapTo(HashSet()) { it.episodeNumber }
        } else {
            emptySet()
        }

        val enrichedAnime = baseAnime?.let { anime ->
            val rawGuide = if (guideSnapshot.episodes.isNotEmpty()) {
                guideSnapshot.episodes
            } else {
                anime.episodes
            }
            // Some guides run on into later seasons that AniList lists as their own shows
            val ownEpisodes = rawGuide.upToTotal(anime.knownTotalEpisodes)
            // Wait for the last page, or a long show would first fill up with rows that have no name
            val allEpisodes = if (guideSnapshot.isLoadingMore) {
                ownEpisodes
            } else {
                ownEpisodes.withMissingEpisodes(anime.maxAiredEpisode)
            }
            val updatedEpisodes = allEpisodes.map { ep ->
                ep.copy(title = anime.nameOf(ep), isWatched = ep.number in watchedSet)
            }
            val resolvedTotal = if (anime.totalEpisodes > 0) {
                anime.totalEpisodes
            } else {
                updatedEpisodes.size
            }
            // Without internet the list still knows the cover, and the phone has the picture saved
            val savedCover = matchedEntry?.takeIf { anime.coverImageUrl == null && it.coverImageUrl != null }
            anime.copy(
                coverImageUrl = anime.coverImageUrl ?: savedCover?.coverImageUrl,
                accentColor = savedCover?.toAccentColor() ?: anime.accentColor,
                totalEpisodes = resolvedTotal,
                episodes = updatedEpisodes,
                isMalGuideSource = guideSnapshot.isFromMal || anime.isMalGuideSource,
                isGuideLoadingMore = guideSnapshot.isLoadingMore,
                isInitialGuideLoading = guideSnapshot.isInitialLoading,
                hasAttemptedGuideFetch = guideSnapshot.hasAttemptedFetch,
                watchStatus = matchedEntry?.watchStatus ?: WatchStatus.NONE,
                currentEpisode = matchedEntry?.currentEpisode ?: 0,
                userRating = matchedEntry?.rating
            )
        }

        val rows = if (enrichedAnime != null && enrichedAnime.hasFillerGuide) {
            buildEpisodeRows(
                anime = enrichedAnime,
                skipFillerEnabled = uiPrefs.prefs.skipFillerEnabled,
                isStoryOnly = uiPrefs.isStoryOnly,
                expandedStarts = uiPrefs.expandedStarts
            )
        } else {
            emptyList()
        }

        val isGuideLoading = enrichedAnime != null && !enrichedAnime.hasFillerGuide &&
            enrichedAnime.isFillerGuideEligible && !guideSnapshot.hasFailed &&
            (guideSnapshot.isInitialLoading || !guideSnapshot.hasAttemptedFetch) && episodeGuideRepository != null

        val activeSheet = dialogs.sheetTarget?.let { target ->
            WatchlistSheetState(
                target = target,
                existingEntry = entries.firstOrNull { it.anilistId == target.anilistId },
                showRemoveConfirm = dialogs.showRemove
            )
        }

        val isMuted = resolvedAniId != null && resolvedAniId in notifPrefs.mutedAnilistIds
        val watchlistIds = entries.filter { !it.isDeleted }.mapTo(HashSet()) { it.anilistId }
        val filteredFansAlsoLiked = loadRecs.rawFans.filter { item ->
            item.anilistId !in watchlistIds && contentFilter.isAllowed(item.anime)
        }

        AnimeDetailUiState(
            basicEpisodes = enrichedAnime?.basicEpisodeList(watchedSet).orEmpty(),
            isGuideLoading = isGuideLoading,
            hasGuideFailed = guideSnapshot.hasFailed,
            anime = enrichedAnime,
            isLoading = loading && !effectiveBlocked,
            isBlocked = effectiveBlocked,
            errorMessage = if (effectiveBlocked) null else error,
            displayRows = rows,
            expandedBlockStarts = uiPrefs.expandedStarts,
            isStoryOnly = uiPrefs.isStoryOnly,
            showFillerGuideDialog = uiPrefs.showGuideDialog,
            showReportMistakeDialog = uiPrefs.showReportDialog,
            preferences = uiPrefs.prefs,
            notificationsEnabled = notifPrefs.notificationsEnabled,
            isNotificationMuted = isMuted,
            fansAlsoLiked = filteredFansAlsoLiked,
            isFansAlsoLikedLoading = loadRecs.fansLoading && filteredFansAlsoLiked.isEmpty(),
            sheetState = activeSheet,
            pendingMarkRangeEpisode = dialogs.markRangeEp,
            pendingUnmarkFromEpisode = dialogs.unmarkFromEp,
            pendingCompletion = dialogs.completion,
            pendingRatingPrompt = ratingPrompt
        )
    }.flowOn(computeContext)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AnimeDetailUiState())

    private fun buildEpisodeRows(
        anime: Anime,
        skipFillerEnabled: Boolean,
        isStoryOnly: Boolean,
        expandedStarts: Set<Int>
    ): List<EpisodeDisplayRow> {
        val episodes = anime.episodes
        if (episodes.isEmpty()) return emptyList()

        val upNextNum = anime.nextEpisodeNumber(skipFillerEnabled)

        if (!isStoryOnly) {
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
                        rows.add(EpisodeDisplayRow.SingleEpisode(fillerEp, isUpNext = fillerEp.number == upNextNum))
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

    /** Names the episodes, but knows nothing about filler. Used while there is no guide. */
    private fun Anime.basicEpisodeList(watched: Set<Int>): List<Episode> {
        if (hasFillerGuide || format.equals("Movie", ignoreCase = true)) return emptyList()
        val last = maxAiredEpisode ?: episodeNames.keys.maxOrNull() ?: return emptyList()
        if (last <= 1 || last > MAX_BASIC_EPISODES) return emptyList()
        return (1..last).map { number ->
            Episode(
                number = number,
                title = episodeNames[number] ?: "Episode $number",
                durationMinutes = episodeDurationMinutes ?: 23,
                type = EpisodeType.CANON,
                isWatched = number in watched || number <= currentEpisode
            )
        }
    }

    private fun Anime.nameOf(episode: Episode): String =
        if (AniListTextUtils.isEpisodeNumberOnly(episode.title)) {
            episodeNames[episode.number] ?: "Episode ${episode.number}"
        } else {
            episode.title
        }

    fun retryGuide() {
        val anime = uiState.value.anime ?: return
        val id = anime.resolveAniListIdOrNull() ?: return
        episodeGuideRepository?.requestGuideLoadAsync(
            anilistId = id,
            malId = anime.malId,
            format = anime.format,
            knownTotalEpisodes = anime.knownTotalEpisodes,
            durationMinutes = anime.episodeDurationMinutes
        )
    }

    private companion object {
        const val MAX_BASIC_EPISODES = 2_000
    }

    fun setStoryOnly(isStoryOnly: Boolean) {
        storyOnlyChoiceFlow.value = isStoryOnly
        expandedBlocksFlow.value = emptySet()
    }

    fun onEpisodeClicked(episodeNumber: Int) {
        val anime = uiState.value.anime ?: return
        val episode = anime.episodes.ifEmpty { uiState.value.basicEpisodes }
            .firstOrNull { it.number == episodeNumber }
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
            val msg = if (target.isLimitedByAiring) {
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
        val currentAnime = uiState.value.anime
        viewModelScope.launch {
            val existing = watchlistRepository.entries.first().firstOrNull { it.anilistId == pending.anilistId }
            watchlistRepository.markAsCompleted(pending.anilistId)
            pendingRatingPromptFlow.value = PendingRatingPrompt(
                anilistId = pending.anilistId,
                title = pending.title,
                coverImageUrl = existing?.coverImageUrl ?: currentAnime?.coverImageUrl,
                accentColor = existing?.accentColor
                    ?: currentAnime?.accentColor?.let { it.toArgb().toLong() and 0xFFFFFFFFL }
                    ?: 0xFFE63946L,
                initialRating = existing?.rating
            )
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
        val sheet = uiState.value.sheetState ?: return
        val target = sheet.target
        val previousStatus = sheet.existingEntry?.watchStatus ?: WatchStatus.NONE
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
            if (status == WatchStatus.COMPLETED && previousStatus != WatchStatus.COMPLETED && rating == null) {
                pendingRatingPromptFlow.value = PendingRatingPrompt(
                    anilistId = target.anilistId,
                    title = target.title,
                    coverImageUrl = target.coverImageUrl,
                    accentColor = target.accentColor,
                    initialRating = null
                )
            }
        }
    }

    fun saveQuickRating(rating: Int) {
        val prompt = pendingRatingPromptFlow.value ?: return
        pendingRatingPromptFlow.value = null
        viewModelScope.launch {
            watchlistRepository.updateRating(prompt.anilistId, rating)
            _events.tryEmit(ProgressSnackbarEvent.Info("Saved $rating/10 for ${prompt.title}"))
        }
    }

    fun skipQuickRating() {
        pendingRatingPromptFlow.value = null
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

    fun openReportMistakeDialog() {
        showReportMistakeFlow.value = true
    }

    fun dismissReportMistakeDialog() {
        showReportMistakeFlow.value = false
    }

    fun notifyMessage(message: String) {
        _events.tryEmit(ProgressSnackbarEvent.Info(message))
    }

    fun askBotAboutAnime() {
        val anime = uiState.value.anime ?: return
        val question = if (anime.hasFillerGuide) {
            "Tell me the filler guide and watch order for ${anime.title}"
        } else {
            "Should I watch anything before ${anime.title}, and what is similar to it?"
        }
        botSessionStore?.queuePromptFromDetail(
            text = question,
            anilistId = anime.resolveAniListIdOrNull()
        )
    }

    /** The user tapped the bell and then allowed notifications: alerts must end up on. */
    fun enableNotificationBell() {
        val anime = uiState.value.anime ?: return
        val aniId = anime.resolveAniListIdOrNull() ?: return
        viewModelScope.launch {
            notificationPreferencesStore?.setNotificationsEnabled(true)
            notificationPreferencesStore?.setMuted(aniId, false)
            appContext?.let { NotificationScheduler.syncMasterSchedule(it, true) }
            val message = if (anime.watchStatus == WatchStatus.WATCHING) {
                "Episode alerts enabled for ${anime.title}"
            } else {
                "Set status to Watching to receive episode alerts"
            }
            _events.tryEmit(ProgressSnackbarEvent.Info(message))
        }
    }

    fun toggleNotificationBell() {
        val anime = uiState.value.anime ?: return
        val aniId = anime.resolveAniListIdOrNull() ?: return
        if (anime.watchStatus != WatchStatus.WATCHING) {
            _events.tryEmit(ProgressSnackbarEvent.Info("Set status to Watching to receive episode alerts"))
            return
        }
        viewModelScope.launch {
            val prefs = notificationPreferencesStore?.getSnapshot() ?: NotificationPreferences()
            if (!prefs.notificationsEnabled) {
                notificationPreferencesStore?.setNotificationsEnabled(true)
                notificationPreferencesStore?.setMuted(aniId, false)
                appContext?.let { NotificationScheduler.syncMasterSchedule(it, true) }
                _events.tryEmit(ProgressSnackbarEvent.Info("Episode alerts enabled for ${anime.title}"))
            } else {
                val isNowMuted = notificationPreferencesStore?.toggleMuted(aniId) ?: false
                if (isNowMuted) {
                    appContext?.let { NotificationScheduler.cancelForAnime(it, aniId) }
                    _events.tryEmit(ProgressSnackbarEvent.Info("Notifications muted for ${anime.title}"))
                } else {
                    appContext?.let { NotificationScheduler.syncMasterSchedule(it, true) }
                    _events.tryEmit(ProgressSnackbarEvent.Info("Episode alerts enabled for ${anime.title}"))
                }
            }
        }
    }

    fun onNotificationPermissionDenied() {
        _events.tryEmit(ProgressSnackbarEvent.Info("Allow notifications in Settings to receive episode alerts"))
    }

    fun toggleNightMode() = repository.toggleNightMode()

    private data class GuideLoadKey(
        val anilistId: Int,
        val malId: Int?,
        val format: String,
        val knownTotalEpisodes: Int?,
        val durationMinutes: Int?
    )

    private data class DetailSourceData(
        val observedAnime: Anime?,
        val entries: List<ListEntryEntity>,
        val watchedRows: List<com.canonly.app.data.watchlist.WatchedEpisodeEntity>,
        val guideSnapshot: EpisodeGuideSnapshot,
        val notifPrefs: NotificationPreferences
    )

    private data class DetailUiPrefs(
        val prefs: AppPreferences,
        val expandedStarts: Set<Int>,
        val showGuideDialog: Boolean,
        val showReportDialog: Boolean,
        val isStoryOnly: Boolean
    )

    private data class DetailDialogHolders(
        val sheetTarget: WatchlistTarget?,
        val showRemove: Boolean,
        val markRangeEp: Int?,
        val unmarkFromEp: Int?,
        val completion: PendingCompletionPrompt?
    )

    private data class DetailLoadAndRecs(
        val loading: Boolean,
        val blocked: Boolean,
        val error: String?,
        val rawFans: List<RecommendedAnimeItem>,
        val fansLoading: Boolean
    )
}

// ============================================================================
// FOR YOU VIEWMODEL ("See all" Personal Picks + Discovery Fallback)
// ============================================================================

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
    private val recommendationsRepository: RecommendationsRepository
) : ViewModel() {

    private val sheetTargetFlow = MutableStateFlow<WatchlistTarget?>(null)
    private val showRemoveConfirmFlow = MutableStateFlow(false)
    private val pendingRatingPromptFlow = MutableStateFlow<PendingRatingPrompt?>(null)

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
            recommendationsRepository.observeDiscoveryState(watchlistRepository.entries)
        ) { entries, forYouItems, fetchState, discovery ->
            ForYouSourceData(entries, forYouItems, fetchState, discovery)
        },
        combine(
            repository.preferences,
            sheetTargetFlow,
            showRemoveConfirmFlow,
            pendingRatingPromptFlow
        ) { prefs, sheetTarget, showRemove, ratingPrompt ->
            ForYouOverlayData(prefs, sheetTarget, showRemove, ratingPrompt)
        }
    ) { source, overlay ->
        val entriesByAniId = source.entries.associateBy { it.anilistId }
        val positiveCount = RecommendationEngine.countPositiveWatchlistEntries(source.entries)
        val isNewUser = positiveCount < RecommendationEngine.MIN_POSITIVE_ENTRIES_FOR_FOR_YOU
        val activeSheet = overlay.sheetTarget?.let { target ->
            WatchlistSheetState(
                target = target,
                existingEntry = entriesByAniId[target.anilistId],
                showRemoveConfirm = overlay.showRemove
            )
        }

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
            isNightMode = overlay.prefs.isNightMode,
            sheetState = activeSheet,
            pendingRatingPrompt = overlay.ratingPrompt
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ForYouUiState())

    fun refresh() {
        viewModelScope.launch {
            val entries = watchlistRepository.entries.first()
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
        val target = anime.toWatchlistTarget() ?: return
        showRemoveConfirmFlow.value = false
        sheetTargetFlow.value = target
    }

    fun saveWatchlistSheet(status: WatchStatus, rating: Int?, episodeProgress: Int) {
        val sheet = uiState.value.sheetState ?: return
        val target = sheet.target
        val previousStatus = sheet.existingEntry?.watchStatus ?: WatchStatus.NONE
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
            _events.tryEmit("Added ${target.title} to ${status.label}")
            if (status == WatchStatus.COMPLETED && previousStatus != WatchStatus.COMPLETED && rating == null) {
                pendingRatingPromptFlow.value = PendingRatingPrompt(
                    anilistId = target.anilistId,
                    title = target.title,
                    coverImageUrl = target.coverImageUrl,
                    accentColor = target.accentColor,
                    initialRating = null
                )
            }
        }
    }

    fun saveQuickRating(rating: Int) {
        val prompt = pendingRatingPromptFlow.value ?: return
        pendingRatingPromptFlow.value = null
        viewModelScope.launch {
            watchlistRepository.updateRating(prompt.anilistId, rating)
            _events.tryEmit("Saved $rating/10 for ${prompt.title}")
        }
    }

    fun skipQuickRating() {
        pendingRatingPromptFlow.value = null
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

    private data class ForYouSourceData(
        val entries: List<ListEntryEntity>,
        val forYouItems: List<RecommendedAnimeItem>,
        val fetchState: ForYouFetchState,
        val discovery: DiscoveryState
    )

    private data class ForYouOverlayData(
        val prefs: AppPreferences,
        val sheetTarget: WatchlistTarget?,
        val showRemove: Boolean,
        val ratingPrompt: PendingRatingPrompt?
    )
}

// ============================================================================
// WATCH ORDER VIEWMODEL (Real AniList Relations + Guides + Live Room Status)
// ============================================================================

data class WatchOrderUiState(
    val anime: Anime? = null,
    val title: String = "",
    val accentColor: Color? = null,
    val isLoading: Boolean = true,
    val isBlocked: Boolean = false,
    val errorMessage: String? = null,
    val isStandalone: Boolean = false,
    val isFromGuide: Boolean = false,
    val hasDualOrder: Boolean = false,
    val isStoryOrderBest: Boolean = false,
    val hiddenCount: Int = 0,
    val selectedOrderMode: WatchOrderMode = WatchOrderMode.RELEASE,
    val includeSideStories: Boolean = false,
    val visibleSteps: List<WatchOrderEntry> = emptyList(),
    val alternatives: List<WatchOrderAlternative> = emptyList(),
    val completedMainCount: Int = 0,
    val totalMainCount: Int = 0,
    val missingMainCount: Int = 0,
    val showAddAllConfirmDialog: Boolean = false,
    val isAddingAll: Boolean = false,
    val continueTargetAnimeId: String? = null,
    val nextContinueLabel: String = "Continue",
    val isNightMode: Boolean = false
)

class WatchOrderViewModel(
    private val animeId: String,
    private val repository: AnimeRepository,
    private val watchlistRepository: WatchlistRepository,
    private val watchOrderRepository: WatchOrderRepository,
    private val contentFilter: ContentFilter = ContentFilter(),
    private val botSessionStore: AnimeBotSessionStore? = null
) : ViewModel() {

    private val includeSideFlow = MutableStateFlow(false)
    private val orderModeFlow = MutableStateFlow(WatchOrderMode.RELEASE)
    private val franchiseFlow = MutableStateFlow<FranchiseWatchOrder?>(null)
    private val isLoadingFlow = MutableStateFlow(true)
    private val isBlockedFlow = MutableStateFlow(false)
    private val errorMessageFlow = MutableStateFlow<String?>(null)
    private val showAddAllConfirmFlow = MutableStateFlow(false)
    private val isAddingAllFlow = MutableStateFlow(false)

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events: SharedFlow<String> = _events.asSharedFlow()

    init {
        loadFranchise(forceRefresh = false)
    }

    fun askBotAboutWatchOrder() {
        val title = uiState.value.title.takeIf { it.isNotBlank() } ?: return
        botSessionStore?.queuePromptFromDetail(
            text = "Should I watch anything before or after $title?"
        )
    }

    fun retry() {
        loadFranchise(forceRefresh = true)
    }

    private fun loadFranchise(forceRefresh: Boolean) {
        viewModelScope.launch {
            isLoadingFlow.value = true
            isBlockedFlow.value = false
            errorMessageFlow.value = null

            val result = watchOrderRepository.loadFranchiseWatchOrder(
                animeId = animeId,
                forceRefresh = forceRefresh
            )
            isLoadingFlow.value = false
            result.fold(
                onSuccess = { loaded ->
                    franchiseFlow.value = loaded
                    val onlyStory = loaded.releaseTimeline.isEmpty() && loaded.storyTimeline.isNotEmpty()
                    if (onlyStory || loaded.isStoryOrderBest) {
                        orderModeFlow.value = WatchOrderMode.STORY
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

    val uiState: StateFlow<WatchOrderUiState> = combine(
        combine(
            repository.observeAnime(animeId),
            watchlistRepository.entries,
            franchiseFlow
        ) { anime, entries, franchise ->
            Triple(anime, entries, franchise)
        },
        combine(
            repository.preferences,
            includeSideFlow,
            orderModeFlow
        ) { prefs, includeSide, orderMode ->
            Triple(prefs, includeSide, orderMode)
        },
        combine(
            isLoadingFlow,
            isBlockedFlow,
            errorMessageFlow
        ) { loading, blocked, error ->
            Triple(loading, blocked, error)
        },
        combine(
            showAddAllConfirmFlow,
            isAddingAllFlow
        ) { showDialog, addingAll ->
            showDialog to addingAll
        }
    ) { (observedAnime, entries, franchise), (prefs, includeSide, selectedMode), (loading, blocked, error), (showAddDialog, isAddingAll) ->
        val safeAnime = observedAnime?.takeIf { contentFilter.isAllowed(it) }
        val effectiveBlocked = blocked || (observedAnime != null && !contentFilter.isAllowed(observedAnime))

        val entriesByAniId = entries.associateBy { it.anilistId }

        val effectiveMode = when {
            franchise == null -> selectedMode
            franchise.hasDualOrder -> selectedMode
            franchise.releaseTimeline.isNotEmpty() -> WatchOrderMode.RELEASE
            franchise.storyTimeline.isNotEmpty() -> WatchOrderMode.STORY
            else -> selectedMode
        }

        val activeTimeline: List<WatchOrderNodeItem> = when {
            franchise == null -> emptyList()
            effectiveMode == WatchOrderMode.STORY && franchise.storyTimeline.isNotEmpty() -> franchise.storyTimeline
            franchise.releaseTimeline.isNotEmpty() -> franchise.releaseTimeline
            else -> franchise.storyTimeline
        }

        val mainNodes = activeTimeline.filter { it.kind == WatchOrderKind.MAIN }
        val completedMain = mainNodes.count { node ->
            entriesByAniId[node.anilistId]?.watchStatus == WatchStatus.COMPLETED
        }
        val missingMainCount = mainNodes.count { node ->
            entriesByAniId[node.anilistId] == null
        }

        val firstIncompleteMain = mainNodes.firstOrNull { node ->
            entriesByAniId[node.anilistId]?.watchStatus != WatchStatus.COMPLETED
        }
        val continueNode = firstIncompleteMain ?: activeTimeline.firstOrNull { node ->
            node.kind != WatchOrderKind.RECAP_SKIP &&
                entriesByAniId[node.anilistId]?.watchStatus != WatchStatus.COMPLETED
        }

        val visibleNodes = if (includeSide) {
            activeTimeline
        } else {
            mainNodes
        }

        var stepCounter = 0
        val mappedSteps = visibleNodes.map { node ->
            val entry = entriesByAniId[node.anilistId]
            val status = entry?.watchStatus ?: WatchStatus.NONE
            val isCompleted = status == WatchStatus.COMPLETED
            val isCurrent = node.kind == WatchOrderKind.MAIN &&
                firstIncompleteMain?.anilistId == node.anilistId
            val number = if (node.kind != WatchOrderKind.RECAP_SKIP) {
                ++stepCounter
            } else {
                0
            }

            WatchOrderEntry(
                id = node.canonicalAnimeId,
                stepNumber = number,
                title = node.title,
                subtitle = formatStepSubtitle(node, status, entry?.currentEpisode ?: 0),
                kind = node.kind,
                isCompleted = isCompleted,
                isCurrent = isCurrent,
                anilistId = node.anilistId,
                malId = node.malId,
                canonicalAnimeId = node.canonicalAnimeId,
                format = node.format,
                episodesCount = node.episodesCount,
                coverImageUrl = node.coverImageUrl,
                accentColor = node.accentColor,
                note = node.note,
                watchStatus = status,
                currentEpisode = entry?.currentEpisode ?: 0
            )
        }

        val mappedAlternatives = franchise?.alternatives.orEmpty().map { alt ->
            val entry = entriesByAniId[alt.anilistId]
            val status = entry?.watchStatus ?: WatchStatus.NONE
            WatchOrderAlternative(
                anilistId = alt.anilistId,
                canonicalAnimeId = alt.canonicalAnimeId,
                title = alt.title,
                subtitle = formatStepSubtitle(alt, status, entry?.currentEpisode ?: 0),
                format = alt.format,
                episodesCount = alt.episodesCount,
                coverImageUrl = alt.coverImageUrl,
                accentColor = alt.accentColor,
                watchStatus = status,
                currentEpisode = entry?.currentEpisode ?: 0
            )
        }

        val continueText = when {
            continueNode != null -> "Continue: ${continueNode.title}"
            mainNodes.isNotEmpty() -> "All main parts completed!"
            else -> "Continue"
        }

        val resolvedTitle = franchise?.rootTitle?.takeIf { it.isNotBlank() }
            ?: safeAnime?.title
            ?: ""
        val resolvedAccent = franchise?.rootAccentColor ?: safeAnime?.accentColor

        WatchOrderUiState(
            anime = safeAnime,
            title = resolvedTitle,
            accentColor = resolvedAccent,
            isLoading = loading && franchise == null && !effectiveBlocked,
            isBlocked = effectiveBlocked,
            errorMessage = if (effectiveBlocked) null else error,
            isStandalone = !loading && !effectiveBlocked && error == null && franchise?.hasNoSequelsOrPrequels == true,
            isFromGuide = franchise?.isFromGuide == true,
            hasDualOrder = franchise?.hasDualOrder == true,
            isStoryOrderBest = franchise?.isStoryOrderBest == true,
            hiddenCount = franchise?.hiddenCount ?: 0,
            selectedOrderMode = effectiveMode,
            includeSideStories = includeSide,
            visibleSteps = mappedSteps,
            alternatives = mappedAlternatives,
            completedMainCount = completedMain,
            totalMainCount = mainNodes.size,
            missingMainCount = missingMainCount,
            showAddAllConfirmDialog = showAddDialog && missingMainCount > 0,
            isAddingAll = isAddingAll,
            continueTargetAnimeId = continueNode?.canonicalAnimeId,
            nextContinueLabel = continueText,
            isNightMode = prefs.isNightMode
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), WatchOrderUiState())

    fun setIncludeSideStories(include: Boolean) {
        includeSideFlow.value = include
    }

    fun setOrderMode(mode: WatchOrderMode) {
        orderModeFlow.value = mode
    }

    fun requestAddAllMainToPlanToWatch() {
        if (uiState.value.missingMainCount > 0) {
            showAddAllConfirmFlow.value = true
        }
    }

    fun dismissAddAllConfirm() {
        showAddAllConfirmFlow.value = false
    }

    fun confirmAddAllMainToPlanToWatch() {
        showAddAllConfirmFlow.value = false
        val franchise = franchiseFlow.value ?: return
        val selectedMode = uiState.value.selectedOrderMode
        val activeTimeline = if (selectedMode == WatchOrderMode.STORY && franchise.storyTimeline.isNotEmpty()) {
            franchise.storyTimeline
        } else if (franchise.releaseTimeline.isNotEmpty()) {
            franchise.releaseTimeline
        } else {
            franchise.storyTimeline
        }
        val mainNodes = activeTimeline.filter { it.kind == WatchOrderKind.MAIN }

        viewModelScope.launch {
            isAddingAllFlow.value = true
            try {
                val existingIds = watchlistRepository.entries.first().mapTo(HashSet()) { it.anilistId }
                val toAdd = mainNodes.filter { it.anilistId !in existingIds }
                val skipFiller = repository.preferences.value.skipFillerEnabled
                toAdd.forEach { node ->
                    watchlistRepository.saveWatchlistItem(
                        target = WatchlistTarget(
                            anilistId = node.anilistId,
                            title = node.title,
                            coverImageUrl = node.coverImageUrl,
                            accentColor = (node.accentColor.toArgb().toLong() and 0xFFFFFFFFL),
                            totalEpisodes = node.episodesCount,
                            malId = node.malId,
                            format = node.format
                        ),
                        status = WatchStatus.PLAN_TO_WATCH,
                        rating = null,
                        episodeProgress = 0,
                        skipFillerEnabled = skipFiller
                    )
                }
                if (toAdd.isNotEmpty()) {
                    val noun = if (toAdd.size == 1) "anime" else "anime"
                    _events.tryEmit("Added ${toAdd.size} $noun to Plan to Watch")
                }
            } finally {
                isAddingAllFlow.value = false
            }
        }
    }

    fun toggleNightMode() = repository.toggleNightMode()

    private fun formatStepSubtitle(
        node: WatchOrderNodeItem,
        status: WatchStatus,
        currentEpisode: Int
    ): String {
        val metaParts = buildList {
            if (node.kind == WatchOrderKind.RECAP_SKIP) {
                add("Recap, safe to skip")
            }
            add(node.format)
            node.episodesCount?.let { count ->
                add(if (count == 1) "1 ep" else "$count eps")
            }
            node.year?.let { add(it.toString()) }
        }
        val statusLabel = when (status) {
            WatchStatus.COMPLETED -> "Completed"
            WatchStatus.WATCHING -> {
                val totalSuffix = node.episodesCount?.let { "/$it" } ?: ""
                "Watching · Ep $currentEpisode$totalSuffix"
            }
            WatchStatus.PLAN_TO_WATCH -> "Plan to Watch"
            WatchStatus.ON_HOLD -> "On Hold · Ep $currentEpisode"
            WatchStatus.DROPPED -> "Dropped · Ep $currentEpisode"
            WatchStatus.NONE -> null
        }
        return (metaParts + listOfNotNull(statusLabel)).joinToString(" · ")
    }
}

