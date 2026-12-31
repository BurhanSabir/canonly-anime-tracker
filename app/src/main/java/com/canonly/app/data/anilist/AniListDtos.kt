package com.canonly.app.data.anilist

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
data class AniListPageInfoDto(
    val hasNextPage: Boolean? = null
)

@Serializable
data class AniListPageDto(
    val pageInfo: AniListPageInfoDto? = null,
    val media: List<AniListMediaDto> = emptyList(),
    val airingSchedules: List<AniListAiringScheduleDto> = emptyList()
)

data class AniListSearchPage(
    val media: List<AniListMediaDto>,
    val hasNextPage: Boolean
)

@Serializable
data class AniListAiringScheduleDto(
    val id: Int,
    val airingAt: Long,
    val episode: Int,
    val media: AniListMediaDto? = null
)

@Serializable
data class AniListMediaData(
    @SerialName("Media")
    val media: AniListMediaDto? = null
)

@Serializable
data class AniListMediaDto(
    val id: Int,
    val idMal: Int? = null,
    val type: String? = null,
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
    val popularity: Int? = null,
    val description: String? = null,
    val nextAiringEpisode: AniListNextAiringEpisodeDto? = null,
    val relations: AniListMediaConnectionDto? = null,
    val recommendations: AniListRecommendationConnectionDto? = null,
    val tags: List<AniListTagDto> = emptyList(),
    val streamingEpisodes: List<AniListStreamingEpisodeDto>? = null
)

/** "Episode 5 - First Battle", as a streaming site names it. Only the text is used, never the link. */
@Serializable
data class AniListStreamingEpisodeDto(
    val title: String? = null
)

@Serializable
data class AniListTagDto(
    val name: String,
    val rank: Int? = null,
    val isMediaSpoiler: Boolean? = null
)

@Serializable
data class AniListRecommendationConnectionDto(
    val nodes: List<AniListRecommendationNodeDto> = emptyList()
)

@Serializable
data class AniListRecommendationNodeDto(
    val rating: Int? = null,
    val mediaRecommendation: AniListMediaDto? = null
)

@Serializable
data class AniListMediaConnectionDto(
    val edges: List<AniListRelationEdgeDto> = emptyList()
)

@Serializable
data class AniListRelationEdgeDto(
    val relationType: String? = null,
    val node: AniListMediaDto? = null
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
) {
    /** The sharpest cover. Null when AniList only has its grey "no picture" file: the app draws its own. */
    val bestUrl: String?
        get() = listOf(extraLarge, large).firstOrNull { !it.isNullOrBlank() && !it.contains("/default.") }
}

@Serializable
data class AniListFuzzyDateDto(
    val year: Int? = null,
    val month: Int? = null,
    val day: Int? = null
)

@Serializable
data class AniListNextAiringEpisodeDto(
    val episode: Int,
    val airingAt: Long? = null,
    val timeUntilAiring: Int? = null
)

@Serializable
data class AniListMediaListCollectionData(
    @SerialName("MediaListCollection")
    val mediaListCollection: AniListMediaListCollectionDto? = null
)

@Serializable
data class AniListMediaListCollectionDto(
    val user: AniListMediaListUserDto? = null,
    val lists: List<AniListMediaListGroupDto> = emptyList()
)

@Serializable
data class AniListMediaListUserDto(
    val mediaListOptions: AniListMediaListOptionsDto? = null
)

@Serializable
data class AniListMediaListOptionsDto(
    val scoreFormat: String? = null
)

@Serializable
data class AniListMediaListGroupDto(
    val status: String? = null,
    val isCustomList: Boolean? = null,
    val entries: List<AniListMediaListEntryDto> = emptyList()
)

@Serializable
data class AniListMediaListEntryDto(
    val status: String? = null,
    val score: Double? = null,
    val progress: Int? = null,
    val media: AniListMediaDto? = null
)

