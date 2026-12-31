package com.canonly.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import coil.Coil
import coil.ImageLoader
import coil.decode.DataSource
import coil.intercept.Interceptor
import coil.request.ImageResult
import coil.request.SuccessResult
import com.canonly.app.data.SampleAnimeRepository
import com.canonly.app.data.watchlist.WatchlistTarget
import com.canonly.app.model.AiringDay
import com.canonly.app.model.AiringEntry
import com.canonly.app.model.AiringPick
import com.canonly.app.model.Anime
import com.canonly.app.model.AppPreferences
import com.canonly.app.model.BotAnimeCard
import com.canonly.app.model.BotMessage
import com.canonly.app.model.BotSender
import com.canonly.app.model.CalendarFilterMode
import com.canonly.app.model.Episode
import com.canonly.app.model.EpisodeType
import com.canonly.app.model.RecommendedAnimeItem
import com.canonly.app.model.WatchOrderEntry
import com.canonly.app.model.WatchOrderKind
import com.canonly.app.model.WatchOrderMode
import com.canonly.app.model.WatchStatus
import com.canonly.app.ui.components.WatchlistStatusBottomSheet
import com.canonly.app.ui.screens.AboutScreen
import com.canonly.app.ui.screens.AnimeBotScreen
import com.canonly.app.ui.screens.AnimeDetailScreen
import com.canonly.app.ui.screens.CalendarScreen
import com.canonly.app.ui.screens.ForYouScreen
import com.canonly.app.ui.screens.HomeScreen
import com.canonly.app.ui.screens.MyListScreen
import com.canonly.app.ui.screens.ProfileScreen
import com.canonly.app.ui.screens.SearchScreen
import com.canonly.app.ui.screens.WatchOrderScreen
import com.canonly.app.ui.theme.CanonlyTheme
import com.canonly.app.ui.viewmodel.AnimeDetailUiState
import com.canonly.app.ui.viewmodel.BotUiState
import com.canonly.app.ui.viewmodel.CalendarUiState
import com.canonly.app.ui.viewmodel.EpisodeDisplayRow
import com.canonly.app.ui.viewmodel.ForYouUiState
import com.canonly.app.ui.viewmodel.HomeUiState
import com.canonly.app.ui.viewmodel.MyListTab
import com.canonly.app.ui.viewmodel.MyListUiState
import com.canonly.app.ui.viewmodel.ProfileUiState
import com.canonly.app.ui.viewmodel.SearchContentState
import com.canonly.app.ui.viewmodel.SearchUiState
import com.canonly.app.ui.viewmodel.WatchOrderUiState
import java.io.File
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock

/**
 * Draws the main screens with sample data in the day and night themes. It fails if a screen
 * crashes, and saves pictures to build/ui-screens so design changes can be looked at without a phone.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h800dp-xhdpi")
class ScreenGalleryTest {
    @get:Rule
    val compose = createComposeRule()

    private companion object {
        val COVER_BY_ID = mapOf(
            "hunter_x_hunter" to 0, "naruto" to 1, "one_piece" to 2, "frieren" to 3, "jujutsu_kaisen" to 4, "attack_on_titan" to 5
        )
    }

    private val catalog = SampleAnimeRepository.buildSeedCatalog().map {
        it.copy(coverImageUrl = "https://covers.test/${it.id}", averageScore = 84)
    }

    private fun anime(id: String): Anime = catalog.first { it.id == id }

    private fun watched(id: String, upTo: Int): Anime = anime(id).let { a ->
        a.copy(
            watchStatus = WatchStatus.WATCHING,
            currentEpisode = upTo,
            episodes = a.episodes.map { ep ->
                ep.copy(isWatched = ep.number <= upTo && ep.type == EpisodeType.CANON)
            }
        )
    }

    @Before
    fun useDrawnCovers() {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        org.robolectric.Shadows.shadowOf(context).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        Coil.setImageLoader(
            ImageLoader.Builder(context).components {
                add(object : Interceptor {
                    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
                        val url = chain.request.data.toString()
                        val seed = COVER_BY_ID.entries.firstOrNull { url.endsWith(it.key) }?.value ?: url.hashCode()
                        return SuccessResult(
                            drawable = BitmapDrawable(context.resources, drawnCover(seed)),
                            request = chain.request,
                            dataSource = DataSource.MEMORY
                        )
                    }
                })
            }.build()
        )
    }

    /** Landscapes drawn for these tests, in the size of a real AniList cover. */
    private fun drawnCover(seed: Int): Bitmap {
        val index = Math.floorMod(seed, 6)
        return checkNotNull(javaClass.getResourceAsStream("/covers/cover$index.jpg")).use(BitmapFactory::decodeStream)
    }

    private fun shoot(name: String, fontScale: Float = 1f, content: @Composable (night: Boolean) -> Unit) {
        val night = androidx.compose.runtime.mutableStateOf(false)
        compose.setContent {
            val density = Density(LocalDensity.current.density, fontScale)
            CompositionLocalProvider(LocalDensity provides density) {
                CanonlyTheme(isNightMode = night.value) { content(night.value) }
            }
        }
        listOf(false, true).forEach { isNight ->
            night.value = isNight
            repeat(6) { // Give the covers time to load and fade in
                compose.waitForIdle()
                Thread.sleep(60)
                ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(100))
                compose.mainClock.advanceTimeBy(200)
            }
            compose.waitForIdle()
            val view = (compose.onAllNodes(isRoot()).fetchSemanticsNodes().last().root as ViewRootForTest).view
            val image = compose.runOnIdle {
                // The store pictures are drawn larger, so that text stays sharp
                val scale = System.getenv("PICTURE_SCALE")?.toFloatOrNull() ?: 1f
                val width = (view.width * scale).toInt()
                val height = (view.height * scale).toInt()
                Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
                    val canvas = Canvas(it).apply { scale(scale, scale) }
                    view.draw(canvas) // The covers start their fade at the first draw
                    ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(1))
                    view.draw(canvas)
                }
            }
            val dir = File("build/ui-screens").apply { mkdirs() }
            File(dir, "${name}_${if (isNight) "night" else "day"}.png").outputStream().use {
                image.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        }
    }

    private fun prefs(night: Boolean) = AppPreferences(isNightMode = night)

    private fun rec(id: String, reason: String?) =
        RecommendedAnimeItem(
            anime = anime(id), anilistId = id.hashCode(), reasonText = reason,
            reasonSeedTitle = reason?.removePrefix("Because you liked ")
        )

    private fun airing(id: String, note: String, bell: Boolean) = anime(id).let {
        AiringEntry(
            id = "air_$id", animeId = id, title = it.title, monogram = it.monogram, accentColor = it.accentColor,
            episodeNote = note, reminderEnabled = bell, anilistId = id.hashCode(), coverImageUrl = it.coverImageUrl, showBell = true,
            airTimeLabel = note.substringAfter("Japan ", ""),
            episodeNumber = note.substringAfter("Ep ").substringBefore(" ").toIntOrNull(),
            airingAtSeconds = System.currentTimeMillis() / 1_000 + 10_260
        )
    }

    private val week: List<AiringDay> = listOf("TODAY", "TUE", "WED", "THU", "FRI", "SAT", "SUN").mapIndexed { i, d ->
        AiringDay(
            id = "d$i", shortDay = d, fullDay = if (i == 0) "Today · Monday, Dec 28" else d, dateNumber = "${if (i < 4) 28 + i else i - 3}",
            isToday = i == 0,
            entries = when (i) {
                0 -> listOf(
                    airing("one_piece", "Ep 1156 · Airs in Japan 7:15 PM", true),
                    airing("frieren", "Ep 9 · Airs in Japan 8:00 PM", false),
                    airing("jujutsu_kaisen", "Ep 12 · Airs in Japan 9:30 PM", true),
                    airing("haikyuu", "Ep 3 · Airs in Japan 10:00 PM", false)
                )
                1 -> listOf(airing("vinland_saga", "Ep 4 · Airs in Japan 6:00 PM", true))
                else -> emptyList()
            }
        )
    }

    private val picks: List<AiringPick>
        get() = week.flatMap { day ->
            day.entries.map { AiringPick(it, "${day.shortDay.lowercase().replaceFirstChar(Char::uppercase)} ${it.airTimeLabel}") }
        }

    @Test
    fun home() = shoot("1_home") { night -> Home(night) }

    @Test
    fun homeWithLargeText() = shoot("13_home_large_text", fontScale = 1.3f) { night -> Home(night) }

    @Composable
    private fun Home(night: Boolean) {
        HomeScreen(
            uiState = HomeUiState(
                heroAnime = watched("naruto", 141),
                secondaryWatching = listOf(watched("hunter_x_hunter", 75), watched("attack_on_titan", 9), watched("one_piece", 400)),
                isListEmpty = false, hasAnyWatchlistEntries = true, isNewUserForSuggestions = false,
                forYouItems = listOf(
                    rec("fma_brotherhood", "Because you liked Naruto"),
                    rec("steins_gate", "Because you liked Attack on Titan"),
                    rec("vinland_saga", "Because you liked Attack on Titan")
                ),
                airingPicks = picks,
                skippableEpisodeCount = 93, skippableHours = 35, preferences = prefs(night)
            ),
            events = emptyFlow(), onOpenSearch = {}, onOpenCalendar = {}, onOpenAnimeDetail = {},
            onMarkNextWatched = {}, onUndoProgress = {}, onConfirmMarkCompleted = {}, onDismissMarkCompleted = {},
            onToggleSkipFiller = {}, onOpenWatchlistSheet = {}, onSaveWatchlistSheet = { _, _, _ -> },
            onRequestRemoveFromSheet = {}, onConfirmRemoveFromSheet = {}, onDismissRemoveConfirm = {},
            onDismissWatchlistSheet = {}, onSignInWithGoogle = {}, onDismissSyncBanner = {}
        )
    }

    @Test
    fun homeForNewUser() = shoot("2_home_new_user") { night -> NewUserHome(night) }

    @Composable
    private fun NewUserHome(night: Boolean) {
        HomeScreen(
            uiState = HomeUiState(
                discoverShows = listOf(anime("naruto"), anime("hunter_x_hunter"), anime("attack_on_titan")),
                popularThisSeason = listOf("frieren", "haikyuu", "one_piece").map { rec(it, null) },
                airingPicks = picks, preferences = prefs(night)
            ),
            events = emptyFlow(), onOpenSearch = {}, onOpenCalendar = {}, onOpenAnimeDetail = {},
            onMarkNextWatched = {}, onUndoProgress = {}, onConfirmMarkCompleted = {}, onDismissMarkCompleted = {},
            onToggleSkipFiller = {}, onOpenWatchlistSheet = {}, onSaveWatchlistSheet = { _, _, _ -> },
            onRequestRemoveFromSheet = {}, onConfirmRemoveFromSheet = {}, onDismissRemoveConfirm = {},
            onDismissWatchlistSheet = {}, onSignInWithGoogle = {}, onDismissSyncBanner = {}
        )
    }

    @Test
    @Config(sdk = [36], qualifiers = "w360dp-h1500dp-xhdpi")
    fun homeForNewUserFullPage() = shoot("18_home_new_user_full") { night -> NewUserHome(night) }

    @Test
    @Config(sdk = [36], qualifiers = "w360dp-h1100dp-xhdpi")
    fun detailLoadingEpisodes() = shoot("19_detail_loading") { night ->
        BasicDetail(night, AnimeDetailUiState(isGuideLoading = true))
    }

    @Test
    @Config(sdk = [36], qualifiers = "w360dp-h1100dp-xhdpi")
    fun detailWithoutFillerMarks() = shoot("20_detail_guide_failed") { night ->
        BasicDetail(
            night,
            AnimeDetailUiState(
                hasGuideFailed = true,
                basicEpisodes = listOf("The Hero's Party Magician", "It Didn't Have to Be Magic", "Killing Magic")
                    .mapIndexed { i, name -> Episode(i + 1, name, 24, EpisodeType.CANON, isWatched = i == 0) }
            )
        )
    }

    @Test
    fun detail() = shoot("3_detail") { night -> Detail(watched("naruto", 141), night) }

    /** A taller window, so the parts below the first screen can be looked at too. */
    @Test
    @Config(sdk = [36], qualifiers = "w360dp-h1700dp-xhdpi")
    fun homeFullPage() = shoot("16_home_full") { night -> Home(night) }

    @Test
    @Config(sdk = [36], qualifiers = "w360dp-h1300dp-xhdpi")
    fun detailFullPage() = shoot("17_detail_full") { night -> Detail(watched("naruto", 141), night) }

    @Test
    fun detailWithoutGuide() = shoot("4_detail_no_guide") { night ->
        Detail(
            anime("steins_gate").copy(
                episodes = emptyList(), format = "Movie", totalEpisodes = 1, knownTotalEpisodes = 1, description = null
            ),
            night
        )
    }

    /** Every kind of episode row, with names of one and two lines, and a show with content warnings. */
    @Test
    @Config(sdk = [36], qualifiers = "w360dp-h1700dp-xhdpi")
    fun detailEpisodeRows() = shoot("23_detail_episode_rows") { night ->
        val names = listOf(
            "Mash Burnedead and the Body of the Gods", "Mash Burnedead and the Challenging Magic User",
            "The Story of Daigo", "A Recap", "The Next One, with a Name That Needs Two Lines", "Killing Magic"
        )
        val episodes = names.mapIndexed { i, name ->
            val type = when (i) { 2 -> EpisodeType.FILLER; 3 -> EpisodeType.RECAP; else -> EpisodeType.CANON }
            Episode(i + 1, name, 24, type, isWatched = i < 4)
        }
        ShowPage(
            AnimeDetailUiState(
                anime = watched("frieren", 4).copy(episodes = episodes, contentWarnings = listOf("Gore", "Body Horror")),
                isLoading = false, preferences = prefs(night),
                displayRows = episodes.map { EpisodeDisplayRow.SingleEpisode(it, isUpNext = it.number == 5) }
            )
        )
    }

    @Composable
    private fun BasicDetail(night: Boolean, state: AnimeDetailUiState) = ShowPage(
        state.copy(
            anime = anime("frieren").copy(episodes = emptyList(), currentEpisode = 1, watchStatus = WatchStatus.WATCHING),
            isLoading = false, preferences = prefs(night)
        )
    )

    @Composable
    private fun Detail(anime: Anime, night: Boolean) {
        val rows = if (anime.hasFillerGuide) {
            listOf(
                EpisodeDisplayRow.SingleEpisode(anime.episodes[134], isUpNext = false),
                EpisodeDisplayRow.FoldedFillerBlock(136, 141, anime.episodes.subList(135, 141)),
                EpisodeDisplayRow.SingleEpisode(anime.episodes[141], isUpNext = true),
                EpisodeDisplayRow.FoldedFillerBlock(143, 219, anime.episodes.subList(142, 219)),
                EpisodeDisplayRow.SingleEpisode(anime.episodes[219], isUpNext = false)
            )
        } else {
            emptyList()
        }
        ShowPage(AnimeDetailUiState(anime = anime, isLoading = false, displayRows = rows, preferences = prefs(night)))
    }

    @Composable
    private fun ShowPage(state: AnimeDetailUiState) {
        AnimeDetailScreen(
            uiState = state,
            events = emptyFlow(), onBack = {}, onRetry = {}, onOpenWatchOrder = {}, onAskBot = {}, onEpisodeClick = {},
            onConfirmMarkRange = {}, onDismissMarkRange = {}, onConfirmUnmarkFrom = {}, onDismissUnmarkFrom = {},
            onMarkNextWatched = {}, onStepEpisode = {}, onUndoProgress = {}, onConfirmMarkCompleted = {},
            onDismissMarkCompleted = {}, onToggleBlockExpanded = {}, onOpenStatusSheet = {},
            onSaveWatchlistSheet = { _, _, _ -> }, onRequestRemoveFromSheet = {}, onConfirmRemoveFromSheet = {},
            onDismissRemoveConfirm = {}, onDismissStatusSheet = {}, onShowFillerGuide = {}, onDismissFillerGuide = {}
        )
    }

    @Test
    fun calendar() = shoot("5_calendar") { night ->
        CalendarScreen(
            uiState = CalendarUiState(
                days = week, selectedDayId = "d0", selectedDay = week.first(), filterMode = CalendarFilterMode.MY_SHOWS,
                dateRangeLabel = "Dec 28–Jan 3", totalEntriesInFilter = 5, isLoading = false, isNightMode = night
            ),
            events = emptyFlow(), onSelectDay = {}, onSelectFilterMode = {}, onToggleBell = {}, onPermissionDenied = {},
            onRetry = {}, onOpenAnimeDetail = {}
        )
    }

    @Test
    fun bot() = shoot("6_animebot") { night ->
        AnimeBotScreen(
            uiState = BotUiState(
                messages = listOf(
                    BotMessage("1", BotSender.USER, "Do I really need to watch Naruto filler?"),
                    BotMessage(
                        "2", BotSender.BOT,
                        "No. 90 of the 220 episodes are filler or recap. Skip 136-140 and 143-219, then start Shippuden.",
                        animeCards = listOf(anime("naruto").let {
                            BotAnimeCard(it.id, 20, it.title, "TV", 2002, it.coverImageUrl, it.accentColor)
                        }),
                        question = "Do I really need to watch Naruto filler?"
                    )
                ),
                questionsRemaining = 3, isSignedIn = true, isNightMode = night
            ),
            onDraftChange = {}, onSendDraft = {}, onSendSuggestion = {}, onSignInWithGoogle = {}, onOpenAnimeDetail = {},
            onAddAnimeCard = {}, onAddRecommendation = {}, onSaveWatchlistSheet = { _, _, _ -> },
            onRequestRemoveFromSheet = {}, onConfirmRemoveFromSheet = {}, onDismissRemoveConfirm = {},
            onDismissWatchlistSheet = {}, onSaveQuickRating = {}, onSkipQuickRating = {}
        )
    }

    @Test
    fun botReport() = shoot("24_animebot_report") { _ ->
        com.canonly.app.ui.screens.ReportAnswerDialog(
            onSend = {}, onDismiss = {}, initialReason = com.canonly.app.ai.BotReportReason.WRONG
        )
    }

    @Test
    fun alertOffer() = shoot("25_alert_offer") { _ ->
        com.canonly.app.ui.components.AlertOfferDialog(onAccept = {}, onDecline = {})
    }

    @Test
    fun watchOrder() = shoot("7_watch_order") { night ->
        val titles = listOf("Season 1" to 25, "Season 2" to 12, "Season 3 Part 1" to 12, "Season 3 Part 2" to 10, "The Final Season" to 16)
        WatchOrderScreen(
            uiState = WatchOrderUiState(
                anime = anime("attack_on_titan"), title = "Attack on Titan", accentColor = Color(0xFF8B3227), isLoading = false,
                visibleSteps = titles.mapIndexed { i, (t, eps) ->
                    WatchOrderEntry(
                        id = "s$i", stepNumber = i + 1, title = t, subtitle = "TV · $eps eps", kind = WatchOrderKind.MAIN,
                        isCompleted = i < 2, isCurrent = i == 2, coverImageUrl = "https://covers.test/aot$i"
                    )
                } + WatchOrderEntry("r", 0, "Recap movies", "Recap, safe to skip", WatchOrderKind.RECAP_SKIP),
                completedMainCount = 2, totalMainCount = 7, missingMainCount = 3,
                nextContinueLabel = "Continue: Season 3 Part 1", isNightMode = night
            ),
            onBack = {}, onSetIncludeSideStories = {}
        )
    }

    @Test
    fun searchMoreFailed() = shoot("9b_search_more_failed") { night ->
        SearchScreen(
            uiState = SearchUiState(
                query = "gundam",
                contentState = SearchContentState.Success(
                    listOf(anime("naruto"), anime("frieren").copy(airingStatus = "Upcoming"), anime("one_piece")),
                    isTrending = false, hasMore = true, hasLoadMoreFailed = true
                ),
                isNightMode = night
            ),
            onBack = {}, onQueryChange = {}, onSelectChip = {}, onRetry = {}, onOpenAnimeDetail = {}, onOpenWatchlistSheet = {},
            onSaveWatchlistSheet = { _, _, _ -> }, onRequestRemoveFromSheet = {}, onConfirmRemoveFromSheet = {},
            onDismissRemoveConfirm = {}, onDismissWatchlistSheet = {}
        )
    }

    /** A guide with a best order for new viewers, notes, and titles that the content filter leaves out. */
    @Test
    fun watchOrderBestOrder() = shoot("7b_watch_order_best") { night ->
        val steps = listOf(
            "Fate/stay night: Unlimited Blade Works" to "Start here.",
            "Fate/stay night: Unlimited Blade Works 2nd Season" to null,
            "Fate/stay night [Heaven's Feel] I. presage flower" to "The same war with a different story. Watch after Unlimited Blade Works.",
            "Fate/Zero" to "Set before Fate/stay night. It means more when you know how that story goes."
        )
        WatchOrderScreen(
            uiState = WatchOrderUiState(
                anime = anime("naruto"), title = "Fate/Zero", accentColor = Color(0xFF35507A), isLoading = false,
                isFromGuide = true, hasDualOrder = true, isStoryOrderBest = true, hiddenCount = 2,
                selectedOrderMode = WatchOrderMode.STORY,
                visibleSteps = steps.mapIndexed { i, (t, note) ->
                    WatchOrderEntry(
                        id = "f$i", stepNumber = i + 1, title = t, subtitle = "TV · 13 eps", kind = WatchOrderKind.MAIN,
                        isCurrent = i == 0, coverImageUrl = "https://covers.test/aot$i", note = note
                    )
                },
                totalMainCount = 4, nextContinueLabel = "Continue: ${steps.first().first}", isNightMode = night
            ),
            onBack = {}, onSetIncludeSideStories = {}
        )
    }

    @Test
    fun myList() = shoot("10_my_list") { _ ->
        MyListScreen(
            uiState = MyListUiState(
                isLoading = false,
                shows = listOf(
                    watched("hunter_x_hunter", 75), watched("naruto", 135).copy(userRating = 8),
                    watched("one_piece", 400), watched("attack_on_titan", 9)
                ).map { it.copy(watchStatus = WatchStatus.WATCHING) },
                countByTab = mapOf(
                    MyListTab.WATCHING to 4, MyListTab.PLAN_TO_WATCH to 6, MyListTab.COMPLETED to 21,
                    MyListTab.ON_HOLD to 1, MyListTab.DROPPED to 0
                )
            ),
            events = emptyFlow(), onSelectTab = {}, onSelectSort = {}, onOpenSearch = {}, onOpenProfile = {},
            onOpenAnimeDetail = {}, onMarkNextWatched = {}, onUndoProgress = {}, onConfirmMarkCompleted = {},
            onDismissMarkCompleted = {}, onSaveQuickRating = {}, onSkipQuickRating = {}
        )
    }

    @Test
    fun myListEmptyTab() = shoot("21_my_list_empty") { _ ->
        MyListScreen(
            uiState = MyListUiState(
                isLoading = false, selectedTab = MyListTab.ON_HOLD, shows = emptyList(),
                countByTab = mapOf(MyListTab.WATCHING to 3, MyListTab.COMPLETED to 2)
            ),
            events = emptyFlow(), onSelectTab = {}, onSelectSort = {}, onOpenSearch = {}, onOpenProfile = {},
            onOpenAnimeDetail = {}, onMarkNextWatched = {}, onUndoProgress = {}, onConfirmMarkCompleted = {},
            onDismissMarkCompleted = {}, onSaveQuickRating = {}, onSkipQuickRating = {}
        )
    }

    @Test
    fun botSignedOut() = shoot("22_animebot_signed_out") { _ ->
        AnimeBotScreen(
            uiState = BotUiState(isSignedIn = false),
            onDraftChange = {}, onSendDraft = {}, onSendSuggestion = {}, onSignInWithGoogle = {}, onOpenAnimeDetail = {},
            onAddAnimeCard = {}, onAddRecommendation = {}, onSaveWatchlistSheet = { _, _, _ -> },
            onRequestRemoveFromSheet = {}, onConfirmRemoveFromSheet = {}, onDismissRemoveConfirm = {},
            onDismissWatchlistSheet = {}, onSaveQuickRating = {}, onSkipQuickRating = {}
        )
    }

    @Test
    fun forYou() = shoot("11_for_you") { _ ->
        ForYouScreen(
            uiState = ForYouUiState(
                positiveWatchlistCount = 5, isNewUser = false,
                forYouItems = listOf(
                    rec("fma_brotherhood", "Because you liked Naruto"),
                    rec("steins_gate", "Because you liked Attack on Titan"),
                    rec("vinland_saga", "Because you liked Attack on Titan"),
                    rec("frieren", "Because you liked Hunter x Hunter")
                )
            ),
            events = emptyFlow(), onBack = {}, onRefresh = {}, onOpenSearch = {}, onOpenAnimeDetail = {},
            onOpenWatchlistSheet = {}, onDismissNotInterested = {}, onSaveWatchlistSheet = { _, _, _ -> },
            onRequestRemoveFromSheet = {}, onConfirmRemoveFromSheet = {}, onDismissRemoveConfirm = {},
            onDismissWatchlistSheet = {}, onSaveQuickRating = {}, onSkipQuickRating = {}
        )
    }

    @Test
    fun about() = shoot("12_about") { _ -> AboutScreen(onBack = {}, onOpenLicenses = {}) }

    @Test
    fun detailWithLargeText() = shoot("14_detail_large_text", fontScale = 1.3f) { night ->
        Detail(watched("frieren", 5).copy(userRating = 9), night)
    }

    @Test
    fun statusSheet() = shoot("15_status_sheet") { _ ->
        WatchlistStatusBottomSheet(
            target = WatchlistTarget(20, "Naruto", "https://example.com/n.png", 0xFFF47A20L, totalEpisodes = 220),
            existingEntry = null, onSave = { _, _, _ -> }, onRequestRemove = {}, onDismiss = {}
        )
    }

    @Test
    fun profile() = shoot("8_profile") { night ->
        ProfileScreen(
            uiState = ProfileUiState(
                totalWatchlistCount = 12,
                totalEpisodesWatched = 812, totalFillerSkipped = 93, totalHoursSaved = 35, preferences = prefs(night)
            ),
            events = emptyFlow(), onToggleNightMode = {}, onToggleSkipFiller = {}, onToggleHideTitles = {},
            onSignInWithGoogle = {}, onRequestSignOut = {}, onConfirmSignOutAnyway = {}, onDismissSignOutDialog = {},
            onRequestDeleteAccount = {}, onConfirmDeleteAccount = {}, onDismissDeleteAccountDialog = {}, onRetrySync = {}
        )
    }

    @Test
    fun search() = shoot("9_search") { night ->
        SearchScreen(
            uiState = SearchUiState(
                query = "naruto",
                contentState = SearchContentState.Success(
                    listOf(anime("naruto"), anime("hunter_x_hunter"), anime("one_piece"), anime("frieren")), isTrending = false
                ),
                isNightMode = night
            ),
            onBack = {}, onQueryChange = {}, onSelectChip = {}, onRetry = {}, onOpenAnimeDetail = {}, onOpenWatchlistSheet = {},
            onSaveWatchlistSheet = { _, _, _ -> }, onRequestRemoveFromSheet = {}, onConfirmRemoveFromSheet = {},
            onDismissRemoveConfirm = {}, onDismissWatchlistSheet = {}
        )
    }
}
