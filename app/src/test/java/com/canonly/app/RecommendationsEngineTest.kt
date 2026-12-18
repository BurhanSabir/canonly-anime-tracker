package com.canonly.app

import com.canonly.app.data.AniListRepository
import com.canonly.app.data.ContentFilter
import com.canonly.app.data.SampleAnimeRepository
import com.canonly.app.data.anilist.AniListCoverImageDto
import com.canonly.app.data.anilist.AniListDataSource
import com.canonly.app.data.anilist.AniListMediaConnectionDto
import com.canonly.app.data.anilist.AniListMediaDto
import com.canonly.app.data.anilist.AniListRecommendationConnectionDto
import com.canonly.app.data.anilist.AniListRecommendationNodeDto
import com.canonly.app.data.anilist.AniListRelationEdgeDto
import com.canonly.app.data.anilist.AniListSearchFilter
import com.canonly.app.data.anilist.AniListTitleDto
import com.canonly.app.data.anilist.CachedForYouPick
import com.canonly.app.data.anilist.InMemorySuggestionsPreferencesStore
import com.canonly.app.data.anilist.RecommendationEngine
import com.canonly.app.data.anilist.RecommendationsRepository
import com.canonly.app.data.anilist.SuggestionsPreferences
import com.canonly.app.data.watchlist.ListEntryEntity
import com.canonly.app.data.watchlist.WatchlistRepository
import com.canonly.app.data.watchlist.WatchlistTarget
import com.canonly.app.model.WatchStatus
import com.canonly.app.ui.viewmodel.AnimeDetailViewModel
import com.canonly.app.ui.viewmodel.ForYouViewModel
import com.canonly.app.ui.viewmodel.HomeViewModel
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
class RecommendationsEngineTest {

    private fun entry(
        id: Int,
        title: String,
        status: WatchStatus,
        rating: Int? = null,
        updatedAt: Long = 1_000L,
        completedAt: Long? = null,
        isDeleted: Boolean = false
    ) = ListEntryEntity(
        anilistId = id,
        title = title,
        coverImageUrl = null,
        accentColor = 0xFFE63946L,
        totalEpisodes = 12,
        status = status.name,
        currentEpisode = if (status == WatchStatus.COMPLETED) 12 else 3,
        rating = rating,
        startedAt = 500L,
        completedAt = completedAt,
        updatedAt = updatedAt,
        isDeleted = isDeleted,
        needsSync = true
    )

    private fun candidateDto(
        id: Int,
        title: String,
        genres: List<String> = listOf("Action"),
        isAdult: Boolean = false,
        type: String = "ANIME",
        averageScore: Int = 85,
        popularity: Int = 100_000,
        relationTypes: List<String> = emptyList(),
        relatedNodes: List<Pair<String, Int>> = emptyList()
    ): AniListMediaDto {
        val edges = relationTypes.map { relType ->
            AniListRelationEdgeDto(
                relationType = relType,
                node = AniListMediaDto(id = id + 9000, type = "ANIME")
            )
        } + relatedNodes.map { (relType, targetId) ->
            AniListRelationEdgeDto(
                relationType = relType,
                node = AniListMediaDto(id = targetId, type = "ANIME")
            )
        }
        return AniListMediaDto(
            id = id,
            idMal = id + 1000,
            type = type,
            isAdult = isAdult,
            title = AniListTitleDto(english = title, romaji = title),
            coverImage = AniListCoverImageDto(large = "https://img.example/$id.jpg", color = "#E63946"),
            format = "TV",
            status = "FINISHED",
            episodes = 24,
            seasonYear = 2022,
            genres = genres,
            averageScore = averageScore,
            popularity = popularity,
            relations = if (edges.isEmpty()) null else AniListMediaConnectionDto(edges = edges)
        )
    }

    private fun seedMediaDto(
        id: Int,
        title: String,
        genres: List<String> = listOf("Action"),
        recs: List<Pair<AniListMediaDto, Int>>,
        relationIds: List<Int> = emptyList()
    ): AniListMediaDto {
        return AniListMediaDto(
            id = id,
            idMal = id + 1000,
            type = "ANIME",
            isAdult = false,
            title = AniListTitleDto(english = title, romaji = title),
            coverImage = AniListCoverImageDto(large = "https://img.example/$id.jpg", color = "#50A188"),
            format = "TV",
            status = "FINISHED",
            episodes = 24,
            genres = genres,
            relations = if (relationIds.isEmpty()) null else AniListMediaConnectionDto(
                edges = relationIds.map { relId ->
                    AniListRelationEdgeDto(
                        relationType = "SEQUEL",
                        node = AniListMediaDto(id = relId, type = "ANIME")
                    )
                }
            ),
            recommendations = AniListRecommendationConnectionDto(
                nodes = recs.map { (dto, rating) ->
                    AniListRecommendationNodeDto(rating = rating, mediaRecommendation = dto)
                }
            )
        )
    }

    @Test
    fun selectTopSeeds_usesRatingOrDefault6AndDroppedMinus4AndCapsAt10() {
        val entries = (1..12).map { idx ->
            entry(
                id = idx,
                title = "Show $idx",
                status = if (idx % 2 == 0) WatchStatus.COMPLETED else WatchStatus.WATCHING,
                rating = if (idx == 1) 10 else if (idx == 2) null else 7,
                updatedAt = idx.toLong() * 100L
            )
        } + listOf(
            entry(id = 99, title = "Plan Show", status = WatchStatus.PLAN_TO_WATCH, rating = 9),
            entry(id = 100, title = "Dropped Show", status = WatchStatus.DROPPED, rating = 2),
            entry(id = 101, title = "Deleted Show", status = WatchStatus.COMPLETED, rating = 10, isDeleted = true)
        )

        val seeds = RecommendationEngine.selectTopSeeds(entries)
        assertEquals(10, seeds.size)
        assertEquals(1, seeds.first().anilistId)
        assertEquals(10, seeds.first().weight)
        // Entry 2 has unrated completed -> weight 6 (lower than 7s and 10, higher than Dropped -4)
        assertFalse(seeds.any { it.anilistId == 99 }) // Plan to watch excluded from seeds
        assertFalse(seeds.any { it.anilistId == 101 }) // Deleted excluded
        // Dropped entry gets -4 when within top 10
        val smallList = listOf(
            entry(id = 1, title = "Liked", status = WatchStatus.COMPLETED, rating = 9),
            entry(id = 2, title = "Unrated", status = WatchStatus.WATCHING, rating = null),
            entry(id = 3, title = "Dropped", status = WatchStatus.DROPPED, rating = 8)
        )
        val smallSeeds = RecommendationEngine.selectTopSeeds(smallList)
        assertEquals(listOf(9, 6, -4), smallSeeds.map { it.weight })
    }

    @Test
    fun scoreForYouCandidates_appliesWeightsNegativeSignalGenreBonusAndExclusions() {
        val entries = listOf(
            entry(id = 1, title = "Hunter x Hunter", status = WatchStatus.COMPLETED, rating = 9),
            entry(id = 2, title = "Jujutsu Kaisen", status = WatchStatus.WATCHING, rating = null), // weight 6
            entry(id = 3, title = "Bad Show", status = WatchStatus.DROPPED, rating = 1), // weight -4
            entry(id = 50, title = "Already Planned", status = WatchStatus.PLAN_TO_WATCH)
        )
        val seeds = RecommendationEngine.selectTopSeeds(entries)

        val topCandidate = candidateDto(id = 10, title = "Vinland Saga", genres = listOf("Action", "Drama"))
        val droppedPenalized = candidateDto(id = 11, title = "Mixed Pick", genres = listOf("Action"))
        val netNegative = candidateDto(id = 12, title = "Bad Pick", genres = listOf("Comedy"))
        val inListCandidate = candidateDto(id = 50, title = "Already Planned")
        val sequelCandidate = candidateDto(id = 13, title = "Season 2 Pick", relationTypes = listOf("PREQUEL"))
        val ecchiCandidate = candidateDto(id = 14, title = "Ecchi Pick", genres = listOf("Action", "Ecchi"))
        val adultCandidate = candidateDto(id = 15, title = "Adult Pick", isAdult = true)
        val notInterestedCandidate = candidateDto(id = 16, title = "Hidden Pick")

        val seedResponses = listOf(
            seedMediaDto(
                id = 1,
                title = "Hunter x Hunter",
                genres = listOf("Action", "Adventure"),
                recs = listOf(
                    topCandidate to 20, // 9 * 20 = 180
                    droppedPenalized to 10, // 9 * 10 = 90
                    netNegative to 2, // 9 * 2 = 18
                    inListCandidate to 50,
                    sequelCandidate to 40,
                    ecchiCandidate to 40,
                    adultCandidate to 40,
                    notInterestedCandidate to 40
                )
            ),
            seedMediaDto(
                id = 2,
                title = "Jujutsu Kaisen",
                genres = listOf("Action", "Supernatural"),
                recs = listOf(
                    topCandidate to 15 // + 6 * 15 = 90 -> 270 + Action genre bonus (2 seeds * 2.0 = 4.0) = 274.0
                )
            ),
            seedMediaDto(
                id = 3,
                title = "Bad Show",
                genres = listOf("Action"),
                recs = listOf(
                    droppedPenalized to 10, // -4 * 10 = -40 -> net 50 + 4.0 = 54.0
                    netNegative to 10 // -4 * 10 = -40 -> net -22 -> dropped!
                )
            )
        )

        val scored = RecommendationEngine.scoreForYouCandidates(
            seeds = seeds,
            seedMediaResponses = seedResponses,
            watchlistEntries = entries,
            notInterestedIds = setOf(16),
            contentFilter = ContentFilter()
        )

        assertEquals(listOf(10, 11), scored.map { it.dto.id })
        assertEquals(274.0, scored[0].score, 0.001)
        assertEquals("Hunter x Hunter", scored[0].reasonSeedTitle) // 180 > 90
        assertEquals(54.0, scored[1].score, 0.001)
    }

    @Test
    fun filterFansAlsoLiked_excludesInListBlockedAndSameFranchise() {
        val inListRec = candidateDto(id = 201, title = "Already Watching")
        val sameFranchiseRec = candidateDto(id = 202, title = "Direct Sequel")
        val blockedRec = candidateDto(id = 203, title = "Ecchi Show", genres = listOf("Ecchi"))
        val mangaRec = candidateDto(id = 204, title = "Manga Entry", type = "MANGA")
        val validRec = candidateDto(id = 205, title = "Mob Psycho 100")

        val sourceMedia = seedMediaDto(
            id = 100,
            title = "Root Anime",
            relationIds = listOf(202),
            recs = listOf(
                inListRec to 30,
                sameFranchiseRec to 25,
                blockedRec to 20,
                mangaRec to 15,
                validRec to 12
            )
        )

        val result = RecommendationEngine.filterFansAlsoLiked(
            sourceMedia = sourceMedia,
            watchlistIds = setOf(201),
            contentFilter = ContentFilter()
        )

        assertEquals(listOf(205), result.map { it.anilistId })
        assertEquals("Mob Psycho 100", result.first().anime.title)
    }

    @Test
    fun becauseFinished_selectsMostRecentCompletedAndAppliesAllExclusions() {
        val entries = listOf(
            entry(id = 10, title = "Older Finished", status = WatchStatus.COMPLETED, completedAt = 100L, updatedAt = 900L),
            entry(id = 20, title = "Latest Finished", status = WatchStatus.COMPLETED, completedAt = 500L, updatedAt = 600L),
            entry(id = 30, title = "Currently Watching", status = WatchStatus.WATCHING, updatedAt = 1_000L)
        )
        val mostRecent = RecommendationEngine.mostRecentCompletedEntry(entries)
        assertEquals(20, mostRecent?.anilistId)

        val sequelRec = candidateDto(id = 301, title = "Sequel Of Another", relationTypes = listOf("PREQUEL"))
        val validRec = candidateDto(id = 302, title = "Monster")
        val sourceMedia = seedMediaDto(
            id = 20,
            title = "Latest Finished",
            relationIds = listOf(303),
            recs = listOf(
                sequelRec to 30,
                candidateDto(id = 303, title = "Franchise Spin-off") to 25,
                validRec to 20
            )
        )

        val filtered = RecommendationEngine.filterBecauseFinishedRecommendations(
            sourceMedia = sourceMedia,
            watchlistIds = setOf(10, 20, 30),
            notInterestedIds = setOf(999),
            contentFilter = ContentFilter()
        )
        assertEquals(listOf(302), filtered.map { it.anilistId })
        assertEquals("Because you finished Latest Finished", filtered.first().reasonText)
    }

    @Test
    fun repository_batchesQueriesStoresCompactPicksRefreshesOn24hOr3MutationsAndRespectsNotInterested() = runBlocking {
        var nowMillis = 10_000L
        var batchCalls = 0
        var hydrateCalls = 0
        val pickDto = candidateDto(id = 501, title = "Chainsaw Man", genres = listOf("Action"))
        val secondPickDto = candidateDto(id = 502, title = "Dandadan", genres = listOf("Action"))
        val seedMap = mapOf(
            1 to seedMediaDto(1, "Naruto", recs = listOf(pickDto to 25, secondPickDto to 15)),
            2 to seedMediaDto(2, "Bleach", recs = listOf(pickDto to 10)),
            3 to seedMediaDto(3, "One Piece", recs = listOf(secondPickDto to 20))
        )
        val allMediaMap = seedMap + mapOf(501 to pickDto, 502 to secondPickDto)

        val fakeRemote = object : AniListDataSource {
            override suspend fun searchOrTrending(query: String, filter: AniListSearchFilter) = emptyList<AniListMediaDto>()
            override suspend fun fetchAnimeDetail(anilistId: Int) = allMediaMap[anilistId]
            override suspend fun fetchSeedRecommendationsBatch(seedIds: List<Int>): List<AniListMediaDto> {
                batchCalls++
                return seedIds.mapNotNull { seedMap[it] }
            }

            override suspend fun fetchMediaByIdsBatch(ids: List<Int>): List<AniListMediaDto> {
                hydrateCalls++
                return ids.mapNotNull { allMediaMap[it] }
            }
        }

        val sampleRepo = SampleAnimeRepository(ContentFilter())
        val store = InMemorySuggestionsPreferencesStore()
        val repo = RecommendationsRepository(
            remoteDataSource = fakeRemote,
            animeRepository = sampleRepo,
            suggestionsStore = store,
            contentFilter = ContentFilter(),
            clock = { nowMillis }
        )

        val entries = listOf(
            entry(1, "Naruto", WatchStatus.COMPLETED, rating = 9),
            entry(2, "Bleach", WatchStatus.WATCHING, rating = 8),
            entry(3, "One Piece", WatchStatus.COMPLETED, rating = 10)
        )

        repo.ensureForYouFresh(entries)
        assertEquals(1, batchCalls)
        // 502 scores 9*15 + 10*20 = 335 (+genre); 501 scores 9*25 + 8*10 = 305 (+genre)
        assertEquals(listOf(502, 501), store.getSnapshot().cachedPicks.map { it.anilistId })

        val itemsFlow = repo.observeForYouItems(kotlinx.coroutines.flow.flowOf(entries))
        val visible = itemsFlow.first()
        assertEquals(listOf(502, 501), visible.map { it.anilistId })
        assertTrue(visible.first().reasonText?.startsWith("Because you liked ") == true)

        // Calling within 24 hours and <3 mutations does NOT re-fetch batch
        nowMillis += 60_000L
        repo.ensureForYouFresh(entries)
        assertEquals(1, batchCalls)

        // Marking "Not interested" removes 501 immediately
        repo.markNotInterested(501)
        assertEquals(listOf(502), itemsFlow.first().map { it.anilistId })

        // Cold-start simulation with fresh in-memory cache but persisted picks hydrates IDs without recomputing batch
        val coldRepo = RecommendationsRepository(
            remoteDataSource = fakeRemote,
            animeRepository = sampleRepo,
            suggestionsStore = InMemorySuggestionsPreferencesStore(
                SuggestionsPreferences(
                    cachedPicks = listOf(CachedForYouPick(502, 3)),
                    lastRefreshedAtMillis = nowMillis,
                    mutationCountSinceRefresh = 0
                )
            ),
            contentFilter = ContentFilter(),
            clock = { nowMillis }
        )
        coldRepo.ensureForYouFresh(entries)
        assertEquals(1, batchCalls)
        assertEquals(1, hydrateCalls)

        // 3 mutations trigger an automatic refresh
        repeat(3) {
            repo.recordWatchlistSignalMutation(entries)
        }
        assertEquals(2, batchCalls)

        // Advancing > 24 hours also forces refresh
        nowMillis += RecommendationEngine.REFRESH_INTERVAL_MS + 1_000L
        repo.ensureForYouFresh(entries)
        assertEquals(3, batchCalls)
    }

    @Test
    fun newUserDiscoveryMode_andQuickRatingPromptFlowWorkEndToEnd() {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
            runTest(dispatcher) {
                val sampleRepo = SampleAnimeRepository(ContentFilter())
                val dao = InMemoryTestWatchlistDao()
                var time = 1_000L
                val watchlistRepo = WatchlistRepository(
                    dao = dao,
                    clock = {
                        time += 100L
                        time
                    }
                )
                val popSafe = candidateDto(id = 701, title = "Seasonal Hit")
                val popAdult = candidateDto(id = 702, title = "Adult Show", isAdult = true)
                val favSafe = candidateDto(id = 801, title = "All-Time Classic")
                val detailDto = seedMediaDto(
                    id = 900,
                    title = "Death Note",
                    recs = listOf(candidateDto(id = 901, title = "Code Geass") to 45)
                )

                val fakeRemote = object : AniListDataSource {
                    override suspend fun searchOrTrending(query: String, filter: AniListSearchFilter) = emptyList<AniListMediaDto>()
                    override suspend fun fetchAnimeDetail(anilistId: Int) = if (anilistId == 900) detailDto else null
                    override suspend fun fetchPopularThisSeason(season: String, seasonYear: Int, perPage: Int) = listOf(popSafe, popAdult)
                    override suspend fun fetchAllTimeFavourites(perPage: Int) = listOf(favSafe)
                }
                val aniListRepo = AniListRepository(sampleRepo, fakeRemote, ContentFilter())
                val suggestionsStore = InMemorySuggestionsPreferencesStore()
                val recRepo = RecommendationsRepository(
                    remoteDataSource = fakeRemote,
                    animeRepository = aniListRepo,
                    suggestionsStore = suggestionsStore,
                    contentFilter = ContentFilter()
                )

                val homeVm = HomeViewModel(
                    repository = aniListRepo,
                    watchlistRepository = watchlistRepo,
                    contentFilter = ContentFilter(),
                    recommendationsRepository = recRepo
                )
                val forYouVm = ForYouViewModel(
                    repository = aniListRepo,
                    watchlistRepository = watchlistRepo,
                    recommendationsRepository = recRepo
                )
                val detailVm = AnimeDetailViewModel(
                    animeId = "anilist_900",
                    repository = aniListRepo,
                    watchlistRepository = watchlistRepo,
                    contentFilter = ContentFilter(),
                    recommendationsRepository = recRepo
                )

                val homeJob = launch { homeVm.uiState.collect {} }
                val forYouJob = launch { forYouVm.uiState.collect {} }
                val detailJob = launch { detailVm.uiState.collect {} }
                advanceUntilIdle()

                // With < 3 Completed/Watching entries, both Home and ForYou are in new-user discovery mode
                assertTrue(homeVm.uiState.value.isNewUserForSuggestions)
                assertTrue(forYouVm.uiState.value.isNewUser)
                assertEquals(listOf(701), homeVm.uiState.value.popularThisSeason.map { it.anilistId })
                assertEquals(listOf(801), homeVm.uiState.value.allTimeFavourites.map { it.anilistId })
                assertEquals(listOf(701), forYouVm.uiState.value.popularThisSeason.map { it.anilistId })

                // Add Death Note as Watching via sheet, then mark Completed via sheet WITHOUT rating -> QuickRatingBottomSheet appears
                val target = WatchlistTarget(
                    anilistId = 900,
                    title = "Death Note",
                    coverImageUrl = null,
                    accentColor = 0xFFE63946L,
                    totalEpisodes = 37
                )
                watchlistRepo.saveWatchlistItem(target, WatchStatus.WATCHING, rating = null, episodeProgress = 36, skipFillerEnabled = true)
                advanceUntilIdle()

                detailVm.openStatusSheet()
                advanceUntilIdle()
                detailVm.saveWatchlistSheet(status = WatchStatus.COMPLETED, rating = null, episodeProgress = 37)
                advanceUntilIdle()

                val prompt = detailVm.uiState.value.pendingRatingPrompt
                assertNotNull(prompt)
                assertEquals(900, prompt?.anilistId)

                detailVm.saveQuickRating(9)
                advanceUntilIdle()
                assertNull(detailVm.uiState.value.pendingRatingPrompt)
                assertEquals(9, watchlistRepo.entries.first().first { it.anilistId == 900 }.rating)

                // Marking Completed WITH an explicit rating in the sheet should NOT re-open QuickRatingBottomSheet
                val secondTarget = WatchlistTarget(
                    anilistId = 905,
                    title = "Rated In Sheet Show",
                    coverImageUrl = null,
                    accentColor = 0xFF50A188L,
                    totalEpisodes = 12
                )
                homeVm.openWatchlistSheet(
                    RecommendationEngine.mapRecommendationDtoToAnime(candidateDto(905, "Rated In Sheet Show"))
                )
                advanceUntilIdle()
                homeVm.saveWatchlistSheet(status = WatchStatus.COMPLETED, rating = 8, episodeProgress = 12)
                advanceUntilIdle()
                assertNull(homeVm.uiState.value.pendingRatingPrompt)

                // Prevent coroutine leaks
                homeJob.cancel()
                forYouJob.cancel()
                detailJob.cancel()
            }
        } finally {
            Dispatchers.resetMain()
        }
    }
}
