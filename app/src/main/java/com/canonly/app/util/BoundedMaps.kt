package com.canonly.app.util

import java.util.Collections

/**
 * Adds [newest] and forgets the oldest entries above [limit]. Use it for everything that is kept in memory
 * while the app is open, or a long evening of browsing fills the phone's memory.
 */
internal fun <K, V> Map<K, V>.withNewest(newest: Map<K, V>, limit: Int): Map<K, V> {
    val all = LinkedHashMap(this)
    newest.forEach { (key, value) ->
        all.remove(key) // Put it at the end again: the first entry is always the oldest one
        all[key] = value
    }
    val tooMany = all.size - limit
    if (tooMany > 0) all.keys.take(tooMany).forEach(all::remove)
    return all
}

/** A map that can be used from any thread and keeps only the [limit] entries that were used last. */
internal fun <K, V> lastUsedMap(limit: Int): MutableMap<K, V> = Collections.synchronizedMap(
    object : LinkedHashMap<K, V>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?) = size > limit
    }
)
