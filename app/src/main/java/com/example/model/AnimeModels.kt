package com.example.model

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

data class WatchOrderEntry(
    val id: String,
    val stepNumber: Int,
    val title: String,
    val subtitle: String,
    val kind: WatchOrderKind,
    val isCompleted: Boolean = false,
    val isCurrent: Boolean = false
)

data class NextAiringInfo(
    val episode: Int,
    val airingAtSeconds: Long? = null,
    val timeUntilAiringSeconds: Int? = null
)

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
    val coverImageUrl: String? = null,
    val averageScore: Int? = null,
    val airingStatus: String? = null,
    val seasonLabel: String? = null,
    val episodeDurationMinutes: Int? = null,
    val description: String? = null,
    val nextAiringEpisode: NextAiringInfo? = null,
    val hasSampleFillerGuide: Boolean = isCoreCatalog,
    val knownTotalEpisodes: Int? = if (totalEpisodes > 0) totalEpisodes else null,
    val currentEpisode: Int = 0,
    val userRating: Int? = null
) {
    val canonCount: Int
        get() = episodes.count { it.type == EpisodeType.CANON }

    val fillerCount: Int
        get() = episodes.count { it.type == EpisodeType.FILLER }

    val recapCount: Int
        get() = episodes.count { it.type == EpisodeType.RECAP }

    val skippableCount: Int
        get() = episodes.count { it.type != EpisodeType.CANON }

    val watchedCount: Int
        get() = if (hasSampleFillerGuide) episodes.count { it.isWatched } else currentEpisode

    val watchedCanonCount: Int
        get() = episodes.count { it.type == EpisodeType.CANON && it.isWatched }

    val hoursSaved: Int
        get() = (skippableCount * 23) / 60

    val hoursLeftCanon: Int
        get() {
            val remainingCanon = if (hasSampleFillerGuide) {
                episodes.count { it.type == EpisodeType.CANON && !it.isWatched }
            } else {
                val total = knownTotalEpisodes ?: 0
                (total - currentEpisode).coerceAtLeast(0)
            }
            val dur = episodeDurationMinutes ?: 23
            return (remainingCanon * dur) / 60
        }

    val maxAiredEpisode: Int?
        get() = knownTotalEpisodes ?: nextAiringEpisode?.let { (it.episode - 1).coerceAtLeast(0) }

    val nextCanonEpisode: Episode?
        get() = episodes.firstOrNull { it.type == EpisodeType.CANON && !it.isWatched }

    val nextAnyEpisode: Episode?
        get() = episodes.firstOrNull { !it.isWatched }

    val hasNoFillerAhead: Boolean
        get() {
            if (!hasSampleFillerGuide) return true
            val next = nextCanonEpisode ?: return true
            return episodes.none { it.number > next.number && it.type != EpisodeType.CANON }
        }
}

data class AiringEntry(
    val id: String,
    val animeId: String,
    val title: String,
    val monogram: String,
    val accentColor: Color,
    val episodeNote: String,
    val reminderEnabled: Boolean = false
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

data class BotMessage(
    val id: String,
    val sender: BotSender,
    val text: String,
    val fillerEmbed: BotFillerEmbed? = null,
    val recommendations: List<BotRecommendation> = emptyList()
)

data class AppPreferences(
    val isNightMode: Boolean = false,
    val skipFillerEnabled: Boolean = true,
    val hideEpisodeTitles: Boolean = true
)
