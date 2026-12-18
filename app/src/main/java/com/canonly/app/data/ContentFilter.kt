package com.canonly.app.data

import com.canonly.app.model.AiringDay
import com.canonly.app.model.Anime

/**
 * Centralized safety filter applied unconditionally to every anime list exposed by repositories.
 * Always blocks adult/hentai content and the Ecchi genre across every screen.
 */
class ContentFilter {

    private val blockedGenreTags: Set<String> = setOf(
        "ecchi",
        "hentai",
        "erotica",
        "adult",
        "nsfw"
    )

    fun isAllowedMedia(isAdult: Boolean?, genres: List<String>): Boolean {
        if (isAdult == true) return false
        return genres.none { genre ->
            genre.trim().lowercase() in blockedGenreTags
        }
    }

    fun isAllowed(dto: com.canonly.app.data.anilist.AniListMediaDto): Boolean {
        return isAllowedMedia(dto.isAdult, dto.genres)
    }

    fun isAllowed(anime: Anime): Boolean {
        return isAllowedMedia(anime.isAdult, anime.genres)
    }

    fun filterAnimeList(animeList: List<Anime>): List<Anime> {
        return animeList.filter { isAllowed(it) }
    }

    fun filterAiringSchedule(
        days: List<AiringDay>,
        allowedAnimeIds: Set<String>
    ): List<AiringDay> {
        return days.map { day ->
            day.copy(entries = day.entries.filter { it.animeId in allowedAnimeIds })
        }
    }
}
