package com.canonly.app.ui.components

import com.canonly.app.data.anilist.AniListTextUtils
import com.canonly.app.model.Anime
import com.canonly.app.model.EpisodeType

/**
 * How far the user is into the whole show, from 0 to 1. Skipped filler counts as done, because
 * nothing is left to do there.
 */
fun Anime.watchPosition(skipFiller: Boolean): Float {
    val total = knownTotalEpisodes ?: maxAiredEpisode ?: return 0f
    if (total <= 0) return 0f
    val done = nextEpisodeNumber(skipFiller)?.let { it - 1 } ?: maxAiredEpisode ?: total
    return (done.toFloat() / total).coerceIn(0f, 1f)
}

/** One plain sentence about what comes after the next episode. */
fun Anime.upNextNote(skipFiller: Boolean): String {
    val next = nextEpisodeNumber(skipFiller)
    val airing = nextAiringEpisode
    if (next == null) {
        return when {
            airing != null && airing.secondsFromNow() == null ->
                "You are up to date. Episode ${airing.episode} has not aired yet."
            airing != null -> {
                val time = AniListTextUtils.formatTimeUntilAiring(airing.secondsFromNow()).lowercase().removePrefix("airing ")
                "You are up to date. Episode ${airing.episode} airs in Japan $time."
            }
            hasUnairedEpisodes || knownTotalEpisodes == null -> "You are up to date."
            else -> "You have watched it all."
        }
    }

    if (skipFiller && hasFillerGuide) {
        val later = episodes.filter { it.number > next }
        val skipped = later.takeWhile { it.type != EpisodeType.CANON }
        val landing = later.getOrNull(skipped.size)?.takeIf { ep -> maxAiredEpisode.let { it == null || ep.number <= it } }
        if (skipped.isNotEmpty()) {
            val kind = if (skipped.all { it.type == EpisodeType.RECAP }) "recap" else "filler"
            val count = if (skipped.size == 1) "1 $kind episode" else "${skipped.size} $kind episodes"
            return when {
                landing != null -> "Then skip $count to reach ${landing.number}."
                isGuideLoadingMore || hasUnairedEpisodes -> "Then you can skip $count."
                else -> "This is the last story episode. The $count after it can be skipped."
            }
        }
    }

    val total = knownTotalEpisodes
    if (total == null) {
        // Still running, with no planned end
        val aired = maxAiredEpisode ?: episodes.lastOrNull()?.number ?: return "$watchedCount watched so far."
        val open = if (skipFiller && hasFillerGuide) {
            episodes.count { it.type == EpisodeType.CANON && !it.isWatched && it.number <= aired }
        } else {
            aired - next + 1
        }
        val what = if (skipFiller && hasFillerGuide) "story episode" else "episode"
        return if (open <= 1) "One more and you are up to date." else "$open ${what}s to catch up."
    }
    val left = if (skipFiller && hasFillerGuide && !isGuideLoadingMore) {
        episodes.count { it.type == EpisodeType.CANON && !it.isWatched }
    } else {
        total - next + 1
    }
    val what = if (skipFiller && hasFillerGuide && skippableCount > 0) "story episode" else "episode"
    return if (left <= 1) "This is the last $what." else "$left ${what}s left."
}
