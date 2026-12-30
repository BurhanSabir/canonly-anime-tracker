package com.canonly.app.ai

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.canonly.app.data.AniListRepository
import com.canonly.app.data.AnimeBlockedException
import com.canonly.app.data.AnimeRepository
import com.canonly.app.data.ContentFilter
import com.canonly.app.data.anilist.AniListSearchFilter
import com.canonly.app.data.anilist.RecommendationsRepository
import com.canonly.app.data.anilist.WatchOrderRepository
import com.canonly.app.data.jikan.EpisodeGuideRepository
import com.canonly.app.data.watchlist.WatchlistRepository
import com.canonly.app.data.watchlist.resolveAniListIdOrNull
import com.canonly.app.model.Anime
import com.canonly.app.model.BotAnimeCard
import com.canonly.app.model.Episode
import com.canonly.app.model.EpisodeType
import com.canonly.app.model.WatchOrderKind
import com.canonly.app.model.WatchOrderNodeItem
import com.canonly.app.model.WatchStatus
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

data class ToolExecutionResult(
    val payload: JsonObject,
    val discoveredCards: List<BotAnimeCard> = emptyList()
)

/**
 * Executes the 5 AnimeBot Gemini tools against Canonly's real repositories and enforces
 * ContentFilter + Hide Episode Titles constraints on all returned payloads.
 */
class AnimeBotToolExecutor(
    private val animeRepository: AnimeRepository,
    private val watchlistRepository: WatchlistRepository,
    private val episodeGuideRepository: EpisodeGuideRepository?,
    private val watchOrderRepository: WatchOrderRepository,
    private val recommendationsRepository: RecommendationsRepository,
    private val contentFilter: ContentFilter = ContentFilter()
) {
    suspend fun executeTool(
        name: String,
        args: Map<String, JsonElement>
    ): ToolExecutionResult {
        return when (name) {
            TOOL_SEARCH_ANIME -> {
                val query = args["name"]?.jsonPrimitive?.content?.trim().orEmpty()
                searchAnime(query)
            }
            TOOL_GET_FILLER_GUIDE -> {
                val anilistId = extractIntArg(args["anilistId"]) ?: 0
                getFillerGuide(anilistId)
            }
            TOOL_GET_WATCH_ORDER -> {
                val anilistId = extractIntArg(args["anilistId"]) ?: 0
                getWatchOrder(anilistId)
            }
            TOOL_GET_USER_PROGRESS -> {
                val anilistId = extractIntArg(args["anilistId"]) ?: 0
                getUserProgress(anilistId)
            }
            TOOL_SUGGEST_ANIME -> {
                val basedOnId = extractIntArg(args["basedOnAnilistId"]) ?: 0
                suggestAnime(basedOnId)
            }
            else -> ToolExecutionResult(
                payload = buildJsonObject {
                    put("error", "Unknown tool: $name")
                }
            )
        }
    }

    suspend fun searchAnime(name: String): ToolExecutionResult {
        if (name.isBlank()) {
            return ToolExecutionResult(
                payload = buildJsonObject {
                    put("matches", JsonArray(emptyList()))
                    put("note", "Empty search query.")
                }
            )
        }
        val result = animeRepository.searchAnime(name, AniListSearchFilter.ALL)
        val matches = result.getOrNull()
            .orEmpty()
            .filter { contentFilter.isAllowed(it) }
            .mapNotNull { anime ->
                val aniId = anime.resolveAniListIdOrNull() ?: return@mapNotNull null
                anime to aniId
            }
            .take(3)

        val cards = matches.map { (anime, aniId) -> anime.toBotAnimeCard(aniId) }
        val payload = buildJsonObject {
            put(
                "matches",
                buildJsonArray {
                    matches.forEach { (anime, aniId) ->
                        add(
                            buildJsonObject {
                                put("anilistId", aniId)
                                put("title", anime.title)
                                if (anime.year > 0) put("year", anime.year)
                                put("format", anime.format.ifBlank { "TV" })
                            }
                        )
                    }
                }
            )
        }
        return ToolExecutionResult(payload = payload, discoveredCards = cards)
    }

    suspend fun getFillerGuide(anilistId: Int): ToolExecutionResult {
        if (anilistId <= 0) {
            return ToolExecutionResult(
                payload = buildJsonObject {
                    put("hasData", false)
                    put("error", "Invalid anilistId")
                }
            )
        }
        val canonicalId = AniListRepository.canonicalIdForAniList(anilistId)
        val detailResult = animeRepository.fetchAnimeDetail(canonicalId)
        val detailFailure = detailResult.exceptionOrNull()
        if (detailFailure is AnimeBlockedException) {
            return ToolExecutionResult(
                payload = buildJsonObject {
                    put("anilistId", anilistId)
                    put("blocked", true)
                    put("hasData", false)
                    put("message", "Canonly doesn't cover adult or ecchi titles.")
                }
            )
        }
        val anime = detailResult.getOrNull()
        if (anime != null && !contentFilter.isAllowed(anime)) {
            return ToolExecutionResult(
                payload = buildJsonObject {
                    put("anilistId", anilistId)
                    put("blocked", true)
                    put("hasData", false)
                    put("message", "Canonly doesn't cover adult or ecchi titles.")
                }
            )
        }

        var guideEpisodes = episodeGuideRepository?.getMergedGuideEpisodes(anilistId).orEmpty()
        var isFromMal = episodeGuideRepository != null && guideEpisodes.isNotEmpty()
        if (guideEpisodes.isEmpty() && episodeGuideRepository != null && anime != null) {
            episodeGuideRepository.ensureGuideLoaded(
                anilistId = anilistId,
                malId = anime.malId,
                format = anime.format,
                knownTotalEpisodes = anime.knownTotalEpisodes,
                durationMinutes = anime.episodeDurationMinutes
            )
            guideEpisodes = episodeGuideRepository.getMergedGuideEpisodes(anilistId)
            isFromMal = guideEpisodes.isNotEmpty()
        }

        val fallbackSampleEpisodes = if (guideEpisodes.isEmpty() && anime?.hasFillerGuide == true) {
            anime.episodes
        } else {
            emptyList()
        }
        val episodes = guideEpisodes.ifEmpty { fallbackSampleEpisodes }
        val hasCorrections = episodeGuideRepository?.hasCorrectionsFor(anilistId) == true

        val sourceLabel = when {
            episodes.isEmpty() -> "None"
            isFromMal && hasCorrections -> "MyAnimeList via Tenrai + Canonly corrections"
            isFromMal -> "MyAnimeList via Tenrai"
            anime?.isMalGuideSource == true -> "MyAnimeList"
            else -> "Canonly guide"
        }

        val hideTitles = animeRepository.preferences.value.hideEpisodeTitles
        val card = anime?.toBotAnimeCard(anilistId)
        val payload = if (episodes.isEmpty()) {
            buildJsonObject {
                put("anilistId", anilistId)
                anime?.title?.let { put("title", it) }
                put("hasData", false)
                put("dataSource", "None")
                put("hideEpisodeTitles", hideTitles)
            }
        } else {
            val canonRanges = formatEpisodeRanges(episodes, EpisodeType.CANON)
            val fillerRanges = formatEpisodeRanges(episodes, EpisodeType.FILLER)
            val recapRanges = formatEpisodeRanges(episodes, EpisodeType.RECAP)
            buildJsonObject {
                put("anilistId", anilistId)
                anime?.title?.let { put("title", it) }
                put("hasData", true)
                put("dataSource", sourceLabel)
                put("totalEpisodes", episodes.size)
                put("canonCount", episodes.count { it.type == EpisodeType.CANON })
                put("fillerCount", episodes.count { it.type == EpisodeType.FILLER })
                put("recapCount", episodes.count { it.type == EpisodeType.RECAP })
                put("canonRanges", canonRanges)
                put("fillerRanges", fillerRanges)
                put("recapRanges", recapRanges)
                put("hideEpisodeTitles", hideTitles)
            }
        }

        return ToolExecutionResult(
            payload = payload,
            discoveredCards = listOfNotNull(card)
        )
    }

    suspend fun getWatchOrder(anilistId: Int): ToolExecutionResult {
        if (anilistId <= 0) {
            return ToolExecutionResult(
                payload = buildJsonObject {
                    put("hasWatchOrder", false)
                    put("error", "Invalid anilistId")
                }
            )
        }
        val orderResult = watchOrderRepository.loadFranchiseWatchOrder(
            AniListRepository.canonicalIdForAniList(anilistId)
        )
        val failure = orderResult.exceptionOrNull()
        if (failure is AnimeBlockedException) {
            return ToolExecutionResult(
                payload = buildJsonObject {
                    put("anilistId", anilistId)
                    put("blocked", true)
                    put("hasWatchOrder", false)
                    put("message", "Canonly doesn't cover adult or ecchi titles.")
                }
            )
        }
        val order = orderResult.getOrNull()
        if (order == null || (!order.isFromGuide && order.releaseTimeline.isEmpty() && order.alternatives.isEmpty())) {
            return ToolExecutionResult(
                payload = buildJsonObject {
                    put("anilistId", anilistId)
                    put("hasWatchOrder", false)
                    order?.rootTitle?.takeIf { it.isNotBlank() }?.let { put("title", it) }
                }
            )
        }

        val sourceLabel = if (order.isFromGuide) "Hand-checked Canonly guide" else "AniList relations"
        val releaseItems = order.releaseTimeline.mainFirst(25)
        val cards = mutableListOf<BotAnimeCard>()
        val rootNode = (order.releaseTimeline + order.alternatives).firstOrNull { it.anilistId == anilistId }
        if (rootNode != null) {
            cards += rootNode.toBotAnimeCard()
        }

        val payload = buildJsonObject {
            put("anilistId", anilistId)
            put("rootTitle", order.rootTitle)
            put("hasWatchOrder", true)
            put("source", sourceLabel)
            put("hasStoryOrder", order.hasDualOrder)
            if (order.isStoryOrderBest) put("bestOrderForNewViewers", "storyOrder")
            if (order.hiddenCount > 0) put("titlesHiddenByContentRules", order.hiddenCount)
            put("releaseOrder", buildNodesJsonArray(releaseItems))
            if (order.hasDualOrder) {
                put("storyOrder", buildNodesJsonArray(order.storyTimeline.mainFirst(25)))
            }
            if (order.alternatives.isNotEmpty()) {
                put("alternatives", buildNodesJsonArray(order.alternatives.take(10)))
            }
        }
        return ToolExecutionResult(payload = payload, discoveredCards = cards)
    }

    suspend fun getUserProgress(anilistId: Int): ToolExecutionResult {
        val hideTitles = animeRepository.preferences.value.hideEpisodeTitles
        val entry = watchlistRepository.entries.first()
            .firstOrNull { !it.isDeleted && it.anilistId == anilistId }
        val payload = if (entry == null) {
            buildJsonObject {
                put("anilistId", anilistId)
                put("inList", false)
                put("status", WatchStatus.NONE.name)
                put("currentEpisode", 0)
                put("hideEpisodeTitles", hideTitles)
            }
        } else {
            buildJsonObject {
                put("anilistId", anilistId)
                put("title", entry.title)
                put("inList", true)
                put("status", entry.watchStatus.name)
                put("currentEpisode", entry.currentEpisode)
                entry.totalEpisodes?.let { put("totalEpisodes", it) }
                entry.rating?.let { put("rating", it) }
                put("hideEpisodeTitles", hideTitles)
            }
        }
        return ToolExecutionResult(payload = payload)
    }

    suspend fun suggestAnime(basedOnAnilistId: Int): ToolExecutionResult {
        if (basedOnAnilistId <= 0) {
            return ToolExecutionResult(
                payload = buildJsonObject {
                    put("suggestions", JsonArray(emptyList()))
                }
            )
        }
        val entries = watchlistRepository.entries.first()
        val watchlistIds = entries.filter { !it.isDeleted }.mapTo(HashSet()) { it.anilistId }
        val recs = recommendationsRepository.fetchFansAlsoLikedForDetail(
            anilistId = basedOnAnilistId,
            watchlistIds = watchlistIds
        ).filter { contentFilter.isAllowed(it.anime) }.take(5)

        val cards = recs.map { item -> item.anime.toBotAnimeCard(item.anilistId) }
        val payload = buildJsonObject {
            put("basedOnAnilistId", basedOnAnilistId)
            put(
                "suggestions",
                buildJsonArray {
                    recs.forEach { item ->
                        add(
                            buildJsonObject {
                                put("anilistId", item.anilistId)
                                put("title", item.anime.title)
                                put("format", item.anime.format)
                                if (item.anime.year > 0) put("year", item.anime.year)
                                if (item.anime.totalEpisodes > 0) put("episodes", item.anime.totalEpisodes)
                                put(
                                    "genres",
                                    buildJsonArray {
                                        item.anime.genres.take(4).forEach { g -> add(JsonPrimitive(g)) }
                                    }
                                )
                            }
                        )
                    }
                }
            )
        }
        return ToolExecutionResult(payload = payload, discoveredCards = cards)
    }

    /** At most [limit] entries, in the same order, dropping side stories before any main part. */
    private fun List<WatchOrderNodeItem>.mainFirst(limit: Int): List<WatchOrderNodeItem> {
        if (size <= limit) return this
        val keep = sortedBy { it.kind != WatchOrderKind.MAIN }.take(limit).toSet()
        return filter { it in keep }
    }

    private fun buildNodesJsonArray(nodes: List<WatchOrderNodeItem>): JsonArray {
        return buildJsonArray {
            nodes.forEach { node ->
                val group = when (node.kind) {
                    WatchOrderKind.MAIN -> "main"
                    WatchOrderKind.SIDE_STORY -> "side"
                    WatchOrderKind.RECAP_SKIP -> "recap"
                }
                add(
                    buildJsonObject {
                        put("anilistId", node.anilistId)
                        put("title", node.title)
                        put("group", group)
                        put("format", node.format)
                        node.year?.let { put("year", it) }
                        node.episodesCount?.let { put("episodes", it) }
                        node.note?.takeIf { it.isNotBlank() }?.let { put("note", it) }
                    }
                )
            }
        }
    }

    private fun extractIntArg(element: JsonElement?): Int? {
        val prim = element?.jsonPrimitive ?: return null
        return prim.intOrNull ?: prim.content.trim().toIntOrNull()
    }

    private fun Anime.toBotAnimeCard(resolvedAniId: Int): BotAnimeCard {
        val canonical = if (id.startsWith("anilist_") || AniListRepository.coreSampleToAniListId.containsKey(id)) {
            id
        } else {
            AniListRepository.canonicalIdForAniList(resolvedAniId)
        }
        return BotAnimeCard(
            animeId = canonical,
            anilistId = resolvedAniId,
            title = title,
            format = format.ifBlank { null },
            year = year.takeIf { it > 0 },
            coverImageUrl = coverImageUrl,
            accentColor = accentColor,
            malId = malId,
            knownTotalEpisodes = knownTotalEpisodes ?: totalEpisodes.takeIf { it > 0 },
            episodeDurationMinutes = episodeDurationMinutes?.takeIf { it > 0 }
        )
    }

    private fun WatchOrderNodeItem.toBotAnimeCard(): BotAnimeCard {
        return BotAnimeCard(
            animeId = canonicalAnimeId,
            anilistId = anilistId,
            title = title,
            format = format.ifBlank { null },
            year = year,
            coverImageUrl = coverImageUrl,
            accentColor = accentColor,
            malId = malId,
            knownTotalEpisodes = episodesCount,
            episodeDurationMinutes = null
        )
    }

    companion object {
        const val TOOL_SEARCH_ANIME = "searchAnime"
        const val TOOL_GET_FILLER_GUIDE = "getFillerGuide"
        const val TOOL_GET_WATCH_ORDER = "getWatchOrder"
        const val TOOL_GET_USER_PROGRESS = "getUserProgress"
        const val TOOL_SUGGEST_ANIME = "suggestAnime"
        const val MAX_TOOL_CALLS_PER_MESSAGE = 4

        fun formatEpisodeRanges(episodes: List<Episode>, type: EpisodeType): String {
            val nums = episodes
                .filter { it.type == type && it.number > 0 }
                .map { it.number }
                .distinct()
                .sorted()
            if (nums.isEmpty()) return "None"

            val ranges = mutableListOf<String>()
            var start = nums.first()
            var prev = nums.first()
            for (i in 1 until nums.size) {
                val curr = nums[i]
                if (curr == prev + 1) {
                    prev = curr
                } else {
                    ranges += if (start == prev) "$start" else "$start-$prev"
                    start = curr
                    prev = curr
                }
            }
            ranges += if (start == prev) "$start" else "$start-$prev"
            return ranges.joinToString(", ")
        }
    }
}
