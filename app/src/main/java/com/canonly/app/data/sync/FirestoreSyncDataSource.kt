package com.canonly.app.data.sync

import android.content.Context
import com.canonly.app.R
import com.canonly.app.data.watchlist.CloudWatchlistRecord
import com.canonly.app.data.watchlist.PendingSyncPayload
import com.canonly.app.model.WatchStatus
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class FirestoreSyncDataSource(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    fun observeUserWatchlist(uid: String, lastPulledAt: Long = 0L): Flow<List<CloudWatchlistRecord>> {
        val path = "users/$uid/list"
        val collectionRef = db.collection("users")
            .document(uid)
            .collection("list")
        val query: Query = if (lastPulledAt <= 0L) {
            // Full download when lastPulledAt == 0 includes pre-update documents lacking serverUpdatedAt
            collectionRef
        } else {
            val cursorTimestamp = Timestamp(
                lastPulledAt / 1_000L,
                ((lastPulledAt % 1_000L) * 1_000_000L).toInt()
            )
            collectionRef
                .whereGreaterThan("serverUpdatedAt", cursorTimestamp)
                .orderBy("serverUpdatedAt", Query.Direction.ASCENDING)
        }
        return query
            .snapshots()
            .map { querySnapshot ->
                querySnapshot.documents.mapNotNull { doc -> doc.toCloudRecord() }
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val exceptionToLog = firestoreError ?: (error as? Exception)
                if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                    handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                }
                throw error
            }
    }

    /**
     * Uploads in parts and calls [onSaved] after each one. When the connection drops half-way, the next try
     * sends only what is left.
     */
    suspend fun pushPayloads(
        uid: String,
        payloads: List<PendingSyncPayload>,
        onSaved: suspend (List<PendingSyncPayload>) -> Unit
    ): Result<Unit> {
        if (payloads.isEmpty()) return Result.success(Unit)
        val basePath = "users/$uid/list"
        return try {
            val currentUid = auth.currentUser?.uid
                ?: error("User must be signed in before syncing watchlist.")
            check(currentUid == uid) { "Signed-in user changed; aborting sync write." }

            val colRef = db.collection("users").document(uid).collection("list")
            payloads.chunked(MAX_BATCH_SIZE).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { payload ->
                    val entry = payload.entry
                    val docRef = colRef.document(entry.anilistId.toString())
                    val map = buildFirestorePayload(payload)
                    batch.set(docRef, map)
                }
                batch.commit().await()
                onSaved(chunk)
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, basePath)
            Result.failure(e)
        }
    }

    suspend fun deleteAllUserData(uid: String): Result<Unit> {
        val basePath = "users/$uid/list"
        return try {
            val currentUid = auth.currentUser?.uid
                ?: error("User must be signed in to delete cloud data.")
            check(currentUid == uid) { "Signed-in user mismatch during deletion." }

            val colRef = db.collection("users").document(uid).collection("list")
            val docs = colRef.get().await().documents
            docs.chunked(MAX_BATCH_SIZE).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { doc -> batch.delete(doc.reference) }
                batch.commit().await()
            }
            db.collection("users").document(uid).collection("meta").document("botUsage").delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, basePath)
            Result.failure(e)
        }
    }

    private fun buildFirestorePayload(payload: PendingSyncPayload): Map<String, Any> {
        val entry = payload.entry
        val safeStatus = WatchStatus.fromStored(entry.status).let {
            if (it == WatchStatus.NONE) WatchStatus.PLAN_TO_WATCH else it
        }.name
        val safeEpisodes = if (entry.isDeleted) {
            emptyList()
        } else {
            payload.watchedEpisodes.distinct().sorted().take(5000)
        }

        @Suppress("UNCHECKED_CAST")
        return mapOf(
            "title" to entry.title.trim().take(300).ifEmpty { "Anime #${entry.anilistId}" },
            "coverImageUrl" to entry.coverImageUrl?.take(1000),
            "accentColor" to entry.accentColor,
            "totalEpisodes" to entry.totalEpisodes?.coerceIn(0, 10000),
            "status" to safeStatus,
            "currentEpisode" to entry.currentEpisode.coerceIn(0, 10000),
            "rating" to entry.rating?.takeIf { it in 1..10 },
            "startedAt" to entry.startedAt?.coerceAtLeast(0L),
            "completedAt" to entry.completedAt?.coerceAtLeast(0L),
            "updatedAt" to entry.updatedAt.coerceAtLeast(0L),
            "serverUpdatedAt" to FieldValue.serverTimestamp(),
            "isDeleted" to entry.isDeleted,
            "watchedEpisodes" to safeEpisodes
        ).filterValues { it != null } as Map<String, Any>
    }

    private fun DocumentSnapshot.toCloudRecord(): CloudWatchlistRecord? {
        val anilistId = id.toIntOrNull() ?: return null
        val raw = data ?: return null
        val title = (raw["title"] as? String)?.takeIf { it.isNotBlank() } ?: return null
        val accentColor = (raw["accentColor"] as? Number)?.toLong() ?: 0xFFE63946L
        val status = raw["status"] as? String ?: WatchStatus.PLAN_TO_WATCH.name
        val currentEpisode = (raw["currentEpisode"] as? Number)?.toInt() ?: 0
        val updatedAt = (raw["updatedAt"] as? Number)?.toLong() ?: 0L
        val isDeleted = raw["isDeleted"] as? Boolean ?: false
        val totalEpisodes = (raw["totalEpisodes"] as? Number)?.toInt()
        val rating = (raw["rating"] as? Number)?.toInt()
        val startedAt = (raw["startedAt"] as? Number)?.toLong()
        val completedAt = (raw["completedAt"] as? Number)?.toLong()
        val coverImageUrl = raw["coverImageUrl"] as? String
        val watchedEpisodes = (raw["watchedEpisodes"] as? List<*>)
            ?.mapNotNull { (it as? Number)?.toInt() }
            .orEmpty()
        val serverTimestamp = getTimestamp("serverUpdatedAt")
        val serverUpdatedAtMillis = serverTimestamp?.let { ts ->
            ts.seconds * 1_000L + ts.nanoseconds / 1_000_000L
        }

        return CloudWatchlistRecord(
            anilistId = anilistId,
            title = title,
            coverImageUrl = coverImageUrl,
            accentColor = accentColor,
            totalEpisodes = totalEpisodes,
            status = status,
            currentEpisode = currentEpisode,
            rating = rating,
            startedAt = startedAt,
            completedAt = completedAt,
            updatedAt = updatedAt,
            isDeleted = isDeleted,
            watchedEpisodes = watchedEpisodes,
            serverUpdatedAtMillis = serverUpdatedAtMillis,
            hasPendingWrites = metadata.hasPendingWrites()
        )
    }

    private companion object {
        const val MAX_BATCH_SIZE = 400
    }
}
