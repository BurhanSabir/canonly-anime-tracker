package com.example.data

import com.example.model.AiringDay
import com.example.model.Anime
import com.example.model.AppPreferences
import com.example.model.BotMessage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * Repository abstraction separating UI/ViewModels from data source implementation.
 * Currently backed by SampleAnimeRepository; designed to swap cleanly to AniList API later.
 */
interface AnimeRepository {
    val animeCatalog: StateFlow<List<Anime>>
    val airingWeek: StateFlow<List<AiringDay>>
    val botMessages: StateFlow<List<BotMessage>>
    val botQuestionsRemaining: StateFlow<Int>
    val preferences: StateFlow<AppPreferences>

    fun observeAnime(animeId: String): Flow<Anime?>

    fun toggleNightMode()
    fun toggleSkipFiller()
    fun toggleHideEpisodeTitles()

    fun toggleEpisodeWatched(animeId: String, episodeNumber: Int)
    fun markNextEpisodeWatched(animeId: String)
    fun cycleWatchStatus(animeId: String)
    fun addToWatchList(animeId: String)

    fun toggleWatchOrderStep(animeId: String, stepId: String)
    fun advanceWatchOrder(animeId: String)

    fun toggleAiringReminder(entryId: String)

    fun askAnimeBot(question: String)
}
