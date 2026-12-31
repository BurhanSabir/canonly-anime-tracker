package com.canonly.app.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewmodel.CreationExtras
import com.canonly.app.data.CanonlyContainer
import kotlinx.coroutines.Dispatchers

/**
 * Makes the ViewModel of each screen. Building the lists of a screen happens on a background thread
 * ([Dispatchers.Default]), so a long list never blocks scrolling.
 */
class CanonlyViewModelFactory(private val animeId: String = "") : ViewModelProvider.Factory {

    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
        val appContext = extras[APPLICATION_KEY]
        return with(CanonlyContainer) {
            when (modelClass) {
                HomeViewModel::class.java -> HomeViewModel(
                    repository = repository,
                    watchlistRepository = watchlistRepository,
                    contentFilter = contentFilter,
                    accountSyncController = accountSyncController,
                    episodeGuideRepository = episodeGuideRepository,
                    airingScheduleRepository = airingScheduleRepository,
                    notificationPreferencesStore = notificationPreferencesStore,
                    recommendationsRepository = recommendationsRepository,
                    computeContext = Dispatchers.Default
                )
                ForYouViewModel::class.java -> ForYouViewModel(
                    repository = repository,
                    watchlistRepository = watchlistRepository,
                    recommendationsRepository = recommendationsRepository,
                    computeContext = Dispatchers.Default
                )
                SearchViewModel::class.java -> SearchViewModel(
                    repository = repository,
                    watchlistRepository = watchlistRepository,
                    contentFilter = contentFilter,
                    episodeGuideRepository = episodeGuideRepository,
                    recentSearchesStore = recentSearchesStore,
                    computeContext = Dispatchers.Default
                )
                MyListViewModel::class.java -> MyListViewModel(
                    repository = repository,
                    watchlistRepository = watchlistRepository,
                    contentFilter = contentFilter,
                    episodeGuideRepository = episodeGuideRepository,
                    computeContext = Dispatchers.Default
                )
                CalendarViewModel::class.java -> CalendarViewModel(
                    repository = repository,
                    watchlistRepository = watchlistRepository,
                    airingScheduleRepository = airingScheduleRepository,
                    notificationPreferencesStore = notificationPreferencesStore,
                    appContext = appContext,
                    computeContext = Dispatchers.Default
                )
                BotViewModel::class.java -> BotViewModel(
                    repository = repository,
                    watchlistRepository = watchlistRepository,
                    accountSyncController = accountSyncController,
                    botUsageRepository = botUsageRepository,
                    remoteConfigProvider = botRemoteConfigProvider,
                    botGateway = animeBotGateway,
                    sessionStore = animeBotSessionStore,
                    reportSender = botReportSender
                )
                ProfileViewModel::class.java -> ProfileViewModel(
                    repository = repository,
                    watchlistRepository = watchlistRepository,
                    accountSyncController = accountSyncController,
                    episodeGuideRepository = episodeGuideRepository,
                    notificationPreferencesStore = notificationPreferencesStore,
                    appContext = appContext
                )
                AnimeDetailViewModel::class.java -> AnimeDetailViewModel(
                    animeId = animeId,
                    repository = repository,
                    watchlistRepository = watchlistRepository,
                    contentFilter = contentFilter,
                    episodeGuideRepository = episodeGuideRepository,
                    notificationPreferencesStore = notificationPreferencesStore,
                    recommendationsRepository = recommendationsRepository,
                    botSessionStore = animeBotSessionStore,
                    appContext = appContext,
                    computeContext = Dispatchers.Default
                )
                WatchOrderViewModel::class.java -> WatchOrderViewModel(
                    animeId = animeId,
                    repository = repository,
                    watchlistRepository = watchlistRepository,
                    watchOrderRepository = watchOrderRepository,
                    botSessionStore = animeBotSessionStore,
                    computeContext = Dispatchers.Default
                )
                else -> throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
            } as T
        }
    }
}
