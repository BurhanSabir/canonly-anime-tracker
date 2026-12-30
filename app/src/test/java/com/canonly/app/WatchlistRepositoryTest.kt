package com.canonly.app

import com.canonly.app.data.ContentFilter
import com.canonly.app.data.SampleAnimeRepository
import com.canonly.app.data.watchlist.AdvanceResult
import com.canonly.app.data.watchlist.EpisodeGuideEntity
import com.canonly.app.data.watchlist.WatchlistRepository
import com.canonly.app.data.watchlist.WatchlistTarget
import com.canonly.app.data.watchlist.toWatchlistTarget
import com.canonly.app.model.EpisodeType
import com.canonly.app.model.WatchStatus
import com.canonly.app.ui.viewmodel.HomeViewModel
import com.canonly.app.ui.viewmodel.MyListTab
import com.canonly.app.ui.viewmodel.MyListViewModel
import com.canonly.app.ui.viewmodel.ProfileViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WatchlistRepositoryTest {

    private fun createEnv(): Triple<SampleAnimeRepository, InMemoryTestWatchlistDao, WatchlistRepository> {
        var time = 1_000L
        val sampleRepo = SampleAnimeRepository(ContentFilter())
        val dao = InMemoryTestWatchlistDao()
        val watchlistRepo = WatchlistRepository(
            dao = dao,
            coreGuideProvider = { aniId ->
                sampleRepo.animeCatalog.value
                    .firstOrNull { it.anilistId == aniId && it.hasSampleFillerGuide }
                    ?.episodes
                    .orEmpty()
            },
            clock = {
                time += 100L
                time
            }
        )
        return Triple(sampleRepo, dao, watchlistRepo)
    }

    @Test
    fun homeAndProfileStartEmptyWithSampleCatalogUnseeded() {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
            runTest(dispatcher) {
                val (sampleRepo, _, watchlistRepo) = createEnv()
                val homeVm = HomeViewModel(sampleRepo, watchlistRepo, ContentFilter())
                val profileVm = ProfileViewModel(sampleRepo, watchlistRepo)
                val listVm = MyListViewModel(sampleRepo, watchlistRepo, ContentFilter())

                val homeJob = launch { homeVm.uiState.collect {} }
                val profileJob = launch { profileVm.uiState.collect {} }
                val listJob = launch { listVm.uiState.collect {} }
                advanceUntilIdle()

                assertTrue(homeVm.uiState.value.isListEmpty)
                assertNull(homeVm.uiState.value.heroAnime)
                assertTrue(homeVm.uiState.value.secondaryWatching.isEmpty())

                assertEquals(0, profileVm.uiState.value.totalWatchlistCount)
                assertEquals(0, profileVm.uiState.value.totalEpisodesWatched)
                assertEquals(0, profileVm.uiState.value.totalFillerSkipped)
                assertEquals(0, profileVm.uiState.value.totalHoursSaved)
                MyListTab.entries.forEach { tab ->
                    listVm.selectTab(tab)
                    advanceUntilIdle()
                    assertTrue(listVm.uiState.value.shows.isEmpty())
                }

                homeJob.cancel()
                profileJob.cancel()
                listJob.cancel()
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun saveAllFiveStatusesRatingAndRemoveClearsEntryAndEpisodes() = runBlocking {
        val (_, dao, watchlistRepo) = createEnv()
        val target = WatchlistTarget(
            anilistId = 154587,
            title = "Frieren: Beyond Journey's End",
            coverImageUrl = "https://img.example/frieren.jpg",
            accentColor = 0xFF50A188L,
            totalEpisodes = 28
        )

        WatchStatus.activeStatuses.forEachIndexed { idx, status ->
            val rating = ((idx * 2) + 2).coerceIn(1, 10)
            val progress = if (status == WatchStatus.COMPLETED) 28 else idx + 1
            watchlistRepo.saveWatchlistItem(
                target = target,
                status = status,
                rating = rating,
                episodeProgress = progress,
                skipFillerEnabled = true
            )
            val stored = dao.getEntry(154587)
            assertNotNull(stored)
            assertEquals(status, stored!!.watchStatus)
            assertEquals(rating, stored.rating)
            assertEquals(progress, stored.currentEpisode)
            if (status == WatchStatus.COMPLETED) {
                assertEquals(28, dao.getWatchedEpisodes(154587).size)
            }
        }

        assertEquals(5, dao.getWatchedEpisodes(154587).size)
        watchlistRepo.removeWatchlistItem(154587)
        val tombstoned = dao.getEntry(154587)
        assertNotNull(tombstoned)
        assertTrue(tombstoned!!.isDeleted)
        assertTrue(tombstoned.needsSync)
        assertTrue(watchlistRepo.entries.first().isEmpty())
        assertTrue(dao.getWatchedEpisodes(154587).isEmpty())
    }

    @Test
    fun advanceOneEpisode_addsEpisodeSupportsUndoAndPromptsCompletionOnLastEpisode() = runBlocking {
        val (_, dao, watchlistRepo) = createEnv()
        val shortShow = WatchlistTarget(
            anilistId = 50001,
            title = "Short Series",
            coverImageUrl = null,
            accentColor = 0xFF3E6AE1L,
            totalEpisodes = 2
        )

        // Advance from scratch (not in list yet -> creates Watching entry)
        val firstAdvance = watchlistRepo.advanceOneEpisode(shortShow, skipFillerEnabled = true)
        assertTrue(firstAdvance is AdvanceResult.Success)
        firstAdvance as AdvanceResult.Success
        assertEquals(1, firstAdvance.markedEpisode)
        assertFalse(firstAdvance.isLastEpisode)
        assertEquals(1, dao.getEntry(50001)?.currentEpisode)
        assertEquals(listOf(1), dao.getWatchedEpisodes(50001).map { it.episodeNumber })

        // Undo tombstones newly created entry and removes episode
        watchlistRepo.undo(firstAdvance.undoSnapshot)
        assertTrue(dao.getEntry(50001)!!.isDeleted)
        assertTrue(watchlistRepo.entries.first().isEmpty())
        assertTrue(dao.getWatchedEpisodes(50001).isEmpty())

        // Advance Ep 1 then Ep 2 (last episode) -> prompts completion
        watchlistRepo.advanceOneEpisode(shortShow, skipFillerEnabled = true)
        val lastAdvance = watchlistRepo.advanceOneEpisode(shortShow, skipFillerEnabled = true)
        assertTrue(lastAdvance is AdvanceResult.Success)
        lastAdvance as AdvanceResult.Success
        assertEquals(2, lastAdvance.markedEpisode)
        assertTrue(lastAdvance.isLastEpisode)

        // Confirm completion
        watchlistRepo.markAsCompleted(50001)
        val completedEntry = dao.getEntry(50001)
        assertEquals(WatchStatus.COMPLETED, completedEntry?.watchStatus)
        assertNotNull(completedEntry?.completedAt)

        // Further advance reports ReachedCap
        val beyond = watchlistRepo.advanceOneEpisode(shortShow, skipFillerEnabled = true)
        assertTrue(beyond is AdvanceResult.ReachedCap)
        beyond as AdvanceResult.ReachedCap
        assertFalse(beyond.isAiringCap)
        assertEquals(2, beyond.capEpisode)
    }

    @Test
    fun narutoSkipFiller_jumpsOverFillerAndCountsSkippedNotWatched() = runBlocking {
        val (sampleRepo, dao, watchlistRepo) = createEnv()
        val naruto = sampleRepo.animeCatalog.value.first { it.id == "naruto" }
        val target = naruto.toWatchlistTarget()!!

        // Mark up to canon Ep 135 (Ep 136..140 are Filler, Ep 141 is Canon)
        val rangeResult = watchlistRepo.markEpisodesUpTo(
            target = target,
            targetEpisode = 135,
            skipFillerEnabled = true
        )
        assertEquals(135, rangeResult.markedUpTo)

        // Advance +1 with Skip Filler ON -> should jump over 136..140 (5 eps) to Ep 141
        val advanceResult = watchlistRepo.advanceOneEpisode(target, skipFillerEnabled = true)
        assertTrue(advanceResult is AdvanceResult.Success)
        advanceResult as AdvanceResult.Success
        assertEquals(141, advanceResult.markedEpisode)
        assertEquals(5, advanceResult.skippedCount)

        val watchedNums = dao.getWatchedEpisodes(target.anilistId).map { it.episodeNumber }.toSet()
        assertTrue(141 in watchedNums)
        for (fillerEp in 136..140) {
            assertFalse("Filler ep $fillerEp should not be saved as watched", fillerEp in watchedNums)
        }

        dao.saveEpisodeGuidesIfWatchlisted(
            anilistId = target.anilistId,
            episodes = naruto.episodes.map { ep ->
                EpisodeGuideEntity(
                    malId = 20, anilistId = target.anilistId, episodeNumber = ep.number, title = ep.title,
                    isFiller = ep.type == EpisodeType.FILLER, isRecap = ep.type == EpisodeType.RECAP, fetchedAt = 1L
                )
            }
        )
        val stats = watchlistRepo.stats.first()
        // Naruto filler in 1..141: Ep 26 (1) + 97 (1) + 101..106 (6) + 136..140 (5) = 13 skipped eps
        assertEquals(128, stats.totalEpisodesWatched)
        assertEquals(13, stats.totalFillerSkipped)
        assertEquals((13 * 23) / 60, stats.totalHoursSaved)

        // Unmark from Ep 135 onward clears 135 and 141, drops currentEpisode to 134
        val unmark = watchlistRepo.unmarkFromEpisode(target, fromEpisode = 135)
        assertEquals(134, unmark.newCurrentEpisode)
        assertFalse(135 in dao.getWatchedEpisodes(target.anilistId).map { it.episodeNumber })
        assertFalse(141 in dao.getWatchedEpisodes(target.anilistId).map { it.episodeNumber })
    }

    @Test
    fun airingShow_capsProgressAtNextAiringEpisodeMinusOne() = runBlocking {
        val (_, dao, watchlistRepo) = createEnv()
        val airingTarget = WatchlistTarget(
            anilistId = 90001,
            title = "Weekly Airing Show",
            coverImageUrl = null,
            accentColor = 0xFFE45D25L,
            totalEpisodes = null,
            maxAiredEpisode = 14 // nextAiringEpisode = 15 -> cap 14
        )

        val stepped = watchlistRepo.setEpisodeStep(
            target = airingTarget,
            newEpisode = 20,
            skipFillerEnabled = true
        )
        assertEquals(14, stepped.newEpisode)
        assertFalse(stepped.isLastEpisode)
        assertEquals(14, dao.getEntry(90001)?.currentEpisode)

        val nextAttempt = watchlistRepo.advanceOneEpisode(airingTarget, skipFillerEnabled = true)
        assertTrue(nextAttempt is AdvanceResult.ReachedCap)
        nextAttempt as AdvanceResult.ReachedCap
        assertTrue(nextAttempt.isAiringCap)
        assertEquals(14, nextAttempt.capEpisode)
    }

    @Test
    fun homeAndProfileViewModels_reflectRoomMostRecentWatchingAndAllTabs() {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
            runTest(dispatcher) {
                val (sampleRepo, _, watchlistRepo) = createEnv()
                val homeVm = HomeViewModel(sampleRepo, watchlistRepo, ContentFilter())
                val profileVm = ProfileViewModel(sampleRepo, watchlistRepo)
                val listVm = MyListViewModel(sampleRepo, watchlistRepo, ContentFilter())

                val homeJob = launch { homeVm.uiState.collect {} }
                val profileJob = launch { profileVm.uiState.collect {} }
                val listJob = launch { listVm.uiState.collect {} }

                val frieren = sampleRepo.animeCatalog.value.first { it.id == "frieren" }.toWatchlistTarget()!!
                val haikyuu = sampleRepo.animeCatalog.value.first { it.id == "haikyuu" }.toWatchlistTarget()!!
                val aot = sampleRepo.animeCatalog.value.first { it.id == "attack_on_titan" }.toWatchlistTarget()!!

                watchlistRepo.saveWatchlistItem(frieren, WatchStatus.WATCHING, rating = 9, episodeProgress = 5, skipFillerEnabled = true)
                watchlistRepo.saveWatchlistItem(haikyuu, WatchStatus.WATCHING, rating = 8, episodeProgress = 3, skipFillerEnabled = true)
                watchlistRepo.saveWatchlistItem(aot, WatchStatus.PLAN_TO_WATCH, rating = null, episodeProgress = 0, skipFillerEnabled = true)
                advanceUntilIdle()

                // Haikyuu was updated most recently -> Hero; Frieren -> Secondary; AOT -> hidden from Home watching
                assertFalse(homeVm.uiState.value.isListEmpty)
                assertEquals(haikyuu.anilistId, homeVm.uiState.value.heroAnime?.anilistId)
                assertEquals(listOf(frieren.anilistId), homeVm.uiState.value.secondaryWatching.map { it.anilistId })

                // Profile shows 2 under Watching tab and 1 under Plan to Watch tab
                listVm.selectTab(MyListTab.WATCHING)
                advanceUntilIdle()
                assertEquals(2, listVm.uiState.value.shows.size)
                assertEquals(8, profileVm.uiState.value.totalEpisodesWatched)

                listVm.selectTab(MyListTab.PLAN_TO_WATCH)
                advanceUntilIdle()
                assertEquals(1, listVm.uiState.value.shows.size)
                assertEquals(aot.anilistId, listVm.uiState.value.shows.first().anilistId)

                homeJob.cancel()
                profileJob.cancel()
                listJob.cancel()
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun stepperPlusMinusAndDirectCounterSyncRealWatchedEpisodeRows() = runBlocking {
        val (_, dao, watchlistRepo) = createEnv()
        val target = WatchlistTarget(
            anilistId = 154587,
            title = "Frieren: Beyond Journey's End",
            coverImageUrl = null,
            accentColor = 0xFF50A188L,
            totalEpisodes = 28
        )

        // "+" adds real WatchedEpisode rows 1, 2, 3
        watchlistRepo.setEpisodeStep(target, 1, skipFillerEnabled = true)
        watchlistRepo.setEpisodeStep(target, 2, skipFillerEnabled = true)
        watchlistRepo.setEpisodeStep(target, 3, skipFillerEnabled = true)
        assertEquals(3, dao.getEntry(154587)?.currentEpisode)
        assertEquals(listOf(1, 2, 3), dao.getWatchedEpisodes(154587).map { it.episodeNumber })

        // "-" removes the row for the last episode (3 -> 2)
        watchlistRepo.setEpisodeStep(target, 2, skipFillerEnabled = true)
        assertEquals(2, dao.getEntry(154587)?.currentEpisode)
        assertEquals(listOf(1, 2), dao.getWatchedEpisodes(154587).map { it.episodeNumber })

        // Setting directly to X = 10 creates rows 1..10
        watchlistRepo.saveWatchlistItem(
            target = target,
            status = WatchStatus.WATCHING,
            rating = null,
            episodeProgress = 10,
            skipFillerEnabled = true
        )
        assertEquals(10, dao.getEntry(154587)?.currentEpisode)
        assertEquals((1..10).toList(), dao.getWatchedEpisodes(154587).map { it.episodeNumber })

        // Setting directly to lower X = 4 trims rows to 1..4
        watchlistRepo.saveWatchlistItem(
            target = target,
            status = WatchStatus.WATCHING,
            rating = 8,
            episodeProgress = 4,
            skipFillerEnabled = true
        )
        assertEquals(4, dao.getEntry(154587)?.currentEpisode)
        assertEquals((1..4).toList(), dao.getWatchedEpisodes(154587).map { it.episodeNumber })
    }

    @Test
    fun completedRevertsToWatchingAndClearsCompletedAtWhenEpisodesUnmarked() = runBlocking {
        val (sampleRepo, dao, watchlistRepo) = createEnv()
        val fma = sampleRepo.animeCatalog.value.first { it.id == "fma_brotherhood" }.toWatchlistTarget()!!
        // FMA Brotherhood has 64 episodes; Ep 27 is RECAP -> 63 canon
        watchlistRepo.saveWatchlistItem(
            target = fma,
            status = WatchStatus.COMPLETED,
            rating = 10,
            episodeProgress = 64,
            skipFillerEnabled = true
        )

        val completedEntry = dao.getEntry(fma.anilistId)!!
        assertEquals(WatchStatus.COMPLETED, completedEntry.watchStatus)
        assertEquals(64, completedEntry.currentEpisode)
        assertNotNull(completedEntry.completedAt)
        val watchedNumbers = dao.getWatchedEpisodes(fma.anilistId).map { it.episodeNumber }.toSet()
        assertEquals(63, watchedNumbers.size)
        assertTrue(1 in watchedNumbers)
        assertFalse(27 in watchedNumbers)

        // Stepping "-" from 64 -> 63 reverts status to Watching and clears completedAt
        watchlistRepo.setEpisodeStep(fma, 63, skipFillerEnabled = true)
        val afterStepMinus = dao.getEntry(fma.anilistId)!!
        assertEquals(WatchStatus.WATCHING, afterStepMinus.watchStatus)
        assertEquals(63, afterStepMinus.currentEpisode)
        assertNull(afterStepMinus.completedAt)
        assertFalse(64 in dao.getWatchedEpisodes(fma.anilistId).map { it.episodeNumber })

        // Completing again then unmarking via unmarkFromEpisode also reverts to Watching and clears completedAt
        watchlistRepo.markAsCompleted(fma.anilistId)
        assertNotNull(dao.getEntry(fma.anilistId)?.completedAt)
        watchlistRepo.unmarkFromEpisode(fma, 60)
        val afterUnmark = dao.getEntry(fma.anilistId)!!
        assertEquals(WatchStatus.WATCHING, afterUnmark.watchStatus)
        assertEquals(59, afterUnmark.currentEpisode)
        assertNull(afterUnmark.completedAt)
    }

    @Test
    fun recommendationsWithoutAniListIdReturnNullWatchlistTarget() {
        val (sampleRepo, _, _) = createEnv()
        val dbs = sampleRepo.animeCatalog.value.first { it.id == "dbs_beerus" }
        assertNull(dbs.toWatchlistTarget())

        val hxh = sampleRepo.animeCatalog.value.first { it.id == "hunter_x_hunter" }
        val steinsGate = sampleRepo.animeCatalog.value.first { it.id == "steins_gate" }
        assertNotNull(hxh.toWatchlistTarget())
        assertNotNull(steinsGate.toWatchlistTarget())
    }
}
