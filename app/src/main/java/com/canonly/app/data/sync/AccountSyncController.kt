package com.canonly.app.data.sync

import android.content.Context
import com.canonly.app.analytics.CanonlyAnalytics
import com.canonly.app.data.watchlist.WatchlistRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

interface AccountSyncController {
    val authUser: StateFlow<AuthUser?>
    val syncState: StateFlow<SyncState>
    val isAuthBusy: StateFlow<Boolean>

    suspend fun signInWithGoogle(activityContext: Context): GoogleAuthResult
    suspend fun signOut()
    suspend fun deleteAccount(activityContext: Context): DeleteAccountResult
    fun triggerManualSync()
}

class DefaultAccountSyncController(
    private val authRepository: AuthRepository,
    private val watchlistRepository: WatchlistRepository,
    private val firestoreDataSource: FirestoreSyncDataSource,
    private val syncCoordinator: WatchlistSyncCoordinator,
    private val syncCursorStore: SyncCursorStore,
    private val onSessionReset: () -> Unit = {}
) : AccountSyncController {

    override val authUser: StateFlow<AuthUser?> = authRepository.authUser
    override val syncState: StateFlow<SyncState> = syncCoordinator.syncState

    private val _isAuthBusy = MutableStateFlow(false)
    override val isAuthBusy: StateFlow<Boolean> = _isAuthBusy.asStateFlow()

    override suspend fun signInWithGoogle(activityContext: Context): GoogleAuthResult {
        _isAuthBusy.value = true
        return try {
            val result = authRepository.signInWithGoogle(activityContext)
            if (result is GoogleAuthResult.Success) {
                CanonlyAnalytics.logSignIn()
            }
            result
        } finally {
            _isAuthBusy.value = false
        }
    }

    override suspend fun signOut() {
        _isAuthBusy.value = true
        try {
            authRepository.signOut(
                onBeforeSignOut = { syncCoordinator.stopSyncSession() },
                onClearLocalData = { uid ->
                    if (!uid.isNullOrBlank()) {
                        syncCursorStore.clearLastPulledAt(uid)
                    }
                    watchlistRepository.clearAllLocalWatchlist()
                    onSessionReset()
                }
            )
        } finally {
            _isAuthBusy.value = false
        }
    }

    override suspend fun deleteAccount(activityContext: Context): DeleteAccountResult {
        _isAuthBusy.value = true
        return try {
            val result = authRepository.deleteAccount(
                activityContext = activityContext,
                onBeforeDelete = { syncCoordinator.stopSyncSession() },
                onDeleteCloudData = { uid -> firestoreDataSource.deleteAllUserData(uid) },
                onClearLocalData = { uid ->
                    syncCursorStore.clearLastPulledAt(uid)
                    watchlistRepository.clearAllLocalWatchlist()
                    onSessionReset()
                }
            )
            if (result !is DeleteAccountResult.Success && result !is DeleteAccountResult.Cancelled) {
                syncCoordinator.ensureSessionActive()
            }
            result
        } finally {
            _isAuthBusy.value = false
        }
    }

    override fun triggerManualSync() {
        syncCoordinator.ensureSessionActive() // Reconnects if listening had stopped after an error
        syncCoordinator.scheduleDebouncedUpload(immediate = true)
    }
}

object NoOpAccountSyncController : AccountSyncController {
    override val authUser: StateFlow<AuthUser?> = MutableStateFlow(null)
    override val syncState: StateFlow<SyncState> = MutableStateFlow(SyncState.IDLE)
    override val isAuthBusy: StateFlow<Boolean> = MutableStateFlow(false)

    override suspend fun signInWithGoogle(activityContext: Context): GoogleAuthResult {
        return GoogleAuthResult.Error("Cloud sync unavailable in test environment.")
    }

    override suspend fun signOut() {}

    override suspend fun deleteAccount(activityContext: Context): DeleteAccountResult {
        return DeleteAccountResult.Error("Cloud sync unavailable in test environment.")
    }

    override fun triggerManualSync() {}
}
