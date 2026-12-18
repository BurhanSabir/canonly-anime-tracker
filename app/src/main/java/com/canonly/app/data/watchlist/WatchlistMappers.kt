package com.canonly.app.data.watchlist

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.canonly.app.data.AniListRepository
import com.canonly.app.data.anilist.AniListTextUtils
import com.canonly.app.model.Anime
import com.canonly.app.model.Episode

fun Anime.resolveAniListIdOrNull(): Int? {
    return anilistId
        ?: AniListRepository.coreSampleToAniListId[id]
        ?: AniListRepository.extractAniListId(id)
}

fun Anime.toWatchlistTarget(): WatchlistTarget? {
    val resolvedId = resolveAniListIdOrNull() ?: return null
    val knownTotal = if (hasFillerGuide && totalEpisodes > 0) totalEpisodes else knownTotalEpisodes
    val maxAired = if (knownTotal == null) {
        nextAiringEpisode?.let { (it.episode - 1).coerceAtLeast(0) }
    } else {
        null
    }
    return WatchlistTarget(
        anilistId = resolvedId,
        title = title,
        coverImageUrl = coverImageUrl,
        accentColor = (accentColor.toArgb().toLong() and 0xFFFFFFFFL),
        totalEpisodes = knownTotal,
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
    }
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
        knownTotalEpisodes = totalEpisodes ?: resolvedEpisodes.size.takeIf { it > 0 },
        currentEpisode = currentEpisode,
        userRating = rating
    )
}
