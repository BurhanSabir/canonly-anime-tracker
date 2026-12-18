package com.canonly.app.data.jikan

import android.content.Context
import com.canonly.app.model.Episode
import com.canonly.app.model.EpisodeType
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Loads bundled hand-checked episode overrides (`assets/filler_overrides.json`) keyed by
 * `anilistId -> episodeNumber -> canon/filler/recap`. Overrides always win over Jikan data.
 */
class FillerOverridesStore(
    private val overridesByAnime: Map<Int, Map<Int, EpisodeType>>
) {
    fun hasOverrideAnime(anilistId: Int): Boolean = anilistId in overridesByAnime

    fun overridesFor(anilistId: Int): Map<Int, EpisodeType> = overridesByAnime[anilistId].orEmpty()

    fun applyOverrides(anilistId: Int, episodes: List<Episode>): List<Episode> {
        val overrides = overridesByAnime[anilistId] ?: return episodes
        if (overrides.isEmpty() || episodes.isEmpty()) return episodes
        return episodes.map { ep ->
            val overrideType = overrides[ep.number]
            if (overrideType != null && overrideType != ep.type) {
                ep.copy(type = overrideType)
            } else {
                ep
            }
        }
    }

    fun buildFallbackEpisodes(
        anilistId: Int,
        totalEpisodes: Int,
        titlePrefix: String = "Episode",
        durationMinutes: Int = 23
    ): List<Episode> {
        if (totalEpisodes <= 0) return emptyList()
        val overrides = overridesByAnime[anilistId].orEmpty()
        return (1..totalEpisodes).map { epNum ->
            Episode(
                number = epNum,
                title = "$titlePrefix #$epNum",
                durationMinutes = durationMinutes,
                type = overrides[epNum] ?: EpisodeType.CANON,
                isWatched = false
            )
        }
    }

    companion object {
        private const val ASSET_FILE_NAME = "filler_overrides.json"
        private val json = Json { ignoreUnknownKeys = true }

        fun fromContext(context: Context): FillerOverridesStore {
            val raw = runCatching {
                context.assets.open(ASSET_FILE_NAME).bufferedReader().use { it.readText() }
            }.getOrNull()
            return if (raw != null) fromJson(raw) else createDefault()
        }

        fun createDefault(): FillerOverridesStore {
            val stream = FillerOverridesStore::class.java.classLoader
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
            return FillerOverridesStore(emptyMap())
        }

        fun fromJson(rawJson: String): FillerOverridesStore {
            if (rawJson.isBlank()) return FillerOverridesStore(emptyMap())
            val parsed = runCatching {
                json.decodeFromString<Map<String, Map<String, String>>>(rawJson)
            }.getOrElse { emptyMap() }

            val mapped = buildMap<Int, Map<Int, EpisodeType>> {
                parsed.forEach { (aniIdRaw, epMapRaw) ->
                    val aniId = aniIdRaw.toIntOrNull() ?: return@forEach
                    val epMap = buildMap<Int, EpisodeType> {
                        epMapRaw.forEach { (epNumRaw, typeRaw) ->
                            val epNum = epNumRaw.toIntOrNull() ?: return@forEach
                            val epType = when (typeRaw.trim().lowercase()) {
                                "filler" -> EpisodeType.FILLER
                                "recap" -> EpisodeType.RECAP
                                "canon" -> EpisodeType.CANON
                                else -> null
                            } ?: return@forEach
                            put(epNum, epType)
                        }
                    }
                    put(aniId, epMap)
                }
            }
            return FillerOverridesStore(mapped)
        }
    }
}
