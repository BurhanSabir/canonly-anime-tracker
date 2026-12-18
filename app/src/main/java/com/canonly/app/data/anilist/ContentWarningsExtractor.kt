package com.canonly.app.data.anilist

object ContentWarningsExtractor {
    const val MIN_WARNING_RANK = 60

    val ALLOWED_WARNING_TAGS: List<String> = listOf(
        "Gore",
        "Torture",
        "Suicide",
        "Self-Harm",
        "Sexual Abuse",
        "Cannibalism",
        "Body Horror"
    )

    private val canonicalByLowercase: Map<String, String> =
        ALLOWED_WARNING_TAGS.associateBy { it.lowercase() }

    fun extract(tags: List<AniListTagDto>): List<String> {
        if (tags.isEmpty()) return emptyList()
        val matched = LinkedHashSet<String>()
        tags.forEach { tag ->
            if (tag.isMediaSpoiler == true) return@forEach
            val rank = tag.rank ?: 0
            if (rank < MIN_WARNING_RANK) return@forEach
            val canonical = canonicalByLowercase[tag.name.trim().lowercase()] ?: return@forEach
            matched += canonical
        }
        return ALLOWED_WARNING_TAGS.filter { it in matched }
    }
}
