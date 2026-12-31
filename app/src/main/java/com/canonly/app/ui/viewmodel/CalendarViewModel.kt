package com.canonly.app.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.canonly.app.data.AnimeRepository
import com.canonly.app.data.anilist.AiringScheduleRepository
import com.canonly.app.data.watchlist.WatchlistRepository
import com.canonly.app.model.AiringDay
import com.canonly.app.model.AiringEntry
import com.canonly.app.model.CalendarFilterMode
import com.canonly.app.model.Episode
import com.canonly.app.model.WatchStatus
import com.canonly.app.notifications.NotificationPreferencesStore
import com.canonly.app.notifications.NotificationScheduler
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class CalendarUiState(
    val days: List<AiringDay> = emptyList(),
    val selectedDayId: String = "",
    val selectedDay: AiringDay? = null,
    val filterMode: CalendarFilterMode = CalendarFilterMode.ALL_AIRING,
    val dateRangeLabel: String = "",
    val totalEntriesInFilter: Int = 0,
    val isLoading: Boolean = true,
    val isLoadingMoreDays: Boolean = false,
    val canLoadMoreDays: Boolean = false,
    val errorMessage: String? = null,
    val notificationsEnabled: Boolean = true,
    val isNightMode: Boolean = false
)

class CalendarViewModel(
    private val repository: AnimeRepository,
    private val watchlistRepository: WatchlistRepository,
    private val airingScheduleRepository: AiringScheduleRepository,
    private val notificationPreferencesStore: NotificationPreferencesStore,
    private val appContext: Context? = null,
    computeContext: CoroutineContext = EmptyCoroutineContext
) : ViewModel() {

    private val selectedDayIdFlow = MutableStateFlow("")
    private val explicitFilterModeFlow = MutableStateFlow<CalendarFilterMode?>(null)

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events: SharedFlow<String> = _events.asSharedFlow()

    init {
        retry(force = false)
    }

    fun retry(force: Boolean = true) {
        viewModelScope.launch {
            airingScheduleRepository.loadDays(FIRST_DAYS, force = force)
        }
    }

    /** The user is near the end of the row of days: get one more week, up to four weeks. */
    fun loadMoreDays() {
        val state = airingScheduleRepository.state.value
        if (state.isLoading || state.daysLoaded == 0 || state.daysLoaded >= AiringScheduleRepository.MAX_DAYS) return
        viewModelScope.launch {
            airingScheduleRepository.loadDays(state.daysLoaded + AiringScheduleRepository.DAYS_PER_LOAD)
        }
    }

    private companion object {
        const val FIRST_DAYS = 14
    }

    val uiState: StateFlow<CalendarUiState> = combine(
        combine(
            airingScheduleRepository.state,
            // The calendar only cares which shows are in which part of the list, not how far they are
            watchlistRepository.entries.distinctUntilChangedBy { entries ->
                entries.associate { it.anilistId to it.watchStatus }
            },
            notificationPreferencesStore.preferencesFlow
        ) { scheduleState, entries, notifPrefs ->
            Triple(scheduleState, entries, notifPrefs)
        },
        combine(
            repository.preferences,
            selectedDayIdFlow,
            explicitFilterModeFlow
        ) { prefs, selectedDayId, explicitFilter ->
            Triple(prefs, selectedDayId, explicitFilter)
        }
    ) { (scheduleState, entries, notifPrefs), (prefs, selectedId, explicitFilter) ->
        val hasWatching = entries.any { !it.isDeleted && it.watchStatus == WatchStatus.WATCHING }
        val activeFilter = explicitFilter ?: if (hasWatching) {
            CalendarFilterMode.MY_SHOWS
        } else {
            CalendarFilterMode.ALL_AIRING
        }

        val dayCount = scheduleState.daysLoaded.coerceAtLeast(AiringScheduleRepository.DAYS_PER_LOAD)
        val days = airingScheduleRepository.buildAiringDays(
            items = scheduleState.items,
            watchlistEntries = entries,
            filterMode = activeFilter,
            mutedAnilistIds = notifPrefs.mutedAnilistIds,
            notificationsEnabled = notifPrefs.notificationsEnabled,
            dayCount = dayCount
        )
        val currentDay = days.firstOrNull { it.id == selectedId } ?: days.firstOrNull()
        val totalEntries = days.sumOf { it.entries.size }

        CalendarUiState(
            days = days,
            selectedDayId = currentDay?.id ?: selectedId,
            selectedDay = currentDay,
            filterMode = activeFilter,
            dateRangeLabel = airingScheduleRepository.formatDateRangeLabel(dayCount),
            totalEntriesInFilter = totalEntries,
            isLoading = scheduleState.isLoading && scheduleState.items.isEmpty(),
            isLoadingMoreDays = scheduleState.isLoading && scheduleState.items.isNotEmpty(),
            canLoadMoreDays = scheduleState.daysLoaded in 1 until AiringScheduleRepository.MAX_DAYS,
            errorMessage = if (scheduleState.items.isEmpty()) scheduleState.errorMessage else null,
            notificationsEnabled = notifPrefs.notificationsEnabled,
            isNightMode = prefs.isNightMode
        )
    }.flowOn(computeContext)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CalendarUiState())

    fun selectDay(dayId: String) {
        selectedDayIdFlow.value = dayId
    }

    fun selectFilterMode(mode: CalendarFilterMode) {
        explicitFilterModeFlow.value = mode
    }

    /** The user tapped a bell and then allowed notifications: alerts must end up on. */
    fun enableBellForEntry(entry: AiringEntry) {
        val aniId = entry.anilistId ?: return
        viewModelScope.launch {
            notificationPreferencesStore.setNotificationsEnabled(true)
            notificationPreferencesStore.setMuted(aniId, false)
            appContext?.let { NotificationScheduler.syncMasterSchedule(it, true) }
            _events.tryEmit("Episode alerts enabled for ${entry.title}")
        }
    }

    fun toggleBellForEntry(entry: AiringEntry) {
        val aniId = entry.anilistId ?: return
        viewModelScope.launch {
            val prefs = notificationPreferencesStore.getSnapshot()
            if (!prefs.notificationsEnabled) {
                notificationPreferencesStore.setNotificationsEnabled(true)
                notificationPreferencesStore.setMuted(aniId, false)
                appContext?.let { NotificationScheduler.syncMasterSchedule(it, true) }
                _events.tryEmit("Episode alerts enabled for ${entry.title}")
            } else {
                val isNowMuted = notificationPreferencesStore.toggleMuted(aniId)
                if (isNowMuted) {
                    appContext?.let { NotificationScheduler.cancelForAnime(it, aniId) }
                    _events.tryEmit("Notifications muted for ${entry.title}")
                } else {
                    appContext?.let { NotificationScheduler.syncMasterSchedule(it, true) }
                    _events.tryEmit("Episode alerts enabled for ${entry.title}")
                }
            }
        }
    }

    fun onNotificationPermissionDenied() {
        _events.tryEmit("Allow notifications in Settings to receive episode alerts")
    }

    fun toggleNightMode() = repository.toggleNightMode()
}
