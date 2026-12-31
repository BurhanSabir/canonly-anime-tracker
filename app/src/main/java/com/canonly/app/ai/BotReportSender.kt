package com.canonly.app.ai

import android.content.Context
import com.canonly.app.BuildConfig
import com.canonly.app.R
import com.canonly.app.data.sync.OperationType
import com.canonly.app.data.sync.handleFirestoreError
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

/** Why a user reports an answer. [key] is what the database keeps, so do not change it. */
enum class BotReportReason(val key: String, val label: String) {
    OFFENSIVE("offensive", "Offensive or hateful"),
    SEXUAL("sexual", "Sexual content"),
    HARMFUL("harmful", "Dangerous or harmful"),
    WRONG("wrong", "Wrong information"),
    OTHER("other", "Something else")
}

/** Has no name, email or account ID on purpose: a report is about the answer, not about the user. */
data class BotAnswerReport(val question: String, val answer: String, val reason: BotReportReason)

enum class BotReportResult { SENT, WAITS_FOR_INTERNET, FAILED }

/** Google Play asks that users can report an AI answer inside the app. */
fun interface BotReportSender {
    suspend fun send(report: BotAnswerReport): BotReportResult
}

class FirestoreBotReportSender(private val db: FirebaseFirestore) : BotReportSender {

    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(context.applicationContext.getString(R.string.firestore_database_id))
    )

    override suspend fun send(report: BotAnswerReport): BotReportResult = try {
        val payload = mapOf(
            "question" to report.question.take(MAX_QUESTION),
            "answer" to report.answer.take(MAX_ANSWER),
            "reason" to report.reason.key,
            "appVersion" to BuildConfig.VERSION_NAME,
            "createdAt" to FieldValue.serverTimestamp()
        )
        // Without internet the report waits on the phone and Firestore sends it later by itself
        val isDone = withTimeoutOrNull(SEND_TIMEOUT_MS) {
            db.collection(COLLECTION).add(payload).await()
            true
        }
        if (isDone == true) BotReportResult.SENT else BotReportResult.WAITS_FOR_INTERNET
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.CREATE, COLLECTION)
        BotReportResult.FAILED
    }

    private companion object {
        const val COLLECTION = "botReports"
        const val MAX_QUESTION = 1_000
        const val MAX_ANSWER = 8_000
        const val SEND_TIMEOUT_MS = 8_000L
    }
}
