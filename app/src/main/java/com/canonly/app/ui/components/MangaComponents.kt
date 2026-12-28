package com.canonly.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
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
import com.canonly.app.ui.theme.readableInk
import com.canonly.app.ui.theme.DisplayFontFamily

/**
 * Draws a crisp printed-manga hard offset ink shadow behind a rounded rectangle.
 */
fun Modifier.mangaHardShadow(
    shadowColor: Color,
    cornerRadius: Dp = 16.dp,
    offsetX: Dp = 4.dp,
    offsetY: Dp = 4.dp
): Modifier = drawBehind {
    val radiusPx = cornerRadius.toPx()
    drawRoundRect(
        color = shadowColor,
        topLeft = Offset(offsetX.toPx(), offsetY.toPx()),
        size = size,
        cornerRadius = CornerRadius(radiusPx, radiusPx)
    )
}

/**
 * Draws a dashed ink border for folded filler / skippable recap panels.
 */
fun Modifier.mangaDashedBorder(
    color: Color,
    strokeWidth: Dp = 1.5.dp,
    cornerRadius: Dp = 16.dp
): Modifier = drawWithContent {
    drawContent() // First, or the card's own background would hide the dashes
    val strokePx = strokeWidth.toPx()
    val radiusPx = cornerRadius.toPx()
    drawRoundRect(
        color = color,
        topLeft = Offset(strokePx / 2f, strokePx / 2f),
        size = Size(size.width - strokePx, size.height - strokePx),
        cornerRadius = CornerRadius(radiusPx, radiusPx),
        style = Stroke(
            width = strokePx,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f), 0f)
        )
    )
}

/**
 * Printed-manga framed card with thick ink border and optional hard offset shadow.
 */
@Composable
fun MangaPanelCard(
    modifier: Modifier = Modifier,
    backgroundColor: Color = CanonlyTheme.colors.surface,
    borderColor: Color = CanonlyTheme.colors.cardBorder,
    shadowColor: Color = CanonlyTheme.colors.shadow,
    cornerRadius: Dp = CanonlyTheme.spacing.cornerMd,
    borderWidth: Dp = CanonlyTheme.spacing.borderThick,
    hasShadow: Boolean = false,
    shadowOffset: Dp = CanonlyTheme.spacing.shadowOffset,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(CanonlyTheme.spacing.cardPadding),
    content: @Composable BoxScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    val shadowModifier = if (hasShadow) {
        Modifier
            .padding(end = shadowOffset, bottom = shadowOffset)
            .mangaHardShadow(
                shadowColor = shadowColor,
                cornerRadius = cornerRadius,
                offsetX = shadowOffset,
                offsetY = shadowOffset
            )
    } else {
        Modifier
    }

    Surface(
        modifier = modifier
            .then(shadowModifier)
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
 * Minimum 48dp accessible manga ink button with optional hard offset shadow.
 */
@Composable
fun MangaActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = CanonlyTheme.colors.red,
    contentColor: Color = CanonlyTheme.colors.onRed,
    borderColor: Color = CanonlyTheme.colors.border,
    hasShadow: Boolean = false,
    cornerRadius: Dp = 14.dp,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null
) {
    val shadowOffset = CanonlyTheme.spacing.shadowOffsetSmall
    val shadowModifier = if (hasShadow) {
        Modifier
            .padding(end = shadowOffset, bottom = shadowOffset)
            .mangaHardShadow(
                shadowColor = CanonlyTheme.colors.shadow,
                cornerRadius = cornerRadius,
                offsetX = shadowOffset,
                offsetY = shadowOffset
            )
    } else {
        Modifier
    }
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    Surface(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interactionSource,
        modifier = modifier
            .then(shadowModifier)
            .graphicsLayer {
                // The button is pushed down onto its shadow while the finger is on it
                val push = if (isPressed && hasShadow) shadowOffset.toPx() else 0f
                translationX = push
                translationY = push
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
 * Typographic color-block cover with manga diagonal speed-line hatch and halftone dot motif.
 * Strictly zero people or character art.
 */
@Composable
fun HatchedCoverBlock(
    monogram: String,
    accentColor: Color,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 12.dp,
    showHalftoneDots: Boolean = false,
    monogramSize: TextUnit = 18.sp,
    borderColor: Color = CanonlyTheme.colors.border,
    borderWidth: Dp = 2.dp,
    contentOnLight: Color = accentColor.readableInk(),
    overlayTopEnd: (@Composable BoxScope.() -> Unit)? = null
) {
    val shape = RoundedCornerShape(cornerRadius)
    val safeMonogram = monogram.take(3)
    Box(
        modifier = modifier
            .clip(shape)
            .background(accentColor)
            .border(borderWidth, borderColor, shape)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stripeStep = 10.dp.toPx()
            val stripeColor = contentOnLight.copy(alpha = 0.13f)
            clipRect {
                var x = -size.height
                while (x < size.width + size.height) {
                    drawLine(
                        color = stripeColor,
                        start = Offset(x, size.height),
                        end = Offset(x + size.height, 0f),
                        strokeWidth = 3.dp.toPx()
                    )
                    x += stripeStep
                }

                if (showHalftoneDots) {
                    val dotSpacing = 6.dp.toPx()
                    val dotRadius = 1.4.dp.toPx()
                    val startX = 10.dp.toPx()
                    val startY = 10.dp.toPx()
                    for (row in 0..4) {
                        for (col in 0..4) {
                            drawCircle(
                                color = Color.White.copy(alpha = 0.45f),
                                radius = dotRadius,
                                center = Offset(
                                    x = startX + col * dotSpacing,
                                    y = startY + row * dotSpacing
                                )
                            )
                        }
                    }
                }
            }
        }

        if (safeMonogram.isNotEmpty()) {
            Text(
                text = safeMonogram,
                fontFamily = DisplayFontFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = monogramSize,
                color = contentOnLight,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(horizontal = 6.dp, vertical = 5.dp)
            )
        }

        if (overlayTopEnd != null) {
            overlayTopEnd()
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

/**
 * Printed-manga framed anime cover using Coil when an AniList cover URL is available.
 * HatchedCoverBlock is shown only until the image is ready, or when there is no image.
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
    val context = LocalContext.current
    val widthPx = with(LocalDensity.current) { displayWidth.toPx() }
    val imageUrl = remember(coverImageUrl, widthPx) { coverUrlForWidth(coverImageUrl, widthPx) }
    var isImageReady by remember(imageUrl) { mutableStateOf(false) }
    Box(
        modifier = modifier
            .clip(shape)
            .background(accentColor)
    ) {
        if (!isImageReady) {
            HatchedCoverBlock(
                monogram = monogram,
                accentColor = accentColor,
                cornerRadius = cornerRadius,
                monogramSize = monogramSize,
                borderColor = Color.Transparent,
                borderWidth = 0.dp,
                modifier = Modifier.fillMaxSize()
            )
        }
        if (imageUrl != null) {
            val request = remember(context, imageUrl) {
                ImageRequest.Builder(context)
                    .data(imageUrl)
                    .crossfade(true)
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                onSuccess = { isImageReady = true },
                modifier = Modifier.fillMaxSize()
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .border(borderWidth, borderColor, shape)
        )
    }
}

/**
 * Segmented filler map bar: solid ink for Canon episodes, halftone dot pattern for Filler/Recap.
 */
@Composable
fun FillerMapBar(
    episodes: List<Episode>,
    modifier: Modifier = Modifier,
    height: Dp = 26.dp,
    cornerRadius: Dp = 10.dp
) {
    val inkColor = CanonlyTheme.colors.text
    val paperColor = CanonlyTheme.colors.surface
    val borderColor = CanonlyTheme.colors.border
    val fillerDotColor = CanonlyTheme.colors.mutedText

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(cornerRadius))
            .background(paperColor)
            .border(1.5.dp, borderColor, RoundedCornerShape(cornerRadius))
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (episodes.isEmpty()) return@Canvas
            val total = episodes.size.toFloat()
            val segWidth = size.width / total

            // Group consecutive episodes of same canon/non-canon status for crisp rendering
            var startIdx = 0
            while (startIdx < episodes.size) {
                val isCanon = episodes[startIdx].type == EpisodeType.CANON
                var endIdx = startIdx + 1
                while (endIdx < episodes.size && (episodes[endIdx].type == EpisodeType.CANON) == isCanon) {
                    endIdx++
                }
                val left = startIdx * segWidth
                val width = (endIdx - startIdx) * segWidth

                if (isCanon) {
                    drawRect(
                        color = inkColor,
                        topLeft = Offset(left, 0f),
                        size = Size(width + 0.5f, size.height)
                    )
                } else {
                    drawRect(
                        color = paperColor,
                        topLeft = Offset(left, 0f),
                        size = Size(width, size.height)
                    )
                    // Halftone dot grid inside filler block
                    clipRect(left = left, top = 0f, right = left + width, bottom = size.height) {
                        val step = 5.dp.toPx()
                        val dotR = 1.2.dp.toPx()
                        var y = step * 0.6f
                        while (y < size.height) {
                            var x = left + step * 0.5f
                            while (x < left + width) {
                                drawCircle(
                                    color = fillerDotColor,
                                    radius = dotR,
                                    center = Offset(x, y)
                                )
                                x += step
                            }
                            y += step
                        }
                    }
                    // Subtle vertical ink divider
                    if (left > 0f) {
                        drawLine(
                            color = borderColor,
                            start = Offset(left, 0f),
                            end = Offset(left, size.height),
                            strokeWidth = 1.5.dp.toPx()
                        )
                    }
                    if (left + width < size.width) {
                        drawLine(
                            color = borderColor,
                            start = Offset(left + width, 0f),
                            end = Offset(left + width, size.height),
                            strokeWidth = 1.5.dp.toPx()
                        )
                    }
                }
                startIdx = endIdx
            }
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

    val (bgColor, fgColor, borderColor) = when {
        type != EpisodeType.CANON -> Triple(colors.fillerBadgeBg, colors.fillerBadgeFg, colors.cardBorder)
        isUpNext -> Triple(accentColor, accentColor.readableInk(), colors.border)
        isWatched -> Triple(colors.canonBadgeBg, colors.canonBadgeFg, colors.border)
        else -> Triple(colors.surface, colors.text, colors.cardBorder)
    }

    Box(
        modifier = modifier
            .size(34.dp)
            .clip(shape)
            .background(bgColor)
            .border(1.5.dp, borderColor, shape),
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
                tint = if (isNightMode) colors.red else colors.text,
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

/** Logo and AnimeBot tiles sit slightly crooked, like a stamp on paper. */
const val LOGO_TILT_DEGREES = -5f

/**
 * Largest poster size at which a title fits: long titles get smaller, and no word is cut in half.
 */
internal fun posterTitleSize(title: String, availableWidth: Dp): TextUnit {
    val longestWord = title.split(' ').maxOf { it.length }.coerceAtLeast(1)
    val byWord = availableWidth.value / (longestWord * POSTER_LETTER_WIDTH)
    val byLength = when {
        title.length <= 16 -> 32f
        title.length <= 30 -> 25f
        title.length <= 50 -> 20f
        else -> 17f
    }
    return minOf(byWord, byLength).coerceIn(15f, 32f).sp
}

// Average letter width of the display font, as a part of its size
private const val POSTER_LETTER_WIDTH = 0.72f

/**
 * Printed-manga Canonly logo mark (red square with bold C).
 */
@Composable
fun CanonlyLogoBadge(modifier: Modifier = Modifier) {
    val colors = CanonlyTheme.colors
    Box(
        modifier = modifier
            .size(36.dp)
            .rotate(LOGO_TILT_DEGREES)
            .clip(RoundedCornerShape(10.dp))
            .background(colors.red)
            .border(2.dp, colors.border, RoundedCornerShape(10.dp)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "C",
            fontFamily = DisplayFontFamily,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 18.sp,
            color = colors.onRed
        )
    }
}
