package com.canonly.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The last names the user searched for. Kept on this phone only and never synced. */
class RecentSearchesStore(context: Context? = null) {
    private val storage = context?.applicationContext
        ?.getSharedPreferences("canonly_recent_searches", Context.MODE_PRIVATE)

    private val _searches = MutableStateFlow(load())
    val searches: StateFlow<List<String>> = _searches.asStateFlow()

    fun add(query: String) {
        val clean = query.trim().replace('\n', ' ')
        if (clean.length < MIN_LENGTH) return
        save((listOf(clean) + _searches.value.filterNot { it.equals(clean, ignoreCase = true) }).take(MAX_ITEMS))
    }

    fun clear() = save(emptyList())

    private fun save(items: List<String>) {
        _searches.value = items
        storage?.edit()?.putString(KEY, items.joinToString("\n"))?.apply()
    }

    private fun load(): List<String> =
        storage?.getString(KEY, null)?.split('\n')?.filter { it.isNotBlank() }.orEmpty()

    private companion object {
        const val KEY = "items"
        const val MIN_LENGTH = 2
        const val MAX_ITEMS = 8
    }
}
