package com.canonly.app.data.jikan

import com.canonly.app.data.watchlist.EpisodeGuideEntity
import com.canonly.app.data.watchlist.WatchlistDao
import com.canonly.app.data.watchlist.WatchlistTarget
import com.canonly.app.model.Episode
import com.canonly.app.model.EpisodeType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

data class EpisodeGuideSnapshot(
    val episodes: List<Episode> = emptyList(),
    val isInitialLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val hasAttemptedFetch: Boolean = false,
    val isFromMal: Boolean = false,
    val fetchedAt: Long = 0L
)

/**
 * Coordinates MyAnimeList episode guides from Jikan API v4, Room `EpisodeGuide` persistence
 * (strictly for anime in the user's active watchlist, 7-day cache TTL), in-memory storage for
 * non-watchlisted browsing, and `assets/filler_overrides.json` hand-fixed overrides.
 */
class EpisodeGuideRepository(
    private val dao: WatchlistDao,
    private val jikanDataSource: JikanDataSource,
    private val overridesStore: FillerOverridesStore = FillerOverridesStore.createDefault(),
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private val repoScope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val memorySnapshots = MutableStateFlow<Map<Int, EpisodeGuideSnapshot>>(emptyMap())
    private val inFlightJobs = ConcurrentHashMap<Int, Job>()

    val watchlistGuidesByAnimeFlow: Flow<Map<Int, List<Episode>>> =
        dao.observeAllEpisodeGuides().combine(memorySnapshots) { roomRows, memMap ->
            val groupedRoom = roomRows.groupBy { it.anilistId }
            val result = LinkedHashMap<Int, List<Episode>>()

            groupedRoom.forEach { (aniId, rows) ->
                val baseEps = rows.map { it.toEpisode(durationMinutes = 23) }
                result[aniId] = overridesStore.applyOverrides(aniId, baseEps)
            }
            memMap.forEach { (aniId, snap) ->
                if (aniId !in result && snap.episodes.isNotEmpty()) {
                    result[aniId] = overridesStore.applyOverrides(aniId, snap.episodes)
                }
            }
            result
        }.flowOn(ioDispatcher)

    fun observeGuideSnapshot(anilistId: Int): Flow<EpisodeGuideSnapshot> {
        return combine(
            dao.observeEpisodeGuides(anilistId),
            memorySnapshots
        ) { roomRows, memMap ->
            val mem = memMap[anilistId]
            when {
                // During active progressive multi-page loading, prefer the latest accumulated memory state
                mem != null && (mem.isLoadingMore || mem.episodes.size > roomRows.size) -> {
                    mem.copy(episodes = overridesStore.applyOverrides(anilistId, mem.episodes))
                }
                roomRows.isNotEmpty() -> {
                    val roomEpisodes = overridesStore.applyOverrides(
                        anilistId,
                        roomRows.map { it.toEpisode(durationMinutes = 23) }
                    )
                    EpisodeGuideSnapshot(
                        episodes = roomEpisodes,
                        isInitialLoading = false,
                        isLoadingMore = mem?.isLoadingMore == true,
                        hasAttemptedFetch = true,
                        isFromMal = true,
                        fetchedAt = roomRows.maxOfOrNull { it.fetchedAt } ?: 0L
                    )
                }
                mem != null -> {
                    mem.copy(episodes = overridesStore.applyOverrides(anilistId, mem.episodes))
                }
                else -> EpisodeGuideSnapshot()
            }
        }
    }

    suspend fun getMergedGuideEpisodes(anilistId: Int): List<Episode> {
        val roomRows = dao.getEpisodeGuides(anilistId)
        val mem = memorySnapshots.value[anilistId]
        val base = when {
            mem != null && mem.episodes.size > roomRows.size -> mem.episodes
            roomRows.isNotEmpty() -> roomRows.map { it.toEpisode(durationMinutes = 23) }
            mem != null -> mem.episodes
            else -> emptyList()
        }
        return overridesStore.applyOverrides(anilistId, base)
    }

    fun hasOverridesFor(anilistId: Int): Boolean = overridesStore.hasOverrideAnime(anilistId)

    fun prefetchWatchlistedGuideAsync(target: WatchlistTarget) {
        if (!isEligible(target.malId, target.format, target.totalEpisodes)) return
        repoScope.launch {
            ensureGuideLoaded(
                anilistId = target.anilistId,
                malId = target.malId,
                format = target.format,
                knownTotalEpisodes = target.totalEpisodes,
                durationMinutes = target.durationMinutes
            )
        }
    }

    fun requestGuideLoadAsync(
        anilistId: Int,
        malId: Int?,
        format: String?,
        knownTotalEpisodes: Int?,
        durationMinutes: Int?
    ) {
        repoScope.launch {
            ensureGuideLoaded(
                anilistId = anilistId,
                malId = malId,
                format = format,
                knownTotalEpisodes = knownTotalEpisodes,
                durationMinutes = durationMinutes
            )
        }
    }

    suspend fun ensureGuideLoaded(
        anilistId: Int,
        malId: Int?,
        format: String?,
        knownTotalEpisodes: Int?,
        durationMinutes: Int?,
        forceRefresh: Boolean = false
    ) {
        if (!isEligible(malId, format, knownTotalEpisodes)) {
            memorySnapshots.update { current ->
                current + (anilistId to EpisodeGuideSnapshot(
                    episodes = emptyList(),
                    isInitialLoading = false,
                    isLoadingMore = false,
                    hasAttemptedFetch = true,
                    isFromMal = false
                ))
            }
            return
        }
        val safeMalId = malId ?: return

        val existingJob = inFlightJobs[anilistId]
        if (existingJob != null && existingJob.isActive) {
            return
        }

        val now = clock()
        // An ongoing show gets a new episode every week, so check its guide more often.
        val maxAge = if (knownTotalEpisodes == null) ONGOING_CACHE_TTL_MS else CACHE_TTL_MS
        val roomRows = dao.getEpisodeGuides(anilistId)
        val roomFetchedAt = roomRows.maxOfOrNull { it.fetchedAt } ?: 0L
        val isRoomFresh = roomRows.isNotEmpty() && (now - roomFetchedAt) < maxAge
        if (isRoomFresh && !forceRefresh) {
            val eps = overridesStore.applyOverrides(
                anilistId,
                roomRows.map { it.toEpisode(durationMinutes ?: 23) }
            )
            memorySnapshots.update { current ->
                current + (anilistId to EpisodeGuideSnapshot(
                    episodes = eps,
                    isInitialLoading = false,
                    isLoadingMore = false,
                    hasAttemptedFetch = true,
                    isFromMal = true,
                    fetchedAt = roomFetchedAt
                ))
            }
            return
        }

        val mem = memorySnapshots.value[anilistId]
        val isMemoryFresh = mem != null &&
            mem.episodes.isNotEmpty() &&
            !mem.isLoadingMore &&
            (now - mem.fetchedAt) < maxAge
        if (isMemoryFresh && !forceRefresh) {
            // If just added to watchlist, persist existing fresh in-memory guide to Room
            val persistedEps = overridesStore.applyOverrides(anilistId, mem!!.episodes)
            dao.saveEpisodeGuidesIfWatchlisted(
                anilistId = anilistId,
                episodes = persistedEps.toEntities(safeMalId, anilistId, mem.fetchedAt)
            )
            return
        }

        val job = repoScope.launch {
            fetchAndEmitPages(
                anilistId = anilistId,
                malId = safeMalId,
                durationMinutes = durationMinutes ?: 23,
                hasCachedRows = roomRows.isNotEmpty()
            )
        }
        inFlightJobs[anilistId] = job
        try {
            job.join()
        } finally {
            inFlightJobs.remove(anilistId, job)
        }
    }

    private suspend fun fetchAndEmitPages(
        anilistId: Int,
        malId: Int,
        durationMinutes: Int,
        hasCachedRows: Boolean
    ) {
        val existingMem = memorySnapshots.value[anilistId]
        memorySnapshots.update { current ->
            val prev = existingMem ?: EpisodeGuideSnapshot()
            current + (anilistId to prev.copy(
                isInitialLoading = prev.episodes.isEmpty() && !hasCachedRows,
                isLoadingMore = prev.episodes.isNotEmpty() || hasCachedRows
            ))
        }

        val accumulated = LinkedHashMap<Int, Episode>()
        try {
            var currentPage = 1
            var hasNext = true

            while (hasNext && currentPage <= MAX_PAGES_LIMIT) {
                val pageResult = jikanDataSource.fetchEpisodesPage(malId = malId, page = currentPage)
                val mappedPage = pageResult.episodes.mapNotNull { dto ->
                    if (dto.malId <= 0) return@mapNotNull null
                    val epType = when {
                        dto.recap -> EpisodeType.RECAP
                        dto.filler -> EpisodeType.FILLER
                        else -> EpisodeType.CANON
                    }
                    Episode(
                        number = dto.malId,
                        title = dto.title?.trim()?.takeIf { it.isNotBlank() } ?: "Episode ${dto.malId}",
                        durationMinutes = durationMinutes,
                        type = epType,
                        isWatched = false
                    )
                }

                mappedPage.forEach { ep ->
                    accumulated[ep.number] = ep
                }

                val sortedEpisodes = accumulated.values.sortedBy { it.number }
                val overriddenEpisodes = overridesStore.applyOverrides(anilistId, sortedEpisodes)
                val now = clock()
                val morePages = pageResult.hasNextPage && pageResult.episodes.isNotEmpty()

                memorySnapshots.update { current ->
                    current + (anilistId to EpisodeGuideSnapshot(
                        episodes = overriddenEpisodes,
                        isInitialLoading = false,
                        isLoadingMore = morePages,
                        hasAttemptedFetch = true,
                        isFromMal = overriddenEpisodes.isNotEmpty(),
                        fetchedAt = now
                    ))
                }

                // Save once, when every page has arrived. A half-loaded guide on the phone would
                // look complete for a week.
                val isLastPage = !morePages || currentPage == MAX_PAGES_LIMIT
                if (isLastPage && overriddenEpisodes.isNotEmpty()) {
                    dao.saveEpisodeGuidesIfWatchlisted(
                        anilistId = anilistId,
                        episodes = overriddenEpisodes.toEntities(malId, anilistId, now)
                    )
                }

                if (!morePages) break
                hasNext = pageResult.hasNextPage
                currentPage++
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            memorySnapshots.update { current ->
                val prev = current[anilistId] ?: EpisodeGuideSnapshot()
                current + (anilistId to prev.copy(
                    isInitialLoading = false,
                    isLoadingMore = false,
                    hasAttemptedFetch = true,
                    fetchedAt = 0L // Not complete: load again next time
                ))
            }
        }
    }

    private fun EpisodeGuideEntity.toEpisode(durationMinutes: Int): Episode {
        val epType = when {
            isRecap -> EpisodeType.RECAP
            isFiller -> EpisodeType.FILLER
            else -> EpisodeType.CANON
        }
        return Episode(
            number = episodeNumber,
            title = title,
            durationMinutes = durationMinutes,
            type = epType,
            isWatched = false
        )
    }

    private fun List<Episode>.toEntities(
        malId: Int,
        anilistId: Int,
        fetchedAt: Long
    ): List<EpisodeGuideEntity> = map { ep ->
        EpisodeGuideEntity(
            malId = malId,
            anilistId = anilistId,
            episodeNumber = ep.number,
            title = ep.title,
            isFiller = ep.type == EpisodeType.FILLER,
            isRecap = ep.type == EpisodeType.RECAP,
            fetchedAt = fetchedAt
        )
    }

    companion object {
        const val CACHE_TTL_MS: Long = 7L * 24L * 60L * 60L * 1_000L
        private const val ONGOING_CACHE_TTL_MS: Long = 24L * 60L * 60L * 1_000L
        private const val MAX_PAGES_LIMIT = 50

        fun isEligible(malId: Int?, format: String?, knownTotalEpisodes: Int?): Boolean {
            if (malId == null || malId <= 0) return false
            if (format.equals("Movie", ignoreCase = true)) return false
            if (knownTotalEpisodes == 1) return false
            return true
        }
    }
}
