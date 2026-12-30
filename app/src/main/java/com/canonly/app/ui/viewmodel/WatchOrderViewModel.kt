package com.canonly.app.ui.viewmodel

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.canonly.app.ai.AnimeBotSessionStore
import com.canonly.app.data.AnimeBlockedException
import com.canonly.app.data.AnimeRepository
import com.canonly.app.data.ContentFilter
import com.canonly.app.data.anilist.AniListRateLimitException
import com.canonly.app.data.anilist.WatchOrderRepository
import com.canonly.app.data.watchlist.WatchlistRepository
import com.canonly.app.data.watchlist.WatchlistTarget
import com.canonly.app.model.Anime
import com.canonly.app.model.FranchiseWatchOrder
import com.canonly.app.model.WatchOrderAlternative
import com.canonly.app.model.WatchOrderEntry
import com.canonly.app.model.WatchOrderKind
import com.canonly.app.model.WatchOrderMode
import com.canonly.app.model.WatchOrderNodeItem
import com.canonly.app.model.WatchStatus
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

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
    private val botSessionStore: AnimeBotSessionStore? = null,
    computeContext: CoroutineContext = EmptyCoroutineContext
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
    }.flowOn(computeContext)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), WatchOrderUiState())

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
                val existingIds = watchlistRepository.getEntries().mapTo(HashSet()) { it.anilistId }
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
                    _events.tryEmit("Added ${toAdd.size} anime to Plan to Watch")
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
