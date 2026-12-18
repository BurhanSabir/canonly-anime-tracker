package com.canonly.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import com.canonly.app.model.AppPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

interface AppPreferencesStore {
    val preferencesFlow: Flow<AppPreferences>
    suspend fun save(preferences: AppPreferences)
}

private val Context.canonlyPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "canonly_preferences"
)

class DataStorePreferencesStore(
    private val context: Context
) : AppPreferencesStore {

    private object Keys {
        val IS_NIGHT_MODE = booleanPreferencesKey("is_night_mode")
        val SKIP_FILLER_ENABLED = booleanPreferencesKey("skip_filler_enabled")
        val HIDE_EPISODE_TITLES = booleanPreferencesKey("hide_episode_titles")
    }

    override val preferencesFlow: Flow<AppPreferences> =
        context.canonlyPreferencesDataStore.data.map { prefs ->
            AppPreferences(
                isNightMode = prefs[Keys.IS_NIGHT_MODE] ?: false,
                skipFillerEnabled = prefs[Keys.SKIP_FILLER_ENABLED] ?: true,
                hideEpisodeTitles = prefs[Keys.HIDE_EPISODE_TITLES] ?: true
            )
        }

    override suspend fun save(preferences: AppPreferences) {
        context.canonlyPreferencesDataStore.edit { prefs ->
            prefs[Keys.IS_NIGHT_MODE] = preferences.isNightMode
            prefs[Keys.SKIP_FILLER_ENABLED] = preferences.skipFillerEnabled
            prefs[Keys.HIDE_EPISODE_TITLES] = preferences.hideEpisodeTitles
        }
    }
}
