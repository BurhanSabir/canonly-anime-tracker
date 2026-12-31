package com.canonly.app.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.canonly.app.ai.AnimeBotSessionStore
import com.canonly.app.data.AniListRepository
import com.canonly.app.data.AnimeBlockedException
import com.canonly.app.data.AnimeRepository
import com.canonly.app.data.ContentFilter
import com.canonly.app.data.anilist.AniListRateLimitException
import com.canonly.app.data.anilist.AniListTextUtils
import com.canonly.app.data.anilist.RecommendationsRepository
import com.canonly.app.data.jikan.EpisodeGuideRepository
import com.canonly.app.data.jikan.EpisodeGuideSnapshot
import com.canonly.app.data.watchlist.ListEntryEntity
import com.canonly.app.data.watchlist.WatchlistRepository
import com.canonly.app.data.watchlist.WatchlistUndoSnapshot
import com.canonly.app.data.watchlist.resolveAniListIdOrNull
import com.canonly.app.data.watchlist.toAccentColor
import com.canonly.app.data.watchlist.toWatchlistAnime
import com.canonly.app.data.watchlist.toWatchlistTarget
import com.canonly.app.data.watchlist.upToTotal
import com.canonly.app.data.watchlist.withMissingEpisodes
import com.canonly.app.model.Anime
import com.canonly.app.model.AppPreferences
import com.canonly.app.model.Episode
import com.canonly.app.model.EpisodeType
import com.canonly.app.model.RecommendedAnimeItem
import com.canonly.app.model.WatchStatus
import com.canonly.app.notifications.NotificationPreferences
import com.canonly.app.notifications.NotificationPreferencesStore
import com.canonly.app.notifications.NotificationScheduler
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
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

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

    private val pendingMarkRangeFlow = MutableStateFlow<Int?>(null)
    private val pendingUnmarkFromFlow = MutableStateFlow<Int?>(null)

    private val _events = MutableSharedFlow<ProgressSnackbarEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<ProgressSnackbarEvent> = _events.asSharedFlow()

    private val actions = WatchlistActions(
        scope = viewModelScope,
        watchlistRepository = watchlistRepository,
        isSkipFillerOn = { repository.preferences.value.skipFillerEnabled },
        showMessage = { _events.tryEmit(it) }
    )

    private val localAnilistId: Int? =
        AniListRepository.coreSampleToAniListId[animeId] ?: AniListRepository.extractAniListId(animeId)

    private val anilistIdFlow: Flow<Int?> = repository.observeAnime(animeId)
        .map { observed -> observed?.resolveAniListIdOrNull() ?: localAnilistId }
        .distinctUntilChanged()

    @OptIn(ExperimentalCoroutinesApi::class)
    private val guideSnapshotFlow: Flow<EpisodeGuideSnapshot> = anilistIdFlow.flatMapLatest { id ->
        id?.let { episodeGuideRepository?.observeGuideSnapshot(it) } ?: flowOf(EpisodeGuideSnapshot())
    }

    /** The ticks of this show only. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val watchedNumbersFlow: Flow<Set<Int>> = anilistIdFlow.flatMapLatest { id ->
        if (id == null) flowOf(emptySet()) else watchlistRepository.observeWatchedEpisodeNumbers(id)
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
            watchedNumbersFlow,
            guideSnapshotFlow,
            notificationPreferencesStore?.preferencesFlow ?: flowOf(NotificationPreferences())
        ) { observedAnime, entries, watched, guideSnapshot, notifPrefs ->
            DetailSourceData(observedAnime, entries, watched, guideSnapshot, notifPrefs)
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
        combine(pendingMarkRangeFlow, pendingUnmarkFromFlow, ::Pair),
        actions.state
    ) { sourceData, uiPrefs, loadRecs, (markRangeEpisode, unmarkFromEpisode), actionState ->
        val loading = loadRecs.loading
        val blocked = loadRecs.blocked
        val error = loadRecs.error
        val observedAnime = sourceData.observedAnime
        val entries = sourceData.entries
        val watchedSet = sourceData.watched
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
            sheetState = actionState.sheetWith(entries),
            pendingMarkRangeEpisode = markRangeEpisode,
            pendingUnmarkFromEpisode = unmarkFromEpisode,
            pendingCompletion = actionState.pendingCompletion,
            pendingRatingPrompt = actionState.pendingRating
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
            _events.tryEmit(
                ProgressSnackbarEvent.Undoable(
                    message = "Marked 1-${result.markedUpTo} watched" + skippedNote(result.skippedCount),
                    snapshot = result.undoSnapshot
                )
            )
            if (result.isLastEpisode) actions.offerCompletion(target)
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
        actions.markNextEpisode(uiState.value.anime?.toWatchlistTarget() ?: return)
    }

    fun stepEpisode(delta: Int) {
        val anime = uiState.value.anime ?: return
        val target = anime.toWatchlistTarget() ?: return
        val skipFiller = uiState.value.preferences.skipFillerEnabled
        val current = anime.currentEpisode
        val desired = (current + delta).coerceAtLeast(0)
        val cap = target.effectiveMaxEpisode
        if (cap != null && desired > cap && delta > 0) {
            _events.tryEmit(ProgressSnackbarEvent.Info(nothingLeftMessage(cap, target.isLimitedByAiring)))
            return
        }

        viewModelScope.launch {
            val result = watchlistRepository.setEpisodeStep(
                target = target,
                newEpisode = desired,
                skipFillerEnabled = skipFiller
            )
            if (result.isLastEpisode) actions.offerCompletion(target)
        }
    }

    fun openStatusSheet() {
        actions.openSheet(uiState.value.anime?.toWatchlistTarget() ?: return)
    }

    fun undoProgress(snapshot: WatchlistUndoSnapshot) = actions.undo(snapshot)
    fun confirmMarkCompleted() = actions.confirmCompletion()
    fun dismissMarkCompleted() = actions.dismissCompletion()
    fun saveWatchlistSheet(status: WatchStatus, rating: Int?, episodeProgress: Int) =
        actions.saveSheet(status, rating, episodeProgress)
    fun requestRemoveFromSheet() = actions.requestRemove()
    fun confirmRemoveFromSheet() = actions.confirmRemove()
    fun dismissRemoveConfirm() = actions.dismissRemove()
    fun dismissStatusSheet() = actions.closeSheet()
    fun skipQuickRating() = actions.skipRating()
    fun saveQuickRating(rating: Int) = actions.saveRating(rating) { prompt ->
        _events.tryEmit(ProgressSnackbarEvent.Info("Saved $rating/10 for ${prompt.title}"))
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
        val watched: Set<Int>,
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

    private data class DetailLoadAndRecs(
        val loading: Boolean,
        val blocked: Boolean,
        val error: String?,
        val rawFans: List<RecommendedAnimeItem>,
        val fansLoading: Boolean
    )
}
