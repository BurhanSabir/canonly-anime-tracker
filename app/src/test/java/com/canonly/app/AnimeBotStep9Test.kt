package com.canonly.app

import android.content.Context
import com.canonly.app.ai.ANIME_BOT_SYSTEM_INSTRUCTION
import com.canonly.app.ai.AnimeBotGateway
import com.canonly.app.ai.AnimeBotSessionStore
import com.canonly.app.ai.AnimeBotToolExecutor
import com.canonly.app.ai.BotCloudUsageDataSource
import com.canonly.app.ai.BotRemoteConfig
import com.canonly.app.ai.BotReplyPayload
import com.canonly.app.ai.BotUsageRepository
import com.canonly.app.ai.DailyBotUsage
import com.canonly.app.ai.FirebaseAnimeBotGateway
import com.canonly.app.ai.InMemoryBotUsageStore
import com.canonly.app.ai.StaticBotRemoteConfigProvider
import com.canonly.app.ai.BotAnswerReport
import com.canonly.app.ai.BotReportReason
import com.canonly.app.ai.BotReportResult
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
import com.canonly.app.data.anilist.InMemorySuggestionsPreferencesStore
import com.canonly.app.data.anilist.RecommendationsRepository
import com.canonly.app.data.anilist.WatchOrderGuidesStore
import com.canonly.app.data.anilist.WatchOrderRepository
import androidx.compose.ui.graphics.Color
import com.canonly.app.data.jikan.EpisodeGuideRepository
import com.canonly.app.data.jikan.FillerOverridesStore
import com.canonly.app.data.jikan.JikanDataSource
import com.canonly.app.data.jikan.JikanEpisodeDto
import com.canonly.app.data.jikan.JikanEpisodePage
import com.canonly.app.data.sync.AccountSyncController
import com.canonly.app.data.sync.AuthUser
import com.canonly.app.data.sync.DeleteAccountResult
import com.canonly.app.data.sync.GoogleAuthResult
import com.canonly.app.data.sync.SyncState
import com.canonly.app.data.watchlist.WatchlistRepository
import com.canonly.app.data.watchlist.WatchlistTarget
import com.canonly.app.model.BotAnimeCard
import com.canonly.app.model.BotMessage
import com.canonly.app.model.BotSender
import com.canonly.app.model.Episode
import com.canonly.app.model.EpisodeType
import com.canonly.app.model.WatchStatus
import com.canonly.app.ui.viewmodel.AnimeDetailViewModel
import com.canonly.app.ui.viewmodel.BotViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.UnknownHostException
import java.util.TimeZone

@OptIn(ExperimentalCoroutinesApi::class)
class AnimeBotStep9Test {

    private class FakeCloudUsageDataSource : BotCloudUsageDataSource {
        private val cloudMap = MutableStateFlow<Map<String, DailyBotUsage>>(emptyMap())
        var saveCalls = 0
            private set

        fun seed(uid: String, usage: DailyBotUsage) {
            cloudMap.value = cloudMap.value + (uid to usage)
        }

        override fun observeUsage(uid: String): Flow<DailyBotUsage?> =
            cloudMap.map { it[uid] }

        override suspend fun getUsage(uid: String): DailyBotUsage? = cloudMap.value[uid]

        override suspend fun saveUsage(uid: String, usage: DailyBotUsage): Result<Unit> {
            saveCalls++
            cloudMap.value = cloudMap.value + (uid to usage)
            return Result.success(Unit)
        }
    }

    private class FakeAccountSyncController(initialUser: AuthUser? = null) : AccountSyncController {
        private val _authUser = MutableStateFlow(initialUser)
        override val authUser: StateFlow<AuthUser?> = _authUser.asStateFlow()
        override val syncState: StateFlow<SyncState> = MutableStateFlow(SyncState.IDLE)
        override val isAuthBusy: StateFlow<Boolean> = MutableStateFlow(false)

        fun setSignedIn(user: AuthUser?) {
            _authUser.value = user
        }

        override suspend fun signInWithGoogle(activityContext: Context): GoogleAuthResult {
            val user = AuthUser(uid = "uid_google", email = "fan@canonly.app", displayName = "Otaku")
            _authUser.value = user
            return GoogleAuthResult.Success(user)
        }

        override suspend fun signOut() {
            _authUser.value = null
        }

        override suspend fun deleteAccount(activityContext: Context): DeleteAccountResult =
            DeleteAccountResult.Cancelled

        override fun triggerManualSync() = Unit
    }

    @Test
    fun botUsageRepository_reconcilesMaxCountAndResetsAtLocalMidnight() = runTest {
        // 2026-12-17 23:55:00 UTC
        var nowMs = 1_797_551_700_000L
        val localStore = InMemoryBotUsageStore()
        val cloud = FakeCloudUsageDataSource()
        val repo = BotUsageRepository(
            localStore = localStore,
            cloudDataSource = cloud,
            clock = { nowMs },
            timeZoneProvider = { TimeZone.getTimeZone("UTC") }
        )

        val today = repo.currentLocalDateString()
        assertEquals("2026-12-17", today)

        localStore.saveUsage("u1", DailyBotUsage(date = today, count = 2))
        cloud.seed("u1", DailyBotUsage(date = today, count = 3))

        // Reconciles max(2, 3) == 3
        assertEquals(3, repo.getUsedToday("u1"))
        assertEquals(3, repo.observeUsedToday(MutableStateFlow("u1")).first())

        // Record successful reply -> 4
        assertEquals(4, repo.recordSuccessfulReply("u1"))
        assertEquals(4, cloud.getUsage("u1")?.count)
        assertEquals(1, cloud.saveCalls)

        // Advance +10 minutes past midnight -> 2026-12-18 00:05:00 UTC
        nowMs += 10 * 60 * 1000L
        repo.refreshDayBoundary()
        assertEquals("2026-12-18", repo.currentLocalDateString())
        assertEquals(0, repo.getUsedToday("u1"))
        assertEquals(0, repo.observeUsedToday(MutableStateFlow("u1")).first())
    }

    @Test
    fun toolExecutor_runsAllFiveToolsAndEnforcesContentFilter() = runTest {
        val sampleRepo = SampleAnimeRepository(ContentFilter())
        val dao = InMemoryTestWatchlistDao()
        val watchlistRepo = WatchlistRepository(dao)

        val safeNaruto = AniListMediaDto(
            id = 20,
            idMal = 20,
            type = "ANIME",
            isAdult = false,
            title = AniListTitleDto(english = "Naruto", romaji = "Naruto"),
            coverImage = AniListCoverImageDto(large = "https://img/20.jpg", color = "#F17737"),
            format = "TV",
            status = "FINISHED",
            episodes = 220,
            seasonYear = 2002,
            genres = listOf("Action", "Adventure"),
            relations = AniListMediaConnectionDto(
                edges = listOf(
                    AniListRelationEdgeDto(
                        relationType = "SEQUEL",
                        node = AniListMediaDto(
                            id = 1735,
                            idMal = 1735,
                            type = "ANIME",
                            title = AniListTitleDto(english = "Naruto: Shippuden"),
                            format = "TV",
                            episodes = 500,
                            seasonYear = 2007
                        )
                    )
                )
            ),
            recommendations = AniListRecommendationConnectionDto(
                nodes = listOf(
                    AniListRecommendationNodeDto(
                        rating = 50,
                        mediaRecommendation = AniListMediaDto(
                            id = 269,
                            idMal = 269,
                            type = "ANIME",
                            title = AniListTitleDto(english = "Bleach"),
                            format = "TV",
                            episodes = 366,
                            seasonYear = 2004,
                            genres = listOf("Action")
                        )
                    ),
                    AniListRecommendationNodeDto(
                        rating = 99,
                        mediaRecommendation = AniListMediaDto(
                            id = 99999,
                            type = "ANIME",
                            title = AniListTitleDto(english = "Blocked Ecchi"),
                            genres = listOf("Ecchi"),
                            format = "TV"
                        )
                    )
                )
            )
        )
        val ecchiSearchResult = AniListMediaDto(
            id = 888,
            type = "ANIME",
            isAdult = false,
            genres = listOf("Comedy", "Ecchi"),
            title = AniListTitleDto(english = "High School DxD"),
            format = "TV",
            seasonYear = 2012
        )

        val shippudenDto = AniListMediaDto(
            id = 1735,
            idMal = 1735,
            type = "ANIME",
            isAdult = false,
            title = AniListTitleDto(english = "Naruto: Shippuden", romaji = "Naruto: Shippuuden"),
            coverImage = AniListCoverImageDto(large = "https://img/1735.jpg", color = "#F17737"),
            format = "TV",
            status = "FINISHED",
            episodes = 500,
            seasonYear = 2007,
            genres = listOf("Action", "Adventure"),
            relations = AniListMediaConnectionDto(
                edges = listOf(
                    AniListRelationEdgeDto(
                        relationType = "PREQUEL",
                        node = AniListMediaDto(
                            id = 20,
                            idMal = 20,
                            type = "ANIME",
                            title = AniListTitleDto(english = "Naruto"),
                            format = "TV",
                            episodes = 220,
                            seasonYear = 2002
                        )
                    )
                )
            )
        )

        val fakeAniList = object : AniListDataSource {
            override suspend fun searchOrTrending(query: String, filter: AniListSearchFilter): List<AniListMediaDto> =
                listOf(ecchiSearchResult, safeNaruto)

            override suspend fun fetchAnimeDetail(anilistId: Int): AniListMediaDto? =
                when (anilistId) {
                    20 -> safeNaruto
                    1735 -> shippudenDto
                    else -> null
                }

            override suspend fun fetchAnimeRelationsBatch(ids: List<Int>): List<AniListMediaDto> =
                listOf(safeNaruto, shippudenDto).filter { it.id in ids }
        }
        val fakeJikan = object : JikanDataSource {
            override suspend fun fetchEpisodesPage(malId: Int, page: Int): JikanEpisodePage {
                return if (malId == 20 && page == 1) {
                    JikanEpisodePage(
                        page = 1,
                        episodes = listOf(
                            JikanEpisodeDto(malId = 1, title = "Enter Naruto", filler = false, recap = false),
                            JikanEpisodeDto(malId = 2, title = "My Name is Konohamaru", filler = false, recap = false),
                            JikanEpisodeDto(malId = 3, title = "Filler Tea Race", filler = true, recap = false),
                            JikanEpisodeDto(malId = 4, title = "Recap Special", filler = false, recap = true)
                        ),
                        hasNextPage = false,
                        lastVisiblePage = 1
                    )
                } else {
                    JikanEpisodePage(page = page, episodes = emptyList(), hasNextPage = false, lastVisiblePage = 1)
                }
            }
        }

        val animeRepo = AniListRepository(sampleRepo, fakeAniList, ContentFilter())
        val guideRepo = EpisodeGuideRepository(dao, fakeJikan, FillerOverridesStore(emptyMap()))
        val watchOrderRepo = WatchOrderRepository(
            remoteDataSource = fakeAniList,
            contentFilter = ContentFilter(),
            guidesStore = WatchOrderGuidesStore(emptyList()),
            animeRepository = animeRepo
        )
        val recsRepo = RecommendationsRepository(
            remoteDataSource = fakeAniList,
            animeRepository = animeRepo,
            suggestionsStore = InMemorySuggestionsPreferencesStore(),
            contentFilter = ContentFilter()
        )

        watchlistRepo.saveWatchlistItem(
            target = WatchlistTarget(
                anilistId = 20,
                title = "Naruto",
                coverImageUrl = null,
                accentColor = 0xFFF17737L,
                totalEpisodes = 220,
                malId = 20,
                format = "TV"
            ),
            status = WatchStatus.WATCHING,
            rating = 9,
            episodeProgress = 2,
            skipFillerEnabled = true
        )

        val executor = AnimeBotToolExecutor(
            animeRepository = animeRepo,
            watchlistRepository = watchlistRepo,
            episodeGuideRepository = guideRepo,
            watchOrderRepository = watchOrderRepo,
            recommendationsRepository = recsRepo,
            contentFilter = ContentFilter()
        )

        // 1. searchAnime filters out ecchiSearchResult
        val searchRes = executor.searchAnime("Naruto")
        val searchMatches = searchRes.payload["matches"]!!.jsonArray
        assertEquals(1, searchMatches.size)
        assertEquals(20, searchMatches[0].jsonObject["anilistId"]!!.jsonPrimitive.intOrNull)
        assertEquals(listOf(20), searchRes.discoveredCards.map { it.anilistId })

        // 2. getFillerGuide returns Jikan ranges
        val fillerRes = executor.getFillerGuide(20)
        assertEquals(true, fillerRes.payload["hasData"]!!.jsonPrimitive.content.toBoolean())
        assertEquals("1-2", fillerRes.payload["canonRanges"]!!.jsonPrimitive.content)
        assertEquals("3", fillerRes.payload["fillerRanges"]!!.jsonPrimitive.content)
        assertEquals("4", fillerRes.payload["recapRanges"]!!.jsonPrimitive.content)
        assertTrue(fillerRes.payload["dataSource"]!!.jsonPrimitive.content.contains("Tenrai"))

        // 3. getWatchOrder returns main timeline
        val orderRes = executor.getWatchOrder(20)
        assertEquals(true, orderRes.payload["hasWatchOrder"]!!.jsonPrimitive.content.toBoolean())
        assertEquals(2, orderRes.payload["releaseOrder"]!!.jsonArray.size)

        // 4. getUserProgress returns WATCHING & episode 2
        val progressRes = executor.getUserProgress(20)
        assertEquals(true, progressRes.payload["inList"]!!.jsonPrimitive.content.toBoolean())
        assertEquals("WATCHING", progressRes.payload["status"]!!.jsonPrimitive.content)
        assertEquals(2, progressRes.payload["currentEpisode"]!!.jsonPrimitive.intOrNull)

        // 5. suggestAnime excludes blocked Ecchi & returns Bleach card
        val suggestRes = executor.suggestAnime(20)
        val suggestions = suggestRes.payload["suggestions"]!!.jsonArray
        assertEquals(1, suggestions.size)
        assertEquals(269, suggestions[0].jsonObject["anilistId"]!!.jsonPrimitive.intOrNull)
        assertEquals(listOf(269), suggestRes.discoveredCards.map { it.anilistId })

        // Range helper check
        val formatted = AnimeBotToolExecutor.formatEpisodeRanges(
            episodes = listOf(1, 2, 3, 5, 7, 8, 9).map {
                Episode(number = it, title = "Ep $it", type = EpisodeType.FILLER)
            },
            type = EpisodeType.FILLER
        )
        assertEquals("1-3, 5, 7-9", formatted)
    }

    @Test
    fun sessionStore_capsHistoryTo6AndSystemInstructionContainsRequiredRules() {
        val store = AnimeBotSessionStore()
        for (i in 1..10) {
            store.appendMessage(
                BotMessage(
                    id = "m_$i",
                    sender = if (i % 2 == 1) BotSender.USER else BotSender.BOT,
                    text = "Msg $i"
                )
            )
        }
        store.appendMessage(
            BotMessage(
                id = "err_1",
                sender = BotSender.BOT,
                text = "Network error",
                isError = true
            )
        )
        val history = store.getHistoryForModel()
        assertEquals(6, history.size)
        assertEquals(listOf("Msg 5", "Msg 6", "Msg 7", "Msg 8", "Msg 9", "Msg 10"), history.map { it.text })

        assertTrue(ANIME_BOT_SYSTEM_INSTRUCTION.contains("Canonly"))
        assertTrue(ANIME_BOT_SYSTEM_INSTRUCTION.contains("Report a mistake"))
        assertTrue(ANIME_BOT_SYSTEM_INSTRUCTION.contains("suggestAnime"))
        assertTrue(ANIME_BOT_SYSTEM_INSTRUCTION.contains("searchAnime"))
        assertTrue(ANIME_BOT_SYSTEM_INSTRUCTION.contains("getUserProgress"))
        assertTrue(ANIME_BOT_SYSTEM_INSTRUCTION.contains("Hide Episode Titles"))
        assertTrue(ANIME_BOT_SYSTEM_INSTRUCTION.contains("120 words"))
        assertTrue(ANIME_BOT_SYSTEM_INSTRUCTION.contains("Roman Urdu"))
    }

    @Test
    fun botViewModel_enforcesAuthLimitErrorsRemoteConfigAndDetailAutoSend() {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
            runTest(dispatcher) {
                val sampleRepo = SampleAnimeRepository(ContentFilter())
                val watchlistRepo = WatchlistRepository(InMemoryTestWatchlistDao())
                val syncController = FakeAccountSyncController(initialUser = null)
                val usageRepo = BotUsageRepository(InMemoryBotUsageStore(), FakeCloudUsageDataSource())
                val remoteConfigProvider = StaticBotRemoteConfigProvider(
                    BotRemoteConfig(botEnabled = true, dailyLimit = 2, modelName = "gemini-3.5-flash-lite", maxOutputTokens = 400)
                )
                val sessionStore = AnimeBotSessionStore()

                var gatewayCalls = 0
                var shouldThrowNetworkError = false
                var lastHistorySize = -1
                val reports = mutableListOf<BotAnswerReport>()
                var reportResult = BotReportResult.FAILED
                val fakeGateway = object : AnimeBotGateway {
                    override suspend fun ask(
                        userMessage: String,
                        recentHistory: List<BotMessage>,
                        hideEpisodeTitles: Boolean,
                        userContextNote: String?,
                        remoteConfig: BotRemoteConfig
                    ): BotReplyPayload {
                        gatewayCalls++
                        lastHistorySize = recentHistory.size
                        if (shouldThrowNetworkError) {
                            throw UnknownHostException("offline")
                        }
                        return BotReplyPayload(
                            text = "Watch Naruto Ep 1-2 (canon).",
                            animeCards = listOf(
                                BotAnimeCard(
                                    animeId = "anilist_20",
                                    anilistId = 20,
                                    title = "Naruto",
                                    accentColor = Color(0xFFF17737)
                                )
                            )
                        )
                    }
                }

                val vm = BotViewModel(
                    repository = sampleRepo,
                    watchlistRepository = watchlistRepo,
                    accountSyncController = syncController,
                    botUsageRepository = usageRepo,
                    remoteConfigProvider = remoteConfigProvider,
                    botGateway = fakeGateway,
                    sessionStore = sessionStore,
                    reportSender = { report ->
                        reports += report
                        reportResult
                    }
                )
                val collectJob = launch { vm.uiState.collect {} }
                advanceUntilIdle()

                // 1. Signed-out state: cannot send
                assertFalse(vm.uiState.value.isSignedIn)
                vm.sendSuggestion("Is it filler?")
                advanceUntilIdle()
                assertEquals(0, gatewayCalls)

                // 2. Detail -> Bot while signed out: queues prompt, auto-sends once user signs in
                val detailVm = AnimeDetailViewModel(
                    animeId = "naruto",
                    repository = sampleRepo,
                    watchlistRepository = watchlistRepo,
                    botSessionStore = sessionStore
                )
                val detailCollect = launch { detailVm.uiState.collect {} }
                advanceUntilIdle()
                detailVm.askBotAboutAnime()
                advanceUntilIdle()
                assertEquals(0, gatewayCalls) // Still signed out

                syncController.setSignedIn(AuthUser("u1", "a@b.com", "User"))
                advanceUntilIdle()
                assertEquals(1, gatewayCalls)
                assertEquals(1, vm.uiState.value.questionsRemaining) // 2 - 1 = 1
                assertEquals(1, vm.uiState.value.messages.last().animeCards.size)

                // An answer can be reported once. A report that fails can be sent again.
                val answer = vm.uiState.value.messages.last()
                vm.reportAnswer(answer.id, BotReportReason.WRONG)
                advanceUntilIdle()
                assertFalse(vm.uiState.value.messages.last().isReported)
                reportResult = BotReportResult.SENT
                repeat(3) { vm.reportAnswer(answer.id, BotReportReason.OFFENSIVE) }
                advanceUntilIdle()
                assertTrue(vm.uiState.value.messages.last().isReported)
                assertEquals(listOf(BotReportReason.WRONG, BotReportReason.OFFENSIVE), reports.map { it.reason })
                assertEquals(answer.text, reports.last().answer)
                assertTrue(reports.last().question.isNotBlank())
                vm.reportAnswer(vm.uiState.value.messages.first().id, BotReportReason.OTHER) // The welcome text is not an AI answer
                advanceUntilIdle()
                assertEquals(2, reports.size)

                // 3. Network error does NOT consume quota
                shouldThrowNetworkError = true
                vm.onDraftChange("Watch order?")
                vm.sendCurrentDraft()
                advanceUntilIdle()
                assertEquals(2, gatewayCalls)
                assertTrue(vm.uiState.value.messages.last().isError)
                assertEquals(1, vm.uiState.value.questionsRemaining)

                // 4. Second successful message hits daily limit (0 remaining)
                shouldThrowNetworkError = false
                vm.sendSuggestion("What should I watch next?")
                advanceUntilIdle()
                assertEquals(3, gatewayCalls)
                assertEquals(0, vm.uiState.value.questionsRemaining)
                assertTrue(lastHistorySize <= FirebaseAnimeBotGateway.MAX_HISTORY_MESSAGES)

                // 5. Blocked when limit is 0
                vm.sendSuggestion("Another question")
                advanceUntilIdle()
                assertEquals(3, gatewayCalls)

                // 6. Remote Config bot_enabled = false reflected in UI
                remoteConfigProvider.setConfig(BotRemoteConfig(botEnabled = false, dailyLimit = 5))
                advanceUntilIdle()
                assertFalse(vm.uiState.value.botEnabled)

                detailCollect.cancel()
                collectJob.cancel()
            }
        } finally {
            Dispatchers.resetMain()
        }
    }
}
