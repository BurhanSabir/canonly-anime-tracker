package com.canonly.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.canonly.app.data.anilist.AniListDataSource
import com.canonly.app.data.anilist.AniListMediaDto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** When a show's next episode airs. [episode] is 0 for a show that has no next episode. */
data class NextAiring(val episode: Int, val airingAtSeconds: Long, val checkedAtSeconds: Long)

interface NextAiringStore {
    suspend fun read(): Map<Int, NextAiring>
    suspend fun save(records: Map<Int, NextAiring>)
}

private val Context.nextAiringDataStore: DataStore<Preferences> by preferencesDataStore(name = "canonly_next_airing")

class DataStoreNextAiringStore(private val context: Context) : NextAiringStore {
    private val key = stringSetPreferencesKey("next_airing")

    override suspend fun read(): Map<Int, NextAiring> =
        context.nextAiringDataStore.data.first()[key].orEmpty().mapNotNull(::parse).toMap()

    override suspend fun save(records: Map<Int, NextAiring>) {
        context.nextAiringDataStore.edit { prefs ->
            prefs[key] = records.entries.mapTo(HashSet()) { (id, next) ->
                "$id:${next.episode}:${next.airingAtSeconds}:${next.checkedAtSeconds}"
            }
        }
    }

    private fun parse(line: String): Pair<Int, NextAiring>? {
        val parts = line.split(':').mapNotNull { it.toLongOrNull() }
        if (parts.size != 4) return null
        return parts[0].toInt() to NextAiring(parts[1].toInt(), parts[2], parts[3])
    }
}

/**
 * Knows the last episode that has aired, also when the app is closed. The home screen widget needs it: without
 * it, the widget could mark episodes that are not out yet. Air times are kept on the phone, so it also works offline.
 */
class AiredEpisodes(
    private val store: NextAiringStore,
    private val dataSource: AniListDataSource,
    private val nowSeconds: () -> Long = { System.currentTimeMillis() / 1_000L }
) {
    /** Shows that are not in the answer have no known limit: they are finished, or were never checked. */
    suspend fun lastAired(anilistIds: Collection<Int>): Map<Int, Int> {
        val now = nowSeconds()
        val known = store.read()
        val toCheck = anilistIds.filter { it > 0 && needsCheck(known[it], now) }
        val checked = if (toCheck.isEmpty()) emptyMap() else check(toCheck, now)
        val all = known + checked
        if (checked.isNotEmpty()) {
            store.save(all.entries.sortedByDescending { it.value.checkedAtSeconds }.take(MAX_SHOWS).associate { it.toPair() })
        }
        return anilistIds.mapNotNull { id -> all[id]?.lastAired(now)?.let { id to it } }.toMap()
    }

    private suspend fun check(ids: List<Int>, now: Long): Map<Int, NextAiring> = try {
        withTimeoutOrNull(CHECK_TIMEOUT_MS) { dataSource.fetchNextAiringBatch(ids) }
            ?.associateBy { it.id }
            ?.let { answer -> ids.associateWith { id -> nextAiring(answer[id], now) } }
            .orEmpty()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        emptyMap() // Offline: what was known before still counts
    }

    private fun nextAiring(media: AniListMediaDto?, now: Long): NextAiring {
        val next = media?.nextAiringEpisode
        return when {
            next != null -> NextAiring(next.episode, next.airingAt ?: FAR_AWAY, now)
            media?.status == "NOT_YET_RELEASED" -> NextAiring(1, FAR_AWAY, now)
            else -> NextAiring(0, 0L, now)
        }
    }

    private fun needsCheck(next: NextAiring?, now: Long): Boolean {
        if (next == null) return true
        val age = now - next.checkedAtSeconds
        val hasAired = next.episode > 0 && next.airingAtSeconds <= now
        return age > ONE_DAY_SECONDS || (hasAired && age > RECHECK_SECONDS)
    }

    private fun NextAiring.lastAired(now: Long): Int? = when {
        episode <= 0 -> null
        airingAtSeconds <= now -> episode
        else -> episode - 1
    }

    private companion object {
        const val CHECK_TIMEOUT_MS = 5_000L
        const val ONE_DAY_SECONDS = 24 * 60 * 60L
        const val RECHECK_SECONDS = 10 * 60L
        const val FAR_AWAY = 253_402_300_799L // The year 9999: no date is known yet
        const val MAX_SHOWS = 200
    }
}
