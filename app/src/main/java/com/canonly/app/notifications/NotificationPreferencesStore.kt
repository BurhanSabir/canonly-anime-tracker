package com.canonly.app.notifications

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

data class NotificationPreferences(
    val notificationsEnabled: Boolean = true,
    val mutedAnilistIds: Set<Int> = emptySet(),
    val notifiedSequelIds: Set<Int> = emptySet(),
    /** The app offers alerts once, when the user starts to follow a first show. */
    val hasOfferedAlerts: Boolean = false
)

interface NotificationPreferencesStore {
    val preferencesFlow: Flow<NotificationPreferences>
    suspend fun getSnapshot(): NotificationPreferences
    suspend fun setNotificationsEnabled(enabled: Boolean)
    suspend fun toggleMuted(anilistId: Int): Boolean
    suspend fun setMuted(anilistId: Int, muted: Boolean)
    suspend fun markSequelsNotified(sequelAnilistIds: Collection<Int>)
    suspend fun markAlertsOffered() = Unit
}

private val Context.notificationDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "canonly_notifications"
)

class DataStoreNotificationPreferencesStore(
    private val context: Context
) : NotificationPreferencesStore {

    private object Keys {
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val MUTED_ANILIST_IDS = stringSetPreferencesKey("muted_anilist_ids")
        val NOTIFIED_SEQUEL_IDS = stringSetPreferencesKey("notified_sequel_ids")
        val HAS_OFFERED_ALERTS = booleanPreferencesKey("has_offered_alerts")
    }

    override val preferencesFlow: Flow<NotificationPreferences> =
        context.notificationDataStore.data.map { prefs ->
            NotificationPreferences(
                notificationsEnabled = prefs[Keys.NOTIFICATIONS_ENABLED] ?: true,
                mutedAnilistIds = prefs[Keys.MUTED_ANILIST_IDS].orEmpty()
                    .mapNotNull { it.toIntOrNull() }
                    .toSet(),
                notifiedSequelIds = prefs[Keys.NOTIFIED_SEQUEL_IDS].orEmpty()
                    .mapNotNull { it.toIntOrNull() }
                    .toSet(),
                hasOfferedAlerts = prefs[Keys.HAS_OFFERED_ALERTS] ?: false
            )
        }

    override suspend fun getSnapshot(): NotificationPreferences = preferencesFlow.first()

    override suspend fun markAlertsOffered() {
        context.notificationDataStore.edit { prefs -> prefs[Keys.HAS_OFFERED_ALERTS] = true }
    }

    override suspend fun setNotificationsEnabled(enabled: Boolean) {
        context.notificationDataStore.edit { prefs ->
            prefs[Keys.NOTIFICATIONS_ENABLED] = enabled
        }
    }

    override suspend fun toggleMuted(anilistId: Int): Boolean {
        var isNowMuted = false
        context.notificationDataStore.edit { prefs ->
            val current = prefs[Keys.MUTED_ANILIST_IDS].orEmpty().toMutableSet()
            val key = anilistId.toString()
            if (current.contains(key)) {
                current.remove(key)
                isNowMuted = false
            } else {
                current.add(key)
                isNowMuted = true
            }
            prefs[Keys.MUTED_ANILIST_IDS] = current
        }
        return isNowMuted
    }

    override suspend fun setMuted(anilistId: Int, muted: Boolean) {
        context.notificationDataStore.edit { prefs ->
            val current = prefs[Keys.MUTED_ANILIST_IDS].orEmpty().toMutableSet()
            val key = anilistId.toString()
            if (muted) current.add(key) else current.remove(key)
            prefs[Keys.MUTED_ANILIST_IDS] = current
        }
    }

    override suspend fun markSequelsNotified(sequelAnilistIds: Collection<Int>) {
        if (sequelAnilistIds.isEmpty()) return
        context.notificationDataStore.edit { prefs ->
            val current = prefs[Keys.NOTIFIED_SEQUEL_IDS].orEmpty().toMutableSet()
            sequelAnilistIds.forEach { id -> current.add(id.toString()) }
            prefs[Keys.NOTIFIED_SEQUEL_IDS] = current
        }
    }
}
