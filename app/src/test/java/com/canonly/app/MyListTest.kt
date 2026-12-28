package com.canonly.app

import com.canonly.app.data.ContentFilter
import com.canonly.app.data.RecentSearchesStore
import com.canonly.app.data.SampleAnimeRepository
import com.canonly.app.data.watchlist.WatchlistRepository
import com.canonly.app.data.watchlist.WatchlistTarget
import com.canonly.app.model.WatchStatus
import com.canonly.app.ui.screens.myListProgressText
import com.canonly.app.ui.viewmodel.MyListSort
import com.canonly.app.ui.viewmodel.MyListTab
import com.canonly.app.ui.viewmodel.MyListViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MyListTest {

    private fun target(id: Int, title: String, total: Int) =
        WatchlistTarget(id, title, null, 0xFF1F7A45L, totalEpisodes = total)

    @Test
    fun showsCountsOrderAndOneTapMarking() {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
            runTest(dispatcher) {
                val watchlist = WatchlistRepository(InMemoryTestWatchlistDao())
                val vm = MyListViewModel(SampleAnimeRepository(ContentFilter()), watchlist, ContentFilter())
                val job = launch { vm.uiState.collect {} }

                watchlist.saveWatchlistItem(target(900001, "Zebra", 3), WatchStatus.WATCHING, 5, 2, skipFillerEnabled = true)
                watchlist.saveWatchlistItem(target(900002, "Apple", 12), WatchStatus.WATCHING, 9, 1, skipFillerEnabled = true)
                watchlist.saveWatchlistItem(target(900003, "Mango", 12), WatchStatus.PLAN_TO_WATCH, null, 0, skipFillerEnabled = true)
                advanceUntilIdle()

                assertEquals(2, vm.uiState.value.countByTab[MyListTab.WATCHING])
                assertEquals(1, vm.uiState.value.countByTab[MyListTab.PLAN_TO_WATCH])
                assertEquals(3, vm.uiState.value.totalCount)

                vm.selectSort(MyListSort.TITLE)
                advanceUntilIdle()
                assertEquals(listOf("Apple", "Zebra"), vm.uiState.value.shows.map { it.title })

                // Zebra has one episode left. Marking it asks whether the show is finished.
                vm.markNextEpisodeWatched(vm.uiState.value.shows.last())
                advanceUntilIdle()
                assertEquals("Zebra", vm.uiState.value.pendingCompletion?.title)

                vm.confirmMarkCompleted()
                advanceUntilIdle()
                assertEquals(1, vm.uiState.value.countByTab[MyListTab.COMPLETED])
                assertNotNull(vm.uiState.value.pendingRatingPrompt)
                job.cancel()
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun progressTextIsPlain() {
        assertEquals("Next: Ep 76 of 148", myListProgressText(WatchStatus.WATCHING, 75, 148, 76))
        assertEquals("Up to date · Ep 1155", myListProgressText(WatchStatus.WATCHING, 1155, 0, null))
        assertEquals("All 12 episodes watched", myListProgressText(WatchStatus.COMPLETED, 12, 12, null))
        assertEquals("Not started", myListProgressText(WatchStatus.PLAN_TO_WATCH, 0, 0, null))
    }

    @Test
    fun recentSearchesKeepNewestFirstWithoutRepeats() {
        val store = RecentSearchesStore()
        listOf("naruto", "a", "bleach", "Naruto ").forEach(store::add)
        assertEquals(listOf("Naruto", "bleach"), store.searches.value)
        repeat(20) { store.add("show $it") }
        assertEquals(8, store.searches.value.size)
        store.clear()
        assertTrue(store.searches.value.isEmpty())
    }
}
