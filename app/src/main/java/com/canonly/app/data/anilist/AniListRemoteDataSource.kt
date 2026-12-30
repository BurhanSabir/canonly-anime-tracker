package com.canonly.app.data.anilist

import com.canonly.app.BuildConfig
import java.io.IOException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

enum class AniListSearchFilter(val format: String? = null, val genre: String? = null) {
    ALL,
    TV(format = "TV"),
    MOVIE(format = "MOVIE"),
    ACTION(genre = "Action"),
    ADVENTURE(genre = "Adventure"),
    COMEDY(genre = "Comedy"),
    DRAMA(genre = "Drama"),
    FANTASY(genre = "Fantasy"),
    MYSTERY(genre = "Mystery"),
    ROMANCE(genre = "Romance"),
    SCI_FI(genre = "Sci-Fi"),
    SLICE_OF_LIFE(genre = "Slice of Life"),
    SPORTS(genre = "Sports")
}

open class AniListNetworkException(
    message: String,
    cause: Throwable? = null
) : IOException(message, cause)

class AniListRateLimitException(
    message: String = "Too many requests, try again in a moment"
) : AniListNetworkException(message)

class AniListPrivateListException(
    message: String = "Make your AniList list public, then try again"
) : AniListNetworkException(message)

class AniListUserNotFoundException(
    message: String = "AniList user not found"
) : AniListNetworkException(message)

interface AniListDataSource {
    suspend fun searchOrTrending(
        query: String,
        filter: AniListSearchFilter
    ): List<AniListMediaDto>

    /** One page of search results, or of what is trending when [query] is empty. Pages start at 1. */
    suspend fun searchPage(query: String, filter: AniListSearchFilter, page: Int): AniListSearchPage =
        AniListSearchPage(
            media = if (page == 1) searchOrTrending(query, filter) else emptyList(),
            hasNextPage = false
        )

    suspend fun fetchAnimeDetail(anilistId: Int): AniListMediaDto?

    suspend fun fetchAnimeRelationsBatch(ids: List<Int>): List<AniListMediaDto> = emptyList()

    suspend fun fetchAiringSchedules(
        airingAtGreaterSeconds: Long,
        airingAtLesserSeconds: Long
    ): List<AniListAiringScheduleDto> = emptyList()

    suspend fun fetchNextAiringBatch(ids: List<Int>): List<AniListMediaDto> = emptyList()

    suspend fun fetchSeedRecommendationsBatch(seedIds: List<Int>): List<AniListMediaDto> = emptyList()

    suspend fun fetchMediaByIdsBatch(ids: List<Int>): List<AniListMediaDto> = emptyList()

    suspend fun fetchPopularThisSeason(
        season: String,
        seasonYear: Int,
        perPage: Int = 12
    ): List<AniListMediaDto> = emptyList()

    suspend fun fetchAllTimeFavourites(perPage: Int = 12): List<AniListMediaDto> = emptyList()

    suspend fun fetchUserAnimeList(userName: String): AniListMediaListCollectionDto? = null

    suspend fun fetchMediaByMalIdsBatch(
        malIds: List<Int>,
        onBatchCompleted: (processedIds: Int, totalIds: Int) -> Unit = { _, _ -> }
    ): List<AniListMediaDto> = emptyList()
}

class AniListRemoteDataSource(
    private val api: AniListApi,
    private val sleeper: suspend (Long) -> Unit = { delayMs -> delay(delayMs) }
) : AniListDataSource {

    override suspend fun searchOrTrending(
        query: String,
        filter: AniListSearchFilter
    ): List<AniListMediaDto> = searchPage(query, filter, page = 1).media

    override suspend fun searchPage(
        query: String,
        filter: AniListSearchFilter,
        page: Int
    ): AniListSearchPage {
        val variables = buildSearchVariables(query.trim(), filter, page)
        val request = GraphQLRequest(
            query = SEARCH_OR_TRENDING_QUERY,
            variables = variables
        )
        val body = executeWith429Retry { api.executePageQuery(request) }
        val result = body.data?.page
        return AniListSearchPage(
            media = result?.media.orEmpty(),
            hasNextPage = result?.pageInfo?.hasNextPage == true
        )
    }

    override suspend fun fetchAnimeDetail(anilistId: Int): AniListMediaDto? {
        val variables = buildJsonObject {
            put("id", anilistId)
        }
        val request = GraphQLRequest(
            query = MEDIA_DETAIL_QUERY,
            variables = variables
        )
        val body = executeWith429Retry(allowNotFound = true) { api.executeMediaQuery(request) }
        return body.data?.media
    }

    override suspend fun fetchAnimeRelationsBatch(ids: List<Int>): List<AniListMediaDto> {
        val uniqueIds = ids.distinct().filter { it > 0 }
        if (uniqueIds.isEmpty()) return emptyList()

        val collected = mutableListOf<AniListMediaDto>()
        uniqueIds.chunked(50).forEach { chunk ->
            val variables = buildJsonObject {
                put("page", 1)
                put("perPage", chunk.size.coerceIn(1, 50))
                put("ids", buildJsonArray {
                    chunk.forEach { id -> add(kotlinx.serialization.json.JsonPrimitive(id)) }
                })
            }
            val request = GraphQLRequest(
                query = RELATIONS_BATCH_QUERY,
                variables = variables
            )
            val body = executeWith429Retry { api.executePageQuery(request) }
            collected += body.data?.page?.media.orEmpty()
        }
        return collected
    }

    override suspend fun fetchAiringSchedules(
        airingAtGreaterSeconds: Long,
        airingAtLesserSeconds: Long
    ): List<AniListAiringScheduleDto> {
        val collected = mutableListOf<AniListAiringScheduleDto>()
        var page = 1
        while (page <= MAX_AIRING_PAGES) {
            val variables = buildJsonObject {
                put("page", page)
                put("perPage", 50)
                put("airingAtGreater", airingAtGreaterSeconds)
                put("airingAtLesser", airingAtLesserSeconds)
            }
            val request = GraphQLRequest(
                query = AIRING_SCHEDULES_QUERY,
                variables = variables
            )
            val body = executeWith429Retry { api.executePageQuery(request) }
            val pageData = body.data?.page
            collected += pageData?.airingSchedules.orEmpty()
            val hasNext = pageData?.pageInfo?.hasNextPage == true
            if (!hasNext) break
            page++
        }
        return collected
    }

    override suspend fun fetchNextAiringBatch(ids: List<Int>): List<AniListMediaDto> {
        val uniqueIds = ids.distinct().filter { it > 0 }
        if (uniqueIds.isEmpty()) return emptyList()

        val collected = mutableListOf<AniListMediaDto>()
        uniqueIds.chunked(50).forEach { chunk ->
            val variables = buildJsonObject {
                put("page", 1)
                put("perPage", chunk.size.coerceIn(1, 50))
                put("ids", buildJsonArray {
                    chunk.forEach { id -> add(kotlinx.serialization.json.JsonPrimitive(id)) }
                })
            }
            val request = GraphQLRequest(
                query = NEXT_AIRING_BATCH_QUERY,
                variables = variables
            )
            val body = executeWith429Retry { api.executePageQuery(request) }
            collected += body.data?.page?.media.orEmpty()
        }
        return collected
    }

    override suspend fun fetchSeedRecommendationsBatch(seedIds: List<Int>): List<AniListMediaDto> {
        val uniqueIds = seedIds.distinct().filter { it > 0 }.take(10)
        if (uniqueIds.isEmpty()) return emptyList()

        val variables = buildJsonObject {
            put("page", 1)
            put("perPage", uniqueIds.size.coerceIn(1, 10))
            put("ids", buildJsonArray {
                uniqueIds.forEach { id -> add(kotlinx.serialization.json.JsonPrimitive(id)) }
            })
        }
        val request = GraphQLRequest(
            query = SEED_RECOMMENDATIONS_BATCH_QUERY,
            variables = variables
        )
        val body = executeWith429Retry { api.executePageQuery(request) }
        return body.data?.page?.media.orEmpty()
    }

    override suspend fun fetchMediaByIdsBatch(ids: List<Int>): List<AniListMediaDto> {
        val uniqueIds = ids.distinct().filter { it > 0 }
        if (uniqueIds.isEmpty()) return emptyList()

        val collected = mutableListOf<AniListMediaDto>()
        uniqueIds.chunked(50).forEach { chunk ->
            val variables = buildJsonObject {
                put("page", 1)
                put("perPage", chunk.size.coerceIn(1, 50))
                put("ids", buildJsonArray {
                    chunk.forEach { id -> add(kotlinx.serialization.json.JsonPrimitive(id)) }
                })
            }
            val request = GraphQLRequest(
                query = MEDIA_BY_IDS_BATCH_QUERY,
                variables = variables
            )
            val body = executeWith429Retry { api.executePageQuery(request) }
            collected += body.data?.page?.media.orEmpty()
        }
        return collected
    }

    override suspend fun fetchPopularThisSeason(
        season: String,
        seasonYear: Int,
        perPage: Int
    ): List<AniListMediaDto> {
        val variables = buildJsonObject {
            put("page", 1)
            put("perPage", perPage.coerceIn(1, 25))
            put("season", season)
            put("seasonYear", seasonYear)
            put("sort", buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive("POPULARITY_DESC")) })
        }
        val request = GraphQLRequest(
            query = DISCOVERY_SEASON_QUERY,
            variables = variables
        )
        val body = executeWith429Retry { api.executePageQuery(request) }
        return body.data?.page?.media.orEmpty()
    }

    override suspend fun fetchAllTimeFavourites(perPage: Int): List<AniListMediaDto> {
        val variables = buildJsonObject {
            put("page", 1)
            put("perPage", perPage.coerceIn(1, 25))
            put("sort", buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive("SCORE_DESC")) })
        }
        val request = GraphQLRequest(
            query = SEARCH_OR_TRENDING_QUERY,
            variables = variables
        )
        val body = executeWith429Retry { api.executePageQuery(request) }
        return body.data?.page?.media.orEmpty()
    }

    override suspend fun fetchUserAnimeList(userName: String): AniListMediaListCollectionDto? {
        val cleanName = userName.trim()
        if (cleanName.isEmpty()) return null
        val variables = buildJsonObject {
            put("userName", cleanName)
        }
        val request = GraphQLRequest(
            query = USER_ANIME_LIST_QUERY,
            variables = variables
        )
        val body = executeWith429Retry(allowNotFound = false) {
            api.executeMediaListCollectionQuery(request)
        }
        return body.data?.mediaListCollection
    }

    override suspend fun fetchMediaByMalIdsBatch(
        malIds: List<Int>,
        onBatchCompleted: (processedIds: Int, totalIds: Int) -> Unit
    ): List<AniListMediaDto> {
        val uniqueIds = malIds.distinct().filter { it > 0 }
        if (uniqueIds.isEmpty()) return emptyList()

        val collected = mutableListOf<AniListMediaDto>()
        val chunks = uniqueIds.chunked(50)
        var processed = 0
        chunks.forEachIndexed { index, chunk ->
            if (index > 0) {
                sleeper(BATCH_PACING_MS)
            }
            val variables = buildJsonObject {
                put("page", 1)
                put("perPage", chunk.size.coerceIn(1, 50))
                put("malIds", buildJsonArray {
                    chunk.forEach { id -> add(kotlinx.serialization.json.JsonPrimitive(id)) }
                })
            }
            val request = GraphQLRequest(
                query = MEDIA_BY_MAL_IDS_BATCH_QUERY,
                variables = variables
            )
            val body = executeWith429Retry { api.executePageQuery(request) }
            collected += body.data?.page?.media.orEmpty()
            processed += chunk.size
            onBatchCompleted(processed, uniqueIds.size)
        }
        return collected
    }

    private suspend fun <T> executeWith429Retry(
        allowNotFound: Boolean = false,
        call: suspend () -> Response<GraphQLResponse<T>>
    ): GraphQLResponse<T> {
        var response = callTwiceWhenUnstable(call)

        if (response.code() == 429) {
            val waitMillis = parseRetryAfterMillis(response.headers()["Retry-After"])
            sleeper(waitMillis)
            response = try {
                call()
            } catch (e: IOException) {
                throw AniListNetworkException("Network error calling AniList on retry", e)
            }
            if (response.code() == 429) {
                throw AniListRateLimitException()
            }
        }

        if (allowNotFound && response.code() == 404) {
            return GraphQLResponse(data = null)
        }

        if (!response.isSuccessful) {
            val rawError = response.errorBody()?.string().orEmpty()
            if (rawError.contains("Private User", ignoreCase = true) ||
                rawError.contains("private list", ignoreCase = true)
            ) {
                throw AniListPrivateListException()
            }
            if (response.code() == 404 || rawError.contains("User not found", ignoreCase = true)) {
                throw AniListUserNotFoundException()
            }
            throw AniListNetworkException("AniList HTTP ${response.code()}")
        }

        val body = response.body()
            ?: throw AniListNetworkException("Empty AniList response body")

        if (body.data == null && !body.errors.isNullOrEmpty()) {
            val firstMsg = body.errors.firstOrNull()?.message.orEmpty()
            if (firstMsg.contains("Private User", ignoreCase = true) ||
                firstMsg.contains("private", ignoreCase = true)
            ) {
                throw AniListPrivateListException()
            }
            val notFound = allowNotFound && body.errors.any { it.status == 404 }
            if (notFound) return body
            if (firstMsg.contains("User not found", ignoreCase = true)) {
                throw AniListUserNotFoundException()
            }
            throw AniListNetworkException(
                firstMsg.ifBlank { "AniList GraphQL error" }
            )
        }

        return body
    }

    /** One more try after a slow answer or a server fault. Without internet it fails at once. */
    private suspend fun <T> callTwiceWhenUnstable(
        call: suspend () -> Response<GraphQLResponse<T>>
    ): Response<GraphQLResponse<T>> {
        try {
            val first = call()
            if (first.code() < 500) return first
        } catch (e: UnknownHostException) {
            throw AniListNetworkException("No connection to AniList", e)
        } catch (_: IOException) {
            // A dropped or slow connection often works the second time
        }
        sleeper(SECOND_TRY_DELAY_MS)
        return try {
            call()
        } catch (e: IOException) {
            throw AniListNetworkException("Network error calling AniList", e)
        }
    }

    internal fun buildSearchVariables(
        cleanQuery: String,
        filter: AniListSearchFilter,
        page: Int = 1
    ): JsonObject = buildJsonObject {
        put("page", page)
        put("perPage", SEARCH_PAGE_SIZE)
        if (cleanQuery.isNotEmpty()) {
            put("search", cleanQuery)
            put("sort", buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive("SEARCH_MATCH")) })
        } else {
            put("sort", buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive("TRENDING_DESC")) })
        }
        filter.format?.let { put("format", it) }
        filter.genre?.let { genre ->
            put("genreIn", buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive(genre)) })
        }
    }

    companion object {
        private const val ANILIST_BASE_URL = "https://graphql.anilist.co/"
        private const val DEFAULT_RETRY_AFTER_MS = 1_000L
        private const val MAX_RETRY_AFTER_MS = 10_000L
        private const val BATCH_PACING_MS = 700L
        private const val SEARCH_PAGE_SIZE = 25
        private const val SECOND_TRY_DELAY_MS = 600L
        private const val MAX_AIRING_PAGES = 6

        internal fun parseRetryAfterMillis(headerValue: String?): Long {
            val seconds = headerValue?.trim()?.toLongOrNull()
            return if (seconds != null && seconds >= 0L) {
                (seconds * 1_000L).coerceIn(250L, MAX_RETRY_AFTER_MS)
            } else {
                DEFAULT_RETRY_AFTER_MS
            }
        }

        fun createDefaultApi(): AniListApi {
            val logging = HttpLoggingInterceptor().apply {
                level = if (BuildConfig.DEBUG) {
                    HttpLoggingInterceptor.Level.BASIC
                } else {
                    HttpLoggingInterceptor.Level.NONE
                }
            }
            val okHttpClient = OkHttpClient.Builder()
                .cache(null) // Strictly no disk cache for AniList API responses
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .addInterceptor(logging)
                .build()

            val json = Json {
                ignoreUnknownKeys = true
                explicitNulls = false
            }

            return Retrofit.Builder()
                .baseUrl(ANILIST_BASE_URL)
                .client(okHttpClient)
                .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
                .build()
                .create(AniListApi::class.java)
        }

        // Note: Every query strictly enforces isAdult: false and genre_not_in: ["Hentai", "Ecchi"],
        // and deliberately omits bannerImage and trailer fields.
        const val SEARCH_OR_TRENDING_QUERY = """
            query SearchAnime(
              ${'$'}page: Int = 1,
              ${'$'}perPage: Int = 25,
              ${'$'}search: String,
              ${'$'}format: MediaFormat,
              ${'$'}genreIn: [String],
              ${'$'}sort: [MediaSort]
            ) {
              Page(page: ${'$'}page, perPage: ${'$'}perPage) {
                pageInfo {
                  hasNextPage
                }
                media(
                  type: ANIME,
                  isAdult: false,
                  genre_not_in: ["Hentai", "Ecchi"],
                  search: ${'$'}search,
                  format: ${'$'}format,
                  genre_in: ${'$'}genreIn,
                  sort: ${'$'}sort
                ) {
                  id
                  idMal
                  isAdult
                  title {
                    english
                    romaji
                  }
                  coverImage {
                    extraLarge
                    large
                    color
                  }
                  format
                  status
                  episodes
                  duration
                  season
                  seasonYear
                  startDate {
                    year
                  }
                  genres
                  averageScore
                  popularity
                }
              }
            }
        """

        const val MEDIA_DETAIL_QUERY = """
            query AnimeDetail(${'$'}id: Int!) {
              Media(
                id: ${'$'}id,
                type: ANIME,
                isAdult: false,
                genre_not_in: ["Hentai", "Ecchi"]
              ) {
                id
                idMal
                isAdult
                title {
                  english
                  romaji
                }
                coverImage {
                  extraLarge
                  large
                  color
                }
                format
                status
                episodes
                duration
                season
                seasonYear
                startDate {
                  year
                }
                genres
                averageScore
                description(asHtml: false)
                tags {
                  name
                  rank
                  isMediaSpoiler
                }
                streamingEpisodes {
                  title
                }
                nextAiringEpisode {
                  episode
                  airingAt
                  timeUntilAiring
                }
                relations {
                  edges {
                    relationType
                    node {
                      id
                      type
                    }
                  }
                }
                recommendations(perPage: 10, sort: RATING_DESC) {
                  nodes {
                    rating
                    mediaRecommendation {
                      id
                      idMal
                      type
                      isAdult
                      title {
                        english
                        romaji
                      }
                      coverImage {
                        extraLarge
                        large
                        color
                      }
                      format
                      status
                      episodes
                      duration
                      season
                      seasonYear
                      startDate {
                        year
                      }
                      genres
                      averageScore
                      popularity
                      relations {
                        edges {
                          relationType
                        }
                      }
                    }
                  }
                }
              }
            }
        """

        const val RELATIONS_BATCH_QUERY = """
            query FranchiseRelationsBatch(
              ${'$'}page: Int = 1,
              ${'$'}perPage: Int = 50,
              ${'$'}ids: [Int]
            ) {
              Page(page: ${'$'}page, perPage: ${'$'}perPage) {
                media(
                  id_in: ${'$'}ids,
                  type: ANIME,
                  isAdult: false,
                  genre_not_in: ["Hentai", "Ecchi"]
                ) {
                  id
                  idMal
                  type
                  isAdult
                  title {
                    english
                    romaji
                  }
                  coverImage {
                    extraLarge
                    large
                    color
                  }
                  format
                  status
                  episodes
                  duration
                  season
                  seasonYear
                  startDate {
                    year
                    month
                    day
                  }
                  genres
                  averageScore
                  relations {
                    edges {
                      relationType
                      node {
                        id
                        idMal
                        type
                        isAdult
                        title {
                          english
                          romaji
                        }
                        coverImage {
                          extraLarge
                          large
                          color
                        }
                        format
                        status
                        episodes
                        duration
                        season
                        seasonYear
                        startDate {
                          year
                          month
                          day
                        }
                        genres
                      }
                    }
                  }
                }
              }
            }
        """

        const val AIRING_SCHEDULES_QUERY = """
            query AiringSchedulePage(
              ${'$'}page: Int = 1,
              ${'$'}perPage: Int = 50,
              ${'$'}airingAtGreater: Int!,
              ${'$'}airingAtLesser: Int!
            ) {
              Page(page: ${'$'}page, perPage: ${'$'}perPage) {
                pageInfo {
                  hasNextPage
                }
                airingSchedules(
                  airingAt_greater: ${'$'}airingAtGreater,
                  airingAt_lesser: ${'$'}airingAtLesser,
                  sort: [TIME]
                ) {
                  id
                  airingAt
                  episode
                  media {
                    id
                    idMal
                    type
                    isAdult
                    title {
                      english
                      romaji
                    }
                    coverImage {
                      extraLarge
                      large
                      color
                    }
                    format
                    episodes
                    genres
                    popularity
                  }
                }
              }
            }
        """

        const val NEXT_AIRING_BATCH_QUERY = """
            query NextAiringBatch(
              ${'$'}page: Int = 1,
              ${'$'}perPage: Int = 50,
              ${'$'}ids: [Int]
            ) {
              Page(page: ${'$'}page, perPage: ${'$'}perPage) {
                media(
                  id_in: ${'$'}ids,
                  type: ANIME,
                  isAdult: false,
                  genre_not_in: ["Hentai", "Ecchi"]
                ) {
                  id
                  idMal
                  type
                  isAdult
                  title {
                    english
                    romaji
                  }
                  coverImage {
                    extraLarge
                    large
                    color
                  }
                  format
                  status
                  episodes
                  duration
                  genres
                  nextAiringEpisode {
                    episode
                    airingAt
                    timeUntilAiring
                  }
                }
              }
            }
        """

        const val SEED_RECOMMENDATIONS_BATCH_QUERY = """
            query SeedRecommendationsBatch(
              ${'$'}page: Int = 1,
              ${'$'}perPage: Int = 10,
              ${'$'}ids: [Int]
            ) {
              Page(page: ${'$'}page, perPage: ${'$'}perPage) {
                media(
                  id_in: ${'$'}ids,
                  type: ANIME,
                  isAdult: false,
                  genre_not_in: ["Hentai", "Ecchi"]
                ) {
                  id
                  genres
                  recommendations(perPage: 10, sort: RATING_DESC) {
                    nodes {
                      rating
                      mediaRecommendation {
                        id
                        idMal
                        type
                        isAdult
                        title {
                          english
                          romaji
                        }
                        coverImage {
                          extraLarge
                          large
                          color
                        }
                        format
                        episodes
                        genres
                        averageScore
                        popularity
                        relations {
                          edges {
                            relationType
                          }
                        }
                      }
                    }
                  }
                }
              }
            }
        """

        const val MEDIA_BY_IDS_BATCH_QUERY = """
            query MediaByIdsBatch(
              ${'$'}page: Int = 1,
              ${'$'}perPage: Int = 50,
              ${'$'}ids: [Int]
            ) {
              Page(page: ${'$'}page, perPage: ${'$'}perPage) {
                media(
                  id_in: ${'$'}ids,
                  type: ANIME,
                  isAdult: false,
                  genre_not_in: ["Hentai", "Ecchi"]
                ) {
                  id
                  idMal
                  type
                  isAdult
                  title {
                    english
                    romaji
                  }
                  coverImage {
                    extraLarge
                    large
                    color
                  }
                  format
                  status
                  episodes
                  duration
                  season
                  seasonYear
                  startDate {
                    year
                  }
                  genres
                  averageScore
                  popularity
                }
              }
            }
        """

        const val DISCOVERY_SEASON_QUERY = """
            query PopularSeasonAnime(
              ${'$'}page: Int = 1,
              ${'$'}perPage: Int = 12,
              ${'$'}season: MediaSeason,
              ${'$'}seasonYear: Int,
              ${'$'}sort: [MediaSort]
            ) {
              Page(page: ${'$'}page, perPage: ${'$'}perPage) {
                media(
                  type: ANIME,
                  isAdult: false,
                  genre_not_in: ["Hentai", "Ecchi"],
                  season: ${'$'}season,
                  seasonYear: ${'$'}seasonYear,
                  sort: ${'$'}sort
                ) {
                  id
                  idMal
                  type
                  isAdult
                  title {
                    english
                    romaji
                  }
                  coverImage {
                    extraLarge
                    large
                    color
                  }
                  format
                  status
                  episodes
                  duration
                  season
                  seasonYear
                  startDate {
                    year
                  }
                  genres
                  averageScore
                  popularity
                }
              }
            }
        """

        const val USER_ANIME_LIST_QUERY = """
            query UserAnimeList(${'$'}userName: String!) {
              MediaListCollection(userName: ${'$'}userName, type: ANIME) {
                user {
                  mediaListOptions {
                    scoreFormat
                  }
                }
                lists {
                  status
                  isCustomList
                  entries {
                    status
                    score
                    progress
                    media {
                      id
                      idMal
                      type
                      isAdult
                      title {
                        english
                        romaji
                      }
                      coverImage {
                        extraLarge
                        large
                        color
                      }
                      format
                      episodes
                      genres
                    }
                  }
                }
              }
            }
        """

        // Used solely during MAL XML import so ContentFilter can accurately count
        // entries blocked by Canonly before discarding them.
        const val MEDIA_BY_MAL_IDS_BATCH_QUERY = """
            query MediaByMalIdsBatch(
              ${'$'}page: Int = 1,
              ${'$'}perPage: Int = 50,
              ${'$'}malIds: [Int]
            ) {
              Page(page: ${'$'}page, perPage: ${'$'}perPage) {
                media(
                  idMal_in: ${'$'}malIds,
                  type: ANIME
                ) {
                  id
                  idMal
                  type
                  isAdult
                  title {
                    english
                    romaji
                  }
                  coverImage {
                    extraLarge
                    large
                    color
                  }
                  format
                  episodes
                  genres
                }
              }
            }
        """
    }
}
