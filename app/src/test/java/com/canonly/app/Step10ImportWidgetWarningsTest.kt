package com.canonly.app

import com.canonly.app.data.ContentFilter
import com.canonly.app.data.SampleAnimeRepository
import com.canonly.app.data.anilist.AniListCoverImageDto
import com.canonly.app.data.anilist.AniListDataSource
import com.canonly.app.data.anilist.AniListMediaDto
import com.canonly.app.data.anilist.AniListMediaListCollectionDto
import com.canonly.app.data.anilist.AniListMediaListEntryDto
import com.canonly.app.data.anilist.AniListMediaListGroupDto
import com.canonly.app.data.anilist.AniListMediaListOptionsDto
import com.canonly.app.data.anilist.AniListMediaListUserDto
import com.canonly.app.data.anilist.AniListPrivateListException
import com.canonly.app.data.anilist.AniListSearchFilter
import com.canonly.app.data.anilist.AniListTagDto
import com.canonly.app.data.anilist.AniListTitleDto
import com.canonly.app.data.anilist.ContentWarningsExtractor
import com.canonly.app.data.importing.MalExportEntry
import com.canonly.app.data.importing.MalXmlParser
import com.canonly.app.data.importing.WatchlistImportEngine
import com.canonly.app.data.watchlist.AdvanceResult
import com.canonly.app.data.watchlist.ListEntryEntity
import com.canonly.app.data.watchlist.WatchlistRepository
import com.canonly.app.data.watchlist.WatchlistTarget
import com.canonly.app.model.Episode
import com.canonly.app.model.EpisodeType
import com.canonly.app.model.WatchStatus
import com.canonly.app.widget.UpNextWidgetStateBuilder
import com.canonly.app.widget.WidgetMarkWatchedHandler
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream

class Step10ImportWidgetWarningsTest {

    private class FakeImportAniListDataSource : AniListDataSource {
        var userCollection: AniListMediaListCollectionDto? = null
        var userListException: Throwable? = null
        val malLookupMedia = mutableListOf<AniListMediaDto>()
        val capturedMalBatches = mutableListOf<List<Int>>()

        override suspend fun searchOrTrending(
            query: String,
            filter: AniListSearchFilter
        ): List<AniListMediaDto> = emptyList()

        override suspend fun fetchAnimeDetail(anilistId: Int): AniListMediaDto? = null

        override suspend fun fetchUserAnimeList(userName: String): AniListMediaListCollectionDto? {
            userListException?.let { throw it }
            return userCollection
        }

        override suspend fun fetchMediaByMalIdsBatch(
            malIds: List<Int>,
            onBatchCompleted: (processedIds: Int, totalIds: Int) -> Unit
        ): List<AniListMediaDto> {
            val chunks = malIds.distinct().chunked(50)
            capturedMalBatches.clear()
            capturedMalBatches.addAll(chunks)
            onBatchCompleted(malIds.distinct().size, malIds.distinct().size)
            val idSet = malIds.toSet()
            return malLookupMedia.filter { it.idMal in idSet }
        }
    }

    @Test
    fun malXmlParserReadsPlainXmlAndGzipExports() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <myanimelist>
              <anime>
                <series_animedb_id>20</series_animedb_id>
                <series_title>Naruto</series_title>
                <series_episodes>220</series_episodes>
                <my_watched_episodes>45</my_watched_episodes>
                <my_score>8</my_score>
                <my_status>Watching</my_status>
              </anime>
              <anime>
                <series_animedb_id>5114</series_animedb_id>
                <series_title>Fullmetal Alchemist: Brotherhood</series_title>
                <series_episodes>64</series_episodes>
                <my_watched_episodes>64</my_watched_episodes>
                <my_score>10</my_score>
                <my_status>Completed</my_status>
              </anime>
            </myanimelist>
        """.trimIndent()

        val plainParsed = MalXmlParser.parse(ByteArrayInputStream(xml.toByteArray()), "animelist.xml")
        assertEquals(2, plainParsed.size)
        assertEquals(20, plainParsed[0].malId)
        assertEquals("Naruto", plainParsed[0].title)
        assertEquals(220, plainParsed[0].totalEpisodes)
        assertEquals(45, plainParsed[0].watchedEpisodes)
        assertEquals(8, plainParsed[0].score)
        assertEquals("Watching", plainParsed[0].statusRaw)

        val gzipBytes = ByteArrayOutputStream().use { baos ->
            GZIPOutputStream(baos).use { gz -> gz.write(xml.toByteArray()) }
            baos.toByteArray()
        }
        val gzParsed = MalXmlParser.parse(ByteArrayInputStream(gzipBytes), "export.xml.gz")
        assertEquals(plainParsed, gzParsed)
    }

    @Test
    fun aniListImportMapsStatusesScoresEpisodesWithoutFillerSkippingAndSkipsExisting() = runBlocking {
        val dao = InMemoryTestWatchlistDao()
        var clockTick = 1_000L
        val watchlistRepo = WatchlistRepository(
            dao = dao,
            clock = {
                clockTick += 100L
                clockTick
            }
        )
        // Existing active anime in user's list (must NEVER be overwritten)
        watchlistRepo.saveWatchlistItem(
            target = WatchlistTarget(
                anilistId = 11061,
                title = "Hunter x Hunter",
                coverImageUrl = null,
                accentColor = 0xFF2A7A49L,
                totalEpisodes = 148
            ),
            status = WatchStatus.WATCHING,
            rating = 9,
            episodeProgress = 75,
            skipFillerEnabled = true
        )

        val remote = FakeImportAniListDataSource().apply {
            userCollection = AniListMediaListCollectionDto(
                user = AniListMediaListUserDto(
                    mediaListOptions = AniListMediaListOptionsDto(scoreFormat = "POINT_100")
                ),
                lists = listOf(
                    AniListMediaListGroupDto(
                        status = "CURRENT",
                        entries = listOf(
                            // Already in list -> should NOT overwrite ep 75 / rating 9
                            AniListMediaListEntryDto(
                                status = "COMPLETED",
                                score = 40.0,
                                progress = 148,
                                media = AniListMediaDto(
                                    id = 11061,
                                    title = AniListTitleDto(english = "Hunter x Hunter"),
                                    episodes = 148
                                )
                            ),
                            // Naruto: should create watched episodes 1..30 unconditionally (no filler skipping)
                            AniListMediaListEntryDto(
                                status = "CURRENT",
                                score = 85.0,
                                progress = 30,
                                media = AniListMediaDto(
                                    id = 20,
                                    idMal = 20,
                                    title = AniListTitleDto(english = "Naruto"),
                                    coverImage = AniListCoverImageDto(color = "#EB7824"),
                                    episodes = 220,
                                    genres = listOf("Action", "Adventure")
                                )
                            ),
                            // Ecchi blocked -> Not supported in Canonly
                            AniListMediaListEntryDto(
                                status = "PLANNING",
                                score = 0.0,
                                progress = 0,
                                media = AniListMediaDto(
                                    id = 99901,
                                    title = AniListTitleDto(english = "Blocked Ecchi Show"),
                                    isAdult = false,
                                    genres = listOf("Comedy", "Ecchi")
                                )
                            )
                        )
                    ),
                    AniListMediaListGroupDto(
                        status = "DROPPED",
                        entries = listOf(
                            AniListMediaListEntryDto(
                                status = "DROPPED",
                                score = 50.0,
                                progress = 3,
                                media = AniListMediaDto(
                                    id = 5114,
                                    idMal = 5114,
                                    title = AniListTitleDto(english = "Fullmetal Alchemist: Brotherhood"),
                                    episodes = 64,
                                    genres = listOf("Action")
                                )
                            )
                        )
                    )
                )
            )
        }

        val engine = WatchlistImportEngine(
            remoteDataSource = remote,
            watchlistRepository = watchlistRepo,
            contentFilter = ContentFilter()
        )
        val progressEvents = mutableListOf<Pair<Int, Int>>()
        val summary = engine.importFromAniList("sample_user") { processed, total ->
            progressEvents += processed to total
        }

        assertEquals(2, summary.importedCount)
        assertEquals(1, summary.alreadyInListCount)
        assertEquals(1, summary.notSupportedCount)
        assertEquals(0, summary.notFoundCount)
        assertEquals(
            "Imported 2 \u00B7 Already in list 1 \u00B7 Not supported in Canonly 1 \u00B7 Not found 0",
            summary.formatMessage()
        )

        // Existing entry untouched
        val hxh = dao.getEntry(11061)!!
        assertEquals(WatchStatus.WATCHING, hxh.watchStatus)
        assertEquals(75, hxh.currentEpisode)
        assertEquals(9, hxh.rating)

        // Imported Naruto: rating 85/100 -> 9, needsSync = true, watched rows 1..30 (including episode 26 filler!)
        val naruto = dao.getEntry(20)!!
        assertEquals(WatchStatus.WATCHING, naruto.watchStatus)
        assertEquals(9, naruto.rating)
        assertEquals(30, naruto.currentEpisode)
        assertTrue(naruto.needsSync)
        assertEquals((1..30).toList(), dao.getWatchedEpisodes(20).map { it.episodeNumber })

        // Imported Dropped show
        val fma = dao.getEntry(5114)!!
        assertEquals(WatchStatus.DROPPED, fma.watchStatus)
        assertEquals(5, fma.rating)
        assertTrue(fma.needsSync)
        assertEquals(listOf(1, 2, 3), dao.getWatchedEpisodes(5114).map { it.episodeNumber })
        assertTrue(progressEvents.last() == (4 to 4))
    }

    @Test
    fun malImportBatchesBy50IdsAndCountsNotFoundAndBlocked() = runBlocking {
        val dao = InMemoryTestWatchlistDao()
        val watchlistRepo = WatchlistRepository(dao = dao)
        val remote = FakeImportAniListDataSource().apply {
            malLookupMedia += AniListMediaDto(
                id = 16498,
                idMal = 16498,
                title = AniListTitleDto(english = "Attack on Titan"),
                episodes = 25,
                genres = listOf("Action")
            )
            malLookupMedia += AniListMediaDto(
                id = 8888,
                idMal = 8888,
                title = AniListTitleDto(english = "Adult Entry"),
                isAdult = true,
                genres = listOf("Action")
            )
        }

        val malEntries = (1..55).map { idx ->
            when (idx) {
                1 -> MalExportEntry(16498, "Attack on Titan", 25, 25, 10, "Completed")
                2 -> MalExportEntry(8888, "Adult Entry", 12, 5, 7, "Watching")
                else -> MalExportEntry(70000 + idx, "Missing $idx", 12, 0, 0, "Plan to Watch")
            }
        }

        val engine = WatchlistImportEngine(
            remoteDataSource = remote,
            watchlistRepository = watchlistRepo,
            contentFilter = ContentFilter()
        )
        val summary = engine.importFromMalEntries(malEntries)

        // Batched in chunks of 50 + 5
        assertEquals(listOf(50, 5), remote.capturedMalBatches.map { it.size })
        assertEquals(1, summary.importedCount)
        assertEquals(0, summary.alreadyInListCount)
        assertEquals(1, summary.notSupportedCount)
        assertEquals(53, summary.notFoundCount)
        assertTrue(dao.getEntry(16498)?.needsSync == true)
        assertEquals((1..25).toList(), dao.getWatchedEpisodes(16498).map { it.episodeNumber })
        assertNull(dao.getEntry(8888))
    }

    @Test
    fun aniListScoreFormatConversionsAndPrivateErrorWorkCorrectly() {
        assertEquals(10, WatchlistImportEngine.normalizeAniListScore(100.0, "POINT_100"))
        assertEquals(8, WatchlistImportEngine.normalizeAniListScore(7.6, "POINT_10_DECIMAL"))
        assertEquals(8, WatchlistImportEngine.normalizeAniListScore(4.0, "POINT_5"))
        assertEquals(10, WatchlistImportEngine.normalizeAniListScore(3.0, "POINT_3"))
        assertNull(WatchlistImportEngine.normalizeAniListScore(0.0, "POINT_100"))

        val dao = InMemoryTestWatchlistDao()
        val repo = WatchlistRepository(dao = dao)
        val remote = FakeImportAniListDataSource().apply {
            userListException = AniListPrivateListException()
        }
        val engine = WatchlistImportEngine(remote, repo, ContentFilter())
        try {
            runBlocking { engine.importFromAniList("private_user") }
            fail("Expected AniListPrivateListException")
        } catch (expected: AniListPrivateListException) {
            assertEquals("Make your AniList list public, then try again", expected.message)
        }
    }

    @Test
    fun widgetStateSelectsHeroPlusNextTwoAndMarkWatchedAutoCompletesLastEpisode() = runBlocking {
        val dao = InMemoryTestWatchlistDao()
        var now = 10_000L
        val watchlistRepo = WatchlistRepository(
            dao = dao,
            clock = {
                now += 100L
                now
            }
        )

        // Empty state
        val emptyState = UpNextWidgetStateBuilder.load(dao, skipFillerEnabled = true) { emptyList() }
        assertTrue(emptyState.isEmpty)

        // Seed 3 Watching anime (most recent updatedAt is hero)
        watchlistRepo.saveWatchlistItem(
            target = WatchlistTarget(1, "Show A", null, 0xFF2A7A49L, totalEpisodes = 12),
            status = WatchStatus.WATCHING,
            rating = null,
            episodeProgress = 2,
            skipFillerEnabled = true
        )
        watchlistRepo.saveWatchlistItem(
            target = WatchlistTarget(2, "Show B", null, 0xFFEB7824L, totalEpisodes = 24),
            status = WatchStatus.WATCHING,
            rating = null,
            episodeProgress = 5,
            skipFillerEnabled = true
        )
        watchlistRepo.saveWatchlistItem(
            target = WatchlistTarget(3, "Final Show", null, 0xFF4B3D8FL, totalEpisodes = 12),
            status = WatchStatus.WATCHING,
            rating = null,
            episodeProgress = 11,
            skipFillerEnabled = true
        )

        val loaded = UpNextWidgetStateBuilder.load(
            dao = dao,
            skipFillerEnabled = false
        ) { id ->
            if (id == 3) {
                listOf(
                    Episode(11, "Ep 11", type = EpisodeType.CANON, isWatched = true),
                    Episode(12, "Ep 12", type = EpisodeType.FILLER, isWatched = false)
                )
            } else emptyList()
        }

        assertFalse(loaded.isEmpty)
        val hero = loaded.hero!!
        assertEquals(3, hero.anilistId)
        assertEquals(12, hero.nextEpisodeNumber)
        assertEquals("Filler", hero.episodeBadgeLabel)
        assertEquals(listOf(2, 1), loaded.nextTwo.map { it.anilistId })

        // Tapping Mark watched on widget finishes episode 12 -> automatically marks Show 3 Completed
        val advanceResult = WidgetMarkWatchedHandler.markNextWatched(
            anilistId = 3,
            skipFillerEnabled = false,
            dao = dao,
            watchlistRepository = watchlistRepo
        )
        assertTrue(advanceResult is AdvanceResult.Success)
        val completedEntry = dao.getEntry(3)!!
        assertEquals(WatchStatus.COMPLETED, completedEntry.watchStatus)
        assertEquals(12, completedEntry.currentEpisode)
        assertNotNull(completedEntry.completedAt)
    }

    @Test
    fun contentWarningsExtractorFiltersSpoilersThresholdAndAllowlist() {
        val tags = listOf(
            AniListTagDto(name = "Gore", rank = 85, isMediaSpoiler = false),
            AniListTagDto(name = "Torture", rank = 60, isMediaSpoiler = false),
            AniListTagDto(name = "Suicide", rank = 90, isMediaSpoiler = true), // spoiler -> excluded
            AniListTagDto(name = "Cannibalism", rank = 59, isMediaSpoiler = false), // rank < 60 -> excluded
            AniListTagDto(name = "Psychological", rank = 95, isMediaSpoiler = false), // not in allowlist
            AniListTagDto(name = "Self-Harm", rank = 72, isMediaSpoiler = false)
        )

        val warnings = ContentWarningsExtractor.extract(tags)
        assertEquals(listOf("Gore", "Torture", "Self-Harm"), warnings)
    }
}
