package com.canonly.app

import com.canonly.app.data.AiredEpisodes
import com.canonly.app.data.NextAiring
import com.canonly.app.data.NextAiringStore
import com.canonly.app.data.anilist.AniListDataSource
import com.canonly.app.data.anilist.AniListMediaDto
import com.canonly.app.data.anilist.AniListNextAiringEpisodeDto
import com.canonly.app.data.watchlist.AdvanceResult
import com.canonly.app.data.watchlist.ListEntryEntity
import com.canonly.app.data.watchlist.WatchlistRepository
import com.canonly.app.data.watchlist.WatchlistTarget
import com.canonly.app.model.Episode
import com.canonly.app.model.EpisodeType
import com.canonly.app.model.WatchStatus
import com.canonly.app.widget.UpNextWidgetStateBuilder
import com.canonly.app.widget.WidgetMarkWatchedHandler
import java.io.IOException
import java.lang.reflect.Proxy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The widget must not offer or mark an episode that has not aired, also while the phone is offline. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AiredEpisodesTest {

    private class Store(var records: Map<Int, NextAiring> = emptyMap()) : NextAiringStore {
        override suspend fun read() = records
        override suspend fun save(records: Map<Int, NextAiring>) {
            this.records = records
        }
    }

    private class Service(
        private val base: AniListDataSource = notUsed(),
        var answer: (List<Int>) -> List<AniListMediaDto>
    ) : AniListDataSource by base {
        val asked = mutableListOf<List<Int>>()
        override suspend fun fetchNextAiringBatch(ids: List<Int>): List<AniListMediaDto> {
            asked += ids
            return answer(ids)
        }
    }

    private var now = 1_000_000L

    private fun media(id: Int, episode: Int?, airingAt: Long? = null, status: String = "RELEASING") = AniListMediaDto(
        id = id, status = status, nextAiringEpisode = episode?.let { AniListNextAiringEpisodeDto(episode = it, airingAt = airingAt) }
    )

    @Test
    fun countsAnEpisodeOnlyAfterItsAirTime() = runTest {
        val service = Service { listOf(media(1, episode = 6, airingAt = now + 3_600)) }
        val aired = AiredEpisodes(Store(), service) { now }

        assertEquals(mapOf(1 to 5), aired.lastAired(listOf(1)))
        assertEquals(mapOf(1 to 5), aired.lastAired(listOf(1)))
        assertEquals("one question is enough", 1, service.asked.size)

        now += 3_600
        service.answer = { throw IOException("offline") }
        assertEquals("the stored air time also works offline", mapOf(1 to 6), aired.lastAired(listOf(1)))
    }

    @Test
    fun finishedAndUnreleasedShows() = runTest {
        val service = Service { listOf(media(1, null, status = "FINISHED"), media(2, null, status = "NOT_YET_RELEASED")) }
        val aired = AiredEpisodes(Store(), service) { now }

        assertEquals("no limit for a finished show, nothing out for a new one", mapOf(2 to 0), aired.lastAired(listOf(1, 2)))
    }

    @Test
    fun asksAgainAfterADayAndKeepsWhatItKnowsWhenOffline() = runTest {
        val store = Store(mapOf(1 to NextAiring(episode = 4, airingAtSeconds = now + 500_000, checkedAtSeconds = now)))
        val service = Service { throw IOException("offline") }
        val aired = AiredEpisodes(store, service) { now }

        assertEquals(mapOf(1 to 3), aired.lastAired(listOf(1)))
        assertEquals(0, service.asked.size)
        now += 90_000
        assertEquals(mapOf(1 to 3), aired.lastAired(listOf(1)))
        assertEquals(1, service.asked.size)
        assertTrue("never checked and offline: no limit is known", aired.lastAired(listOf(9)).isEmpty())
    }

    @Test
    fun widgetStopsAtTheLastAiredEpisode() = runTest {
        val dao = InMemoryTestWatchlistDao()
        val repository = WatchlistRepository(dao)
        repository.saveWatchlistItem(
            target = WatchlistTarget(1, "Airing show", null, 0xFF2A7A49L, totalEpisodes = 12),
            status = WatchStatus.WATCHING, rating = null, episodeProgress = 4, skipFillerEnabled = true
        )
        suspend fun entry(): ListEntryEntity = dao.getEntry(1)!!
        suspend fun mark() = WidgetMarkWatchedHandler.markNextWatched(
            anilistId = 1, skipFillerEnabled = true, dao = dao, watchlistRepository = repository, lastAired = 5
        )
        val guide = (1..12).map { Episode(it, "Episode $it", type = EpisodeType.CANON) }

        suspend fun next(guide: List<Episode>) = UpNextWidgetStateBuilder.buildItem(
            entry(), dao.getWatchedEpisodes(1).mapTo(HashSet()) { it.episodeNumber }, guide, skipFillerEnabled = true, lastAired = 5
        ).nextEpisodeNumber

        assertEquals(5, next(guide))
        assertTrue(mark() is AdvanceResult.Success)
        assertNull("episode 6 is not out yet", next(guide))
        assertNull("the same without a filler guide", next(emptyList()))

        repeat(10) { mark() }
        assertEquals(5, entry().currentEpisode)
        assertEquals("an airing show must not become Completed", WatchStatus.WATCHING, entry().watchStatus)
    }

    private companion object {
        fun notUsed(): AniListDataSource = Proxy.newProxyInstance(
            AniListDataSource::class.java.classLoader, arrayOf(AniListDataSource::class.java)
        ) { _, method, _ -> error("${method.name} is not used here") } as AniListDataSource
    }
}
