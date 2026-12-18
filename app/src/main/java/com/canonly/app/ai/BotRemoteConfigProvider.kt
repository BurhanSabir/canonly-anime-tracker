package com.canonly.app.ai

import com.canonly.app.BuildConfig
import com.google.firebase.Firebase
import com.google.firebase.remoteconfig.FirebaseRemoteConfig
import com.google.firebase.remoteconfig.remoteConfig
import com.google.firebase.remoteconfig.remoteConfigSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await

data class BotRemoteConfig(
    val botEnabled: Boolean = DEFAULT_BOT_ENABLED,
    val dailyLimit: Int = DEFAULT_BOT_DAILY_LIMIT,
    val modelName: String = DEFAULT_BOT_MODEL,
    val maxOutputTokens: Int = DEFAULT_BOT_MAX_OUTPUT_TOKENS
) {
    companion object {
        const val KEY_BOT_ENABLED = "bot_enabled"
        const val KEY_BOT_DAILY_LIMIT = "bot_daily_limit"
        const val KEY_BOT_MODEL = "bot_model"
        const val KEY_BOT_MAX_OUTPUT_TOKENS = "bot_max_output_tokens"

        const val DEFAULT_BOT_ENABLED = true
        const val DEFAULT_BOT_DAILY_LIMIT = 5
        const val DEFAULT_BOT_MODEL = "gemini-3.5-flash-lite"
        const val DEFAULT_BOT_MAX_OUTPUT_TOKENS = 400
    }
}

interface BotRemoteConfigProvider {
    val configFlow: StateFlow<BotRemoteConfig>
    suspend fun refresh(): BotRemoteConfig
}

class FirebaseBotRemoteConfigProvider(
    private val remoteConfig: FirebaseRemoteConfig = Firebase.remoteConfig
) : BotRemoteConfigProvider {

    private val _configFlow = MutableStateFlow(BotRemoteConfig())
    override val configFlow: StateFlow<BotRemoteConfig> = _configFlow.asStateFlow()

    init {
        val settings = remoteConfigSettings {
            minimumFetchIntervalInSeconds = if (BuildConfig.DEBUG) 60L else 3600L
        }
        runCatching {
            remoteConfig.setConfigSettingsAsync(settings)
            remoteConfig.setDefaultsAsync(
                mapOf(
                    BotRemoteConfig.KEY_BOT_ENABLED to BotRemoteConfig.DEFAULT_BOT_ENABLED,
                    BotRemoteConfig.KEY_BOT_DAILY_LIMIT to BotRemoteConfig.DEFAULT_BOT_DAILY_LIMIT.toLong(),
                    BotRemoteConfig.KEY_BOT_MODEL to BotRemoteConfig.DEFAULT_BOT_MODEL,
                    BotRemoteConfig.KEY_BOT_MAX_OUTPUT_TOKENS to BotRemoteConfig.DEFAULT_BOT_MAX_OUTPUT_TOKENS.toLong()
                )
            )
            _configFlow.value = readCurrentConfig()
        }
    }

    override suspend fun refresh(): BotRemoteConfig {
        return try {
            remoteConfig.fetchAndActivate().await()
            val updated = readCurrentConfig()
            _configFlow.value = updated
            updated
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            val current = runCatching { readCurrentConfig() }.getOrElse { _configFlow.value }
            _configFlow.value = current
            current
        }
    }

    private fun readCurrentConfig(): BotRemoteConfig {
        val enabled = remoteConfig.getBoolean(BotRemoteConfig.KEY_BOT_ENABLED)
        val limit = remoteConfig.getLong(BotRemoteConfig.KEY_BOT_DAILY_LIMIT)
            .toInt()
            .coerceIn(1, 100)
        val model = remoteConfig.getString(BotRemoteConfig.KEY_BOT_MODEL)
            .trim()
            .ifEmpty { BotRemoteConfig.DEFAULT_BOT_MODEL }
        val maxTokens = remoteConfig.getLong(BotRemoteConfig.KEY_BOT_MAX_OUTPUT_TOKENS)
            .toInt()
            .coerceIn(100, 4096)
        return BotRemoteConfig(
            botEnabled = enabled,
            dailyLimit = limit,
            modelName = model,
            maxOutputTokens = maxTokens
        )
    }
}

class StaticBotRemoteConfigProvider(
    initialConfig: BotRemoteConfig = BotRemoteConfig()
) : BotRemoteConfigProvider {
    private val _configFlow = MutableStateFlow(initialConfig)
    override val configFlow: StateFlow<BotRemoteConfig> = _configFlow.asStateFlow()

    override suspend fun refresh(): BotRemoteConfig = _configFlow.value

    fun setConfig(config: BotRemoteConfig) {
        _configFlow.value = config
    }
}
