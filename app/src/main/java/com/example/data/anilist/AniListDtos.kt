package com.example.data.anilist

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

@Serializable
data class GraphQLRequest(
    val query: String,
    val variables: JsonObject
)

@Serializable
data class GraphQLResponse<T>(
    val data: T? = null,
    val errors: List<GraphQLErrorDto>? = null
)

@Serializable
data class GraphQLErrorDto(
    val message: String? = null,
    val status: Int? = null
)

@Serializable
data class AniListPageData(
    @SerialName("Page")
    val page: AniListPageDto? = null
)

@Serializable
data class AniListPageDto(
    val media: List<AniListMediaDto> = emptyList()
)

@Serializable
data class AniListMediaData(
    @SerialName("Media")
    val media: AniListMediaDto? = null
)

@Serializable
data class AniListMediaDto(
    val id: Int,
    val isAdult: Boolean? = null,
    val title: AniListTitleDto? = null,
    val coverImage: AniListCoverImageDto? = null,
    val format: String? = null,
    val status: String? = null,
    val episodes: Int? = null,
    val duration: Int? = null,
    val season: String? = null,
    val seasonYear: Int? = null,
    val startDate: AniListFuzzyDateDto? = null,
    val genres: List<String> = emptyList(),
    val averageScore: Int? = null,
    val description: String? = null,
    val nextAiringEpisode: AniListNextAiringEpisodeDto? = null
)

@Serializable
data class AniListTitleDto(
    val english: String? = null,
    val romaji: String? = null
)

@Serializable
data class AniListCoverImageDto(
    val extraLarge: String? = null,
    val large: String? = null,
    val color: String? = null
)

@Serializable
data class AniListFuzzyDateDto(
    val year: Int? = null
)

@Serializable
data class AniListNextAiringEpisodeDto(
    val episode: Int,
    val airingAt: Long? = null,
    val timeUntilAiring: Int? = null
)
