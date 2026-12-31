package com.canonly.app

import androidx.compose.ui.graphics.Color
import com.canonly.app.model.Anime
import com.canonly.app.model.Episode
import com.canonly.app.model.EpisodeType
import com.canonly.app.model.NextAiringInfo
import com.canonly.app.ui.components.StoryMapPart
import com.canonly.app.ui.components.storyMapParts
import com.canonly.app.ui.components.upNextNote
import com.canonly.app.ui.components.watchPosition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpNextTextTest {
    private fun guide(size: Int, filler: Set<Int>, watchedTo: Int) = (1..size).map {
        Episode(
            number = it, title = "Ep $it", type = if (it in filler) EpisodeType.FILLER else EpisodeType.CANON,
            isWatched = it <= watchedTo && it !in filler
        )
    }

    private fun show(total: Int?, episodes: List<Episode> = emptyList(), current: Int = 0, nextToAir: Int? = null) = Anime(
        id = "anilist_1", title = "Show", monogram = "SHO", year = 2026, format = "TV", genres = emptyList(),
        accentColor = Color.Red, totalEpisodes = total ?: episodes.size, episodes = episodes, watchOrder = emptyList(),
        anilistId = 1, knownTotalEpisodes = total, currentEpisode = current,
        nextAiringEpisode = nextToAir?.let { NextAiringInfo(episode = it, timeUntilAiringSeconds = 7_200) }
    )

    @Test
    fun tellsHowFarToJump() {
        val naruto = show(220, guide(220, (143..219).toSet(), watchedTo = 141), current = 141)
        assertEquals("Then skip 77 filler episodes to reach 220.", naruto.upNextNote(skipFiller = true))
        assertEquals(141f / 220f, naruto.watchPosition(skipFiller = true), 0.001f)
        assertFalse(naruto.upNextNote(skipFiller = false).contains("skip"))
    }

    @Test
    fun saysWhenOnlyFillerIsLeft() {
        val note = show(10, guide(10, setOf(9, 10), watchedTo = 7), current = 7).upNextNote(skipFiller = true)
        assertEquals("This is the last story episode. The 2 filler episodes after it can be skipped.", note)
    }

    @Test
    fun doesNotPromiseAnEpisodeThatHasNotAired() {
        val note = show(12, guide(12, setOf(5, 6), watchedTo = 3), current = 3, nextToAir = 6).upNextNote(skipFiller = true)
        assertEquals("Then you can skip 2 filler episodes.", note)
    }

    @Test
    fun saysWhenTheNextEpisodeAirs() {
        val note = show(12, current = 4, nextToAir = 5).upNextNote(skipFiller = true)
        assertTrue(note, note.startsWith("You are up to date. Episode 5 airs in Japan in "))
        assertEquals("8 episodes left.", show(12, current = 4).upNextNote(skipFiller = true))
        assertEquals("You have watched it all.", show(12, current = 12).upNextNote(skipFiller = true))
        assertEquals(1f, show(12, current = 12).watchPosition(skipFiller = true), 0f)
    }

    @Test
    fun mapPartsKeepSingleEpisodes() {
        val parts = storyMapParts(guide(5, setOf(2, 3, 5), watchedTo = 0))
        assertEquals(
            listOf(StoryMapPart(0, 0, true), StoryMapPart(1, 2, false), StoryMapPart(3, 3, true), StoryMapPart(4, 4, false)),
            parts
        )
        assertTrue(storyMapParts(emptyList()).isEmpty())
    }

    @Test
    fun aRunningShowSaysHowMuchIsLeftToCatchUp() {
        val onePiece = show(null, current = 1100, nextToAir = 1157)
        assertEquals("56 episodes to catch up.", onePiece.upNextNote(skipFiller = true))
        assertEquals("One more and you are up to date.", show(null, current = 1155, nextToAir = 1157).upNextNote(skipFiller = true))
    }
}
