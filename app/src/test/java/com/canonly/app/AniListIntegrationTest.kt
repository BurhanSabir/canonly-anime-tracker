package com.canonly.app

import androidx.compose.ui.graphics.Color
import com.canonly.app.data.AniListRepository
import com.canonly.app.data.AnimeBlockedException
import com.canonly.app.data.ContentFilter
import com.canonly.app.data.SampleAnimeRepository
import com.canonly.app.data.anilist.AniListApi
import com.canonly.app.data.anilist.AniListCoverImageDto
import com.canonly.app.data.anilist.AniListDataSource
import com.canonly.app.data.anilist.AniListFuzzyDateDto
import com.canonly.app.data.anilist.AniListMediaData
import com.canonly.app.data.anilist.AniListMediaDto
import com.canonly.app.data.anilist.AniListNextAiringEpisodeDto
import com.canonly.app.data.anilist.AniListPageData
import com.canonly.app.data.anilist.AniListPageDto
import com.canonly.app.data.anilist.AniListRateLimitException
import com.canonly.app.data.anilist.AniListRemoteDataSource
import com.canonly.app.data.anilist.AniListSearchFilter
import com.canonly.app.data.anilist.AniListTextUtils
import com.canonly.app.data.anilist.AniListTitleDto
import com.canonly.app.data.anilist.GraphQLRequest
import com.canonly.app.data.anilist.GraphQLResponse
import com.canonly.app.data.watchlist.EpisodeGuideEntity
import com.canonly.app.data.watchlist.ListEntryEntity
import com.canonly.app.data.watchlist.WatchedEpisodeEntity
import com.canonly.app.data.watchlist.WatchlistDao
import com.canonly.app.data.watchlist.WatchlistRepository
import com.canonly.app.data.watchlist.WatchlistStats
import com.canonly.app.model.WatchStatus
import com.canonly.app.ui.viewmodel.AnimeDetailViewModel
import com.canonly.app.ui.viewmodel.SearchContentState
import com.canonly.app.ui.viewmodel.SearchFilterChip
import com.canonly.app.ui.viewmodel.SearchViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response

@OptIn(ExperimentalCoroutinesApi::class)
class AniListIntegrationTest {

    @Test
    fun stripHtmlTags_removesAniListSpoilersFirstThenHtmlAndEntities() {
        val raw = "A young ninja~!with a hidden<br>spoiler!~ dreams of becoming <i>Hokage</i> &amp; protecting everyone&#039;s smiles.<p>New line~!secret ending!~</p>"
        val clean = AniListTextUtils.stripHtmlTags(raw)

        assertFalse(clean.contains("~!"))
        assertFalse(clean.contains("!~"))
        assertFalse(clean.contains("hidden"))
        assertFalse(clean.contains("secret ending"))
        assertFalse(clean.contains("<"))
        assertFalse(clean.contains(">"))
        assertTrue(clean.contains("A young ninja"))
        assertTrue(clean.contains("Hokage & protecting everyone's smiles."))
        assertTrue(clean.endsWith("New line"))
    }

    @Test
    fun parseAniListColor_usesHexOrPaletteFallback() {
        val parsed = AniListTextUtils.parseAniListColor("#E47824", animeId = 20)
        assertEquals(Color(0xFFE47824), parsed)

        val fallback = AniListTextUtils.parseAniListColor("not-a-color", animeId = 100)
        assertTrue(fallback != Color.Unspecified)
    }

    @Test
    fun remoteDataSource_caps429WaitAt10SecondsAndThrowsRateLimitOnSecond429() = runBlocking {
        var calls = 0
        val sleepDurations = mutableListOf<Long>()

        val fakeApi = object : AniListApi {
            override suspend fun executePageQuery(request: GraphQLRequest): Response<GraphQLResponse<AniListPageData>> {
                calls++
                val raw = okhttp3.Response.Builder()
                    .request(okhttp3.Request.Builder().url("https://graphql.anilist.co/").build())
                    .protocol(okhttp3.Protocol.HTTP_1_1)
                    .code(429)
                    .message("Too Many Requests")
                    .header("Retry-After", "45")
                    .body("Rate limited".toResponseBody("text/plain".toMediaType()))
                    .build()
                return Response.error(raw.body!!, raw)
            }

            override suspend fun executeMediaQuery(request: GraphQLRequest): Response<GraphQLResponse<AniListMediaData>> {
                error("Unused")
            }

            override suspend fun executeMediaListCollectionQuery(
                request: GraphQLRequest
            ): Response<GraphQLResponse<com.canonly.app.data.anilist.AniListMediaListCollectionData>> {
                error("Unused")
            }
        }

        val remote = AniListRemoteDataSource(
            api = fakeApi,
            sleeper = { ms -> sleepDurations += ms }
        )

        var caught: Throwable? = null
        try {
            remote.searchOrTrending("", AniListSearchFilter.ALL)
        } catch (t: Throwable) {
            caught = t
        }

        assertEquals(2, calls)
        assertEquals(listOf(10_000L), sleepDurations)
        assertTrue(caught is AniListRateLimitException)
    }

    @Test
    fun remoteDataSource_enforcesContentRulesAndRetries429Once() = runBlocking {
        var pageCallCount = 0
        var lastRequest: GraphQLRequest? = null
        val sleepDurations = mutableListOf<Long>()

        val fakeApi = object : AniListApi {
            override suspend fun executePageQuery(request: GraphQLRequest): Response<GraphQLResponse<AniListPageData>> {
                pageCallCount++
                lastRequest = request
                return if (pageCallCount == 1) {
                    val raw = okhttp3.Response.Builder()
                        .request(okhttp3.Request.Builder().url("https://graphql.anilist.co/").build())
                        .protocol(okhttp3.Protocol.HTTP_1_1)
                        .code(429)
                        .message("Too Many Requests")
                        .header("Retry-After", "3")
                        .body("Rate limited".toResponseBody("text/plain".toMediaType()))
                        .build()
                    Response.error(raw.body!!, raw)
                } else {
                    Response.success(
                        GraphQLResponse(
                            data = AniListPageData(
                                page = AniListPageDto(
                                    media = listOf(
                                        AniListMediaDto(
                                            id = 20,
                                            isAdult = false,
                                            title = AniListTitleDto(english = "Naruto", romaji = "Naruto"),
                                            format = "TV",
                                            episodes = 220,
                                            seasonYear = 2002,
                                            genres = listOf("Action", "Adventure")
                                        )
                                    )
                                )
                            )
                        )
                    )
                }
            }

            override suspend fun executeMediaQuery(request: GraphQLRequest): Response<GraphQLResponse<AniListMediaData>> {
                lastRequest = request
                return Response.success(GraphQLResponse(data = AniListMediaData(media = null)))
            }

            override suspend fun executeMediaListCollectionQuery(
                request: GraphQLRequest
            ): Response<GraphQLResponse<com.canonly.app.data.anilist.AniListMediaListCollectionData>> {
                error("Unused")
            }
        }

        val remote = AniListRemoteDataSource(
            api = fakeApi,
            sleeper = { ms -> sleepDurations += ms }
        )

        val results = remote.searchOrTrending("Naruto", AniListSearchFilter.TV)
        assertEquals(2, pageCallCount)
        assertEquals(listOf(3_000L), sleepDurations)
        assertEquals(1, results.size)
        assertEquals(20, results.first().id)

        val query = lastRequest!!.query
        assertTrue(query.contains("isAdult: false"))
        assertTrue(query.contains("genre_not_in: [\"Hentai\", \"Ecchi\"]"))
        assertFalse(query.contains("trailer"))
        assertFalse(query.contains("bannerImage"))
    }

    @Test
    fun aniListRepository_verifiesCore6IdsBlocksAdultDetailAndHasNoSessionWatchlist() = runBlocking {
        assertEquals(20, AniListRepository.coreSampleToAniListId["naruto"])
        assertEquals(21, AniListRepository.coreSampleToAniListId["one_piece"])
        assertEquals(11061, AniListRepository.coreSampleToAniListId["hunter_x_hunter"])
        assertEquals(16498, AniListRepository.coreSampleToAniListId["attack_on_titan"])
        assertEquals(5114, AniListRepository.coreSampleToAniListId["fma_brotherhood"])
        assertEquals(113415, AniListRepository.coreSampleToAniListId["jujutsu_kaisen"])

        var searchCalls = 0
        var detailCalls = 0

        val fakeSource = object : AniListDataSource {
            override suspend fun searchOrTrending(
                query: String,
                filter: AniListSearchFilter
            ): List<AniListMediaDto> {
                searchCalls++
                return listOf(
                    AniListMediaDto(
                        id = 20,
                        isAdult = false,
                        title = AniListTitleDto(english = "Naruto", romaji = "NARUTO"),
                        coverImage = AniListCoverImageDto(
                            large = "https://img.example/naruto.jpg",
                            color = "#E45D25"
                        ),
                        format = "TV",
                        status = "FINISHED",
                        episodes = 220,
                        seasonYear = 2002,
                        genres = listOf("Action", "Adventure"),
                        averageScore = 80
                    ),
                    AniListMediaDto(
                        id = 154587,
                        isAdult = false,
                        title = AniListTitleDto(english = "Frieren: Beyond Journey's End", romaji = "Sousou no Frieren"),
                        coverImage = AniListCoverImageDto(
                            large = "https://img.example/frieren.jpg",
                            color = "#50A188"
                        ),
                        format = "TV",
                        status = "RELEASING",
                        episodes = 28,
                        seasonYear = 2023,
                        genres = listOf("Adventure", "Drama", "Fantasy"),
                        averageScore = 91
                    ),
                    AniListMediaDto(
                        id = 999999,
                        isAdult = false,
                        title = AniListTitleDto(english = "Sneaky Ecchi", romaji = "Sneaky"),
                        genres = listOf("Comedy", "Ecchi")
                    )
                )
            }

            override suspend fun fetchAnimeDetail(anilistId: Int): AniListMediaDto? {
                detailCalls++
                return when (anilistId) {
                    20 -> AniListMediaDto(
                        id = 20,
                        isAdult = false,
                        title = AniListTitleDto(english = "Naruto", romaji = "NARUTO"),
                        coverImage = AniListCoverImageDto(
                            extraLarge = "https://img.example/naruto_xl.jpg",
                            color = "#E45D25"
                        ),
                        format = "TV",
                        status = "FINISHED",
                        episodes = 220,
                        duration = 23,
                        season = "FALL",
                        seasonYear = 2002,
                        genres = listOf("Action", "Adventure"),
                        averageScore = 80,
                        description = "<p>Ninja story~!hidden spoiler!~ &amp; canon guide.</p>"
                    )
                    154587 -> AniListMediaDto(
                        id = 154587,
                        isAdult = false,
                        title = AniListTitleDto(english = "Frieren: Beyond Journey's End", romaji = "Sousou no Frieren"),
                        coverImage = AniListCoverImageDto(
                            extraLarge = "https://img.example/frieren_xl.jpg",
                            color = "#50A188"
                        ),
                        format = "TV",
                        status = "RELEASING",
                        episodes = 28,
                        duration = 24,
                        season = "FALL",
                        seasonYear = 2023,
                        genres = listOf("Adventure", "Fantasy"),
                        averageScore = 91,
                        description = "Elven mage journey<br>after the Demon King.",
                        nextAiringEpisode = AniListNextAiringEpisodeDto(
                            episode = 29,
                            timeUntilAiring = 90_000
                        )
                    )
                    777777 -> AniListMediaDto(
                        id = 777777,
                        isAdult = true,
                        title = AniListTitleDto(english = "Blocked Ecchi Show", romaji = "Blocked"),
                        genres = listOf("Comedy", "Ecchi")
                    )
                    else -> null
                }
            }
        }

        val repo = AniListRepository(
            sampleRepository = SampleAnimeRepository(ContentFilter()),
            remoteDataSource = fakeSource,
            contentFilter = ContentFilter()
        )

        val search1 = repo.searchAnime("", AniListSearchFilter.ALL).getOrThrow()
        assertEquals(2, search1.size)
        assertTrue(search1.none { it.title.contains("Ecchi") })

        val search2 = repo.searchAnime("", AniListSearchFilter.ALL).getOrThrow()
        assertEquals(2, search2.size)
        assertEquals(1, searchCalls)

        val narutoDetail = repo.fetchAnimeDetail("naruto").getOrThrow()
        assertNotNull(narutoDetail)
        assertEquals("naruto", narutoDetail!!.id)
        assertTrue(narutoDetail.hasSampleFillerGuide)
        assertEquals(90, narutoDetail.skippableCount)
        assertEquals("Ninja story & canon guide.", narutoDetail.description)

        val narutoViaAniId = repo.fetchAnimeDetail("anilist_20").getOrThrow()
        assertEquals("naruto", narutoViaAniId!!.id)
        assertEquals(1, detailCalls)

        // No session watchlist: adding external AniList show does not add to animeCatalog
        val frierenDetail = repo.fetchAnimeDetail("anilist_154587").getOrThrow()!!
        assertFalse(frierenDetail.hasSampleFillerGuide)
        assertEquals(WatchStatus.NONE, frierenDetail.watchStatus)
        repo.addToWatchList("anilist_154587")
        assertFalse(repo.animeCatalog.value.any { it.id == "anilist_154587" })
        assertEquals(WatchStatus.NONE, repo.observeAnime("anilist_154587").first()?.watchStatus)

        // Blocked title fails ContentFilter and returns AnimeBlockedException
        val blockedResult = repo.fetchAnimeDetail("anilist_777777")
        assertTrue(blockedResult.isFailure)
        assertTrue(blockedResult.exceptionOrNull() is AnimeBlockedException)
    }

    @Test
    fun animeDetailViewModel_setsIsBlockedWhenTitleFailsContentFilter() {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
            runTest(dispatcher) {
                val fakeSource = object : AniListDataSource {
                    override suspend fun searchOrTrending(
                        query: String,
                        filter: AniListSearchFilter
                    ): List<AniListMediaDto> = emptyList()

                    override suspend fun fetchAnimeDetail(anilistId: Int): AniListMediaDto =
                        AniListMediaDto(
                            id = anilistId,
                            isAdult = false,
                            title = AniListTitleDto(english = "Ecchi Title", romaji = "Ecchi"),
                            genres = listOf("Ecchi")
                        )
                }

                val repo = AniListRepository(
                    sampleRepository = SampleAnimeRepository(ContentFilter()),
                    remoteDataSource = fakeSource,
                    contentFilter = ContentFilter()
                )
                val watchlistRepo = WatchlistRepository(InMemoryTestWatchlistDao())
                val vm = AnimeDetailViewModel("anilist_888", repo, watchlistRepo, ContentFilter())
                val job = launch { vm.uiState.collect {} }

                advanceUntilIdle()
                assertTrue(vm.uiState.value.isBlocked)
                assertNull(vm.uiState.value.anime)

                job.cancel()
                advanceTimeBy(6_000)
                advanceUntilIdle()
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun searchViewModel_flatMapLatestCancelsStaleSearchAndReports429() {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
            runTest(dispatcher) {
                val recordedQueries = mutableListOf<Pair<String, AniListSearchFilter>>()
                var throwRateLimit = false

                val fakeSource = object : AniListDataSource {
                    override suspend fun searchOrTrending(
                        query: String,
                        filter: AniListSearchFilter
                    ): List<AniListMediaDto> {
                        recordedQueries += query to filter
                        if (throwRateLimit) throw AniListRateLimitException()
                        if (query == "Slow") {
                            delay(2_000L)
                        }
                        return listOf(
                            AniListMediaDto(
                                id = if (query == "Slow") 1 else 21,
                                isAdult = false,
                                title = AniListTitleDto(
                                    english = if (query == "Slow") "Slow Stale Anime" else "One Piece",
                                    romaji = "ONE PIECE"
                                ),
                                format = "TV",
                                episodes = 1122,
                                seasonYear = 1999,
                                startDate = AniListFuzzyDateDto(year = 1999),
                                genres = listOf("Action", "Adventure")
                            )
                        )
                    }

                    override suspend fun fetchAnimeDetail(anilistId: Int): AniListMediaDto? = null
                }

                val repo = AniListRepository(
                    sampleRepository = SampleAnimeRepository(ContentFilter()),
                    remoteDataSource = fakeSource,
                    contentFilter = ContentFilter()
                )
                val watchlistRepo = WatchlistRepository(InMemoryTestWatchlistDao())
                val vm = SearchViewModel(repo, watchlistRepo, ContentFilter(), debounceMillis = 400L)
                val collectJob = launch { vm.uiState.collect {} }

                advanceUntilIdle()
                assertTrue((vm.uiState.value.contentState as SearchContentState.Success).isTrending)

                // Start "Slow" search -> debounce finishes at 400ms, request runs for 2000ms
                vm.onQueryChange("Slow")
                advanceTimeBy(500)

                // Keep typing before "Slow" finishes -> flatMapLatest cancels "Slow"
                vm.onQueryChange("Fast")
                advanceTimeBy(500)
                advanceUntilIdle()

                val latestSuccess = vm.uiState.value.contentState as SearchContentState.Success
                assertEquals(1, latestSuccess.results.size)
                assertEquals("One Piece", latestSuccess.results.first().title)

                // HTTP 429 error shows exact rate-limit message
                throwRateLimit = true
                vm.selectChip(SearchFilterChip.TV)
                advanceUntilIdle()
                val rateError = vm.uiState.value.contentState as SearchContentState.Error
                assertEquals("Too many requests, try again in a moment", rateError.message)

                collectJob.cancel()
                advanceTimeBy(6_000)
                advanceUntilIdle()
            }
        } finally {
            Dispatchers.resetMain()
        }
    }
}

internal class InMemoryTestWatchlistDao : WatchlistDao {
    private val entriesFlow = MutableStateFlow<List<ListEntryEntity>>(emptyList())
    private val watchedFlow = MutableStateFlow<List<WatchedEpisodeEntity>>(emptyList())
    private val guidesFlow = MutableStateFlow<List<EpisodeGuideEntity>>(emptyList())

    override fun observeAllEntries(): Flow<List<ListEntryEntity>> =
        entriesFlow.map { list ->
            list.filter { !it.isDeleted }.sortedByDescending { it.updatedAt }
        }

    override fun observeEntry(anilistId: Int): Flow<ListEntryEntity?> =
        entriesFlow.map { list ->
            list.firstOrNull { it.anilistId == anilistId && !it.isDeleted }
        }

    override suspend fun getActiveEntries(): List<ListEntryEntity> = observeAllEntries().first()

    override fun observeWatchedEpisodesOf(anilistIds: List<Int>): Flow<List<WatchedEpisodeEntity>> =
        watchedFlow.map { list -> list.filter { it.anilistId in anilistIds }.sortedBy { it.episodeNumber } }

    override fun observeStats(): Flow<WatchlistStats> =
        combine(entriesFlow, watchedFlow, guidesFlow) { entries, watched, guides ->
            val active = entries.filter { !it.isDeleted }.associateBy { it.anilistId }
            val ticks = watched.mapTo(HashSet()) { it.anilistId to it.episodeNumber }
            WatchlistStats(
                totalEpisodesWatched = watched.count { it.anilistId in active },
                totalFillerSkipped = guides.count { ep ->
                    (ep.isFiller || ep.isRecap) &&
                        ep.episodeNumber <= (active[ep.anilistId]?.currentEpisode ?: 0) &&
                        (ep.anilistId to ep.episodeNumber) !in ticks
                }
            )
        }

    override suspend fun getPendingSyncWatchedEpisodes(): List<WatchedEpisodeEntity> {
        val waiting = entriesFlow.value.filter { it.needsSync && !it.isDeleted }.mapTo(HashSet()) { it.anilistId }
        return watchedFlow.value.filter { it.anilistId in waiting }.sortedBy { it.episodeNumber }
    }

    override fun observeWatchedEpisodes(anilistId: Int): Flow<List<WatchedEpisodeEntity>> =
        watchedFlow.map { list ->
            list.filter { it.anilistId == anilistId }.sortedBy { it.episodeNumber }
        }

    override fun observeEpisodeGuidesOf(anilistIds: List<Int>): Flow<List<EpisodeGuideEntity>> =
        guidesFlow.map { list -> list.filter { it.anilistId in anilistIds }.sortedBy { it.episodeNumber } }

    override fun observeEpisodeGuides(anilistId: Int): Flow<List<EpisodeGuideEntity>> =
        guidesFlow.map { list ->
            list.filter { it.anilistId == anilistId }.sortedBy { it.episodeNumber }
        }

    override fun observePendingSyncCount(): Flow<Int> =
        entriesFlow.map { list -> list.count { it.needsSync } }

    override suspend fun getPendingSyncCount(): Int =
        entriesFlow.value.count { it.needsSync }

    override suspend fun getPendingSyncEntries(): List<ListEntryEntity> =
        entriesFlow.value.filter { it.needsSync }

    override suspend fun getAllEntriesIncludingDeleted(): List<ListEntryEntity> =
        entriesFlow.value

    override suspend fun getEntry(anilistId: Int): ListEntryEntity? =
        entriesFlow.value.firstOrNull { it.anilistId == anilistId }

    override suspend fun getWatchedEpisodes(anilistId: Int): List<WatchedEpisodeEntity> =
        watchedFlow.value.filter { it.anilistId == anilistId }.sortedBy { it.episodeNumber }

    override suspend fun getEpisodeGuides(anilistId: Int): List<EpisodeGuideEntity> =
        guidesFlow.value.filter { it.anilistId == anilistId }.sortedBy { it.episodeNumber }

    override suspend fun insertEntry(entry: ListEntryEntity) {
        check(entriesFlow.value.none { it.anilistId == entry.anilistId }) {
            "UNIQUE constraint failed: ListEntry.anilistId=${entry.anilistId}"
        }
        entriesFlow.value = entriesFlow.value + entry
    }

    override suspend fun updateEntry(entry: ListEntryEntity) {
        entriesFlow.value = entriesFlow.value.map {
            if (it.anilistId == entry.anilistId) entry else it
        }
    }

    override suspend fun insertWatchedEpisodes(episodes: List<WatchedEpisodeEntity>) {
        val existingEntryIds = entriesFlow.value.mapTo(HashSet()) { it.anilistId }
        val current = watchedFlow.value.toMutableList()
        episodes.forEach { ep ->
            check(ep.anilistId in existingEntryIds) {
                "FOREIGN KEY constraint failed: WatchedEpisode.anilistId=${ep.anilistId}"
            }
            if (current.none { it.anilistId == ep.anilistId && it.episodeNumber == ep.episodeNumber }) {
                current += ep
            }
        }
        watchedFlow.value = current
    }

    override suspend fun deleteWatchedEpisodesFrom(anilistId: Int, fromEpisode: Int) {
        watchedFlow.value = watchedFlow.value.filterNot {
            it.anilistId == anilistId && it.episodeNumber >= fromEpisode
        }
    }

    override suspend fun deleteAllWatchedEpisodes(anilistId: Int) {
        watchedFlow.value = watchedFlow.value.filterNot { it.anilistId == anilistId }
    }

    override suspend fun deleteEntry(anilistId: Int) {
        // Simulates ForeignKey(onDelete = ForeignKey.CASCADE)
        deleteAllWatchedEpisodes(anilistId)
        entriesFlow.value = entriesFlow.value.filterNot { it.anilistId == anilistId }
    }

    override suspend fun markNeedsSync(anilistId: Int) {
        entriesFlow.value = entriesFlow.value.map {
            if (it.anilistId == anilistId) it.copy(needsSync = true) else it
        }
    }

    override suspend fun clearNeedsSyncIfUnchanged(anilistId: Int, syncedUpdatedAt: Long) {
        entriesFlow.value = entriesFlow.value.map {
            if (it.anilistId == anilistId && it.updatedAt == syncedUpdatedAt) {
                it.copy(needsSync = false)
            } else {
                it
            }
        }
    }

    override suspend fun insertEpisodeGuides(episodes: List<EpisodeGuideEntity>) {
        if (episodes.isEmpty()) return
        val incomingKeys = episodes.mapTo(HashSet()) { it.anilistId to it.episodeNumber }
        guidesFlow.value = guidesFlow.value.filterNot { (it.anilistId to it.episodeNumber) in incomingKeys } + episodes
    }

    override suspend fun deleteEpisodeGuides(anilistId: Int) {
        guidesFlow.value = guidesFlow.value.filterNot { it.anilistId == anilistId }
    }

    override suspend fun deleteAllEpisodeGuidesGlobal() {
        guidesFlow.value = emptyList()
    }

    override suspend fun saveEpisodeGuidesIfWatchlisted(
        anilistId: Int,
        episodes: List<EpisodeGuideEntity>
    ): Boolean {
        val activeEntry = entriesFlow.value.firstOrNull { it.anilistId == anilistId && !it.isDeleted } ?: return false
        deleteEpisodeGuides(activeEntry.anilistId)
        insertEpisodeGuides(episodes)
        return true
    }

    override suspend fun deleteAllWatchedEpisodesGlobal() {
        watchedFlow.value = emptyList()
    }

    override suspend fun deleteAllEntriesGlobal() {
        entriesFlow.value = emptyMap<Int, ListEntryEntity>().values.toList()
    }

    override suspend fun softDeleteEntryAndEpisodes(anilistId: Int, updatedAt: Long) {
        entriesFlow.value = entriesFlow.value.map {
            if (it.anilistId == anilistId) {
                it.copy(
                    currentEpisode = 0,
                    rating = null,
                    startedAt = null,
                    completedAt = null,
                    updatedAt = updatedAt,
                    isDeleted = true,
                    needsSync = true
                )
            } else {
                it
            }
        }
        deleteAllWatchedEpisodes(anilistId)
        deleteEpisodeGuides(anilistId)
    }
}
