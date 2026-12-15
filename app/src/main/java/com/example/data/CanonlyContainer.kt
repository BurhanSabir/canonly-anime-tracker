package com.example.data

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.example.ui.viewmodel.AnimeDetailViewModel
import com.example.ui.viewmodel.BotViewModel
import com.example.ui.viewmodel.CalendarViewModel
import com.example.ui.viewmodel.HomeViewModel
import com.example.ui.viewmodel.ProfileViewModel
import com.example.ui.viewmodel.SearchViewModel
import com.example.ui.viewmodel.WatchOrderViewModel

/**
 * Simple constructor-injection container holding the shared AnimeRepository and ContentFilter.
 * Swapping SampleAnimeRepository for an AniListRepository requires changing only this binding.
 */
object CanonlyContainer {
    val contentFilter: ContentFilter = ContentFilter()

    @Volatile
    private var _repository: AnimeRepository? = null

    val repository: AnimeRepository
        get() = _repository ?: SampleAnimeRepository(contentFilter).also { _repository = it }

    fun init(context: Context) {
        if (_repository == null) {
            synchronized(this) {
                if (_repository == null) {
                    val store = DataStorePreferencesStore(context.applicationContext)
                    _repository = SampleAnimeRepository(
                        contentFilter = contentFilter,
                        preferencesStore = store
                    )
                }
            }
        }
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
                        AnimeDetailViewModel(animeId, repository) as T
                    modelClass.isAssignableFrom(WatchOrderViewModel::class.java) ->
                        WatchOrderViewModel(animeId, repository) as T
                    else -> throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
                }
            }
        }
}
