package com.canonly.app.data

import com.canonly.app.data.anilist.AniListDataSource
import com.canonly.app.data.anilist.AniListMediaDto
import com.canonly.app.data.anilist.AniListSearchFilter
import com.canonly.app.data.anilist.AniListTextUtils
import com.canonly.app.data.anilist.ContentWarningsExtractor
import com.canonly.app.data.watchlist.upToTotal
import com.canonly.app.model.AiringDay
import com.canonly.app.model.Anime
import com.canonly.app.model.AppPreferences
import com.canonly.app.model.BotMessage
import com.canonly.app.model.NextAiringInfo
import com.canonly.app.model.WatchStatus
import com.canonly.app.util.lastUsedMap
import com.canonly.app.util.withNewest
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Step 2 repository combining AniList GraphQL API (Search & Anime Detail) with
 * SampleAnimeRepository (Home, Calendar, AnimeBot, Watch Order, and Core 6 filler guides).
 *
 * API responses are cached strictly in-memory; no AniList JSON responses are saved to disk or Firebase.
 */
class AniListRepository(
    private val sampleRepository: SampleAnimeRepository,
    private val remoteDataSource: AniListDataSource,
    private val contentFilter: ContentFilter = ContentFilter(),
    private val partialNameSearch: (suspend (String) -> List<Int>)? = null,
    private val clock: () -> Long = { System.currentTimeMillis() }
) : AnimeRepository {

    // In-memory only API caches
    private val searchCache = lastUsedMap<SearchPageKey, CachedSearchPage>(MAX_CACHED_SEARCH_PAGES)
    private val summaryDtoCache = MutableStateFlow<Map<Int, AniListMediaDto>>(emptyMap())
    private val detailDtoCache = MutableStateFlow<Map<Int, AniListMediaDto>>(emptyMap())
    private val airingDtoCache = MutableStateFlow<Map<Int, AniListMediaDto>>(emptyMap())
    private val detailFetchedAt = ConcurrentHashMap<Int, Long>()

    override val animeCatalog: StateFlow<List<Anime>> = sampleRepository.animeCatalog
    override val airingWeek: StateFlow<List<AiringDay>> = sampleRepository.airingWeek
    override val botMessages: StateFlow<List<BotMessage>> = sampleRepository.botMessages
    override val botQuestionsRemaining: StateFlow<Int> = sampleRepository.botQuestionsRemaining
    override val preferences: StateFlow<AppPreferences> = sampleRepository.preferences

    private fun rememberSummary(dtos: Collection<AniListMediaDto>) {
        summaryDtoCache.update { it.withNewest(dtos.associateBy { dto -> dto.id }, limit = MAX_CACHED_SUMMARIES) }
    }

    override val cachedMaxAiredEpisodes: Flow<Map<Int, Int>> = combine(
        summaryDtoCache,
        detailDtoCache,
        airingDtoCache
    ) { summaries, details, airing ->
        buildMap {
            // Later maps win: the airing check is the newest information.
            listOf(summaries, details, airing).forEach { cache ->
                cache.forEach { (id, dto) ->
                    lastAiredEpisode(dto)?.let { put(id, it) }
                }
            }
        }
    }.distinctUntilChanged()

    private fun lastAiredEpisode(dto: AniListMediaDto): Int? {
        val next = dto.nextAiringEpisode ?: return null
        val hasAiredSince = next.airingAt != null && next.airingAt * 1_000L <= clock()
        return if (hasAiredSince) next.episode else (next.episode - 1).coerceAtLeast(0)
    }

    override suspend fun refreshAiringInfo(anilistIds: Collection<Int>): List<AniListMediaDto> {
        if (anilistIds.isEmpty()) return emptyList()
        val fetched = remoteDataSource.fetchNextAiringBatch(anilistIds.toList())
            .filter { contentFilter.isAllowed(it) }
        airingDtoCache.update { current -> current + fetched.associateBy { it.id } }
        return fetched
    }

    override fun getCachedMediaDto(anilistId: Int): AniListMediaDto? =
        detailDtoCache.value[anilistId]

    override fun observeAnime(animeId: String): Flow<Anime?> {
        val canonicalSampleId = resolveSampleId(animeId)
        val anilistId = resolveAniListId(animeId)

        return combine(
            sampleRepository.animeCatalog,
            summaryDtoCache,
            detailDtoCache
        ) { sampleList, summaries, details ->
            val dto = anilistId?.let { details[it] ?: summaries[it] }
            val sampleMatch = canonicalSampleId?.let { id ->
                sampleList.firstOrNull { it.id == id }
            }
            sampleMatch to dto
        }.distinctUntilChanged().map { (sampleMatch, dto) ->
            val resolved = when {
                sampleMatch != null && dto != null -> mergeDtoIntoSample(sampleMatch, dto)
                sampleMatch != null -> sampleMatch
                dto != null -> mapDtoToAnime(dto, WatchStatus.NONE)
                else -> null
            }

            if (resolved != null && contentFilter.isAllowed(resolved)) resolved else null
        }
    }

    override suspend fun searchAnime(
        query: String,
        filter: AniListSearchFilter
    ): Result<List<Anime>> {
        return searchAnimePage(query, filter, page = 1).map { it.items }
    }

    override suspend fun searchAnimePage(
        query: String,
        filter: AniListSearchFilter,
        page: Int
    ): Result<AnimePage> = try {
        val loaded = loadSearchPage(query.trim(), filter, page)
        Result.success(AnimePage(items = mapDtoListWithStatus(loaded.media), hasMore = loaded.hasMore))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        Result.failure(e)
    }

    private suspend fun loadSearchPage(query: String, filter: AniListSearchFilter, page: Int): CachedSearchPage {
        val key = SearchPageKey(query.lowercase(), filter, page)
        searchCache[key]
            ?.takeIf { clock() - it.fetchedAt < SEARCH_MAX_AGE_MS }
            ?.let { return it }

        // Later pages must continue the search that filled page 1: "narut" was completed to "Naruto"
        val searchText = if (page == 1) query else loadSearchPage(query, filter, page = 1).searchText
        val result = remoteDataSource.searchPage(searchText, filter, page)
        val direct = SearchMatches(
            media = result.media.filter { contentFilter.isAllowed(it) },
            hasMore = result.hasNextPage,
            searchText = searchText
        )
        val matches = if (page == 1) withPartialNameMatches(query, filter, direct) else direct
        val loaded = CachedSearchPage(
            media = SearchTitleHints.bestFirst(
                query = query,
                items = matches.media,
                popularityOf = { it.popularity ?: 0 },
                titlesOf = { listOfNotNull(it.title?.english, it.title?.romaji) }
            ),
            hasMore = matches.hasMore,
            searchText = matches.searchText,
            fetchedAt = clock()
        )
        searchCache[key] = loaded
        rememberSummary(loaded.media)
        return loaded
    }

    /**
     * AniList matches whole words, so "narut" can miss "Naruto". When no result contains the typed
     * text, first complete it from known titles, then ask the partial-name search.
     */
    private suspend fun withPartialNameMatches(
        query: String,
        filter: AniListSearchFilter,
        direct: SearchMatches
    ): SearchMatches {
        if (query.length < MIN_PARTIAL_QUERY_LENGTH) {
            // AniList leaves out words such as "no" and "the", so two letters can find nothing
            if (query.length < 2 || direct.media.isNotEmpty()) return direct
        }
        val directDtos = direct.media
        val directTitles = directDtos.flatMap { listOfNotNull(it.title?.english, it.title?.romaji) }
        val completed = SearchTitleHints.complete(query)
            ?.takeIf { SearchTitleHints.normalize(it) != SearchTitleHints.normalize(query) }
        // "demon sl" finds a film but not the show itself, so one match is not enough when we know
        // which name is being typed.
        val hasDirectMatch = directTitles.any { SearchTitleHints.matchesWordStart(query, it) }
        val hasWholeTitle = completed == null ||
            directTitles.any { SearchTitleHints.normalize(it) == SearchTitleHints.normalize(completed) }
        if (hasDirectMatch && hasWholeTitle) return direct

        // AniList also knows other names ("AOT"), so keep its results when we have nothing better.
        if (completed == null && directDtos.isNotEmpty()) return direct

        val fromTitle = try {
            completed?.let { remoteDataSource.searchPage(it, filter, page = 1) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
        val titleMatches = fromTitle?.media.orEmpty().filter { contentFilter.isAllowed(it) }
        if (completed != null && fromTitle != null && titleMatches.isNotEmpty()) {
            return SearchMatches(
                media = (titleMatches + directDtos).distinctBy { it.id },
                hasMore = fromTitle.hasNextPage,
                searchText = completed
            )
        }

        if (query.length < MIN_PARTIAL_QUERY_LENGTH) return direct
        val byPartialName = try {
            // This second service has a strict limit and can queue. Better no extra results than a long wait.
            withTimeoutOrNull(PARTIAL_SEARCH_LIMIT_MS) { searchByPartialName(query, filter) }.orEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            emptyList()
        }
        return direct.copy(
            media = (byPartialName.filter { contentFilter.isAllowed(it) } + directDtos).distinctBy { it.id }
        )
    }

    private suspend fun searchByPartialName(
        query: String,
        filter: AniListSearchFilter
    ): List<AniListMediaDto> {
        val malIds = partialNameSearch?.invoke(query).orEmpty()
        if (malIds.isEmpty()) return emptyList()
        val rank = malIds.withIndex().associate { (index, id) -> id to index }
        return remoteDataSource.fetchMediaByMalIdsBatch(malIds)
            .filter { matchesFilter(it, filter) }
            .sortedBy { rank[it.idMal] ?: Int.MAX_VALUE }
    }

    private fun matchesFilter(dto: AniListMediaDto, filter: AniListSearchFilter): Boolean =
        (filter.format == null || dto.format == filter.format) &&
            (filter.genre == null || dto.genres.any { it.equals(filter.genre, ignoreCase = true) })

    override suspend fun fetchAnimeDetail(animeId: String): Result<Anime?> {
        val anilistId = resolveAniListId(animeId)
        if (anilistId == null) {
            val sample = sampleRepository.animeCatalog.value.firstOrNull { it.id == animeId }
                ?: return Result.failure(AnimeBlockedException())
            return if (contentFilter.isAllowed(sample)) {
                Result.success(sample)
            } else {
                Result.failure(AnimeBlockedException())
            }
        }

        val cached = detailDtoCache.value[anilistId]
            ?.takeIf { clock() - (detailFetchedAt[anilistId] ?: 0L) < DETAIL_MAX_AGE_MS }
        if (cached != null) {
            val merged = buildMergedAnime(cached)
            return if (contentFilter.isAllowed(merged)) {
                Result.success(merged)
            } else {
                detailDtoCache.update { it - anilistId }
                summaryDtoCache.update { it - anilistId }
                Result.failure(AnimeBlockedException())
            }
        }

        return try {
            val dto = remoteDataSource.fetchAnimeDetail(anilistId)
            if (dto == null) {
                summaryDtoCache.update { it - anilistId }
                Result.failure(AnimeBlockedException())
            } else {
                val candidate = mapDtoToAnime(dto, WatchStatus.NONE)
                if (!contentFilter.isAllowed(candidate)) {
                    summaryDtoCache.update { it - dto.id }
                    Result.failure(AnimeBlockedException())
                } else {
                    val merged = buildMergedAnime(dto)
                    if (!contentFilter.isAllowed(merged)) {
                        summaryDtoCache.update { it - dto.id }
                        Result.failure(AnimeBlockedException())
                    } else {
                        detailFetchedAt[dto.id] = clock()
                        detailDtoCache.update { it.withNewest(mapOf(dto.id to dto), limit = MAX_CACHED_DETAILS) }
                        rememberSummary(listOf(dto))
                        Result.success(merged)
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Result.failure(e)
        }
    }

    private fun mapDtoListWithStatus(dtos: List<AniListMediaDto>): List<Anime> {
        val mapped = dtos.map { dto -> buildMergedAnime(dto) }
        return contentFilter.filterAnimeList(mapped)
    }

    private fun buildMergedAnime(dto: AniListMediaDto): Anime {
        val sampleId = aniListToCoreSampleId[dto.id]
        val sampleMatch = sampleId?.let { id ->
            sampleRepository.animeCatalog.value.firstOrNull { it.id == id }
        }
        if (sampleMatch != null) {
            return mergeDtoIntoSample(sampleMatch, dto)
        }
        return mapDtoToAnime(dto, WatchStatus.NONE)
    }

    private fun mergeDtoIntoSample(sample: Anime, dto: AniListMediaDto): Anime {
        val displayTitle = dto.title?.english?.takeIf { it.isNotBlank() }
            ?: dto.title?.romaji?.takeIf { it.isNotBlank() }
            ?: sample.title
        val coverUrl = dto.coverImage?.bestUrl
        val accent = if (dto.coverImage?.color != null) {
            AniListTextUtils.parseAniListColor(dto.coverImage.color, dto.id)
        } else {
            sample.accentColor
        }
        val strippedDesc = AniListTextUtils.stripHtmlTags(dto.description).ifBlank {
            sample.description ?: sample.synopsisNote
        }
        val seasonText = AniListTextUtils.formatSeasonLabel(
            season = dto.season,
            seasonYear = dto.seasonYear,
            startYear = dto.startDate?.year
        ).ifBlank { sample.year.toString() }

        return sample.copy(
            title = displayTitle,
            year = dto.seasonYear ?: dto.startDate?.year ?: sample.year,
            format = dto.format?.let { AniListTextUtils.formatMediaFormat(it) } ?: sample.format,
            genres = dto.genres.ifEmpty { sample.genres },
            isAdult = sample.isAdult || (dto.isAdult == true),
            accentColor = accent,
            totalEpisodes = dto.episodes ?: sample.totalEpisodes,
            // No total means the show is still running (One Piece), so the sample total must not be used.
            knownTotalEpisodes = dto.episodes,
            episodes = sample.episodes.upToTotal(dto.episodes),
            anilistId = dto.id,
            malId = dto.idMal ?: sample.malId,
            coverImageUrl = coverUrl ?: sample.coverImageUrl,
            averageScore = dto.averageScore ?: sample.averageScore,
            airingStatus = AniListTextUtils.formatMediaStatus(dto.status).ifBlank { sample.airingStatus },
            seasonLabel = seasonText,
            episodeDurationMinutes = dto.duration ?: sample.episodeDurationMinutes,
            description = strippedDesc,
            nextAiringEpisode = dto.nextAiringEpisode?.let {
                NextAiringInfo(
                    episode = it.episode,
                    airingAtSeconds = it.airingAt,
                    timeUntilAiringSeconds = it.timeUntilAiring
                )
            } ?: sample.nextAiringEpisode,
            hasSampleFillerGuide = sample.isCoreCatalog,
            contentWarnings = ContentWarningsExtractor.extract(dto.tags).ifEmpty { sample.contentWarnings },
            episodeNames = episodeNames(dto)
        )
    }

    private fun mapDtoToAnime(dto: AniListMediaDto, watchStatus: WatchStatus): Anime {
        val displayTitle = dto.title?.english?.takeIf { it.isNotBlank() }
            ?: dto.title?.romaji?.takeIf { it.isNotBlank() }
            ?: "Anime #${dto.id}"
        val year = dto.seasonYear ?: dto.startDate?.year ?: 0
        val coverUrl = dto.coverImage?.bestUrl
        val accent = AniListTextUtils.parseAniListColor(dto.coverImage?.color, dto.id)
        val strippedDesc = AniListTextUtils.stripHtmlTags(dto.description)
        val seasonText = AniListTextUtils.formatSeasonLabel(
            season = dto.season,
            seasonYear = dto.seasonYear,
            startYear = dto.startDate?.year
        )

        return Anime(
            id = canonicalIdForAniList(dto.id),
            title = displayTitle,
            monogram = AniListTextUtils.buildMonogram(displayTitle),
            year = year,
            format = AniListTextUtils.formatMediaFormat(dto.format),
            genres = dto.genres,
            isAdult = dto.isAdult == true,
            accentColor = accent,
            totalEpisodes = dto.episodes ?: 0,
            episodes = emptyList(),
            watchOrder = emptyList(),
            watchStatus = watchStatus,
            isCoreCatalog = false,
            synopsisNote = strippedDesc,
            anilistId = dto.id,
            malId = dto.idMal,
            coverImageUrl = coverUrl,
            averageScore = dto.averageScore,
            airingStatus = AniListTextUtils.formatMediaStatus(dto.status).ifBlank { null },
            seasonLabel = seasonText.ifBlank { null },
            episodeDurationMinutes = dto.duration,
            description = strippedDesc.ifBlank { null },
            nextAiringEpisode = dto.nextAiringEpisode?.let {
                NextAiringInfo(
                    episode = it.episode,
                    airingAtSeconds = it.airingAt,
                    timeUntilAiringSeconds = it.timeUntilAiring
                )
            },
            hasSampleFillerGuide = false,
            knownTotalEpisodes = dto.episodes,
            contentWarnings = ContentWarningsExtractor.extract(dto.tags),
            episodeNames = episodeNames(dto)
        )
    }

    private fun episodeNames(dto: AniListMediaDto): Map<Int, String> =
        AniListTextUtils.episodeNames(
            titles = dto.streamingEpisodes.orEmpty().map { it.title },
            totalEpisodes = dto.episodes,
            isAiring = dto.status.equals("RELEASING", ignoreCase = true),
            hasPrequel = dto.relations?.edges.orEmpty().any { it.relationType.equals("PREQUEL", ignoreCase = true) }
        )

    /** Lets a show page open at once with the cover and name that a list already showed. */
    override fun rememberSummaries(media: Collection<AniListMediaDto>) {
        // A show that is known already stays as it is: a list has fewer details than the show's own page
        val known = summaryDtoCache.value
        rememberSummary(media.filter { it.id !in known && contentFilter.isAllowed(it) })
    }

    override fun toggleNightMode() = sampleRepository.toggleNightMode()
    override fun toggleSkipFiller() = sampleRepository.toggleSkipFiller()
    override fun toggleHideEpisodeTitles() = sampleRepository.toggleHideEpisodeTitles()

    override fun toggleEpisodeWatched(animeId: String, episodeNumber: Int) = Unit

    override fun markNextEpisodeWatched(animeId: String) = Unit

    override fun cycleWatchStatus(animeId: String) = Unit

    override fun addToWatchList(animeId: String) = Unit

    override fun toggleWatchOrderStep(animeId: String, stepId: String) {
        val sampleId = resolveSampleId(animeId) ?: return
        sampleRepository.toggleWatchOrderStep(sampleId, stepId)
    }

    override fun advanceWatchOrder(animeId: String) {
        val sampleId = resolveSampleId(animeId) ?: return
        sampleRepository.advanceWatchOrder(sampleId)
    }

    override fun toggleAiringReminder(entryId: String) =
        sampleRepository.toggleAiringReminder(entryId)

    override fun askAnimeBot(question: String) =
        sampleRepository.askAnimeBot(question)

    private fun resolveSampleId(animeId: String): String? {
        if (sampleRepository.animeCatalog.value.any { it.id == animeId }) {
            return animeId
        }
        val parsedId = extractAniListId(animeId) ?: return null
        return aniListToCoreSampleId[parsedId]
            ?: sampleRepository.animeCatalog.value.firstOrNull { it.anilistId == parsedId }?.id
    }

    private fun resolveAniListId(animeId: String): Int? {
        coreSampleToAniListId[animeId]?.let { return it }
        sampleRepository.animeCatalog.value.firstOrNull { it.id == animeId }?.anilistId?.let { return it }
        return extractAniListId(animeId)
    }

    private data class SearchPageKey(val query: String, val filter: AniListSearchFilter, val page: Int)

    private data class SearchMatches(
        val media: List<AniListMediaDto>,
        val hasMore: Boolean,
        /** What AniList was asked for. It can be a completed name instead of the typed text. */
        val searchText: String
    )

    private class CachedSearchPage(
        val media: List<AniListMediaDto>,
        val hasMore: Boolean,
        val searchText: String,
        val fetchedAt: Long
    )

    companion object {
        private const val MAX_CACHED_SEARCH_PAGES = 80
        private const val MAX_CACHED_SUMMARIES = 600
        private const val MAX_CACHED_DETAILS = 60
        private const val SEARCH_MAX_AGE_MS = 15L * 60L * 1_000L
        private const val ANILIST_ID_PREFIX = "anilist_"
        private const val MIN_PARTIAL_QUERY_LENGTH = 3
        private const val PARTIAL_SEARCH_LIMIT_MS = 3_500L
        private const val DETAIL_MAX_AGE_MS = 30L * 60L * 1_000L

        val coreSampleToAniListId: Map<String, Int> = mapOf(
            "naruto" to 20,
            "one_piece" to 21,
            "hunter_x_hunter" to 11061,
            "attack_on_titan" to 16498,
            "fma_brotherhood" to 5114,
            "jujutsu_kaisen" to 113415
        )

        val aniListToCoreSampleId: Map<Int, String> =
            coreSampleToAniListId.entries.associate { (sampleId, aniId) -> aniId to sampleId }

        fun canonicalIdForAniList(anilistId: Int): String {
            return aniListToCoreSampleId[anilistId] ?: "$ANILIST_ID_PREFIX$anilistId"
        }

        fun extractAniListId(rawId: String): Int? {
            if (rawId.startsWith(ANILIST_ID_PREFIX)) {
                return rawId.removePrefix(ANILIST_ID_PREFIX).toIntOrNull()
            }
            return rawId.toIntOrNull()
        }
    }
}
