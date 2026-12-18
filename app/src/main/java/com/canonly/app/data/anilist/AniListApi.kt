package com.canonly.app.data.anilist

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST

interface AniListApi {
    @POST("/")
    suspend fun executePageQuery(
        @Body request: GraphQLRequest
    ): Response<GraphQLResponse<AniListPageData>>

    @POST("/")
    suspend fun executeMediaQuery(
        @Body request: GraphQLRequest
    ): Response<GraphQLResponse<AniListMediaData>>

    @POST("/")
    suspend fun executeMediaListCollectionQuery(
        @Body request: GraphQLRequest
    ): Response<GraphQLResponse<AniListMediaListCollectionData>>
}
