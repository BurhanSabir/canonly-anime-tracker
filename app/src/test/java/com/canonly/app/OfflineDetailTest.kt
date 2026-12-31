package com.canonly.app

import com.canonly.app.data.AnimeRepository
import com.canonly.app.data.ContentFilter
import com.canonly.app.data.SampleAnimeRepository
import com.canonly.app.data.watchlist.WatchlistRepository
import com.canonly.app.data.watchlist.WatchlistTarget
import com.canonly.app.model.Anime
import com.canonly.app.model.WatchStatus
import com.canonly.app.ui.viewmodel.AnimeDetailViewModel
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class OfflineDetailTest {

    /** The app was just started and there is no internet: nothing is cached and every request fails. */
    private val offline = object : AnimeRepository by SampleAnimeRepository(ContentFilter()) {
        override fun observeAnime(animeId: String): Flow<Anime?> = flowOf(null)
        override suspend fun fetchAnimeDetail(animeId: String): Result<Anime?> = Result.failure(IOException("offline"))
    }

    @Test
    fun aShowInTheUsersListOpensWithoutInternet() {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
            runTest(dispatcher) {
                val watchlist = WatchlistRepository(InMemoryTestWatchlistDao())
                watchlist.saveWatchlistItem(
                    WatchlistTarget(20, "Naruto", "https://example.com/naruto.jpg", 0xFFE8762DL, totalEpisodes = 220),
                    WatchStatus.WATCHING, null, 5, skipFillerEnabled = false
                )
                // Naruto has a short ID of its own, other shows use the AniList ID
                val saved = AnimeDetailViewModel("naruto", offline, watchlist)
                val unknown = AnimeDetailViewModel("anilist_777", offline, watchlist)
                val jobs = listOf(launch { saved.uiState.collect {} }, launch { unknown.uiState.collect {} })
                advanceUntilIdle()

                assertEquals("Naruto", saved.uiState.value.anime?.title)
                assertEquals(5, saved.uiState.value.anime?.currentEpisode)
                assertNotNull(saved.uiState.value.errorMessage)
                assertEquals("https://example.com/naruto.jpg", saved.uiState.value.anime?.coverImageUrl)
                assertNull(unknown.uiState.value.anime)
                assertNotNull(unknown.uiState.value.errorMessage)
                jobs.forEach { it.cancel() }
            }
        } finally {
            Dispatchers.resetMain()
        }
    }
}
