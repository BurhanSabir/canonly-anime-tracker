package com.canonly.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.canonly.app.ui.theme.CanonlyTheme

// Covers are tall. This keeps the upper part, where the title art and faces are.
private val COVER_FOCUS = BiasAlignment(0f, -0.5f)

/**
 * An anime's cover, edge to edge at the top of a screen. At night it melts into the page. In the
 * day it ends in a soft shadow. Text placed on the lower part is white and readable in both.
 */
@Composable
fun ArtworkHero(
    coverImageUrl: String?,
    accentColor: Color,
    contentDescription: String,
    height: Dp,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val colors = CanonlyTheme.colors
    val context = LocalContext.current
    val url = coverImageUrl?.takeIf { it.isNotBlank() }
    val end = if (colors.isNight) colors.background else Color.Black
    val fade = remember(end, colors.isNight) {
        if (colors.isNight) {
            Brush.verticalGradient(
                0.28f to end.copy(alpha = 0f),
                0.55f to end.copy(alpha = 0.45f),
                0.78f to end.copy(alpha = 0.86f),
                0.97f to end,
                1f to end
            )
        } else {
            Brush.verticalGradient(
                0.35f to end.copy(alpha = 0f),
                0.65f to end.copy(alpha = 0.45f),
                1f to end.copy(alpha = 0.84f)
            )
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = height)
            .clipToBounds() // Without this the cover can show as a thin line under the fade
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(Brush.verticalGradient(listOf(accentColor, lerp(accentColor, Color.Black, 0.7f))))
        )
        if (url != null) {
            val request = remember(context, url) {
                ImageRequest.Builder(context).data(url).crossfade(true).build()
            }
            AsyncImage(
                model = request,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                alignment = COVER_FOCUS,
                filterQuality = FilterQuality.High,
                modifier = Modifier.matchParentSize()
            )
        }
        Box(modifier = Modifier.matchParentSize().background(fade))
        // Keeps the clock and the buttons readable on a bright cover
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(120.dp)
                .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.5f), Color.Transparent)))
        )
        content()
    }
}

/** Artwork height for this window: [wanted], or less on a phone held sideways or a split screen. */
@Composable
fun artworkHeight(wanted: Dp): Dp {
    val windowHeight = LocalConfiguration.current.screenHeightDp.dp
    return minOf(wanted, windowHeight * 0.62f).coerceAtLeast(160.dp)
}

/** Page colour behind the status bar once the artwork has scrolled away. */
@Composable
fun StatusBarBackdrop(visible: Boolean, modifier: Modifier = Modifier) {
    if (!visible) return
    Spacer(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsTopHeight(WindowInsets.statusBars)
            .background(CanonlyTheme.colors.background.copy(alpha = 0.94f))
    )
}

/** Height of [ArtworkTopBar] without the status bar. */
val ARTWORK_TOP_BAR_HEIGHT = 64.dp

/**
 * Buttons that stay at the top of a page with artwork. On the artwork they float. Once it has
 * scrolled away they sit on a plain bar with the [title], so they never cover the page's own buttons.
 */
@Composable
fun ArtworkTopBar(
    title: String,
    isOverArtwork: Boolean,
    modifier: Modifier = Modifier,
    leading: @Composable () -> Unit,
    trailing: @Composable () -> Unit = {}
) {
    val colors = CanonlyTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(if (isOverArtwork) Color.Transparent else colors.background)
            .statusBarsPadding()
            .height(ARTWORK_TOP_BAR_HEIGHT)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        leading()
        Text(
            text = if (isOverArtwork) "" else title,
            style = MaterialTheme.typography.titleMedium,
            color = colors.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        trailing()
    }
}

/** Round button: dark and see-through on artwork, plain on the page. */
@Composable
fun RoundArtworkButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isOverArtwork: Boolean = true
) {
    val colors = CanonlyTheme.colors
    Surface(
        onClick = onClick,
        modifier = modifier.size(48.dp),
        shape = CircleShape,
        color = if (isOverArtwork) Color(0x9E141416) else colors.surface
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (isOverArtwork) Color.White else colors.text,
                modifier = Modifier.size(23.dp)
            )
        }
    }
}

@Composable
fun ProgressLine(
    progress: Float,
    modifier: Modifier = Modifier,
    height: Dp = 4.dp
) {
    val colors = CanonlyTheme.colors
    val shape = RoundedCornerShape(999.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(shape)
            .background(if (colors.isNight) colors.border else colors.lines)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .height(height)
                .clip(shape)
                .background(colors.text)
        )
    }
}

/** A cover with a thin progress line, the title and one line about what is next. */
@Composable
fun PosterTile(
    title: String,
    subtitle: String,
    coverImageUrl: String?,
    monogram: String,
    accentColor: Color,
    progress: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp = 122.dp
) {
    val colors = CanonlyTheme.colors
    Column(modifier = modifier.width(width).clickable(onClick = onClick)) {
        MangaCoverArtwork(
            coverImageUrl = coverImageUrl,
            monogram = monogram,
            accentColor = accentColor,
            contentDescription = "$title cover",
            displayWidth = width,
            monogramSize = 22.sp,
            modifier = Modifier.size(width = width, height = width * 1.42f)
        )
        Spacer(modifier = Modifier.height(9.dp))
        ProgressLine(progress = progress, height = 3.dp)
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = colors.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.mutedText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** Section title with an optional link on the right. */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    actionLabel: String? = null,
    actionModifier: Modifier = Modifier,
    onAction: () -> Unit = {}
) {
    val colors = CanonlyTheme.colors
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleLarge, color = colors.text)
            if (subtitle != null) {
                Text(text = subtitle, style = MaterialTheme.typography.bodyMedium, color = colors.mutedText)
            }
        }
        if (actionLabel != null) {
            Surface(
                onClick = onAction,
                modifier = actionModifier.defaultMinSize(minHeight = 48.dp),
                color = Color.Transparent
            ) {
                Box(contentAlignment = Alignment.CenterEnd, modifier = Modifier.padding(start = 12.dp)) {
                    Text(text = actionLabel, style = MaterialTheme.typography.labelLarge, color = colors.mutedText)
                }
            }
        }
    }
}

@Composable
fun canonlySwitchColors(): SwitchColors {
    val colors = CanonlyTheme.colors
    return SwitchDefaults.colors(
        checkedThumbColor = colors.onPrimary,
        checkedTrackColor = colors.primary,
        checkedBorderColor = colors.primary,
        uncheckedThumbColor = colors.mutedText,
        uncheckedTrackColor = colors.surfaceMuted,
        uncheckedBorderColor = colors.border
    )
}
