package com.canonly.app

import com.canonly.app.data.AniListRepository
import com.canonly.app.data.ContentFilter
import com.canonly.app.data.SampleAnimeRepository
import com.canonly.app.data.SearchTitleHints
import com.canonly.app.data.anilist.AniListApi
import com.canonly.app.data.anilist.AniListCoverImageDto
import com.canonly.app.data.anilist.AniListDataSource
import com.canonly.app.data.anilist.AniListMediaDto
import com.canonly.app.data.anilist.AniListMediaData
import com.canonly.app.data.anilist.AniListMediaListCollectionData
import com.canonly.app.data.anilist.AniListPageData
import com.canonly.app.data.anilist.AniListPageDto
import com.canonly.app.data.anilist.AniListRemoteDataSource
import com.canonly.app.data.anilist.AniListSearchFilter
import com.canonly.app.data.anilist.AniListSearchPage
import com.canonly.app.data.anilist.AniListTitleDto
import com.canonly.app.data.anilist.GraphQLRequest
import com.canonly.app.data.anilist.GraphQLResponse
import com.canonly.app.data.watchlist.WatchlistRepository
import com.canonly.app.data.watchlist.withMissingEpisodes
import com.canonly.app.model.Episode
import com.canonly.app.model.EpisodeType
import com.canonly.app.model.findNextEpisodeNumber
import com.canonly.app.ui.viewmodel.SearchContentState
import com.canonly.app.ui.viewmodel.SearchFilterChip
import com.canonly.app.ui.viewmodel.SearchViewModel
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Response

/** Paging, and the gaps found when 3,473 real anime were checked on 30 December 2026. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AllAnimeDataTest {

    private fun media(id: Int, status: String = "FINISHED", episodes: Int? = 12, cover: String? = null) = AniListMediaDto(
        id = 1_000_000 + id, title = AniListTitleDto(romaji = "Show $id"), format = "TV", status = status,
        episodes = episodes, coverImage = AniListCoverImageDto(extraLarge = cover, large = cover)
    )

    /** 60 shows in pages of 25. The last show of a page comes again at the top of the next one. */
    private class PagedSource : AniListDataSource {
        val asked = mutableListOf<Pair<String, Int>>()
        var isOffline = false

        override suspend fun searchOrTrending(query: String, filter: AniListSearchFilter) = searchPage(query, filter, 1).media
        override suspend fun fetchAnimeDetail(anilistId: Int): AniListMediaDto? = null
        override suspend fun searchPage(query: String, filter: AniListSearchFilter, page: Int): AniListSearchPage {
            asked += query to page
            if (isOffline) throw IOException("offline")
            val first = (page - 1) * 25
            val ids = (first until minOf(first + 25, 60)).map { if (it == first && page > 1) it - 1 else it }
            return AniListSearchPage(
                media = ids.map {
                    AniListMediaDto(id = 1_000_000 + it, title = AniListTitleDto(romaji = "Show $it"), format = "TV", episodes = 12)
                },
                hasNextPage = page < 3
            )
        }
    }

    private fun repository(source: AniListDataSource) = AniListRepository(SampleAnimeRepository(ContentFilter()), source)

    private fun searchTest(source: PagedSource, body: suspend TestScope.(SearchViewModel) -> Unit) {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
            runTest(dispatcher) {
                val vm = SearchViewModel(repository(source), WatchlistRepository(InMemoryTestWatchlistDao()), ContentFilter())
                body(vm)
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    private val SearchViewModel.found: SearchContentState.Success
        get() = uiState.value.contentState as SearchContentState.Success

    @Test
    fun searchLoadsOnePageAtATimeWithoutDoubles() {
        val source = PagedSource()
        searchTest(source) { vm ->
            val screen = launch { vm.uiState.collect {} }
            vm.onQueryChange("show")
            advanceUntilIdle()
            assertEquals(25, vm.found.results.size)
            assertTrue(vm.found.hasMore)
            val key = vm.found.searchKey

            vm.loadMore()
            vm.loadMore() // The same scroll asks twice: still one page
            advanceUntilIdle()
            assertEquals(49, vm.found.results.size)
            assertEquals(1, source.asked.count { it == "show" to 2 })
            assertEquals("The list must not jump to the top", key, vm.found.searchKey)

            vm.loadMore()
            advanceUntilIdle()
            assertEquals(58, vm.found.results.size)
            assertEquals(58, vm.found.results.distinctBy { it.id }.size)
            assertFalse(vm.found.hasMore)

            vm.loadMore()
            advanceUntilIdle()
            assertEquals(1, source.asked.count { it == "show" to 3 })
            assertEquals(0, source.asked.count { it == "show" to 4 })
            screen.cancel()
        }
    }

    @Test
    fun loadedPagesStayAfterOpeningAShowAndANewSearchStartsAgain() {
        val source = PagedSource()
        searchTest(source) { vm ->
            var screen = launch { vm.uiState.collect {} }
            vm.onQueryChange("show")
            advanceUntilIdle()
            vm.loadMore()
            advanceUntilIdle()
            assertEquals(49, vm.found.results.size)

            screen.cancel()
            advanceTimeBy(20_000) // A show page was open for a while
            val before = source.asked.size
            screen = launch { vm.uiState.collect {} }
            advanceUntilIdle()
            assertEquals(49, vm.found.results.size)
            assertEquals(before, source.asked.size)

            vm.selectChip(SearchFilterChip.MOVIE)
            advanceUntilIdle()
            assertEquals(25, vm.found.results.size)
            screen.cancel()
        }
    }

    @Test
    fun aFailedPageKeepsTheListAndCanBeTriedAgain() {
        val source = PagedSource()
        searchTest(source) { vm ->
            val screen = launch { vm.uiState.collect {} }
            vm.onQueryChange("show")
            advanceUntilIdle()
            source.isOffline = true
            vm.loadMore()
            advanceUntilIdle()
            assertEquals(25, vm.found.results.size)
            assertTrue(vm.found.hasLoadMoreFailed)
            assertFalse(vm.found.isLoadingMore)

            source.isOffline = false
            vm.loadMore()
            advanceUntilIdle()
            assertEquals(49, vm.found.results.size)
            assertFalse(vm.found.hasLoadMoreFailed)
            screen.cancel()
        }
    }

    @Test
    fun laterPagesContinueTheCompletedName() = runBlocking {
        val asked = mutableListOf<Pair<String, Int>>()
        val source = object : AniListDataSource {
            override suspend fun searchOrTrending(query: String, filter: AniListSearchFilter): List<AniListMediaDto> = emptyList()
            override suspend fun fetchAnimeDetail(anilistId: Int): AniListMediaDto? = null
            override suspend fun searchPage(query: String, filter: AniListSearchFilter, page: Int): AniListSearchPage {
                asked += query to page
                if (query != "One Piece") return AniListSearchPage(emptyList(), hasNextPage = false)
                val found = AniListMediaDto(id = 2_000_000 + page, title = AniListTitleDto(romaji = "ONE PIECE $page"))
                return AniListSearchPage(listOf(found), hasNextPage = page == 1)
            }
        }
        val repo = repository(source)
        assertTrue(repo.searchAnimePage("onepiece", AniListSearchFilter.ALL, 1).getOrThrow().hasMore)
        val second = repo.searchAnimePage("onepiece", AniListSearchFilter.ALL, 2).getOrThrow()
        assertEquals("ONE PIECE 2", second.items.single().title)
        assertFalse(second.hasMore)
        assertEquals(listOf("onepiece" to 1, "One Piece" to 1, "One Piece" to 2), asked)
    }

    @Test
    fun joinedWordsAndSmallMistakesFindTheName() {
        mapOf(
            "onepiece" to "One Piece", "demonslayer" to "Demon Slayer", "deathnote" to "Death Note",
            "bleech" to "Bleach", "narutoo" to "Naruto", "beserk" to "Berserk", "tokyo gul" to "Tokyo Ghoul",
            "fairy tale" to "Fairy Tail", "no" to "No Game No Life", "narut" to "Naruto"
        ).forEach { (typed, meant) -> assertEquals(typed, meant, SearchTitleHints.complete(typed)) }
        listOf("qzx", "violin", "x", "summer wars").forEach { assertNull(it, SearchTitleHints.complete(it)) }
    }

    @Test
    fun anEpisodeTheServiceForgotIsNotJumpedOver() {
        // Soul Land 2 on the live service: 1, 2 and then 139
        val listed = listOf(1, 2, 139).map { Episode(it, "Name $it", 20, EpisodeType.CANON, isWatched = it <= 2) }
        val filled = listed.withMissingEpisodes(lastEpisode = 141)

        assertEquals((1..141).toList(), filled.map { it.number })
        assertEquals("Name 139", filled[138].title)
        assertEquals("Episode 3", filled[2].title)
        assertEquals(3, findNextEpisodeNumber(filled, { it.isWatched }, currentEpisode = 2, limit = 141, skipFiller = true))
        assertTrue(emptyList<Episode>().withMissingEpisodes(12).isEmpty())
        assertEquals(listed.take(2), listed.take(2).withMissingEpisodes())
    }

    @Test
    fun aShowThatHasNotStartedIsNotCalledOngoing() = runBlocking {
        val shows = listOf(
            media(1, status = "NOT_YET_RELEASED", episodes = null), media(2, status = "RELEASING", episodes = null),
            media(3, episodes = 1), media(4, episodes = 24), media(5, episodes = null)
        )
        val source = object : AniListDataSource {
            override suspend fun searchOrTrending(query: String, filter: AniListSearchFilter) = shows
            override suspend fun fetchAnimeDetail(anilistId: Int): AniListMediaDto? = null
        }
        val found = repository(source).searchAnime("", AniListSearchFilter.ALL).getOrThrow()
        assertEquals(listOf("Not out yet", "Ongoing", "1 ep", "24 eps", null), found.map { it.episodeCountLabel })
        assertEquals(0, found.first().maxAiredEpisode)
        assertNull(found.first().nextEpisodeNumber(skipFiller = true))
    }

    @Test
    fun aniListsGreyPictureIsNotACover() {
        val grey = "https://s4.anilist.co/file/anilistcdn/media/anime/cover/medium/default.jpg"
        assertNull(AniListCoverImageDto(extraLarge = grey, large = grey).bestUrl)
        assertEquals("https://x/bx1.jpg", AniListCoverImageDto(extraLarge = " ", large = "https://x/bx1.jpg").bestUrl)
    }

    @Test
    fun aSlowAnswerIsTriedOnceMoreButNoInternetFailsAtOnce() = runBlocking {
        fun api(calls: MutableList<Int>, failure: IOException) = object : AniListApi {
            override suspend fun executePageQuery(request: GraphQLRequest): Response<GraphQLResponse<AniListPageData>> {
                calls += 1
                if (calls.size == 1) throw failure
                return Response.success(GraphQLResponse(AniListPageData(AniListPageDto(media = listOf(media(1))))))
            }

            override suspend fun executeMediaQuery(request: GraphQLRequest): Response<GraphQLResponse<AniListMediaData>> =
                error("Unused")

            override suspend fun executeMediaListCollectionQuery(
                request: GraphQLRequest
            ): Response<GraphQLResponse<AniListMediaListCollectionData>> = error("Unused")
        }

        val slow = mutableListOf<Int>()
        val found = AniListRemoteDataSource(api(slow, SocketTimeoutException()), sleeper = {})
            .searchOrTrending("show", AniListSearchFilter.ALL)
        assertEquals(1, found.size)
        assertEquals(2, slow.size)

        val offline = mutableListOf<Int>()
        val result = runCatching {
            AniListRemoteDataSource(api(offline, UnknownHostException()), sleeper = {}).searchOrTrending("show", AniListSearchFilter.ALL)
        }
        assertTrue(result.isFailure)
        assertEquals(1, offline.size)
    }
}
