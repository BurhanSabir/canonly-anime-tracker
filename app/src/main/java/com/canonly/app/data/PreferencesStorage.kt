package com.canonly.app.data

import android.content.Context
import android.content.res.Configuration
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStore
import com.canonly.app.model.AppPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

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
        val HIDE_EPISODE_TITLES = booleanPreferencesKey("hide_names_of_episodes")
        // "hide_episode_titles" is the old key. It was on by default and is no longer read.
    }

    override val preferencesFlow: Flow<AppPreferences> =
        context.canonlyPreferencesDataStore.data
            .catch { error ->
                // A damaged settings file must not stop the app from opening.
                if (error is IOException) emit(emptyPreferences()) else throw error
            }
            .map { prefs ->
            AppPreferences(
                // Until the user picks a theme, follow the phone.
                isNightMode = prefs[Keys.IS_NIGHT_MODE] ?: isPhoneInNightMode(),
                skipFillerEnabled = prefs[Keys.SKIP_FILLER_ENABLED] ?: true,
                hideEpisodeTitles = prefs[Keys.HIDE_EPISODE_TITLES] ?: false
            )
        }

    private fun isPhoneInNightMode(): Boolean =
        context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
            Configuration.UI_MODE_NIGHT_YES

    override suspend fun save(preferences: AppPreferences) {
        context.canonlyPreferencesDataStore.edit { prefs ->
            prefs[Keys.IS_NIGHT_MODE] = preferences.isNightMode
            prefs[Keys.SKIP_FILLER_ENABLED] = preferences.skipFillerEnabled
            prefs[Keys.HIDE_EPISODE_TITLES] = preferences.hideEpisodeTitles
        }
    }
}
