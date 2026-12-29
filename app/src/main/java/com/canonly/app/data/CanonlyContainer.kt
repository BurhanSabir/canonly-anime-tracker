package com.canonly.app.data

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.canonly.app.ai.AnimeBotGateway
import com.canonly.app.ai.AnimeBotSessionStore
import com.canonly.app.ai.AnimeBotToolExecutor
import com.canonly.app.ai.BotCloudUsageDataSource
import com.canonly.app.ai.BotRemoteConfigProvider
import com.canonly.app.ai.BotUsageRepository
import com.canonly.app.ai.BotUsageStore
import com.canonly.app.ai.DataStoreBotUsageStore
import com.canonly.app.ai.FirebaseAnimeBotGateway
import com.canonly.app.ai.FirebaseBotRemoteConfigProvider
import com.canonly.app.ai.FirestoreBotCloudUsageDataSource
import com.canonly.app.ai.InMemoryBotUsageStore
import com.canonly.app.ai.NoOpBotCloudUsageDataSource
import com.canonly.app.ai.StaticBotRemoteConfigProvider
import com.canonly.app.analytics.CanonlyAnalytics
import com.canonly.app.data.anilist.AiringScheduleRepository
import com.canonly.app.data.anilist.AniListDataSource
import com.canonly.app.data.anilist.AniListRemoteDataSource
import com.canonly.app.data.anilist.DataStoreSuggestionsPreferencesStore
import com.canonly.app.data.anilist.InMemorySuggestionsPreferencesStore
import com.canonly.app.data.anilist.RecommendationsRepository
import com.canonly.app.data.anilist.SuggestionsPreferencesStore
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
import com.canonly.app.data.sync.NoOpAccountSyncController
import com.canonly.app.data.sync.SyncCursorStore
import com.canonly.app.data.sync.WatchlistSyncCoordinator
import com.canonly.app.data.watchlist.CanonlyDatabase
import com.canonly.app.data.watchlist.EpisodeGuideEntity
import com.canonly.app.data.watchlist.ListEntryEntity
import com.canonly.app.data.watchlist.WatchedEpisodeEntity
import com.canonly.app.data.watchlist.WatchlistDao
import com.canonly.app.data.watchlist.WatchlistDetailsRepair
import com.canonly.app.data.watchlist.WatchlistRepository
import com.canonly.app.model.WatchStatus
import com.canonly.app.notifications.CanonlyNotifier
import com.canonly.app.notifications.DataStoreNotificationPreferencesStore
import com.canonly.app.notifications.NotificationPreferences
import com.canonly.app.notifications.NotificationPreferencesStore
import com.canonly.app.notifications.NotificationScheduler
import com.canonly.app.ui.viewmodel.AnimeDetailViewModel
import com.canonly.app.ui.viewmodel.BotViewModel
import com.canonly.app.ui.viewmodel.CalendarViewModel
import com.canonly.app.ui.viewmodel.ForYouViewModel
import com.canonly.app.ui.viewmodel.HomeViewModel
import com.canonly.app.ui.viewmodel.MyListViewModel
import com.canonly.app.ui.viewmodel.ProfileViewModel
import com.canonly.app.ui.viewmodel.SearchViewModel
import com.canonly.app.ui.viewmodel.WatchOrderViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Simple constructor-injection container holding AnimeRepository, WatchlistRepository (Room),
 * ContentFilter, AiringScheduleRepository, NotificationPreferencesStore, and Firebase sync services.
 */
object CanonlyContainer {
    // Imports and first syncs change the list many times in a row. Wait until it settles.
    private const val LIST_SETTLE_MS = 2_000L

    val contentFilter: ContentFilter = ContentFilter()
    private val containerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var _appContext: Context? = null

    @Volatile
    private var _sampleRepository: SampleAnimeRepository? = null

    @Volatile
    private var _repository: AnimeRepository? = null

    @Volatile
    private var _database: CanonlyDatabase? = null

    @Volatile
    private var _watchlistRepository: WatchlistRepository? = null

    @Volatile
    private var _authRepository: AuthRepository? = null

    @Volatile
    private var _firestoreDataSource: FirestoreSyncDataSource? = null

    @Volatile
    private var _syncCursorStore: SyncCursorStore? = null

    @Volatile
    private var _syncCoordinator: WatchlistSyncCoordinator? = null

    @Volatile
    private var _accountSyncController: AccountSyncController? = null

    @Volatile
    private var _fillerOverridesStore: FillerOverridesStore? = null

    @Volatile
    private var _episodeGuideRepository: EpisodeGuideRepository? = null

    @Volatile
    private var _watchOrderGuidesStore: WatchOrderGuidesStore? = null

    @Volatile
    private var _watchOrderRepository: WatchOrderRepository? = null

    @Volatile
    private var _aniListRemoteDataSource: AniListDataSource? = null

    @Volatile
    private var _airingScheduleRepository: AiringScheduleRepository? = null

    @Volatile
    private var _preferencesStore: AppPreferencesStore? = null

    @Volatile
    private var _notificationPreferencesStore: NotificationPreferencesStore? = null

    @Volatile
    private var _suggestionsPreferencesStore: SuggestionsPreferencesStore? = null

    @Volatile
    private var _recommendationsRepository: RecommendationsRepository? = null

    @Volatile
    private var _suggestionObserverStarted: Boolean = false

    @Volatile
    private var _botUsageStore: BotUsageStore? = null

    @Volatile
    private var _botCloudUsageDataSource: BotCloudUsageDataSource? = null

    @Volatile
    private var _botUsageRepository: BotUsageRepository? = null

    @Volatile
    private var _botRemoteConfigProvider: BotRemoteConfigProvider? = null

    @Volatile
    private var _animeBotToolExecutor: AnimeBotToolExecutor? = null

    @Volatile
    private var _animeBotGateway: AnimeBotGateway? = null

    val animeBotSessionStore: AnimeBotSessionStore by lazy { AnimeBotSessionStore() }

    private val fallbackDao: WatchlistDao by lazy { FallbackInMemoryWatchlistDao() }

    private val sharedJikanRateLimiter: JikanRateLimiter by lazy {
        // The service allows 4 per second and 120 per minute
        JikanRateLimiter(maxPerSecond = 4, maxPerMinute = 110)
    }

    private val recentSearchesStore: RecentSearchesStore by lazy { RecentSearchesStore(_appContext) }

    private val jikanNameSearch: JikanNameSearch by lazy {
        JikanNameSearch(
            api = JikanRemoteDataSource.createSearchApi(),
            rateLimiter = sharedJikanRateLimiter
        )
    }

    val preferencesStore: AppPreferencesStore?
        get() = _preferencesStore

    val arePreferencesLoaded: Boolean
        get() = _sampleRepository?.arePreferencesLoaded != false

    val aniListDataSource: AniListDataSource
        get() = getOrCreateAniListRemoteDataSource()

    val watchlistDao: WatchlistDao
        get() = _database?.watchlistDao() ?: fallbackDao

    val notificationPreferencesStore: NotificationPreferencesStore
        get() = _notificationPreferencesStore ?: synchronized(this) {
            _notificationPreferencesStore ?: InMemoryNotificationPreferencesStore()
                .also { _notificationPreferencesStore = it }
        }

    val suggestionsPreferencesStore: SuggestionsPreferencesStore
        get() = _suggestionsPreferencesStore ?: synchronized(this) {
            _suggestionsPreferencesStore ?: InMemorySuggestionsPreferencesStore()
                .also { _suggestionsPreferencesStore = it }
        }

    val recommendationsRepository: RecommendationsRepository
        get() = _recommendationsRepository ?: synchronized(this) {
            _recommendationsRepository ?: RecommendationsRepository(
                remoteDataSource = getOrCreateAniListRemoteDataSource(),
                animeRepository = repository,
                suggestionsStore = suggestionsPreferencesStore,
                contentFilter = contentFilter
            ).also { _recommendationsRepository = it }
        }

    val airingScheduleRepository: AiringScheduleRepository
        get() = _airingScheduleRepository ?: synchronized(this) {
            _airingScheduleRepository ?: AiringScheduleRepository(
                remoteDataSource = getOrCreateAniListRemoteDataSource(),
                contentFilter = contentFilter
            ).also { _airingScheduleRepository = it }
        }

    val repository: AnimeRepository
        get() = _repository ?: synchronized(this) {
            _repository ?: buildAniListRepository(
                preferencesStore = null,
                overridesStore = getOrCreateOverridesStore(null)
            ).also { _repository = it }
        }

    val watchlistRepository: WatchlistRepository
        get() = _watchlistRepository ?: synchronized(this) {
            _watchlistRepository ?: buildWatchlistRepository(
                dao = fallbackDao,
                appContext = null
            ).also {
                _watchlistRepository = it
            }
        }

    val episodeGuideRepository: EpisodeGuideRepository?
        get() = _episodeGuideRepository

    val watchOrderRepository: WatchOrderRepository
        get() = _watchOrderRepository ?: synchronized(this) {
            _watchOrderRepository ?: WatchOrderRepository(
                remoteDataSource = getOrCreateAniListRemoteDataSource(),
                contentFilter = contentFilter,
                guidesStore = getOrCreateWatchOrderGuidesStore(null),
                animeRepository = repository
            ).also { _watchOrderRepository = it }
        }

    val syncCoordinator: WatchlistSyncCoordinator?
        get() = _syncCoordinator

    val accountSyncController: AccountSyncController
        get() = _accountSyncController ?: NoOpAccountSyncController

    val botUsageRepository: BotUsageRepository
        get() = _botUsageRepository ?: synchronized(this) {
            _botUsageRepository ?: BotUsageRepository(
                localStore = _botUsageStore ?: InMemoryBotUsageStore().also { _botUsageStore = it },
                cloudDataSource = _botCloudUsageDataSource ?: NoOpBotCloudUsageDataSource().also { _botCloudUsageDataSource = it }
            ).also { _botUsageRepository = it }
        }

    val botRemoteConfigProvider: BotRemoteConfigProvider
        get() = _botRemoteConfigProvider ?: synchronized(this) {
            _botRemoteConfigProvider ?: StaticBotRemoteConfigProvider().also { _botRemoteConfigProvider = it }
        }

    val animeBotToolExecutor: AnimeBotToolExecutor
        get() = _animeBotToolExecutor ?: synchronized(this) {
            _animeBotToolExecutor ?: AnimeBotToolExecutor(
                animeRepository = repository,
                watchlistRepository = watchlistRepository,
                episodeGuideRepository = episodeGuideRepository,
                watchOrderRepository = watchOrderRepository,
                recommendationsRepository = recommendationsRepository,
                contentFilter = contentFilter
            ).also { _animeBotToolExecutor = it }
        }

    val animeBotGateway: AnimeBotGateway
        get() = _animeBotGateway ?: synchronized(this) {
            _animeBotGateway ?: FirebaseAnimeBotGateway(animeBotToolExecutor)
                .also { _animeBotGateway = it }
        }

    fun init(context: Context) {
        val appContext = context.applicationContext
        CanonlyAnalytics.init(appContext)
        synchronized(this) {
            _appContext = appContext
            val overridesStore = getOrCreateOverridesStore(appContext)
            val watchOrderGuidesStore = getOrCreateWatchOrderGuidesStore(appContext)
            if (_preferencesStore == null) {
                _preferencesStore = DataStorePreferencesStore(appContext)
            }
            if (_notificationPreferencesStore == null) {
                _notificationPreferencesStore = DataStoreNotificationPreferencesStore(appContext)
            }
            if (_suggestionsPreferencesStore == null) {
                _suggestionsPreferencesStore = DataStoreSuggestionsPreferencesStore(appContext)
            }
            if (_repository == null) {
                _repository = buildAniListRepository(
                    preferencesStore = _preferencesStore,
                    overridesStore = overridesStore
                )
            }
            if (_recommendationsRepository == null) {
                _recommendationsRepository = RecommendationsRepository(
                    remoteDataSource = getOrCreateAniListRemoteDataSource(),
                    animeRepository = _repository!!,
                    suggestionsStore = _suggestionsPreferencesStore!!,
                    contentFilter = contentFilter
                )
            }
            if (_airingScheduleRepository == null) {
                _airingScheduleRepository = AiringScheduleRepository(
                    remoteDataSource = getOrCreateAniListRemoteDataSource(),
                    contentFilter = contentFilter
                )
            }
            if (_watchOrderRepository == null) {
                _watchOrderRepository = WatchOrderRepository(
                    remoteDataSource = getOrCreateAniListRemoteDataSource(),
                    contentFilter = contentFilter,
                    guidesStore = watchOrderGuidesStore,
                    animeRepository = _repository!!
                )
            }
            if (_database == null) {
                _database = CanonlyDatabase.create(appContext)
            }
            val dao = _database!!.watchlistDao()
            if (_episodeGuideRepository == null) {
                _episodeGuideRepository = EpisodeGuideRepository(
                    dao = dao,
                    jikanDataSource = JikanRemoteDataSource(
                        api = JikanRemoteDataSource.createDefaultApi(),
                        rateLimiter = sharedJikanRateLimiter
                    ),
                    overridesStore = overridesStore
                )
            }
            if (_watchlistRepository == null) {
                _watchlistRepository = buildWatchlistRepository(dao = dao, appContext = appContext)
            }
            if (_authRepository == null) {
                _authRepository = AuthRepository(appContext)
            }
            if (_firestoreDataSource == null) {
                _firestoreDataSource = FirestoreSyncDataSource(appContext)
            }
            if (_syncCursorStore == null) {
                _syncCursorStore = DataStoreSyncCursorStore(appContext)
            }
            if (_syncCoordinator == null) {
                _syncCoordinator = WatchlistSyncCoordinator(
                    appContext = appContext,
                    authRepository = _authRepository!!,
                    watchlistRepository = _watchlistRepository!!,
                    firestoreDataSource = _firestoreDataSource!!,
                    syncCursorStore = _syncCursorStore!!
                )
            }
            if (_accountSyncController == null) {
                _accountSyncController = DefaultAccountSyncController(
                    authRepository = _authRepository!!,
                    watchlistRepository = _watchlistRepository!!,
                    firestoreDataSource = _firestoreDataSource!!,
                    syncCoordinator = _syncCoordinator!!,
                    syncCursorStore = _syncCursorStore!!,
                    onSessionReset = {
                        animeBotSessionStore.clearSession()
                        recentSearchesStore.clear()
                    }
                )
            }
            if (_botUsageStore == null) {
                _botUsageStore = DataStoreBotUsageStore(appContext)
            }
            if (_botCloudUsageDataSource == null) {
                _botCloudUsageDataSource = FirestoreBotCloudUsageDataSource(appContext)
            }
            if (_botUsageRepository == null) {
                _botUsageRepository = BotUsageRepository(
                    localStore = _botUsageStore!!,
                    cloudDataSource = _botCloudUsageDataSource!!
                )
            }
            if (_botRemoteConfigProvider == null) {
                _botRemoteConfigProvider = FirebaseBotRemoteConfigProvider()
            }
            if (_animeBotToolExecutor == null) {
                _animeBotToolExecutor = AnimeBotToolExecutor(
                    animeRepository = _repository!!,
                    watchlistRepository = _watchlistRepository!!,
                    episodeGuideRepository = _episodeGuideRepository,
                    watchOrderRepository = _watchOrderRepository!!,
                    recommendationsRepository = _recommendationsRepository!!,
                    contentFilter = contentFilter
                )
            }
            if (_animeBotGateway == null) {
                _animeBotGateway = FirebaseAnimeBotGateway(_animeBotToolExecutor!!)
            }
        }
        CanonlyNotifier.ensureChannelsCreated(appContext)
        containerScope.launch {
            val prefs = notificationPreferencesStore.getSnapshot()
            if (prefs.notificationsEnabled && CanonlyNotifier.hasNotificationPermission(appContext)) {
                NotificationScheduler.enqueuePeriodicEpisodeRefresh(appContext)
                NotificationScheduler.enqueuePeriodicNewSeasonCheck(appContext)
            } else if (!prefs.notificationsEnabled) {
                NotificationScheduler.cancelAllScheduledAlerts(appContext)
            }
        }
        startWatchlistSignalObserverIfNeeded()
    }

    private suspend fun refreshEpisodeAlerts() {
        val context = _appContext ?: return
        val prefs = notificationPreferencesStore.getSnapshot()
        if (prefs.notificationsEnabled && CanonlyNotifier.hasNotificationPermission(context)) {
            NotificationScheduler.syncMasterSchedule(context, true)
        }
    }

    @OptIn(FlowPreview::class)
    private fun startWatchlistSignalObserverIfNeeded() {
        if (_suggestionObserverStarted) return
        synchronized(this) {
            if (_suggestionObserverStarted) return
            _suggestionObserverStarted = true
        }
        containerScope.launch {
            WatchlistDetailsRepair(getOrCreateAniListRemoteDataSource(), watchlistRepository, contentFilter).watch()
        }
        containerScope.launch {
            // Ask for new air times only when the watched shows change, not after every episode.
            watchlistRepository.entries
                .map { entries ->
                    entries.filter { !it.isDeleted && it.watchStatus == WatchStatus.WATCHING }
                        .mapTo(HashSet()) { it.anilistId }
                }
                .distinctUntilChanged()
                .drop(1)
                .debounce(LIST_SETTLE_MS)
                .collect { refreshEpisodeAlerts() }
        }
        containerScope.launch {
            var initialized = false
            var previousSignals = emptyMap<Int, Pair<WatchStatus, Int?>>()
            watchlistRepository.entries.debounce(LIST_SETTLE_MS).collect { entries ->
                val currentSignals = entries
                    .filter { !it.isDeleted }
                    .associate { it.anilistId to (it.watchStatus to it.rating) }

                if (initialized) {
                    var signalChanges = 0
                    currentSignals.forEach { (id, currentPair) ->
                        val prev = previousSignals[id]
                        when {
                            prev == null -> signalChanges++
                            prev.first != WatchStatus.COMPLETED && currentPair.first == WatchStatus.COMPLETED -> signalChanges++
                            currentPair.second != null && prev.second != currentPair.second -> signalChanges++
                        }
                    }
                    if (signalChanges > 0) {
                        recommendationsRepository.recordWatchlistSignalMutation(entries, signalChanges)
                    }
                }
                previousSignals = currentSignals
                initialized = true
            }
        }
    }

    private fun getOrCreateOverridesStore(appContext: Context?): FillerOverridesStore {
        return _fillerOverridesStore ?: synchronized(this) {
            _fillerOverridesStore ?: (
                if (appContext != null) {
                    FillerOverridesStore.fromContext(appContext)
                } else {
                    FillerOverridesStore.createDefault()
                }
            ).also { _fillerOverridesStore = it }
        }
    }

    private fun getOrCreateWatchOrderGuidesStore(appContext: Context?): WatchOrderGuidesStore {
        return _watchOrderGuidesStore ?: synchronized(this) {
            _watchOrderGuidesStore ?: (
                if (appContext != null) {
                    WatchOrderGuidesStore.fromContext(appContext)
                } else {
                    WatchOrderGuidesStore.createDefault()
                }
            ).also { _watchOrderGuidesStore = it }
        }
    }

    private fun getOrCreateAniListRemoteDataSource(): AniListDataSource {
        return _aniListRemoteDataSource ?: synchronized(this) {
            _aniListRemoteDataSource ?: AniListRemoteDataSource(
                api = AniListRemoteDataSource.createDefaultApi()
            ).also { _aniListRemoteDataSource = it }
        }
    }

    private fun getOrCreateSampleRepository(
        preferencesStore: AppPreferencesStore?,
        overridesStore: FillerOverridesStore
    ): SampleAnimeRepository {
        return _sampleRepository ?: SampleAnimeRepository(
            contentFilter = contentFilter,
            preferencesStore = preferencesStore,
            fillerOverridesStore = overridesStore
        ).also { _sampleRepository = it }
    }

    private fun buildAniListRepository(
        preferencesStore: AppPreferencesStore?,
        overridesStore: FillerOverridesStore
    ): AnimeRepository {
        val sampleRepo = getOrCreateSampleRepository(preferencesStore, overridesStore)
        val remoteSource = getOrCreateAniListRemoteDataSource()
        return AniListRepository(
            sampleRepository = sampleRepo,
            remoteDataSource = remoteSource,
            contentFilter = contentFilter,
            partialNameSearch = jikanNameSearch::findIds
        )
    }

    private fun buildWatchlistRepository(
        dao: WatchlistDao,
        appContext: Context?
    ): WatchlistRepository {
        val overridesStore = getOrCreateOverridesStore(appContext)
        val sampleRepo = getOrCreateSampleRepository(preferencesStore = null, overridesStore = overridesStore)
        if (_episodeGuideRepository == null) {
            _episodeGuideRepository = EpisodeGuideRepository(
                dao = dao,
                jikanDataSource = JikanRemoteDataSource(
                    api = JikanRemoteDataSource.createDefaultApi(),
                    rateLimiter = sharedJikanRateLimiter
                ),
                overridesStore = overridesStore
            )
        }
        val guideRepo = _episodeGuideRepository!!
        val coreProvider: (Int) -> List<com.canonly.app.model.Episode> = { anilistId ->
            sampleRepo.animeCatalog.value
                .firstOrNull { it.anilistId == anilistId && it.isCoreCatalog }
                ?.episodes
                .orEmpty()
        }
        return WatchlistRepository(
            dao = dao,
            coreGuideProvider = coreProvider,
            episodeGuideProvider = { anilistId ->
                guideRepo.getMergedGuideEpisodes(anilistId).ifEmpty { coreProvider(anilistId) }
            },
            onLocalMutation = {
                _syncCoordinator?.onLocalWatchlistMutated()
                val ctx = _appContext
                if (ctx != null) {
                    com.canonly.app.widget.CanonlyWidgetUpdater.refreshAllAsync(ctx)
                }
            },
            onEntryWatchlisted = { target ->
                guideRepo.prefetchWatchlistedGuideAsync(target)
            }
        )
    }

    fun viewModelFactory(animeId: String = ""): ViewModelProvider.Factory =
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return when {
                    modelClass.isAssignableFrom(HomeViewModel::class.java) ->
                        HomeViewModel(
                            repository = repository,
                            watchlistRepository = watchlistRepository,
                            contentFilter = contentFilter,
                            accountSyncController = accountSyncController,
                            episodeGuideRepository = episodeGuideRepository,
                            airingScheduleRepository = airingScheduleRepository,
                            notificationPreferencesStore = notificationPreferencesStore,
                            recommendationsRepository = recommendationsRepository,
                            computeContext = Dispatchers.Default
                        ) as T
                    modelClass.isAssignableFrom(ForYouViewModel::class.java) ->
                        ForYouViewModel(
                            repository = repository,
                            watchlistRepository = watchlistRepository,
                            recommendationsRepository = recommendationsRepository
                        ) as T
                    modelClass.isAssignableFrom(SearchViewModel::class.java) ->
                        SearchViewModel(
                            repository = repository,
                            watchlistRepository = watchlistRepository,
                            contentFilter = contentFilter,
                            episodeGuideRepository = episodeGuideRepository,
                            recentSearchesStore = recentSearchesStore,
                            computeContext = Dispatchers.Default
                        ) as T
                    modelClass.isAssignableFrom(MyListViewModel::class.java) ->
                        MyListViewModel(
                            repository = repository,
                            watchlistRepository = watchlistRepository,
                            contentFilter = contentFilter,
                            episodeGuideRepository = episodeGuideRepository,
                            computeContext = Dispatchers.Default
                        ) as T
                    modelClass.isAssignableFrom(CalendarViewModel::class.java) ->
                        CalendarViewModel(
                            repository = repository,
                            watchlistRepository = watchlistRepository,
                            airingScheduleRepository = airingScheduleRepository,
                            notificationPreferencesStore = notificationPreferencesStore,
                            appContext = _appContext
                        ) as T
                    modelClass.isAssignableFrom(BotViewModel::class.java) ->
                        BotViewModel(
                            repository = repository,
                            watchlistRepository = watchlistRepository,
                            accountSyncController = accountSyncController,
                            botUsageRepository = botUsageRepository,
                            remoteConfigProvider = botRemoteConfigProvider,
                            botGateway = animeBotGateway,
                            sessionStore = animeBotSessionStore
                        ) as T
                    modelClass.isAssignableFrom(ProfileViewModel::class.java) ->
                        ProfileViewModel(
                            repository = repository,
                            watchlistRepository = watchlistRepository,
                            contentFilter = contentFilter,
                            accountSyncController = accountSyncController,
                            episodeGuideRepository = episodeGuideRepository,
                            notificationPreferencesStore = notificationPreferencesStore,
                            appContext = _appContext
                        ) as T
                    modelClass.isAssignableFrom(AnimeDetailViewModel::class.java) ->
                        AnimeDetailViewModel(
                            animeId = animeId,
                            repository = repository,
                            watchlistRepository = watchlistRepository,
                            contentFilter = contentFilter,
                            episodeGuideRepository = episodeGuideRepository,
                            notificationPreferencesStore = notificationPreferencesStore,
                            recommendationsRepository = recommendationsRepository,
                            botSessionStore = animeBotSessionStore,
                            appContext = _appContext,
                            computeContext = Dispatchers.Default
                        ) as T
                    modelClass.isAssignableFrom(WatchOrderViewModel::class.java) ->
                        WatchOrderViewModel(
                            animeId = animeId,
                            repository = repository,
                            watchlistRepository = watchlistRepository,
                            watchOrderRepository = watchOrderRepository,
                            botSessionStore = animeBotSessionStore
                        ) as T
                    else -> throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
                }
            }
        }
}

private class InMemoryNotificationPreferencesStore : NotificationPreferencesStore {
    private val state = MutableStateFlow(NotificationPreferences())
    override val preferencesFlow: Flow<NotificationPreferences> = state.asStateFlow()
    override suspend fun getSnapshot(): NotificationPreferences = state.value
    override suspend fun setNotificationsEnabled(enabled: Boolean) {
        state.value = state.value.copy(notificationsEnabled = enabled)
    }

    override suspend fun toggleMuted(anilistId: Int): Boolean {
        val muted = anilistId !in state.value.mutedAnilistIds
        setMuted(anilistId, muted)
        return muted
    }

    override suspend fun setMuted(anilistId: Int, muted: Boolean) {
        val updated = if (muted) {
            state.value.mutedAnilistIds + anilistId
        } else {
            state.value.mutedAnilistIds - anilistId
        }
        state.value = state.value.copy(mutedAnilistIds = updated)
    }

    override suspend fun markSequelsNotified(sequelAnilistIds: Collection<Int>) {
        if (sequelAnilistIds.isEmpty()) return
        state.value = state.value.copy(notifiedSequelIds = state.value.notifiedSequelIds + sequelAnilistIds)
    }
}

private class FallbackInMemoryWatchlistDao : WatchlistDao {
    private val entriesState = MutableStateFlow<Map<Int, ListEntryEntity>>(emptyMap())
    private val watchedState = MutableStateFlow<List<WatchedEpisodeEntity>>(emptyList())
    private val guidesState = MutableStateFlow<List<EpisodeGuideEntity>>(emptyList())

    override fun observeAllEntries(): Flow<List<ListEntryEntity>> =
        entriesState.map { map ->
            map.values.filter { !it.isDeleted }.sortedByDescending { it.updatedAt }
        }

    override fun observeEntry(anilistId: Int): Flow<ListEntryEntity?> =
        entriesState.map { map -> map[anilistId]?.takeIf { !it.isDeleted } }

    override fun observeAllWatchedEpisodes(): Flow<List<WatchedEpisodeEntity>> =
        watchedState.map { list -> list.sortedBy { it.episodeNumber } }

    override fun observeWatchedEpisodes(anilistId: Int): Flow<List<WatchedEpisodeEntity>> =
        watchedState.map { list -> list.filter { it.anilistId == anilistId }.sortedBy { it.episodeNumber } }

    override fun observeAllEpisodeGuides(): Flow<List<EpisodeGuideEntity>> =
        guidesState.map { list ->
            list.sortedWith(compareBy<EpisodeGuideEntity> { it.anilistId }.thenBy { it.episodeNumber })
        }

    override fun observeEpisodeGuides(anilistId: Int): Flow<List<EpisodeGuideEntity>> =
        guidesState.map { list -> list.filter { it.anilistId == anilistId }.sortedBy { it.episodeNumber } }

    override fun observePendingSyncCount(): Flow<Int> =
        entriesState.map { map -> map.values.count { it.needsSync } }

    override suspend fun getPendingSyncCount(): Int =
        entriesState.value.values.count { it.needsSync }

    override suspend fun getPendingSyncEntries(): List<ListEntryEntity> =
        entriesState.value.values.filter { it.needsSync }

    override suspend fun getAllEntriesIncludingDeleted(): List<ListEntryEntity> =
        entriesState.value.values.toList()

    override suspend fun getEntry(anilistId: Int): ListEntryEntity? = entriesState.value[anilistId]

    override suspend fun getWatchedEpisodes(anilistId: Int): List<WatchedEpisodeEntity> =
        watchedState.value.filter { it.anilistId == anilistId }.sortedBy { it.episodeNumber }

    override suspend fun getEpisodeGuides(anilistId: Int): List<EpisodeGuideEntity> =
        guidesState.value.filter { it.anilistId == anilistId }.sortedBy { it.episodeNumber }

    override suspend fun insertEntry(entry: ListEntryEntity) {
        entriesState.value = entriesState.value + (entry.anilistId to entry)
    }

    override suspend fun updateEntry(entry: ListEntryEntity) {
        entriesState.value = entriesState.value + (entry.anilistId to entry)
    }

    override suspend fun insertWatchedEpisodes(episodes: List<WatchedEpisodeEntity>) {
        if (episodes.isEmpty()) return
        val existingKeys = watchedState.value.mapTo(HashSet()) { it.anilistId to it.episodeNumber }
        val newItems = episodes.filter { (it.anilistId to it.episodeNumber) !in existingKeys }
        if (newItems.isNotEmpty()) {
            watchedState.value = watchedState.value + newItems
        }
    }

    override suspend fun deleteWatchedEpisodesFrom(anilistId: Int, fromEpisode: Int) {
        watchedState.value = watchedState.value.filterNot {
            it.anilistId == anilistId && it.episodeNumber >= fromEpisode
        }
    }

    override suspend fun deleteAllWatchedEpisodes(anilistId: Int) {
        watchedState.value = watchedState.value.filterNot { it.anilistId == anilistId }
    }

    override suspend fun deleteEntry(anilistId: Int) {
        deleteAllWatchedEpisodes(anilistId)
        deleteEpisodeGuides(anilistId)
        entriesState.value = entriesState.value - anilistId
    }

    override suspend fun markNeedsSync(anilistId: Int) {
        val current = entriesState.value[anilistId] ?: return
        entriesState.value = entriesState.value + (anilistId to current.copy(needsSync = true))
    }

    override suspend fun clearNeedsSyncIfUnchanged(anilistId: Int, syncedUpdatedAt: Long) {
        val current = entriesState.value[anilistId] ?: return
        if (current.updatedAt == syncedUpdatedAt) {
            entriesState.value = entriesState.value + (anilistId to current.copy(needsSync = false))
        }
    }

    override suspend fun insertEpisodeGuides(episodes: List<EpisodeGuideEntity>) {
        if (episodes.isEmpty()) return
        val incomingKeys = episodes.mapTo(HashSet()) { it.anilistId to it.episodeNumber }
        guidesState.value = guidesState.value.filterNot { (it.anilistId to it.episodeNumber) in incomingKeys } + episodes
    }

    override suspend fun deleteEpisodeGuides(anilistId: Int) {
        guidesState.value = guidesState.value.filterNot { it.anilistId == anilistId }
    }

    override suspend fun deleteAllEpisodeGuidesGlobal() {
        guidesState.value = emptyList()
    }

    override suspend fun saveEpisodeGuidesIfWatchlisted(
        anilistId: Int,
        episodes: List<EpisodeGuideEntity>
    ): Boolean {
        val activeEntry = entriesState.value[anilistId]?.takeIf { !it.isDeleted } ?: return false
        deleteEpisodeGuides(activeEntry.anilistId)
        insertEpisodeGuides(episodes)
        return true
    }

    override suspend fun deleteAllWatchedEpisodesGlobal() {
        watchedState.value = emptyList()
    }

    override suspend fun deleteAllEntriesGlobal() {
        entriesState.value = emptyMap()
    }

    override suspend fun softDeleteEntryAndEpisodes(anilistId: Int, updatedAt: Long) {
        val current = entriesState.value[anilistId] ?: return
        entriesState.value = entriesState.value + (
            anilistId to current.copy(
                currentEpisode = 0,
                rating = null,
                startedAt = null,
                completedAt = null,
                updatedAt = updatedAt,
                isDeleted = true,
                needsSync = true
            )
        )
        deleteAllWatchedEpisodes(anilistId)
        deleteEpisodeGuides(anilistId)
    }
}
