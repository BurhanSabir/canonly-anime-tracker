package com.canonly.app.data.jikan

import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

interface JikanApi {
    @GET("anime/{malId}/episodes")
    suspend fun getAnimeEpisodes(
        @Path("malId") malId: Int,
        @Query("page") page: Int
    ): Response<JikanEpisodesResponseDto>
}
