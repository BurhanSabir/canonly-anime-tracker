package com.canonly.app.data

import android.annotation.SuppressLint
import android.content.Context
import androidx.lifecycle.ViewModelProvider
import com.canonly.app.ai.AnimeBotGateway
import com.canonly.app.ai.BotReportSender
import com.canonly.app.ai.FirestoreBotReportSender
import com.canonly.app.ai.AnimeBotSessionStore
import com.canonly.app.ai.AnimeBotToolExecutor
import com.canonly.app.ai.BotRemoteConfigProvider
import com.canonly.app.ai.BotUsageRepository
import com.canonly.app.ai.DataStoreBotUsageStore
import com.canonly.app.ai.FirebaseAnimeBotGateway
import com.canonly.app.ai.FirebaseBotRemoteConfigProvider
import com.canonly.app.ai.FirestoreBotCloudUsageDataSource
import com.canonly.app.analytics.CanonlyAnalytics
import com.canonly.app.data.anilist.AiringScheduleRepository
import com.canonly.app.data.anilist.AniListDataSource
import com.canonly.app.data.anilist.AniListRemoteDataSource
import com.canonly.app.data.anilist.DataStoreSuggestionsPreferencesStore
import com.canonly.app.data.anilist.RecommendationsRepository
import com.canonly.app.data.anilist.WatchOrderGuidesStore
import com.canonly.app.data.anilist.WatchOrderRepository
import com.canonly.app.data.jikan.EpisodeGuideRepository
import com.canonly.app.data.jikan.FillerOverridesStore
import com.canonly.app.data.jikan.JikanNameSearch
import com.canonly.app.data.jikan.JikanRateLimiter
import com.canonly.app.data.jikan.JikanRemoteDataSource
import com.canonly.app.data.sync.AccountSyncController
import com.canonly.app.data.sync.AuthRepository
import com.canonly.app.data.sync.DataStoreSyncCursorStore
import com.canonly.app.data.sync.DefaultAccountSyncController
import com.canonly.app.data.sync.FirestoreSyncDataSource
import com.canonly.app.data.sync.WatchlistSyncCoordinator
import com.canonly.app.data.watchlist.CanonlyDatabase
import com.canonly.app.data.watchlist.WatchlistDao
import com.canonly.app.data.watchlist.WatchlistDetailsRepair
import com.canonly.app.data.watchlist.WatchlistRepository
import com.canonly.app.model.Episode
import com.canonly.app.notifications.CanonlyNotifier
import com.canonly.app.notifications.DataStoreNotificationPreferencesStore
import com.canonly.app.notifications.NotificationPreferencesStore
import com.canonly.app.ui.viewmodel.CanonlyViewModelFactory
import com.canonly.app.widget.CanonlyWidgetUpdater
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Builds the parts of the app and hands them to the screens, the background jobs and the widget.
 *
 * Each part is made when it is first used. So a background job that only needs the list does not also start
 * the AnimeBot and the backup, and opening the app does not wait for parts of a page nobody opened.
 * Call [init] before anything else.
 */
@SuppressLint("StaticFieldLeak") // It is the application context, which lives as long as this object
object CanonlyContainer {
    private lateinit var appContext: Context
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val isWatchingList = AtomicBoolean(false)

    val contentFilter = ContentFilter()

    // ---- Settings on this phone

    val preferencesStore: AppPreferencesStore by lazy { DataStorePreferencesStore(appContext) }

    val notificationPreferencesStore: NotificationPreferencesStore by lazy {
        DataStoreNotificationPreferencesStore(appContext)
    }

    val recentSearchesStore: RecentSearchesStore by lazy { RecentSearchesStore(appContext) }

    private val suggestionsPreferencesStore by lazy { DataStoreSuggestionsPreferencesStore(appContext) }

    // ---- Anime information

    val aniListDataSource: AniListDataSource by lazy {
        AniListRemoteDataSource(api = AniListRemoteDataSource.createDefaultApi())
    }

    /** The last episode that is out, also for the widget and while the phone is offline. */
    val airedEpisodes: AiredEpisodes by lazy { AiredEpisodes(DataStoreNextAiringStore(appContext), aniListDataSource) }

    /** One limiter for everything that asks the episode service: 4 a second and 120 a minute is what it allows. */
    private val episodeServiceLimiter by lazy { JikanRateLimiter(maxPerSecond = 4, maxPerMinute = 110) }

    private val fillerOverridesStore by lazy { FillerOverridesStore.fromContext(appContext) }

    private val watchOrderGuidesStore by lazy { WatchOrderGuidesStore.fromContext(appContext) }

    private val sampleRepository by lazy {
        SampleAnimeRepository(contentFilter, preferencesStore, fillerOverridesStore)
    }

    /** False for a short moment at startup, until the saved theme is known. */
    val arePreferencesLoaded: Boolean
        get() = sampleRepository.arePreferencesLoaded

    val repository: AnimeRepository by lazy {
        val nameSearch = JikanNameSearch(JikanRemoteDataSource.createSearchApi(), episodeServiceLimiter)
        AniListRepository(
            sampleRepository = sampleRepository,
            remoteDataSource = aniListDataSource,
            contentFilter = contentFilter,
            partialNameSearch = nameSearch::findIds
        )
    }

    val episodeGuideRepository: EpisodeGuideRepository by lazy {
        EpisodeGuideRepository(
            dao = watchlistDao,
            jikanDataSource = JikanRemoteDataSource(
                api = JikanRemoteDataSource.createDefaultApi(),
                rateLimiter = episodeServiceLimiter
            ),
            overridesStore = fillerOverridesStore
        )
    }

    val airingScheduleRepository: AiringScheduleRepository by lazy {
        AiringScheduleRepository(aniListDataSource, contentFilter)
    }

    val recommendationsRepository: RecommendationsRepository by lazy {
        RecommendationsRepository(aniListDataSource, repository, suggestionsPreferencesStore, contentFilter)
    }

    val watchOrderRepository: WatchOrderRepository by lazy {
        WatchOrderRepository(
            remoteDataSource = aniListDataSource,
            contentFilter = contentFilter,
            guidesStore = watchOrderGuidesStore,
            animeRepository = repository
        )
    }

    // ---- The user's list

    private val database by lazy { CanonlyDatabase.create(appContext) }

    val watchlistDao: WatchlistDao by lazy { database.watchlistDao() }

    val watchlistRepository: WatchlistRepository by lazy {
        WatchlistRepository(
            dao = watchlistDao,
            episodeGuideProvider = { anilistId ->
                episodeGuideRepository.getMergedGuideEpisodes(anilistId).ifEmpty { backupGuide(anilistId) }
            },
            onLocalMutation = {
                syncCoordinator.onLocalWatchlistMutated()
                CanonlyWidgetUpdater.refreshAllAsync(appContext)
            },
            onEntryWatchlisted = { target -> episodeGuideRepository.prefetchWatchlistedGuideAsync(target) },
            sharingScope = appScope
        )
    }

    private fun backupGuide(anilistId: Int): List<Episode> = repository.animeCatalog.value
        .firstOrNull { it.anilistId == anilistId && it.isCoreCatalog }
        ?.episodes
        .orEmpty()

    // ---- Account and backup

    private val authRepository by lazy { AuthRepository(appContext) }
    private val firestoreDataSource by lazy { FirestoreSyncDataSource(appContext) }
    private val syncCursorStore by lazy { DataStoreSyncCursorStore(appContext) }

    val syncCoordinator: WatchlistSyncCoordinator by lazy {
        WatchlistSyncCoordinator(
            appContext = appContext,
            authRepository = authRepository,
            watchlistRepository = watchlistRepository,
            firestoreDataSource = firestoreDataSource,
            syncCursorStore = syncCursorStore
        )
    }

    val accountSyncController: AccountSyncController by lazy {
        DefaultAccountSyncController(
            authRepository = authRepository,
            watchlistRepository = watchlistRepository,
            firestoreDataSource = firestoreDataSource,
            syncCoordinator = syncCoordinator,
            syncCursorStore = syncCursorStore,
            onSessionReset = {
                animeBotSessionStore.clearSession()
                recentSearchesStore.clear()
            }
        )
    }

    // ---- AnimeBot

    val animeBotSessionStore: AnimeBotSessionStore by lazy { AnimeBotSessionStore() }

    val botRemoteConfigProvider: BotRemoteConfigProvider by lazy { FirebaseBotRemoteConfigProvider() }

    val botUsageRepository: BotUsageRepository by lazy {
        BotUsageRepository(
            localStore = DataStoreBotUsageStore(appContext),
            cloudDataSource = FirestoreBotCloudUsageDataSource(appContext)
        )
    }

    val botReportSender: BotReportSender by lazy { FirestoreBotReportSender(appContext) }

    val animeBotGateway: AnimeBotGateway by lazy {
        FirebaseAnimeBotGateway(
            AnimeBotToolExecutor(
                animeRepository = repository,
                watchlistRepository = watchlistRepository,
                episodeGuideRepository = episodeGuideRepository,
                watchOrderRepository = watchOrderRepository,
                recommendationsRepository = recommendationsRepository,
                contentFilter = contentFilter
            )
        )
    }

    // ---- Start

    /** Safe to call again. Background jobs and the widget need only this. */
    fun init(context: Context) {
        appContext = context.applicationContext
        CanonlyAnalytics.init(appContext)
        CanonlyNotifier.ensureChannelsCreated(appContext)
    }

    /** The app itself was opened, so also start the work that belongs to an open app. */
    fun onAppOpened() {
        if (!isWatchingList.compareAndSet(false, true)) return
        appScope.launch {
            // Read the bundled lists here, so no screen has to wait for a file
            fillerOverridesStore
            watchOrderGuidesStore
        }
        ListChangeWatcher(
            appContext = appContext,
            watchlistRepository = watchlistRepository,
            recommendationsRepository = recommendationsRepository,
            notificationPreferencesStore = notificationPreferencesStore,
            airedEpisodes = airedEpisodes,
            detailsRepair = WatchlistDetailsRepair(aniListDataSource, watchlistRepository, contentFilter)
        ).start(appScope)
    }

    fun viewModelFactory(animeId: String = ""): ViewModelProvider.Factory = CanonlyViewModelFactory(animeId)
}
