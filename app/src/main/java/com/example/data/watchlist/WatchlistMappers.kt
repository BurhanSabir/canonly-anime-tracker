package com.example.data.watchlist

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.example.data.AniListRepository
import com.example.data.anilist.AniListTextUtils
import com.example.model.Anime
import com.example.model.Episode

fun Anime.resolveAniListIdOrNull(): Int? {
    return anilistId
        ?: AniListRepository.coreSampleToAniListId[id]
        ?: AniListRepository.extractAniListId(id)
}

fun Anime.toWatchlistTarget(): WatchlistTarget? {
    val resolvedId = resolveAniListIdOrNull() ?: return null
    val knownTotal = if (hasSampleFillerGuide && totalEpisodes > 0) totalEpisodes else knownTotalEpisodes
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
        guideEpisodes = if (hasSampleFillerGuide) episodes else emptyList(),
        durationMinutes = episodeDurationMinutes ?: 23
    )
}

fun ListEntryEntity.toWatchlistTarget(
    guideEpisodes: List<Episode> = emptyList(),
    maxAiredEpisode: Int? = null
): WatchlistTarget {
    return WatchlistTarget(
        anilistId = anilistId,
        title = title,
        coverImageUrl = coverImageUrl,
        accentColor = accentColor,
        totalEpisodes = totalEpisodes,
        maxAiredEpisode = maxAiredEpisode,
        guideEpisodes = guideEpisodes
    )
}

fun ListEntryEntity.toAccentColor(): Color = Color(accentColor.toInt())

fun ListEntryEntity.toWatchlistAnime(
    watchedEpisodeNumbers: Set<Int>,
    sampleBase: Anime? = null,
    maxAiredEpisode: Int? = null
): Anime {
    val resolvedEpisodes = if (sampleBase != null && sampleBase.hasSampleFillerGuide) {
        sampleBase.episodes.map { ep ->
            ep.copy(isWatched = ep.number in watchedEpisodeNumbers)
        }
    } else {
        emptyList()
    }
    val hasGuide = sampleBase?.hasSampleFillerGuide == true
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
        totalEpisodes = totalEpisodes ?: 0,
        episodes = resolvedEpisodes,
        watchOrder = sampleBase?.watchOrder.orEmpty(),
        watchStatus = watchStatus,
        isCoreCatalog = sampleBase?.isCoreCatalog ?: false,
        synopsisNote = sampleBase?.synopsisNote.orEmpty(),
        anilistId = anilistId,
        coverImageUrl = coverImageUrl ?: sampleBase?.coverImageUrl,
        averageScore = sampleBase?.averageScore,
        airingStatus = sampleBase?.airingStatus,
        seasonLabel = sampleBase?.seasonLabel,
        episodeDurationMinutes = sampleBase?.episodeDurationMinutes,
        description = sampleBase?.description,
        nextAiringEpisode = sampleBase?.nextAiringEpisode ?: maxAiredEpisode?.let { cap ->
            com.example.model.NextAiringInfo(episode = cap + 1)
        },
        hasSampleFillerGuide = hasGuide,
        knownTotalEpisodes = totalEpisodes,
        currentEpisode = currentEpisode,
        userRating = rating
    )
}
