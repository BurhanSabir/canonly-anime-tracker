package com.canonly.app.data.anilist

import com.canonly.app.data.AnimeRepository
import com.canonly.app.data.ContentFilter
import com.canonly.app.data.watchlist.ListEntryEntity
import com.canonly.app.model.Anime
import com.canonly.app.model.RecommendedAnimeItem
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class ForYouFetchState(
    val isLoading: Boolean = false,
    val errorMessage: String? = null
)

data class DiscoveryState(
    val popularThisSeason: List<RecommendedAnimeItem> = emptyList(),
    val allTimeFavourites: List<RecommendedAnimeItem> = emptyList(),
    /** Well-known shows for the front page of someone with an empty list. */
    val starterShows: List<Anime> = emptyList(),
    val isLoading: Boolean = false,
    val errorMessage: String? = null
)

data class BecauseFinishedState(
    val seedAnilistId: Int? = null,
    val seedTitle: String? = null,
    val items: List<RecommendedAnimeItem> = emptyList(),
    val isLoading: Boolean = false
)

/**
 * On-device recommendations coordinator:
 * - Caches full AniList recommendation DTOs strictly in memory.
 * - Persists only compact (anilistId, reasonSeedId) results, timestamps, mutation count,
 *   and Not Interested IDs in device-only DataStore (zero Room changes).
 */
class RecommendationsRepository(
    private val remoteDataSource: AniListDataSource,
    private val animeRepository: AnimeRepository,
    private val suggestionsStore: SuggestionsPreferencesStore,
    private val contentFilter: ContentFilter = ContentFilter(),
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    private val forYouMutex = Mutex()
    private val discoveryMutex = Mutex()
    private val finishedMutex = Mutex()

    // Strictly in-memory AniList caches
    private val mediaCache = ConcurrentHashMap<Int, AniListMediaDto>()
    private val detailWithRecsCache = ConcurrentHashMap<Int, AniListMediaDto>()
    private val cachedAnimeState = MutableStateFlow<Map<Int, AniListMediaDto>>(emptyMap())

    private val _forYouFetchState = MutableStateFlow(ForYouFetchState())
    val forYouFetchState: StateFlow<ForYouFetchState> = _forYouFetchState.asStateFlow()

    private val _discoveryState = MutableStateFlow(DiscoveryState())
    val discoveryState: StateFlow<DiscoveryState> = _discoveryState.asStateFlow()

    private val _becauseFinishedSourceId = MutableStateFlow<Int?>(null)
    private val _becauseFinishedLoading = MutableStateFlow(false)

    val suggestionsPreferencesFlow: Flow<SuggestionsPreferences> = suggestionsStore.preferencesFlow

    fun observeForYouItems(entriesFlow: Flow<List<ListEntryEntity>>): Flow<List<RecommendedAnimeItem>> {
        return combine(
            entriesFlow,
            suggestionsStore.preferencesFlow,
            cachedAnimeState
        ) { entries, prefs, cache ->
            val watchlistIds = entries.filter { !it.isDeleted }.mapTo(HashSet()) { it.anilistId }
            val entriesById = entries.filter { !it.isDeleted }.associateBy { it.anilistId }
            prefs.cachedPicks.mapNotNull { pick ->
                if (pick.anilistId in watchlistIds) return@mapNotNull null
                if (pick.anilistId in prefs.notInterestedIds) return@mapNotNull null
                val dto = cache[pick.anilistId] ?: return@mapNotNull null
                if (!RecommendationEngine.isSafeAnimeCandidate(dto, contentFilter)) return@mapNotNull null
                val seedTitle = entriesById[pick.reasonSeedId]?.title
                    ?: cache[pick.reasonSeedId]?.let { seedDto ->
                        seedDto.title?.english?.takeIf { it.isNotBlank() } ?: seedDto.title?.romaji
                    }
                val reason = if (!seedTitle.isNullOrBlank()) {
                    "Because you liked $seedTitle"
                } else {
                    "Recommended from your list"
                }
                RecommendedAnimeItem(
                    anime = RecommendationEngine.mapRecommendationDtoToAnime(dto),
                    anilistId = pick.anilistId,
                    reasonSeedId = pick.reasonSeedId,
                    reasonSeedTitle = seedTitle,
                    reasonText = reason
                )
            }
        }
    }

    fun observeBecauseFinished(entriesFlow: Flow<List<ListEntryEntity>>): Flow<BecauseFinishedState> {
        return combine(
            entriesFlow,
            suggestionsStore.preferencesFlow,
            cachedAnimeState,
            _becauseFinishedSourceId,
            _becauseFinishedLoading
        ) { entries, prefs, cache, _, isLoading ->
            val recent = RecommendationEngine.mostRecentCompletedEntry(entries)
                ?: return@combine BecauseFinishedState()
            val watchlistIds = entries.filter { !it.isDeleted }.mapTo(HashSet()) { it.anilistId }
            val sourceDto = detailWithRecsCache[recent.anilistId] ?: cache[recent.anilistId]
            val items = if (sourceDto != null && sourceDto.recommendations != null) {
                RecommendationEngine.filterBecauseFinishedRecommendations(
                    sourceMedia = sourceDto,
                    watchlistIds = watchlistIds,
                    notInterestedIds = prefs.notInterestedIds,
                    contentFilter = contentFilter
                )
            } else {
                emptyList()
            }
            BecauseFinishedState(
                seedAnilistId = recent.anilistId,
                seedTitle = recent.title,
                items = items,
                isLoading = isLoading && items.isEmpty()
            )
        }
    }

    fun observeDiscoveryState(entriesFlow: Flow<List<ListEntryEntity>>): Flow<DiscoveryState> {
        return combine(
            _discoveryState,
            entriesFlow,
            suggestionsStore.preferencesFlow
        ) { state, entries, prefs ->
            val watchlistIds = entries.filter { !it.isDeleted }.mapTo(HashSet()) { it.anilistId }
            state.copy(
                popularThisSeason = state.popularThisSeason.filter {
                    it.anilistId !in watchlistIds && it.anilistId !in prefs.notInterestedIds
                },
                allTimeFavourites = state.allTimeFavourites.filter {
                    it.anilistId !in watchlistIds && it.anilistId !in prefs.notInterestedIds
                },
                starterShows = state.starterShows.filter { it.anilistId !in watchlistIds }
            )
        }
    }

    suspend fun ensureForYouFresh(
        entries: List<ListEntryEntity>,
        force: Boolean = false
    ) {
        val positiveCount = RecommendationEngine.countPositiveWatchlistEntries(entries)
        if (positiveCount < RecommendationEngine.MIN_POSITIVE_ENTRIES_FOR_FOR_YOU) {
            return
        }

        forYouMutex.withLock {
            val prefs = suggestionsStore.getSnapshot()
            val now = clock()
            val isStale = prefs.cachedPicks.isEmpty() ||
                (now - prefs.lastRefreshedAtMillis) >= RecommendationEngine.REFRESH_INTERVAL_MS ||
                prefs.mutationCountSinceRefresh >= RecommendationEngine.MUTATION_REFRESH_THRESHOLD

            if (!force && !isStale) {
                hydrateMissingCachedDtos(prefs.cachedPicks)
                return
            }

            val seeds = RecommendationEngine.selectTopSeeds(entries)
            if (seeds.isEmpty()) return

            _forYouFetchState.value = ForYouFetchState(isLoading = true, errorMessage = null)
            try {
                val seedResponses = remoteDataSource.fetchSeedRecommendationsBatch(seeds.map { it.anilistId })
                val newCacheEntries = HashMap<Int, AniListMediaDto>()
                seedResponses.forEach { seedMedia ->
                    detailWithRecsCache[seedMedia.id] = seedMedia
                    if (RecommendationEngine.isSafeAnimeCandidate(seedMedia, contentFilter)) {
                        mediaCache[seedMedia.id] = seedMedia
                        newCacheEntries[seedMedia.id] = seedMedia
                    }
                    seedMedia.recommendations?.nodes.orEmpty().forEach { node ->
                        val rec = node.mediaRecommendation ?: return@forEach
                        if (RecommendationEngine.isSafeAnimeCandidate(rec, contentFilter)) {
                            mediaCache[rec.id] = rec
                            newCacheEntries[rec.id] = rec
                        }
                    }
                }
                if (newCacheEntries.isNotEmpty()) {
                    animeRepository.rememberSummaries(newCacheEntries.values)
                    cachedAnimeState.value = cachedAnimeState.value + newCacheEntries
                }

                val scored = RecommendationEngine.scoreForYouCandidates(
                    seeds = seeds,
                    seedMediaResponses = seedResponses,
                    watchlistEntries = entries,
                    notInterestedIds = prefs.notInterestedIds,
                    contentFilter = contentFilter
                )

                val picksToPersist = scored.take(MAX_STORED_FOR_YOU_PICKS).map { candidate ->
                    CachedForYouPick(
                        anilistId = candidate.anilistIdOrId(),
                        reasonSeedId = candidate.reasonSeedId
                    )
                }
                suggestionsStore.saveCachedPicks(picksToPersist, now)
                _forYouFetchState.value = ForYouFetchState(isLoading = false, errorMessage = null)
            } catch (e: CancellationException) {
                _forYouFetchState.value = ForYouFetchState() // The user left the screen: not an error
                throw e
            } catch (e: Throwable) {
                val message = when (e) {
                    is AniListRateLimitException -> "Too many requests, try again in a moment"
                    else -> "No internet. Tap to retry"
                }
                _forYouFetchState.value = ForYouFetchState(isLoading = false, errorMessage = message)
            }
        }
    }

    suspend fun ensureDiscoveryLoaded(force: Boolean = false) {
        discoveryMutex.withLock {
            val current = _discoveryState.value
            if (!force && current.popularThisSeason.isNotEmpty() && current.allTimeFavourites.isNotEmpty()) {
                return
            }
            _discoveryState.value = current.copy(isLoading = true, errorMessage = null)
            try {
                val (season, year) = RecommendationEngine.currentSeasonAndYear(clock())
                val seasonDtos = remoteDataSource.fetchPopularThisSeason(season, year, perPage = 12)
                    .filter { RecommendationEngine.isSafeAnimeCandidate(it, contentFilter) }
                val favDtos = remoteDataSource.fetchAllTimeFavourites(perPage = 12)
                    .filter { RecommendationEngine.isSafeAnimeCandidate(it, contentFilter) }

                val startersById = remoteDataSource.fetchMediaByIdsBatch(STARTER_IDS)
                    .filter { RecommendationEngine.isSafeAnimeCandidate(it, contentFilter) }
                    .associateBy { it.id }

                val newEntries = (seasonDtos + favDtos + startersById.values).associateBy { it.id }
                animeRepository.rememberSummaries(newEntries.values)
                mediaCache.putAll(newEntries)
                cachedAnimeState.value = cachedAnimeState.value + newEntries

                _discoveryState.value = DiscoveryState(
                    popularThisSeason = seasonDtos.map { dto ->
                        RecommendedAnimeItem(
                            anime = RecommendationEngine.mapRecommendationDtoToAnime(dto),
                            anilistId = dto.id,
                            reasonText = "Popular this season"
                        )
                    },
                    allTimeFavourites = favDtos.map { dto ->
                        RecommendedAnimeItem(
                            anime = RecommendationEngine.mapRecommendationDtoToAnime(dto),
                            anilistId = dto.id,
                            reasonText = "All-time favourite"
                        )
                    },
                    starterShows = STARTER_IDS.mapNotNull { startersById[it] }
                        .map(RecommendationEngine::mapRecommendationDtoToAnime),
                    isLoading = false,
                    errorMessage = null
                )
            } catch (e: CancellationException) {
                _discoveryState.value = current.copy(isLoading = false)
                throw e
            } catch (e: Throwable) {
                val message = when (e) {
                    is AniListRateLimitException -> "Too many requests, try again in a moment"
                    else -> "No internet. Tap to retry"
                }
                _discoveryState.value = _discoveryState.value.copy(
                    isLoading = false,
                    errorMessage = message
                )
            }
        }
    }

    suspend fun ensureRecentCompletedLoaded(entries: List<ListEntryEntity>) {
        val recent = RecommendationEngine.mostRecentCompletedEntry(entries) ?: return
        _becauseFinishedSourceId.value = recent.anilistId
        val cached = detailWithRecsCache[recent.anilistId]
        if (cached != null && cached.recommendations != null) {
            return
        }
        finishedMutex.withLock {
            val again = detailWithRecsCache[recent.anilistId]
            if (again != null && again.recommendations != null) return
            _becauseFinishedLoading.value = true
            try {
                val dto = remoteDataSource.fetchAnimeDetail(recent.anilistId)
                if (dto != null) {
                    detailWithRecsCache[dto.id] = dto
                    val recDtos = dto.recommendations?.nodes.orEmpty()
                        .mapNotNull { it.mediaRecommendation }
                        .filter { RecommendationEngine.isSafeAnimeCandidate(it, contentFilter) }
                    val merged = (listOf(dto) + recDtos).associateBy { it.id }
                    mediaCache.putAll(merged)
                    cachedAnimeState.value = cachedAnimeState.value + merged
                }
            } catch (_: Throwable) {
                // Keep home resilient offline
            } finally {
                _becauseFinishedLoading.value = false
            }
        }
    }

    suspend fun fetchFansAlsoLikedForDetail(
        anilistId: Int,
        watchlistIds: Set<Int>
    ): List<RecommendedAnimeItem> {
        val cached = detailWithRecsCache[anilistId]?.takeIf { it.recommendations != null }
            ?: animeRepository.getCachedMediaDto(anilistId)?.takeIf { it.recommendations != null }
        if (cached != null) {
            detailWithRecsCache[anilistId] = cached
            cacheRecommendationsForMedia(cached)
            return RecommendationEngine.filterFansAlsoLiked(cached, watchlistIds, contentFilter)
        }
        val fetched = runCatching { remoteDataSource.fetchAnimeDetail(anilistId) }.getOrNull()
            ?: return emptyList()
        detailWithRecsCache[fetched.id] = fetched
        cacheRecommendationsForMedia(fetched)
        return RecommendationEngine.filterFansAlsoLiked(fetched, watchlistIds, contentFilter)
    }

    private fun cacheRecommendationsForMedia(media: AniListMediaDto) {
        val recDtos = media.recommendations?.nodes.orEmpty()
            .mapNotNull { it.mediaRecommendation }
            .filter { RecommendationEngine.isSafeAnimeCandidate(it, contentFilter) }
        val merged = (listOf(media) + recDtos).associateBy { it.id }
        mediaCache.putAll(merged)
        animeRepository.rememberSummaries(recDtos)
        cachedAnimeState.value = cachedAnimeState.value + merged
    }

    suspend fun markNotInterested(anilistId: Int) {
        suggestionsStore.markNotInterested(anilistId)
    }

    /** Counts list changes and refreshes the picks at most once, also after a big import. */
    suspend fun recordWatchlistSignalMutation(entries: List<ListEntryEntity>, changes: Int = 1) {
        var count = 0
        repeat(changes.coerceIn(1, RecommendationEngine.MUTATION_REFRESH_THRESHOLD)) {
            count = suggestionsStore.incrementMutationCount()
        }
        if (count >= RecommendationEngine.MUTATION_REFRESH_THRESHOLD) {
            ensureForYouFresh(entries, force = true)
        }
    }

    fun getCachedDetailDto(anilistId: Int): AniListMediaDto? =
        detailWithRecsCache[anilistId] ?: mediaCache[anilistId]

    private suspend fun hydrateMissingCachedDtos(picks: List<CachedForYouPick>) {
        val missingIds = picks.flatMap { listOf(it.anilistId, it.reasonSeedId) }
            .distinct()
            .filter { it > 0 && it !in cachedAnimeState.value }
        if (missingIds.isEmpty()) return

        val allPicksMissing = picks.all { it.anilistId !in cachedAnimeState.value }
        if (allPicksMissing) {
            _forYouFetchState.value = ForYouFetchState(isLoading = true, errorMessage = null)
        }
        try {
            val fetched = remoteDataSource.fetchMediaByIdsBatch(missingIds)
                .filter { RecommendationEngine.isSafeAnimeCandidate(it, contentFilter) }
            if (fetched.isNotEmpty()) {
                val map = fetched.associateBy { it.id }
                mediaCache.putAll(map)
                cachedAnimeState.value = cachedAnimeState.value + map
            }
            if (allPicksMissing) {
                _forYouFetchState.value = ForYouFetchState(isLoading = false, errorMessage = null)
            }
        } catch (e: CancellationException) {
            if (allPicksMissing) _forYouFetchState.value = ForYouFetchState()
            throw e
        } catch (e: Throwable) {
            if (allPicksMissing) {
                val message = when (e) {
                    is AniListRateLimitException -> "Too many requests, try again in a moment"
                    else -> "No internet. Tap to retry"
                }
                _forYouFetchState.value = ForYouFetchState(isLoading = false, errorMessage = message)
            }
        }
    }

    private fun ScoredRecommendationCandidate.anilistIdOrId(): Int = dto.id

    companion object {
        private const val MAX_STORED_FOR_YOU_PICKS = 40

        /**
         * Chosen by hand, because the first of these fills the whole front page: easy first shows,
         * with covers led by male characters. AniList ids: Fullmetal Alchemist: Brotherhood, Naruto,
         * Attack on Titan, Hunter x Hunter, Death Note, Vinland Saga, Haikyu, One Punch Man.
         */
        val STARTER_IDS = listOf(5114, 20, 16498, 11061, 1535, 101348, 20464, 21087)
    }
}
