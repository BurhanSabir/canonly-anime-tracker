package com.canonly.app.data.importing

import androidx.compose.ui.graphics.toArgb
import com.canonly.app.data.ContentFilter
import com.canonly.app.data.anilist.AniListDataSource
import com.canonly.app.data.anilist.AniListMediaDto
import com.canonly.app.data.anilist.AniListMediaListEntryDto
import com.canonly.app.data.anilist.AniListTextUtils
import com.canonly.app.data.anilist.AniListUserNotFoundException
import com.canonly.app.data.watchlist.WatchlistRepository
import com.canonly.app.data.watchlist.WatchlistTarget
import com.canonly.app.model.WatchStatus
import kotlin.math.roundToInt

data class ImportSummary(
    val importedCount: Int,
    val alreadyInListCount: Int,
    val notSupportedCount: Int,
    val notFoundCount: Int
) {
    fun formatMessage(): String {
        return "Imported $importedCount \u00B7 Already in list $alreadyInListCount \u00B7 Not supported in Canonly $notSupportedCount \u00B7 Not found $notFoundCount"
    }
}

class WatchlistImportEngine(
    private val remoteDataSource: AniListDataSource,
    private val watchlistRepository: WatchlistRepository,
    private val contentFilter: ContentFilter = ContentFilter()
) {

    suspend fun importFromAniList(
        userName: String,
        onProgress: suspend (processed: Int, total: Int) -> Unit = { _, _ -> }
    ): ImportSummary {
        val collection = remoteDataSource.fetchUserAnimeList(userName)
            ?: throw AniListUserNotFoundException("AniList user not found")

        val scoreFormat = collection.user?.mediaListOptions?.scoreFormat
        val orderedLists = collection.lists.sortedBy { it.isCustomList == true }

        val deduplicatedEntries = LinkedHashMap<Int, Pair<AniListMediaListEntryDto, String?>>()
        orderedLists.forEach { group ->
            group.entries.forEach { entry ->
                val mediaId = entry.media?.id ?: return@forEach
                if (mediaId !in deduplicatedEntries) {
                    deduplicatedEntries[mediaId] = entry to (entry.status ?: group.status)
                }
            }
        }

        val items = deduplicatedEntries.values.toList()
        val total = items.size
        onProgress(0, total)

        var imported = 0
        var alreadyInList = 0
        var notSupported = 0
        val notFound = 0

        items.forEachIndexed { index, (entry, statusRaw) ->
            val media = entry.media
            if (media == null) {
                onProgress(index + 1, total)
                return@forEachIndexed
            }

            if (!contentFilter.isAllowed(media)) {
                notSupported++
                onProgress(index + 1, total)
                return@forEachIndexed
            }

            val status = mapAniListStatus(statusRaw)
            if (status == WatchStatus.NONE) {
                onProgress(index + 1, total)
                return@forEachIndexed
            }

            val inserted = watchlistRepository.importEntryIfAbsent(
                target = media.toWatchlistTarget(),
                status = status,
                rating = normalizeAniListScore(entry.score, scoreFormat),
                episodeProgress = (entry.progress ?: 0).coerceAtLeast(0),
                notifyMutation = false
            )
            if (inserted) {
                imported++
            } else {
                alreadyInList++
            }
            onProgress(index + 1, total)
        }

        if (imported > 0) {
            watchlistRepository.notifyWatchlistChanged()
        }

        return ImportSummary(
            importedCount = imported,
            alreadyInListCount = alreadyInList,
            notSupportedCount = notSupported,
            notFoundCount = notFound
        )
    }

    suspend fun importFromMalEntries(
        malEntries: List<MalExportEntry>,
        onProgress: suspend (processed: Int, total: Int) -> Unit = { _, _ -> }
    ): ImportSummary {
        val uniqueEntries = LinkedHashMap<Int, MalExportEntry>()
        malEntries.forEach { entry ->
            if (entry.malId > 0 && entry.malId !in uniqueEntries) {
                uniqueEntries[entry.malId] = entry
            }
        }
        val items = uniqueEntries.values.toList()
        val total = items.size
        if (total == 0) {
            onProgress(0, 0)
            return ImportSummary(0, 0, 0, 0)
        }

        onProgress(0, total)
        val malIds = items.map { it.malId }
        val resolvedDtos = remoteDataSource.fetchMediaByMalIdsBatch(malIds) { _, _ ->
            // Resolution runs before per-entry Room writes; final per-item progress reports cleanly below.
        }
        val byMalId = resolvedDtos
            .filter { (it.idMal ?: 0) > 0 }
            .associateBy { it.idMal!! }

        var imported = 0
        var alreadyInList = 0
        var notSupported = 0
        var notFound = 0

        items.forEachIndexed { index, malEntry ->
            val media = byMalId[malEntry.malId]
            if (media == null) {
                notFound++
                onProgress(index + 1, total)
                return@forEachIndexed
            }

            if (!contentFilter.isAllowed(media)) {
                notSupported++
                onProgress(index + 1, total)
                return@forEachIndexed
            }

            val status = mapMalStatus(malEntry.statusRaw)
            if (status == WatchStatus.NONE) {
                onProgress(index + 1, total)
                return@forEachIndexed
            }

            val target = media.toWatchlistTarget(fallbackTotalEpisodes = malEntry.totalEpisodes)
            val inserted = watchlistRepository.importEntryIfAbsent(
                target = target,
                status = status,
                rating = normalizeMalScore(malEntry.score),
                episodeProgress = malEntry.watchedEpisodes,
                notifyMutation = false
            )
            if (inserted) {
                imported++
            } else {
                alreadyInList++
            }
            onProgress(index + 1, total)
        }

        if (imported > 0) {
            watchlistRepository.notifyWatchlistChanged()
        }

        return ImportSummary(
            importedCount = imported,
            alreadyInListCount = alreadyInList,
            notSupportedCount = notSupported,
            notFoundCount = notFound
        )
    }

    private fun AniListMediaDto.toWatchlistTarget(fallbackTotalEpisodes: Int? = null): WatchlistTarget {
        val displayTitle = title?.english?.takeIf { it.isNotBlank() }
            ?: title?.romaji?.takeIf { it.isNotBlank() }
            ?: "Anime #$id"
        val accentArgb = AniListTextUtils.parseAniListColor(coverImage?.color, id).toArgb().toLong() and 0xFFFFFFFFL
        val resolvedTotal = episodes?.takeIf { it > 0 } ?: fallbackTotalEpisodes?.takeIf { it > 0 }
        return WatchlistTarget(
            anilistId = id,
            title = displayTitle,
            coverImageUrl = coverImage?.extraLarge ?: coverImage?.large,
            accentColor = accentArgb,
            totalEpisodes = resolvedTotal
        )
    }

    companion object {
        fun mapAniListStatus(raw: String?): WatchStatus {
            return when (raw?.trim()?.uppercase()) {
                "CURRENT", "REPEATING", "WATCHING" -> WatchStatus.WATCHING
                "COMPLETED" -> WatchStatus.COMPLETED
                "PLANNING", "PLAN_TO_WATCH", "PLAN TO WATCH" -> WatchStatus.PLAN_TO_WATCH
                "PAUSED", "ON_HOLD", "ON HOLD" -> WatchStatus.ON_HOLD
                "DROPPED" -> WatchStatus.DROPPED
                else -> WatchStatus.NONE
            }
        }

        fun mapMalStatus(raw: String?): WatchStatus {
            return when (raw?.trim()?.lowercase()) {
                "watching", "1", "current" -> WatchStatus.WATCHING
                "completed", "2" -> WatchStatus.COMPLETED
                "plan to watch", "plan_to_watch", "6", "planning" -> WatchStatus.PLAN_TO_WATCH
                "on-hold", "on hold", "on_hold", "3", "paused" -> WatchStatus.ON_HOLD
                "dropped", "4" -> WatchStatus.DROPPED
                else -> WatchStatus.NONE
            }
        }

        fun normalizeAniListScore(rawScore: Double?, scoreFormat: String?): Int? {
            if (rawScore == null || rawScore <= 0.0) return null
            return when (scoreFormat?.trim()?.uppercase()) {
                "POINT_100" -> (rawScore / 10.0).roundToInt().coerceIn(1, 10)
                "POINT_5" -> (rawScore * 2.0).roundToInt().coerceIn(1, 10)
                "POINT_3" -> (rawScore * (10.0 / 3.0)).roundToInt().coerceIn(1, 10)
                else -> rawScore.roundToInt().coerceIn(1, 10) // POINT_10, POINT_10_DECIMAL, default
            }
        }

        fun normalizeMalScore(rawScore: Int): Int? {
            if (rawScore <= 0) return null
            return rawScore.coerceIn(1, 10)
        }
    }
}
