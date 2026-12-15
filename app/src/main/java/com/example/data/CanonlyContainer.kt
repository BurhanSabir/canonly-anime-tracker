package com.example.data

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.example.data.anilist.AniListRemoteDataSource
import com.example.ui.viewmodel.AnimeDetailViewModel
import com.example.ui.viewmodel.BotViewModel
import com.example.ui.viewmodel.CalendarViewModel
import com.example.ui.viewmodel.HomeViewModel
import com.example.ui.viewmodel.ProfileViewModel
import com.example.ui.viewmodel.SearchViewModel
import com.example.ui.viewmodel.WatchOrderViewModel

/**
 * Simple constructor-injection container holding the shared AnimeRepository and ContentFilter.
 * OkHttp disables disk caching for AniList API calls, while Coil retains its standard image disk cache.
 */
object CanonlyContainer {
    val contentFilter: ContentFilter = ContentFilter()

    @Volatile
    private var _repository: AnimeRepository? = null

    val repository: AnimeRepository
        get() = _repository ?: buildRepository(preferencesStore = null).also { _repository = it }

    fun init(context: Context) {
        val appContext = context.applicationContext
        if (_repository == null) {
            synchronized(this) {
                if (_repository == null) {
                    val store = DataStorePreferencesStore(appContext)
                    _repository = buildRepository(preferencesStore = store)
                }
            }
        }
    }

    private fun buildRepository(preferencesStore: AppPreferencesStore?): AnimeRepository {
        val sampleRepo = SampleAnimeRepository(
            contentFilter = contentFilter,
            preferencesStore = preferencesStore
        )
        val remoteSource = AniListRemoteDataSource(
            api = AniListRemoteDataSource.createDefaultApi()
        )
        return AniListRepository(
            sampleRepository = sampleRepo,
            remoteDataSource = remoteSource,
            contentFilter = contentFilter
        )
    }

    fun viewModelFactory(animeId: String = ""): ViewModelProvider.Factory =
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return when {
                    modelClass.isAssignableFrom(HomeViewModel::class.java) ->
                        HomeViewModel(repository, contentFilter) as T
                    modelClass.isAssignableFrom(SearchViewModel::class.java) ->
                        SearchViewModel(repository, contentFilter) as T
                    modelClass.isAssignableFrom(CalendarViewModel::class.java) ->
                        CalendarViewModel(repository, contentFilter) as T
                    modelClass.isAssignableFrom(BotViewModel::class.java) ->
                        BotViewModel(repository) as T
                    modelClass.isAssignableFrom(ProfileViewModel::class.java) ->
                        ProfileViewModel(repository, contentFilter) as T
                    modelClass.isAssignableFrom(AnimeDetailViewModel::class.java) ->
                        AnimeDetailViewModel(animeId, repository, contentFilter) as T
                    modelClass.isAssignableFrom(WatchOrderViewModel::class.java) ->
                        WatchOrderViewModel(animeId, repository) as T
                    else -> throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
                }
            }
        }
}
