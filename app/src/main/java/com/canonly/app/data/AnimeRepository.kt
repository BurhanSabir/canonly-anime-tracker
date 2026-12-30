package com.canonly.app.data

import com.canonly.app.data.anilist.AniListMediaDto
import com.canonly.app.data.anilist.AniListSearchFilter
import com.canonly.app.model.AiringDay
import com.canonly.app.model.Anime
import com.canonly.app.model.AppPreferences
import com.canonly.app.model.BotMessage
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

    /** Checks which episodes have aired for these shows. Throws when offline. */
    suspend fun refreshAiringInfo(anilistIds: Collection<Int>): List<AniListMediaDto> = emptyList()

    fun observeAnime(animeId: String): Flow<Anime?>

    /** Keeps shows that are on screen in memory, so their page opens with a cover and a name. */
    fun rememberSummaries(media: Collection<AniListMediaDto>) = Unit

    fun getCachedMediaDto(anilistId: Int): AniListMediaDto? = null

    suspend fun searchAnime(
        query: String,
        filter: AniListSearchFilter
    ): Result<List<Anime>> = Result.success(animeCatalog.value)

    /** Search results a page at a time, starting at page 1. An empty [query] gives what is trending. */
    suspend fun searchAnimePage(
        query: String,
        filter: AniListSearchFilter,
        page: Int
    ): Result<AnimePage> = searchAnime(query, filter).map { found ->
        AnimePage(items = if (page == 1) found else emptyList(), hasMore = false)
    }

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

data class AnimePage(
    val items: List<Anime>,
    val hasMore: Boolean
)
