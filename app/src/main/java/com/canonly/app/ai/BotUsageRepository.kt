package com.canonly.app.ai

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.canonly.app.R
import com.canonly.app.data.sync.OperationType
import com.canonly.app.data.sync.handleFirestoreError
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private val Context.botUsageDataStore: DataStore<Preferences> by preferencesDataStore(name = "canonly_bot_usage")

data class DailyBotUsage(
    val date: String,
    val count: Int
)

interface BotUsageStore {
    fun observeUsage(uid: String): Flow<DailyBotUsage>
    suspend fun getUsage(uid: String): DailyBotUsage
    suspend fun saveUsage(uid: String, usage: DailyBotUsage)
}

class DataStoreBotUsageStore(context: Context) : BotUsageStore {
    private val dataStore = context.applicationContext.botUsageDataStore

    override fun observeUsage(uid: String): Flow<DailyBotUsage> {
        val dateKey = stringPreferencesKey("date_$uid")
        val countKey = intPreferencesKey("count_$uid")
        return dataStore.data.map { prefs ->
            DailyBotUsage(
                date = prefs[dateKey].orEmpty(),
                count = (prefs[countKey] ?: 0).coerceAtLeast(0)
            )
        }
    }

    override suspend fun getUsage(uid: String): DailyBotUsage = observeUsage(uid).first()

    override suspend fun saveUsage(uid: String, usage: DailyBotUsage) {
        val dateKey = stringPreferencesKey("date_$uid")
        val countKey = intPreferencesKey("count_$uid")
        dataStore.edit { prefs ->
            prefs[dateKey] = usage.date
            prefs[countKey] = usage.count.coerceAtLeast(0)
        }
    }
}

class InMemoryBotUsageStore : BotUsageStore {
    private val state = MutableStateFlow<Map<String, DailyBotUsage>>(emptyMap())

    override fun observeUsage(uid: String): Flow<DailyBotUsage> =
        state.map { it[uid] ?: DailyBotUsage(date = "", count = 0) }

    override suspend fun getUsage(uid: String): DailyBotUsage =
        state.value[uid] ?: DailyBotUsage(date = "", count = 0)

    override suspend fun saveUsage(uid: String, usage: DailyBotUsage) {
        state.value = state.value + (uid to usage)
    }
}

interface BotCloudUsageDataSource {
    fun observeUsage(uid: String): Flow<DailyBotUsage?>
    suspend fun getUsage(uid: String): DailyBotUsage?
    suspend fun saveUsage(uid: String, usage: DailyBotUsage): Result<Unit>
}

class FirestoreBotCloudUsageDataSource(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth
) : BotCloudUsageDataSource {

    constructor(context: Context) : this(
        db = FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        ),
        auth = FirebaseAuth.getInstance()
    )

    override fun observeUsage(uid: String): Flow<DailyBotUsage?> {
        val path = "users/$uid/meta/botUsage"
        return db.collection("users")
            .document(uid)
            .collection("meta")
            .document("botUsage")
            .snapshots()
            .map { snapshot ->
                if (!snapshot.exists()) {
                    null
                } else {
                    val date = snapshot.getString("date").orEmpty()
                    val count = (snapshot.data?.get("count") as? Number)?.toInt() ?: 0
                    DailyBotUsage(date = date, count = count.coerceAtLeast(0))
                }
            }
            .catch { error ->
                val fsError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsError == null && error is CancellationException) throw error
                val toLog = fsError ?: (error as? Exception)
                if (toLog != null && auth.currentUser?.uid == uid) {
                    handleFirestoreError(toLog, OperationType.GET, path)
                }
                emit(null)
            }
    }

    override suspend fun getUsage(uid: String): DailyBotUsage? {
        val path = "users/$uid/meta/botUsage"
        return try {
            val currentUid = auth.currentUser?.uid ?: return null
            if (currentUid != uid) return null
            val snapshot = db.collection("users")
                .document(uid)
                .collection("meta")
                .document("botUsage")
                .get()
                .await()
            if (!snapshot.exists()) {
                null
            } else {
                val date = snapshot.getString("date").orEmpty()
                val count = (snapshot.data?.get("count") as? Number)?.toInt() ?: 0
                DailyBotUsage(date = date, count = count.coerceAtLeast(0))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            null
        }
    }

    override suspend fun saveUsage(uid: String, usage: DailyBotUsage): Result<Unit> {
        val path = "users/$uid/meta/botUsage"
        return try {
            val currentUid = auth.currentUser?.uid
                ?: error("User must be signed in before recording AnimeBot usage.")
            check(currentUid == uid) { "Signed-in user changed; aborting botUsage write." }

            val payload = mapOf(
                "date" to usage.date,
                "count" to usage.count.coerceIn(0, 1000),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("users")
                .document(uid)
                .collection("meta")
                .document("botUsage")
                .set(payload)
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }
}

class NoOpBotCloudUsageDataSource : BotCloudUsageDataSource {
    override fun observeUsage(uid: String): Flow<DailyBotUsage?> = flowOf(null)
    override suspend fun getUsage(uid: String): DailyBotUsage? = null
    override suspend fun saveUsage(uid: String, usage: DailyBotUsage): Result<Unit> = Result.success(Unit)
}

/**
 * Coordinates per-user daily AnimeBot quota with local-midnight reset across Firestore
 * (users/{uid}/meta/botUsage) and device-local DataStore.
 */
class BotUsageRepository(
    private val localStore: BotUsageStore,
    private val cloudDataSource: BotCloudUsageDataSource,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val timeZoneProvider: () -> TimeZone = { TimeZone.getDefault() }
) {
    private val dayTick = MutableStateFlow(0L)

    fun currentLocalDateString(): String {
        val formatter = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = timeZoneProvider()
        }
        return formatter.format(Date(clock()))
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeUsedToday(uidFlow: Flow<String?>): Flow<Int> {
        return uidFlow.flatMapLatest { uid ->
            if (uid.isNullOrBlank()) {
                flowOf(0)
            } else {
                combine(
                    localStore.observeUsage(uid),
                    cloudDataSource.observeUsage(uid),
                    dayTick
                ) { local, cloud, _ ->
                    resolveTodayCount(local, cloud)
                }
            }
        }
    }

    suspend fun getUsedToday(uid: String): Int {
        if (uid.isBlank()) return 0
        dayTick.value = clock()
        val local = localStore.getUsage(uid)
        val cloud = cloudDataSource.getUsage(uid)
        val merged = resolveTodayCount(local, cloud)
        val today = currentLocalDateString()
        if (cloud != null && cloud.date == today && (local.date != today || cloud.count > local.count)) {
            localStore.saveUsage(uid, DailyBotUsage(date = today, count = merged))
        }
        return merged
    }

    suspend fun recordSuccessfulReply(uid: String): Int {
        if (uid.isBlank()) return 0
        val today = currentLocalDateString()
        val local = localStore.getUsage(uid)
        val cloud = cloudDataSource.getUsage(uid)
        val current = resolveTodayCount(local, cloud)
        val updated = DailyBotUsage(date = today, count = (current + 1).coerceAtMost(1000))
        localStore.saveUsage(uid, updated)
        cloudDataSource.saveUsage(uid, updated)
        dayTick.value = clock()
        return updated.count
    }

    fun refreshDayBoundary() {
        dayTick.value = clock()
    }

    private fun resolveTodayCount(local: DailyBotUsage?, cloud: DailyBotUsage?): Int {
        val today = currentLocalDateString()
        val localCount = if (local != null && local.date == today) local.count else 0
        val cloudCount = if (cloud != null && cloud.date == today) cloud.count else 0
        return maxOf(localCount, cloudCount).coerceAtLeast(0)
    }
}
