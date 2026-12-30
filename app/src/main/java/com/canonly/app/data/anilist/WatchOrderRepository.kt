package com.canonly.app.data.anilist

import kotlinx.coroutines.CancellationException
import com.canonly.app.data.AniListRepository
import com.canonly.app.data.AnimeBlockedException
import com.canonly.app.data.AnimeRepository
import com.canonly.app.data.ContentFilter
import com.canonly.app.model.FranchiseWatchOrder
import com.canonly.app.model.WatchOrderKind
import com.canonly.app.model.WatchOrderNodeItem
import java.util.ArrayDeque
import java.util.concurrent.ConcurrentHashMap

/**
 * Memory-only franchise watch order builder backed by batched AniList GraphQL `Media.relations`
 * BFS traversal (max 60 anime / 6 levels) and bundled `assets/watch_order_guides.json` overrides.
 *
 * Strictly in-memory: never persists AniList data to Room or disk.
 */
class WatchOrderRepository(
    private val remoteDataSource: AniListDataSource,
    private val contentFilter: ContentFilter = ContentFilter(),
    private val guidesStore: WatchOrderGuidesStore = WatchOrderGuidesStore.createDefault(),
    private val animeRepository: AnimeRepository? = null
) {
    private val franchiseCache = ConcurrentHashMap<Int, FranchiseWatchOrder>()

    suspend fun loadFranchiseWatchOrder(
        animeId: String,
        forceRefresh: Boolean = false
    ): Result<FranchiseWatchOrder> {
        val sampleMatch = animeRepository?.animeCatalog?.value?.firstOrNull { it.id == animeId }
        val rootAniId = resolveAniListId(animeId, sampleMatch?.anilistId)

        if (sampleMatch != null && !contentFilter.isAllowed(sampleMatch)) {
            return Result.failure(AnimeBlockedException())
        }

        if (rootAniId == null) {
            // Standalone local-only entry with no AniList ID (e.g., Dragon Ball Super: Beerus)
            if (sampleMatch != null) {
                return Result.success(
                    FranchiseWatchOrder(
                        rootAnilistId = -1,
                        rootTitle = sampleMatch.title,
                        rootAccentColor = sampleMatch.accentColor,
                        releaseTimeline = emptyList(),
                        storyTimeline = emptyList(),
                        alternatives = emptyList(),
                        isFromGuide = false
                    )
                )
            }
            return Result.failure(AnimeBlockedException())
        }

        if (!forceRefresh) {
            franchiseCache[rootAniId]?.let { cached ->
                return Result.success(cached)
            }
        }

        return try {
            val guide = guidesStore.findGuideFor(rootAniId)
            val built = if (guide != null) {
                buildFromGuide(rootAniId, guide)
            } else {
                buildFromAniListRelations(rootAniId)
            }
            franchiseCache[rootAniId] = built
            Result.success(built)
        } catch (e: CancellationException) {
            throw e // The user left the screen: not an error
        } catch (e: Throwable) {
            Result.failure(e)
        }
    }

    fun clearMemoryCache() {
        franchiseCache.clear()
    }

    /**
     * A hand-made guide does not know what was announced after it was written. AniList links new
     * seasons as sequels and new movies as side stories, so add those that start after everything in the guide.
     */
    private fun findEntriesNewerThanGuide(
        allowedById: Map<Int, AniListMediaDto>,
        guide: WatchOrderGuideSpec
    ): List<WatchOrderNodeItem> {
        val order = compareBy<AniListMediaDto>({ dateSortKey(it).first }, { dateSortKey(it).second }, { dateSortKey(it).third })
        val guideIds = guide.allAniListIds.toSet()
        val kindById = (guide.story + guide.release).associate { it.anilistId to it.kind }
        val guideEntries = guideIds.mapNotNull { allowedById[it] }
        val newest = guideEntries.maxWithOrNull(order) ?: return emptyList()
        return guideEntries
            .flatMap { entry ->
                entry.relations?.edges.orEmpty().mapNotNull { edge ->
                    val node = edge.node ?: return@mapNotNull null
                    val isMovie = node.format.equals("MOVIE", ignoreCase = true)
                    when (edge.relationType?.uppercase()) {
                        // The next part of a side story is a side story too
                        "SEQUEL" -> node to (kindById[entry.id] ?: WatchOrderKind.MAIN)
                        "SIDE_STORY" -> if (isMovie) node to WatchOrderKind.SIDE_STORY else null
                        else -> null
                    }
                }
            }
            .filter { (node, _) -> node.id !in guideIds && isAnimeType(node) && contentFilter.isAllowed(node) }
            .filter { (node, _) -> order.compare(node, newest) > 0 }
            .sortedWith { a, b -> kindPriority(a.second).compareTo(kindPriority(b.second)) }
            .distinctBy { (node, _) -> node.id }
            .sortedWith { a, b -> order.compare(a.first, b.first) }
            .map { (node, kind) -> node.toNodeItem(kind = kind) }
    }

    private suspend fun buildFromGuide(
        rootAniId: Int,
        guide: WatchOrderGuideSpec
    ): FranchiseWatchOrder {
        val idsToFetch = (guide.allAniListIds + rootAniId).distinct()
        val fetched = remoteDataSource.fetchAnimeRelationsBatch(idsToFetch)
        val allowedById = fetched
            .filter { isAnimeType(it) && contentFilter.isAllowed(it) }
            .associateBy { it.id }

        val rootDto = allowedById[rootAniId] ?: throw AnimeBlockedException()

        val releaseNodes = guide.release.mapNotNull { step ->
            allowedById[step.anilistId]?.toNodeItem(kind = step.kind, note = step.note)
        }
        val storyNodes = guide.story.mapNotNull { step ->
            allowedById[step.anilistId]?.toNodeItem(kind = step.kind, note = step.note)
        }

        val guideNodeIds = guide.allAniListIds.toSet()
        val newEntries = findEntriesNewerThanGuide(allowedById, guide)
        val altIds = rootDto.relations?.edges.orEmpty()
            .filter { it.relationType.equals("ALTERNATIVE", ignoreCase = true) }
            .mapNotNull { edge ->
                val node = edge.node ?: return@mapNotNull null
                if (isAnimeType(node) && contentFilter.isAllowed(node) && node.id !in guideNodeIds && node.id !in guide.matchIds) {
                    node
                } else {
                    null
                }
            }

        val altNodes = altIds
            .distinctBy { it.id }
            .sortedWith(compareBy<AniListMediaDto>({ dateSortKey(it).first }, { dateSortKey(it).second }, { dateSortKey(it).third }, { it.id }))
            .map { it.toNodeItem(kind = WatchOrderKind.SIDE_STORY) }

        val rootTitle = displayTitle(rootDto)
        val rootAccent = AniListTextUtils.parseAniListColor(rootDto.coverImage?.color, rootDto.id)

        return FranchiseWatchOrder(
            rootAnilistId = rootAniId,
            rootTitle = rootTitle,
            rootAccentColor = rootAccent,
            releaseTimeline = releaseNodes + newEntries,
            storyTimeline = if (storyNodes.isEmpty()) emptyList() else storyNodes + newEntries,
            alternatives = altNodes,
            isFromGuide = true,
            isStoryOrderBest = guide.storyIsBestOrder,
            // The AniList query already leaves blocked titles out, so they are the ones that did not come back
            hiddenCount = guideNodeIds.count { it !in allowedById }
        )
    }

    private suspend fun buildFromAniListRelations(rootAniId: Int): FranchiseWatchOrder {
        val discoveredDtos = LinkedHashMap<Int, AniListMediaDto>()
        val queuedIds = HashSet<Int>().apply { add(rootAniId) }
        val nonExpandableIds = HashSet<Int>()
        val directedEdges = mutableListOf<RelationLink>()

        var frontier = listOf(rootAniId)
        var levelsFetched = 0

        while (frontier.isNotEmpty() && levelsFetched < MAX_LEVELS && discoveredDtos.size < MAX_NODES) {
            val batch = remoteDataSource.fetchAnimeRelationsBatch(frontier)
            levelsFetched++

            val allowedBatch = batch.filter { isAnimeType(it) && contentFilter.isAllowed(it) }
            if (levelsFetched == 1) {
                val rootDto = allowedBatch.firstOrNull { it.id == rootAniId }
                    ?: throw AnimeBlockedException()
                discoveredDtos[rootDto.id] = rootDto
            }

            allowedBatch.forEach { dto ->
                if (discoveredDtos.size < MAX_NODES) {
                    discoveredDtos[dto.id] = dto
                }
            }

            if (levelsFetched >= MAX_LEVELS || discoveredDtos.size >= MAX_NODES) {
                // Still record edges between already discovered nodes
                allowedBatch.forEach { dto ->
                    if (dto.id !in nonExpandableIds) {
                        recordAllowedEdges(dto, directedEdges)
                    }
                }
                break
            }

            val nextFrontier = mutableListOf<Int>()
            val remainingBudget = MAX_NODES - queuedIds.size

            for (dto in allowedBatch) {
                if (dto.id in nonExpandableIds) continue
                val edges = recordAllowedEdges(dto, directedEdges)
                for (edge in edges) {
                    val target = edge.node ?: continue
                    val rel = edge.relationType?.uppercase()?.trim().orEmpty()
                    val isLeafOnly = rel in NON_EXPANDABLE_RELATIONS

                    if (target.id !in queuedIds) {
                        if (queuedIds.size < MAX_NODES && nextFrontier.size < remainingBudget) {
                            queuedIds += target.id
                            if (isLeafOnly) {
                                nonExpandableIds += target.id
                            }
                            nextFrontier += target.id
                        }
                    } else if (!isLeafOnly) {
                        // If later reached via an expandable edge, allow traversing it
                        nonExpandableIds -= target.id
                    }
                }
            }

            frontier = nextFrontier
        }

        val rootDto = discoveredDtos[rootAniId] ?: throw AnimeBlockedException()
        val allowedIds = discoveredDtos.keys

        // Filter edges strictly to pairs of allowed nodes inside the discovered graph
        val validEdges = directedEdges.filter { it.fromId in allowedIds && it.toId in allowedIds }

        // 1. Main story: connected component from root via PREQUEL / SEQUEL edges
        val mainAdjacency = HashMap<Int, MutableSet<Int>>()
        validEdges.forEach { link ->
            if (link.relationType in MAIN_CHAIN_RELATIONS) {
                mainAdjacency.getOrPut(link.fromId) { HashSet() }.add(link.toId)
                mainAdjacency.getOrPut(link.toId) { HashSet() }.add(link.fromId)
            }
        }
        val mainIds = LinkedHashSet<Int>().apply { add(rootAniId) }
        val mainQueue = ArrayDeque<Int>().apply { add(rootAniId) }
        while (mainQueue.isNotEmpty()) {
            val curr = mainQueue.removeFirst()
            for (next in mainAdjacency[curr].orEmpty()) {
                if (mainIds.add(next)) {
                    mainQueue.add(next)
                }
            }
        }

        // 2. Skippable recaps: SUMMARY and COMPILATION targets (not in main chain)
        val recapIds = LinkedHashSet<Int>()
        validEdges.forEach { link ->
            if (link.relationType in RECAP_RELATIONS && link.toId !in mainIds) {
                recapIds += link.toId
            }
        }

        // 3. Alternative versions: ALTERNATIVE edges from main chain (not main or recap)
        val alternativeIds = LinkedHashSet<Int>()
        validEdges.forEach { link ->
            if (link.relationType == "ALTERNATIVE") {
                if (link.fromId in mainIds && link.toId !in mainIds && link.toId !in recapIds) {
                    alternativeIds += link.toId
                } else if (link.toId in mainIds && link.fromId !in mainIds && link.fromId !in recapIds) {
                    alternativeIds += link.fromId
                }
            }
        }

        // 4. Side stories: SIDE_STORY, SPIN_OFF, PARENT, CONTAINS (and any attached sequels/OVAs)
        // reachable from mainIds without crossing ALTERNATIVE / SUMMARY / COMPILATION edges
        val sideAdjacency = HashMap<Int, MutableSet<Int>>()
        validEdges.forEach { link ->
            if (link.relationType in SIDE_TRAVERSABLE_RELATIONS) {
                sideAdjacency.getOrPut(link.fromId) { HashSet() }.add(link.toId)
                sideAdjacency.getOrPut(link.toId) { HashSet() }.add(link.fromId)
            }
        }
        val sideIds = LinkedHashSet<Int>()
        val sideQueue = ArrayDeque<Int>()
        val sideVisited = HashSet<Int>(mainIds)
        mainIds.forEach { sideQueue.add(it) }
        while (sideQueue.isNotEmpty()) {
            val curr = sideQueue.removeFirst()
            for (next in sideAdjacency[curr].orEmpty()) {
                if (next !in recapIds && next !in alternativeIds && sideVisited.add(next)) {
                    sideIds += next
                    sideQueue.add(next)
                }
            }
        }

        // Compute topological rank along directed PREQUEL/SEQUEL chain for deterministic tie-breaking
        val mainTopoRank = computeMainTopoRank(mainIds, validEdges, discoveredDtos)

        // Build chronological timeline interleaving main + side + recaps by startDate
        val timelineNodes = buildList {
            mainIds.mapNotNull { discoveredDtos[it] }.forEach { dto ->
                add(dto to WatchOrderKind.MAIN)
            }
            sideIds.mapNotNull { discoveredDtos[it] }.forEach { dto ->
                add(dto to WatchOrderKind.SIDE_STORY)
            }
            recapIds.mapNotNull { discoveredDtos[it] }.forEach { dto ->
                add(dto to WatchOrderKind.RECAP_SKIP)
            }
        }.sortedWith { (dtoA, kindA), (dtoB, kindB) ->
            val dateA = dateSortKey(dtoA)
            val dateB = dateSortKey(dtoB)
            when {
                dateA.first != dateB.first -> dateA.first.compareTo(dateB.first)
                dateA.second != dateB.second -> dateA.second.compareTo(dateB.second)
                dateA.third != dateB.third -> dateA.third.compareTo(dateB.third)
                kindA == WatchOrderKind.MAIN && kindB == WatchOrderKind.MAIN -> {
                    val rankA = mainTopoRank[dtoA.id] ?: Int.MAX_VALUE
                    val rankB = mainTopoRank[dtoB.id] ?: Int.MAX_VALUE
                    if (rankA != rankB) rankA.compareTo(rankB) else dtoA.id.compareTo(dtoB.id)
                }
                kindPriority(kindA) != kindPriority(kindB) ->
                    kindPriority(kindA).compareTo(kindPriority(kindB))
                else -> dtoA.id.compareTo(dtoB.id)
            }
        }.map { (dto, kind) ->
            dto.toNodeItem(kind = kind)
        }

        val alternativeNodes = alternativeIds
            .mapNotNull { discoveredDtos[it] }
            .sortedWith(
                compareBy<AniListMediaDto>(
                    { dateSortKey(it).first },
                    { dateSortKey(it).second },
                    { dateSortKey(it).third },
                    { it.id }
                )
            )
            .map { it.toNodeItem(kind = WatchOrderKind.SIDE_STORY) }

        return FranchiseWatchOrder(
            rootAnilistId = rootAniId,
            rootTitle = displayTitle(rootDto),
            rootAccentColor = AniListTextUtils.parseAniListColor(rootDto.coverImage?.color, rootDto.id),
            releaseTimeline = timelineNodes,
            storyTimeline = emptyList(),
            alternatives = alternativeNodes,
            isFromGuide = false
        )
    }

    private fun recordAllowedEdges(
        sourceDto: AniListMediaDto,
        outLinks: MutableList<RelationLink>
    ): List<AniListRelationEdgeDto> {
        val accepted = mutableListOf<AniListRelationEdgeDto>()
        for (edge in sourceDto.relations?.edges.orEmpty()) {
            val rel = edge.relationType?.uppercase()?.trim().orEmpty()
            val target = edge.node ?: continue
            if (rel in IGNORED_RELATIONS) continue
            if (!isAnimeType(target)) continue
            if (!contentFilter.isAllowed(target)) continue
            outLinks += RelationLink(fromId = sourceDto.id, relationType = rel, toId = target.id)
            accepted += edge
        }
        return accepted
    }

    private fun computeMainTopoRank(
        mainIds: Set<Int>,
        edges: List<RelationLink>,
        dtos: Map<Int, AniListMediaDto>
    ): Map<Int, Int> {
        val outgoing = HashMap<Int, MutableSet<Int>>()
        val inDegree = HashMap<Int, Int>().apply {
            mainIds.forEach { put(it, 0) }
        }
        edges.forEach { link ->
            if (link.fromId in mainIds && link.toId in mainIds) {
                val pair = when (link.relationType) {
                    "SEQUEL" -> link.fromId to link.toId
                    "PREQUEL" -> link.toId to link.fromId
                    else -> null
                }
                if (pair != null && pair.first != pair.second) {
                    if (outgoing.getOrPut(pair.first) { HashSet() }.add(pair.second)) {
                        inDegree[pair.second] = (inDegree[pair.second] ?: 0) + 1
                    }
                }
            }
        }

        val comparator = Comparator<Int> { a, b ->
            val ka = dtos[a]?.let(::dateSortKey) ?: Triple(Int.MAX_VALUE, Int.MAX_VALUE, Int.MAX_VALUE)
            val kb = dtos[b]?.let(::dateSortKey) ?: Triple(Int.MAX_VALUE, Int.MAX_VALUE, Int.MAX_VALUE)
            when {
                ka.first != kb.first -> ka.first.compareTo(kb.first)
                ka.second != kb.second -> ka.second.compareTo(kb.second)
                ka.third != kb.third -> ka.third.compareTo(kb.third)
                else -> a.compareTo(b)
            }
        }

        val ready = sortedSetOf(comparator)
        inDegree.filterValues { it == 0 }.keys.forEach { ready.add(it) }

        val rank = HashMap<Int, Int>()
        var nextRank = 0
        while (ready.isNotEmpty()) {
            val current = ready.first()
            ready.remove(current)
            rank[current] = nextRank++
            for (next in outgoing[current].orEmpty()) {
                val deg = (inDegree[next] ?: 0) - 1
                inDegree[next] = deg
                if (deg == 0) {
                    ready.add(next)
                }
            }
        }
        return rank
    }

    private fun resolveAniListId(animeId: String, sampleAnilistId: Int?): Int? {
        AniListRepository.coreSampleToAniListId[animeId]?.let { return it }
        if (sampleAnilistId != null && sampleAnilistId > 0) return sampleAnilistId
        return AniListRepository.extractAniListId(animeId)
    }

    private fun isAnimeType(dto: AniListMediaDto): Boolean {
        val raw = dto.type ?: return true
        return raw.equals("ANIME", ignoreCase = true)
    }

    private fun displayTitle(dto: AniListMediaDto): String {
        return dto.title?.english?.takeIf { it.isNotBlank() }
            ?: dto.title?.romaji?.takeIf { it.isNotBlank() }
            ?: "Anime #${dto.id}"
    }

    private fun dateSortKey(dto: AniListMediaDto): Triple<Int, Int, Int> {
        val year = dto.startDate?.year ?: dto.seasonYear ?: Int.MAX_VALUE
        val month = if (year == Int.MAX_VALUE) Int.MAX_VALUE else (dto.startDate?.month ?: 13)
        val day = if (year == Int.MAX_VALUE) Int.MAX_VALUE else (dto.startDate?.day ?: 32)
        return Triple(year, month, day)
    }

    private fun kindPriority(kind: WatchOrderKind): Int = when (kind) {
        WatchOrderKind.MAIN -> 0
        WatchOrderKind.SIDE_STORY -> 1
        WatchOrderKind.RECAP_SKIP -> 2
    }

    private fun AniListMediaDto.toNodeItem(
        kind: WatchOrderKind,
        note: String? = null
    ): WatchOrderNodeItem {
        val yearVal = startDate?.year ?: seasonYear
        val seasonText = AniListTextUtils.formatSeasonLabel(
            season = season,
            seasonYear = seasonYear,
            startYear = startDate?.year
        ).ifBlank { null }

        return WatchOrderNodeItem(
            anilistId = id,
            malId = idMal,
            canonicalAnimeId = AniListRepository.canonicalIdForAniList(id),
            title = displayTitle(this),
            format = AniListTextUtils.formatMediaFormat(format),
            episodesCount = episodes,
            status = AniListTextUtils.formatMediaStatus(status).ifBlank { null },
            year = yearVal,
            month = startDate?.month,
            day = startDate?.day,
            seasonLabel = seasonText,
            coverImageUrl = coverImage?.extraLarge ?: coverImage?.large,
            accentColor = AniListTextUtils.parseAniListColor(coverImage?.color, id),
            kind = kind,
            note = note
        )
    }

    private data class RelationLink(
        val fromId: Int,
        val relationType: String,
        val toId: Int
    )

    companion object {
        const val MAX_NODES = 60
        const val MAX_LEVELS = 6

        private val IGNORED_RELATIONS = setOf("CHARACTER", "OTHER", "SOURCE", "ADAPTATION")
        private val NON_EXPANDABLE_RELATIONS = setOf("SUMMARY", "COMPILATION", "ALTERNATIVE")
        private val MAIN_CHAIN_RELATIONS = setOf("PREQUEL", "SEQUEL")
        private val RECAP_RELATIONS = setOf("SUMMARY", "COMPILATION")
        private val SIDE_TRAVERSABLE_RELATIONS = setOf(
            "PREQUEL",
            "SEQUEL",
            "SIDE_STORY",
            "SPIN_OFF",
            "PARENT",
            "CONTAINS"
        )
    }
}
