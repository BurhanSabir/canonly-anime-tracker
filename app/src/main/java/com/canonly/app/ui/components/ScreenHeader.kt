package com.canonly.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.canonly.app.ui.theme.CanonlyTheme

/**
 * The top of every page: one row, one size, with the skip mark from the app icon after the title.
 * [note] is a few quiet words on the same line, such as "5 shows".
 */
@Composable
fun ScreenHeader(
    title: String,
    modifier: Modifier = Modifier,
    note: String? = null,
    onBack: (() -> Unit)? = null,
    backTestTag: String = "screen_back_button",
    trailing: @Composable RowScope.() -> Unit = {}
) {
    val colors = CanonlyTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 60.dp)
            .padding(start = if (onBack != null) 14.dp else 20.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (onBack != null) {
            RoundArtworkButton(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "Back",
                onClick = onBack,
                modifier = Modifier.testTag(backTestTag),
                isOverArtwork = false
            )
        }
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineLarge,
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .semantics { heading() }
            )
            SkipMark()
            if (note != null) {
                Text(
                    text = note,
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.mutedText,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(start = 2.dp)
                )
            }
        }
        trailing()
    }
}

/** The end of the app icon's C: a small block that is skipped, then the tall one you land on. */
@Composable
fun SkipMark(modifier: Modifier = Modifier, color: Color = CanonlyTheme.colors.primary) {
    Canvas(modifier = modifier.size(width = 13.dp, height = 20.dp)) {
        val small = Size(5.dp.toPx(), 5.dp.toPx())
        val tall = Size(5.dp.toPx(), size.height)
        val round = CornerRadius(2.dp.toPx())
        drawRoundRect(color, topLeft = Offset(0f, (size.height - small.height) / 2), size = small, cornerRadius = round)
        drawRoundRect(color, topLeft = Offset(size.width - tall.width, 0f), size = tall, cornerRadius = round)
    }
}

/**
 * Home's own bar. It floats above the covers on a solid ground, so the name and the search button
 * are readable on every picture, and it stays while the page scrolls.
 */
@Composable
fun FloatingHomeBar(onOpenSearch: () -> Unit, modifier: Modifier = Modifier) {
    val colors = CanonlyTheme.colors
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("home_floating_bar"),
        shape = RoundedCornerShape(20.dp),
        color = colors.background.copy(alpha = 0.95f)
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 5.dp, top = 5.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Canonly",
                    style = MaterialTheme.typography.headlineLarge,
                    color = colors.text,
                    maxLines = 1,
                    softWrap = false
                )
                SkipMark()
            }
            Surface(
                onClick = onOpenSearch,
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("home_search_button"),
                shape = RoundedCornerShape(16.dp),
                color = colors.surfaceMuted
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = colors.text,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(text = "Search", style = MaterialTheme.typography.labelLarge, color = colors.text, maxLines = 1)
                }
            }
        }
    }
}
