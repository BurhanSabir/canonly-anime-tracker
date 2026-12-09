package com.example.data

import com.example.model.AiringDay
import com.example.model.Anime

/**
 * Centralized safety filter applied to every anime list exposed by repositories.
 * Blocks adult/hentai content and the Ecchi genre across Home, Search, Calendar,
 * Recommendations, and Profile feeds.
 */
class ContentFilter {

    val blockedGenreTags: Set<String> = setOf(
        "ecchi",
        "hentai",
        "erotica",
        "adult",
        "nsfw"
    )

    fun isAllowed(anime: Anime, enabled: Boolean = true): Boolean {
        if (!enabled) return true
        if (anime.isAdult) return false
        return anime.genres.none { genre ->
            genre.trim().lowercase() in blockedGenreTags
        }
    }

    fun filterAnimeList(
        animeList: List<Anime>,
        enabled: Boolean = true
    ): List<Anime> {
        return animeList.filter { isAllowed(it, enabled) }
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
