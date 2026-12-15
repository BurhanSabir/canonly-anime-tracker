package com.example.data

import com.example.model.AiringDay
import com.example.model.Anime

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

    fun isAllowed(anime: Anime): Boolean {
        if (anime.isAdult) return false
        return anime.genres.none { genre ->
            genre.trim().lowercase() in blockedGenreTags
        }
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
