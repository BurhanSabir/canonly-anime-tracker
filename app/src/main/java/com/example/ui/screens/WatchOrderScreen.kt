package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.Anime
import com.example.model.WatchOrderEntry
import com.example.model.WatchOrderKind
import com.example.ui.components.DayNightToggleButton
import com.example.ui.components.MangaActionButton
import com.example.ui.components.MangaPanelCard
import com.example.ui.components.mangaDashedBorder
import com.example.ui.components.mangaHardShadow
import com.example.ui.theme.CanonlyTheme
import com.example.ui.theme.SpaceGroteskFontFamily
import com.example.ui.viewmodel.WatchOrderUiState

@Composable
fun WatchOrderScreen(
    uiState: WatchOrderUiState,
    onBack: () -> Unit,
    onSetIncludeSideStories: (Boolean) -> Unit,
    onToggleStep: (String) -> Unit,
    onAdvanceNext: () -> Unit,
    onToggleNightMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = CanonlyTheme.colors
    val spacing = CanonlyTheme.spacing
    val anime = uiState.anime

    if (anime == null) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(colors.background),
            contentAlignment = Alignment.Center
        ) {
            Text("Watch order unavailable", style = MaterialTheme.typography.titleLarge, color = colors.text)
        }
        return
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
    ) {
        // Accent Header with Progress
        WatchOrderHeader(
            anime = anime,
            completedMain = uiState.completedMainCount,
            totalMain = uiState.totalMainCount,
            isNightMode = uiState.isNightMode,
            onBack = onBack,
            onToggleNightMode = onToggleNightMode
        )

        // Main story vs + Side stories Toggle
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.screenHorizontal, vertical = 14.dp),
            shape = RoundedCornerShape(14.dp),
            color = colors.surfaceMuted
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Surface(
                    onClick = { onSetIncludeSideStories(false) },
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("watch_order_main_tab"),
                    shape = RoundedCornerShape(10.dp),
                    color = if (!uiState.includeSideStories) colors.surface else Color.Transparent,
                    border = if (!uiState.includeSideStories) BorderStroke(1.5.dp, colors.border) else null
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = "Main story",
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.text
                        )
                    }
                }
                Surface(
                    onClick = { onSetIncludeSideStories(true) },
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("watch_order_side_tab"),
                    shape = RoundedCornerShape(10.dp),
                    color = if (uiState.includeSideStories) colors.surface else Color.Transparent,
                    border = if (uiState.includeSideStories) BorderStroke(1.5.dp, colors.border) else null
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = "+ Side stories",
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.text
                        )
                    }
                }
            }
        }

        // Connected Timeline Steps
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(
                start = spacing.screenHorizontal,
                end = spacing.screenHorizontal,
                bottom = spacing.md
            )
        ) {
            itemsIndexed(uiState.visibleSteps, key = { _, step -> step.id }) { index, step ->
                TimelineOrderRow(
                    entry = step,
                    accentColor = anime.accentColor,
                    isFirst = index == 0,
                    isLast = index == uiState.visibleSteps.lastIndex,
                    onClick = { onToggleStep(step.id) }
                )
            }
        }

        // Bottom Sticky CTA
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.background)
                .navigationBarsPadding()
                .padding(horizontal = spacing.screenHorizontal, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MangaActionButton(
                text = uiState.nextContinueLabel,
                onClick = onAdvanceNext,
                containerColor = anime.accentColor,
                contentColor = Color.White,
                borderColor = colors.border,
                hasShadow = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("watch_order_continue_button"),
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            )
            Text(
                text = "Hand-checked guide · sample data",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.mutedText,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun WatchOrderHeader(
    anime: Anime,
    completedMain: Int,
    totalMain: Int,
    isNightMode: Boolean,
    onBack: () -> Unit,
    onToggleNightMode: () -> Unit
) {
    val colors = CanonlyTheme.colors
    val progress = if (totalMain > 0) completedMain.toFloat() / totalMain.toFloat() else 0f

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(anime.accentColor)
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val step = 12.dp.toPx()
            val stripe = Color.White.copy(alpha = 0.12f)
            clipRect {
                var x = -size.height
                while (x < size.width + size.height) {
                    drawLine(
                        color = stripe,
                        start = Offset(x, size.height),
                        end = Offset(x + size.height, 0f),
                        strokeWidth = 3.dp.toPx()
                    )
                    x += step
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        onClick = onBack,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("watch_order_back_button"),
                        shape = RoundedCornerShape(14.dp),
                        color = colors.surface,
                        border = BorderStroke(2.dp, colors.border)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back",
                                tint = colors.text,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = "Watch order",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White
                    )
                }

                DayNightToggleButton(
                    isNightMode = isNightMode,
                    onToggle = onToggleNightMode,
                    compact = true
                )
            }

            Text(
                text = anime.title,
                fontFamily = SpaceGroteskFontFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 32.sp,
                lineHeight = 36.sp,
                color = Color.White
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(7.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.White.copy(alpha = 0.28f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress.coerceIn(0.04f, 1f))
                            .height(7.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color.White)
                    )
                }
                Text(
                    text = "$completedMain of $totalMain done",
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White
                )
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(2.dp)
                .background(colors.border)
        )
    }
}

@Composable
private fun TimelineOrderRow(
    entry: WatchOrderEntry,
    accentColor: Color,
    isFirst: Boolean,
    isLast: Boolean,
    onClick: () -> Unit
) {
    val colors = CanonlyTheme.colors

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
    ) {
        // Vertical Connector + Step Node
        Box(
            modifier = Modifier
                .width(42.dp)
                .fillMaxHeight(),
            contentAlignment = Alignment.Center
        ) {
            // Vertical ink line segments
            Column(modifier = Modifier.fillMaxHeight()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .width(2.dp)
                        .align(Alignment.CenterHorizontally)
                        .background(if (isFirst) Color.Transparent else colors.border)
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .width(2.dp)
                        .align(Alignment.CenterHorizontally)
                        .background(if (isLast) Color.Transparent else colors.border)
                )
            }

            // Node Circle
            TimelineNodeBadge(
                entry = entry,
                accentColor = accentColor
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

        // Step Card
        Box(
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 5.dp)
        ) {
            when {
                entry.isCurrent -> {
                    MangaPanelCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("order_step_${entry.id}"),
                        backgroundColor = accentColor,
                        borderColor = colors.border,
                        hasShadow = true,
                        shadowOffset = 4.dp,
                        onClick = onClick,
                        contentPadding = PaddingValues(12.dp)
                    ) {
                        OrderStepContent(
                            title = entry.title,
                            subtitle = entry.subtitle,
                            badgeText = entry.kind.badgeLabel,
                            titleColor = Color.White,
                            subtitleColor = Color.White.copy(alpha = 0.88f),
                            badgeBg = Color.White,
                            badgeFg = accentColor,
                            badgeBorder = colors.border
                        )
                    }
                }
                entry.kind == WatchOrderKind.RECAP_SKIP -> {
                    Surface(
                        onClick = onClick,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = 4.dp, bottom = 4.dp)
                            .mangaHardShadow(
                                shadowColor = colors.shadow,
                                cornerRadius = 16.dp,
                                offsetX = 4.dp,
                                offsetY = 4.dp
                            )
                            .defaultMinSize(minHeight = 60.dp)
                            .mangaDashedBorder(colors.border, strokeWidth = 2.dp, cornerRadius = 16.dp)
                            .testTag("order_step_${entry.id}"),
                        shape = RoundedCornerShape(16.dp),
                        color = colors.background
                    ) {
                        Box(modifier = Modifier.padding(12.dp)) {
                            OrderStepContent(
                                title = entry.title,
                                subtitle = entry.subtitle,
                                badgeText = entry.kind.badgeLabel,
                                titleColor = colors.text,
                                subtitleColor = colors.mutedText,
                                badgeBg = colors.surface,
                                badgeFg = colors.text,
                                badgeBorder = colors.border
                            )
                        }
                    }
                }
                else -> {
                    MangaPanelCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("order_step_${entry.id}"),
                        backgroundColor = colors.surface,
                        borderColor = colors.border,
                        hasShadow = true,
                        shadowOffset = 4.dp,
                        onClick = onClick,
                        contentPadding = PaddingValues(12.dp)
                    ) {
                        OrderStepContent(
                            title = entry.title,
                            subtitle = entry.subtitle,
                            badgeText = entry.kind.badgeLabel,
                            titleColor = colors.text,
                            subtitleColor = colors.mutedText,
                            badgeBg = colors.surfaceMuted,
                            badgeFg = colors.text,
                            badgeBorder = colors.border
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TimelineNodeBadge(
    entry: WatchOrderEntry,
    accentColor: Color
) {
    val colors = CanonlyTheme.colors
    val size = 32.dp

    when {
        entry.kind == WatchOrderKind.RECAP_SKIP -> {
            Box(
                modifier = Modifier
                    .size(size)
                    .clip(CircleShape)
                    .background(colors.surface)
                    .border(2.dp, colors.border, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.FastForward,
                    contentDescription = "Skip recap",
                    tint = colors.text,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
        entry.isCompleted -> {
            Box(
                modifier = Modifier
                    .size(size)
                    .clip(CircleShape)
                    .background(colors.invertedSurface)
                    .border(2.dp, colors.border, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "Completed",
                    tint = colors.onInvertedSurface,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
        entry.isCurrent -> {
            Box(
                modifier = Modifier
                    .size(size)
                    .clip(CircleShape)
                    .background(accentColor)
                    .border(2.dp, colors.border, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = entry.stepNumber.toString(),
                    fontFamily = SpaceGroteskFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = Color.White
                )
            }
        }
        else -> {
            Box(
                modifier = Modifier
                    .size(size)
                    .clip(CircleShape)
                    .background(colors.surface)
                    .border(2.dp, colors.border, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = entry.stepNumber.toString(),
                    fontFamily = SpaceGroteskFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = colors.text
                )
            }
        }
    }
}

@Composable
private fun OrderStepContent(
    title: String,
    subtitle: String,
    badgeText: String,
    titleColor: Color,
    subtitleColor: Color,
    badgeBg: Color,
    badgeFg: Color,
    badgeBorder: Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = titleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = subtitleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = badgeBg,
            border = BorderStroke(1.dp, badgeBorder)
        ) {
            Text(
                text = badgeText,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = badgeFg,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
            )
        }
    }
}
