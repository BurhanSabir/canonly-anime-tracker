package com.canonly.app.data.jikan

import com.canonly.app.BuildConfig
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.io.IOException
import java.util.concurrent.TimeUnit

data class JikanEpisodePage(
    val page: Int,
    val hasNextPage: Boolean,
    val lastVisiblePage: Int,
    val episodes: List<JikanEpisodeDto>
)

open class JikanNetworkException(
    message: String,
    cause: Throwable? = null
) : IOException(message, cause)

interface JikanDataSource {
    suspend fun fetchEpisodesPage(malId: Int, page: Int): JikanEpisodePage
}

/**
 * Episode lists with filler marks. The public Jikan service closed on 1 October 2026. Tenrai serves
 * the same data in the same format, so only the address changed and the names here stayed.
 */
class JikanRemoteDataSource(
    private val api: JikanApi,
    private val rateLimiter: JikanRateLimiter = JikanRateLimiter(),
    private val max429Retries: Int = 3,
    private val maxServerRetries: Int = 1,
    private val sleeper: suspend (Long) -> Unit = { ms -> delay(ms) }
) : JikanDataSource {

    override suspend fun fetchEpisodesPage(malId: Int, page: Int): JikanEpisodePage {
        var attempt = 0
        var serverRetries = 0
        while (true) {
            val response = rateLimiter.enqueue {
                val res = try {
                    api.getAnimeEpisodes(malId = malId, page = page)
                } catch (e: IOException) {
                    throw JikanNetworkException("Network error calling Jikan", e)
                }
                if (res.code() == 429 && attempt < max429Retries) {
                    val waitMs = computeBackoffMillis(
                        retryAfterHeader = res.headers()["Retry-After"],
                        attempt = attempt
                    )
                    rateLimiter.pauseForBackoff(waitMs)
                }
                res
            }

            if (response.code() == 429) {
                if (attempt >= max429Retries) {
                    throw JikanNetworkException("Jikan HTTP 429 rate limit exceeded")
                }
                attempt++
                continue
            }

            if (response.code() == 404) {
                return JikanEpisodePage(
                    page = page,
                    hasNextPage = false,
                    lastVisiblePage = page,
                    episodes = emptyList()
                )
            }

            if (response.code() >= 500 && serverRetries < maxServerRetries) {
                serverRetries++
                sleeper(SERVER_RETRY_MS)
                continue
            }

            if (!response.isSuccessful) {
                throw JikanNetworkException("Jikan HTTP ${response.code()}")
            }

            val body = response.body()
                ?: throw JikanNetworkException("Empty Jikan response body")

            return JikanEpisodePage(
                page = page,
                hasNextPage = body.pagination?.hasNextPage == true,
                lastVisiblePage = body.pagination?.lastVisiblePage ?: page,
                episodes = body.data
            )
        }
    }

    private fun computeBackoffMillis(retryAfterHeader: String?, attempt: Int): Long {
        val headerSeconds = retryAfterHeader?.trim()?.toLongOrNull()
        if (headerSeconds != null && headerSeconds > 0L) {
            return (headerSeconds * 1_000L).coerceIn(1_000L, 15_000L)
        }
        return when (attempt) {
            0 -> 1_500L
            1 -> 3_000L
            else -> 6_000L
        }
    }

    companion object {
        private const val EPISODES_BASE_URL = "https://api.tenrai.org/v1/"
        private const val SERVER_RETRY_MS = 800L

        fun createDefaultApi(): JikanApi = createRetrofit().create(JikanApi::class.java)

        fun createSearchApi(): JikanSearchApi = createRetrofit().create(JikanSearchApi::class.java)

        private fun createRetrofit(): Retrofit {
            val logging = HttpLoggingInterceptor().apply {
                level = if (BuildConfig.DEBUG) {
                    HttpLoggingInterceptor.Level.BASIC
                } else {
                    HttpLoggingInterceptor.Level.NONE
                }
            }
            val okHttpClient = OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .addInterceptor(logging)
                .build()

            val json = Json {
                ignoreUnknownKeys = true
                explicitNulls = false
                coerceInputValues = true // An empty filler or recap mark means "no"
            }

            return Retrofit.Builder()
                .baseUrl(EPISODES_BASE_URL)
                .client(okHttpClient)
                .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
                .build()
        }
    }
}
