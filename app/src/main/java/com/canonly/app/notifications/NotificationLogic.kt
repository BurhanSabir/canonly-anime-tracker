package com.canonly.app.notifications

import com.canonly.app.data.ContentFilter
import com.canonly.app.data.anilist.AniListMediaDto
import java.util.Locale

data class EpisodeNotificationCopy(
    val contentTitle: String,
    val contentText: String
)

sealed interface EpisodeAirDecision {
    data class Notify(val resolvedTitle: String) : EpisodeAirDecision
    data class Reschedule(val newAiringAtSeconds: Long) : EpisodeAirDecision
    data object Skip : EpisodeAirDecision
}

data class NewSeasonAnnouncement(
    val sequelAnilistId: Int,
    val title: String
)

object NotificationLogic {

    const val TEN_MINUTES_MS: Long = 10L * 60L * 1_000L
    const val STALE_EPISODE_CUTOFF_MS: Long = 24L * 60L * 60L * 1_000L

    /** Alerts for one episode are spread over this time, so not every phone asks AniList in the same second. */
    const val ALERT_SPREAD_MS: Long = 5L * 60L * 1_000L
    private const val SEQUEL_CHECKS_PER_DAY = 150

    private val SEQUEL_ACTIVE_STATUSES = setOf("NOT_YET_RELEASED", "RELEASING")

    fun uniqueEpisodeWorkName(anilistId: Int, episode: Int): String =
        "ep_${anilistId}_${episode}"

    fun computeInitialDelayMillis(
        airingAtSeconds: Long,
        nowMillis: Long
    ): Long {
        val targetMillis = (airingAtSeconds * 1_000L) + TEN_MINUTES_MS
        return (targetMillis - nowMillis).coerceAtLeast(0L)
    }

    fun isStalePastEpisode(
        airingAtSeconds: Long,
        nowMillis: Long
    ): Boolean {
        val targetMillis = (airingAtSeconds * 1_000L) + TEN_MINUTES_MS
        return (nowMillis - targetMillis) > STALE_EPISODE_CUTOFF_MS
    }

    fun buildEpisodeNotificationCopy(
        title: String,
        episodeNumber: Int,
        isFillerOrRecap: Boolean,
        skipFillerEnabled: Boolean
    ): EpisodeNotificationCopy {
        val safeTitle = title.ifBlank { "Anime" }
        return if (skipFillerEnabled && isFillerOrRecap) {
            EpisodeNotificationCopy(
                contentTitle = safeTitle,
                contentText = "Episode $episodeNumber is filler, safe to skip"
            )
        } else {
            EpisodeNotificationCopy(
                contentTitle = "$safeTitle · Episode $episodeNumber is out",
                contentText = "Tap to view details or mark Episode $episodeNumber watched"
            )
        }
    }

    fun evaluateEpisodeAirCheck(
        media: AniListMediaDto?,
        fallbackTitle: String,
        targetEpisode: Int,
        nowMillis: Long,
        contentFilter: ContentFilter = ContentFilter()
    ): EpisodeAirDecision {
        if (media == null) return EpisodeAirDecision.Skip
        val isAnime = media.type == null || media.type.equals("ANIME", ignoreCase = true)
        if (!isAnime || !contentFilter.isAllowed(media)) {
            return EpisodeAirDecision.Skip
        }

        val resolvedTitle = media.title?.english?.takeIf { it.isNotBlank() }
            ?: media.title?.romaji?.takeIf { it.isNotBlank() }
            ?: fallbackTitle

        val next = media.nextAiringEpisode
        if (next != null) {
            val nextAiringMillis = next.airingAt?.times(1_000L)
            if (next.episode == targetEpisode && nextAiringMillis != null && nextAiringMillis > nowMillis) {
                // AniList pushed the airingAt timestamp for this episode into the future.
                return EpisodeAirDecision.Reschedule(newAiringAtSeconds = next.airingAt)
            }
            if (next.episode < targetEpisode) {
                // An earlier episode still hasn't aired yet; wait silently for the next refresh.
                return EpisodeAirDecision.Skip
            }
        }

        return EpisodeAirDecision.Notify(resolvedTitle = resolvedTitle)
    }

    /**
     * The shows to check for a new season today. A long list takes turns over a few days: new seasons are
     * announced months ahead, and asking for hundreds of shows on every phone each day is too much.
     */
    fun sequelChecksForDay(anilistIds: Collection<Int>, epochDay: Long): List<Int> {
        val parts = anilistIds.distinct().sorted().chunked(SEQUEL_CHECKS_PER_DAY)
        return if (parts.isEmpty()) emptyList() else parts[(epochDay % parts.size).toInt()]
    }

    fun findUnnotifiedSequels(
        parentMedia: List<AniListMediaDto>,
        existingWatchlistIds: Set<Int>,
        alreadyNotifiedSequelIds: Set<Int>,
        contentFilter: ContentFilter = ContentFilter()
    ): List<NewSeasonAnnouncement> {
        val seenSequelIds = HashSet<Int>()
        val results = mutableListOf<NewSeasonAnnouncement>()

        parentMedia.forEach { parent ->
            val parentTitle = parent.title?.english?.takeIf { it.isNotBlank() }
                ?: parent.title?.romaji?.takeIf { it.isNotBlank() }
                ?: "Anime #${parent.id}"

            parent.relations?.edges.orEmpty().forEach { edge ->
                if (!edge.relationType.equals("SEQUEL", ignoreCase = true)) return@forEach
                val node = edge.node ?: return@forEach
                val isAnime = node.type == null || node.type.equals("ANIME", ignoreCase = true)
                if (!isAnime) return@forEach
                if (!contentFilter.isAllowed(node)) return@forEach

                val status = node.status?.uppercase(Locale.US)
                if (status !in SEQUEL_ACTIVE_STATUSES) return@forEach
                if (node.id in existingWatchlistIds) return@forEach
                if (node.id in alreadyNotifiedSequelIds) return@forEach
                if (!seenSequelIds.add(node.id)) return@forEach

                val sequelTitle = node.title?.english?.takeIf { it.isNotBlank() }
                    ?: node.title?.romaji?.takeIf { it.isNotBlank() }
                    ?: parentTitle

                results += NewSeasonAnnouncement(
                    sequelAnilistId = node.id,
                    title = sequelTitle
                )
            }
        }

        return results
    }
}
