package com.canonly.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.canonly.app.model.Episode
import com.canonly.app.model.EpisodeType
import com.canonly.app.ui.theme.CanonlyTheme
import com.canonly.app.ui.theme.DisplayFontFamily
import com.canonly.app.ui.theme.PrintInk
import com.canonly.app.ui.theme.readableInk
import kotlinx.coroutines.delay

/**
 * Plain filled card with rounded corners.
 */
@Composable
fun MangaPanelCard(
    modifier: Modifier = Modifier,
    backgroundColor: Color = CanonlyTheme.colors.surface,
    borderColor: Color = CanonlyTheme.colors.cardBorder,
    cornerRadius: Dp = CanonlyTheme.spacing.cornerMd,
    borderWidth: Dp = CanonlyTheme.spacing.borderThick,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(CanonlyTheme.spacing.cardPadding),
    content: @Composable BoxScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)

    Surface(
        modifier = modifier
            .then(
                if (onClick != null) {
                    Modifier.defaultMinSize(minHeight = CanonlyTheme.spacing.minTouchTarget)
                } else {
                    Modifier
                }
            ),
        shape = shape,
        color = backgroundColor,
        border = BorderStroke(borderWidth, borderColor),
        onClick = onClick ?: {},
        enabled = onClick != null
    ) {
        Box(modifier = Modifier.padding(contentPadding), content = content)
    }
}

/**
 * Button, at least 48dp high.
 */
@Composable
fun MangaActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = CanonlyTheme.colors.primary,
    contentColor: Color = CanonlyTheme.colors.onPrimary,
    borderColor: Color = Color.Transparent,
    cornerRadius: Dp = 14.dp,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    Surface(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interactionSource,
        modifier = modifier
            .graphicsLayer {
                // The button gives a little under the finger
                val scale = if (isPressed) 0.97f else 1f
                scaleX = scale
                scaleY = scale
            }
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
        shape = RoundedCornerShape(cornerRadius),
        color = containerColor,
        contentColor = contentColor,
        border = BorderStroke(CanonlyTheme.spacing.borderThick, borderColor)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (leadingIcon != null) {
                leadingIcon()
                Spacer(modifier = Modifier.width(8.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                color = contentColor,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Stands in for a cover that is loading or missing: the show's colour with its short name.
 * Strictly zero people or character art.
 */
@Composable
fun CoverPlaceholder(
    monogram: String,
    accentColor: Color,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 12.dp,
    monogramSize: TextUnit = 18.sp
) {
    val safeMonogram = monogram.take(3)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(Brush.verticalGradient(listOf(accentColor, lerp(accentColor, Color.Black, 0.55f))))
    ) {
        if (safeMonogram.isNotEmpty()) {
            Text(
                text = safeMonogram,
                fontFamily = DisplayFontFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = monogramSize,
                color = Color.White,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(horizontal = 6.dp, vertical = 5.dp)
            )
        }
    }
}

// AniList stores each cover in several sizes. "/cover/medium/" is about 230px wide.
private const val MEDIUM_COVER_WIDTH_PX = 300f

/**
 * Picks the smaller AniList cover file when it is sharp enough for the space on screen,
 * so lists load quickly on slow connections.
 */
internal fun coverUrlForWidth(coverImageUrl: String?, widthPx: Float): String? {
    val url = coverImageUrl?.takeIf { it.isNotBlank() } ?: return null
    return if (widthPx <= MEDIUM_COVER_WIDTH_PX) {
        url.replace("/cover/large/", "/cover/medium/")
    } else {
        url
    }
}

private const val COVER_RETRIES = 2
private const val COVER_RETRY_DELAY_MS = 2_000L

/**
 * A cover from the internet. When the download fails it tries again a little later, so a short loss
 * of signal does not leave an empty cover on the screen.
 */
@Composable
internal fun CoverImage(
    url: String,
    contentDescription: String,
    modifier: Modifier = Modifier,
    alignment: Alignment = Alignment.Center,
    filterQuality: FilterQuality = FilterQuality.Low,
    onReady: () -> Unit = {}
) {
    val context = LocalContext.current
    var attempt by remember(url) { mutableIntStateOf(0) }
    var hasFailed by remember(url) { mutableStateOf(false) }
    LaunchedEffect(url, hasFailed) {
        if (hasFailed && attempt < COVER_RETRIES) {
            delay(COVER_RETRY_DELAY_MS * (attempt + 1))
            hasFailed = false
            attempt++
        }
    }
    val request = remember(context, url) {
        ImageRequest.Builder(context).data(url).crossfade(true).build()
    }
    key(url, attempt) {
        AsyncImage(
            model = request,
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            alignment = alignment,
            filterQuality = filterQuality,
            onSuccess = { onReady() },
            onError = { hasFailed = true },
            modifier = modifier
        )
    }
}

/**
 * Anime cover using Coil when an AniList cover URL is available.
 * CoverPlaceholder is shown only until the image is ready, or when there is no image.
 */
@Composable
fun MangaCoverArtwork(
    coverImageUrl: String?,
    monogram: String,
    accentColor: Color,
    contentDescription: String,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 12.dp,
    borderColor: Color = CanonlyTheme.colors.cardBorder,
    borderWidth: Dp = 2.dp,
    monogramSize: TextUnit = 14.sp,
    displayWidth: Dp = 64.dp
) {
    val shape = RoundedCornerShape(cornerRadius)
    val widthPx = with(LocalDensity.current) { displayWidth.toPx() }
    val imageUrl = remember(coverImageUrl, widthPx) { coverUrlForWidth(coverImageUrl, widthPx) }
    var isImageReady by remember(imageUrl) { mutableStateOf(false) }
    Box(
        modifier = modifier
            .clip(shape)
            .background(accentColor)
    ) {
        if (!isImageReady) {
            CoverPlaceholder(
                monogram = monogram,
                accentColor = accentColor,
                cornerRadius = cornerRadius,
                monogramSize = monogramSize,
                                modifier = Modifier.fillMaxSize()
            )
        }
        if (imageUrl != null) {
            CoverImage(
                url = imageUrl,
                contentDescription = contentDescription,
                onReady = { isImageReady = true },
                modifier = Modifier.fillMaxSize()
            )
        }
        if (borderColor != Color.Transparent) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .border(borderWidth, borderColor, shape)
            )
        }
    }
}

/**
 * A small coloured label, such as "Story" or "Watched". Its fill is a soft shade of [color].
 * [isStrong] fills it completely, for the one label on a page that matters most.
 */
@Composable
fun SmallTag(text: String, color: Color, modifier: Modifier = Modifier, isStrong: Boolean = false) {
    val ink = when {
        isStrong -> color.readableInk()
        CanonlyTheme.colors.isNight -> color
        else -> lerp(color, PrintInk, 0.25f) // Small letters on a light page need a deeper colour
    }
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp, lineHeight = 14.sp),
        color = ink,
        maxLines = 1,
        softWrap = false,
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (isStrong) color else color.copy(alpha = 0.15f))
            .padding(horizontal = 7.dp, vertical = 3.dp)
    )
}

/** A run of episodes in a row that are all story, or all filler and recap. */
internal data class StoryMapPart(val first: Int, val last: Int, val isStory: Boolean)

internal fun storyMapParts(episodes: List<Episode>): List<StoryMapPart> {
    val parts = mutableListOf<StoryMapPart>()
    episodes.forEachIndexed { index, episode ->
        val isStory = episode.type == EpisodeType.CANON
        val previous = parts.lastOrNull()
        if (previous != null && previous.isStory == isStory) {
            parts[parts.lastIndex] = previous.copy(last = index)
        } else {
            parts += StoryMapPart(index, index, isStory)
        }
    }
    return parts
}

/**
 * The whole series as one line. Story is a tall block and filler is a thin line, so the two can
 * be told apart by shape and not only by shade. A label marks the next episode.
 */
@Composable
fun FillerMapBar(
    episodes: List<Episode>,
    modifier: Modifier = Modifier,
    height: Dp = 20.dp,
    nextEpisode: Int? = null,
    showLabel: Boolean = true
) {
    val colors = CanonlyTheme.colors
    val parts = remember(episodes) { storyMapParts(episodes) }
    val nextIndex = remember(episodes, nextEpisode) { episodes.indexOfFirst { it.number == nextEpisode } }
    val textMeasurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelMedium.copy(color = colors.text)
    val label = remember(nextIndex, nextEpisode, labelStyle, showLabel) {
        if (nextIndex < 0 || !showLabel) null else textMeasurer.measure("Episode $nextEpisode", labelStyle)
    }
    val labelSpace = if (label == null) 0.dp else with(LocalDensity.current) { label.size.height.toDp() + 6.dp }
    val storyCount = episodes.count { it.type == EpisodeType.CANON }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height + labelSpace)
            .semantics {
                contentDescription = "$storyCount story episodes and ${episodes.size - storyCount} filler or recap episodes"
            }
    ) {
        if (episodes.isEmpty()) return@Canvas
        val top = labelSpace.toPx()
        val barHeight = height.toPx()
        val thin = barHeight * 0.3f
        val gap = 2.dp.toPx()
        val smallest = 3.dp.toPx()
        val step = size.width / episodes.size

        fun block(from: Int, until: Int, isStory: Boolean, color: Color) {
            val width = ((until - from) * step - gap).coerceAtLeast(smallest)
            val left = (from * step).coerceAtMost(size.width - width)
            val blockHeight = if (isStory) barHeight else thin
            val radius = if (isStory) 3.dp.toPx() else thin / 2
            drawRoundRect(
                color = color,
                topLeft = Offset(left, top + (barHeight - blockHeight) / 2),
                size = Size(width, blockHeight),
                cornerRadius = CornerRadius(minOf(radius, width / 2))
            )
        }

        // Filler first, so a single story episode is never hidden behind it
        parts.filterNot { it.isStory }.forEach { block(it.first, it.last + 1, false, colors.border) }
        parts.filter { it.isStory }.forEach { part ->
            // Bright up to the next episode, softer after it
            val split = if (nextIndex < 0) part.last + 1 else (nextIndex + 1).coerceIn(part.first, part.last + 1)
            if (split > part.first) block(part.first, split, true, colors.primary)
            if (split <= part.last) block(split, part.last + 1, true, colors.mutedText.copy(alpha = 0.62f))
        }

        if (label != null) {
            val center = (nextIndex + 0.5f) * step
            val left = (center - label.size.width / 2f).coerceIn(0f, (size.width - label.size.width).coerceAtLeast(0f))
            drawText(label, topLeft = Offset(left, 0f))
        }
    }
}

/**
 * Distinct iconography for Canon (✓) vs Filler/Recap (⏭) so status is never color-only.
 */
@Composable
fun EpisodeTypeBadgeIcon(
    type: EpisodeType,
    accentColor: Color,
    isWatched: Boolean,
    isUpNext: Boolean,
    modifier: Modifier = Modifier
) {
    val colors = CanonlyTheme.colors
    val shape = RoundedCornerShape(10.dp)

    val (bgColor, fgColor) = when {
        type != EpisodeType.CANON -> colors.surfaceMuted to colors.mutedText
        isUpNext -> accentColor to accentColor.readableInk()
        isWatched -> colors.invertedSurface to colors.onInvertedSurface
        else -> colors.surfaceMuted to colors.text
    }

    Box(
        modifier = modifier
            .size(34.dp)
            .clip(shape)
            .background(bgColor),
        contentAlignment = Alignment.Center
    ) {
        if (type == EpisodeType.CANON) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = "Canon episode",
                tint = fgColor,
                modifier = Modifier.size(18.dp)
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.FastForward,
                contentDescription = if (type == EpisodeType.RECAP) "Recap episode" else "Filler episode",
                tint = fgColor,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

/**
 * Global Day/Night switch accessible from every screen's header.
 */
@Composable
fun DayNightToggleButton(
    isNightMode: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val colors = CanonlyTheme.colors
    Surface(
        onClick = onToggle,
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .testTag("day_night_toggle"),
        shape = RoundedCornerShape(14.dp),
        color = colors.surface,
        border = BorderStroke(CanonlyTheme.spacing.borderThick, colors.cardBorder)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = if (compact) 12.dp else 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = if (isNightMode) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                contentDescription = if (isNightMode) "Switch to Day mode" else "Switch to Night mode",
                tint = if (isNightMode) colors.primary else colors.text,
                modifier = Modifier.size(18.dp)
            )
            if (!compact) {
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (isNightMode) "Night" else "Day",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Largest size at which a title fits: long titles get smaller, and no word is cut in half.
 */
internal fun posterTitleSize(
    title: String,
    availableWidth: Dp,
    largest: Float = 32f,
    fontScale: Float = 1f
): TextUnit {
    val longestWord = title.split(' ').maxOf { it.length }.coerceAtLeast(1)
    val byWord = availableWidth.value / (longestWord * TITLE_LETTER_WIDTH * fontScale)
    val byLength = largest * when {
        title.length <= 16 -> 1f
        title.length <= 30 -> 0.78f
        title.length <= 50 -> 0.62f
        else -> 0.53f
    }
    return minOf(byWord, byLength).coerceIn(12f, largest).sp
}

// Average letter width of the title font, as a part of its size
private const val TITLE_LETTER_WIDTH = 0.64f

/** The Canonly mark: a C in a rounded square. */
@Composable
fun CanonlyLogoBadge(modifier: Modifier = Modifier) {
    val colors = CanonlyTheme.colors
    Box(
        modifier = modifier
            .size(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(colors.primary),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "C",
            fontFamily = DisplayFontFamily,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 20.sp,
            color = colors.onPrimary
        )
    }
}
