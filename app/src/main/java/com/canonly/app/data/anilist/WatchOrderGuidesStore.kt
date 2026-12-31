package com.canonly.app.data.anilist

import android.content.Context
import com.canonly.app.model.WatchOrderKind
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class WatchOrderGuidesRootDto(
    val guides: List<WatchOrderGuideDto> = emptyList()
)

@Serializable
data class WatchOrderGuideDto(
    val id: String = "",
    val title: String = "",
    val matchIds: List<Int> = emptyList(),
    val release: List<WatchOrderGuideItemDto> = emptyList(),
    val story: List<WatchOrderGuideItemDto> = emptyList(),
    /** True when a new viewer should follow `story`, not the release order. */
    val storyIsBestOrder: Boolean = false
)

@Serializable
data class WatchOrderGuideItemDto(
    val anilistId: Int,
    val group: String = "main",
    val note: String? = null
)

data class WatchOrderGuideStepSpec(
    val anilistId: Int,
    val kind: WatchOrderKind,
    val note: String? = null
)

data class WatchOrderGuideSpec(
    val id: String,
    val title: String,
    val matchIds: Set<Int>,
    val release: List<WatchOrderGuideStepSpec>,
    val story: List<WatchOrderGuideStepSpec>,
    val storyIsBestOrder: Boolean = false
) {
    val allAniListIds: List<Int>
        get() = (release.map { it.anilistId } + story.map { it.anilistId }).distinct()
}

/**
 * Loads bundled hand-made watch order guides from `assets/watch_order_guides.json`.
 * When a franchise matches any entry in a guide, its custom order overrides automatic sorting.
 */
class WatchOrderGuidesStore(
    private val guides: List<WatchOrderGuideSpec>
) {
    private val guideByAniListId: Map<Int, WatchOrderGuideSpec> = buildMap {
        guides.forEach { guide ->
            guide.matchIds.forEach { id -> put(id, guide) }
            guide.release.forEach { step -> put(step.anilistId, guide) }
            guide.story.forEach { step -> put(step.anilistId, guide) }
        }
    }

    fun findGuideFor(anilistId: Int): WatchOrderGuideSpec? = guideByAniListId[anilistId]

    fun guideCount(): Int = guides.size

    companion object {
        private const val ASSET_FILE_NAME = "watch_order_guides.json"
        private val json = Json { ignoreUnknownKeys = true }

        fun fromContext(context: Context): WatchOrderGuidesStore {
            val raw = runCatching {
                context.assets.open(ASSET_FILE_NAME).bufferedReader().use { it.readText() }
            }.getOrNull()
            return if (raw != null) fromJson(raw) else createDefault()
        }

        fun createDefault(): WatchOrderGuidesStore {
            val stream = WatchOrderGuidesStore::class.java.classLoader
                ?.getResourceAsStream(ASSET_FILE_NAME)
            if (stream != null) {
                val raw = stream.bufferedReader().use { it.readText() }
                return fromJson(raw)
            }
            val candidatePaths = listOf(
                "src/main/assets/$ASSET_FILE_NAME",
                "app/src/main/assets/$ASSET_FILE_NAME"
            )
            for (path in candidatePaths) {
                val file = File(path)
                if (file.isFile) {
                    return fromJson(file.readText())
                }
            }
            return WatchOrderGuidesStore(emptyList())
        }

        fun fromJson(rawJson: String): WatchOrderGuidesStore {
            if (rawJson.isBlank()) return WatchOrderGuidesStore(emptyList())
            val root = runCatching {
                json.decodeFromString<WatchOrderGuidesRootDto>(rawJson)
            }.getOrElse {
                val listFallback = runCatching {
                    json.decodeFromString<List<WatchOrderGuideDto>>(rawJson)
                }.getOrElse { emptyList() }
                WatchOrderGuidesRootDto(guides = listFallback)
            }

            val parsed = root.guides.mapNotNull { dto ->
                val releaseSteps = dto.release.mapNotNull { it.toSpecOrNull() }
                val storySteps = dto.story.mapNotNull { it.toSpecOrNull() }
                if (releaseSteps.isEmpty() && storySteps.isEmpty()) {
                    null
                } else {
                    WatchOrderGuideSpec(
                        id = dto.id.ifBlank { dto.title.lowercase().replace(" ", "_") },
                        title = dto.title,
                        matchIds = dto.matchIds.filter { it > 0 }.toSet(),
                        release = releaseSteps,
                        story = storySteps,
                        storyIsBestOrder = dto.storyIsBestOrder && storySteps.isNotEmpty()
                    )
                }
            }
            return WatchOrderGuidesStore(parsed)
        }

        private fun WatchOrderGuideItemDto.toSpecOrNull(): WatchOrderGuideStepSpec? {
            if (anilistId <= 0) return null
            val kind = when (group.trim().lowercase()) {
                "main" -> WatchOrderKind.MAIN
                "side", "side_story", "sidestory" -> WatchOrderKind.SIDE_STORY
                "recap", "recap_skip", "summary", "compilation", "skip" -> WatchOrderKind.RECAP_SKIP
                else -> WatchOrderKind.MAIN
            }
            return WatchOrderGuideStepSpec(
                anilistId = anilistId,
                kind = kind,
                note = note?.trim()?.takeIf { it.isNotEmpty() }
            )
        }
    }
}
