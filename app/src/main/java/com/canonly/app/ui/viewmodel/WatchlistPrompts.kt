package com.canonly.app.ui.viewmodel

import com.canonly.app.data.watchlist.ListEntryEntity
import com.canonly.app.data.watchlist.WatchlistTarget
import com.canonly.app.data.watchlist.WatchlistUndoSnapshot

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
