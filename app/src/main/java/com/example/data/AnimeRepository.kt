package com.example.data

import com.example.data.anilist.AniListSearchFilter
import com.example.model.AiringDay
import com.example.model.Anime
import com.example.model.AppPreferences
import com.example.model.BotMessage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

class AnimeBlockedException(
    message: String = "This title isn't available in Canonly"
) : Exception(message)

/**
 * Repository abstraction separating UI/ViewModels from data source implementation.
 */
interface AnimeRepository {
    val animeCatalog: StateFlow<List<Anime>>
    val airingWeek: StateFlow<List<AiringDay>>
    val botMessages: StateFlow<List<BotMessage>>
    val botQuestionsRemaining: StateFlow<Int>
    val preferences: StateFlow<AppPreferences>

    val cachedMaxAiredEpisodes: Flow<Map<Int, Int>>
        get() = kotlinx.coroutines.flow.flowOf(emptyMap())

    fun observeAnime(animeId: String): Flow<Anime?>

    suspend fun searchAnime(
        query: String,
        filter: AniListSearchFilter
    ): Result<List<Anime>> = Result.success(animeCatalog.value)

    suspend fun fetchAnimeDetail(animeId: String): Result<Anime?> =
        Result.success(animeCatalog.value.firstOrNull { it.id == animeId })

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
