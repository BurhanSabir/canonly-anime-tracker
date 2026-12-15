package com.example.data

import com.example.model.AiringDay
import com.example.model.AiringEntry
import com.example.model.Anime
import com.example.model.AppPreferences
import com.example.model.BotFillerEmbed
import com.example.model.BotMessage
import com.example.model.BotRecommendation
import com.example.model.BotSender
import com.example.model.Episode
import com.example.model.EpisodeType
import com.example.model.WatchOrderEntry
import com.example.model.WatchOrderKind
import com.example.model.WatchStatus
import com.example.ui.theme.AnimeAccentColors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class SampleAnimeRepository(
    private val contentFilter: ContentFilter = ContentFilter(),
    private val preferencesStore: AppPreferencesStore? = null
) : AnimeRepository {

    private val repoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val prefsMutex = Mutex()
    private var hasLocalPrefMutation = false

    private val rawSeedCatalog: List<Anime> = buildSeedCatalog()

    private val _preferences = MutableStateFlow(AppPreferences())
    override val preferences: StateFlow<AppPreferences> = _preferences.asStateFlow()

    private val _animeCatalog = MutableStateFlow(
        contentFilter.filterAnimeList(rawSeedCatalog)
    )
    override val animeCatalog: StateFlow<List<Anime>> = _animeCatalog.asStateFlow()

    private val _airingWeek = MutableStateFlow(buildInitialAiringWeek())
    override val airingWeek: StateFlow<List<AiringDay>> = _airingWeek.asStateFlow()

    private val _botMessages = MutableStateFlow(buildInitialBotMessages())
    override val botMessages: StateFlow<List<BotMessage>> = _botMessages.asStateFlow()

    private val _botQuestionsRemaining = MutableStateFlow(3)
    override val botQuestionsRemaining: StateFlow<Int> = _botQuestionsRemaining.asStateFlow()

    init {
        if (preferencesStore != null) {
            repoScope.launch {
                val stored = preferencesStore.preferencesFlow.first()
                prefsMutex.withLock {
                    if (!hasLocalPrefMutation) {
                        _preferences.value = stored
                    }
                }
            }
        }
    }

    override fun observeAnime(animeId: String): Flow<Anime?> {
        return animeCatalog.map { list -> list.firstOrNull { it.id == animeId } }
    }

    override fun toggleNightMode() {
        updateAndPersistPreferences { it.copy(isNightMode = !it.isNightMode) }
    }

    override fun toggleSkipFiller() {
        updateAndPersistPreferences { it.copy(skipFillerEnabled = !it.skipFillerEnabled) }
    }

    override fun toggleHideEpisodeTitles() {
        updateAndPersistPreferences { it.copy(hideEpisodeTitles = !it.hideEpisodeTitles) }
    }

    private fun updateAndPersistPreferences(transform: (AppPreferences) -> AppPreferences) {
        var latest = _preferences.value
        _preferences.update { current ->
            latest = transform(current)
            latest
        }
        hasLocalPrefMutation = true
        if (preferencesStore != null) {
            repoScope.launch {
                prefsMutex.withLock {
                    preferencesStore.save(_preferences.value)
                }
            }
        }
    }

    override fun toggleEpisodeWatched(animeId: String, episodeNumber: Int) {
        updateCatalog { list ->
            list.map { anime ->
                if (anime.id != animeId) {
                    anime
                } else {
                    val updatedEps = anime.episodes.map { ep ->
                        if (ep.number == episodeNumber) ep.copy(isWatched = !ep.isWatched) else ep
                    }
                    val allCanonWatched = updatedEps
                        .filter { it.type == EpisodeType.CANON }
                        .all { it.isWatched }
                    val newStatus = when {
                        allCanonWatched && updatedEps.isNotEmpty() -> WatchStatus.COMPLETED
                        updatedEps.any { it.isWatched } && anime.watchStatus == WatchStatus.NONE -> WatchStatus.WATCHING
                        else -> anime.watchStatus
                    }
                    anime.copy(episodes = updatedEps, watchStatus = newStatus)
                }
            }
        }
    }

    override fun markNextEpisodeWatched(animeId: String) {
        val current = _animeCatalog.value.firstOrNull { it.id == animeId } ?: return
        val nextEp = if (_preferences.value.skipFillerEnabled) {
            current.nextCanonEpisode ?: current.nextAnyEpisode
        } else {
            current.nextAnyEpisode
        } ?: return

        toggleEpisodeWatched(animeId, nextEp.number)
    }

    override fun cycleWatchStatus(animeId: String) {
        updateCatalog { list ->
            list.map { anime ->
                if (anime.id != animeId) {
                    anime
                } else {
                    val nextStatus = when (anime.watchStatus) {
                        WatchStatus.WATCHING -> WatchStatus.PLAN_TO_WATCH
                        WatchStatus.PLAN_TO_WATCH -> WatchStatus.COMPLETED
                        WatchStatus.COMPLETED -> WatchStatus.NONE
                        WatchStatus.NONE -> WatchStatus.WATCHING
                    }
                    anime.copy(watchStatus = nextStatus)
                }
            }
        }
    }

    override fun addToWatchList(animeId: String) {
        updateCatalog { list ->
            list.map { anime ->
                if (anime.id == animeId && anime.watchStatus == WatchStatus.NONE) {
                    anime.copy(watchStatus = WatchStatus.PLAN_TO_WATCH)
                } else {
                    anime
                }
            }
        }
    }

    override fun toggleWatchOrderStep(animeId: String, stepId: String) {
        updateCatalog { list ->
            list.map { anime ->
                if (anime.id != animeId) {
                    anime
                } else {
                    val toggled = anime.watchOrder.map { step ->
                        if (step.id == stepId) {
                            step.copy(isCompleted = !step.isCompleted, isCurrent = false)
                        } else {
                            step
                        }
                    }
                    val firstIncompleteMain = toggled.firstOrNull {
                        !it.isCompleted && it.kind == WatchOrderKind.MAIN
                    } ?: toggled.firstOrNull { !it.isCompleted && it.kind != WatchOrderKind.RECAP_SKIP }
                    val normalized = toggled.map { step ->
                        step.copy(isCurrent = step.id == firstIncompleteMain?.id)
                    }
                    anime.copy(watchOrder = normalized)
                }
            }
        }
    }

    override fun advanceWatchOrder(animeId: String) {
        val anime = _animeCatalog.value.firstOrNull { it.id == animeId } ?: return
        val currentStep = anime.watchOrder.firstOrNull { it.isCurrent }
            ?: anime.watchOrder.firstOrNull { !it.isCompleted && it.kind != WatchOrderKind.RECAP_SKIP }
            ?: return
        toggleWatchOrderStep(animeId, currentStep.id)
    }

    override fun toggleAiringReminder(entryId: String) {
        _airingWeek.update { days ->
            days.map { day ->
                day.copy(
                    entries = day.entries.map { entry ->
                        if (entry.id == entryId) {
                            entry.copy(reminderEnabled = !entry.reminderEnabled)
                        } else {
                            entry
                        }
                    }
                )
            }
        }
    }

    override fun askAnimeBot(question: String) {
        val trimmed = question.trim()
        if (trimmed.isEmpty()) return

        val userMsg = BotMessage(
            id = "user_${System.currentTimeMillis()}",
            sender = BotSender.USER,
            text = trimmed
        )
        val replyMsg = generateSampleGuideReply(trimmed)

        _botMessages.update { it + userMsg + replyMsg }
        _botQuestionsRemaining.update { remaining -> (remaining - 1).coerceAtLeast(0) }
    }

    private fun updateCatalog(transform: (List<Anime>) -> List<Anime>) {
        _animeCatalog.update { current ->
            contentFilter.filterAnimeList(transform(current))
        }
    }

    private fun generateSampleGuideReply(question: String): BotMessage {
        val q = question.lowercase()
        val id = "bot_${System.currentTimeMillis()}"
        return when {
            "naruto" in q -> BotMessage(
                id = id,
                sender = BotSender.BOT,
                text = "Naruto has 91 skippable filler/recap episodes out of 220. Watch through Ep 135, skip 136–141, watch Ep 142, skip 143–219, then finish on Ep 220 before Shippuden.",
                fillerEmbed = BotFillerEmbed(
                    animeId = "naruto",
                    title = "Source: Naruto filler guide",
                    accentColor = AnimeAccentColors.Naruto
                )
            )
            "one piece" in q -> BotMessage(
                id = id,
                sender = BotSender.BOT,
                text = "One Piece has around 95 filler and recap episodes across 1,122 episodes. Major skippable arcs include Warship Island (54–61), Post-Alabasta (131–143), and Silver Mine (747–750). Tip: keep G-8 (196–206) if you enjoy crew comedy!",
                fillerEmbed = BotFillerEmbed(
                    animeId = "one_piece",
                    title = "Source: One Piece filler guide",
                    accentColor = AnimeAccentColors.OnePiece
                )
            )
            "hunter" in q || "hxh" in q -> BotMessage(
                id = id,
                sender = BotSender.BOT,
                text = "Hunter x Hunter (2011) is almost 100% canon—only Episodes 13 and 26 are recaps. Your Chimera Ant run from Ep 76 onward has zero filler ahead.",
                fillerEmbed = BotFillerEmbed(
                    animeId = "hunter_x_hunter",
                    title = "Source: Hunter x Hunter guide",
                    accentColor = AnimeAccentColors.HunterXHunter
                )
            )
            "titan" in q || "aot" in q -> BotMessage(
                id = id,
                sender = BotSender.BOT,
                text = "Follow Attack on Titan strictly in 7 main parts: Season 1 → Season 2 → Season 3 Part 1 & 2 → The Final Season Part 1 & 2 → The Final Chapters (2 specials). Recap movies can be skipped.",
                fillerEmbed = BotFillerEmbed(
                    animeId = "attack_on_titan",
                    title = "Source: Attack on Titan guide",
                    accentColor = AnimeAccentColors.AttackOnTitan
                )
            )
            "fullmetal" in q || "fma" in q -> BotMessage(
                id = id,
                sender = BotSender.BOT,
                text = "FMA: Brotherhood is 64 episodes total—only Episode 1 (anime-original opener) and Episode 27 (recap) are non-manga. Fans who finished it also love these:",
                recommendations = listOf(
                    BotRecommendation("hunter_x_hunter", "Hunter x Hunter", "H×H", AnimeAccentColors.HunterXHunter),
                    BotRecommendation("vinland_saga", "Vinland Saga", "VIN", AnimeAccentColors.VinlandSaga)
                )
            )
            "jujutsu" in q || "jjk" in q -> BotMessage(
                id = id,
                sender = BotSender.BOT,
                text = "Watch Jujutsu Kaisen Season 1 (24 eps), then the JJK 0 prequel movie, followed by Season 2 (Hidden Inventory + Shibuya Incident). Zero filler episodes!",
                fillerEmbed = BotFillerEmbed(
                    animeId = "jujutsu_kaisen",
                    title = "Source: Jujutsu Kaisen guide",
                    accentColor = AnimeAccentColors.JujutsuKaisen
                )
            )
            "fate" in q -> BotMessage(
                id = id,
                sender = BotSender.BOT,
                text = "From Canonly's Fate guide: start with Unlimited Blade Works (TV), then Heaven's Feel movie trilogy, then Fate/Zero as a prequel. Spin-offs can be watched anytime after."
            )
            "bleach" in q -> BotMessage(
                id = id,
                sender = BotSender.BOT,
                text = "Bleach has 163 filler episodes out of 366 (~45%). Skip the Bount arc (64–108), New Captain arc (168–189), Zanpakuto Rebellion (230–265), and Invading Army (317–342) to save 62 hours."
            )
            "next season" in q || "date" in q || "airing" in q -> BotMessage(
                id = id,
                sender = BotSender.BOT,
                text = "This week's sample airing highlights: Jujutsu Kaisen airs Friday, One Piece airs Saturday, and Frieren: Beyond Journey's End, Haikyuu!!, and Dragon Ball Super: Beerus air Sunday."
            )
            else -> BotMessage(
                id = id,
                sender = BotSender.BOT,
                text = "Sample guide lookup: I can answer filler counts, skip ranges, and watch order for Naruto, One Piece, Hunter x Hunter, Attack on Titan, FMA: Brotherhood, and Jujutsu Kaisen. Try asking about one of those!",
                recommendations = listOf(
                    BotRecommendation("jujutsu_kaisen", "Jujutsu Kaisen", "JJK", AnimeAccentColors.JujutsuKaisen),
                    BotRecommendation("steins_gate", "Steins;Gate", "S;G", AnimeAccentColors.SteinsGate)
                )
            )
        }
    }

    private fun buildInitialBotMessages(): List<BotMessage> = listOf(
        BotMessage(
            id = "m1",
            sender = BotSender.USER,
            text = "Do I really need to watch Naruto filler?"
        ),
        BotMessage(
            id = "m2",
            sender = BotSender.BOT,
            text = "No. 91 of the 220 episodes are filler or recap. Skip 136–141 and 143–219: watch Ep 142, jump to Ep 220, then start Shippuden.",
            fillerEmbed = BotFillerEmbed(
                animeId = "naruto",
                title = "Source: Naruto filler guide",
                accentColor = AnimeAccentColors.Naruto
            )
        ),
        BotMessage(
            id = "m3",
            sender = BotSender.USER,
            text = "What should I watch after Attack on Titan?"
        ),
        BotMessage(
            id = "m4",
            sender = BotSender.BOT,
            text = "Fans who finished it often pick these. Rate a few shows and my picks get sharper.",
            recommendations = listOf(
                BotRecommendation("vinland_saga", "Vinland Saga", "VIN", AnimeAccentColors.VinlandSaga),
                BotRecommendation("fma_brotherhood", "FMA: Brotherhood", "FMAB", AnimeAccentColors.FullmetalAlchemist)
            )
        )
    )

    private fun buildInitialAiringWeek(): List<AiringDay> = listOf(
        AiringDay("mon", "Mon", "Monday", "7", isToday = false, entries = emptyList()),
        AiringDay("tue", "Today", "Tuesday", "8", isToday = true, entries = emptyList()),
        AiringDay("wed", "Wed", "Wednesday", "9", isToday = false, entries = emptyList()),
        AiringDay("thu", "Thu", "Thursday", "10", isToday = false, entries = emptyList()),
        AiringDay(
            id = "fri",
            shortDay = "Fri",
            fullDay = "Friday",
            dateNumber = "11",
            entries = listOf(
                AiringEntry(
                    id = "air_fri_1",
                    animeId = "jujutsu_kaisen",
                    title = "Jujutsu Kaisen",
                    monogram = "JJK",
                    accentColor = AnimeAccentColors.JujutsuKaisen,
                    episodeNote = "New episode · Friday",
                    reminderEnabled = true
                )
            )
        ),
        AiringDay(
            id = "sat",
            shortDay = "Sat",
            fullDay = "Saturday",
            dateNumber = "12",
            entries = listOf(
                AiringEntry(
                    id = "air_sat_1",
                    animeId = "one_piece",
                    title = "One Piece",
                    monogram = "OP",
                    accentColor = AnimeAccentColors.OnePiece,
                    episodeNote = "New episode · Saturday",
                    reminderEnabled = false
                )
            )
        ),
        AiringDay(
            id = "sun",
            shortDay = "Sun",
            fullDay = "Sunday",
            dateNumber = "13",
            entries = listOf(
                AiringEntry(
                    id = "air_sun_1",
                    animeId = "frieren",
                    title = "Frieren: Beyond Journey's End",
                    monogram = "FRIEREN",
                    accentColor = AnimeAccentColors.Frieren,
                    episodeNote = "New episode · Sunday",
                    reminderEnabled = true
                ),
                AiringEntry(
                    id = "air_sun_2",
                    animeId = "haikyuu",
                    title = "Haikyuu!!",
                    monogram = "HAIKYU",
                    accentColor = AnimeAccentColors.Haikyuu,
                    episodeNote = "New episode · Sunday",
                    reminderEnabled = true
                ),
                AiringEntry(
                    id = "air_sun_3",
                    animeId = "dbs_beerus",
                    title = "Dragon Ball Super: Beerus",
                    monogram = "DB SUPER",
                    accentColor = AnimeAccentColors.DragonBallSuper,
                    episodeNote = "New episode · Sunday",
                    reminderEnabled = false
                )
            )
        )
    )

    companion object {
        fun buildSeedCatalog(): List<Anime> {
            // 1. Hunter x Hunter (2011) — Featured "Up Next" Hero
            val hxhRecap = setOf(13, 26)
            val hxhEpisodes = (1..148).map { ep ->
                Episode(
                    number = ep,
                    title = "Hunter Dispatch #$ep",
                    type = if (ep in hxhRecap) EpisodeType.RECAP else EpisodeType.CANON,
                    isWatched = ep <= 75
                )
            }
            val hxhOrder = listOf(
                WatchOrderEntry("hxh_1", 1, "Hunter Exam & Heavens Arena", "TV · Episodes 1–36", WatchOrderKind.MAIN, isCompleted = true),
                WatchOrderEntry("hxh_2", 2, "Yorknew City Arc", "TV · Episodes 37–58", WatchOrderKind.MAIN, isCompleted = true),
                WatchOrderEntry("hxh_3", 3, "Greed Island Arc", "TV · Episodes 59–75", WatchOrderKind.MAIN, isCompleted = true),
                WatchOrderEntry("hxh_4", 4, "Chimera Ant Arc", "TV · Episodes 76–136 · you are here", WatchOrderKind.MAIN, isCurrent = true),
                WatchOrderEntry("hxh_5", 5, "13th Chairman Election Arc", "TV · Episodes 137–148", WatchOrderKind.MAIN),
                WatchOrderEntry("hxh_s1", 6, "Phantom Rouge & The Last Mission", "Non-canon films · optional", WatchOrderKind.SIDE_STORY),
                WatchOrderEntry("hxh_r1", 7, "Recap Episodes (13 & 26)", "Summary clips", WatchOrderKind.RECAP_SKIP)
            )

            // 2. Naruto (2002) — 220 eps: 129 Canon, 91 Filler/Recap -> 35 hrs saved
            val narutoFillerRanges = listOf(
                26..26, // Recap special
                97..97,
                101..106,
                136..141,
                143..219
            )
            // Note: 1 + 1 + 6 + 77 = 85; let's add 99..99 and 17..17? Let's make exact 91 skippable (129 canon + 91 filler/recap = 220)
            // 136..141 = 6, 143..219 = 77 -> 83. Remaining 8 eps: 26 (recap), 97, 99, 101..105 (5) => 1+1+1+5 = 8! Total = 91!
            val narutoRecaps = setOf(26)
            val narutoFillers = setOf(97, 99, 101, 102, 103, 104, 105) + (136..141) + (143..219)
            val narutoEpisodes = (1..220).map { ep ->
                val type = when {
                    ep in narutoRecaps -> EpisodeType.RECAP
                    ep in narutoFillers -> EpisodeType.FILLER
                    else -> EpisodeType.CANON
                }
                Episode(
                    number = ep,
                    title = "Shinobi Scroll #$ep",
                    type = type,
                    isWatched = ep <= 135 && type == EpisodeType.CANON
                )
            }
            val narutoOrder = listOf(
                WatchOrderEntry("nar_1", 1, "Naruto (Part 1)", "TV · 129 canon eps · you are here", WatchOrderKind.MAIN, isCurrent = true),
                WatchOrderEntry("nar_2", 2, "Naruto Shippuden", "TV · 500 eps (skip 205 filler)", WatchOrderKind.MAIN),
                WatchOrderEntry("nar_3", 3, "The Last: Naruto the Movie", "Canon film · after Ep 493", WatchOrderKind.MAIN),
                WatchOrderEntry("nar_s1", 4, "Land of Snow / Road to Ninja", "Anime-original films", WatchOrderKind.SIDE_STORY),
                WatchOrderEntry("nar_r1", 5, "Filler Blocks (136–141, 143–219)", "91 skippable episodes", WatchOrderKind.RECAP_SKIP)
            )

            // 3. Attack on Titan (2013) — 94 eps total, 7 main watch order steps (2 of 7 done)
            val aotEpisodes = (1..94).map { ep ->
                val type = if (ep == 14) EpisodeType.RECAP else EpisodeType.CANON
                Episode(
                    number = ep,
                    title = "Survey Corps Log #$ep",
                    type = type,
                    isWatched = ep <= 37 && type == EpisodeType.CANON
                )
            }
            val aotOrder = listOf(
                WatchOrderEntry("aot_1", 1, "Season 1", "TV · 25 episodes", WatchOrderKind.MAIN, isCompleted = true),
                WatchOrderEntry("aot_2", 2, "Season 2", "TV · 12 episodes", WatchOrderKind.MAIN, isCompleted = true),
                WatchOrderEntry("aot_3", 3, "Season 3 Part 1", "TV · 12 episodes · you are here", WatchOrderKind.MAIN, isCurrent = true),
                WatchOrderEntry("aot_4", 4, "Season 3 Part 2", "TV · 10 episodes", WatchOrderKind.MAIN),
                WatchOrderEntry("aot_5", 5, "The Final Season Part 1", "TV · 16 episodes", WatchOrderKind.MAIN),
                WatchOrderEntry("aot_6", 6, "The Final Season Part 2", "TV · 12 episodes", WatchOrderKind.MAIN),
                WatchOrderEntry("aot_7", 7, "The Final Chapters", "Specials · 2 parts", WatchOrderKind.MAIN),
                WatchOrderEntry("aot_s1", 8, "No Regrets & Lost Girls OVAs", "Side stories · watch after S2", WatchOrderKind.SIDE_STORY),
                WatchOrderEntry("aot_r1", 9, "Recap movies (3)", "Retell seasons 1–2", WatchOrderKind.RECAP_SKIP)
            )

            // 4. One Piece (1999) — 1122 eps with classic filler arcs
            val opRecaps = setOf(279, 280, 281, 282, 283, 492, 542, 590, 907, 1030, 1086)
            val opFillers = (54..61) + (131..143) + (196..206) + (220..226) + (326..335) +
                (382..384) + (406..407) + (426..429) + (575..578) + (626..628) +
                (747..750) + (780..782) + (895..896) + (1029..1029)
            val opFillerSet = opFillers.toSet()
            val opEpisodes = (1..1122).map { ep ->
                val type = when {
                    ep in opRecaps -> EpisodeType.RECAP
                    ep in opFillerSet -> EpisodeType.FILLER
                    else -> EpisodeType.CANON
                }
                Episode(
                    number = ep,
                    title = "Grand Line Log #$ep",
                    type = type,
                    isWatched = false
                )
            }
            val opOrder = listOf(
                WatchOrderEntry("op_1", 1, "East Blue Saga", "TV · Episodes 1–61", WatchOrderKind.MAIN, isCurrent = true),
                WatchOrderEntry("op_2", 2, "Alabasta & Skypiea Sagas", "TV · Episodes 62–195", WatchOrderKind.MAIN),
                WatchOrderEntry("op_3", 3, "Water 7 & Enies Lobby", "TV · Episodes 207–325", WatchOrderKind.MAIN),
                WatchOrderEntry("op_4", 4, "Summit War Saga", "TV · Episodes 385–516", WatchOrderKind.MAIN),
                WatchOrderEntry("op_5", 5, "New World & Wano / Egghead", "TV · Episodes 517–1122", WatchOrderKind.MAIN),
                WatchOrderEntry("op_s1", 6, "One Piece Film: Red & Stampede", "Non-canon theatrical films", WatchOrderKind.SIDE_STORY),
                WatchOrderEntry("op_r1", 7, "Filler & Recap Arcs", "Skip 95+ non-canon episodes", WatchOrderKind.RECAP_SKIP)
            )

            // 5. Fullmetal Alchemist: Brotherhood (2009) — Completed!
            val fmabEpisodes = (1..64).map { ep ->
                val type = when (ep) {
                    1 -> EpisodeType.FILLER
                    27 -> EpisodeType.RECAP
                    else -> EpisodeType.CANON
                }
                Episode(
                    number = ep,
                    title = "Alchemist Record #$ep",
                    type = type,
                    isWatched = true
                )
            }
            val fmabOrder = listOf(
                WatchOrderEntry("fma_1", 1, "Part 1: Liore to Briggs", "TV · Episodes 1–33", WatchOrderKind.MAIN, isCompleted = true),
                WatchOrderEntry("fma_2", 2, "Part 2: Promised Day", "TV · Episodes 34–64", WatchOrderKind.MAIN, isCompleted = true),
                WatchOrderEntry("fma_s1", 3, "4-Koma Theater & OVAs", "Bonus comedy shorts", WatchOrderKind.SIDE_STORY, isCompleted = true),
                WatchOrderEntry("fma_r1", 4, "Episode 27 (Interlude)", "Recap episode", WatchOrderKind.RECAP_SKIP)
            )

            // 6. Jujutsu Kaisen (2020) — 47 eps, 100% Canon
            val jjkEpisodes = (1..47).map { ep ->
                Episode(
                    number = ep,
                    title = "Cursed Grade File #$ep",
                    type = EpisodeType.CANON,
                    isWatched = false
                )
            }
            val jjkOrder = listOf(
                WatchOrderEntry("jjk_1", 1, "Season 1", "TV · 24 episodes", WatchOrderKind.MAIN, isCurrent = true),
                WatchOrderEntry("jjk_2", 2, "Jujutsu Kaisen 0", "Movie · Canon prequel", WatchOrderKind.MAIN),
                WatchOrderEntry("jjk_3", 3, "Season 2: Hidden Inventory & Shibuya", "TV · 23 episodes", WatchOrderKind.MAIN),
                WatchOrderEntry("jjk_s1", 4, "Juju Stroll Shorts", "Post-credits comedy skits", WatchOrderKind.SIDE_STORY)
            )

            // Lightweight Recommendation & Calendar entries
            val steinsGate = Anime(
                id = "steins_gate",
                title = "Steins;Gate",
                monogram = "S;G",
                year = 2011,
                format = "TV",
                genres = listOf("Sci-Fi", "Thriller"),
                accentColor = AnimeAccentColors.SteinsGate,
                totalEpisodes = 24,
                episodes = (1..24).map { Episode(it, "Worldline #$it", 24, EpisodeType.CANON) },
                watchOrder = listOf(
                    WatchOrderEntry("sg_1", 1, "Steins;Gate", "TV · 24 episodes", WatchOrderKind.MAIN, isCurrent = true),
                    WatchOrderEntry("sg_2", 2, "Episode 23β + Steins;Gate 0", "Alternate timeline follow-up", WatchOrderKind.SIDE_STORY)
                ),
                watchStatus = WatchStatus.NONE,
                isCoreCatalog = false,
                synopsisNote = "Zero filler; pure 24-episode sci-fi thriller."
            )

            val vinlandSaga = Anime(
                id = "vinland_saga",
                title = "Vinland Saga",
                monogram = "VINLAND",
                year = 2019,
                format = "TV",
                genres = listOf("Action", "Drama", "Historical"),
                accentColor = AnimeAccentColors.VinlandSaga,
                totalEpisodes = 48,
                episodes = (1..48).map { Episode(it, "Saga Chapter #$it", 24, EpisodeType.CANON) },
                watchOrder = listOf(
                    WatchOrderEntry("vin_1", 1, "Season 1: Prologue", "TV · 24 episodes", WatchOrderKind.MAIN, isCurrent = true),
                    WatchOrderEntry("vin_2", 2, "Season 2: Slave Arc", "TV · 24 episodes", WatchOrderKind.MAIN)
                ),
                watchStatus = WatchStatus.NONE,
                isCoreCatalog = false,
                synopsisNote = "Historical epic with zero filler across both seasons."
            )

            val frieren = Anime(
                id = "frieren",
                title = "Frieren: Beyond Journey's End",
                monogram = "FRIEREN",
                year = 2023,
                format = "TV",
                genres = listOf("Adventure", "Drama", "Fantasy"),
                accentColor = AnimeAccentColors.Frieren,
                totalEpisodes = 28,
                episodes = (1..28).map { Episode(it, "Journey Entry #$it", 24, EpisodeType.CANON) },
                watchOrder = listOf(
                    WatchOrderEntry("fri_1", 1, "Season 1", "TV · 28 episodes", WatchOrderKind.MAIN, isCurrent = true),
                    WatchOrderEntry("fri_2", 2, "Season 2", "TV · Continuing journey", WatchOrderKind.MAIN)
                ),
                watchStatus = WatchStatus.WATCHING,
                isCoreCatalog = false,
                synopsisNote = "Zero filler; faithful adaptation of the manga journey."
            )

            val haikyuu = Anime(
                id = "haikyuu",
                title = "Haikyuu!!",
                monogram = "HAIKYU",
                year = 2014,
                format = "TV",
                genres = listOf("Sports", "Drama"),
                accentColor = AnimeAccentColors.Haikyuu,
                totalEpisodes = 85,
                episodes = (1..85).map { Episode(it, "Match Set #$it", 24, EpisodeType.CANON) },
                watchOrder = listOf(
                    WatchOrderEntry("hai_1", 1, "Seasons 1–3", "TV · 60 episodes", WatchOrderKind.MAIN, isCompleted = true),
                    WatchOrderEntry("hai_2", 2, "To the Top (Season 4)", "TV · 25 episodes", WatchOrderKind.MAIN, isCurrent = true),
                    WatchOrderEntry("hai_3", 3, "The Dumpster Battle", "Canon sequel film", WatchOrderKind.MAIN)
                ),
                watchStatus = WatchStatus.WATCHING,
                isCoreCatalog = false,
                synopsisNote = "High-energy volleyball series with zero filler episodes."
            )

            val dbsBeerus = Anime(
                id = "dbs_beerus",
                title = "Dragon Ball Super: Beerus",
                monogram = "DB SUPER",
                year = 2026,
                format = "TV",
                genres = listOf("Action", "Adventure"),
                accentColor = AnimeAccentColors.DragonBallSuper,
                totalEpisodes = 12,
                episodes = (1..12).map { Episode(it, "Universe 7 Clash #$it", 23, EpisodeType.CANON) },
                watchOrder = listOf(
                    WatchOrderEntry("dbs_1", 1, "Dragon Ball Super: Beerus", "TV · Airing Sundays", WatchOrderKind.MAIN, isCurrent = true)
                ),
                watchStatus = WatchStatus.WATCHING,
                isCoreCatalog = false,
                synopsisNote = "Weekly Sunday martial arts saga."
            )

            // Filtered test entry to ensure ContentFilter actively enforces Ecchi/Adult rules
            val blockedSample = Anime(
                id = "blocked_ecchi_sample",
                title = "Filtered Sample Entry",
                monogram = "BLK",
                year = 2024,
                format = "TV",
                genres = listOf("Comedy", "Ecchi"),
                isAdult = true,
                accentColor = AnimeAccentColors.Frieren,
                totalEpisodes = 12,
                episodes = emptyList(),
                watchOrder = emptyList(),
                watchStatus = WatchStatus.NONE,
                isCoreCatalog = false
            )

            return listOf(
                Anime(
                    id = "hunter_x_hunter",
                    title = "Hunter × Hunter (2011)",
                    monogram = "H×H",
                    year = 2011,
                    format = "TV",
                    genres = listOf("Action", "Adventure", "Fantasy"),
                    accentColor = AnimeAccentColors.HunterXHunter,
                    totalEpisodes = 148,
                    episodes = hxhEpisodes,
                    watchOrder = hxhOrder,
                    watchStatus = WatchStatus.WATCHING,
                    isCoreCatalog = true,
                    synopsisNote = "98% canon adaptation with only two early recap episodes."
                ),
                Anime(
                    id = "naruto",
                    title = "Naruto",
                    monogram = "NARUTO",
                    year = 2002,
                    format = "TV",
                    genres = listOf("Action", "Adventure"),
                    accentColor = AnimeAccentColors.Naruto,
                    totalEpisodes = 220,
                    episodes = narutoEpisodes,
                    watchOrder = narutoOrder,
                    watchStatus = WatchStatus.WATCHING,
                    isCoreCatalog = true,
                    synopsisNote = "129 canon episodes and 91 skippable filler/recap episodes."
                ),
                Anime(
                    id = "attack_on_titan",
                    title = "Attack on Titan",
                    monogram = "AOT",
                    year = 2013,
                    format = "TV",
                    genres = listOf("Action", "Dark Fantasy"),
                    accentColor = AnimeAccentColors.AttackOnTitan,
                    totalEpisodes = 94,
                    episodes = aotEpisodes,
                    watchOrder = aotOrder,
                    watchStatus = WatchStatus.WATCHING,
                    isCoreCatalog = true,
                    synopsisNote = "Follow the 7 main installments and skip the 3 compilation movies."
                ),
                Anime(
                    id = "one_piece",
                    title = "One Piece",
                    monogram = "OP",
                    year = 1999,
                    format = "TV",
                    genres = listOf("Action", "Adventure"),
                    accentColor = AnimeAccentColors.OnePiece,
                    totalEpisodes = 1122,
                    episodes = opEpisodes,
                    watchOrder = opOrder,
                    watchStatus = WatchStatus.PLAN_TO_WATCH,
                    isCoreCatalog = true,
                    synopsisNote = "Long-running pirate epic; fold away 95+ filler/recap episodes."
                ),
                Anime(
                    id = "fma_brotherhood",
                    title = "Fullmetal Alchemist: Brotherhood",
                    monogram = "FMAB",
                    year = 2009,
                    format = "TV",
                    genres = listOf("Action", "Adventure", "Drama"),
                    accentColor = AnimeAccentColors.FullmetalAlchemist,
                    totalEpisodes = 64,
                    episodes = fmabEpisodes,
                    watchOrder = fmabOrder,
                    watchStatus = WatchStatus.COMPLETED,
                    isCoreCatalog = true,
                    synopsisNote = "Complete 64-episode adaptation with a single recap episode."
                ),
                Anime(
                    id = "jujutsu_kaisen",
                    title = "Jujutsu Kaisen",
                    monogram = "JJK",
                    year = 2020,
                    format = "TV",
                    genres = listOf("Action", "Supernatural"),
                    accentColor = AnimeAccentColors.JujutsuKaisen,
                    totalEpisodes = 47,
                    episodes = jjkEpisodes,
                    watchOrder = jjkOrder,
                    watchStatus = WatchStatus.PLAN_TO_WATCH,
                    isCoreCatalog = true,
                    synopsisNote = "100% canon episodes plus the canon JJK 0 prequel movie."
                ),
                steinsGate,
                vinlandSaga,
                frieren,
                haikyuu,
                dbsBeerus,
                blockedSample
            )
        }
    }
}
