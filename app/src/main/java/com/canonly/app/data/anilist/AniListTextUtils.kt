package com.canonly.app.data.anilist

import androidx.compose.ui.graphics.Color
import com.canonly.app.model.AIRING_STATUS_UPCOMING
import com.canonly.app.ui.theme.AnimeAccentColors
import java.util.Locale

object AniListTextUtils {

    private val paletteFallbacks: List<Color> = listOf(
        AnimeAccentColors.HunterXHunter,
        AnimeAccentColors.Naruto,
        AnimeAccentColors.OnePiece,
        AnimeAccentColors.JujutsuKaisen,
        AnimeAccentColors.Frieren,
        AnimeAccentColors.VinlandSaga,
        AnimeAccentColors.SteinsGate,
        AnimeAccentColors.AttackOnTitan
    )

    private val aniListSpoilerRegex = Regex("~![\\s\\S]*?!~")
    private val brOrParagraphTag = Regex("<\\s*(br|/?p)\\s*/?\\s*>", RegexOption.IGNORE_CASE)
    private val anyHtmlTag = Regex("<[^>]+>")
    private val multiNewlines = Regex("\\n{3,}")
    private val multiSpaces = Regex("[ \\t]{2,}")
    private val numericEntity = Regex("&#(x?[0-9a-fA-F]+);")

    fun stripHtmlTags(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        var text = raw
            .replace("\r\n", "\n")
            .replace(aniListSpoilerRegex, "")
            .replace(brOrParagraphTag, "\n")
            .replace(anyHtmlTag, "")

        text = text
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#039;", "'")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&nbsp;", " ")
            .replace("&mdash;", "—")
            .replace("&ndash;", "–")
            .replace("&hellip;", "...")
            .replace("&rsquo;", "’")
            .replace("&lsquo;", "‘")
            .replace("&rdquo;", "”")
            .replace("&ldquo;", "“")

        text = numericEntity.replace(text) { match ->
            val codeStr = match.groupValues[1]
            val codePoint = if (codeStr.startsWith("x", ignoreCase = true)) {
                codeStr.substring(1).toIntOrNull(16)
            } else {
                codeStr.toIntOrNull(10)
            }
            if (codePoint != null && codePoint in 32..0x10FFFF) {
                String(Character.toChars(codePoint))
            } else {
                ""
            }
        }

        return text
            .lines()
            .joinToString("\n") { it.replace(multiSpaces, " ").trim() }
            .replace(multiNewlines, "\n\n")
            .trim()
    }

    fun parseAniListColor(hex: String?, animeId: Int): Color {
        val fallback = paletteFallbacks[(animeId.coerceAtLeast(0)) % paletteFallbacks.size]
        val clean = hex?.trim()?.removePrefix("#") ?: return fallback
        if (clean.length != 6 && clean.length != 8) return fallback
        val parsed = clean.toLongOrNull(16) ?: return fallback
        val argb = if (clean.length == 6) {
            (0xFF000000L or parsed).toInt()
        } else {
            parsed.toInt()
        }
        return Color(argb)
    }

    fun buildMonogram(title: String): String {
        val words = title
            .replace(Regex("[^A-Za-z0-9\\s]"), " ")
            .trim()
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }

        if (words.isEmpty()) return "ANI"
        if (words.size == 1) {
            return words.first().take(3).uppercase(Locale.US)
        }
        return words
            .take(3)
            .mapNotNull { it.firstOrNull()?.uppercaseChar() }
            .joinToString("")
            .take(3)
    }

    fun formatMediaFormat(raw: String?): String {
        return when (raw?.uppercase(Locale.US)) {
            "TV" -> "TV"
            "TV_SHORT" -> "TV Short"
            "MOVIE" -> "Movie"
            "SPECIAL" -> "Special"
            "OVA" -> "OVA"
            "ONA" -> "ONA"
            "MUSIC" -> "Music"
            null -> "Anime"
            else -> raw.replace('_', ' ')
                .lowercase(Locale.US)
                .replaceFirstChar { it.titlecase(Locale.US) }
        }
    }

    fun formatMediaStatus(raw: String?): String {
        return when (raw?.uppercase(Locale.US)) {
            "FINISHED" -> "Finished"
            "RELEASING" -> "Releasing"
            "NOT_YET_RELEASED" -> AIRING_STATUS_UPCOMING
            "CANCELLED" -> "Cancelled"
            "HIATUS" -> "Hiatus"
            null -> ""
            else -> raw.replace('_', ' ')
                .lowercase(Locale.US)
                .replaceFirstChar { it.titlecase(Locale.US) }
        }
    }

    fun formatSeasonLabel(season: String?, seasonYear: Int?, startYear: Int?): String {
        val year = seasonYear ?: startYear
        val seasonName = when (season?.uppercase(Locale.US)) {
            "WINTER" -> "Winter"
            "SPRING" -> "Spring"
            "SUMMER" -> "Summer"
            "FALL" -> "Fall"
            else -> null
        }
        return when {
            seasonName != null && year != null -> "$seasonName $year"
            year != null -> year.toString()
            seasonName != null -> seasonName
            else -> ""
        }
    }

    fun formatTimeUntilAiring(seconds: Int?): String {
        if (seconds == null || seconds <= 0) return "Airing soon"
        val days = seconds / 86_400
        val hours = (seconds % 86_400) / 3_600
        val mins = (seconds % 3_600) / 60
        return when {
            days > 0 -> "in ${days}d ${hours}h"
            hours > 0 -> "in ${hours}h ${mins}m"
            else -> "in ${mins.coerceAtLeast(1)}m"
        }
    }

    private val NAMED_EPISODE = Regex("""^\s*(?:episode|ep\.?)\s*(\d+)\s*[-\u2013\u2014:]\s*(.+)$""", RegexOption.IGNORE_CASE)
    private val NUMBER_ONLY = Regex("""^\s*episode\s*#?\s*\d+\s*$""", RegexOption.IGNORE_CASE)

    /**
     * Episode names by number, from titles such as "Episode 5 - First Battle". AniList takes them from
     * a streaming site that often lists another season, so about one show in five has wrong names.
     * They are used only when they cover the show exactly and nothing came before it: a wrong name
     * is worse than none.
     */
    fun episodeNames(
        titles: List<String?>,
        totalEpisodes: Int?,
        isAiring: Boolean = false,
        hasPrequel: Boolean = false
    ): Map<Int, String> {
        if (hasPrequel) return emptyMap()
        val names = titles.mapNotNull { title ->
            val match = NAMED_EPISODE.find(title.orEmpty()) ?: return@mapNotNull null
            val number = match.groupValues[1].toIntOrNull() ?: return@mapNotNull null
            number to match.groupValues[2].trim()
        }.toMap()
        val hasNoGap = names.isNotEmpty() && names.keys == (1..names.size).toSet()
        val fits = names.size == totalEpisodes || (isAiring && (totalEpisodes == null || names.size < totalEpisodes))
        return if (hasNoGap && fits) names else emptyMap()
    }

    /** True for "Episode 5" and "Episode #5": a number, not a real name. */
    fun isEpisodeNumberOnly(title: String): Boolean = NUMBER_ONLY.matches(title)
}
