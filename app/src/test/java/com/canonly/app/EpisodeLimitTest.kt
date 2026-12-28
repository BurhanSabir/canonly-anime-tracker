package com.canonly.app

import androidx.compose.ui.graphics.Color
import com.canonly.app.data.watchlist.ListEntryEntity
import com.canonly.app.data.watchlist.WatchlistTarget
import com.canonly.app.data.watchlist.toWatchlistAnime
import com.canonly.app.data.watchlist.toWatchlistTarget
import com.canonly.app.model.Anime
import com.canonly.app.model.Episode
import com.canonly.app.model.EpisodeType
import com.canonly.app.model.NextAiringInfo
import com.canonly.app.model.WatchStatus
import com.canonly.app.model.findNextEpisodeNumber
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EpisodeLimitTest {
    private fun guide(size: Int, filler: Set<Int> = emptySet()) = (1..size).map {
        Episode(number = it, title = "Ep $it", type = if (it in filler) EpisodeType.FILLER else EpisodeType.CANON)
    }

    private fun show(total: Int?, nextToAir: Int?, episodes: List<Episode> = emptyList(), current: Int = 0) = Anime(
        id = "anilist_1", title = "Show", monogram = "SHO", year = 2026, format = "TV", genres = emptyList(),
        accentColor = Color.Red, totalEpisodes = total ?: episodes.size, episodes = episodes, watchOrder = emptyList(),
        anilistId = 1, knownTotalEpisodes = total, currentEpisode = current,
        nextAiringEpisode = nextToAir?.let { NextAiringInfo(episode = it) }
    )

    @Test
    fun ongoingShowWithAGuideIsNotTreatedAsFinished() {
        val target = show(total = null, nextToAir = 1157, episodes = guide(1100)).toWatchlistTarget()!!
        assertNull(target.totalEpisodes)
        assertEquals(1156, target.effectiveMaxEpisode)
        assertTrue(target.isLimitedByAiring)
    }

    @Test
    fun episodesThatHaveNotAiredCannotBeNext() {
        val season = show(total = 12, nextToAir = 5, current = 4)
        assertEquals(4, season.maxAiredEpisode)
        assertTrue(season.hasUnairedEpisodes)
        assertNull(season.nextEpisodeNumber(skipFiller = true))
        assertEquals(4, show(total = 12, nextToAir = 5, current = 3).nextEpisodeNumber(skipFiller = true))
        assertFalse(show(total = 12, nextToAir = null).hasUnairedEpisodes)
    }

    @Test
    fun newEpisodeAfterTheEndOfTheGuideCanBeWatched() {
        val next = findNextEpisodeNumber(
            guide = guide(10), isWatched = { true }, currentEpisode = 10, limit = 11, skipFiller = true
        )
        assertEquals(11, next)
    }

    @Test
    fun skipFillerJumpsOverFiller() {
        val episodes = guide(6, filler = setOf(3, 4))
        val next = findNextEpisodeNumber(episodes, { it.number <= 2 }, currentEpisode = 2, limit = 6, skipFiller = true)
        assertEquals(5, next)
    }

    @Test
    fun savedShowDropsGuideEpisodesFromLaterSeasons() {
        val entry = ListEntryEntity(
            anilistId = 16498, title = "Season 1", coverImageUrl = null, accentColor = 0xFF8B3227L, totalEpisodes = 25,
            status = WatchStatus.WATCHING.name, currentEpisode = 25, rating = null, startedAt = null, completedAt = null,
            updatedAt = 1L
        )
        val anime = entry.toWatchlistAnime(watchedEpisodeNumbers = (1..25).toSet(), guideEpisodes = guide(94))
        assertEquals(25, anime.episodes.size)
        assertNull(anime.nextEpisodeNumber(skipFiller = true))
    }

    @Test
    fun limitIsTheLowerOfTotalAndAired() {
        val target = WatchlistTarget(1, "Show", null, 0L, totalEpisodes = 12, maxAiredEpisode = 12)
        assertFalse(target.isLimitedByAiring)
        assertEquals(12, target.effectiveMaxEpisode)
    }
}
