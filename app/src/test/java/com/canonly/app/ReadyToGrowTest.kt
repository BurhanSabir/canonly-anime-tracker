package com.canonly.app

import com.canonly.app.data.ContentFilter
import com.canonly.app.data.SampleAnimeRepository
import com.canonly.app.data.watchlist.EpisodeGuideEntity
import com.canonly.app.data.watchlist.WatchlistRepository
import com.canonly.app.data.watchlist.WatchlistTarget
import com.canonly.app.data.jikan.EpisodeGuideRepository
import com.canonly.app.data.jikan.JikanDataSource
import com.canonly.app.data.jikan.JikanEpisodePage
import com.canonly.app.model.WatchStatus
import com.canonly.app.notifications.NotificationLogic
import com.canonly.app.ui.viewmodel.MyListTab
import com.canonly.app.ui.viewmodel.MyListViewModel
import com.canonly.app.util.lastUsedMap
import com.canonly.app.util.withNewest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Rules that keep the app and the services behind it healthy with long lists and many users. */
@OptIn(ExperimentalCoroutinesApi::class)
class ReadyToGrowTest {

    @Test
    fun newSeasonChecksTakeTurnsAndLeaveNobodyOut() {
        val shows = (1..520).shuffled()
        val days = (0L..3L).map { NotificationLogic.sequelChecksForDay(shows, epochDay = 20_000L + it) }
        assertTrue(days.all { it.size <= 150 })
        assertEquals(shows.toSet(), days.flatten().toSet())
        // A normal list is checked completely every day
        assertEquals((1..80).toList(), NotificationLogic.sequelChecksForDay((1..80).toList(), epochDay = 7L))
        assertTrue(NotificationLogic.sequelChecksForDay(emptyList(), epochDay = 7L).isEmpty())
    }

    @Test
    fun memoryKeepsTheNewestAndForgetsTheOldest() {
        val first = (1..5).associateWith { "a" }
        val next = first.withNewest(mapOf(1 to "b", 6 to "b"), limit = 5)
        assertEquals(listOf(3, 4, 5, 1, 6), next.keys.toList())
        assertEquals("b", next[1])

        val pages = lastUsedMap<Int, String>(limit = 2)
        pages[1] = "one"
        pages[2] = "two"
        pages[1] // Looked at again, so 2 is now the oldest
        pages[3] = "three"
        assertEquals(setOf(1, 3), pages.keys)
    }

    /** A show with filler ahead is moved to Watching. The first number on the cover must already be the right one. */
    @Test
    fun aShowThatStartsNeverShowsAWrongNextEpisode() {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
            runTest(dispatcher) {
                val dao = InMemoryTestWatchlistDao()
                val watchlist = WatchlistRepository(dao)
                val guides = EpisodeGuideRepository(
                    dao = dao,
                    jikanDataSource = object : JikanDataSource {
                        override suspend fun fetchEpisodesPage(malId: Int, page: Int) =
                            JikanEpisodePage(page, false, page, emptyList())
                    },
                    ioDispatcher = dispatcher
                )
                val target = WatchlistTarget(900_001, "Long show", null, 0xFF1F7A45L, totalEpisodes = 30)
                watchlist.saveWatchlistItem(target, WatchStatus.ON_HOLD, null, 10, skipFillerEnabled = true)
                dao.insertEpisodeGuides((1..30).map { number ->
                    EpisodeGuideEntity(1, 900_001, number, "", isFiller = number in 11..19, isRecap = false, fetchedAt = 1L)
                })

                val vm = MyListViewModel(SampleAnimeRepository(ContentFilter()), watchlist, ContentFilter(), guides)
                val shownNumbers = mutableListOf<Int?>()
                val job = launch {
                    vm.uiState.collect { state -> state.shows.forEach { shownNumbers += it.nextEpisodeNumber(skipFiller = true) } }
                }
                advanceUntilIdle()
                assertTrue(shownNumbers.isEmpty())

                watchlist.saveWatchlistItem(target, WatchStatus.WATCHING, null, 10, skipFillerEnabled = true)
                advanceUntilIdle()
                assertEquals(setOf<Int?>(20), shownNumbers.toSet())

                // The other tabs still tell how far a show is
                watchlist.saveWatchlistItem(target, WatchStatus.ON_HOLD, null, 10, skipFillerEnabled = true)
                vm.selectTab(MyListTab.ON_HOLD)
                advanceUntilIdle()
                assertEquals(10, vm.uiState.value.shows.single().watchedCount)
                assertFalse(vm.uiState.value.isLoading)
                job.cancel()
            }
        } finally {
            Dispatchers.resetMain()
        }
    }
}
