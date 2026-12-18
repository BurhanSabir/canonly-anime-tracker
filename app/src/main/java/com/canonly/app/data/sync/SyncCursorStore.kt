package com.canonly.app.data.sync

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

interface SyncCursorStore {
    suspend fun getLastPulledAt(uid: String): Long
    suspend fun setLastPulledAt(uid: String, timestamp: Long)
    suspend fun clearLastPulledAt(uid: String)
}

private val Context.syncCursorDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "canonly_sync_cursors"
)

class DataStoreSyncCursorStore(
    appContext: Context
) : SyncCursorStore {
    private val context = appContext.applicationContext

    private fun keyFor(uid: String) = longPreferencesKey("server_last_pulled_at_$uid")
    private fun legacyKeyFor(uid: String) = longPreferencesKey("last_pulled_at_$uid")

    override suspend fun getLastPulledAt(uid: String): Long {
        if (uid.isBlank()) return 0L
        val key = keyFor(uid)
        return context.syncCursorDataStore.data
            .map { prefs -> prefs[key] ?: 0L }
            .first()
    }

    override suspend fun setLastPulledAt(uid: String, timestamp: Long) {
        if (uid.isBlank()) return
        val normalized = timestamp.coerceAtLeast(0L)
        val key = keyFor(uid)
        val legacyKey = legacyKeyFor(uid)
        context.syncCursorDataStore.edit { prefs ->
            prefs.remove(legacyKey)
            val current = prefs[key] ?: 0L
            if (normalized > current) {
                prefs[key] = normalized
            }
        }
    }

    override suspend fun clearLastPulledAt(uid: String) {
        if (uid.isBlank()) return
        val key = keyFor(uid)
        val legacyKey = legacyKeyFor(uid)
        context.syncCursorDataStore.edit { prefs ->
            prefs.remove(legacyKey)
            prefs.remove(key)
        }
    }
}
