package com.canonly.app

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.canonly.app.data.AnimeRepository
import com.canonly.app.data.ContentFilter
import com.canonly.app.data.SampleAnimeRepository
import com.canonly.app.data.anilist.AniListDataSource
import com.canonly.app.data.anilist.AniListMediaDto
import com.canonly.app.data.anilist.AniListSearchFilter
import com.canonly.app.data.anilist.AniListTitleDto
import com.canonly.app.data.importing.MalExportEntry
import com.canonly.app.data.importing.WatchlistImportEngine
import com.canonly.app.data.jikan.EpisodeGuideRepository
import com.canonly.app.data.jikan.JikanDataSource
import com.canonly.app.data.jikan.JikanEpisodePage
import com.canonly.app.data.watchlist.CanonlyDatabase
import com.canonly.app.data.watchlist.CloudWatchlistRecord
import com.canonly.app.data.watchlist.EpisodeGuideEntity
import com.canonly.app.data.watchlist.ListEntryEntity
import com.canonly.app.data.watchlist.ListEntryWithEpisodes
import com.canonly.app.data.watchlist.MAX_IDS_PER_QUERY
import com.canonly.app.data.watchlist.WatchedEpisodeEntity
import com.canonly.app.data.watchlist.WatchlistDao
import com.canonly.app.data.watchlist.WatchlistRepository
import com.canonly.app.data.watchlist.WatchlistStats
import com.canonly.app.model.Anime
import com.canonly.app.model.WatchStatus
import com.canonly.app.ui.viewmodel.AnimeDetailViewModel
import com.canonly.app.ui.viewmodel.HomeViewModel
import com.canonly.app.ui.viewmodel.MyListTab
import com.canonly.app.ui.viewmodel.MyListViewModel
import com.canonly.app.ui.viewmodel.ProfileViewModel
import java.io.File
import java.io.IOException
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Proxy
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A user with 500 shows and about 23,000 watched episodes, on a real database. It counts how much the
 * phone has to read for one small change, because that is what makes an app slow as a list grows.
 * The numbers are written to `build/big-list.txt`. Times are from the build machine, not from a phone.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BigListTest {

    private val rowsRead = AtomicInteger()
    private val queries = AtomicInteger()
    private val mainThread = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var db: CanonlyDatabase
    private lateinit var dao: WatchlistDao
    private lateinit var watchlist: WatchlistRepository
    private lateinit var guides: EpisodeGuideRepository

    /** No internet, so only the phone's own work is measured. */
    private val offline = object : AnimeRepository by SampleAnimeRepository(ContentFilter()) {
        override fun observeAnime(animeId: String): Flow<Anime?> = flowOf(null)
        override suspend fun fetchAnimeDetail(animeId: String): Result<Anime?> = Result.failure(IOException("offline"))
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(mainThread)
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), CanonlyDatabase::class.java)
            .setQueryCallback({ sql, _ -> if (sql.trimStart().startsWith("SELECT")) queries.incrementAndGet() }, Runnable::run)
            .build()
        dao = countingRows(db.watchlistDao())
        guides = EpisodeGuideRepository(
            dao = dao,
            jikanDataSource = object : JikanDataSource {
                override suspend fun fetchEpisodesPage(malId: Int, page: Int) =
                    JikanEpisodePage(page, false, page, emptyList())
            }
        )
        // Built as in the app, where all screens share one query for the list
        watchlist = WatchlistRepository(dao, episodeGuideProvider = guides::getMergedGuideEpisodes, sharingScope = appScope)
    }

    @After
    fun tearDown() {
        appScope.cancel()
        db.close()
        Dispatchers.resetMain()
        mainThread.close()
    }

    @Test
    fun oneSmallChangeStaysSmallInABigList() = runBlocking {
        fillList()
        val home = HomeViewModel(offline, watchlist, ContentFilter(), episodeGuideRepository = guides, computeContext = Dispatchers.Default)
        measureMarking("Home", home.uiState, { it.heroAnime?.currentEpisode }, maxRows = 2_000) {
            home.markNextEpisodeWatched(home.uiState.value.heroAnime!!)
        }

        val myList = MyListViewModel(offline, watchlist, ContentFilter(), guides, Dispatchers.Default)
        measureMarking("My list, Watching", myList.uiState, { it.shows.firstOrNull()?.currentEpisode }, maxRows = 2_000) {
            myList.markNextEpisodeWatched(myList.uiState.value.shows.first())
        }
        myList.selectTab(MyListTab.COMPLETED)
        var rating = 1
        measureMarking("My list, Completed", myList.uiState, { state -> state.shows.takeIf { it.size == COMPLETED }?.sumOf { it.userRating ?: 0 } }, maxRows = 1_000) {
            watchlist.updateRating(FIRST_ID + WATCHING, ++rating)
        }

        val detail = AnimeDetailViewModel("anilist_$FIRST_ID", offline, watchlist, episodeGuideRepository = guides, computeContext = Dispatchers.Default)
        measureMarking("Show page", detail.uiState, { it.anime?.takeIf { anime -> anime.hasFillerGuide }?.currentEpisode }, maxRows = 1_000) {
            detail.markNextEpisodeWatched()
        }

        val profile = ProfileViewModel(offline, watchlist)
        measureMarking("Profile", profile.uiState, { it.totalEpisodesWatched.takeIf { count -> count > 0 } }, maxRows = 1_000) {
            watchlist.advanceOneEpisode(home.uiState.value.heroAnime!!.let(::targetOf), skipFillerEnabled = true)
        }
    }

    @Test
    fun aBigBackupArrivesInOneGo() = runBlocking {
        val home = HomeViewModel(offline, watchlist, ContentFilter(), episodeGuideRepository = guides, computeContext = Dispatchers.Default)
        val updates = AtomicInteger()
        val job = launch(Dispatchers.Default) { home.uiState.collect { updates.incrementAndGet() } }
        delay(500)
        startCounting()
        updates.set(0)
        val started = System.nanoTime()
        watchlist.applyCloudSnapshot(cloudList(), markLocalOnlyForUpload = true)
        val saved = millisSince(started)
        waitUntilQuiet()
        report("First backup download", "saved in $saved ms, Home drawn ${updates.get()} times")
        assertEquals(WATCHING - 1, home.uiState.value.secondaryWatching.size)
        assertTrue("Home was drawn ${updates.get()} times", updates.get() <= 10)
        assertEquals(WatchlistStats(WATCHED_ROWS, totalFillerSkipped = 0), watchlist.stats.first())
        job.cancel()

        db.withTransaction { (0 until SHOWS).forEach { db.watchlistDao().markNeedsSync(FIRST_ID + it) } }
        waitUntilQuiet()
        startCounting()
        val uploadStarted = System.nanoTime()
        val payloads = watchlist.getPendingSyncPayloads()
        report("Prepare a full upload", "${millisSince(uploadStarted)} ms")
        assertEquals(SHOWS, payloads.size)
        assertEquals(WATCHED_ROWS, payloads.sumOf { it.watchedEpisodes.size })
    }

    @Test
    fun aBigImportIsSavedInGroups() = runBlocking {
        val home = HomeViewModel(offline, watchlist, ContentFilter(), episodeGuideRepository = guides, computeContext = Dispatchers.Default)
        val updates = AtomicInteger()
        val job = launch(Dispatchers.Default) { home.uiState.collect { updates.incrementAndGet() } }
        delay(500)
        val source = object : AniListDataSource {
            override suspend fun searchOrTrending(query: String, filter: AniListSearchFilter) = emptyList<AniListMediaDto>()
            override suspend fun fetchAnimeDetail(anilistId: Int): AniListMediaDto? = null
            override suspend fun fetchMediaByMalIdsBatch(malIds: List<Int>, onBatchCompleted: (Int, Int) -> Unit) =
                malIds.map { AniListMediaDto(id = it, idMal = it, title = AniListTitleDto(english = "Show $it"), episodes = EPISODES) }
        }
        val file = List(SHOWS) { index ->
            MalExportEntry(FIRST_ID + index, "Show", EPISODES, watchedIn(index), 0, statusOf(index).label)
        }
        startCounting()
        updates.set(0)
        val started = System.nanoTime()
        val summary = WatchlistImportEngine(source, watchlist).importFromMalEntries(file)
        val saved = millisSince(started)
        waitUntilQuiet()
        report("Import of a big list", "saved in $saved ms, Home drawn ${updates.get()} times")
        assertEquals(SHOWS, summary.importedCount)
        assertEquals(WATCHED_ROWS, watchlist.stats.first().totalEpisodesWatched)
        assertEquals(SHOWS, WatchlistImportEngine(source, watchlist).importFromMalEntries(file).alreadyInListCount)
        assertTrue("Home was drawn ${updates.get()} times", updates.get() <= 60)
        job.cancel()
    }

    /** Android phones before version 11 take 999 values in one query, and long lists have more shows. */
    @Test
    fun thousandsOfShowsAreReadInParts() = runBlocking {
        val ids = (1..2_000).toList()
        db.withTransaction {
            ids.forEach { id ->
                db.watchlistDao().insertEntry(
                    ListEntryEntity(id, "Show $id", null, 0L, 12, WatchStatus.WATCHING.name, 1, null, null, null, 1L)
                )
                db.watchlistDao().insertWatchedEpisodes(listOf(WatchedEpisodeEntity(id, 1, 1L)))
            }
        }
        assertEquals(ids.toSet(), watchlist.observeWatchedEpisodeNumbers(ids).first().keys)
        assertTrue(ids.chunked(MAX_IDS_PER_QUERY).all { it.size < 999 })
    }

    @Test
    fun theDatabaseCountsWhatWasSkipped() = runBlocking {
        fun entry(id: Int, episode: Int, isDeleted: Boolean = false) =
            ListEntryEntity(id, "Show $id", null, 0L, 12, WatchStatus.WATCHING.name, episode, null, null, null, 1L, isDeleted)
        fun guide(id: Int) = (1..12).map { number ->
            EpisodeGuideEntity(id, id, number, "", isFiller = number in 3..6, isRecap = number == 9, fetchedAt = 1L)
        }
        val real = db.watchlistDao()
        // At episode 10 with filler 4 ticked anyway: 3, 5, 6 and the recap 9 were skipped
        real.saveEntryAndSyncEpisodes(entry(1, 10), listOf(1, 2, 4, 7, 8, 10).map { WatchedEpisodeEntity(1, it, 1L) }, null)
        real.insertEpisodeGuides(guide(1))
        // At episode 4: only 3 and 4 were skipped, the others are still ahead
        real.saveEntryAndSyncEpisodes(entry(2, 4), listOf(1, 2).map { WatchedEpisodeEntity(2, it, 1L) }, null)
        real.insertEpisodeGuides(guide(2))
        // A removed show counts for nothing
        real.insertEntry(entry(3, 12, isDeleted = true))
        real.insertEpisodeGuides(guide(3))
        val stats = watchlist.stats.first()
        assertEquals(8, stats.totalEpisodesWatched)
        assertEquals(6, stats.totalFillerSkipped)
        assertEquals(6 * 23 / 60, stats.totalHoursSaved)
    }

    /** The user ticks an episode while an older copy of the same show arrives from the backup. */
    @Test
    fun aNewerTickOnThisPhoneIsNotOverwritten() = runBlocking {
        val real = db.watchlistDao()
        fun show(episode: Int, updatedAt: Long) = ListEntryWithEpisodes(
            ListEntryEntity(1, "Show", null, 0L, 12, WatchStatus.WATCHING.name, episode, null, null, null, updatedAt),
            (1..episode).map { WatchedEpisodeEntity(1, it, updatedAt) }
        )
        real.replaceOlderShows(listOf(show(episode = 5, updatedAt = 200L)))
        real.replaceOlderShows(listOf(show(episode = 3, updatedAt = 100L)))
        assertEquals(5, real.getEntry(1)?.currentEpisode)
        assertEquals(5, real.getWatchedEpisodes(1).size)
        real.replaceOlderShows(listOf(show(episode = 2, updatedAt = 300L)))
        assertEquals(2, real.getWatchedEpisodes(1).size)
    }

    private fun targetOf(anime: Anime) = com.canonly.app.data.watchlist.WatchlistTarget(
        anime.anilistId!!, anime.title, null, 0xFF1F7A45L, totalEpisodes = EPISODES
    )

    /** Does [change] five times and waits each time until [shown] on the screen has changed. */
    private suspend fun <S, V> measureMarking(
        name: String,
        state: StateFlow<S>,
        shown: (S) -> V?,
        maxRows: Int,
        change: suspend () -> Unit
    ) = kotlinx.coroutines.coroutineScope {
        val updates = AtomicInteger()
        val job = launch(Dispatchers.Default) { state.collect { updates.incrementAndGet() } }
        withTimeout(30_000) { while (shown(state.value) == null) delay(5) }
        waitUntilQuiet()
        startCounting()
        updates.set(0)
        val times = List(ROUNDS) {
            val before = shown(state.value)
            val started = System.nanoTime()
            change()
            withTimeout(30_000) { while (shown(state.value) == before) delay(1) }
            millisSince(started).also { waitUntilQuiet() }
        }
        report(name, "shown after ${times.sorted()[ROUNDS / 2]} ms, drawn ${updates.get() / ROUNDS} times", perChange = ROUNDS)
        assertTrue("$name reads ${rowsRead.get() / ROUNDS} rows", rowsRead.get() / ROUNDS <= maxRows)
        job.cancel()
        delay(5_500) // A screen goes on listening for five seconds. Do not count it with the next one.
    }

    private suspend fun waitUntilQuiet() {
        do {
            val before = rowsRead.get() to queries.get()
            delay(300)
        } while (before != rowsRead.get() to queries.get())
    }

    private fun startCounting() {
        rowsRead.set(0)
        queries.set(0)
    }

    private fun millisSince(started: Long) = (System.nanoTime() - started) / 1_000_000

    private fun report(name: String, times: String, perChange: Int = 1) {
        val line = "$name: ${rowsRead.get() / perChange} rows, ${queries.get() / perChange} queries, $times"
        println(line)
        File("build/big-list.txt").appendText("$line\n")
    }

    private fun statusOf(index: Int) = when {
        index < WATCHING -> WatchStatus.WATCHING
        index < WATCHING + COMPLETED -> WatchStatus.COMPLETED
        index < WATCHING + COMPLETED + ON_HOLD -> WatchStatus.ON_HOLD
        else -> WatchStatus.PLAN_TO_WATCH
    }

    private fun watchedIn(index: Int) = when (statusOf(index)) {
        WatchStatus.WATCHING -> 20
        WatchStatus.COMPLETED -> EPISODES
        WatchStatus.ON_HOLD -> 10
        else -> 0
    }

    private suspend fun fillList() = db.withTransaction {
        val real = db.watchlistDao()
        repeat(SHOWS) { index ->
            val id = FIRST_ID + index
            real.saveEntryAndSyncEpisodes(
                entry = ListEntryEntity(
                    anilistId = id, title = "Show number $index", coverImageUrl = "https://example.com/$id.jpg",
                    accentColor = 0xFF1F7A45L, totalEpisodes = EPISODES, status = statusOf(index).name,
                    currentEpisode = watchedIn(index), rating = null, startedAt = 1L, completedAt = null,
                    updatedAt = 1_000L - index
                ),
                episodesToInsert = (1..watchedIn(index)).map { WatchedEpisodeEntity(id, it, 1L) },
                deleteFromEpisode = null
            )
            real.insertEpisodeGuides((1..EPISODES).map { number ->
                EpisodeGuideEntity(id, id, number, "The name of episode $number", isFiller = number % 9 == 0, isRecap = false, fetchedAt = System.currentTimeMillis())
            })
        }
    }

    private fun cloudList() = List(SHOWS) { index ->
        CloudWatchlistRecord(
            anilistId = FIRST_ID + index, title = "Show number $index", coverImageUrl = "https://example.com/$index.jpg",
            accentColor = 0xFF1F7A45L, totalEpisodes = EPISODES, status = statusOf(index).name,
            currentEpisode = watchedIn(index), rating = null, startedAt = 1L, completedAt = null,
            updatedAt = 1_000L - index, isDeleted = false, watchedEpisodes = (1..watchedIn(index)).toList(),
            serverUpdatedAtMillis = 5_000L
        )
    }

    /** Counts every row that the app gets from a query it keeps open. */
    private fun countingRows(real: WatchlistDao): WatchlistDao = Proxy.newProxyInstance(
        WatchlistDao::class.java.classLoader, arrayOf(WatchlistDao::class.java)
    ) { _, method, args ->
        val result = try {
            method.invoke(real, *args.orEmpty())
        } catch (e: InvocationTargetException) {
            throw e.targetException
        }
        if (result is Flow<*>) result.onEach { value -> rowsRead.addAndGet((value as? Collection<*>)?.size ?: 1) } else result
    } as WatchlistDao

    private companion object {
        const val FIRST_ID = 900_000
        const val SHOWS = 500
        const val WATCHING = 25
        const val COMPLETED = 370
        const val ON_HOLD = 30
        const val EPISODES = 60
        const val WATCHED_ROWS = WATCHING * 20 + COMPLETED * EPISODES + ON_HOLD * 10
        const val ROUNDS = 5
    }
}
