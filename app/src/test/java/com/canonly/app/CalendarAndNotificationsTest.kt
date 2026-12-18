package com.canonly.app

import com.canonly.app.data.ContentFilter
import com.canonly.app.data.SampleAnimeRepository
import com.canonly.app.data.anilist.AniListAiringScheduleDto
import com.canonly.app.data.anilist.AniListApi
import com.canonly.app.data.anilist.AniListCoverImageDto
import com.canonly.app.data.anilist.AniListDataSource
import com.canonly.app.data.anilist.AniListMediaConnectionDto
import com.canonly.app.data.anilist.AniListMediaData
import com.canonly.app.data.anilist.AniListMediaDto
import com.canonly.app.data.anilist.AniListNextAiringEpisodeDto
import com.canonly.app.data.anilist.AniListPageData
import com.canonly.app.data.anilist.AniListPageDto
import com.canonly.app.data.anilist.AniListPageInfoDto
import com.canonly.app.data.anilist.AniListRelationEdgeDto
import com.canonly.app.data.anilist.AniListRemoteDataSource
import com.canonly.app.data.anilist.AniListSearchFilter
import com.canonly.app.data.anilist.AniListTitleDto
import com.canonly.app.data.anilist.AiringScheduleRepository
import com.canonly.app.data.anilist.GraphQLRequest
import com.canonly.app.data.anilist.GraphQLResponse
import com.canonly.app.data.watchlist.AdvanceResult
import com.canonly.app.data.watchlist.WatchlistRepository
import com.canonly.app.data.watchlist.WatchlistTarget
import com.canonly.app.model.CalendarFilterMode
import com.canonly.app.model.Episode
import com.canonly.app.model.EpisodeType
import com.canonly.app.model.WatchStatus
import com.canonly.app.notifications.EpisodeAirDecision
import com.canonly.app.notifications.MarkWatchedActionHandler
import com.canonly.app.notifications.NotificationLogic
import com.canonly.app.notifications.NotificationPreferences
import com.canonly.app.notifications.NotificationPreferencesStore
import com.canonly.app.ui.viewmodel.CalendarViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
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
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

@OptIn(ExperimentalCoroutinesApi::class)
class CalendarAndNotificationsTest {

    private class FakeNotificationPreferencesStore(
        initial: NotificationPreferences = NotificationPreferences()
    ) : NotificationPreferencesStore {
        private val state = MutableStateFlow(initial)
        override val preferencesFlow: Flow<NotificationPreferences> = state.asStateFlow()
        override suspend fun getSnapshot(): NotificationPreferences = state.value

        override suspend fun setNotificationsEnabled(enabled: Boolean) {
            state.value = state.value.copy(notificationsEnabled = enabled)
        }

        override suspend fun toggleMuted(anilistId: Int): Boolean {
            val nowMuted = anilistId !in state.value.mutedAnilistIds
            setMuted(anilistId, nowMuted)
            return nowMuted
        }

        override suspend fun setMuted(anilistId: Int, muted: Boolean) {
            val updated = if (muted) {
                state.value.mutedAnilistIds + anilistId
            } else {
                state.value.mutedAnilistIds - anilistId
            }
            state.value = state.value.copy(mutedAnilistIds = updated)
        }

        override suspend fun markSequelsNotified(sequelAnilistIds: Collection<Int>) {
            state.value = state.value.copy(notifiedSequelIds = state.value.notifiedSequelIds + sequelAnilistIds)
        }
    }

    private fun sampleMedia(
        id: Int,
        title: String,
        type: String? = "ANIME",
        isAdult: Boolean = false,
        genres: List<String> = listOf("Action"),
        status: String? = "RELEASING",
        nextAiringEpisode: AniListNextAiringEpisodeDto? = null,
        relations: List<Pair<String, AniListMediaDto>> = emptyList()
    ): AniListMediaDto = AniListMediaDto(
        id = id,
        idMal = id + 1000,
        type = type,
        isAdult = isAdult,
        title = AniListTitleDto(english = title, romaji = title),
        coverImage = AniListCoverImageDto(
            extraLarge = "https://img.example/$id.jpg",
            large = "https://img.example/$id.jpg",
            color = "#E45D25"
        ),
        format = "TV",
        status = status,
        episodes = 12,
        genres = genres,
        nextAiringEpisode = nextAiringEpisode,
        relations = AniListMediaConnectionDto(
            edges = relations.map { (rel, node) ->
                AniListRelationEdgeDto(relationType = rel, node = node)
            }
        )
    )

    @Test
    fun airingScheduleRepository_localTimezoneBucketingContentFilterAndLabels() = runBlocking {
        val nyZone = TimeZone.getTimeZone("America/New_York")
        // 2026-04-06 08:00:00 America/New_York (EDT = UTC-4)
        val nowMillis = Calendar.getInstance(nyZone, Locale.US).apply {
            set(2026, Calendar.APRIL, 6, 8, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        // 2026-04-06 19:30 EDT == 23:30 UTC (Monday local)
        val jjkAirSec = Calendar.getInstance(nyZone, Locale.US).apply {
            set(2026, Calendar.APRIL, 6, 19, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis / 1_000L

        // 2026-04-06 22:30 EDT == 2026-04-07 02:30 UTC (still Monday in NY, Tuesday in UTC!)
        val frierenAirSec = Calendar.getInstance(nyZone, Locale.US).apply {
            set(2026, Calendar.APRIL, 6, 22, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis / 1_000L

        // 2026-04-08 09:00 EDT (Wednesday local -> offset 2)
        val soloAirSec = Calendar.getInstance(nyZone, Locale.US).apply {
            set(2026, Calendar.APRIL, 8, 9, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis / 1_000L

        val fakeRemote = object : AniListDataSource {
            override suspend fun searchOrTrending(query: String, filter: AniListSearchFilter) = emptyList<AniListMediaDto>()
            override suspend fun fetchAnimeDetail(anilistId: Int): AniListMediaDto? = null
            override suspend fun fetchAiringSchedules(
                airingAtGreaterSeconds: Long,
                airingAtLesserSeconds: Long
            ): List<AniListAiringScheduleDto> = listOf(
                AniListAiringScheduleDto(
                    id = 1,
                    airingAt = frierenAirSec,
                    episode = 29,
                    media = sampleMedia(154587, "Frieren: Beyond Journey's End")
                ),
                AniListAiringScheduleDto(
                    id = 2,
                    airingAt = jjkAirSec,
                    episode = 5,
                    media = sampleMedia(113415, "Jujutsu Kaisen")
                ),
                AniListAiringScheduleDto(
                    id = 3,
                    airingAt = soloAirSec,
                    episode = 3,
                    media = sampleMedia(151807, "Solo Leveling")
                ),
                AniListAiringScheduleDto(
                    id = 4,
                    airingAt = soloAirSec,
                    episode = 1,
                    media = sampleMedia(999901, "Blocked Ecchi", genres = listOf("Ecchi", "Comedy"))
                ),
                AniListAiringScheduleDto(
                    id = 5,
                    airingAt = soloAirSec,
                    episode = 1,
                    media = sampleMedia(999902, "Blocked Adult", isAdult = true)
                ),
                AniListAiringScheduleDto(
                    id = 6,
                    airingAt = soloAirSec,
                    episode = 1,
                    media = sampleMedia(999903, "Not Anime Manga", type = "MANGA")
                )
            )
        }

        val repo = AiringScheduleRepository(
            remoteDataSource = fakeRemote,
            contentFilter = ContentFilter(),
            clock = { nowMillis },
            timeZoneProvider = { nyZone }
        )

        val result = repo.refreshWeek(force = true)
        assertTrue(result.isSuccess)
        val items = result.getOrThrow()
        // Only the 3 allowed ANIME titles remain
        assertEquals(listOf(113415, 154587, 151807), items.map { it.anilistId })

        val dao = InMemoryTestWatchlistDao()
        val watchlistRepo = WatchlistRepository(dao)
        watchlistRepo.saveWatchlistItem(
            target = WatchlistTarget(113415, "Jujutsu Kaisen", null, 0xFFE45D25L, 24),
            status = WatchStatus.WATCHING,
            rating = null,
            episodeProgress = 4,
            skipFillerEnabled = true
        )
        watchlistRepo.saveWatchlistItem(
            target = WatchlistTarget(154587, "Frieren: Beyond Journey's End", null, 0xFF50A188L, 28),
            status = WatchStatus.PLAN_TO_WATCH,
            rating = null,
            episodeProgress = 0,
            skipFillerEnabled = true
        )
        watchlistRepo.saveWatchlistItem(
            target = WatchlistTarget(151807, "Solo Leveling", null, 0xFF3E6AE1L, 12),
            status = WatchStatus.ON_HOLD,
            rating = null,
            episodeProgress = 1,
            skipFillerEnabled = true
        )

        val entries = dao.getAllEntriesIncludingDeleted()

        // ALL_AIRING shows all 3 shows across the 7 days; both JJK and Frieren bucket into Today in NY timezone
        val allDays = repo.buildAiringDays(
            items = items,
            watchlistEntries = entries,
            filterMode = CalendarFilterMode.ALL_AIRING,
            mutedAnilistIds = setOf(113415),
            notificationsEnabled = true,
            nowMillis = nowMillis,
            timeZone = nyZone
        )
        assertEquals(7, allDays.size)
        val today = allDays.first()
        assertTrue(today.isToday)
        assertEquals(2, today.entries.size)
        assertEquals("Jujutsu Kaisen", today.entries[0].title)
        assertEquals("Ep 5 · Airs in Japan 7:30 PM", today.entries[0].episodeNote)
        assertFalse(today.entries[0].episodeNote.contains("available now", ignoreCase = true))
        // Watching + muted -> bell visible, reminder off
        assertTrue(today.entries[0].showBell)
        assertFalse(today.entries[0].reminderEnabled)

        assertEquals("Frieren: Beyond Journey's End", today.entries[1].title)
        assertEquals("Ep 29 · Airs in Japan 10:30 PM", today.entries[1].episodeNote)
        // Plan to Watch -> bell hidden (Watching-only notifications)
        assertFalse(today.entries[1].showBell)

        // MY_SHOWS keeps Watching + Plan to Watch, excludes On Hold (Solo Leveling)
        val myDays = repo.buildAiringDays(
            items = items,
            watchlistEntries = entries,
            filterMode = CalendarFilterMode.MY_SHOWS,
            mutedAnilistIds = emptySet(),
            notificationsEnabled = true,
            nowMillis = nowMillis,
            timeZone = nyZone
        )
        val myIds = myDays.flatMap { it.entries }.mapNotNull { it.anilistId }
        assertEquals(listOf(113415, 154587), myIds)
        assertTrue(myDays.first().entries[0].reminderEnabled)
    }

    @Test
    fun remoteDataSource_fetchAiringSchedulesPaginatesAllPages() = runBlocking {
        val requestedPages = mutableListOf<Int>()
        val api = object : AniListApi {
            override suspend fun executePageQuery(request: GraphQLRequest): Response<GraphQLResponse<AniListPageData>> {
                val page = request.variables["page"]?.toString()?.toInt() ?: 1
                requestedPages += page
                val hasNext = page == 1
                val schedule = AniListAiringScheduleDto(
                    id = page * 10,
                    airingAt = 1_800_000_000L + page,
                    episode = page,
                    media = sampleMedia(1000 + page, "Show $page")
                )
                return Response.success(
                    GraphQLResponse(
                        data = AniListPageData(
                            page = AniListPageDto(
                                pageInfo = AniListPageInfoDto(hasNextPage = hasNext),
                                airingSchedules = listOf(schedule)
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

        val remote = AniListRemoteDataSource(api)
        val schedules = remote.fetchAiringSchedules(1_800_000_000L, 1_800_600_000L)
        assertEquals(listOf(1, 2), requestedPages)
        assertEquals(2, schedules.size)
        assertEquals(listOf(10, 20), schedules.map { it.id })
    }

    @Test
    fun calendarViewModel_defaultsToMyShowsOnlyWhenWatchingExistsAndTogglesBellMute() {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
            runTest(dispatcher) {
                val nowMillis = System.currentTimeMillis()
                val airingSoonSec = (nowMillis / 1_000L) + 3_600L

                val sampleRepo = SampleAnimeRepository(ContentFilter())
                val dao = InMemoryTestWatchlistDao()
                val watchlistRepo = WatchlistRepository(dao)
                val notifStore = FakeNotificationPreferencesStore()
                val fakeRemote = object : AniListDataSource {
                    override suspend fun searchOrTrending(query: String, filter: AniListSearchFilter) = emptyList<AniListMediaDto>()
                    override suspend fun fetchAnimeDetail(anilistId: Int): AniListMediaDto? = null
                    override suspend fun fetchAiringSchedules(airingAtGreaterSeconds: Long, airingAtLesserSeconds: Long) =
                        listOf(
                            AniListAiringScheduleDto(
                                id = 77,
                                airingAt = airingSoonSec,
                                episode = 5,
                                media = sampleMedia(113415, "Jujutsu Kaisen")
                            )
                        )
                }
                val airingRepo = AiringScheduleRepository(
                    remoteDataSource = fakeRemote,
                    contentFilter = ContentFilter(),
                    clock = { nowMillis }
                )

                val vm = CalendarViewModel(
                    repository = sampleRepo,
                    watchlistRepository = watchlistRepo,
                    airingScheduleRepository = airingRepo,
                    notificationPreferencesStore = notifStore
                )
                val job = launch { vm.uiState.collect {} }
                advanceUntilIdle()

                // No Watching anime yet -> defaults to ALL_AIRING
                assertEquals(CalendarFilterMode.ALL_AIRING, vm.uiState.value.filterMode)
                assertEquals(1, vm.uiState.value.totalEntriesInFilter)

                // Adding a Watching anime switches default filter to MY_SHOWS
                watchlistRepo.saveWatchlistItem(
                    target = WatchlistTarget(113415, "Jujutsu Kaisen", null, 0xFFE45D25L, 24),
                    status = WatchStatus.WATCHING,
                    rating = null,
                    episodeProgress = 4,
                    skipFillerEnabled = true
                )
                advanceUntilIdle()
                assertEquals(CalendarFilterMode.MY_SHOWS, vm.uiState.value.filterMode)
                val entry = vm.uiState.value.days.first().entries.first()
                assertTrue(entry.showBell)
                assertTrue(entry.reminderEnabled)

                // Toggle bell mutes it in device-only store
                vm.toggleBellForEntry(entry)
                advanceUntilIdle()
                assertTrue(113415 in notifStore.getSnapshot().mutedAnilistIds)
                assertFalse(vm.uiState.value.days.first().entries.first().reminderEnabled)

                // Explicit switch to ALL_AIRING overrides auto-default
                vm.selectFilterMode(CalendarFilterMode.ALL_AIRING)
                advanceUntilIdle()
                assertEquals(CalendarFilterMode.ALL_AIRING, vm.uiState.value.filterMode)

                job.cancel()
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun notificationLogic_delayComputationDelayRescheduleAndFillerCopy() {
        val airingAtSec = 1_700_000_000L
        val nowMillis = (airingAtSec * 1_000L) - 5L * 60L * 1_000L // 5 min before airing
        // Expected initialDelay = 5 min until airing + 10 min after airing = 15 min
        assertEquals(
            15L * 60L * 1_000L,
            NotificationLogic.computeInitialDelayMillis(airingAtSec, nowMillis)
        )
        assertEquals("ep_113415_5", NotificationLogic.uniqueEpisodeWorkName(113415, 5))

        assertFalse(NotificationLogic.isStalePastEpisode(airingAtSec, (airingAtSec * 1_000L) + 11L * 60L * 1_000L))
        assertTrue(NotificationLogic.isStalePastEpisode(airingAtSec, (airingAtSec * 1_000L) + 26L * 60L * 60L * 1_000L))

        // Delayed episode: AniList pushed Ep 5 airingAt 2 hours into the future
        val delayedAirSec = (nowMillis / 1_000L) + 7_200L
        val delayedMedia = sampleMedia(
            id = 113415,
            title = "Jujutsu Kaisen",
            nextAiringEpisode = AniListNextAiringEpisodeDto(
                episode = 5,
                airingAt = delayedAirSec,
                timeUntilAiring = 7_200
            )
        )
        val decision = NotificationLogic.evaluateEpisodeAirCheck(
            media = delayedMedia,
            fallbackTitle = "Jujutsu Kaisen",
            targetEpisode = 5,
            nowMillis = nowMillis
        )
        assertEquals(EpisodeAirDecision.Reschedule(delayedAirSec), decision)

        // Already aired (nextAiringEpisode moved to Ep 6) -> Notify
        val airedMedia = sampleMedia(
            id = 113415,
            title = "Jujutsu Kaisen",
            nextAiringEpisode = AniListNextAiringEpisodeDto(
                episode = 6,
                airingAt = delayedAirSec,
                timeUntilAiring = 7_200
            )
        )
        assertEquals(
            EpisodeAirDecision.Notify("Jujutsu Kaisen"),
            NotificationLogic.evaluateEpisodeAirCheck(airedMedia, "JJK", 5, nowMillis)
        )

        // Blocked Ecchi/Adult media -> Skip
        val ecchiMedia = sampleMedia(113415, "Ecchi", genres = listOf("Ecchi"))
        assertEquals(
            EpisodeAirDecision.Skip,
            NotificationLogic.evaluateEpisodeAirCheck(ecchiMedia, "Ecchi", 5, nowMillis)
        )

        // Copy rules: regular vs filler with Skip Filler ON
        val normalCopy = NotificationLogic.buildEpisodeNotificationCopy(
            title = "Jujutsu Kaisen",
            episodeNumber = 5,
            isFillerOrRecap = false,
            skipFillerEnabled = true
        )
        assertEquals("Jujutsu Kaisen · Episode 5 is out", normalCopy.contentTitle)

        val fillerCopy = NotificationLogic.buildEpisodeNotificationCopy(
            title = "Jujutsu Kaisen",
            episodeNumber = 5,
            isFillerOrRecap = true,
            skipFillerEnabled = true
        )
        assertEquals("Jujutsu Kaisen", fillerCopy.contentTitle)
        assertEquals("Episode 5 is filler, safe to skip", fillerCopy.contentText)

        val fillerWithSkipOff = NotificationLogic.buildEpisodeNotificationCopy(
            title = "Jujutsu Kaisen",
            episodeNumber = 5,
            isFillerOrRecap = true,
            skipFillerEnabled = false
        )
        assertEquals("Jujutsu Kaisen · Episode 5 is out", fillerWithSkipOff.contentTitle)
    }

    @Test
    fun notificationLogic_newSeasonSequelsFiltersDuplicatesWatchlistAndBlockedEntries() {
        val validSequel = sampleMedia(2001, "Attack on Titan Final", status = "NOT_YET_RELEASED")
        val releasingSequel = sampleMedia(2002, "Frieren Season 2", status = "RELEASING")
        val finishedSequel = sampleMedia(2003, "Finished Sequel", status = "FINISHED")
        val alreadyInListSequel = sampleMedia(2004, "Already Tracked", status = "NOT_YET_RELEASED")
        val alreadyNotifiedSequel = sampleMedia(2005, "Already Notified", status = "NOT_YET_RELEASED")
        val blockedSequel = sampleMedia(2006, "Blocked Sequel", genres = listOf("Ecchi"), status = "NOT_YET_RELEASED")
        val mangaSequel = sampleMedia(2007, "Manga Sequel", type = "MANGA", status = "RELEASING")

        val parentA = sampleMedia(
            id = 16498,
            title = "Attack on Titan",
            status = "FINISHED",
            relations = listOf(
                "SEQUEL" to validSequel,
                "SEQUEL" to finishedSequel,
                "SEQUEL" to alreadyInListSequel,
                "SEQUEL" to blockedSequel,
                "ADAPTATION" to mangaSequel,
                "SIDE_STORY" to releasingSequel // SIDE_STORY ignored for new season alerts
            )
        )
        val parentB = sampleMedia(
            id = 154587,
            title = "Frieren",
            status = "FINISHED",
            relations = listOf(
                "SEQUEL" to releasingSequel,
                "SEQUEL" to alreadyNotifiedSequel,
                "SEQUEL" to validSequel // Duplicate across parents -> only notified once
            )
        )

        val announcements = NotificationLogic.findUnnotifiedSequels(
            parentMedia = listOf(parentA, parentB),
            existingWatchlistIds = setOf(16498, 154587, 2004),
            alreadyNotifiedSequelIds = setOf(2005)
        )

        assertEquals(listOf(2001, 2002), announcements.map { it.sequelAnilistId })
        assertEquals(listOf("Attack on Titan Final", "Frieren Season 2"), announcements.map { it.title })
    }

    @Test
    fun markWatchedNotificationAction_advancesRoomSkipsFillerAndMarksSyncDirty() = runBlocking {
        var now = 5_000L
        val dao = InMemoryTestWatchlistDao()
        val sampleEpisodes = listOf(
            Episode(1, "Ep 1", type = EpisodeType.CANON),
            Episode(2, "Ep 2 Filler", type = EpisodeType.FILLER),
            Episode(3, "Ep 3 Canon", type = EpisodeType.CANON)
        )
        val watchlistRepo = WatchlistRepository(
            dao = dao,
            coreGuideProvider = { id -> if (id == 777) sampleEpisodes else emptyList() },
            clock = {
                now += 1_000L
                now
            }
        )

        watchlistRepo.saveWatchlistItem(
            target = WatchlistTarget(
                anilistId = 777,
                title = "Test Anime",
                coverImageUrl = null,
                accentColor = 0xFFE45D25L,
                totalEpisodes = 12,
                guideEpisodes = sampleEpisodes
            ),
            status = WatchStatus.WATCHING,
            rating = null,
            episodeProgress = 1,
            skipFillerEnabled = true
        )
        val beforeEntry = dao.getEntry(777)!!
        dao.clearNeedsSyncIfUnchanged(777, beforeEntry.updatedAt)
        assertFalse(dao.getEntry(777)!!.needsSync)

        val result = MarkWatchedActionHandler.markEpisodeWatchedFromNotification(
            anilistId = 777,
            fallbackTitle = "Test Anime",
            notifiedEpisode = 2,
            skipFillerEnabled = true,
            dao = dao,
            watchlistRepository = watchlistRepo
        )
        assertNotNull(result)
        assertTrue(result is AdvanceResult.Success)
        result as AdvanceResult.Success
        assertEquals(3, result.markedEpisode)
        assertEquals(1, result.skippedCount)

        val updatedEntry = dao.getEntry(777)!!
        assertEquals(3, updatedEntry.currentEpisode)
        assertTrue(updatedEntry.updatedAt > beforeEntry.updatedAt)
        assertTrue(updatedEntry.needsSync)

        val watchedNums = dao.getWatchedEpisodes(777).map { it.episodeNumber }.toSet()
        assertEquals(setOf(1, 3), watchedNums)
    }
}
