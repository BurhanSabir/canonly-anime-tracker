package com.canonly.app

import com.canonly.app.data.AppPreferencesStore
import com.canonly.app.data.ContentFilter
import com.canonly.app.data.SampleAnimeRepository
import com.canonly.app.model.Anime
import com.canonly.app.model.AppPreferences
import com.canonly.app.model.WatchOrderKind
import com.canonly.app.ui.theme.AnimeAccentColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CanonlyRepositoryTest {

    private class FakePreferencesStore(
        initial: AppPreferences = AppPreferences()
    ) : AppPreferencesStore {
        val state = MutableStateFlow(initial)
        var saveCount = 0
        override val preferencesFlow: Flow<AppPreferences> = state
        override suspend fun save(preferences: AppPreferences) {
            saveCount++
            state.value = preferences
        }
    }

    @Test
    fun contentFilter_alwaysBlocksAdultAndEcchi() {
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
    fun sampleRepository_containsSixCoreAnimeAndFrierenAndHaikyuu() {
        val repo = SampleAnimeRepository(ContentFilter())
        val catalog = repo.animeCatalog.value
        val catalogIds = catalog.map { it.id }.toSet()

        val expectedIds = setOf(
            "naruto",
            "one_piece",
            "hunter_x_hunter",
            "attack_on_titan",
            "fma_brotherhood",
            "jujutsu_kaisen",
            "frieren",
            "haikyuu"
        )
        assertTrue(catalogIds.containsAll(expectedIds))
        assertFalse(catalogIds.contains("ranma_s3"))
        assertFalse(catalogIds.contains("yozakura_s2"))
        assertFalse(catalogIds.contains("blocked_ecchi_sample"))

        val sundayTitles = repo.airingWeek.value
            .first { it.id == "sun" }
            .entries
            .map { it.title }
        assertTrue(sundayTitles.contains("Frieren: Beyond Journey's End"))
        assertTrue(sundayTitles.contains("Haikyuu!!"))

        val aot = catalog.first { it.id == "attack_on_titan" }
        val mainSteps = aot.watchOrder.filter { it.kind == WatchOrderKind.MAIN }
        assertEquals(7, mainSteps.size)
        assertEquals(2, mainSteps.count { it.isCompleted })

        assertTrue(catalog.all { it.monogram.length <= 3 })
        assertTrue(
            repo.airingWeek.value.flatMap { it.entries }.all { it.monogram.length <= 3 }
        )
    }

    @Test
    fun sampleRepository_defaultsHideTitlesOnAndPersistsPreferences() = runBlocking {
        val store = FakePreferencesStore(
            AppPreferences(isNightMode = true, skipFillerEnabled = false, hideEpisodeTitles = true)
        )
        val repo = SampleAnimeRepository(ContentFilter(), store)
        delay(50)

        assertTrue(repo.preferences.value.isNightMode)
        assertFalse(repo.preferences.value.skipFillerEnabled)
        assertTrue(repo.preferences.value.hideEpisodeTitles)

        repo.toggleHideEpisodeTitles()
        delay(50)
        assertFalse(store.state.value.hideEpisodeTitles)
        assertTrue(store.saveCount >= 1)

        // Fresh default AppPreferences has hideEpisodeTitles = true
        assertTrue(AppPreferences().hideEpisodeTitles)
    }
}
