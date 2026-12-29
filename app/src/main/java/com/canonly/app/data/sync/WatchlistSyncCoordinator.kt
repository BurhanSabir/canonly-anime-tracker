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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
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

    private var listenerJob: Job? = null
    private var activeUid: String? = null

    init {
        scope.launch {
            authRepository.authUser.collectLatest { user ->
                if (user == null) {
                    stopSyncSession()
                } else {
                    startSyncSession(user.uid)
                }
            }
        }
    }

    private fun startSyncSession(uid: String) {
        if (activeUid == uid && listenerJob?.isActive == true) return
        listenerJob?.cancel()
        activeUid = uid
        _syncState.value = SyncState.SYNCING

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
        val result = firestoreDataSource.pushPayloads(uid, payloads)
        return result.fold(
            onSuccess = {
                payloads.forEach { payload ->
                    watchlistRepository.markEntrySyncedIfUnchanged(
                        anilistId = payload.entry.anilistId,
                        syncedUpdatedAt = payload.entry.updatedAt
                    )
                }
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
    }
}
