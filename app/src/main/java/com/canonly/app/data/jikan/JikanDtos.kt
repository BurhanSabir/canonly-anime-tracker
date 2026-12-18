package com.canonly.app.data.jikan

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class JikanEpisodesResponseDto(
    val pagination: JikanPaginationDto? = null,
    val data: List<JikanEpisodeDto> = emptyList()
)

@Serializable
data class JikanPaginationDto(
    @SerialName("last_visible_page")
    val lastVisiblePage: Int? = null,
    @SerialName("has_next_page")
    val hasNextPage: Boolean? = null
)

@Serializable
data class JikanEpisodeDto(
    @SerialName("mal_id")
    val malId: Int = 0,
    val title: String? = null,
    val filler: Boolean = false,
    val recap: Boolean = false
)
