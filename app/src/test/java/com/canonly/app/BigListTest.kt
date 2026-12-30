package com.canonly.app

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.canonly.app.data.AnimeRepository
import com.canonly.app.data.ContentFilter
import com.canonly.app.data.SampleAnimeRepository
import com.canonly.app.data.jikan.EpisodeGuideRepository
import com.canonly.app.data.jikan.JikanDataSource
import com.canonly.app.data.jikan.JikanEpisodePage
import com.canonly.app.data.watchlist.CanonlyDatabase
import com.canonly.app.data.watchlist.CloudWatchlistRecord
import com.canonly.app.data.watchlist.EpisodeGuideEntity
import com.canonly.app.data.watchlist.ListEntryEntity
import com.canonly.app.data.watchlist.WatchedEpisodeEntity
import com.canonly.app.data.watchlist.WatchlistDao
import com.canonly.app.data.watchlist.WatchlistRepository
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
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
        watchlist = WatchlistRepository(dao, episodeGuideProvider = guides::getMergedGuideEpisodes)
    }

    @After
    fun tearDown() {
        db.close()
        Dispatchers.resetMain()
        mainThread.close()
    }

    @Test
    fun oneSmallChangeStaysSmallInABigList() = runBlocking {
        fillList()
        val home = HomeViewModel(offline, watchlist, ContentFilter(), episodeGuideRepository = guides, computeContext = Dispatchers.Default)
        measureMarking("Home", home.uiState, { it.heroAnime?.currentEpisode }) {
            home.markNextEpisodeWatched(home.uiState.value.heroAnime!!)
        }

        val myList = MyListViewModel(offline, watchlist, ContentFilter(), guides, Dispatchers.Default)
        measureMarking("My list, Watching", myList.uiState, { it.shows.firstOrNull()?.currentEpisode }) {
            myList.markNextEpisodeWatched(myList.uiState.value.shows.first())
        }
        myList.selectTab(MyListTab.COMPLETED)
        var rating = 1
        measureMarking("My list, Completed", myList.uiState, { state -> state.shows.takeIf { it.size == COMPLETED }?.sumOf { it.userRating ?: 0 } }) {
            watchlist.updateRating(FIRST_ID + WATCHING, ++rating)
        }

        val detail = AnimeDetailViewModel("anilist_$FIRST_ID", offline, watchlist, episodeGuideRepository = guides, computeContext = Dispatchers.Default)
        measureMarking("Show page", detail.uiState, { it.anime?.takeIf { anime -> anime.hasFillerGuide }?.currentEpisode }) {
            detail.markNextEpisodeWatched()
        }

        val profile = ProfileViewModel(offline, watchlist, ContentFilter(), episodeGuideRepository = guides)
        measureMarking("Profile", profile.uiState, { it.totalEpisodesWatched.takeIf { count -> count > 0 } }) {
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

    private fun targetOf(anime: Anime) = com.canonly.app.data.watchlist.WatchlistTarget(
        anime.anilistId!!, anime.title, null, 0xFF1F7A45L, totalEpisodes = EPISODES
    )

    /** Does [change] five times and waits each time until [shown] on the screen has changed. */
    private suspend fun <S, V> measureMarking(
        name: String,
        state: StateFlow<S>,
        shown: (S) -> V?,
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
