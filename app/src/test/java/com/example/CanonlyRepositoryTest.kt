package com.example

import com.example.data.ContentFilter
import com.example.data.SampleAnimeRepository
import com.example.model.Anime
import com.example.model.WatchOrderKind
import com.example.ui.theme.AnimeAccentColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CanonlyRepositoryTest {

    @Test
    fun contentFilter_blocksAdultAndEcchi() {
        val filter = ContentFilter()
        val safeShow = Anime(
            id = "safe",
            title = "Safe Show",
            monogram = "SAFE",
            year = 2024,
            format = "TV",
            genres = listOf("Action", "Adventure"),
            isAdult = false,
            accentColor = AnimeAccentColors.HunterXHunter,
            totalEpisodes = 12,
            episodes = emptyList(),
            watchOrder = emptyList()
        )
        val ecchiShow = safeShow.copy(id = "ecchi", genres = listOf("Comedy", "Ecchi"))
        val hentaiShow = safeShow.copy(id = "hentai", isAdult = true)

        val filtered = filter.filterAnimeList(listOf(safeShow, ecchiShow, hentaiShow))
        assertEquals(1, filtered.size)
        assertEquals("safe", filtered.first().id)
        assertFalse(filter.isAllowed(ecchiShow))
        assertFalse(filter.isAllowed(hentaiShow))
    }

    @Test
    fun sampleRepository_containsAllSixCoreAnimeAndAccurateFillerCounts() {
        val repo = SampleAnimeRepository(ContentFilter())
        val catalog = repo.animeCatalog.value

        val expectedCoreIds = setOf(
            "naruto",
            "one_piece",
            "hunter_x_hunter",
            "attack_on_titan",
            "fma_brotherhood",
            "jujutsu_kaisen"
        )
        val catalogIds = catalog.map { it.id }.toSet()
        assertTrue(catalogIds.containsAll(expectedCoreIds))
        assertFalse(catalogIds.contains("blocked_ecchi_sample"))

        val naruto = catalog.first { it.id == "naruto" }
        assertEquals(220, naruto.totalEpisodes)
        assertEquals(129, naruto.canonCount)
        assertEquals(91, naruto.skippableCount)

        val aot = catalog.first { it.id == "attack_on_titan" }
        val mainSteps = aot.watchOrder.filter { it.kind == WatchOrderKind.MAIN }
        assertEquals(7, mainSteps.size)
        assertEquals(2, mainSteps.count { it.isCompleted })
    }

    @Test
    fun sampleRepository_togglesPreferencesAndMarksEpisodes() {
        val repo = SampleAnimeRepository(ContentFilter())
        assertFalse(repo.preferences.value.isNightMode)
        repo.toggleNightMode()
        assertTrue(repo.preferences.value.isNightMode)

        val beforeWatched = repo.animeCatalog.value.first { it.id == "hunter_x_hunter" }.watchedCount
        repo.markNextEpisodeWatched("hunter_x_hunter")
        val afterWatched = repo.animeCatalog.value.first { it.id == "hunter_x_hunter" }.watchedCount
        assertEquals(beforeWatched + 1, afterWatched)
    }
}
