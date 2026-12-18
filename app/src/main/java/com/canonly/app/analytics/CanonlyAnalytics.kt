package com.canonly.app.analytics

import android.content.Context
import android.os.Bundle
import com.google.firebase.analytics.FirebaseAnalytics

object CanonlyAnalyticsEvent {
    const val SIGN_IN = "sign_in"
    const val ADD_TO_LIST = "add_to_list"
    const val MARK_WATCHED = "mark_watched"
    const val SKIP_FILLER_TOGGLED = "skip_filler_toggled"
    const val BOT_MESSAGE = "bot_message"
    const val IMPORT_DONE = "import_done"
    const val WIDGET_ADDED = "widget_added"

    val ALLOWED_EVENTS: Set<String> = setOf(
        SIGN_IN,
        ADD_TO_LIST,
        MARK_WATCHED,
        SKIP_FILLER_TOGGLED,
        BOT_MESSAGE,
        IMPORT_DONE,
        WIDGET_ADDED
    )
}

interface AnalyticsEventSink {
    fun logEvent(name: String, params: Map<String, Any>)
}

object CanonlyAnalytics {
    @Volatile
    private var sink: AnalyticsEventSink? = null

    fun init(context: Context) {
        if (sink != null) return
        val firebaseAnalytics = runCatching {
            FirebaseAnalytics.getInstance(context.applicationContext)
        }.getOrNull() ?: return
        sink = FirebaseAnalyticsSink(firebaseAnalytics)
    }

    internal fun setSinkForTesting(testSink: AnalyticsEventSink?) {
        sink = testSink
    }

    fun logSignIn() = dispatch(CanonlyAnalyticsEvent.SIGN_IN)

    fun logAddToList(status: String? = null) = dispatch(
        CanonlyAnalyticsEvent.ADD_TO_LIST,
        if (status != null) mapOf("status" to status) else emptyMap()
    )

    fun logMarkWatched() = dispatch(CanonlyAnalyticsEvent.MARK_WATCHED)

    fun logSkipFillerToggled(enabled: Boolean) = dispatch(
        CanonlyAnalyticsEvent.SKIP_FILLER_TOGGLED,
        mapOf("enabled" to enabled)
    )

    fun logBotMessage() = dispatch(CanonlyAnalyticsEvent.BOT_MESSAGE)

    fun logImportDone(source: String, importedCount: Int) = dispatch(
        CanonlyAnalyticsEvent.IMPORT_DONE,
        mapOf(
            "source" to source,
            "imported_count" to importedCount
        )
    )

    fun logWidgetAdded() = dispatch(CanonlyAnalyticsEvent.WIDGET_ADDED)

    internal fun dispatch(eventName: String, params: Map<String, Any> = emptyMap()) {
        if (eventName !in CanonlyAnalyticsEvent.ALLOWED_EVENTS) return
        sink?.logEvent(eventName, params)
    }

    private class FirebaseAnalyticsSink(
        private val analytics: FirebaseAnalytics
    ) : AnalyticsEventSink {
        override fun logEvent(name: String, params: Map<String, Any>) {
            val bundle = Bundle().apply {
                params.forEach { (key, value) ->
                    when (value) {
                        is String -> putString(key, value)
                        is Int -> putLong(key, value.toLong())
                        is Long -> putLong(key, value)
                        is Double -> putDouble(key, value)
                        is Boolean -> putString(key, value.toString())
                    }
                }
            }
            analytics.logEvent(name, bundle)
        }
    }
}
