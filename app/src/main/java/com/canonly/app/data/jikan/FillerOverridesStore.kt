package com.canonly.app.data.jikan

import android.content.Context
import com.canonly.app.model.Episode
import com.canonly.app.model.EpisodeType
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Two bundled lists, both keyed by `anilistId -> episodeNumber -> canon/filler/recap`:
 *
 * - `assets/filler_overrides.json` is a copy of the live marks for six well-known shows. It is only
 *   a backup for when the live guide has not loaded. Live marks always win over it.
 * - `assets/filler_corrections.json` holds the few marks where a second source shows that the live
 *   one is wrong. Only these win over live data, so keep the list short.
 */
class FillerOverridesStore(
    private val overridesByAnime: Map<Int, Map<Int, EpisodeType>>,
    private val correctionsByAnime: Map<Int, Map<Int, EpisodeType>> = emptyMap()
) {
    fun hasCorrectionsFor(anilistId: Int): Boolean = anilistId in correctionsByAnime

    fun overridesFor(anilistId: Int): Map<Int, EpisodeType> = overridesByAnime[anilistId].orEmpty()

    /** Live [episodes] with the few known mistakes fixed. */
    fun applyCorrections(anilistId: Int, episodes: List<Episode>): List<Episode> {
        val corrections = correctionsByAnime[anilistId] ?: return episodes
        return episodes.map { ep ->
            val type = corrections[ep.number]
            if (type != null && type != ep.type) ep.copy(type = type) else ep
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
        private const val BACKUP_FILE_NAME = "filler_overrides.json"
        private const val CORRECTIONS_FILE_NAME = "filler_corrections.json"
        private val json = Json { ignoreUnknownKeys = true }

        fun fromContext(context: Context): FillerOverridesStore {
            fun read(name: String): String? = runCatching {
                context.assets.open(name).bufferedReader().use { it.readText() }
            }.getOrNull()
            val backup = read(BACKUP_FILE_NAME) ?: return createDefault()
            return FillerOverridesStore(parse(backup), parse(read(CORRECTIONS_FILE_NAME).orEmpty()))
        }

        fun createDefault(): FillerOverridesStore = FillerOverridesStore(
            overridesByAnime = parse(readWithoutContext(BACKUP_FILE_NAME)),
            correctionsByAnime = parse(readWithoutContext(CORRECTIONS_FILE_NAME))
        )

        /** For unit tests, which have no Android assets. */
        private fun readWithoutContext(name: String): String {
            FillerOverridesStore::class.java.classLoader?.getResourceAsStream(name)?.let { stream ->
                return stream.bufferedReader().use { it.readText() }
            }
            return listOf("src/main/assets/$name", "app/src/main/assets/$name")
                .map(::File)
                .firstOrNull { it.isFile }
                ?.readText()
                .orEmpty()
        }

        private fun parse(rawJson: String): Map<Int, Map<Int, EpisodeType>> {
            if (rawJson.isBlank()) return emptyMap()
            val parsed = runCatching {
                json.decodeFromString<Map<String, Map<String, String>>>(rawJson)
            }.getOrElse { emptyMap() }

            return buildMap {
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
        }
    }
}
