package com.example.data.anilist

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
import java.io.IOException
import java.util.concurrent.TimeUnit

enum class AniListSearchFilter {
    ALL,
    TV,
    MOVIE,
    ACTION,
    ADVENTURE
}

open class AniListNetworkException(
    message: String,
    cause: Throwable? = null
) : IOException(message, cause)

class AniListRateLimitException(
    message: String = "Too many requests, try again in a moment"
) : AniListNetworkException(message)

interface AniListDataSource {
    suspend fun searchOrTrending(
        query: String,
        filter: AniListSearchFilter
    ): List<AniListMediaDto>

    suspend fun fetchAnimeDetail(anilistId: Int): AniListMediaDto?
}

class AniListRemoteDataSource(
    private val api: AniListApi,
    private val sleeper: suspend (Long) -> Unit = { delayMs -> delay(delayMs) }
) : AniListDataSource {

    override suspend fun searchOrTrending(
        query: String,
        filter: AniListSearchFilter
    ): List<AniListMediaDto> {
        val cleanQuery = query.trim()
        val variables = buildSearchVariables(cleanQuery, filter)
        val request = GraphQLRequest(
            query = SEARCH_OR_TRENDING_QUERY,
            variables = variables
        )
        val body = executeWith429Retry { api.executePageQuery(request) }
        return body.data?.page?.media.orEmpty()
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

    private suspend fun <T> executeWith429Retry(
        allowNotFound: Boolean = false,
        call: suspend () -> Response<GraphQLResponse<T>>
    ): GraphQLResponse<T> {
        var response = try {
            call()
        } catch (e: IOException) {
            throw AniListNetworkException("Network error calling AniList", e)
        }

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
            throw AniListNetworkException("AniList HTTP ${response.code()}")
        }

        val body = response.body()
            ?: throw AniListNetworkException("Empty AniList response body")

        if (body.data == null && !body.errors.isNullOrEmpty()) {
            val notFound = allowNotFound && body.errors.any { it.status == 404 }
            if (notFound) return body
            throw AniListNetworkException(
                body.errors.firstOrNull()?.message ?: "AniList GraphQL error"
            )
        }

        return body
    }

    internal fun buildSearchVariables(
        cleanQuery: String,
        filter: AniListSearchFilter
    ): JsonObject = buildJsonObject {
        put("page", 1)
        put("perPage", 25)
        if (cleanQuery.isNotEmpty()) {
            put("search", cleanQuery)
        } else {
            put("sort", buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive("TRENDING_DESC")) })
        }
        when (filter) {
            AniListSearchFilter.ALL -> Unit
            AniListSearchFilter.TV -> put("format", "TV")
            AniListSearchFilter.MOVIE -> put("format", "MOVIE")
            AniListSearchFilter.ACTION -> put(
                "genreIn",
                buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive("Action")) }
            )
            AniListSearchFilter.ADVENTURE -> put(
                "genreIn",
                buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive("Adventure")) }
            )
        }
    }

    companion object {
        private const val ANILIST_BASE_URL = "https://graphql.anilist.co/"
        private const val DEFAULT_RETRY_AFTER_MS = 1_000L
        private const val MAX_RETRY_AFTER_MS = 10_000L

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
                level = HttpLoggingInterceptor.Level.BASIC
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
                nextAiringEpisode {
                  episode
                  airingAt
                  timeUntilAiring
                }
              }
            }
        """
    }
}
