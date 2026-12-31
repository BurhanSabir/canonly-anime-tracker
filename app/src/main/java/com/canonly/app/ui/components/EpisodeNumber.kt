package com.canonly.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Dp
import com.canonly.app.model.Anime
import com.canonly.app.ui.theme.DisplayFontFamily
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Canonly's signature: a very big episode number. When the next episode changes it rolls to the
 * new one, so skipped filler visibly races past (142, 143 ... 220).
 *
 * [show] says which show it belongs to. Another show starts at its own number without rolling.
 */
@Composable
fun RollingEpisodeNumber(
    show: Any,
    number: Int,
    size: Dp,
    color: Color,
    modifier: Modifier = Modifier
) {
    val rolling = remember(show) { Animatable(number.toFloat()) }
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(rolling, number) {
        val distance = abs(number - rolling.value.roundToInt())
        if (distance == 0) return@LaunchedEffect
        rolling.animateTo(number.toFloat(), tween(rollMillis(distance), easing = FastOutSlowInEasing))
        if (distance > 1) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    }
    BigText(
        text = rolling.value.roundToInt().toString(),
        size = size,
        color = color,
        modifier = modifier
            .graphicsLayer {
                transformOrigin = TransformOrigin(0f, 1f)
                val grow = if (rolling.isRunning) 1.04f else 1f
                scaleX = grow
                scaleY = grow
            }
            .clearAndSetSemantics { contentDescription = "Episode $number" }
    )
}

/** Long jumps take longer, but never so long that it gets in the way. */
internal fun rollMillis(distance: Int): Int = (260 + distance * 11).coerceAtMost(1_100)

/** Poster-sized text. Its size is fixed: it is already far bigger than any text setting. */
@Composable
fun BigText(text: String, size: Dp, color: Color, modifier: Modifier = Modifier) {
    val fontSize = with(LocalDensity.current) { size.toSp() }
    Text(
        text = text,
        style = TextStyle(
            fontFamily = DisplayFontFamily,
            fontWeight = FontWeight.ExtraBold,
            fontSize = fontSize,
            lineHeight = fontSize * 0.86f,
            letterSpacing = fontSize * -0.03f,
            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
        ),
        color = color,
        maxLines = 1,
        softWrap = false,
        modifier = modifier
    )
}

/** What the big text on a show says: its next episode, or how long until there is one. */
internal data class ShowHeadline(
    val label: String,
    val number: Int? = null,
    val text: String = "",
    val side: String = ""
)

internal fun Anime.headline(skipFiller: Boolean): ShowHeadline {
    val next = nextEpisodeNumber(skipFiller)
    val total = knownTotalEpisodes
    val airing = nextAiringEpisode
    return when {
        total == 1 && next != null -> ShowHeadline(
            label = "Ready to watch",
            text = if (format.equals("Movie", ignoreCase = true)) "Movie" else "1",
            side = episodeDurationMinutes?.let { "$it min" }.orEmpty()
        )
        next != null -> ShowHeadline(
            label = "Next episode",
            number = next,
            side = total?.let { "of $it" }.orEmpty()
        )
        airing != null && airing.secondsFromNow() != null -> ShowHeadline(
            label = "Episode ${airing.episode} airs in Japan in",
            text = shortCountdown(airing.secondsFromNow())
        )
        airing != null || hasUnairedEpisodes || total == null -> ShowHeadline(label = "Up to date", text = "$watchedCount", side = "watched")
        else -> ShowHeadline(label = "All watched", text = "$total", side = if (total == 1) "episode" else "episodes")
    }
}

/** "2d 5h", "3h 20m" or "12m". */
internal fun shortCountdown(seconds: Int?): String {
    val left = seconds ?: return "Soon"
    val days = left / 86_400
    val hours = left % 86_400 / 3_600
    val minutes = left % 3_600 / 60
    return when {
        left < 60 -> "Now"
        days > 0 -> "${days}d ${hours}h"
        hours > 0 -> "${hours}h ${minutes}m"
        else -> "${minutes}m"
    }
}

/** Fits the longest numbers next to their side text on a narrow phone. */
internal fun bigTextSize(text: String, largest: Float): Float = when {
    text.length <= 3 -> largest
    text.length == 4 -> largest * 0.86f
    text.length <= 6 -> largest * 0.66f
    else -> largest * 0.54f
}
