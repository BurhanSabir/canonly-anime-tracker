package com.canonly.app.data.anilist

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.suggestionsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "canonly_suggestions"
)

@Serializable
data class CachedForYouPick(
    val anilistId: Int,
    val reasonSeedId: Int
)

data class SuggestionsPreferences(
    val notInterestedIds: Set<Int> = emptySet(),
    val cachedPicks: List<CachedForYouPick> = emptyList(),
    val lastRefreshedAtMillis: Long = 0L,
    val mutationCountSinceRefresh: Int = 0
)

interface SuggestionsPreferencesStore {
    val preferencesFlow: Flow<SuggestionsPreferences>
    suspend fun getSnapshot(): SuggestionsPreferences
    suspend fun markNotInterested(anilistId: Int)
    suspend fun saveCachedPicks(picks: List<CachedForYouPick>, refreshedAtMillis: Long)
    suspend fun incrementMutationCount(): Int
}

class DataStoreSuggestionsPreferencesStore(
    context: Context
) : SuggestionsPreferencesStore {

    private val dataStore = context.applicationContext.suggestionsDataStore

    private object Keys {
        val NOT_INTERESTED_IDS = stringSetPreferencesKey("not_interested_anilist_ids")
        val CACHED_PICKS_JSON = stringPreferencesKey("cached_for_you_picks")
        val LAST_REFRESHED_AT = longPreferencesKey("for_you_last_refreshed_at")
        val MUTATION_COUNT = intPreferencesKey("for_you_mutation_count")
    }

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    override val preferencesFlow: Flow<SuggestionsPreferences> = dataStore.data.map { prefs ->
        decode(prefs)
    }

    override suspend fun getSnapshot(): SuggestionsPreferences = preferencesFlow.first()

    override suspend fun markNotInterested(anilistId: Int) {
        if (anilistId <= 0) return
        dataStore.edit { prefs ->
            val current = prefs[Keys.NOT_INTERESTED_IDS].orEmpty()
            prefs[Keys.NOT_INTERESTED_IDS] = current + anilistId.toString()
        }
    }

    override suspend fun saveCachedPicks(picks: List<CachedForYouPick>, refreshedAtMillis: Long) {
        val encoded = runCatching { json.encodeToString(picks) }.getOrDefault("[]")
        dataStore.edit { prefs ->
            prefs[Keys.CACHED_PICKS_JSON] = encoded
            prefs[Keys.LAST_REFRESHED_AT] = refreshedAtMillis
            prefs[Keys.MUTATION_COUNT] = 0
        }
    }

    override suspend fun incrementMutationCount(): Int {
        var nextCount = 0
        dataStore.edit { prefs ->
            nextCount = (prefs[Keys.MUTATION_COUNT] ?: 0) + 1
            prefs[Keys.MUTATION_COUNT] = nextCount
        }
        return nextCount
    }

    private fun decode(prefs: Preferences): SuggestionsPreferences {
        val notInterested = prefs[Keys.NOT_INTERESTED_IDS]
            .orEmpty()
            .mapNotNull { it.toIntOrNull() }
            .toSet()
        val cachedJson = prefs[Keys.CACHED_PICKS_JSON]
        val picks = if (cachedJson.isNullOrBlank()) {
            emptyList()
        } else {
            runCatching { json.decodeFromString<List<CachedForYouPick>>(cachedJson) }
                .getOrDefault(emptyList())
        }
        return SuggestionsPreferences(
            notInterestedIds = notInterested,
            cachedPicks = picks,
            lastRefreshedAtMillis = prefs[Keys.LAST_REFRESHED_AT] ?: 0L,
            mutationCountSinceRefresh = prefs[Keys.MUTATION_COUNT] ?: 0
        )
    }
}

class InMemorySuggestionsPreferencesStore(
    initial: SuggestionsPreferences = SuggestionsPreferences()
) : SuggestionsPreferencesStore {
    private val state = MutableStateFlow(initial)
    override val preferencesFlow: Flow<SuggestionsPreferences> = state.asStateFlow()
    override suspend fun getSnapshot(): SuggestionsPreferences = state.value

    override suspend fun markNotInterested(anilistId: Int) {
        if (anilistId <= 0) return
        state.value = state.value.copy(
            notInterestedIds = state.value.notInterestedIds + anilistId
        )
    }

    override suspend fun saveCachedPicks(picks: List<CachedForYouPick>, refreshedAtMillis: Long) {
        state.value = state.value.copy(
            cachedPicks = picks,
            lastRefreshedAtMillis = refreshedAtMillis,
            mutationCountSinceRefresh = 0
        )
    }

    override suspend fun incrementMutationCount(): Int {
        val next = state.value.mutationCountSinceRefresh + 1
        state.value = state.value.copy(mutationCountSinceRefresh = next)
        return next
    }
}
