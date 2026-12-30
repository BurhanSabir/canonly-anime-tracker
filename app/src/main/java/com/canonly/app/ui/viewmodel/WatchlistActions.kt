package com.canonly.app.ui.viewmodel

import com.canonly.app.data.watchlist.AdvanceResult
import com.canonly.app.data.watchlist.ListEntryEntity
import com.canonly.app.data.watchlist.WatchlistRepository
import com.canonly.app.data.watchlist.WatchlistTarget
import com.canonly.app.data.watchlist.WatchlistUndoSnapshot
import com.canonly.app.model.WatchStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * What a user can do with a show, the same on every screen: mark the next episode, change it in the sheet,
 * finish it and rate it. A ViewModel has one of these, adds [state] to its own state and passes the taps on.
 */
class WatchlistActions(
    private val scope: CoroutineScope,
    private val watchlistRepository: WatchlistRepository,
    private val isSkipFillerOn: () -> Boolean,
    private val showMessage: (ProgressSnackbarEvent) -> Unit = {}
) {
    data class State(
        val sheetTarget: WatchlistTarget? = null,
        val isRemoveConfirmShown: Boolean = false,
        val pendingCompletion: PendingCompletionPrompt? = null,
        val pendingRating: PendingRatingPrompt? = null
    ) {
        /** The open sheet, with what the list knows about its show. */
        fun sheetWith(entries: List<ListEntryEntity>): WatchlistSheetState? = sheetTarget?.let { target ->
            WatchlistSheetState(
                target = target,
                existingEntry = entries.firstOrNull { it.anilistId == target.anilistId },
                showRemoveConfirm = isRemoveConfirmShown
            )
        }
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    // ---- Progress

    fun markNextEpisode(target: WatchlistTarget) {
        scope.launch {
            when (val result = watchlistRepository.advanceOneEpisode(target, isSkipFillerOn())) {
                is AdvanceResult.Success -> {
                    showMessage(
                        ProgressSnackbarEvent.Undoable(
                            message = "Marked Ep ${result.markedEpisode} watched" + skippedNote(result.skippedCount),
                            snapshot = result.undoSnapshot
                        )
                    )
                    if (result.isLastEpisode) offerCompletion(target)
                }
                is AdvanceResult.ReachedCap -> showMessage(
                    ProgressSnackbarEvent.Info(nothingLeftMessage(result.capEpisode, result.isAiringCap))
                )
            }
        }
    }

    fun undo(snapshot: WatchlistUndoSnapshot) {
        scope.launch { watchlistRepository.undo(snapshot) }
    }

    // ---- Finishing a show

    fun offerCompletion(target: WatchlistTarget) {
        _state.update { it.copy(pendingCompletion = PendingCompletionPrompt(target.anilistId, target.title)) }
    }

    fun confirmCompletion() {
        val pending = _state.value.pendingCompletion ?: return
        dismissCompletion()
        scope.launch {
            val entry = watchlistRepository.getEntry(pending.anilistId) ?: return@launch
            watchlistRepository.markAsCompleted(pending.anilistId)
            askForRating(
                PendingRatingPrompt(
                    anilistId = pending.anilistId,
                    title = pending.title,
                    coverImageUrl = entry.coverImageUrl,
                    accentColor = entry.accentColor,
                    initialRating = entry.rating
                )
            )
        }
    }

    fun dismissCompletion() = _state.update { it.copy(pendingCompletion = null) }

    // ---- Rating

    private fun askForRating(prompt: PendingRatingPrompt) = _state.update { it.copy(pendingRating = prompt) }

    fun saveRating(rating: Int, onSaved: (PendingRatingPrompt) -> Unit = {}) {
        val prompt = _state.value.pendingRating ?: return
        skipRating()
        scope.launch {
            watchlistRepository.updateRating(prompt.anilistId, rating)
            onSaved(prompt)
        }
    }

    fun skipRating() = _state.update { it.copy(pendingRating = null) }

    // ---- The sheet

    fun openSheet(target: WatchlistTarget) =
        _state.update { it.copy(sheetTarget = target, isRemoveConfirmShown = false) }

    fun closeSheet() = _state.update { it.copy(sheetTarget = null, isRemoveConfirmShown = false) }

    fun saveSheet(status: WatchStatus, rating: Int?, episodeProgress: Int, onSaved: (WatchlistTarget) -> Unit = {}) {
        val target = _state.value.sheetTarget ?: return
        closeSheet()
        scope.launch {
            val previousStatus = watchlistRepository.getEntry(target.anilistId)?.watchStatus
            watchlistRepository.saveWatchlistItem(target, status, rating, episodeProgress, isSkipFillerOn())
            onSaved(target)
            if (status == WatchStatus.COMPLETED && previousStatus != WatchStatus.COMPLETED && rating == null) {
                askForRating(
                    PendingRatingPrompt(
                        anilistId = target.anilistId,
                        title = target.title,
                        coverImageUrl = target.coverImageUrl,
                        accentColor = target.accentColor
                    )
                )
            }
        }
    }

    fun requestRemove() = _state.update { it.copy(isRemoveConfirmShown = true) }

    fun dismissRemove() = _state.update { it.copy(isRemoveConfirmShown = false) }

    fun confirmRemove() {
        val target = _state.value.sheetTarget ?: return
        closeSheet()
        scope.launch { watchlistRepository.removeWatchlistItem(target.anilistId) }
    }
}

internal fun skippedNote(skippedCount: Int): String = if (skippedCount > 0) " · $skippedCount filler skipped" else ""

internal fun nothingLeftMessage(lastEpisode: Int, isAiringLimit: Boolean): String =
    if (isAiringLimit) "Aired up to Ep $lastEpisode" else "All $lastEpisode episodes watched"
