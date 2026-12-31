package com.canonly.app.model

import androidx.compose.ui.graphics.Color

enum class EpisodeType {
    CANON,
    FILLER,
    RECAP
}

enum class WatchStatus(val label: String) {
    WATCHING("Watching"),
    COMPLETED("Completed"),
    PLAN_TO_WATCH("Plan to Watch"),
    ON_HOLD("On Hold"),
    DROPPED("Dropped"),
    NONE("Not in list");

    companion object {
        val activeStatuses: List<WatchStatus> = listOf(
            WATCHING,
            COMPLETED,
            PLAN_TO_WATCH,
            ON_HOLD,
            DROPPED
        )

        fun fromStored(raw: String?): WatchStatus {
            if (raw.isNullOrBlank()) return NONE
            return entries.firstOrNull {
                it.name.equals(raw, ignoreCase = true) || it.label.equals(raw, ignoreCase = true)
            } ?: NONE
        }
    }
}

enum class WatchOrderKind(val badgeLabel: String) {
    MAIN("Main"),
    SIDE_STORY("Side"),
    RECAP_SKIP("Skip")
}

data class Episode(
    val number: Int,
    val title: String,
    val durationMinutes: Int = 23,
    val type: EpisodeType,
    val isWatched: Boolean = false
)

enum class WatchOrderMode(val label: String) {
    RELEASE("Release order"),
    STORY("Story order")
}

data class WatchOrderEntry(
    val id: String,
    val stepNumber: Int,
    val title: String,
    val subtitle: String,
    val kind: WatchOrderKind,
    val isCompleted: Boolean = false,
    val isCurrent: Boolean = false,
    val anilistId: Int? = null,
    val malId: Int? = null,
    val canonicalAnimeId: String = id,
    val format: String = "TV",
    val episodesCount: Int? = null,
    val coverImageUrl: String? = null,
    val accentColor: Color? = null,
    val note: String? = null,
    val watchStatus: WatchStatus = WatchStatus.NONE,
    val currentEpisode: Int = 0
)

data class WatchOrderNodeItem(
    val anilistId: Int,
    val malId: Int?,
    val canonicalAnimeId: String,
    val title: String,
    val format: String,
    val episodesCount: Int?,
    val status: String?,
    val year: Int?,
    val month: Int?,
    val day: Int?,
    val seasonLabel: String?,
    val coverImageUrl: String?,
    val accentColor: Color,
    val kind: WatchOrderKind,
    val note: String? = null
)

data class WatchOrderAlternative(
    val anilistId: Int,
    val canonicalAnimeId: String,
    val title: String,
    val subtitle: String,
    val format: String,
    val episodesCount: Int?,
    val coverImageUrl: String?,
    val accentColor: Color,
    val watchStatus: WatchStatus = WatchStatus.NONE,
    val currentEpisode: Int = 0
)

data class FranchiseWatchOrder(
    val rootAnilistId: Int,
    val rootTitle: String,
    val rootAccentColor: Color,
    val releaseTimeline: List<WatchOrderNodeItem>,
    val storyTimeline: List<WatchOrderNodeItem> = emptyList(),
    val alternatives: List<WatchOrderNodeItem> = emptyList(),
    val isFromGuide: Boolean = false,
    /** True when a new viewer should follow [storyTimeline], for example Fate, where release order spoils the story. */
    val isStoryOrderBest: Boolean = false,
    /** Titles of this series that the content filter leaves out. The page says how many, never which. */
    val hiddenCount: Int = 0
) {
    val hasDualOrder: Boolean
        get() = releaseTimeline.isNotEmpty() && storyTimeline.isNotEmpty()

    val hasNoSequelsOrPrequels: Boolean
        get() = releaseTimeline.count { it.anilistId != rootAnilistId } == 0 &&
            storyTimeline.count { it.anilistId != rootAnilistId } == 0 &&
            alternatives.isEmpty()
}

fun lowerEpisodeLimit(first: Int?, second: Int?): Int? = when {
    first == null -> second
    second == null -> first
    else -> minOf(first, second)
}

/**
 * Finds the next episode to watch. The guide can be shorter than what has aired (it is refreshed
 * weekly), so episodes after the end of the guide still count.
 */
fun findNextEpisodeNumber(
    guide: List<Episode>,
    isWatched: (Episode) -> Boolean,
    currentEpisode: Int,
    limit: Int?,
    skipFiller: Boolean
): Int? {
    fun withinLimit(number: Int) = limit == null || number <= limit
    if (guide.isEmpty()) return (currentEpisode + 1).takeIf(::withinLimit)

    guide.firstOrNull { ep ->
        withinLimit(ep.number) && !isWatched(ep) && (!skipFiller || ep.type == EpisodeType.CANON)
    }?.let { return it.number }

    val lastInGuide = guide.maxOf { it.number }
    if (limit == null || limit <= lastInGuide) return null
    return (maxOf(currentEpisode, lastInGuide) + 1).takeIf(::withinLimit)
}

data class NextAiringInfo(
    val episode: Int,
    val airingAtSeconds: Long? = null,
    val timeUntilAiringSeconds: Int? = null
) {
    /** Uses the real air time, because [timeUntilAiringSeconds] gets old while the app is open. */
    fun secondsFromNow(nowMillis: Long = System.currentTimeMillis()): Int? =
        airingAtSeconds?.let { (it - nowMillis / 1_000L).toInt() } ?: timeUntilAiringSeconds
}

data class Anime(
    val id: String,
    val title: String,
    val monogram: String,
    val year: Int,
    val format: String,
    val genres: List<String>,
    val isAdult: Boolean = false,
    val accentColor: Color,
    val totalEpisodes: Int,
    val episodes: List<Episode>,
    val watchOrder: List<WatchOrderEntry>,
    val watchStatus: WatchStatus = WatchStatus.NONE,
    val isCoreCatalog: Boolean = true,
    val synopsisNote: String = "",
    val anilistId: Int? = null,
    val malId: Int? = null,
    val coverImageUrl: String? = null,
    val averageScore: Int? = null,
    val airingStatus: String? = null,
    val seasonLabel: String? = null,
    val episodeDurationMinutes: Int? = null,
    val description: String? = null,
    val nextAiringEpisode: NextAiringInfo? = null,
    val hasSampleFillerGuide: Boolean = isCoreCatalog,
    val isGuideLoadingMore: Boolean = false,
    val isInitialGuideLoading: Boolean = false,
    val hasAttemptedGuideFetch: Boolean = false,
    val isMalGuideSource: Boolean = false,
    val knownTotalEpisodes: Int? = if (totalEpisodes > 0) totalEpisodes else null,
    val currentEpisode: Int = 0,
    val userRating: Int? = null,
    val contentWarnings: List<String> = emptyList(),
    /** Names by episode number from AniList, for when the episode guide has none. */
    val episodeNames: Map<Int, String> = emptyMap()
) {
    val hasFillerGuide: Boolean
        get() = episodes.isNotEmpty()

    val isFillerGuideEligible: Boolean
        get() = (malId != null && malId > 0) &&
            !format.equals("Movie", ignoreCase = true) &&
            knownTotalEpisodes != 1 &&
            totalEpisodes != 1

    val isLongShowWithNoMalFillerMarked: Boolean
        get() = isMalGuideSource &&
            !isGuideLoadingMore &&
            episodes.size > 24 &&
            fillerCount == 0 &&
            recapCount == 0

    val canonCount: Int
        get() = episodes.count { it.type == EpisodeType.CANON }

    val fillerCount: Int
        get() = episodes.count { it.type == EpisodeType.FILLER }

    val recapCount: Int
        get() = episodes.count { it.type == EpisodeType.RECAP }

    val skippableCount: Int
        get() = episodes.count { it.type != EpisodeType.CANON }

    val watchedCount: Int
        get() = if (hasFillerGuide) episodes.count { it.isWatched } else currentEpisode

    val watchedCanonCount: Int
        get() = episodes.count { it.type == EpisodeType.CANON && it.isWatched }

    val hoursSaved: Int
        get() {
            val dur = episodeDurationMinutes ?: 23
            return (skippableCount * dur) / 60
        }

    val hoursLeftCanon: Int
        get() {
            val remainingCanon = if (hasFillerGuide) {
                episodes.count { it.type == EpisodeType.CANON && !it.isWatched }
            } else {
                val total = knownTotalEpisodes ?: 0
                (total - currentEpisode).coerceAtLeast(0)
            }
            val dur = episodeDurationMinutes ?: 23
            return (remainingCanon * dur) / 60
        }

    val isUpcoming: Boolean
        get() = airingStatus == AIRING_STATUS_UPCOMING

    /** "12 eps", "Not out yet" or "Ongoing". Null when nobody knows. */
    val episodeCountLabel: String?
        get() = when {
            isUpcoming -> "Not out yet"
            totalEpisodes == 1 -> "1 ep"
            totalEpisodes > 1 -> "$totalEpisodes eps"
            airingStatus == "Releasing" || airingStatus == "Hiatus" -> "Ongoing"
            else -> null
        }

    /** The last episode that can be watched now: never more than what has aired. */
    val maxAiredEpisode: Int?
        get() = if (isUpcoming) 0 else lowerEpisodeLimit(
            knownTotalEpisodes,
            nextAiringEpisode?.let { (it.episode - 1).coerceAtLeast(0) }
        )

    /** True while the show still has episodes that have not aired yet. */
    val hasUnairedEpisodes: Boolean
        get() = maxAiredEpisode.let { aired ->
            aired != null && (knownTotalEpisodes == null || aired < knownTotalEpisodes)
        }

    fun nextEpisodeNumber(skipFiller: Boolean): Int? = findNextEpisodeNumber(
        guide = episodes,
        isWatched = { it.isWatched },
        currentEpisode = currentEpisode,
        limit = maxAiredEpisode,
        skipFiller = skipFiller
    )

    val nextCanonEpisode: Episode?
        get() = episodes.firstOrNull { it.type == EpisodeType.CANON && !it.isWatched }

    val nextAnyEpisode: Episode?
        get() = episodes.firstOrNull { !it.isWatched }

    val hasNoFillerAhead: Boolean
        get() {
            if (!hasFillerGuide) return true
            val next = nextCanonEpisode ?: return true
            return episodes.none { it.number > next.number && it.type != EpisodeType.CANON }
        }
}

const val AIRING_STATUS_UPCOMING = "Upcoming"

enum class CalendarFilterMode(val label: String) {
    MY_SHOWS("My shows"),
    ALL_AIRING("All airing")
}

data class AiringEntry(
    val id: String,
    val animeId: String,
    val title: String,
    val monogram: String,
    val accentColor: Color,
    val episodeNote: String,
    /** "7:15 PM" on the phone's clock, or blank when not known. */
    val airTimeLabel: String = "",
    val reminderEnabled: Boolean = false,
    val anilistId: Int? = null,
    val episodeNumber: Int? = null,
    val coverImageUrl: String? = null,
    val airingAtSeconds: Long? = null,
    val showBell: Boolean = false,
    val popularity: Int = 0
)

/** One episode that airs soon, for the row on Home. */
data class AiringPick(
    val entry: AiringEntry,
    /** "Today 7:15 PM" */
    val whenLabel: String
)

data class AiringDay(
    val id: String,
    val shortDay: String,
    val fullDay: String,
    val dateNumber: String,
    val isToday: Boolean = false,
    val entries: List<AiringEntry>
)

enum class BotSender {
    USER,
    BOT
}

data class BotFillerEmbed(
    val animeId: String,
    val title: String,
    val accentColor: Color
)

data class BotRecommendation(
    val animeId: String,
    val title: String,
    val monogram: String,
    val accentColor: Color
)

data class BotAnimeCard(
    val animeId: String,
    val anilistId: Int,
    val title: String,
    val format: String? = null,
    val year: Int? = null,
    val coverImageUrl: String? = null,
    val accentColor: Color,
    val malId: Int? = null,
    val knownTotalEpisodes: Int? = null,
    val episodeDurationMinutes: Int? = null
)

data class BotMessage(
    val id: String,
    val sender: BotSender,
    val text: String,
    val fillerEmbed: BotFillerEmbed? = null,
    val recommendations: List<BotRecommendation> = emptyList(),
    val animeCards: List<BotAnimeCard> = emptyList(),
    val isError: Boolean = false,
    /** What the user asked, on an answer of the AI. Only these answers can be reported. */
    val question: String? = null,
    val isReported: Boolean = false
)

data class AppPreferences(
    val isNightMode: Boolean = false,
    val skipFillerEnabled: Boolean = true,
    val hideEpisodeTitles: Boolean = false
)

data class RecommendedAnimeItem(
    val anime: Anime,
    val anilistId: Int,
    val reasonSeedId: Int? = null,
    val reasonSeedTitle: String? = null,
    val reasonText: String? = null,
    val computedScore: Double = 0.0
)

