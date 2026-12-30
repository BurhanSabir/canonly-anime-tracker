package com.canonly.app.data.watchlist

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.canonly.app.data.AniListRepository
import com.canonly.app.data.anilist.AniListTextUtils
import com.canonly.app.model.Anime
import com.canonly.app.model.Episode
import com.canonly.app.model.EpisodeType
import com.canonly.app.model.lowerEpisodeLimit

fun Anime.resolveAniListIdOrNull(): Int? {
    return anilistId
        ?: AniListRepository.coreSampleToAniListId[id]
        ?: AniListRepository.extractAniListId(id)
}

fun Anime.toWatchlistTarget(): WatchlistTarget? {
    val resolvedId = resolveAniListIdOrNull() ?: return null
    // An ongoing show has no known total. The length of its guide is not a total.
    val maxAired = if (isUpcoming) 0 else nextAiringEpisode?.let { (it.episode - 1).coerceAtLeast(0) }
    return WatchlistTarget(
        anilistId = resolvedId,
        title = title,
        coverImageUrl = coverImageUrl,
        accentColor = (accentColor.toArgb().toLong() and 0xFFFFFFFFL),
        totalEpisodes = knownTotalEpisodes,
        maxAiredEpisode = maxAired,
        guideEpisodes = episodes,
        durationMinutes = episodeDurationMinutes ?: 23,
        malId = malId,
        format = format
    )
}

fun ListEntryEntity.toWatchlistTarget(
    guideEpisodes: List<Episode> = emptyList(),
    maxAiredEpisode: Int? = null,
    malId: Int? = null,
    format: String? = null
): WatchlistTarget {
    return WatchlistTarget(
        anilistId = anilistId,
        title = title,
        coverImageUrl = coverImageUrl,
        accentColor = accentColor,
        totalEpisodes = totalEpisodes,
        maxAiredEpisode = maxAiredEpisode,
        guideEpisodes = guideEpisodes,
        malId = malId,
        format = format
    )
}

/** Drops guide episodes that belong to later seasons listed under the same name. */
fun List<Episode>.upToTotal(totalEpisodes: Int?): List<Episode> =
    if (totalEpisodes == null || totalEpisodes <= 0) this else filter { it.number <= totalEpisodes }

private const val MAX_LISTED_EPISODES = 5_000

/**
 * Adds the episodes that the episode service does not list, so nothing is jumped over as if it were
 * filler. They get a number and no name. [lastEpisode] is the last one that has aired, when known.
 */
fun List<Episode>.withMissingEpisodes(lastEpisode: Int? = null): List<Episode> {
    if (isEmpty()) return this
    val last = maxOf(maxOf { it.number }, lastEpisode ?: 0)
    if (size >= last || last > MAX_LISTED_EPISODES) return this
    val duration = first().durationMinutes
    val byNumber = associateBy { it.number }
    return (1..last).map { number ->
        byNumber[number] ?: Episode(
            number = number,
            title = "Episode $number",
            durationMinutes = duration,
            type = EpisodeType.CANON,
            isWatched = false
        )
    }
}

fun ListEntryEntity.toAccentColor(): Color = Color(accentColor.toInt())

fun ListEntryEntity.toWatchlistAnime(
    watchedEpisodeNumbers: Set<Int>,
    sampleBase: Anime? = null,
    maxAiredEpisode: Int? = null,
    guideEpisodes: List<Episode> = emptyList(),
    isMalGuideSource: Boolean = false
): Anime {
    val baseEpisodes = when {
        guideEpisodes.isNotEmpty() -> guideEpisodes
        sampleBase != null && sampleBase.hasFillerGuide -> sampleBase.episodes
        else -> emptyList()
    }.upToTotal(totalEpisodes).withMissingEpisodes(lowerEpisodeLimit(totalEpisodes, maxAiredEpisode))
    val resolvedEpisodes = baseEpisodes.map { ep ->
        ep.copy(isWatched = ep.number in watchedEpisodeNumbers)
    }
    val hasGuide = resolvedEpisodes.isNotEmpty()
    val canonicalId = sampleBase?.id ?: AniListRepository.canonicalIdForAniList(anilistId)

    return Anime(
        id = canonicalId,
        title = title,
        monogram = sampleBase?.monogram ?: AniListTextUtils.buildMonogram(title),
        year = sampleBase?.year ?: 0,
        format = sampleBase?.format ?: "TV",
        genres = sampleBase?.genres.orEmpty(),
        isAdult = false,
        accentColor = toAccentColor(),
        totalEpisodes = totalEpisodes ?: resolvedEpisodes.size,
        episodes = resolvedEpisodes,
        watchOrder = sampleBase?.watchOrder.orEmpty(),
        watchStatus = watchStatus,
        isCoreCatalog = sampleBase?.isCoreCatalog ?: false,
        synopsisNote = sampleBase?.synopsisNote.orEmpty(),
        anilistId = anilistId,
        malId = sampleBase?.malId,
        coverImageUrl = coverImageUrl ?: sampleBase?.coverImageUrl,
        averageScore = sampleBase?.averageScore,
        airingStatus = sampleBase?.airingStatus,
        seasonLabel = sampleBase?.seasonLabel,
        episodeDurationMinutes = sampleBase?.episodeDurationMinutes,
        description = sampleBase?.description,
        nextAiringEpisode = sampleBase?.nextAiringEpisode ?: maxAiredEpisode?.let { cap ->
            com.canonly.app.model.NextAiringInfo(episode = cap + 1)
        },
        hasSampleFillerGuide = sampleBase?.hasSampleFillerGuide == true,
        isMalGuideSource = isMalGuideSource || guideEpisodes.isNotEmpty(),
        knownTotalEpisodes = totalEpisodes,
        currentEpisode = currentEpisode,
        userRating = rating
    )
}
