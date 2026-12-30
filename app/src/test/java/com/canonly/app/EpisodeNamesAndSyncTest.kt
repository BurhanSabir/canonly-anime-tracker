package com.canonly.app

import com.canonly.app.data.ContentFilter
import com.canonly.app.data.anilist.AiringScheduleRepository
import com.canonly.app.data.anilist.AniListAiringScheduleDto
import com.canonly.app.data.anilist.AniListCoverImageDto
import com.canonly.app.data.anilist.AniListDataSource
import com.canonly.app.data.anilist.AniListMediaDto
import com.canonly.app.data.anilist.AniListSearchFilter
import com.canonly.app.data.anilist.AniListTextUtils
import com.canonly.app.data.anilist.AniListTitleDto
import com.canonly.app.data.jikan.EpisodeGuideRepository
import com.canonly.app.data.jikan.FillerOverridesStore
import com.canonly.app.data.jikan.JikanDataSource
import com.canonly.app.data.jikan.JikanEpisodePage
import com.canonly.app.data.jikan.JikanNetworkException
import com.canonly.app.data.sync.isOwnUnfinishedUpload
import com.canonly.app.data.watchlist.CloudWatchlistRecord
import com.canonly.app.data.watchlist.WatchlistDetailsRepair
import com.canonly.app.data.watchlist.WatchlistRepository
import com.canonly.app.data.watchlist.WatchlistTarget
import com.canonly.app.model.WatchStatus
import java.util.TimeZone
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The faults Burhan found on his phone on 30 December 2026. */
class EpisodeNamesAndSyncTest {
    private open class FakeAniList : AniListDataSource {
        override suspend fun searchOrTrending(query: String, filter: AniListSearchFilter): List<AniListMediaDto> = emptyList()
        override suspend fun fetchAnimeDetail(anilistId: Int): AniListMediaDto? = null
    }

    @Test
    fun episodeNamesComeFromTheStreamingTitles() {
        val names = AniListTextUtils.episodeNames(
            listOf("Episode 2 - That Day", "Episode 1 - To You, 2,000 Years From Now", "Trailer", null), totalEpisodes = 2
        )
        assertEquals(mapOf(1 to "To You, 2,000 Years From Now", 2 to "That Day"), names)
    }

    @Test
    fun namesWithNumbersFromAnotherSeasonAreNotUsed() {
        val titles = listOf("Episode 25 - Hidden Inventory", "Episode 26 - Hidden Inventory 2")
        assertTrue(AniListTextUtils.episodeNames(titles, totalEpisodes = 23).isEmpty())

        // AniList gives Tokyo Ghoul √A the names of the first season
        val firstSeason = listOf("Episode 1 - Tragedy", "Episode 2 - Incubation")
        assertTrue(AniListTextUtils.episodeNames(firstSeason, totalEpisodes = 2, hasPrequel = true).isEmpty())
        // Only some of the names: often those of another season
        assertTrue(AniListTextUtils.episodeNames(firstSeason, totalEpisodes = 12).isEmpty())
        assertEquals(2, AniListTextUtils.episodeNames(firstSeason, totalEpisodes = 12, isAiring = true).size)
        assertTrue(AniListTextUtils.isEpisodeNumberOnly("Episode #5"))
        assertFalse(AniListTextUtils.isEpisodeNumberOnly("Episode of Luffy"))
    }

    @Test
    fun ownUploadDoesNotStartAnotherUpload() {
        val own = CloudWatchlistRecord(
            1, "Naruto", null, 0L, 220, "WATCHING", 5, null, null, null, 10L, false, emptyList(), hasPendingWrites = true
        )
        assertTrue(isOwnUnfinishedUpload(listOf(own), isFirstMerge = false))
        assertFalse(isOwnUnfinishedUpload(listOf(own), isFirstMerge = true))
        assertFalse(isOwnUnfinishedUpload(listOf(own.copy(hasPendingWrites = false)), isFirstMerge = false))
    }

    @Test
    fun showWithoutCoverIsRepairedAndKeepsItsRating() = runBlocking {
        val dao = InMemoryTestWatchlistDao()
        val list = WatchlistRepository(dao)
        list.saveWatchlistItem(
            WatchlistTarget(16498, "Attack on Titan", null, 0xFF8E3426L, totalEpisodes = 94),
            WatchStatus.COMPLETED, rating = 10, episodeProgress = 94, skipFillerEnabled = false
        )
        val aniList = object : FakeAniList() {
            override suspend fun fetchMediaByIdsBatch(ids: List<Int>) = ids.map {
                AniListMediaDto(
                    id = it, title = AniListTitleDto(english = "Attack on Titan"), episodes = 25,
                    coverImage = AniListCoverImageDto(extraLarge = "https://covers.test/aot.jpg", color = "#8e3426")
                )
            }
        }

        WatchlistDetailsRepair(aniList, list, ContentFilter()).repair(listOf(16498))

        val entry = dao.getEntry(16498)!!
        assertEquals("https://covers.test/aot.jpg", entry.coverImageUrl)
        assertEquals(25, entry.totalEpisodes)
        assertEquals(25, entry.currentEpisode)
        assertEquals(10, entry.rating)
        assertEquals(WatchStatus.COMPLETED, entry.watchStatus)
        assertEquals(25, dao.getWatchedEpisodes(16498).size)
    }

    @Test
    fun aServiceThatDoesNotAnswerIsNotTheSameAsNoGuide() = runBlocking {
        val broken = object : JikanDataSource {
            override suspend fun fetchEpisodesPage(malId: Int, page: Int): JikanEpisodePage = throw JikanNetworkException("down")
        }
        val guides = EpisodeGuideRepository(InMemoryTestWatchlistDao(), broken, FillerOverridesStore(emptyMap()))

        guides.ensureGuideLoaded(269, malId = 269, format = "TV", knownTotalEpisodes = 366, durationMinutes = 24)

        val snapshot = guides.observeGuideSnapshot(269).first()
        assertTrue(snapshot.hasFailed)
        assertTrue(snapshot.episodes.isEmpty())
        assertFalse(snapshot.isInitialLoading)
    }

    @Test
    fun calendarLoadsMoreWeeksAndKeepsTheFirst() = runBlocking {
        val day = 86_400L
        val now = 1_800_000_000L
        val asked = mutableListOf<Long>()
        val aniList = object : FakeAniList() {
            override suspend fun fetchAiringSchedules(
                airingAtGreaterSeconds: Long,
                airingAtLesserSeconds: Long
            ): List<AniListAiringScheduleDto> {
                asked += (airingAtLesserSeconds - airingAtGreaterSeconds) / day
                return (0L until 30L).map { AniListAiringScheduleDto(it.toInt(), now + it * day, 1, AniListMediaDto(id = it.toInt() + 1)) }
            }
        }
        val calendar = AiringScheduleRepository(
            aniList, ContentFilter(), clock = { now * 1_000L }, timeZoneProvider = { TimeZone.getTimeZone("UTC") }
        )

        calendar.loadDays(14)
        assertEquals(14, calendar.state.value.daysLoaded)
        assertEquals(14, calendar.state.value.items.size)

        calendar.loadDays(21)
        assertEquals(21, calendar.state.value.items.distinctBy { it.scheduleId }.size)
        calendar.loadDays(99)
        assertEquals(AiringScheduleRepository.MAX_DAYS, calendar.state.value.daysLoaded)
        assertEquals("One request for each week", listOf(7L, 7L, 7L, 7L), asked)
    }
}
