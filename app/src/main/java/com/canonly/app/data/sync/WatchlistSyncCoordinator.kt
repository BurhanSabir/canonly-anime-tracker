package com.canonly.app.data.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.canonly.app.data.watchlist.CloudWatchlistRecord
import com.canonly.app.data.watchlist.WatchlistRepository
import com.canonly.app.util.CanonlyLogger
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Firestore reports the app's own upload back at once, before the server has it. Acting on that
 * restarted the upload again and again, and the account card kept flickering.
 */
internal fun isOwnUnfinishedUpload(entries: List<CloudWatchlistRecord>, isFirstMerge: Boolean): Boolean =
    !isFirstMerge && entries.any { it.hasPendingWrites }

enum class UploadOutcome {
    SUCCESS,
    RETRY
}

class WatchlistSyncCoordinator(
    appContext: Context,
    private val authRepository: AuthRepository,
    private val watchlistRepository: WatchlistRepository,
    private val firestoreDataSource: FirestoreSyncDataSource,
    private val syncCursorStore: SyncCursorStore
) {
    private val appContext = appContext.applicationContext
    private val workManager = WorkManager.getInstance(this.appContext)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val uploadMutex = Mutex()

    private val _syncState = MutableStateFlow(SyncState.IDLE)
    val syncState: StateFlow<SyncState> = _syncState.asStateFlow()

    private val isAppOnScreen = MutableStateFlow(false)
    private var listenerJob: Job? = null
    private var activeUid: String? = null

    init {
        val signedInUid = authRepository.authUser.map { it?.uid }.distinctUntilChanged()
        scope.launch {
            signedInUid.collect { uid -> if (uid == null) stopSyncSession() }
        }
        scope.launch {
            combine(signedInUid, isAppOnScreen) { uid, isOnScreen -> uid.takeIf { isOnScreen } }
                .collectLatest { uid ->
                    if (uid != null) {
                        startSyncSession(uid)
                    } else {
                        delay(STOP_LISTENING_AFTER_MS) // Turning the phone or a quick look at another app is no reason to stop
                        listenerJob?.cancel()
                    }
                }
        }
    }

    /**
     * Changes from another phone are only needed while somebody looks at the app. An open connection costs
     * battery, and for many users at once also money. Uploads do not depend on this: they are a job of their own.
     */
    fun onAppVisibilityChanged(isOnScreen: Boolean) {
        isAppOnScreen.value = isOnScreen
    }

    private fun startSyncSession(uid: String) {
        if (activeUid == uid && listenerJob?.isActive == true) return
        listenerJob?.cancel()
        activeUid = uid
        // Coming back to the app is not worth a "syncing" message when everything was saved already
        if (_syncState.value != SyncState.SYNCED) _syncState.value = SyncState.SYNCING

        listenerJob = scope.launch {
            val initialCursor = syncCursorStore.getLastPulledAt(uid)
            var highestRecordedCursor = initialCursor
            var isFirstSignInFullMerge = (initialCursor == 0L)

            firestoreDataSource.observeUserWatchlist(uid = uid, lastPulledAt = initialCursor)
                .catch { error ->
                    if (error is CancellationException) throw error
                    CanonlyLogger.w(TAG, "Watchlist snapshot stream ended with error", error)
                    _syncState.value = SyncState.ERROR
                }
                .collect { cloudEntries ->
                    if (isOwnUnfinishedUpload(cloudEntries, isFirstSignInFullMerge)) return@collect
                    val queuedLocalUpload = watchlistRepository.applyCloudSnapshot(
                        cloudEntries = cloudEntries,
                        markLocalOnlyForUpload = isFirstSignInFullMerge
                    )
                    isFirstSignInFullMerge = false
                    if (cloudEntries.isNotEmpty()) {
                        com.canonly.app.widget.CanonlyWidgetUpdater.refreshAllAsync(appContext)
                    }

                    val anyMissingServerTimestamp = cloudEntries.any {
                        !it.hasPendingWrites && it.serverUpdatedAtMillis == null
                    }
                    val maxServerUpdatedAt = cloudEntries
                        .filter { !it.hasPendingWrites }
                        .mapNotNull { it.serverUpdatedAtMillis }
                        .maxOrNull()
                    if (!anyMissingServerTimestamp &&
                        maxServerUpdatedAt != null &&
                        maxServerUpdatedAt > highestRecordedCursor
                    ) {
                        highestRecordedCursor = maxServerUpdatedAt
                        syncCursorStore.setLastPulledAt(uid, maxServerUpdatedAt)
                    }

                    val hasPending = queuedLocalUpload || watchlistRepository.hasPendingSync()
                    if (uploadMutex.isLocked) {
                        // An upload is running and sets the state itself when it ends. Starting another
                        // one here would cancel it, and the two would go on replacing each other.
                    } else if (hasPending) {
                        scheduleDebouncedUpload(immediate = true)
                    } else {
                        _syncState.value = SyncState.SYNCED
                    }
                }
        }
    }

    fun onLocalWatchlistMutated() {
        if (authRepository.currentUid() == null) return
        scheduleDebouncedUpload(immediate = false)
    }

    fun scheduleDebouncedUpload(immediate: Boolean = false) {
        if (authRepository.currentUid() == null) return
        _syncState.value = SyncState.PENDING

        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val requestBuilder = OneTimeWorkRequestBuilder<WatchlistSyncWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.SECONDS)

        if (!immediate) {
            requestBuilder.setInitialDelay(DEBOUNCE_SECONDS, TimeUnit.SECONDS)
        }

        workManager.enqueueUniqueWork(
            UNIQUE_SYNC_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            requestBuilder.build()
        )
    }

    suspend fun uploadPendingEntries(): UploadOutcome = uploadMutex.withLock {
        val uid = authRepository.currentUid() ?: run {
            _syncState.value = SyncState.IDLE
            return UploadOutcome.SUCCESS
        }

        val payloads = watchlistRepository.getPendingSyncPayloads()
        if (payloads.isEmpty()) {
            _syncState.value = SyncState.SYNCED
            return UploadOutcome.SUCCESS
        }

        _syncState.value = SyncState.SYNCING
        val result = firestoreDataSource.pushPayloads(uid, payloads) { saved ->
            watchlistRepository.markSynced(saved.map { it.entry })
        }
        return result.fold(
            onSuccess = {
                if (watchlistRepository.hasPendingSync()) {
                    // Changed while uploading. That change has its own upload waiting.
                    _syncState.value = SyncState.PENDING
                } else {
                    _syncState.value = SyncState.SYNCED
                }
                UploadOutcome.SUCCESS
            },
            onFailure = {
                _syncState.value = SyncState.ERROR
                UploadOutcome.RETRY
            }
        )
    }

    fun ensureSessionActive() {
        val uid = authRepository.currentUid()
        if (uid != null) {
            startSyncSession(uid)
        }
    }

    fun stopSyncSession() {
        listenerJob?.cancel()
        listenerJob = null
        activeUid = null
        workManager.cancelUniqueWork(UNIQUE_SYNC_WORK_NAME)
        _syncState.value = SyncState.IDLE
    }

    private companion object {
        const val TAG = "WatchlistSync"
        const val UNIQUE_SYNC_WORK_NAME = "canonly_watchlist_upload"
        const val DEBOUNCE_SECONDS = 3L
        const val STOP_LISTENING_AFTER_MS = 30_000L
    }
}
