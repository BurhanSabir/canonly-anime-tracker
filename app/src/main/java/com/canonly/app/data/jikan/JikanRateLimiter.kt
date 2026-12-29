package com.canonly.app.data.jikan

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Shared queue that keeps the app inside the episode service's limits: a number of requests per
 * second and per minute. Only the start of a request waits here. Requests then run side by side,
 * so one slow answer does not hold up the show page.
 */
class JikanRateLimiter(
    private val maxPerSecond: Int = 3,
    private val maxPerMinute: Int = 60,
    private val secondWindowMs: Long = 1_000L,
    private val minuteWindowMs: Long = 60_000L,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val sleeper: suspend (Long) -> Unit = { ms -> delay(ms) }
) {
    private val mutex = Mutex()
    private val timestamps = ArrayDeque<Long>()

    suspend fun <T> enqueue(block: suspend () -> T): T {
        mutex.withLock { awaitSlotLocked() }
        return block()
    }

    suspend fun pauseForBackoff(delayMillis: Long) {
        if (delayMillis > 0L) {
            sleeper(delayMillis)
        }
    }

    private suspend fun awaitSlotLocked() {
        while (true) {
            val now = clock()
            pruneExpired(now)

            val minuteWait = if (timestamps.size >= maxPerMinute) {
                val oldest = timestamps.first()
                (oldest + minuteWindowMs - now).coerceAtLeast(1L)
            } else {
                0L
            }

            val recentSecond = timestamps.filter { it > now - secondWindowMs }
            val secondWait = if (recentSecond.size >= maxPerSecond) {
                val thirdMostRecent = recentSecond[recentSecond.size - maxPerSecond]
                (thirdMostRecent + secondWindowMs - now).coerceAtLeast(1L)
            } else {
                0L
            }

            val waitMs = maxOf(minuteWait, secondWait)
            if (waitMs <= 0L) {
                timestamps.addLast(now)
                return
            }
            sleeper(waitMs)
        }
    }

    private fun pruneExpired(now: Long) {
        val cutoff = now - minuteWindowMs
        while (timestamps.isNotEmpty() && timestamps.first() <= cutoff) {
            timestamps.removeFirst()
        }
    }
}
