package com.canonly.app.data.jikan

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Query

interface JikanSearchApi {
    @GET("anime")
    suspend fun searchAnime(
        @Query("q") query: String,
        @Query("limit") limit: Int,
        @Query("sfw") safeOnly: Boolean = true
    ): Response<JikanSearchResponseDto>
}

@Serializable
data class JikanSearchResponseDto(
    val data: List<JikanSearchItemDto> = emptyList()
)

@Serializable
data class JikanSearchItemDto(
    @SerialName("mal_id")
    val malId: Int = 0
)

/** Finds anime ids for a half-typed name. Uses the shared Jikan rate limiter. */
class JikanNameSearch(
    private val api: JikanSearchApi,
    private val rateLimiter: JikanRateLimiter
) {
    suspend fun findIds(query: String): List<Int> {
        val response = rateLimiter.enqueue { api.searchAnime(query = query, limit = MAX_RESULTS) }
        if (!response.isSuccessful) return emptyList()
        return response.body()?.data.orEmpty().map { it.malId }.filter { it > 0 }
    }

    private companion object {
        const val MAX_RESULTS = 15
    }
}
