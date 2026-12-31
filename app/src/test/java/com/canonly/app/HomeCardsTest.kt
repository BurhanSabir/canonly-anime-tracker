package com.canonly.app

import androidx.compose.ui.graphics.Color
import com.canonly.app.data.watchlist.ListEntryEntity
import com.canonly.app.model.AiringDay
import com.canonly.app.model.AiringEntry
import com.canonly.app.model.WatchStatus
import com.canonly.app.ui.screens.skipFillerSummary
import com.canonly.app.ui.viewmodel.homeAiringPicks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeCardsTest {
    private fun entry(id: Int) = AiringEntry(
        id = "e$id",
        animeId = "anilist_$id",
        title = "Anime $id",
        monogram = "A$id",
        accentColor = Color.Red,
        episodeNote = "Ep 1",
        reminderEnabled = false,
        anilistId = id
    )

    private fun day(id: String, entries: List<AiringEntry>) = AiringDay(
        id = id,
        shortDay = "MON",
        fullDay = "Monday",
        dateNumber = "1",
        isToday = false,
        entries = entries
    )

    @Test
    fun homeShowsMyShowsFirstThenTheBestKnownOnes() {
        fun airing(id: Int, popularity: Int, at: Long) = entry(id).copy(popularity = popularity, airingAtSeconds = at)
        val days = listOf(
            day("d1", emptyList()),
            day("d2", listOf(airing(9, 9_999, at = 50), airing(1, 10, 100), airing(2, 900, 110), airing(3, 5, 120))),
            day("d3", listOf(airing(4, 5_000, 200), airing(2, 900, 210)))
        )
        val mine = LIST_ENTRY.copy(anilistId = 3)

        val picks = homeAiringPicks(days, listOf(mine), nowSeconds = 60, limit = 3)

        // 9 has aired already, 1 is little known, and 2 is listed once although it airs twice
        assertEquals(listOf(3, 2, 4), picks.map { it.entry.anilistId })
        assertEquals("Mon", picks.first().whenLabel)
    }

    @Test
    fun skipFillerTextIsNotAboutOneAnime() {
        assertFalse(skipFillerSummary(0, 0).contains("Naruto"))
        assertTrue(skipFillerSummary(91, 34).contains("91 filler episodes"))
        assertTrue(skipFillerSummary(91, 34).contains("about 34 hours"))
    }

    private companion object {
        val LIST_ENTRY = ListEntryEntity(
            anilistId = 0,
            title = "Mine",
            coverImageUrl = null,
            accentColor = 0xFFE63946L,
            totalEpisodes = 12,
            status = WatchStatus.WATCHING.name,
            currentEpisode = 0,
            rating = null,
            startedAt = null,
            completedAt = null,
            updatedAt = 1L
        )
    }
}
