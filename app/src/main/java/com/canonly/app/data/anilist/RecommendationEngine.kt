package com.canonly.app.data.anilist

import com.canonly.app.data.AniListRepository
import com.canonly.app.data.ContentFilter
import com.canonly.app.data.watchlist.ListEntryEntity
import com.canonly.app.model.Anime
import com.canonly.app.model.RecommendedAnimeItem
import com.canonly.app.model.WatchStatus
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

data class RecommendationSeed(
    val anilistId: Int,
    val title: String,
    val weight: Int,
    val updatedAt: Long
)

data class ScoredRecommendationCandidate(
    val dto: AniListMediaDto,
    val score: Double,
    val reasonSeedId: Int,
    val reasonSeedTitle: String
)

/**
 * Pure on-device recommendation scoring & filtering engine (no server, minSdk 24 safe).
 */
object RecommendationEngine {

    const val MIN_POSITIVE_ENTRIES_FOR_FOR_YOU = 3
    const val MAX_SEEDS = 10
    const val UNRATED_POSITIVE_WEIGHT = 6
    const val DROPPED_NEGATIVE_WEIGHT = -4
    const val REFRESH_INTERVAL_MS = 24L * 60L * 60L * 1_000L
    const val MUTATION_REFRESH_THRESHOLD = 3
    const val GENRE_FREQUENCY_BONUS_STEP = 2.0

    fun countPositiveWatchlistEntries(entries: List<ListEntryEntity>): Int {
        return entries.count { entry ->
            !entry.isDeleted &&
                (entry.watchStatus == WatchStatus.COMPLETED || entry.watchStatus == WatchStatus.WATCHING)
        }
    }

    fun selectTopSeeds(entries: List<ListEntryEntity>): List<RecommendationSeed> {
        return entries.mapNotNull { entry ->
            if (entry.isDeleted || entry.anilistId <= 0) return@mapNotNull null
            val weight = when (entry.watchStatus) {
                WatchStatus.COMPLETED, WatchStatus.WATCHING ->
                    entry.rating?.takeIf { it in 1..10 } ?: UNRATED_POSITIVE_WEIGHT
                WatchStatus.DROPPED -> DROPPED_NEGATIVE_WEIGHT
                else -> return@mapNotNull null
            }
            RecommendationSeed(
                anilistId = entry.anilistId,
                title = entry.title,
                weight = weight,
                updatedAt = entry.updatedAt
            )
        }.sortedWith(
            compareByDescending<RecommendationSeed> { it.weight }
                .thenByDescending { it.updatedAt }
        ).take(MAX_SEEDS)
    }

    fun hasPrequelRelation(media: AniListMediaDto): Boolean {
        return media.relations?.edges.orEmpty().any { edge ->
            edge.relationType.equals("PREQUEL", ignoreCase = true)
        }
    }

    fun extractRelatedAnimeIds(media: AniListMediaDto): Set<Int> {
        val ids = HashSet<Int>()
        ids += media.id
        media.relations?.edges.orEmpty().forEach { edge ->
            val node = edge.node ?: return@forEach
            val isAnime = node.type == null || node.type.equals("ANIME", ignoreCase = true)
            if (isAnime && node.id > 0) {
                ids += node.id
            }
        }
        return ids
    }

    fun isSafeAnimeCandidate(
        media: AniListMediaDto?,
        contentFilter: ContentFilter
    ): Boolean {
        if (media == null || media.id <= 0) return false
        val isAnime = media.type == null || media.type.equals("ANIME", ignoreCase = true)
        if (!isAnime) return false
        return contentFilter.isAllowed(media)
    }

    /**
     * Scores candidate recommendations from batched seed responses:
     * Score = sum(seed.weight * rec.rating) + genre frequency bonus from Completed/Watching seeds.
     */
    fun scoreForYouCandidates(
        seeds: List<RecommendationSeed>,
        seedMediaResponses: List<AniListMediaDto>,
        watchlistEntries: List<ListEntryEntity>,
        notInterestedIds: Set<Int>,
        contentFilter: ContentFilter = ContentFilter()
    ): List<ScoredRecommendationCandidate> {
        val seedsById = seeds.associateBy { it.anilistId }
        val responseById = seedMediaResponses.associateBy { it.id }

        val excludedWatchlistIds = watchlistEntries
            .filter { !it.isDeleted }
            .mapTo(HashSet()) { it.anilistId }

        val genreFrequency = HashMap<String, Int>()
        seeds.forEach { seed ->
            if (seed.weight > 0) {
                val genres = responseById[seed.anilistId]?.genres.orEmpty()
                genres.forEach { genre ->
                    val normalized = genre.trim()
                    if (normalized.isNotEmpty()) {
                        genreFrequency[normalized] = (genreFrequency[normalized] ?: 0) + 1
                    }
                }
            }
        }

        val scores = HashMap<Int, Double>()
        val candidateDtos = HashMap<Int, AniListMediaDto>()
        val seedContributions = HashMap<Int, MutableMap<Int, Double>>()

        seeds.forEach { seed ->
            val seedMedia = responseById[seed.anilistId] ?: return@forEach
            seedMedia.recommendations?.nodes.orEmpty().forEach { node ->
                val candidate = node.mediaRecommendation ?: return@forEach
                if (!isSafeAnimeCandidate(candidate, contentFilter)) return@forEach
                if (candidate.id in excludedWatchlistIds) return@forEach
                if (candidate.id in notInterestedIds) return@forEach
                if (hasPrequelRelation(candidate)) return@forEach

                val recRating = (node.rating ?: 1).coerceAtLeast(1)
                val delta = seed.weight.toDouble() * recRating.toDouble()

                candidateDtos[candidate.id] = candidate
                scores[candidate.id] = (scores[candidate.id] ?: 0.0) + delta

                if (seed.weight > 0) {
                    val mapForCandidate = seedContributions.getOrPut(candidate.id) { HashMap() }
                    mapForCandidate[seed.anilistId] = (mapForCandidate[seed.anilistId] ?: 0.0) + delta
                }
            }
        }

        return scores.mapNotNull { (candidateId, baseScore) ->
            if (baseScore <= 0.0) return@mapNotNull null
            val dto = candidateDtos[candidateId] ?: return@mapNotNull null
            val bestSeedEntry = seedContributions[candidateId]
                ?.maxByOrNull { (_, contrib) -> contrib }
                ?: return@mapNotNull null
            val bestSeed = seedsById[bestSeedEntry.key] ?: return@mapNotNull null

            val genreBonus = dto.genres.sumOf { genre ->
                (genreFrequency[genre.trim()] ?: 0) * GENRE_FREQUENCY_BONUS_STEP
            }
            val totalScore = baseScore + genreBonus

            ScoredRecommendationCandidate(
                dto = dto,
                score = totalScore,
                reasonSeedId = bestSeed.anilistId,
                reasonSeedTitle = bestSeed.title
            )
        }.sortedWith(
            compareByDescending<ScoredRecommendationCandidate> { it.score }
                .thenByDescending { it.dto.averageScore ?: 0 }
                .thenByDescending { it.dto.popularity ?: 0 }
        )
    }

    /**
     * Filters Anime Detail "Fans also liked" recommendations:
     * hides items already in the user's list, blocked by ContentFilter, or part of the same franchise.
     */
    fun filterFansAlsoLiked(
        sourceMedia: AniListMediaDto,
        watchlistIds: Set<Int>,
        contentFilter: ContentFilter = ContentFilter()
    ): List<RecommendedAnimeItem> {
        val sameFranchiseIds = extractRelatedAnimeIds(sourceMedia)
        val seenIds = HashSet<Int>()
        return sourceMedia.recommendations?.nodes.orEmpty().mapNotNull { node ->
            val rec = node.mediaRecommendation ?: return@mapNotNull null
            if (!isSafeAnimeCandidate(rec, contentFilter)) return@mapNotNull null
            if (rec.id in watchlistIds) return@mapNotNull null
            if (rec.id in sameFranchiseIds) return@mapNotNull null
            if (!seenIds.add(rec.id)) return@mapNotNull null

            RecommendedAnimeItem(
                anime = mapRecommendationDtoToAnime(rec),
                anilistId = rec.id,
                reasonSeedId = sourceMedia.id,
                reasonSeedTitle = resolveTitle(sourceMedia),
                reasonText = null,
                computedScore = (node.rating ?: 0).toDouble()
            )
        }
    }

    /**
     * Filters recommendations for Home's "Because you finished X" strip using the same
     * list / ContentFilter / Not Interested / franchise / no-prequel exclusions as For You.
     */
    fun filterBecauseFinishedRecommendations(
        sourceMedia: AniListMediaDto,
        watchlistIds: Set<Int>,
        notInterestedIds: Set<Int>,
        contentFilter: ContentFilter = ContentFilter()
    ): List<RecommendedAnimeItem> {
        val sameFranchiseIds = extractRelatedAnimeIds(sourceMedia)
        val seenIds = HashSet<Int>()
        val sourceTitle = resolveTitle(sourceMedia)
        return sourceMedia.recommendations?.nodes.orEmpty().mapNotNull { node ->
            val rec = node.mediaRecommendation ?: return@mapNotNull null
            if (!isSafeAnimeCandidate(rec, contentFilter)) return@mapNotNull null
            if (rec.id in watchlistIds) return@mapNotNull null
            if (rec.id in notInterestedIds) return@mapNotNull null
            if (rec.id in sameFranchiseIds) return@mapNotNull null
            if (hasPrequelRelation(rec)) return@mapNotNull null
            if (!seenIds.add(rec.id)) return@mapNotNull null

            RecommendedAnimeItem(
                anime = mapRecommendationDtoToAnime(rec),
                anilistId = rec.id,
                reasonSeedId = sourceMedia.id,
                reasonSeedTitle = sourceTitle,
                reasonText = "Because you finished $sourceTitle",
                computedScore = (node.rating ?: 0).toDouble()
            )
        }
    }

    fun mostRecentCompletedEntry(entries: List<ListEntryEntity>): ListEntryEntity? {
        return entries
            .filter { !it.isDeleted && it.watchStatus == WatchStatus.COMPLETED }
            .maxWithOrNull(
                compareBy<ListEntryEntity> { it.completedAt ?: 0L }
                    .thenBy { it.updatedAt }
            )
    }

    fun currentSeasonAndYear(nowMillis: Long = System.currentTimeMillis()): Pair<String, Int> {
        val cal = Calendar.getInstance(TimeZone.getDefault(), Locale.US).apply {
            timeInMillis = nowMillis
        }
        val month = cal.get(Calendar.MONTH)
        val year = cal.get(Calendar.YEAR)
        val season = when (month) {
            Calendar.JANUARY, Calendar.FEBRUARY, Calendar.MARCH -> "WINTER"
            Calendar.APRIL, Calendar.MAY, Calendar.JUNE -> "SPRING"
            Calendar.JULY, Calendar.AUGUST, Calendar.SEPTEMBER -> "SUMMER"
            else -> "FALL"
        }
        return season to year
    }

    fun mapRecommendationDtoToAnime(dto: AniListMediaDto): Anime {
        val title = resolveTitle(dto)
        val coverUrl = dto.coverImage?.extraLarge ?: dto.coverImage?.large
        val year = dto.seasonYear ?: dto.startDate?.year ?: 0
        val seasonText = AniListTextUtils.formatSeasonLabel(
            season = dto.season,
            seasonYear = dto.seasonYear,
            startYear = dto.startDate?.year
        )
        return Anime(
            id = AniListRepository.canonicalIdForAniList(dto.id),
            title = title,
            monogram = AniListTextUtils.buildMonogram(title),
            year = year,
            format = AniListTextUtils.formatMediaFormat(dto.format),
            genres = dto.genres,
            isAdult = dto.isAdult == true,
            accentColor = AniListTextUtils.parseAniListColor(dto.coverImage?.color, dto.id),
            totalEpisodes = dto.episodes ?: 0,
            episodes = emptyList(),
            watchOrder = emptyList(),
            watchStatus = WatchStatus.NONE,
            isCoreCatalog = false,
            synopsisNote = AniListTextUtils.stripHtmlTags(dto.description),
            anilistId = dto.id,
            malId = dto.idMal,
            coverImageUrl = coverUrl,
            averageScore = dto.averageScore,
            airingStatus = AniListTextUtils.formatMediaStatus(dto.status).ifBlank { null },
            seasonLabel = seasonText.ifBlank { null },
            episodeDurationMinutes = dto.duration,
            hasSampleFillerGuide = false,
            knownTotalEpisodes = dto.episodes
        )
    }

    private fun resolveTitle(dto: AniListMediaDto): String {
        return dto.title?.english?.takeIf { it.isNotBlank() }
            ?: dto.title?.romaji?.takeIf { it.isNotBlank() }
            ?: "Anime #${dto.id}"
    }
}
