package com.canonly.app.ui.viewmodel

import android.content.Context
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.canonly.app.ai.AnimeBotGateway
import com.canonly.app.ai.AnimeBotSessionStore
import com.canonly.app.ai.BotRemoteConfig
import com.canonly.app.ai.BotRemoteConfigProvider
import com.canonly.app.ai.BotUsageRepository
import com.canonly.app.ai.FirebaseAnimeBotGateway
import com.canonly.app.ai.StaticBotRemoteConfigProvider
import com.canonly.app.ai.BotAnswerReport
import com.canonly.app.ai.BotReportReason
import com.canonly.app.ai.BotReportResult
import com.canonly.app.ai.BotReportSender
import com.canonly.app.analytics.CanonlyAnalytics
import com.canonly.app.data.AnimeRepository
import com.canonly.app.data.sync.AccountSyncController
import com.canonly.app.data.sync.GoogleAuthResult
import com.canonly.app.data.sync.NoOpAccountSyncController
import com.canonly.app.data.watchlist.ListEntryEntity
import com.canonly.app.data.watchlist.WatchlistRepository
import com.canonly.app.data.watchlist.WatchlistTarget
import com.canonly.app.data.watchlist.toWatchlistTarget
import com.canonly.app.model.BotAnimeCard
import com.canonly.app.model.BotMessage
import com.canonly.app.model.BotSender
import com.canonly.app.model.WatchStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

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
    private val sessionStore: AnimeBotSessionStore = AnimeBotSessionStore(),
    private val reportSender: BotReportSender = BotReportSender { BotReportResult.FAILED }
) : ViewModel() {

    private val draftFlow = MutableStateFlow("")
    private val isSendingFlow = MutableStateFlow(false)
    private val actions = WatchlistActions(
        scope = viewModelScope,
        watchlistRepository = watchlistRepository,
        isSkipFillerOn = { repository.preferences.value.skipFillerEnabled }
    )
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

    /** Which cards already show a tick. Has its own flow, so typing a question does not go through the list again. */
    private val listedAnimeFlow: Flow<BotListData> =
        combine(watchlistRepository.entries, repository.animeCatalog) { entries, catalog ->
            val listedIds = entries.mapTo(HashSet()) { it.anilistId }
            BotListData(
                entries = entries,
                animeIds = catalog.filter { it.anilistId in listedIds }.mapTo(HashSet()) { it.id } +
                    listedIds.map { "anilist_$it" }
            )
        }

    val uiState: StateFlow<BotUiState> = combine(
        combine(
            sessionStore.messages,
            remoteConfigProvider.configFlow,
            usedTodayFlow,
            isSendingFlow,
            ::BotCoreData
        ),
        combine(accountSyncController.authUser, accountSyncController.isAuthBusy, ::Pair),
        combine(repository.preferences, draftFlow, ::Pair),
        listedAnimeFlow,
        actions.state
    ) { core, (authUser, isAuthBusy), (prefs, draft), listed, actionState ->
        val limit = core.remoteCfg.dailyLimit.coerceAtLeast(1)
        BotUiState(
            messages = core.messages,
            questionsRemaining = (limit - core.usedToday).coerceAtLeast(0),
            dailyLimit = limit,
            botEnabled = core.remoteCfg.botEnabled,
            isSignedIn = authUser != null,
            isAuthBusy = isAuthBusy,
            isSending = core.isSending,
            draftInput = draft,
            addedAnimeIds = listed.animeIds,
            isNightMode = prefs.isNightMode,
            sheetState = actionState.sheetWith(listed.entries),
            pendingRatingPrompt = actionState.pendingRating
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

    fun reportAnswer(messageId: String, reason: BotReportReason) {
        val message = sessionStore.messages.value.firstOrNull { it.id == messageId } ?: return
        val question = message.question ?: return
        if (message.isReported) return
        sessionStore.markReported(messageId) // At once, so a second tap cannot send it twice
        viewModelScope.launch {
            val text = when (reportSender.send(BotAnswerReport(question, message.text, reason))) {
                BotReportResult.SENT -> "Report sent. Thank you."
                BotReportResult.WAITS_FOR_INTERNET -> "Thank you. The report is sent when you are online."
                BotReportResult.FAILED -> {
                    sessionStore.markReported(messageId, isReported = false)
                    "Could not send the report. Please try again."
                }
            }
            _events.tryEmit(text)
        }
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
            val entries = watchlistRepository.getEntries()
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
                    animeCards = reply.animeCards,
                    question = question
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
            actions.openSheet(target)
        }
    }

    fun openRecommendationSheet(animeId: String) {
        val sample = repository.animeCatalog.value.firstOrNull { it.id == animeId } ?: return
        actions.openSheet(sample.toWatchlistTarget() ?: return)
    }

    fun saveWatchlistSheet(status: WatchStatus, rating: Int?, episodeProgress: Int) =
        actions.saveSheet(status, rating, episodeProgress)
    fun requestRemoveFromSheet() = actions.requestRemove()
    fun confirmRemoveFromSheet() = actions.confirmRemove()
    fun dismissRemoveConfirm() = actions.dismissRemove()
    fun dismissWatchlistSheet() = actions.closeSheet()
    fun skipQuickRating() = actions.skipRating()
    fun saveQuickRating(rating: Int) = actions.saveRating(rating) { prompt ->
        _events.tryEmit("Saved $rating/10 for ${prompt.title}")
    }

    fun toggleNightMode() = repository.toggleNightMode()

    private class BotCoreData(
        val messages: List<BotMessage>,
        val remoteCfg: BotRemoteConfig,
        val usedToday: Int,
        val isSending: Boolean
    )

    private class BotListData(val entries: List<ListEntryEntity>, val animeIds: Set<String>)
}
