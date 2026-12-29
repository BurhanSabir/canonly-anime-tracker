package com.canonly.app

import com.canonly.app.data.AniListRepository
import com.canonly.app.data.ContentFilter
import com.canonly.app.data.SampleAnimeRepository
import com.canonly.app.data.SearchTitleHints
import com.canonly.app.data.anilist.AniListDataSource
import com.canonly.app.data.anilist.AniListMediaDto
import com.canonly.app.data.anilist.AniListSearchFilter
import com.canonly.app.data.anilist.AniListTitleDto
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PartialNameSearchTest {
    private val naruto = AniListMediaDto(id = 900001, idMal = 1, title = AniListTitleDto(english = "Naruto"), format = "TV")
    private val rare = AniListMediaDto(id = 900002, idMal = 2, title = AniListTitleDto(romaji = "Zorbania"), format = "TV")
    private val ecchi = AniListMediaDto(
        id = 900003, idMal = 3, title = AniListTitleDto(romaji = "Zorbania X"), format = "TV", genres = listOf("Ecchi")
    )

    /** Behaves like a whole-word search: a half-typed name finds nothing. */
    private inner class WholeWordSource : AniListDataSource {
        val queries = mutableListOf<String>()

        override suspend fun searchOrTrending(query: String, filter: AniListSearchFilter): List<AniListMediaDto> {
            queries += query
            return if (query == "Naruto") listOf(naruto) else emptyList()
        }

        override suspend fun fetchAnimeDetail(anilistId: Int): AniListMediaDto? = null

        override suspend fun fetchMediaByMalIdsBatch(
            malIds: List<Int>,
            onBatchCompleted: (processedIds: Int, totalIds: Int) -> Unit
        ): List<AniListMediaDto> = listOf(rare, ecchi).filter { it.idMal in malIds }
    }

    private fun repo(source: AniListDataSource) = AniListRepository(
        sampleRepository = SampleAnimeRepository(ContentFilter()),
        remoteDataSource = source,
        partialNameSearch = { listOf(3, 2) }
    )

    @Test
    fun halfTypedPopularNameFindsTheAnime() = runTest {
        val results = repo(WholeWordSource()).searchAnime("narut", AniListSearchFilter.ALL).getOrThrow()
        assertEquals(listOf("Naruto"), results.map { it.title })
    }

    @Test
    fun halfTypedRareNameUsesPartialSearchAndStillBlocksEcchi() = runTest {
        val results = repo(WholeWordSource()).searchAnime("zorb", AniListSearchFilter.ALL).getOrThrow()
        assertEquals(listOf("Zorbania"), results.map { it.title })
        val movies = repo(WholeWordSource()).searchAnime("zorb", AniListSearchFilter.MOVIE).getOrThrow()
        assertTrue(movies.isEmpty())
    }

    @Test
    fun fullNameDoesNotMakeExtraRequests() = runTest {
        val source = WholeWordSource()
        repo(source).searchAnime("Naruto", AniListSearchFilter.ALL).getOrThrow()
        assertEquals(listOf("Naruto"), source.queries)
    }

    @Test
    fun hintsCompleteTheTypedText() {
        assertEquals("Naruto", SearchTitleHints.complete("narut"))
        assertEquals("One Piece", SearchTitleHints.complete("one pi"))
        assertEquals("Attack on Titan", SearchTitleHints.complete("tita"))
        assertNull(SearchTitleHints.complete("qzx"))
    }

    @Test
    fun theShowWithExactlyThatNameComesFirst() {
        val found = listOf("Attack on Titan Season 2", "Attack on Titan: No Regrets", "Attack on Titan", "Titan")
        assertEquals(
            listOf("Attack on Titan", "Attack on Titan Season 2", "Attack on Titan: No Regrets", "Titan"),
            SearchTitleHints.bestFirst(" attack ON titan", found, { 0 }) { listOf(it) }
        )
        assertEquals(found, SearchTitleHints.bestFirst("", found, { 0 }) { listOf(it) })
    }

    @Test
    fun bestKnownShowComesBeforeOddOnes() {
        val popularity = mapOf(
            "Onigiri" to 10, "Demon Slayer -Kimetsu no Yaiba- The Movie: Mugen Train" to 300, "Demon Slayer: Kimetsu no Yaiba" to 900
        )
        assertEquals(
            listOf("Demon Slayer: Kimetsu no Yaiba", "Demon Slayer -Kimetsu no Yaiba- The Movie: Mugen Train", "Onigiri"),
            SearchTitleHints.bestFirst("demon sl", popularity.keys.toList(), popularity::getValue) { listOf(it) }
        )
        val byOtherName = listOf("Attack on Skytree" to 5, "Attack on Titan" to 1_000)
        assertEquals("Attack on Titan", SearchTitleHints.bestFirst("aot", byOtherName, { it.second }) { listOf(it.first) }.first().first)
    }
}
