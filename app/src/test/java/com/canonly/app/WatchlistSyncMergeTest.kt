package com.canonly.app

import com.canonly.app.data.ContentFilter
import com.canonly.app.data.SampleAnimeRepository
import com.canonly.app.data.sync.AccountSyncController
import com.canonly.app.data.sync.AuthUser
import com.canonly.app.data.sync.DeleteAccountResult
import com.canonly.app.data.sync.GoogleAuthResult
import com.canonly.app.data.sync.SyncState
import com.canonly.app.data.watchlist.CloudWatchlistRecord
import com.canonly.app.data.watchlist.WatchlistRepository
import com.canonly.app.data.watchlist.WatchlistTarget
import com.canonly.app.model.WatchStatus
import com.canonly.app.ui.viewmodel.HomeViewModel
import com.canonly.app.ui.viewmodel.ProfileViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WatchlistSyncMergeTest {

    private fun sampleTarget(id: Int, title: String, total: Int? = 24) = WatchlistTarget(
        anilistId = id,
        title = title,
        coverImageUrl = "https://img.example/$id.jpg",
        accentColor = 0xFFE63946L,
        totalEpisodes = total
    )

    @Test
    fun localMutationsMarkNeedsSyncAndOptimisticClearPreservesNewerEdits() = runBlocking {
        var now = 10_000L
        val dao = InMemoryTestWatchlistDao()
        val repo = WatchlistRepository(dao = dao, clock = { now })

        repo.saveWatchlistItem(
            target = sampleTarget(20, "Naruto", 220),
            status = WatchStatus.WATCHING,
            rating = 8,
            episodeProgress = 3,
            skipFillerEnabled = true
        )

        val initial = dao.getEntry(20)!!
        assertEquals(10_000L, initial.updatedAt)
        assertTrue(initial.needsSync)
        assertFalse(initial.isDeleted)

        // Simulate user making a newer edit while updatedAt = 10_000L upload is in-flight
        now = 15_000L
        repo.advanceOneEpisode(sampleTarget(20, "Naruto", 220), skipFillerEnabled = true)

        // Stale sync completion for timestamp 10_000L must NOT clear needsSync
        repo.markEntrySyncedIfUnchanged(20, syncedUpdatedAt = 10_000L)
        assertTrue(dao.getEntry(20)!!.needsSync)

        // Matching timestamp 15_000L clears needsSync cleanly
        repo.markEntrySyncedIfUnchanged(20, syncedUpdatedAt = 15_000L)
        assertFalse(dao.getEntry(20)!!.needsSync)
    }

    @Test
    fun firstSignInMerge_combinesLocalAndCloudKeepingNewerUpdatedAt() = runBlocking {
        var now = 2_000L
        val dao = InMemoryTestWatchlistDao()
        val repo = WatchlistRepository(dao = dao, clock = { now })

        // Local has Naruto (updatedAt = 2_000) and Bleach (updatedAt = 2_000)
        repo.saveWatchlistItem(sampleTarget(20, "Naruto", 220), WatchStatus.WATCHING, 8, 5, true)
        repo.saveWatchlistItem(sampleTarget(269, "Bleach", 366), WatchStatus.WATCHING, null, 2, true)
        repo.markEntrySyncedIfUnchanged(20, 2_000L)
        repo.markEntrySyncedIfUnchanged(269, 2_000L)

        // Cloud has:
        // - Naruto with NEWER updatedAt (5_000) -> Cloud wins
        // - One Piece (cloud-only, updatedAt = 4_000) -> Inserted into Room
        val cloudRecords = listOf(
            CloudWatchlistRecord(
                anilistId = 20,
                title = "Naruto",
                coverImageUrl = "https://img.example/20.jpg",
                accentColor = 0xFFE63946L,
                totalEpisodes = 220,
                status = WatchStatus.WATCHING.name,
                currentEpisode = 12,
                rating = 9,
                startedAt = 1_000L,
                completedAt = null,
                updatedAt = 5_000L,
                isDeleted = false,
                watchedEpisodes = listOf(1, 2, 3, 4, 5, 10, 12),
                serverUpdatedAtMillis = 10_000L
            ),
            CloudWatchlistRecord(
                anilistId = 21,
                title = "One Piece",
                coverImageUrl = "https://img.example/21.jpg",
                accentColor = 0xFF3E6AE1L,
                totalEpisodes = null,
                status = WatchStatus.PLAN_TO_WATCH.name,
                currentEpisode = 0,
                rating = null,
                startedAt = null,
                completedAt = null,
                updatedAt = 4_000L,
                isDeleted = false,
                watchedEpisodes = emptyList(),
                serverUpdatedAtMillis = 10_000L
            )
        )

        val queuedUpload = repo.applyCloudSnapshot(cloudRecords, markLocalOnlyForUpload = true)
        assertTrue(queuedUpload)

        // Naruto updated from cloud and marked synced
        val naruto = dao.getEntry(20)!!
        assertEquals(12, naruto.currentEpisode)
        assertEquals(9, naruto.rating)
        assertFalse(naruto.needsSync)
        assertEquals(listOf(1, 2, 3, 4, 5, 10, 12), dao.getWatchedEpisodes(20).map { it.episodeNumber })

        // One Piece added from cloud
        val onePiece = dao.getEntry(21)!!
        assertEquals(WatchStatus.PLAN_TO_WATCH, onePiece.watchStatus)
        assertFalse(onePiece.needsSync)

        // Local-only Bleach preserved and marked needsSync = true so it backs up
        val bleach = dao.getEntry(269)!!
        assertEquals(2, bleach.currentEpisode)
        assertTrue(bleach.needsSync)
    }

    @Test
    fun cloudTombstoneRemovesActiveItemAndReaddingClearsTombstone() = runBlocking {
        var now = 3_000L
        val dao = InMemoryTestWatchlistDao()
        val repo = WatchlistRepository(dao = dao, clock = { now })

        repo.saveWatchlistItem(sampleTarget(11061, "Hunter x Hunter", 148), WatchStatus.WATCHING, 10, 10, true)
        repo.markEntrySyncedIfUnchanged(11061, 3_000L)

        // Another phone removes Hunter x Hunter at t = 6_000
        repo.applyCloudSnapshot(
            cloudEntries = listOf(
                CloudWatchlistRecord(
                    anilistId = 11061,
                    title = "Hunter x Hunter",
                    coverImageUrl = null,
                    accentColor = 0xFF50A188L,
                    totalEpisodes = 148,
                    status = WatchStatus.WATCHING.name,
                    currentEpisode = 0,
                    rating = null,
                    startedAt = null,
                    completedAt = null,
                    updatedAt = 6_000L,
                    isDeleted = true,
                    watchedEpisodes = emptyList()
                )
            ),
            markLocalOnlyForUpload = false
        )

        assertTrue(repo.entries.first().isEmpty())
        assertTrue(dao.getWatchedEpisodes(11061).isEmpty())

        // Re-adding on this phone restores it cleanly without constraint crash
        now = 9_000L
        repo.saveWatchlistItem(sampleTarget(11061, "Hunter x Hunter", 148), WatchStatus.WATCHING, 9, 1, true)
        val restored = repo.entries.first()
        assertEquals(1, restored.size)
        assertFalse(restored.first().isDeleted)
        assertTrue(restored.first().needsSync)
    }

    @Test
    fun homeSyncBannerShowsAtThreePlusActiveEntriesWhenSignedOutAndHidesOnDismissOrSignIn() {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
            runTest(dispatcher) {
                val dao = InMemoryTestWatchlistDao()
                val repo = WatchlistRepository(dao = dao)
                val fakeSync = FakeAccountSyncController(repo)
                val homeVm = HomeViewModel(
                    repository = SampleAnimeRepository(ContentFilter()),
                    watchlistRepository = repo,
                    contentFilter = ContentFilter(),
                    accountSyncController = fakeSync
                )
                val job = launch { homeVm.uiState.collect {} }

                repo.saveWatchlistItem(sampleTarget(1, "A"), WatchStatus.WATCHING, null, 1, true)
                repo.saveWatchlistItem(sampleTarget(2, "B"), WatchStatus.WATCHING, null, 1, true)
                advanceUntilIdle()
                assertFalse(homeVm.uiState.value.showSyncBanner)

                repo.saveWatchlistItem(sampleTarget(3, "C"), WatchStatus.WATCHING, null, 1, true)
                advanceUntilIdle()
                assertTrue(homeVm.uiState.value.showSyncBanner)

                homeVm.dismissSyncBanner()
                advanceUntilIdle()
                assertFalse(homeVm.uiState.value.showSyncBanner)

                job.cancel()
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun profileSignOutPromptsWhenPendingSyncExistsAndClearsLocalDataOnConfirm() {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
            runTest(dispatcher) {
                val dao = InMemoryTestWatchlistDao()
                val repo = WatchlistRepository(dao = dao)
                val fakeSync = FakeAccountSyncController(repo).apply {
                    authUser.value = AuthUser("uid_1", "viewer@example.com", "Viewer")
                }
                val profileVm = ProfileViewModel(
                    repository = SampleAnimeRepository(ContentFilter()),
                    watchlistRepository = repo,
                    contentFilter = ContentFilter(),
                    accountSyncController = fakeSync
                )
                val job = launch { profileVm.uiState.collect {} }

                repo.saveWatchlistItem(sampleTarget(20, "Naruto", 220), WatchStatus.WATCHING, 9, 4, true)
                advanceUntilIdle()

                profileVm.requestSignOut()
                advanceUntilIdle()
                assertTrue(profileVm.uiState.value.showSignOutUnsyncedDialog)

                profileVm.confirmSignOutAnyway()
                advanceUntilIdle()
                assertFalse(profileVm.uiState.value.showSignOutUnsyncedDialog)
                assertTrue(repo.entries.first().isEmpty())
                assertEquals(0, dao.getAllEntriesIncludingDeleted().size)

                job.cancel()
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun profileDeleteAccountCancelledReauthDeletesNothingAndEmitsMessage() {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
            runTest(dispatcher) {
                val dao = InMemoryTestWatchlistDao()
                val repo = WatchlistRepository(dao = dao)
                val fakeSync = FakeAccountSyncController(repo).apply {
                    authUser.value = AuthUser("uid_1", "viewer@example.com", "Viewer")
                    nextDeleteResult = DeleteAccountResult.Cancelled
                }
                val profileVm = ProfileViewModel(
                    repository = SampleAnimeRepository(ContentFilter()),
                    watchlistRepository = repo,
                    contentFilter = ContentFilter(),
                    accountSyncController = fakeSync
                )
                val emittedMessages = mutableListOf<String>()
                val stateJob = launch { profileVm.uiState.collect {} }
                val eventsJob = launch { profileVm.events.collect { emittedMessages += it } }

                repo.saveWatchlistItem(sampleTarget(20, "Naruto", 220), WatchStatus.WATCHING, 9, 4, true)
                advanceUntilIdle()

                profileVm.confirmDeleteAccount(android.content.ContextWrapper(null))
                advanceUntilIdle()

                assertEquals(listOf("Account not deleted"), emittedMessages)
                assertEquals("uid_1", fakeSync.authUser.value?.uid)
                assertEquals(1, repo.entries.first().size)

                stateJob.cancel()
                eventsJob.cancel()
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun incrementalSyncCursorUsesServerUpdatedAtAndLegacyMissingServerTsTriggersBackfill() = runBlocking {
        val cursorStore = InMemorySyncCursorStore()
        val dao = InMemoryTestWatchlistDao()
        val repo = WatchlistRepository(dao = dao, clock = { 1_000L })
        val uid = "uid_cursor"

        assertEquals(0L, cursorStore.getLastPulledAt(uid))

        // Legacy cloud entries written before serverUpdatedAt existed (serverUpdatedAtMillis == null)
        val legacyCloudBatch = listOf(
            CloudWatchlistRecord(
                anilistId = 20,
                title = "Naruto",
                coverImageUrl = null,
                accentColor = 0xFFE63946L,
                totalEpisodes = 220,
                status = WatchStatus.WATCHING.name,
                currentEpisode = 5,
                rating = 8,
                startedAt = 1_000L,
                completedAt = null,
                updatedAt = 5_000L,
                isDeleted = false,
                watchedEpisodes = listOf(1, 2, 3, 4, 5),
                serverUpdatedAtMillis = null,
                hasPendingWrites = false
            ),
            CloudWatchlistRecord(
                anilistId = 21,
                title = "One Piece",
                coverImageUrl = null,
                accentColor = 0xFF3E6AE1L,
                totalEpisodes = null,
                status = WatchStatus.PLAN_TO_WATCH.name,
                currentEpisode = 0,
                rating = null,
                startedAt = null,
                completedAt = null,
                updatedAt = 7_500L,
                isDeleted = false,
                watchedEpisodes = emptyList(),
                serverUpdatedAtMillis = null,
                hasPendingWrites = false
            )
        )
        val backfillQueued = repo.applyCloudSnapshot(legacyCloudBatch, markLocalOnlyForUpload = true)
        assertTrue(backfillQueued)
        assertTrue(dao.getEntry(20)!!.needsSync)
        assertTrue(dao.getEntry(21)!!.needsSync)

        // After server backfill completes, Firestore confirms serverUpdatedAtMillis for all entries
        val confirmedBatch = listOf(
            legacyCloudBatch[0].copy(serverUpdatedAtMillis = 80_000L),
            legacyCloudBatch[1].copy(serverUpdatedAtMillis = 82_000L)
        )
        repo.markEntrySyncedIfUnchanged(20, 5_000L)
        repo.markEntrySyncedIfUnchanged(21, 7_500L)
        repo.applyCloudSnapshot(confirmedBatch, markLocalOnlyForUpload = false)
        confirmedBatch.mapNotNull { it.serverUpdatedAtMillis }.maxOrNull()?.let {
            cursorStore.setLastPulledAt(uid, it)
        }
        assertEquals(82_000L, cursorStore.getLastPulledAt(uid))

        // Offline local edit at updatedAt = 12_000 beats older cloud edit updatedAt = 9_000
        // even if cloud's serverUpdatedAtMillis (95_000) is higher
        val localRepoWithNewClock = WatchlistRepository(dao = dao, clock = { 12_000L })
        localRepoWithNewClock.saveWatchlistItem(sampleTarget(20, "Naruto", 220), WatchStatus.WATCHING, 10, 8, true)

        val olderEditUploadedLater = confirmedBatch[0].copy(
            currentEpisode = 6,
            updatedAt = 9_000L,
            serverUpdatedAtMillis = 95_000L,
            watchedEpisodes = listOf(1, 2, 3, 4, 5, 6)
        )
        val uploadLocalWinner = repo.applyCloudSnapshot(listOf(olderEditUploadedLater), markLocalOnlyForUpload = false)
        assertTrue(uploadLocalWinner)
        assertEquals(8, dao.getEntry(20)!!.currentEpisode)
        cursorStore.setLastPulledAt(uid, 95_000L)
        assertEquals(95_000L, cursorStore.getLastPulledAt(uid))

        // Sign out / delete clears cursor back to 0
        cursorStore.clearLastPulledAt(uid)
        assertEquals(0L, cursorStore.getLastPulledAt(uid))
    }
}

private class InMemorySyncCursorStore : com.canonly.app.data.sync.SyncCursorStore {
    private val map = mutableMapOf<String, Long>()
    override suspend fun getLastPulledAt(uid: String): Long = map[uid] ?: 0L
    override suspend fun setLastPulledAt(uid: String, timestamp: Long) {
        val current = map[uid] ?: 0L
        if (timestamp > current) map[uid] = timestamp
    }
    override suspend fun clearLastPulledAt(uid: String) {
        map.remove(uid)
    }
}

private class FakeAccountSyncController(
    private val watchlistRepository: WatchlistRepository
) : AccountSyncController {
    override val authUser = MutableStateFlow<AuthUser?>(null)
    override val syncState = MutableStateFlow(SyncState.IDLE)
    override val isAuthBusy = MutableStateFlow(false)
    var nextDeleteResult: DeleteAccountResult = DeleteAccountResult.Success

    override suspend fun signInWithGoogle(activityContext: android.content.Context): GoogleAuthResult {
        return GoogleAuthResult.Cancelled
    }

    override suspend fun signOut() {
        authUser.value = null
        watchlistRepository.clearAllLocalWatchlist()
    }

    override suspend fun deleteAccount(activityContext: android.content.Context): DeleteAccountResult {
        if (nextDeleteResult is DeleteAccountResult.Success) {
            authUser.value = null
            watchlistRepository.clearAllLocalWatchlist()
        }
        return nextDeleteResult
    }

    override fun triggerManualSync() {}
}
