package com.canonly.app

import androidx.compose.ui.graphics.Color
import androidx.sqlite.db.SupportSQLiteDatabase
import com.canonly.app.data.AnimeRepository
import com.canonly.app.data.ContentFilter
import com.canonly.app.data.SampleAnimeRepository
import com.canonly.app.data.anilist.AniListSearchFilter
import com.canonly.app.data.jikan.EpisodeGuideRepository
import com.canonly.app.data.jikan.FillerOverridesStore
import com.canonly.app.data.jikan.JikanApi
import com.canonly.app.data.jikan.JikanDataSource
import com.canonly.app.data.jikan.JikanEpisodeDto
import com.canonly.app.data.jikan.JikanEpisodePage
import com.canonly.app.data.jikan.JikanEpisodesResponseDto
import com.canonly.app.data.jikan.JikanPaginationDto
import com.canonly.app.data.jikan.JikanRateLimiter
import com.canonly.app.data.jikan.JikanRemoteDataSource
import com.canonly.app.data.watchlist.AdvanceResult
import com.canonly.app.data.watchlist.CanonlyDatabase
import com.canonly.app.data.watchlist.WatchlistRepository
import com.canonly.app.data.watchlist.WatchlistTarget
import com.canonly.app.model.AiringDay
import com.canonly.app.model.Anime
import com.canonly.app.model.AppPreferences
import com.canonly.app.model.BotMessage
import com.canonly.app.model.EpisodeType
import com.canonly.app.model.WatchStatus
import com.canonly.app.ui.components.buildReportMistakeMailtoString
import com.canonly.app.ui.viewmodel.AnimeDetailViewModel
import com.canonly.app.ui.viewmodel.HomeViewModel
import com.canonly.app.ui.viewmodel.ProfileViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response
import java.io.File
import java.lang.reflect.Proxy

@OptIn(ExperimentalCoroutinesApi::class)
class JikanFillerGuideTest {

    @Test
    fun bundledFillerLists_areABackupAndLiveMarksWin() = runBlocking {
        val overrides = FillerOverridesStore.createDefault()
        val sampleRepo = SampleAnimeRepository(ContentFilter(), fillerOverridesStore = overrides)
        val catalog = sampleRepo.animeCatalog.value

        val naruto = catalog.first { it.id == "naruto" }
        assertEquals(220, naruto.episodes.size)
        assertEquals(90, naruto.skippableCount)
        assertEquals(130, naruto.canonCount)
        assertEquals(EpisodeType.RECAP, naruto.episodes.first { it.number == 26 }.type)
        assertEquals(EpisodeType.FILLER, naruto.episodes.first { it.number == 97 }.type)
        assertEquals(EpisodeType.CANON, naruto.episodes.first { it.number == 98 }.type)

        // Verify all 6 core titles have guides from assets/filler_overrides.json
        val coreShows = catalog.filter { it.isCoreCatalog }
        assertEquals(6, coreShows.size)
        assertTrue(coreShows.all { it.episodes.isNotEmpty() })

        // The live guide wins over the bundled list, also where they disagree
        val fakeJikan = FakeJikanDataSource(
            pagesByMalId = mapOf(
                20 to listOf(
                    JikanEpisodePage(
                        page = 1,
                        hasNextPage = false,
                        lastVisiblePage = 1,
                        episodes = listOf(
                            JikanEpisodeDto(malId = 26, title = "Special Report", filler = false, recap = false),
                            JikanEpisodeDto(malId = 97, title = "Kidnapped", filler = false, recap = false),
                            JikanEpisodeDto(malId = 98, title = "Warning", filler = true, recap = false)
                        )
                    )
                )
            )
        )
        val dao = InMemoryTestWatchlistDao()
        val repo = EpisodeGuideRepository(
            dao = dao,
            jikanDataSource = fakeJikan,
            overridesStore = overrides,
            ioDispatcher = Dispatchers.Unconfined
        )

        repo.ensureGuideLoaded(
            anilistId = 20,
            malId = 20,
            format = "TV",
            knownTotalEpisodes = 220,
            durationMinutes = 23
        )

        val merged = repo.getMergedGuideEpisodes(20)
        assertEquals(EpisodeType.CANON, merged.first { it.number == 26 }.type)
        assertEquals(EpisodeType.CANON, merged.first { it.number == 97 }.type)
        assertEquals(EpisodeType.FILLER, merged.first { it.number == 98 }.type)
    }

    @Test
    fun aKnownMistakeInTheLiveMarksIsCorrected() = runBlocking {
        // MyAnimeList calls episode 1 of Brotherhood filler, so Skip Filler would skip the first episode
        val live = FakeJikanDataSource(
            pagesByMalId = mapOf(
                5114 to listOf(
                    JikanEpisodePage(
                        page = 1, hasNextPage = false, lastVisiblePage = 1,
                        episodes = listOf(
                            JikanEpisodeDto(malId = 1, title = "Fullmetal Alchemist", filler = true, recap = false),
                            JikanEpisodeDto(malId = 27, title = "Interlude Party", filler = false, recap = true)
                        )
                    )
                )
            )
        )
        val repo = EpisodeGuideRepository(
            dao = InMemoryTestWatchlistDao(), jikanDataSource = live, ioDispatcher = Dispatchers.Unconfined
        )
        repo.ensureGuideLoaded(5114, malId = 5114, format = "TV", knownTotalEpisodes = 64, durationMinutes = 24)

        val merged = repo.getMergedGuideEpisodes(5114)
        assertEquals(EpisodeType.CANON, merged.first { it.number == 1 }.type)
        assertEquals(EpisodeType.RECAP, merged.first { it.number == 27 }.type)
    }

    @Test
    fun jikanRateLimiter_enforcesThreePerSecondAndSixtyPerMinute() = runBlocking {
        var nowMs = 10_000L
        val sleeps = mutableListOf<Long>()
        val limiter = JikanRateLimiter(
            clock = { nowMs },
            sleeper = { delayMs ->
                sleeps += delayMs
                nowMs += delayMs
            }
        )

        // First 3 requests in the same millisecond run immediately
        repeat(3) { limiter.enqueue {} }
        assertTrue(sleeps.isEmpty())

        // 4th request must wait 1,000 ms for the 1-second window
        limiter.enqueue {}
        assertEquals(listOf(1_000L), sleeps)

        // Issue requests spaced at 400ms intervals up to 60 total within 60s window
        sleeps.clear()
        repeat(56) {
            nowMs += 400L
            limiter.enqueue {}
        }
        // 61st request while all 60 happened within < 60_000ms must wait until 10_000 + 60_000
        limiter.enqueue {}
        assertTrue("Expected minute-window wait past 70_000ms, got $nowMs", nowMs >= 70_000L)
    }

    @Test
    fun jikanRemoteDataSource_retriesOnHttp429WithBackoff() = runBlocking {
        var attemptCount = 0
        val recordedSleeps = mutableListOf<Long>()
        val api = object : JikanApi {
            override suspend fun getAnimeEpisodes(
                malId: Int,
                page: Int
            ): Response<JikanEpisodesResponseDto> {
                attemptCount++
                if (attemptCount <= 2) {
                    val body = """{"status":429,"type":"RateLimitException"}"""
                        .toResponseBody("application/json".toMediaType())
                    return Response.error(429, body)
                }
                return Response.success(
                    JikanEpisodesResponseDto(
                        pagination = JikanPaginationDto(lastVisiblePage = 1, hasNextPage = false),
                        data = listOf(
                            JikanEpisodeDto(malId = 1, title = "Day One", filler = false, recap = false),
                            JikanEpisodeDto(malId = 2, title = "Filler Detour", filler = true, recap = false)
                        )
                    )
                )
            }
        }
        val remote = JikanRemoteDataSource(
            api = api,
            rateLimiter = JikanRateLimiter(
                clock = { 0L },
                sleeper = { ms -> recordedSleeps += ms }
            )
        )

        val result = remote.fetchEpisodesPage(malId = 269, page = 1)
        assertEquals(3, attemptCount)
        assertEquals(2, recordedSleeps.size)
        assertTrue(recordedSleeps[1] >= recordedSleeps[0])
        assertEquals(2, result.episodes.size)
    }

    @Test
    fun episodeGuideRepository_progressiveLoadingWatchlistOnlyRoomAndSevenDayTtl() = runBlocking {
        var nowMs = 1_000_000L
        val dao = InMemoryTestWatchlistDao()
        val page2Gate = CompletableDeferred<Unit>()
        val jikan = FakeJikanDataSource(
            pagesByMalId = mapOf(
                269 to listOf(
                    JikanEpisodePage(
                        page = 1,
                        hasNextPage = true,
                        lastVisiblePage = 2,
                        episodes = (1..100).map { ep ->
                            JikanEpisodeDto(
                                malId = ep,
                                title = "Bleach Ep $ep",
                                filler = ep in 33..50,
                                recap = ep == 60
                            )
                        }
                    ),
                    JikanEpisodePage(
                        page = 2,
                        hasNextPage = false,
                        lastVisiblePage = 2,
                        episodes = (101..120).map { ep ->
                            JikanEpisodeDto(
                                malId = ep,
                                title = "Bleach Ep $ep",
                                filler = false,
                                recap = false
                            )
                        }
                    )
                )
            ),
            onBeforePage = { _, page ->
                if (page == 2) page2Gate.await()
            }
        )
        val guideRepo = EpisodeGuideRepository(
            dao = dao,
            jikanDataSource = jikan,
            overridesStore = FillerOverridesStore(emptyMap()),
            clock = { nowMs },
            ioDispatcher = Dispatchers.Default
        )

        // 1) Browse non-watchlisted anime -> page 1 emits immediately while page 2 loads in background, memory-only
        val loadJob = launch {
            guideRepo.ensureGuideLoaded(
                anilistId = 269,
                malId = 269,
                format = "TV",
                knownTotalEpisodes = 120,
                durationMinutes = 24
            )
        }
        val midPage = guideRepo.observeGuideSnapshot(269).first { it.episodes.size == 100 }
        assertTrue(midPage.isLoadingMore)
        assertFalse(midPage.isInitialLoading)
        assertTrue(dao.getEpisodeGuides(269).isEmpty())

        page2Gate.complete(Unit)
        loadJob.join()

        val finishedSnap = guideRepo.observeGuideSnapshot(269).first { !it.isLoadingMore && it.episodes.size == 120 }
        assertEquals(120, finishedSnap.episodes.size)
        assertTrue(dao.getEpisodeGuides(269).isEmpty())

        // 2) Add Bleach to watchlist -> persists to Room EpisodeGuide and serves cache within 7 days
        val callsBeforeWatchlist = jikan.callCount
        val watchlistRepo = WatchlistRepository(
            dao = dao,
            episodeGuideProvider = { aniId -> guideRepo.getMergedGuideEpisodes(aniId) },
            clock = { nowMs },
            onEntryWatchlisted = { target -> guideRepo.prefetchWatchlistedGuideAsync(target) }
        )
        watchlistRepo.saveWatchlistItem(
            target = WatchlistTarget(
                anilistId = 269,
                title = "Bleach",
                coverImageUrl = null,
                accentColor = 0xFFE63946L,
                totalEpisodes = 120,
                malId = 269,
                format = "TV"
            ),
            status = WatchStatus.WATCHING,
            rating = null,
            episodeProgress = 1,
            skipFillerEnabled = true
        )
        // Fresh memory cache promoted straight to Room in background without hitting Jikan again
        val persisted = dao.observeEpisodeGuides(269).first { it.size == 120 }
        assertEquals(120, persisted.size)
        assertEquals(callsBeforeWatchlist, jikan.callCount)

        // 3) Advance 3 days (< 7 days) -> uses Room cache cleanly with 0 network calls
        nowMs += 3L * 24L * 60L * 60L * 1_000L
        guideRepo.ensureGuideLoaded(269, malId = 269, format = "TV", knownTotalEpisodes = 120, durationMinutes = 24)
        assertEquals(callsBeforeWatchlist, jikan.callCount)

        // 4) Advance past 7 days -> triggers fresh Jikan fetch
        nowMs += 5L * 24L * 60L * 60L * 1_000L
        guideRepo.ensureGuideLoaded(269, malId = 269, format = "TV", knownTotalEpisodes = 120, durationMinutes = 24)
        assertEquals(callsBeforeWatchlist + 2, jikan.callCount)

        // 5) Removing from watchlist clears EpisodeGuide rows cleanly
        watchlistRepo.removeWatchlistItem(269)
        assertTrue(dao.getEpisodeGuides(269).isEmpty())
    }

    @Test
    fun roomMigration3To4_matchesExportedSchemaAndIsNonDestructive() {
        val executedSql = mutableListOf<String>()
        val dbProxy = Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java)
        ) { _, method, args ->
            when (method.name) {
                "execSQL" -> {
                    val sql = args?.firstOrNull() as? String
                    if (sql != null) executedSql += sql.trim().replace(Regex("\\s+"), " ")
                    Unit
                }
                "query" -> error("Unexpected query")
                else -> null
            }
        } as SupportSQLiteDatabase

        CanonlyDatabase.MIGRATION_3_4.migrate(dbProxy)

        assertEquals(2, executedSql.size)
        assertFalse(executedSql.any { it.contains("DROP ", ignoreCase = true) })
        assertFalse(executedSql.any { it.contains("ListEntry", ignoreCase = true) })
        assertFalse(executedSql.any { it.contains("WatchedEpisode", ignoreCase = true) })

        val schemaFile = listOf(
            File("schemas/com.canonly.app.data.watchlist.CanonlyDatabase/4.json"),
            File("app/schemas/com.canonly.app.data.watchlist.CanonlyDatabase/4.json")
        ).first { it.exists() }
        val schemaJson = schemaFile.readText()
        assertTrue(schemaJson.contains("\"tableName\": \"EpisodeGuide\""))
        assertTrue(schemaJson.contains("\"name\": \"index_EpisodeGuide_anilistId\""))
        assertTrue(executedSql[0].contains("CREATE TABLE IF NOT EXISTS `EpisodeGuide`"))
        assertTrue(executedSql[0].contains("PRIMARY KEY(`anilistId`, `episodeNumber`)"))
        assertEquals(
            "CREATE INDEX IF NOT EXISTS `index_EpisodeGuide_anilistId` ON `EpisodeGuide` (`anilistId`)",
            executedSql[1]
        )
    }

    @Test
    fun universalFillerPowersSkipFillerHomeStatsAndDetailUiRules() {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
            runTest(dispatcher) {
                val dao = InMemoryTestWatchlistDao()
                val bleachEps = (1..60).map { ep ->
                    JikanEpisodeDto(
                        malId = ep,
                        title = "Soul Society Ep $ep",
                        filler = ep in 33..50,
                        recap = ep == 55
                    )
                }
                val longUnmarkedEps = (1..30).map { ep ->
                    JikanEpisodeDto(
                        malId = ep,
                        title = "Long Show Ep $ep",
                        filler = false,
                        recap = false
                    )
                }
                val jikan = FakeJikanDataSource(
                    pagesByMalId = mapOf(
                        269 to listOf(JikanEpisodePage(1, false, 1, bleachEps)),
                        9999 to listOf(JikanEpisodePage(1, false, 1, longUnmarkedEps))
                    )
                )
                val guideRepo = EpisodeGuideRepository(
                    dao = dao,
                    jikanDataSource = jikan,
                    overridesStore = FillerOverridesStore(emptyMap()),
                    ioDispatcher = dispatcher
                )
                val watchlistRepo = WatchlistRepository(
                    dao = dao,
                    episodeGuideProvider = { aniId -> guideRepo.getMergedGuideEpisodes(aniId) },
                    onEntryWatchlisted = { target -> guideRepo.prefetchWatchlistedGuideAsync(target) }
                )

                val bleachAnime = Anime(
                    id = "anilist_269",
                    title = "Bleach",
                    monogram = "BL",
                    year = 2004,
                    format = "TV",
                    genres = listOf("Action"),
                    accentColor = Color(0xFFE63946),
                    totalEpisodes = 60,
                    episodes = emptyList(),
                    watchOrder = emptyList(),
                    isCoreCatalog = false,
                    anilistId = 269,
                    malId = 269,
                    hasSampleFillerGuide = false
                )
                val movieAnime = bleachAnime.copy(
                    id = "anilist_500",
                    anilistId = 500,
                    malId = 500,
                    title = "Anime Movie",
                    format = "Movie",
                    totalEpisodes = 1,
                    knownTotalEpisodes = 1
                )
                val noMalAnime = bleachAnime.copy(
                    id = "anilist_501",
                    anilistId = 501,
                    malId = null,
                    title = "ONA Original"
                )
                val longUnmarkedAnime = bleachAnime.copy(
                    id = "anilist_9999",
                    anilistId = 9999,
                    malId = 9999,
                    title = "Unflagged Show",
                    totalEpisodes = 30,
                    knownTotalEpisodes = 30
                )

                val fakeAnimeRepo = FakeDetailAnimeRepository(
                    listOf(bleachAnime, movieAnime, noMalAnime, longUnmarkedAnime)
                )

                // Add Bleach at Ep 32
                val target = WatchlistTarget(
                    anilistId = 269,
                    title = "Bleach",
                    coverImageUrl = null,
                    accentColor = 0xFFE63946L,
                    totalEpisodes = 60,
                    malId = 269,
                    format = "TV"
                )
                watchlistRepo.saveWatchlistItem(target, WatchStatus.WATCHING, null, 32, skipFillerEnabled = true)
                advanceUntilIdle()
                assertEquals(60, dao.getEpisodeGuides(269).size)

                // Skip filler advance on Bleach -> jumps Ep 33..50 -> marks Ep 51!
                val adv = watchlistRepo.advanceOneEpisode(target, skipFillerEnabled = true) as AdvanceResult.Success
                assertEquals(51, adv.markedEpisode)
                assertEquals(18, adv.skippedCount)

                // Profile stats include Bleach's 18 skipped filler episodes
                val profileVm = ProfileViewModel(
                    repository = fakeAnimeRepo,
                    watchlistRepository = watchlistRepo,
                    contentFilter = ContentFilter(),
                    episodeGuideRepository = guideRepo
                )
                val profileJob = launch { profileVm.uiState.collect {} }
                advanceUntilIdle()
                assertEquals(18, profileVm.uiState.value.totalFillerSkipped)
                assertEquals((18 * 23) / 60, profileVm.uiState.value.totalHoursSaved)

                // HomeViewModel exposes Bleach's guide (Ep 55 recap ahead -> hasNoFillerAhead == false)
                val homeVm = HomeViewModel(
                    repository = fakeAnimeRepo,
                    watchlistRepository = watchlistRepo,
                    contentFilter = ContentFilter(),
                    episodeGuideRepository = guideRepo
                )
                val homeJob = launch { homeVm.uiState.collect {} }
                advanceUntilIdle()
                val hero = homeVm.uiState.value.heroAnime!!
                assertTrue(hero.hasFillerGuide)
                assertFalse(hero.hasNoFillerAhead)
                assertEquals(52, hero.nextCanonEpisode?.number)

                // Detail for Bleach -> has guide & respects hideEpisodeTitles preference
                val bleachDetailVm = AnimeDetailViewModel(
                    animeId = "anilist_269",
                    repository = fakeAnimeRepo,
                    watchlistRepository = watchlistRepo,
                    episodeGuideRepository = guideRepo
                )
                val detailJob = launch { bleachDetailVm.uiState.collect {} }
                advanceUntilIdle()
                assertTrue(bleachDetailVm.uiState.value.anime!!.hasFillerGuide)
                assertFalse(bleachDetailVm.uiState.value.preferences.hideEpisodeTitles)
                assertEquals("Soul Society Ep 1", bleachDetailVm.uiState.value.anime!!.episodes.first().title)
                assertEquals(18, bleachDetailVm.uiState.value.anime!!.fillerCount)
                assertEquals(1, bleachDetailVm.uiState.value.anime!!.recapCount)

                // Movie & no-malId anime -> hidden filler guide & never call Jikan
                val callsBeforeIneligible = jikan.callCount
                val movieVm = AnimeDetailViewModel("anilist_500", fakeAnimeRepo, watchlistRepo, episodeGuideRepository = guideRepo)
                val noMalVm = AnimeDetailViewModel("anilist_501", fakeAnimeRepo, watchlistRepo, episodeGuideRepository = guideRepo)
                val movieJob = launch { movieVm.uiState.collect {} }
                val noMalJob = launch { noMalVm.uiState.collect {} }
                advanceUntilIdle()
                assertFalse(movieVm.uiState.value.anime!!.isFillerGuideEligible)
                assertFalse(noMalVm.uiState.value.anime!!.isFillerGuideEligible)
                assertEquals(callsBeforeIneligible, jikan.callCount)

                // >24 eps with 0 filler & 0 recap -> shows "No filler marked on MyAnimeList yet" flag
                val longVm = AnimeDetailViewModel("anilist_9999", fakeAnimeRepo, watchlistRepo, episodeGuideRepository = guideRepo)
                val longJob = launch { longVm.uiState.collect {} }
                advanceUntilIdle()
                assertTrue(longVm.uiState.value.anime!!.isLongShowWithNoMalFillerMarked)

                // Report a mistake email payload verification
                val mailto = buildReportMistakeMailtoString("Bleach", 269, 33)
                assertTrue(mailto.startsWith("mailto:support@canonly.app?"))
                assertTrue(mailto.contains("Bleach"))
                assertTrue(mailto.contains("269"))
                assertTrue(mailto.contains("33"))

                profileJob.cancel()
                homeJob.cancel()
                detailJob.cancel()
                movieJob.cancel()
                noMalJob.cancel()
                longJob.cancel()
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    private class FakeJikanDataSource(
        private val pagesByMalId: Map<Int, List<JikanEpisodePage>>,
        private val onBeforePage: suspend (Int, Int) -> Unit = { _, _ -> }
    ) : JikanDataSource {
        var callCount: Int = 0
            private set

        override suspend fun fetchEpisodesPage(malId: Int, page: Int): JikanEpisodePage {
            onBeforePage(malId, page)
            callCount++
            val pages = pagesByMalId[malId] ?: return JikanEpisodePage(page, false, page, emptyList())
            return pages.getOrNull(page - 1) ?: JikanEpisodePage(page, false, page, emptyList())
        }
    }

    private class FakeDetailAnimeRepository(
        items: List<Anime>
    ) : AnimeRepository {
        private val catalogFlow = MutableStateFlow(items)
        private val prefsFlow = MutableStateFlow(AppPreferences())
        override val animeCatalog: StateFlow<List<Anime>> = catalogFlow.asStateFlow()
        override val airingWeek: StateFlow<List<AiringDay>> = MutableStateFlow<List<AiringDay>>(emptyList()).asStateFlow()
        override val botMessages: StateFlow<List<BotMessage>> = MutableStateFlow<List<BotMessage>>(emptyList()).asStateFlow()
        override val botQuestionsRemaining: StateFlow<Int> = MutableStateFlow(3).asStateFlow()
        override val preferences: StateFlow<AppPreferences> = prefsFlow.asStateFlow()
        override val cachedMaxAiredEpisodes: StateFlow<Map<Int, Int>> = MutableStateFlow<Map<Int, Int>>(emptyMap()).asStateFlow()

        override fun observeAnime(animeId: String): Flow<Anime?> =
            catalogFlow.map { list -> list.firstOrNull { it.id == animeId } }

        override suspend fun searchAnime(query: String, filter: AniListSearchFilter): Result<List<Anime>> =
            Result.success(catalogFlow.value)

        override suspend fun fetchAnimeDetail(animeId: String): Result<Anime?> =
            Result.success(catalogFlow.value.firstOrNull { it.id == animeId })

        override fun toggleNightMode() {}
        override fun toggleSkipFiller() {}
        override fun toggleHideEpisodeTitles() {}
        override fun toggleAiringReminder(entryId: String) {}
        override fun toggleEpisodeWatched(animeId: String, episodeNumber: Int) {}
        override fun markNextEpisodeWatched(animeId: String) {}
        override fun cycleWatchStatus(animeId: String) {}
        override fun addToWatchList(animeId: String) {}
        override fun toggleWatchOrderStep(animeId: String, stepId: String) {}
        override fun advanceWatchOrder(animeId: String) {}
        override fun askAnimeBot(question: String) {}
    }
}
