package com.canonly.app.ui.screens

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.canonly.app.model.Anime
import com.canonly.app.ui.components.ArtworkHero
import com.canonly.app.ui.components.BigText
import com.canonly.app.ui.components.FillerMapBar
import com.canonly.app.ui.components.MangaActionButton
import com.canonly.app.ui.components.MangaCoverArtwork
import com.canonly.app.ui.components.ProgressLine
import com.canonly.app.ui.components.RollingEpisodeNumber
import com.canonly.app.ui.components.RoundArtworkButton
import com.canonly.app.ui.components.bigTextSize
import com.canonly.app.ui.components.headline
import com.canonly.app.ui.components.posterTitleSize
import com.canonly.app.ui.components.upNextNote
import com.canonly.app.ui.components.watchPosition
import com.canonly.app.ui.theme.AnimeTint
import com.canonly.app.ui.theme.CanonlyTheme
import com.canonly.app.ui.theme.vividOn
import kotlin.math.absoluteValue
import kotlinx.coroutines.launch

/**
 * The shows the user is watching, as a deck of full-width covers. Swipe, or tap a small cover, to
 * change show. The page you are on never moves by itself, even when marking changes the list order.
 */
@Composable
internal fun HomeDeck(
    shows: List<Anime>,
    skipFiller: Boolean,
    height: Dp,
    onOpenSearch: () -> Unit,
    onOpenDetail: (Anime) -> Unit,
    onMarkWatched: (Anime) -> Unit,
    onOfferCompletion: (Anime) -> Unit,
    modifier: Modifier = Modifier
) {
    val ids = remember(shows) { shows.map { it.id } }
    var savedOrder by rememberSaveable(
        stateSaver = listSaver<List<String>, String>(save = { it }, restore = { it })
    ) { mutableStateOf(ids) }
    val order = remember(ids, savedOrder) { deckOrder(savedOrder, ids) }
    val firstWhenOpened = remember { savedOrder.firstOrNull() }
    SideEffect { if (savedOrder != order) savedOrder = order }

    val byId = remember(shows) { shows.associateBy { it.id } }
    val deck = remember(order, byId) { order.mapNotNull(byId::get) }
    val pagerState = rememberPagerState { deck.size }
    val scope = rememberCoroutineScope()

    // A show that was just added comes first and is shown straight away
    LaunchedEffect(order.firstOrNull()) {
        if (order.firstOrNull() != firstWhenOpened && order.firstOrNull() in ids) pagerState.scrollToPage(0)
    }

    val current = deck.getOrNull(pagerState.currentPage) ?: deck.firstOrNull() ?: return

    Column(modifier = modifier.testTag("hero_anime_card")) {
        Box {
            HorizontalPager(
                state = pagerState,
                key = { deck.getOrNull(it)?.id ?: it },
                beyondViewportPageCount = 1
            ) { page ->
                val anime = deck.getOrNull(page) ?: return@HorizontalPager
                DeckPage(
                    anime = anime,
                    skipFiller = skipFiller,
                    height = height,
                    offset = { pagerState.getOffsetDistanceInPages(page.coerceIn(0, (deck.size - 1).coerceAtLeast(0))) },
                    onClick = { onOpenDetail(anime) }
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(start = 20.dp, end = 16.dp, top = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Canonly",
                    style = MaterialTheme.typography.headlineSmall,
                    color = Color.White,
                    modifier = Modifier.weight(1f)
                )
                RoundArtworkButton(
                    icon = Icons.Rounded.Search,
                    contentDescription = "Search",
                    onClick = onOpenSearch,
                    modifier = Modifier.testTag("home_search_button")
                )
            }
        }

        Crossfade(targetState = current.id, label = "deck controls") { id ->
            val anime = byId[id] ?: current
            AnimeTint(accent = anime.accentColor, tintPage = false) {
                DeckControls(
                    anime = anime,
                    skipFiller = skipFiller,
                    onOpenDetail = { onOpenDetail(anime) },
                    onMarkWatched = { onMarkWatched(anime) },
                    onOfferCompletion = { onOfferCompletion(anime) }
                )
            }
        }

        if (deck.size > 1) {
            CoverDock(
                shows = deck,
                selectedId = current.id,
                onSelect = { page -> scope.launch { pagerState.animateScrollToPage(page) } }
            )
        }
    }
}

/** Keeps the order the user already sees. New shows go to the front and removed ones drop out. */
internal fun deckOrder(shown: List<String>, latest: List<String>): List<String> {
    val known = shown.toSet()
    val current = latest.toSet()
    return latest.filter { it !in known } + shown.filter { it in current }
}

@Composable
private fun DeckPage(
    anime: Anime,
    skipFiller: Boolean,
    height: Dp,
    offset: () -> Float,
    onClick: () -> Unit
) {
    val headline = remember(anime, skipFiller) { anime.headline(skipFiller) }
    // The artwork ends dark in both themes, so the number always uses the night version
    val accent = remember(anime.accentColor) { anime.accentColor.vividOn(isNight = true) }
    ArtworkHero(
        coverImageUrl = anime.coverImageUrl,
        accentColor = anime.accentColor,
        contentDescription = "${anime.title} cover",
        height = height,
        modifier = Modifier.clickable(onClickLabel = "Open details", onClick = onClick),
        // The cover moves slower than the page, which gives the deck some depth
        artworkShift = { offset() * 0.22f }
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, top = 76.dp, bottom = 8.dp)
                .graphicsLayer { alpha = (1f - offset().absoluteValue * 1.4f).coerceIn(0f, 1f) }
        ) {
            val titleSize = posterTitleSize(
                anime.title, availableWidth = 320.dp, largest = 30f, fontScale = LocalDensity.current.fontScale
            )
            Text(
                text = anime.title,
                style = MaterialTheme.typography.headlineLarge.copy(lineBreak = LineBreak.Heading),
                fontSize = titleSize,
                letterSpacing = titleSize * -0.03f,
                lineHeight = titleSize * 1.1f,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = headline.label,
                style = MaterialTheme.typography.titleMedium,
                color = Color.White.copy(alpha = 0.86f),
                modifier = Modifier.padding(top = 8.dp)
            )
            Row {
                val number = headline.number
                val shownText = number?.toString() ?: headline.text
                val size = bigTextSize(shownText, largest = 132f).dp
                if (number != null) {
                    RollingEpisodeNumber(
                        show = anime.id,
                        number = number,
                        size = size,
                        color = accent,
                        modifier = Modifier.alignByBaseline()
                    )
                } else {
                    BigText(text = shownText, size = size, color = accent, modifier = Modifier.alignByBaseline())
                }
                if (headline.side.isNotEmpty()) {
                    Text(
                        text = headline.side,
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White.copy(alpha = 0.86f),
                        maxLines = 1,
                        modifier = Modifier
                            .padding(start = 12.dp)
                            .alignByBaseline()
                    )
                }
            }
        }
    }
}

@Composable
private fun DeckControls(
    anime: Anime,
    skipFiller: Boolean,
    onOpenDetail: () -> Unit,
    onMarkWatched: () -> Unit,
    onOfferCompletion: () -> Unit
) {
    val colors = CanonlyTheme.colors
    val next = anime.nextEpisodeNumber(skipFiller)
    val isFinished = next == null && !anime.hasUnairedEpisodes && anime.knownTotalEpisodes != null
    Column(
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = if (colors.isNight) 4.dp else 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(modifier = Modifier.heightIn(min = 14.dp), contentAlignment = Alignment.Center) {
            if (anime.hasFillerGuide && anime.skippableCount > 0) {
                FillerMapBar(episodes = anime.episodes, height = 14.dp, nextEpisode = next, showLabel = false)
            } else {
                ProgressLine(progress = anime.watchPosition(skipFiller), height = 6.dp)
            }
        }
        Text(
            text = anime.upNextNote(skipFiller),
            style = MaterialTheme.typography.bodyLarge,
            color = colors.mutedText,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (next != null) {
                MangaActionButton(
                    text = "Mark watched",
                    onClick = onMarkWatched,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("hero_mark_watched_button"),
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = colors.onPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                )
            } else if (isFinished) {
                MangaActionButton(
                    text = "Move to Completed",
                    onClick = onOfferCompletion,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("hero_complete_button")
                )
            }
            MangaActionButton(
                text = "Details",
                onClick = onOpenDetail,
                containerColor = colors.surfaceMuted,
                contentColor = colors.text,
                modifier = (if (next == null && !isFinished) Modifier.weight(1f) else Modifier).testTag("hero_details_button")
            )
        }
    }
}

/** Small covers under the deck: where you are, and a quick way to any other show. */
@Composable
private fun CoverDock(shows: List<Anime>, selectedId: String, onSelect: (Int) -> Unit) {
    val colors = CanonlyTheme.colors
    val listState = rememberLazyListState()
    val selectedIndex = shows.indexOfFirst { it.id == selectedId }
    LaunchedEffect(selectedIndex) {
        if (selectedIndex >= 0) listState.animateScrollToItem((selectedIndex - 1).coerceAtLeast(0))
    }
    LazyRow(
        state = listState,
        contentPadding = PaddingValues(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .padding(top = 18.dp)
            .testTag("home_cover_dock")
    ) {
        itemsIndexed(shows, key = { _, anime -> anime.id }) { index, anime ->
            val isSelected = anime.id == selectedId
            Box(
                modifier = Modifier
                    .size(width = 54.dp, height = 74.dp)
                    .then(
                        if (isSelected) Modifier.border(2.dp, colors.text, RoundedCornerShape(12.dp)) else Modifier
                    )
                    .padding(4.dp)
                    .alpha(if (isSelected) 1f else 0.55f)
                    .clickable(onClickLabel = "Show ${anime.title}") { onSelect(index) }
                    .semantics { selected = isSelected }
                    .testTag("secondary_anime_${anime.id}")
            ) {
                MangaCoverArtwork(
                    coverImageUrl = anime.coverImageUrl,
                    monogram = anime.monogram,
                    accentColor = anime.accentColor,
                    contentDescription = "${anime.title} cover",
                    cornerRadius = 8.dp,
                    monogramSize = 11.sp,
                    displayWidth = 46.dp,
                    modifier = Modifier.size(width = 46.dp, height = 66.dp)
                )
            }
        }
    }
}
