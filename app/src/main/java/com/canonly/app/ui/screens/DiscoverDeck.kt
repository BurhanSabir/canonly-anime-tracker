package com.canonly.app.ui.screens

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.canonly.app.model.Anime
import com.canonly.app.ui.components.ArtworkHero
import com.canonly.app.ui.components.MangaActionButton
import com.canonly.app.ui.components.posterTitleSize
import com.canonly.app.ui.theme.AnimeTint
import com.canonly.app.ui.theme.CanonlyTheme
import com.canonly.app.ui.theme.vividOn
import kotlin.math.absoluteValue

/**
 * The front page while there is no show to continue: full covers of shows worth starting, each one
 * tap away from the list. It has the same form as [HomeDeck], so Home never looks empty.
 */
@Composable
internal fun DiscoverDeck(
    shows: List<Anime>,
    label: String,
    height: Dp,
    onOpenDetail: (Anime) -> Unit,
    onAdd: (Anime) -> Unit,
    modifier: Modifier = Modifier
) {
    val pagerState = rememberPagerState { shows.size }
    val current = shows.getOrNull(pagerState.currentPage) ?: shows.firstOrNull() ?: return
    Column(modifier = modifier.testTag("home_discover_deck")) {
        HorizontalPager(
            state = pagerState,
            key = { shows.getOrNull(it)?.id ?: it },
            beyondViewportPageCount = 1
        ) { page ->
            val anime = shows.getOrNull(page) ?: return@HorizontalPager
            val offset = { pagerState.getOffsetDistanceInPages(page.coerceIn(0, (shows.size - 1).coerceAtLeast(0))) }
            ArtworkHero(
                coverImageUrl = anime.coverImageUrl,
                accentColor = anime.accentColor,
                contentDescription = "${anime.title} cover",
                height = height,
                modifier = Modifier.clickable(onClickLabel = "Open details") { onOpenDetail(anime) },
                artworkShift = { offset() * 0.22f }
            ) {
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, top = 124.dp, bottom = 12.dp)
                        .graphicsLayer { alpha = (1f - offset().absoluteValue * 1.4f).coerceIn(0f, 1f) },
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        color = anime.accentColor.vividOn(isNight = true)
                    )
                    val titleSize = posterTitleSize(
                        anime.title, availableWidth = 320.dp, largest = 34f, fontScale = LocalDensity.current.fontScale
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
                        text = detailFacts(anime),
                        style = MaterialTheme.typography.bodyLarge,
                        color = Color.White.copy(alpha = 0.88f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Crossfade(targetState = current.id, label = "discover controls") { id ->
            val anime = shows.firstOrNull { it.id == id } ?: current
            AnimeTint(accent = anime.accentColor, tintPage = false) {
                val colors = CanonlyTheme.colors
                Column(
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = if (colors.isNight) 4.dp else 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = discoverNote(anime),
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.mutedText
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MangaActionButton(
                            text = "Add to my list",
                            onClick = { onAdd(anime) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("home_discover_add_button"),
                            leadingIcon = {
                                Icon(Icons.Rounded.Add, contentDescription = null, tint = colors.onPrimary)
                            }
                        )
                        MangaActionButton(
                            text = "Details",
                            onClick = { onOpenDetail(anime) },
                            containerColor = colors.surfaceMuted,
                            contentColor = colors.text
                        )
                    }
                }
            }
        }

        if (shows.size > 1) {
            PageMarks(count = shows.size, selected = pagerState.currentPage)
        }
    }
}

/** Says what Canonly does for this show. Numbers only where there is a checked filler guide. */
internal fun discoverNote(anime: Anime): String {
    val total = anime.knownTotalEpisodes ?: anime.episodes.size
    return when {
        anime.fillerCount > 0 -> "${anime.skippableCount} of $total episodes are filler or recap. Canonly skips them for you."
        anime.recapCount == 1 -> "Almost all story. Canonly skips the one recap episode."
        anime.recapCount > 1 -> "Almost all story. Canonly skips the ${anime.recapCount} recap episodes."
        else -> "Add it, tick each episode, and Canonly remembers where you are."
    }
}

@Composable
private fun PageMarks(count: Int, selected: Int) {
    val colors = CanonlyTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp)
            .clearAndSetSemantics { },
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
    ) {
        repeat(count) { index ->
            Box(
                modifier = Modifier
                    .width(if (index == selected) 20.dp else 6.dp)
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(if (index == selected) colors.primary else colors.border)
            )
        }
    }
}
