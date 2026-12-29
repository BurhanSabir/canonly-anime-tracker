package com.canonly.app

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.canonly.app.model.Anime
import com.canonly.app.model.NextAiringInfo
import com.canonly.app.ui.components.headline
import com.canonly.app.ui.components.rollMillis
import com.canonly.app.ui.components.shortCountdown
import com.canonly.app.ui.screens.deckOrder
import com.canonly.app.ui.theme.LightCanonlyColors
import com.canonly.app.ui.theme.NightCanonlyColors
import com.canonly.app.ui.theme.vividOn
import com.canonly.app.ui.theme.withAccent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HomeDeckTest {
    private fun show(total: Int?, current: Int, nextToAir: Int? = null, format: String = "TV") = Anime(
        id = "anilist_1", title = "Show", monogram = "SHO", year = 2026, format = format, genres = emptyList(),
        accentColor = Color.Red, totalEpisodes = total ?: 0, episodes = emptyList(), watchOrder = emptyList(),
        anilistId = 1, knownTotalEpisodes = total, currentEpisode = current,
        nextAiringEpisode = nextToAir?.let { NextAiringInfo(episode = it, timeUntilAiringSeconds = 190_800) }
    )

    @Test
    fun theDeckDoesNotMoveUnderYourThumb() {
        // Marking C makes it the most recent, but it must stay where the user sees it
        assertEquals(listOf("a", "b", "c"), deckOrder(listOf("a", "b", "c"), listOf("c", "a", "b")))
        assertEquals(listOf("new", "a", "c"), deckOrder(listOf("a", "b", "c"), listOf("new", "c", "a")))
        assertEquals(listOf("x", "y"), deckOrder(emptyList(), listOf("x", "y")))
    }

    @Test
    fun bigTextSaysWhatIsNext() {
        val watching = show(148, current = 75).headline(skipFiller = true)
        assertEquals(76, watching.number)
        assertEquals("of 148", watching.side)
        val waiting = show(12, current = 4, nextToAir = 5).headline(skipFiller = true)
        assertEquals("Episode 5 airs in Japan in", waiting.label)
        assertEquals("2d 5h", waiting.text)
        assertEquals("All watched", show(12, current = 12).headline(skipFiller = true).label)
        assertEquals("Movie", show(1, current = 0, format = "Movie").headline(skipFiller = true).text)
    }

    @Test
    fun countdownIsShort() {
        assertEquals("3h 20m", shortCountdown(12_000))
        assertEquals("12m", shortCountdown(720))
        assertEquals("Now", shortCountdown(-5))
        assertEquals("Soon", shortCountdown(null))
        assertTrue(rollMillis(78) in 900..1_100 && rollMillis(1) < 300)
    }

    /** Every cover colour must stay readable: 3:1 for shapes on the page, 4.5:1 for button text. */
    @Test
    fun everyCoverColourIsReadable() {
        fun contrast(a: Color, b: Color): Float {
            val (dark, light) = listOf(a.luminance(), b.luminance()).sorted()
            return (light + 0.05f) / (dark + 0.05f)
        }
        for (hue in 0 until 360 step 15) for (saturation in listOf(0f, 0.2f, 0.6f, 1f)) for (value in listOf(0.1f, 0.5f, 1f)) {
            val cover = Color.hsv(hue.toFloat(), saturation, value)
            for (base in listOf(NightCanonlyColors, LightCanonlyColors)) {
                val colors = base.withAccent(cover)
                val name = "hue $hue saturation $saturation value $value night ${base.isNight}"
                assertTrue(name, contrast(colors.primary, base.background) >= 3f)
                assertTrue("$name button", contrast(colors.primary, colors.onPrimary) >= 4.5f)
            }
            assertTrue(contrast(cover.vividOn(isNight = true), Color.Black) >= 4.5f)
        }
    }
}
