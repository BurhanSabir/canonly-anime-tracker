package com.canonly.app.ai

import com.canonly.app.model.BotMessage
import com.canonly.app.model.BotSender
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class PendingBotPrompt(
    val text: String,
    val anilistId: Int? = null,
    val createdAtMillis: Long = System.currentTimeMillis()
)

/**
 * Memory-only session store for AnimeBot chat history and cross-tab Detail -> AnimeBot prompts.
 * Cleared automatically when the process closes (no Room or disk persistence).
 */
class AnimeBotSessionStore {
    private val _messages = MutableStateFlow(listOf(buildWelcomeMessage()))
    val messages: StateFlow<List<BotMessage>> = _messages.asStateFlow()

    private val _pendingPrompt = MutableStateFlow<PendingBotPrompt?>(null)
    val pendingPrompt: StateFlow<PendingBotPrompt?> = _pendingPrompt.asStateFlow()

    fun appendMessage(message: BotMessage) {
        _messages.update { it + message }
    }

    fun markReported(messageId: String, isReported: Boolean = true) {
        _messages.update { list -> list.map { if (it.id == messageId) it.copy(isReported = isReported) else it } }
    }

    fun getHistoryForModel(): List<BotMessage> {
        return _messages.value
            .filter { it.id != WELCOME_MESSAGE_ID && !it.isError }
            .takeLast(FirebaseAnimeBotGateway.MAX_HISTORY_MESSAGES)
    }

    fun queuePromptFromDetail(text: String, anilistId: Int? = null) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        _pendingPrompt.value = PendingBotPrompt(
            text = trimmed,
            anilistId = anilistId
        )
    }

    fun consumePendingPrompt(): PendingBotPrompt? {
        val current = _pendingPrompt.value
        if (current != null) {
            _pendingPrompt.value = null
        }
        return current
    }

    fun clearSession() {
        _messages.value = listOf(buildWelcomeMessage())
        _pendingPrompt.value = null
    }

    companion object {
        const val WELCOME_MESSAGE_ID = "bot_welcome_initial"

        private fun buildWelcomeMessage(): BotMessage = BotMessage(
            id = WELCOME_MESSAGE_ID,
            sender = BotSender.BOT,
            text = "Ask me if an episode is filler, what watch order to follow, or what anime to watch next. I check Canonly's guides and your list before answering."
        )
    }
}
