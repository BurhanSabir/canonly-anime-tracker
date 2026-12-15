package com.example.data

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.example.data.anilist.AniListRemoteDataSource
import com.example.data.watchlist.CanonlyDatabase
import com.example.data.watchlist.ListEntryEntity
import com.example.data.watchlist.WatchedEpisodeEntity
import com.example.data.watchlist.WatchlistDao
import com.example.data.watchlist.WatchlistRepository
import com.example.ui.viewmodel.AnimeDetailViewModel
import com.example.ui.viewmodel.BotViewModel
import com.example.ui.viewmodel.CalendarViewModel
import com.example.ui.viewmodel.HomeViewModel
import com.example.ui.viewmodel.ProfileViewModel
import com.example.ui.viewmodel.SearchViewModel
import com.example.ui.viewmodel.WatchOrderViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

/**
 * Simple constructor-injection container holding AnimeRepository, WatchlistRepository (Room), and ContentFilter.
 * AniListRepository stays strictly in-memory for API calls; WatchlistRepository owns Room persistence.
 */
object CanonlyContainer {
    val contentFilter: ContentFilter = ContentFilter()

    @Volatile
    private var _sampleRepository: SampleAnimeRepository? = null

    @Volatile
    private var _repository: AnimeRepository? = null

    @Volatile
    private var _database: CanonlyDatabase? = null

    @Volatile
    private var _watchlistRepository: WatchlistRepository? = null

    val repository: AnimeRepository
        get() = _repository ?: synchronized(this) {
            _repository ?: buildAniListRepository(preferencesStore = null).also { _repository = it }
        }

    val watchlistRepository: WatchlistRepository
        get() = _watchlistRepository ?: synchronized(this) {
            _watchlistRepository ?: buildWatchlistRepository(dao = FallbackInMemoryWatchlistDao()).also {
                _watchlistRepository = it
            }
        }

    fun init(context: Context) {
        val appContext = context.applicationContext
        synchronized(this) {
            if (_repository == null) {
                val store = DataStorePreferencesStore(appContext)
                _repository = buildAniListRepository(preferencesStore = store)
            }
            if (_database == null) {
                _database = CanonlyDatabase.create(appContext)
            }
            if (_watchlistRepository == null) {
                _watchlistRepository = buildWatchlistRepository(dao = _database!!.watchlistDao())
            }
        }
    }

    private fun getOrCreateSampleRepository(preferencesStore: AppPreferencesStore?): SampleAnimeRepository {
        return _sampleRepository ?: SampleAnimeRepository(
            contentFilter = contentFilter,
            preferencesStore = preferencesStore
        ).also { _sampleRepository = it }
    }

    private fun buildAniListRepository(preferencesStore: AppPreferencesStore?): AnimeRepository {
        val sampleRepo = getOrCreateSampleRepository(preferencesStore)
        val remoteSource = AniListRemoteDataSource(
            api = AniListRemoteDataSource.createDefaultApi()
        )
        return AniListRepository(
            sampleRepository = sampleRepo,
            remoteDataSource = remoteSource,
            contentFilter = contentFilter
        )
    }

    private fun buildWatchlistRepository(dao: WatchlistDao): WatchlistRepository {
        val sampleRepo = getOrCreateSampleRepository(preferencesStore = null)
        return WatchlistRepository(
            dao = dao,
            coreGuideProvider = { anilistId ->
                sampleRepo.animeCatalog.value
                    .firstOrNull { it.anilistId == anilistId && it.isCoreCatalog }
                    ?.episodes
                    .orEmpty()
            }
        )
    }

    fun viewModelFactory(animeId: String = ""): ViewModelProvider.Factory =
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return when {
                    modelClass.isAssignableFrom(HomeViewModel::class.java) ->
                        HomeViewModel(repository, watchlistRepository, contentFilter) as T
                    modelClass.isAssignableFrom(SearchViewModel::class.java) ->
                        SearchViewModel(repository, watchlistRepository, contentFilter) as T
                    modelClass.isAssignableFrom(CalendarViewModel::class.java) ->
                        CalendarViewModel(repository, contentFilter) as T
                    modelClass.isAssignableFrom(BotViewModel::class.java) ->
                        BotViewModel(repository, watchlistRepository) as T
                    modelClass.isAssignableFrom(ProfileViewModel::class.java) ->
                        ProfileViewModel(repository, watchlistRepository, contentFilter) as T
                    modelClass.isAssignableFrom(AnimeDetailViewModel::class.java) ->
                        AnimeDetailViewModel(animeId, repository, watchlistRepository, contentFilter) as T
                    modelClass.isAssignableFrom(WatchOrderViewModel::class.java) ->
                        WatchOrderViewModel(animeId, repository) as T
                    else -> throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
                }
            }
        }
}

private class FallbackInMemoryWatchlistDao : WatchlistDao {
    private val entriesState = MutableStateFlow<Map<Int, ListEntryEntity>>(emptyMap())
    private val watchedState = MutableStateFlow<List<WatchedEpisodeEntity>>(emptyList())

    override fun observeAllEntries(): Flow<List<ListEntryEntity>> =
        entriesState.map { map -> map.values.sortedByDescending { it.updatedAt } }

    override fun observeEntry(anilistId: Int): Flow<ListEntryEntity?> =
        entriesState.map { map -> map[anilistId] }

    override fun observeAllWatchedEpisodes(): Flow<List<WatchedEpisodeEntity>> =
        watchedState.map { list -> list.sortedBy { it.episodeNumber } }

    override fun observeWatchedEpisodes(anilistId: Int): Flow<List<WatchedEpisodeEntity>> =
        watchedState.map { list -> list.filter { it.anilistId == anilistId }.sortedBy { it.episodeNumber } }

    override suspend fun getEntry(anilistId: Int): ListEntryEntity? = entriesState.value[anilistId]

    override suspend fun getWatchedEpisodes(anilistId: Int): List<WatchedEpisodeEntity> =
        watchedState.value.filter { it.anilistId == anilistId }.sortedBy { it.episodeNumber }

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
        entriesState.value = entriesState.value - anilistId
    }
}
