package com.canonly.app.data

/**
 * Popular anime names used to complete a half-typed search ("narut" -> "Naruto").
 * AniList matches whole words, so an unfinished word can return nothing.
 */
internal object SearchTitleHints {
    private const val MIN_QUERY_LENGTH = 2

    private val titles = listOf(
        "Naruto", "Naruto Shippuden", "Boruto", "One Piece", "Bleach", "Dragon Ball", "Dragon Ball Z",
        "Dragon Ball Super", "Hunter x Hunter", "Attack on Titan", "Shingeki no Kyojin",
        "Fullmetal Alchemist", "Jujutsu Kaisen", "Demon Slayer", "Kimetsu no Yaiba", "My Hero Academia",
        "Boku no Hero Academia", "Death Note", "One Punch Man", "Chainsaw Man", "Spy x Family",
        "Tokyo Ghoul", "Tokyo Revengers", "Black Clover", "Fairy Tail", "Haikyuu", "Blue Lock",
        "Kuroko no Basket", "Slam Dunk", "Vinland Saga", "Frieren", "Sousou no Frieren", "Solo Leveling",
        "Mob Psycho 100", "Code Geass", "Steins Gate", "Cowboy Bebop", "Samurai Champloo",
        "Neon Genesis Evangelion", "Gintama", "JoJo's Bizarre Adventure", "Berserk", "Monster",
        "Parasyte", "Kiseijuu", "Dr. Stone", "Fire Force", "Soul Eater", "Blue Exorcist",
        "The Promised Neverland", "Yakusoku no Neverland", "Made in Abyss", "Re:Zero",
        "Sword Art Online", "Overlord", "Mushoku Tensei", "That Time I Got Reincarnated as a Slime",
        "Tensei Shitara Slime", "The Rising of the Shield Hero", "KonoSuba", "No Game No Life",
        "Log Horizon", "Erased", "Your Lie in April", "Your Name", "Kimi no Na wa", "A Silent Voice",
        "Koe no Katachi", "Weathering with You", "Suzume", "Spirited Away", "Howl's Moving Castle",
        "Princess Mononoke", "Grave of the Fireflies", "Clannad", "Angel Beats", "Anohana", "Violet Evergarden",
        "Toradora", "Horimiya", "Kaguya-sama: Love is War", "Fruits Basket", "Ouran High School Host Club",
        "Assassination Classroom", "Ansatsu Kyoushitsu", "Classroom of the Elite", "Psycho-Pass",
        "Ghost in the Shell", "Akira", "Trigun", "Hellsing", "Black Lagoon", "Dororo", "Inuyasha",
        "Yu Yu Hakusho", "Rurouni Kenshin", "Yu-Gi-Oh", "Pokemon", "Digimon", "Beyblade", "Detective Conan",
        "Case Closed", "Doraemon", "Captain Tsubasa", "Hajime no Ippo", "Baki", "Kengan Ashura",
        "Megalo Box", "Initial D", "Great Teacher Onizuka", "Saiki K", "Nichijou", "Barakamon",
        "Mushishi", "Natsume's Book of Friends", "Bungo Stray Dogs", "Noragami", "Seven Deadly Sins",
        "Nanatsu no Taizai", "Akame ga Kill", "Fate/Zero", "Fate/stay night", "Gurren Lagann",
        "Kill la Kill", "Cyberpunk: Edgerunners", "Oshi no Ko", "Dandadan", "Kaiju No. 8", "Hell's Paradise",
        "Jigokuraku", "Mashle", "Sakamoto Days", "Wind Breaker", "The Apothecary Diaries",
        "Kusuriya no Hitorigoto", "Delicious in Dungeon", "Dungeon Meshi", "Bocchi the Rock",
        "Black Butler", "Moriarty the Patriot", "Eighty-Six", "Gundam", "Magi", "Shaman King",
        "D.Gray-man", "Katekyo Hitman Reborn", "World Trigger", "The God of High School", "Tower of God",
        "Ranking of Kings", "Ousama Ranking", "To Your Eternity", "Summer Time Rendering", "Link Click"
    )

    /** Best full title that the typed text is the start of, or null when none fits. */
    fun complete(query: String): String? {
        val typed = normalize(query)
        if (typed.length < MIN_QUERY_LENGTH) return null
        return titles.firstOrNull { normalize(it).startsWith(typed) }
            ?: titles.firstOrNull { title -> normalize(title).contains(" $typed") }
    }

    /** True when the typed text appears at the start of any word in one of the titles. */
    fun matchesWordStart(query: String, title: String): Boolean {
        val typed = normalize(query)
        return typed.isNotEmpty() && " ${normalize(title)}".contains(" $typed")
    }

    /**
     * Best known first within three groups: the exact name, names with a word that starts like the
     * typed text, and the rest (AniList also finds other names, such as "AOT").
     */
    fun <T> bestFirst(query: String, items: List<T>, popularityOf: (T) -> Int, titlesOf: (T) -> List<String>): List<T> {
        val typed = normalize(query)
        if (typed.isEmpty()) return items
        val meant = listOfNotNull(typed, complete(query)?.let(::normalize))
        return items.sortedWith(
            compareBy<T> { item ->
                val titles = titlesOf(item)
                when {
                    titles.any { normalize(it) == typed } -> 0
                    titles.any { title -> meant.any { matchesWordStart(it, title) } } -> 1
                    else -> 2
                }
            }.thenByDescending(popularityOf)
        )
    }

    internal fun normalize(text: String): String =
        text.lowercase()
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
            .trim()
}
