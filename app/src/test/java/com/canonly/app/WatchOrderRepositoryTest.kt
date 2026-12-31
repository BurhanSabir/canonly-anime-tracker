package com.canonly.app

import com.canonly.app.data.AniListRepository
import com.canonly.app.data.AnimeBlockedException
import com.canonly.app.data.ContentFilter
import com.canonly.app.data.SampleAnimeRepository
import com.canonly.app.data.anilist.AniListApi
import com.canonly.app.data.anilist.AniListCoverImageDto
import com.canonly.app.data.anilist.AniListDataSource
import com.canonly.app.data.anilist.AniListFuzzyDateDto
import com.canonly.app.data.anilist.AniListMediaConnectionDto
import com.canonly.app.data.anilist.AniListMediaData
import com.canonly.app.data.anilist.AniListMediaDto
import com.canonly.app.data.anilist.AniListPageData
import com.canonly.app.data.anilist.AniListPageDto
import com.canonly.app.data.anilist.AniListRelationEdgeDto
import com.canonly.app.data.anilist.AniListRemoteDataSource
import com.canonly.app.data.anilist.AniListSearchFilter
import com.canonly.app.data.anilist.AniListTitleDto
import com.canonly.app.data.anilist.GraphQLRequest
import com.canonly.app.data.anilist.GraphQLResponse
import com.canonly.app.data.anilist.WatchOrderGuidesStore
import com.canonly.app.data.anilist.WatchOrderRepository
import com.canonly.app.data.watchlist.WatchlistRepository
import com.canonly.app.data.watchlist.WatchlistTarget
import com.canonly.app.model.WatchOrderKind
import com.canonly.app.model.WatchOrderMode
import com.canonly.app.model.WatchStatus
import com.canonly.app.ui.viewmodel.WatchOrderViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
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
import retrofit2.Response
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class WatchOrderRepositoryTest {

    private fun mediaNode(
        id: Int,
        title: String,
        type: String? = "ANIME",
        format: String = "TV",
        episodes: Int? = 12,
        year: Int? = 2020,
        month: Int? = 1,
        day: Int? = 1,
        isAdult: Boolean = false,
        genres: List<String> = listOf("Action"),
        edges: List<Pair<String, AniListMediaDto>> = emptyList()
    ): AniListMediaDto = AniListMediaDto(
        id = id,
        idMal = id + 10000,
        type = type,
        isAdult = isAdult,
        title = AniListTitleDto(english = title, romaji = title),
        coverImage = AniListCoverImageDto(color = "#E45D25"),
        format = format,
        status = "FINISHED",
        episodes = episodes,
        seasonYear = year,
        startDate = AniListFuzzyDateDto(year = year, month = month, day = day),
        genres = genres,
        relations = AniListMediaConnectionDto(
            edges = edges.map { (rel, target) ->
                AniListRelationEdgeDto(relationType = rel, node = target)
            }
        )
    )

    private fun fakeDataSourceFromMap(
        nodes: Map<Int, AniListMediaDto>,
        recordedBatches: MutableList<List<Int>>? = null
    ): AniListDataSource = object : AniListDataSource {
        override suspend fun searchOrTrending(
            query: String,
            filter: AniListSearchFilter
        ): List<AniListMediaDto> = emptyList()

        override suspend fun fetchAnimeDetail(anilistId: Int): AniListMediaDto? = nodes[anilistId]

        override suspend fun fetchAnimeRelationsBatch(ids: List<Int>): List<AniListMediaDto> {
            recordedBatches?.add(ids)
            return ids.mapNotNull { nodes[it] }
        }
    }

    @Test
    fun remoteDataSource_batchRelationsQueryEnforcesContentAndOmitsTrailerBanner() = runBlocking {
        var capturedRequest: GraphQLRequest? = null
        val api = object : AniListApi {
            override suspend fun executePageQuery(request: GraphQLRequest): Response<GraphQLResponse<AniListPageData>> {
                capturedRequest = request
                return Response.success(
                    GraphQLResponse(
                        data = AniListPageData(
                            page = AniListPageDto(
                                media = listOf(mediaNode(10, "Root Anime"))
                            )
                        )
                    )
                )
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

        val remote = AniListRemoteDataSource(api = api)
        val result = remote.fetchAnimeRelationsBatch(listOf(10, 10, 20))
        assertEquals(1, result.size)
        val query = capturedRequest!!.query
        assertTrue(query.contains("id_in:"))
        assertTrue(query.contains("type: ANIME"))
        assertTrue(query.contains("isAdult: false"))
        assertTrue(query.contains("genre_not_in: [\"Hentai\", \"Ecchi\"]"))
        assertFalse(query.contains("trailer"))
        assertFalse(query.contains("bannerImage"))
    }

    @Test
    fun bfsWalk_capsAt6LevelsAnd60NodesAndBatchesOneQueryPerLevel() = runBlocking {
        // 10-level linear chain: 1 -> 2 -> 3 -> ... -> 10
        val deepNodes = LinkedHashMap<Int, AniListMediaDto>()
        val bareNodes = (1..10).associateWith { id ->
            mediaNode(id, "Part $id", year = 2000 + id)
        }
        for (id in 1..10) {
            val edges = buildList {
                if (id > 1) add("PREQUEL" to bareNodes[id - 1]!!)
                if (id < 10) add("SEQUEL" to bareNodes[id + 1]!!)
            }
            deepNodes[id] = mediaNode(id, "Part $id", year = 2000 + id, edges = edges)
        }
        val deepBatches = mutableListOf<List<Int>>()
        val deepRepo = WatchOrderRepository(
            remoteDataSource = fakeDataSourceFromMap(deepNodes, deepBatches),
            guidesStore = WatchOrderGuidesStore(emptyList())
        )

        val deepOrder = deepRepo.loadFranchiseWatchOrder("anilist_1").getOrThrow()
        assertEquals(6, deepBatches.size) // Max 6 levels
        assertEquals(6, deepOrder.releaseTimeline.size)
        assertEquals(listOf(1, 2, 3, 4, 5, 6), deepOrder.releaseTimeline.map { it.anilistId })

        // Wide hub: root 1 has 80 sequel/side neighbors -> capped at 60 anime total
        val wideBare = (1..81).associateWith { id -> mediaNode(id, "Entry $id", year = 2000 + id) }
        val wideMap = LinkedHashMap<Int, AniListMediaDto>()
        wideMap[1] = mediaNode(
            id = 1,
            title = "Hub",
            year = 2000,
            edges = (2..81).map { "SIDE_STORY" to wideBare[it]!! }
        )
        for (id in 2..81) {
            wideMap[id] = wideBare[id]!!
        }
        val wideBatches = mutableListOf<List<Int>>()
        val wideRepo = WatchOrderRepository(
            remoteDataSource = fakeDataSourceFromMap(wideMap, wideBatches),
            guidesStore = WatchOrderGuidesStore(emptyList())
        )
        val wideOrder = wideRepo.loadFranchiseWatchOrder("anilist_1").getOrThrow()
        assertEquals(60, wideOrder.releaseTimeline.size)
        // Level 0 = [1], Level 1 = [2..60] (1 batch with 59 IDs)
        assertEquals(2, wideBatches.size)
        assertEquals(listOf(1), wideBatches[0])
        assertEquals(59, wideBatches[1].size)
    }

    @Test
    fun bfsWalk_ignoresNonAnimeAndBlockedNodesAndGroupsCorrectly() = runBlocking {
        val mangaSource = mediaNode(900, "Manga Source", type = "MANGA")
        val characterRef = mediaNode(901, "Char Spinoff", type = "ANIME")
        val ecchiBlocked = mediaNode(902, "Blocked Ecchi OVA", genres = listOf("Comedy", "Ecchi"))
        val adultBlocked = mediaNode(903, "Blocked Adult OVA", isAdult = true)

        val s1 = mediaNode(100, "Series S1", year = 2015, month = 4)
        val ovaMid = mediaNode(101, "OVA Side Story", format = "OVA", episodes = 1, year = 2016, month = 2)
        val recapMovie = mediaNode(102, "Recap Film", format = "MOVIE", episodes = 1, year = 2016, month = 8)
        val s2 = mediaNode(103, "Series S2", year = 2017, month = 1)
        val alt2003 = mediaNode(104, "Series (Original 2003)", year = 2003, month = 10)
        val altSequel = mediaNode(105, "Original 2003 Movie", format = "MOVIE", year = 2005, month = 7)

        val fullMap = mapOf(
            100 to s1.copy(
                relations = AniListMediaConnectionDto(
                    edges = listOf(
                        AniListRelationEdgeDto("SOURCE", mangaSource),
                        AniListRelationEdgeDto("CHARACTER", characterRef),
                        AniListRelationEdgeDto("SIDE_STORY", ecchiBlocked),
                        AniListRelationEdgeDto("SPIN_OFF", adultBlocked),
                        AniListRelationEdgeDto("SIDE_STORY", ovaMid),
                        AniListRelationEdgeDto("SUMMARY", recapMovie),
                        AniListRelationEdgeDto("SEQUEL", s2),
                        AniListRelationEdgeDto("ALTERNATIVE", alt2003)
                    )
                )
            ),
            101 to ovaMid.copy(
                relations = AniListMediaConnectionDto(
                    edges = listOf(AniListRelationEdgeDto("PARENT", s1))
                )
            ),
            102 to recapMovie.copy(
                relations = AniListMediaConnectionDto(
                    edges = listOf(AniListRelationEdgeDto("PARENT", s1))
                )
            ),
            103 to s2.copy(
                relations = AniListMediaConnectionDto(
                    edges = listOf(AniListRelationEdgeDto("PREQUEL", s1))
                )
            ),
            104 to alt2003.copy(
                relations = AniListMediaConnectionDto(
                    edges = listOf(
                        AniListRelationEdgeDto("ALTERNATIVE", s1),
                        AniListRelationEdgeDto("SEQUEL", altSequel)
                    )
                )
            ),
            105 to altSequel,
            900 to mangaSource,
            901 to characterRef,
            902 to ecchiBlocked,
            903 to adultBlocked
        )

        val repo = WatchOrderRepository(
            remoteDataSource = fakeDataSourceFromMap(fullMap),
            guidesStore = WatchOrderGuidesStore(emptyList())
        )

        // Start from S2 (103) to ensure PREQUEL traversal back to S1 also pulls the full franchise
        val order = repo.loadFranchiseWatchOrder("anilist_103").getOrThrow()
        assertFalse(order.isFromGuide)
        assertFalse(order.hasNoSequelsOrPrequels)

        // Chronological order: S1 (2015) -> OVA (2016-02) -> Recap (2016-08) -> S2 (2017-01)
        assertEquals(listOf(100, 101, 102, 103), order.releaseTimeline.map { it.anilistId })
        assertEquals(
            listOf(WatchOrderKind.MAIN, WatchOrderKind.SIDE_STORY, WatchOrderKind.RECAP_SKIP, WatchOrderKind.MAIN),
            order.releaseTimeline.map { it.kind }
        )

        // Manga/Character/Ecchi/Adult/Alt-sequel are completely excluded from timeline
        val timelineIds = order.releaseTimeline.map { it.anilistId }.toSet()
        assertFalse(900 in timelineIds)
        assertFalse(901 in timelineIds)
        assertFalse(902 in timelineIds)
        assertFalse(903 in timelineIds)
        assertFalse(105 in timelineIds)

        // Alternative section has Alt 2003
        assertEquals(listOf(104), order.alternatives.map { it.anilistId })
    }

    @Test
    fun handMadeGuide_loadsJjkStarterWithReleaseAndStoryModesAndOverridesAutomatic() = runBlocking {
        val guidesStore = WatchOrderGuidesStore.createDefault()
        assertNotNull(guidesStore.findGuideFor(113415))
        assertNotNull(guidesStore.findGuideFor(131573))
        assertNotNull(guidesStore.findGuideFor(145064))

        val jjkNodes = mapOf(
            113415 to mediaNode(113415, "Jujutsu Kaisen", episodes = 24, year = 2020),
            131573 to mediaNode(131573, "Jujutsu Kaisen 0", format = "MOVIE", episodes = 1, year = 2021),
            145064 to mediaNode(145064, "Jujutsu Kaisen Season 2", episodes = 23, year = 2023)
        )

        val repo = WatchOrderRepository(
            remoteDataSource = fakeDataSourceFromMap(jjkNodes),
            guidesStore = guidesStore
        )

        val order = repo.loadFranchiseWatchOrder("jujutsu_kaisen").getOrThrow()
        assertTrue(order.isFromGuide)
        assertTrue(order.hasDualOrder)

        assertEquals(listOf(113415, 131573, 145064), order.releaseTimeline.map { it.anilistId })
        assertNotNull(order.releaseTimeline[1].note)

        assertEquals(listOf(131573, 113415, 145064), order.storyTimeline.map { it.anilistId })
        assertTrue(order.storyTimeline[0].note!!.contains("Chronological"))
    }

    @Test
    fun handMadeGuide_addsSeasonsReleasedAfterItWasWritten() = runBlocking {
        val newSeason = mediaNode(999001, "Jujutsu Kaisen: New Season", year = 2026)
        val oldRecap = mediaNode(999002, "Old special", year = 2021, month = 6)
        val manga = mediaNode(999003, "Jujutsu Kaisen manga", type = "MANGA", year = 2027)
        val nodes = mapOf(
            113415 to mediaNode(113415, "Jujutsu Kaisen", year = 2020, edges = listOf("SEQUEL" to oldRecap)),
            131573 to mediaNode(131573, "Jujutsu Kaisen 0", format = "MOVIE", year = 2021),
            145064 to mediaNode(
                145064, "Jujutsu Kaisen Season 2", year = 2023,
                edges = listOf("SEQUEL" to newSeason, "SEQUEL" to manga)
            )
        )
        val order = WatchOrderRepository(fakeDataSourceFromMap(nodes), guidesStore = WatchOrderGuidesStore.createDefault())
            .loadFranchiseWatchOrder("jujutsu_kaisen").getOrThrow()

        assertEquals(listOf(113415, 131573, 145064, 999001), order.releaseTimeline.map { it.anilistId })
        assertEquals(999001, order.storyTimeline.last().anilistId)
    }

    @Test
    fun handMadeGuide_addsNewMoviesAsSideStoriesAndKeepsTheKindOfASequel() = runBlocking {
        val guides = WatchOrderGuidesStore.fromJson(
            """{"guides":[{"id":"x","title":"X","release":[
                {"anilistId":1,"group":"main"},{"anilistId":2,"group":"side"}],"story":[]}]}"""
        )
        val newMovie = mediaNode(10, "New movie", format = "MOVIE", year = 2030)
        val newClip = mediaNode(11, "New short clip", format = "SPECIAL", year = 2030)
        val nextSide = mediaNode(12, "Side story 2", year = 2031)
        val order = WatchOrderRepository(
            fakeDataSourceFromMap(
                mapOf(
                    1 to mediaNode(1, "Main", year = 2020, edges = listOf("SIDE_STORY" to newMovie, "SIDE_STORY" to newClip)),
                    2 to mediaNode(2, "Side story", year = 2021, edges = listOf("SEQUEL" to nextSide))
                )
            ),
            guidesStore = guides
        ).loadFranchiseWatchOrder("anilist_1").getOrThrow()

        assertEquals(listOf(1, 2, 10, 12), order.releaseTimeline.map { it.anilistId })
        assertEquals(WatchOrderKind.SIDE_STORY, order.releaseTimeline[2].kind)
        assertEquals(WatchOrderKind.SIDE_STORY, order.releaseTimeline[3].kind)
        // No story order was written, so new entries must not make a "Story order" tab of their own
        assertTrue(order.storyTimeline.isEmpty())
    }

    @Test
    fun handMadeGuide_countsTheTitlesThatTheContentFilterLeavesOut() = runBlocking {
        val guides = WatchOrderGuidesStore.createDefault()
        val monogatari = guides.findGuideFor(5081)!!
        val nodes = monogatari.allAniListIds.associateWith { id ->
            mediaNode(id, "Title $id", year = 2012, genres = if (id == 11597) listOf("Ecchi") else listOf("Drama"))
        }
        val order = WatchOrderRepository(fakeDataSourceFromMap(nodes), guidesStore = guides)
            .loadFranchiseWatchOrder("anilist_5081").getOrThrow()

        assertEquals(1, order.hiddenCount)
        assertTrue(order.releaseTimeline.none { it.anilistId == 11597 })
    }

    @Test
    fun everyBundledGuideIsComplete() {
        val store = WatchOrderGuidesStore.createDefault()
        val firstIds = mapOf(
            "jujutsu_kaisen" to 113415, "fate" to 10087, "monogatari" to 5081, "naruto" to 20, "dragon_ball" to 813,
            "one_piece" to 21, "attack_on_titan" to 16498, "demon_slayer" to 101922, "evangelion" to 30,
            "steins_gate" to 9253, "code_geass" to 1575, "my_hero_academia" to 21459, "fullmetal_alchemist" to 5114,
            "haruhi" to 4382, "madoka" to 9756, "psycho_pass" to 13601
        )
        assertEquals(firstIds.size, store.guideCount())
        val seen = HashSet<Int>()
        firstIds.forEach { (guideId, animeId) ->
            val guide = store.findGuideFor(animeId)
            assertEquals(guideId, guide?.id)
            val release = guide!!.release.associate { it.anilistId to it.kind }
            assertEquals("$guideId lists a title twice", guide.release.size, release.size)
            assertTrue("$guideId shares a title with another guide", release.keys.none { !seen.add(it) })
            assertTrue("$guideId has no main part", WatchOrderKind.MAIN in release.values)
            if (guide.story.isNotEmpty()) {
                // Both tabs show the same titles, so a show never disappears when the tab changes
                assertEquals(guideId, release, guide.story.associate { it.anilistId to it.kind })
                assertEquals(guideId, guide.release.size, guide.story.size)
            }
            (guide.release + guide.story).mapNotNull { it.note }.forEach { note ->
                assertTrue("$guideId: note is too long: $note", note.length <= 110)
            }
        }
        // Fate/Zero came out first, but it gives away Fate/stay night
        val fate = store.findGuideFor(10087)!!
        assertTrue(fate.storyIsBestOrder)
        assertEquals(19603, fate.story.first().anilistId)
    }

    @Test
    fun watchOrderViewModel_mergesRoomStatus_handlesContinue_andAddsMissingAsPlanToWatchEp0() {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
            runTest(dispatcher) {
                val dao = InMemoryTestWatchlistDao()
                var mutations = 0
                val watchlistedTargets = mutableListOf<Int>()
                val watchlistRepo = WatchlistRepository(
                    dao = dao,
                    onLocalMutation = { mutations++ },
                    onEntryWatchlisted = { watchlistedTargets += it.anilistId }
                )

                val jjkNodes = mapOf(
                    113415 to mediaNode(113415, "Jujutsu Kaisen", episodes = 24, year = 2020),
                    131573 to mediaNode(131573, "Jujutsu Kaisen 0", format = "MOVIE", episodes = 1, year = 2021),
                    145064 to mediaNode(145064, "Jujutsu Kaisen Season 2", episodes = 23, year = 2023)
                )
                val animeRepo = AniListRepository(
                    sampleRepository = SampleAnimeRepository(ContentFilter()),
                    remoteDataSource = fakeDataSourceFromMap(jjkNodes),
                    contentFilter = ContentFilter()
                )
                val watchOrderRepo = WatchOrderRepository(
                    remoteDataSource = fakeDataSourceFromMap(jjkNodes),
                    guidesStore = WatchOrderGuidesStore.createDefault(),
                    animeRepository = animeRepo
                )

                // User already completed Season 1 (113415) at Ep 24
                watchlistRepo.saveWatchlistItem(
                    target = WatchlistTarget(
                        anilistId = 113415,
                        title = "Jujutsu Kaisen",
                        coverImageUrl = null,
                        accentColor = 0xFFE45D25L,
                        totalEpisodes = 24
                    ),
                    status = WatchStatus.COMPLETED,
                    rating = 9,
                    episodeProgress = 24,
                    skipFillerEnabled = true
                )
                mutations = 0
                watchlistedTargets.clear()

                val vm = WatchOrderViewModel(
                    animeId = "jujutsu_kaisen",
                    repository = animeRepo,
                    watchlistRepository = watchlistRepo,
                    watchOrderRepository = watchOrderRepo
                )
                val collectJob = launch { vm.uiState.collect {} }
                advanceUntilIdle()

                val initial = vm.uiState.value
                assertFalse(initial.isLoading)
                assertTrue(initial.hasDualOrder)
                assertEquals(WatchOrderMode.RELEASE, initial.selectedOrderMode)
                assertEquals(1, initial.completedMainCount)
                assertEquals(3, initial.totalMainCount)
                assertEquals(2, initial.missingMainCount)

                // Step 1 (JJK S1) completed, Step 2 (JJK 0) is current and not in the list
                assertTrue(initial.visibleSteps[0].isCompleted)
                assertTrue(initial.visibleSteps[0].subtitle.contains("Completed"))
                assertTrue(initial.visibleSteps[1].isCurrent)
                assertFalse(initial.visibleSteps[1].subtitle.contains("Ep "))
                assertEquals("anilist_131573", initial.continueTargetAnimeId)
                assertEquals("Continue: Jujutsu Kaisen 0", initial.nextContinueLabel)

                // Toggle to Story Order -> moves JJK 0 to position 1
                vm.setOrderMode(WatchOrderMode.STORY)
                advanceUntilIdle()
                assertEquals("anilist_131573", vm.uiState.value.visibleSteps[0].canonicalAnimeId)
                vm.setOrderMode(WatchOrderMode.RELEASE)
                advanceUntilIdle()

                // Confirm "Add all to Plan to Watch"
                vm.requestAddAllMainToPlanToWatch()
                advanceUntilIdle()
                assertTrue(vm.uiState.value.showAddAllConfirmDialog)

                vm.confirmAddAllMainToPlanToWatch()
                advanceUntilIdle()

                val afterAdd = vm.uiState.value
                assertEquals(0, afterAdd.missingMainCount)
                assertFalse(afterAdd.showAddAllConfirmDialog)

                val allEntries = watchlistRepo.entries.first().associateBy { it.anilistId }
                assertEquals(3, allEntries.size)
                // Existing completed entry remains Completed at Ep 24
                assertEquals(WatchStatus.COMPLETED, allEntries[113415]!!.watchStatus)
                assertEquals(24, allEntries[113415]!!.currentEpisode)
                // Newly added main entries are Plan to Watch at Ep 0
                assertEquals(WatchStatus.PLAN_TO_WATCH, allEntries[131573]!!.watchStatus)
                assertEquals(0, allEntries[131573]!!.currentEpisode)
                assertEquals(WatchStatus.PLAN_TO_WATCH, allEntries[145064]!!.watchStatus)
                assertEquals(0, allEntries[145064]!!.currentEpisode)
                assertTrue(watchlistedTargets.containsAll(listOf(131573, 145064)))
                assertTrue(mutations >= 2)

                collectJob.cancel()
                advanceTimeBy(6_000)
                advanceUntilIdle()
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun standaloneAnimeAndErrorRetryWorkProperly() {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
            runTest(dispatcher) {
                var shouldFail = true
                val remote = object : AniListDataSource {
                    override suspend fun searchOrTrending(
                        query: String,
                        filter: AniListSearchFilter
                    ): List<AniListMediaDto> = emptyList()

                    override suspend fun fetchAnimeDetail(anilistId: Int): AniListMediaDto? = null

                    override suspend fun fetchAnimeRelationsBatch(ids: List<Int>): List<AniListMediaDto> {
                        if (shouldFail) throw IOException("No connection")
                        return listOf(mediaNode(154587, "Frieren: Beyond Journey's End", episodes = 28))
                    }
                }

                val animeRepo = AniListRepository(
                    sampleRepository = SampleAnimeRepository(ContentFilter()),
                    remoteDataSource = remote
                )
                val watchOrderRepo = WatchOrderRepository(
                    remoteDataSource = remote,
                    guidesStore = WatchOrderGuidesStore(emptyList()),
                    animeRepository = animeRepo
                )
                val vm = WatchOrderViewModel(
                    animeId = "anilist_154587",
                    repository = animeRepo,
                    watchlistRepository = WatchlistRepository(InMemoryTestWatchlistDao()),
                    watchOrderRepository = watchOrderRepo
                )
                val job = launch { vm.uiState.collect {} }
                advanceUntilIdle()

                assertEquals("No internet. Tap to retry", vm.uiState.value.errorMessage)
                assertFalse(vm.uiState.value.isStandalone)

                shouldFail = false
                vm.retry()
                advanceUntilIdle()

                assertNull(vm.uiState.value.errorMessage)
                assertTrue(vm.uiState.value.isStandalone)

                job.cancel()
                advanceTimeBy(6_000)
                advanceUntilIdle()
            }
        } finally {
            Dispatchers.resetMain()
        }
    }
}
