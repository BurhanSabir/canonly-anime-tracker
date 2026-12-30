package com.canonly.app.data.jikan

import com.canonly.app.data.watchlist.EpisodeGuideEntity
import com.canonly.app.data.watchlist.WatchlistDao
import com.canonly.app.data.watchlist.WatchlistTarget
import com.canonly.app.data.watchlist.withMissingEpisodes
import com.canonly.app.model.Episode
import com.canonly.app.model.EpisodeType
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class EpisodeGuideSnapshot(
    val episodes: List<Episode> = emptyList(),
    val isInitialLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val hasAttemptedFetch: Boolean = false,
    val isFromMal: Boolean = false,
    /** The service did not answer. That is not the same as "this show has no guide". */
    val hasFailed: Boolean = false,
    val fetchedAt: Long = 0L
)

/**
 * Coordinates episode guides from the episode service (see [JikanRemoteDataSource]), Room `EpisodeGuide` persistence
 * (strictly for anime in the user's active watchlist, 7-day cache TTL), in-memory storage for
 * non-watchlisted browsing, and `assets/filler_corrections.json` for the few marks that are known to be wrong.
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
                result[aniId] = cleanGuide(aniId, baseEps)
            }
            memMap.forEach { (aniId, snap) ->
                if (aniId !in result && snap.episodes.isNotEmpty()) {
                    result[aniId] = cleanGuide(aniId, snap.episodes)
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
                    mem.copy(episodes = cleanGuide(anilistId, mem.episodes))
                }
                roomRows.isNotEmpty() -> {
                    val roomEpisodes = cleanGuide(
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
                    mem.copy(episodes = cleanGuide(anilistId, mem.episodes))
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
        return cleanGuide(anilistId, base)
    }

    fun hasCorrectionsFor(anilistId: Int): Boolean = overridesStore.hasCorrectionsFor(anilistId)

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
            val eps = cleanGuide(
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
            val persistedEps = cleanGuide(anilistId, mem!!.episodes)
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
                hasFailed = false,
                isLoadingMore = prev.episodes.isNotEmpty() || hasCachedRows
            ))
        }

        val accumulated = LinkedHashMap<Int, Episode>()
        try {
            fun add(page: JikanEpisodePage) = page.episodes.forEach { dto ->
                if (dto.malId <= 0) return@forEach
                accumulated[dto.malId] = Episode(
                    number = dto.malId,
                    title = dto.title?.trim()?.takeIf { it.isNotBlank() } ?: "Episode ${dto.malId}",
                    durationMinutes = durationMinutes,
                    type = when {
                        dto.recap -> EpisodeType.RECAP
                        dto.filler -> EpisodeType.FILLER
                        else -> EpisodeType.CANON
                    },
                    isWatched = false
                )
            }

            fun publish(isLoadingMore: Boolean): List<Episode> {
                val episodes = cleanGuide(anilistId, accumulated.values.sortedBy { it.number })
                memorySnapshots.update { current ->
                    current + (anilistId to EpisodeGuideSnapshot(
                        episodes = episodes,
                        isInitialLoading = false,
                        isLoadingMore = isLoadingMore,
                        hasAttemptedFetch = true,
                        isFromMal = episodes.isNotEmpty(),
                        fetchedAt = clock()
                    ))
                }
                return episodes
            }

            val first = jikanDataSource.fetchEpisodesPage(malId = malId, page = 1)
            add(first)
            var hasMore = first.hasNextPage && first.episodes.isNotEmpty()
            var episodes = publish(isLoadingMore = hasMore)
            if (hasMore) {
                // The first page is on screen. Get all others side by side, so One Piece is as quick as Naruto.
                val lastPage = first.lastVisiblePage.coerceIn(2, MAX_PAGES_LIMIT)
                val others = coroutineScope {
                    (2..lastPage).map { page ->
                        async { jikanDataSource.fetchEpisodesPage(malId = malId, page = page) }
                    }.awaitAll()
                }
                others.forEach(::add)
                var page = lastPage
                hasMore = others.last().hasNextPage && others.last().episodes.isNotEmpty()
                while (hasMore && page < MAX_PAGES_LIMIT) {
                    page++
                    val next = jikanDataSource.fetchEpisodesPage(malId = malId, page = page)
                    add(next)
                    hasMore = next.hasNextPage && next.episodes.isNotEmpty()
                }
                episodes = publish(isLoadingMore = false)
            }

            // Save once, when every page has arrived. A half-loaded guide on the phone would
            // look complete for a week.
            if (episodes.isNotEmpty()) {
                dao.saveEpisodeGuidesIfWatchlisted(
                    anilistId = anilistId,
                    episodes = episodes.toEntities(malId, anilistId, clock())
                )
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
                    hasFailed = true,
                    fetchedAt = 0L // Not complete: load again next time
                ))
            }
        }
    }

    /** Fixes known mistakes and fills holes, so an episode the service forgot is not jumped over. */
    private fun cleanGuide(anilistId: Int, episodes: List<Episode>): List<Episode> =
        overridesStore.applyCorrections(anilistId, episodes).withMissingEpisodes()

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
