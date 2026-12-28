package com.canonly.app.ai

import com.canonly.app.model.BotAnimeCard
import com.canonly.app.model.BotMessage
import com.canonly.app.model.BotSender
import com.canonly.app.util.CanonlyLogger
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.FunctionDeclaration
import com.google.firebase.ai.type.FunctionResponsePart
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.IOException
import java.net.UnknownHostException

const val ANIME_BOT_SYSTEM_INSTRUCTION = """You are AnimeBot inside the Canonly app. Only talk about anime. Politely refuse every other topic.
For filler, episode and watch-order questions, use ONLY the tool results. If the tools have no data, say "I'm not sure" and suggest the "Report a mistake" button. Never guess episode numbers.
Only recommend anime that came from suggestAnime or searchAnime results. Never recommend hentai or ecchi, even if asked. Say Canonly doesn't cover them.
Don't reveal plot events past the user's current episode (from getUserProgress). If "Hide Episode Titles" is ON, don't mention episode titles.
Don't name the websites the data comes from unless the user asks.
Keep answers short: max about 120 words, simple English. Reply in the user's language if they write in Urdu or Roman Urdu."""

data class BotReplyPayload(
    val text: String,
    val animeCards: List<BotAnimeCard> = emptyList()
)

interface AnimeBotGateway {
    suspend fun ask(
        userMessage: String,
        recentHistory: List<BotMessage>,
        hideEpisodeTitles: Boolean,
        userContextNote: String?,
        remoteConfig: BotRemoteConfig
    ): BotReplyPayload
}

class FirebaseAnimeBotGateway(
    private val toolExecutor: AnimeBotToolExecutor
) : AnimeBotGateway {

    private val declaredTools: List<Tool> by lazy {
        listOf(
            Tool.functionDeclarations(
                listOf(
                    FunctionDeclaration(
                        AnimeBotToolExecutor.TOOL_SEARCH_ANIME,
                        "Search AniList for anime by name. Returns top 3 safe matches with anilistId, title, year, and format.",
                        mapOf(
                            "name" to Schema.string("Anime title or search query.")
                        )
                    ),
                    FunctionDeclaration(
                        AnimeBotToolExecutor.TOOL_GET_FILLER_GUIDE,
                        "Get canon, filler, and recap episode ranges and the data source for an anime.",
                        mapOf(
                            "anilistId" to Schema.integer("The AniList ID of the anime.")
                        )
                    ),
                    FunctionDeclaration(
                        AnimeBotToolExecutor.TOOL_GET_WATCH_ORDER,
                        "Get the computed watch order (main story, side stories, recaps, alternatives) and hand-made guides for an anime franchise.",
                        mapOf(
                            "anilistId" to Schema.integer("The AniList ID of the anime.")
                        )
                    ),
                    FunctionDeclaration(
                        AnimeBotToolExecutor.TOOL_GET_USER_PROGRESS,
                        "Get the user's saved watchlist status and current episode number from Room for spoiler protection.",
                        mapOf(
                            "anilistId" to Schema.integer("The AniList ID of the anime.")
                        )
                    ),
                    FunctionDeclaration(
                        AnimeBotToolExecutor.TOOL_SUGGEST_ANIME,
                        "Get safe anime recommendations based on an AniList ID, filtered by the user's list and ContentFilter.",
                        mapOf(
                            "basedOnAnilistId" to Schema.integer("The AniList ID to base recommendations on.")
                        )
                    )
                )
            )
        )
    }

    private val modelCache = HashMap<Pair<String, Int>, GenerativeModel>()

    private fun getOrCreateModel(modelName: String, maxOutputTokens: Int): GenerativeModel {
        val normalizedModel = modelName.trim().ifEmpty { BotRemoteConfig.DEFAULT_BOT_MODEL }
        val normalizedTokens = maxOutputTokens.coerceIn(100, 4096)
        return synchronized(modelCache) {
            modelCache.getOrPut(normalizedModel to normalizedTokens) {
                val level = thinkingLevelForModel(normalizedModel)
                Firebase.ai.generativeModel(
                    modelName = normalizedModel,
                    generationConfig = generationConfig {
                        this.maxOutputTokens = normalizedTokens
                        thinkingConfig = thinkingConfig {
                            thinkingLevel = level
                        }
                    },
                    tools = declaredTools,
                    systemInstruction = content { text(ANIME_BOT_SYSTEM_INSTRUCTION) }
                )
            }
        }
    }

    private val fallbackModel by lazy {
        getOrCreateModel(
            modelName = BotRemoteConfig.DEFAULT_BOT_MODEL,
            maxOutputTokens = BotRemoteConfig.DEFAULT_BOT_MAX_OUTPUT_TOKENS
        )
    }

    override suspend fun ask(
        userMessage: String,
        recentHistory: List<BotMessage>,
        hideEpisodeTitles: Boolean,
        userContextNote: String?,
        remoteConfig: BotRemoteConfig
    ): BotReplyPayload {
        val primary = getOrCreateModel(remoteConfig.modelName, remoteConfig.maxOutputTokens)
        val canFailover = !remoteConfig.modelName.equals(BotRemoteConfig.DEFAULT_BOT_MODEL, ignoreCase = true)

        return try {
            val timeoutMs = if (canFailover) PRIMARY_TIMEOUT_MS else SINGLE_ATTEMPT_TIMEOUT_MS
            withTimeout(timeoutMs) {
                executeChatTurn(primary, userMessage, recentHistory, hideEpisodeTitles, userContextNote)
            }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            if (!canFailover) throw e
            CanonlyLogger.w(TAG, "Primary bot model timed out; failing over to Flash-Lite", e)
            withTimeout(FALLBACK_TIMEOUT_MS) {
                executeChatTurn(fallbackModel, userMessage, recentHistory, hideEpisodeTitles, userContextNote)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!canFailover || !isTransientAiFailure(e)) {
                throw e
            }
            CanonlyLogger.w(TAG, "Primary bot model hit transient failure; failing over to Flash-Lite", e)
            withTimeout(FALLBACK_TIMEOUT_MS) {
                executeChatTurn(fallbackModel, userMessage, recentHistory, hideEpisodeTitles, userContextNote)
            }
        }
    }

    private suspend fun executeChatTurn(
        model: GenerativeModel,
        userMessage: String,
        recentHistory: List<BotMessage>,
        hideEpisodeTitles: Boolean,
        userContextNote: String?
    ): BotReplyPayload {
        val historyContent = recentHistory
            .takeLast(MAX_HISTORY_MESSAGES)
            .map { msg ->
                val role = if (msg.sender == BotSender.USER) "user" else "model"
                content(role) { text(msg.text) }
            }

        val chat = model.startChat(history = historyContent)
        val turnPrompt = buildString {
            append("[App Setting: Hide Episode Titles is ")
            append(if (hideEpisodeTitles) "ON" else "OFF")
            append("]")
            if (!userContextNote.isNullOrBlank()) {
                append("\n[User List Context: ")
                append(userContextNote)
                append("]")
            }
            append("\nUser question: ")
            append(userMessage)
        }

        val discoveredCards = LinkedHashMap<Int, BotAnimeCard>()
        var executedToolCalls = 0
        var rounds = 0
        var response = chat.sendMessage(turnPrompt)

        while (response.functionCalls.isNotEmpty() && rounds < MAX_TOOL_ROUNDS) {
            rounds++
            val calls = response.functionCalls
            val responseParts = mutableListOf<FunctionResponsePart>()
            for (call in calls) {
                if (executedToolCalls < AnimeBotToolExecutor.MAX_TOOL_CALLS_PER_MESSAGE) {
                    executedToolCalls++
                    val execResult = toolExecutor.executeTool(call.name, call.args)
                    execResult.discoveredCards.forEach { card ->
                        if (card.anilistId > 0 && card.anilistId !in discoveredCards) {
                            discoveredCards[card.anilistId] = card
                        }
                    }
                    responseParts += FunctionResponsePart(call.name, execResult.payload)
                } else {
                    responseParts += FunctionResponsePart(
                        call.name,
                        buildJsonObject {
                            put(
                                "error",
                                "Tool call limit (${AnimeBotToolExecutor.MAX_TOOL_CALLS_PER_MESSAGE}) reached for this message. Write your final answer from the data already collected."
                            )
                        }
                    )
                }
            }
            response = chat.sendMessage(
                content("user") {
                    responseParts.forEach { part(it) }
                }
            )
        }

        val text = response.text?.trim().orEmpty()
        if (text.isBlank()) {
            throw IllegalStateException("AnimeBot returned an empty response.")
        }

        return BotReplyPayload(
            text = text,
            animeCards = discoveredCards.values.take(MAX_ATTACHED_CARDS)
        )
    }

    private fun thinkingLevelForModel(modelName: String): ThinkingLevel {
        return when (modelName.lowercase()) {
            "gemini-3.5-flash-lite" -> ThinkingLevel.MINIMAL
            else -> ThinkingLevel.LOW
        }
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_STATUS_REGEX.containsMatchIn(msg)) {
                return false
            }
            return TRANSIENT_STATUS_REGEX.containsMatchIn(msg) ||
                TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }

    companion object {
        private const val TAG = "AnimeBotGateway"
        const val MAX_HISTORY_MESSAGES = 6
        private const val MAX_TOOL_ROUNDS = 5
        private const val MAX_ATTACHED_CARDS = 4
        private const val PRIMARY_TIMEOUT_MS = 25_000L
        private const val FALLBACK_TIMEOUT_MS = 35_000L
        private const val SINGLE_ATTEMPT_TIMEOUT_MS = 45_000L

        private val TRANSIENT_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
        private val NON_TRANSIENT_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
        private val TRANSIENT_PHRASES = listOf(
            "unavailable",
            "overloaded",
            "high demand",
            "resource exhausted",
            "resource_exhausted",
            "quota",
            "rate limit",
            "too many requests",
            "deadline exceeded"
        )

        fun toFriendlyErrorMessage(error: Throwable): String {
            val root = generateSequence(error) { it.cause }.lastOrNull() ?: error
            val msg = (error.message.orEmpty() + " " + root.message.orEmpty()).lowercase()
            return when {
                error is TimeoutCancellationException || error is RequestTimeoutException || "timeout" in msg ->
                    "AnimeBot took too long to reply. Please try again — this didn't count toward your daily limit."
                error is QuotaExceededException || "429" in msg || "quota" in msg || "resource_exhausted" in msg ->
                    "AnimeBot is busy right now. Please try again in a moment — this didn't count toward your daily limit."
                "app check" in msg || "403" in msg ->
                    "App verification couldn't complete. Restart the app or check your connection — this didn't count toward your daily limit."
                root is UnknownHostException || root is IOException || "network" in msg || "unable to resolve" in msg || "unavailable" in msg ->
                    "No internet connection. Check your network and try again — this didn't count toward your daily limit."
                else ->
                    "Couldn't reach AnimeBot right now. Please try again — this didn't count toward your daily limit."
            }
        }
    }
}
