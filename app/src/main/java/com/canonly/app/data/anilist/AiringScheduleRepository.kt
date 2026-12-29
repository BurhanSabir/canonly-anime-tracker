package com.canonly.app.data.anilist

import androidx.compose.ui.graphics.Color
import com.canonly.app.data.AniListRepository
import com.canonly.app.data.ContentFilter
import com.canonly.app.data.watchlist.ListEntryEntity
import com.canonly.app.model.AiringDay
import com.canonly.app.model.AiringEntry
import com.canonly.app.model.CalendarFilterMode
import com.canonly.app.model.WatchStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class ScheduledAiringEpisode(
    val scheduleId: Int,
    val anilistId: Int,
    val malId: Int?,
    val animeId: String,
    val title: String,
    val monogram: String,
    val coverImageUrl: String?,
    val accentColor: Color,
    val format: String,
    val totalEpisodes: Int?,
    val episodeNumber: Int,
    val airingAtSeconds: Long,
    val popularity: Int = 0
)

data class AiringScheduleState(
    val items: List<ScheduledAiringEpisode> = emptyList(),
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val lastFetchedAtMillis: Long = 0L,
    val weekStartMillis: Long = 0L,
    /** How many days, from today, [items] covers. */
    val daysLoaded: Int = 0
)

/**
 * Memory-only repository fetching and grouping the AniList airing schedule. It loads one week
 * at a time, up to four weeks, in the user's local timezone. All media entries pass through ContentFilter.
 */
class AiringScheduleRepository(
    private val remoteDataSource: AniListDataSource,
    private val contentFilter: ContentFilter = ContentFilter(),
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val timeZoneProvider: () -> TimeZone = { TimeZone.getDefault() }
) {
    private val refreshMutex = Mutex()
    private val _state = MutableStateFlow(AiringScheduleState())
    val state: StateFlow<AiringScheduleState> = _state.asStateFlow()

    suspend fun refreshWeek(force: Boolean = false): Result<List<ScheduledAiringEpisode>> =
        loadDays(DAYS_PER_LOAD, force)

    /** Makes sure the first [days] days are here. Days that are already loaded and fresh are kept. */
    suspend fun loadDays(days: Int, force: Boolean = false): Result<List<ScheduledAiringEpisode>> {
        return refreshMutex.withLock {
            val now = clock()
            val tz = timeZoneProvider()
            val todayMillis = computeDayBoundsSeconds(now, tz, 0, 1).first * 1_000L
            val wanted = days.coerceIn(DAYS_PER_LOAD, MAX_DAYS)

            val current = _state.value
            val isSameDay = current.weekStartMillis == todayMillis
            val isFresh = !force && isSameDay && current.items.isNotEmpty() &&
                (now - current.lastFetchedAtMillis) < CACHE_TTL_MS
            if (isFresh && current.daysLoaded >= wanted) {
                return@withLock Result.success(current.items)
            }

            var items = if (isFresh) current.items else emptyList()
            var loaded = if (isFresh) current.daysLoaded else 0
            val goal = maxOf(wanted, current.daysLoaded)
            val fetchedAt = if (isFresh) current.lastFetchedAtMillis else now
            _state.value = current.copy(isLoading = true, errorMessage = null)

            return@withLock try {
                while (loaded < goal) {
                    val until = minOf(loaded + DAYS_PER_LOAD, goal)
                    val (startSeconds, endSeconds) = computeDayBoundsSeconds(now, tz, loaded, until)
                    val newItems = remoteDataSource.fetchAiringSchedules(
                        airingAtGreaterSeconds = startSeconds - 1L,
                        airingAtLesserSeconds = endSeconds
                    ).mapNotNull { dto -> mapScheduleDto(dto, startSeconds, endSeconds) }
                    items = (items + newItems).sortedBy { it.airingAtSeconds }
                    loaded = until
                    // Show each week as soon as it is here. On a refresh the old days stay until then.
                    if (!isSameDay || loaded >= current.daysLoaded) {
                        _state.value = AiringScheduleState(
                            items = items,
                            isLoading = loaded < goal,
                            errorMessage = null,
                            lastFetchedAtMillis = fetchedAt,
                            weekStartMillis = todayMillis,
                            daysLoaded = loaded
                        )
                    }
                }
                Result.success(items)
            } catch (e: CancellationException) {
                _state.value = _state.value.copy(isLoading = false) // The user left: not an error
                throw e
            } catch (e: Throwable) {
                val errorText = when (e) {
                    is AniListRateLimitException -> "Too many requests, try again in a moment"
                    else -> "No internet. Tap to retry"
                }
                _state.value = _state.value.copy(
                    isLoading = false,
                    errorMessage = errorText
                )
                Result.failure(e)
            }
        }
    }

    private fun mapScheduleDto(
        dto: AniListAiringScheduleDto,
        startSeconds: Long,
        endSeconds: Long
    ): ScheduledAiringEpisode? {
        if (dto.airingAt < startSeconds || dto.airingAt >= endSeconds) return null
        val media = dto.media ?: return null
        val isAnimeType = media.type == null || media.type.equals("ANIME", ignoreCase = true)
        if (!isAnimeType) return null
        if (!contentFilter.isAllowed(media)) return null

        val title = media.title?.english?.takeIf { it.isNotBlank() }
            ?: media.title?.romaji?.takeIf { it.isNotBlank() }
            ?: "Anime #${media.id}"
        val coverUrl = media.coverImage?.extraLarge ?: media.coverImage?.large

        return ScheduledAiringEpisode(
            scheduleId = dto.id,
            anilistId = media.id,
            malId = media.idMal,
            animeId = AniListRepository.canonicalIdForAniList(media.id),
            title = title,
            monogram = AniListTextUtils.buildMonogram(title),
            coverImageUrl = coverUrl,
            accentColor = AniListTextUtils.parseAniListColor(media.coverImage?.color, media.id),
            format = AniListTextUtils.formatMediaFormat(media.format),
            totalEpisodes = media.episodes,
            episodeNumber = dto.episode,
            airingAtSeconds = dto.airingAt,
            popularity = media.popularity ?: 0
        )
    }

    fun buildAiringDays(
        items: List<ScheduledAiringEpisode>,
        watchlistEntries: List<ListEntryEntity>,
        filterMode: CalendarFilterMode,
        mutedAnilistIds: Set<Int>,
        notificationsEnabled: Boolean,
        nowMillis: Long = clock(),
        timeZone: TimeZone = timeZoneProvider(),
        dayCount: Int = DAYS_PER_LOAD
    ): List<AiringDay> {
        val entriesById = watchlistEntries.associateBy { it.anilistId }
        val myShowIds = watchlistEntries
            .filter {
                !it.isDeleted &&
                    (it.watchStatus == WatchStatus.WATCHING || it.watchStatus == WatchStatus.PLAN_TO_WATCH)
            }
            .mapTo(HashSet()) { it.anilistId }

        val visibleItems = when (filterMode) {
            CalendarFilterMode.MY_SHOWS -> items.filter { it.anilistId in myShowIds }
            CalendarFilterMode.ALL_AIRING -> items
        }

        val dayKeyFormatter = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            this.timeZone = timeZone
        }
        val shortDayFormatter = SimpleDateFormat("EEE", Locale.US).apply {
            this.timeZone = timeZone
        }
        val fullDayFormatter = SimpleDateFormat("EEEE, MMM d", Locale.US).apply {
            this.timeZone = timeZone
        }
        val timeFormatter = SimpleDateFormat("h:mm a", Locale.US).apply {
            this.timeZone = timeZone
        }

        val entriesByDayKey = visibleItems.groupBy { item ->
            dayKeyFormatter.format(Date(item.airingAtSeconds * 1_000L))
        }

        val baseCal = Calendar.getInstance(timeZone, Locale.US).apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        return (0 until dayCount).map { offset ->
            val dayCal = (baseCal.clone() as Calendar).apply {
                add(Calendar.DAY_OF_YEAR, offset)
            }
            val date = dayCal.time
            val dayKey = dayKeyFormatter.format(date)
            val shortDay = if (offset == 0) {
                "TODAY"
            } else {
                shortDayFormatter.format(date).uppercase(Locale.US)
            }
            val dateNumber = dayCal.get(Calendar.DAY_OF_MONTH).toString()
            val formattedFull = fullDayFormatter.format(date)
            val fullDay = if (offset == 0) "Today · $formattedFull" else formattedFull

            val dayEntries = entriesByDayKey[dayKey].orEmpty()
                .sortedBy { it.airingAtSeconds }
                .map { item ->
                    val timeLabel = timeFormatter.format(Date(item.airingAtSeconds * 1_000L))
                    val watchlistStatus = entriesById[item.anilistId]?.watchStatus ?: WatchStatus.NONE
                    val isMuted = item.anilistId in mutedAnilistIds
                    val isWatching = watchlistStatus == WatchStatus.WATCHING
                    AiringEntry(
                        id = "${item.scheduleId}_${item.anilistId}_${item.episodeNumber}",
                        animeId = item.animeId,
                        title = item.title,
                        monogram = item.monogram,
                        accentColor = item.accentColor,
                        episodeNote = "Ep ${item.episodeNumber} · Airs in Japan $timeLabel",
                        airTimeLabel = timeLabel,
                        reminderEnabled = notificationsEnabled && isWatching && !isMuted,
                        anilistId = item.anilistId,
                        episodeNumber = item.episodeNumber,
                        coverImageUrl = item.coverImageUrl,
                        airingAtSeconds = item.airingAtSeconds,
                        showBell = isWatching,
                        popularity = item.popularity
                    )
                }

            AiringDay(
                id = dayKey,
                shortDay = shortDay,
                fullDay = fullDay,
                dateNumber = dateNumber,
                isToday = offset == 0,
                entries = dayEntries
            )
        }
    }

    fun formatDateRangeLabel(
        dayCount: Int = DAYS_PER_LOAD,
        nowMillis: Long = clock(),
        timeZone: TimeZone = timeZoneProvider()
    ): String {
        val monthDayFormatter = SimpleDateFormat("MMM d", Locale.US).apply {
            this.timeZone = timeZone
        }
        val dayOnlyFormatter = SimpleDateFormat("d", Locale.US).apply {
            this.timeZone = timeZone
        }
        val startCal = Calendar.getInstance(timeZone, Locale.US).apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val endCal = (startCal.clone() as Calendar).apply {
            add(Calendar.DAY_OF_YEAR, dayCount - 1)
        }
        return if (startCal.get(Calendar.MONTH) == endCal.get(Calendar.MONTH)) {
            "${monthDayFormatter.format(startCal.time)}–${dayOnlyFormatter.format(endCal.time)}"
        } else {
            "${monthDayFormatter.format(startCal.time)}–${monthDayFormatter.format(endCal.time)}"
        }
    }

    companion object {
        private const val CACHE_TTL_MS = 60L * 60L * 1_000L
        const val DAYS_PER_LOAD = 7
        const val MAX_DAYS = 28

        /** From the start of day [fromDay] until the start of day [untilDay]. Today is day 0. */
        fun computeDayBoundsSeconds(
            nowMillis: Long,
            timeZone: TimeZone,
            fromDay: Int,
            untilDay: Int
        ): Pair<Long, Long> {
            fun startOfDay(day: Int): Long = Calendar.getInstance(timeZone, Locale.US).apply {
                timeInMillis = nowMillis
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                add(Calendar.DAY_OF_YEAR, day)
            }.timeInMillis / 1_000L
            return startOfDay(fromDay) to startOfDay(untilDay)
        }
    }
}
