package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.Anime
import com.example.model.Episode
import com.example.model.EpisodeType
import com.example.model.WatchStatus
import com.example.ui.components.DayNightToggleButton
import com.example.ui.components.EpisodeTypeBadgeIcon
import com.example.ui.components.FillerMapBar
import com.example.ui.components.MangaActionButton
import com.example.ui.components.MangaPanelCard
import com.example.ui.components.mangaDashedBorder
import com.example.ui.theme.CanonlyTheme
import com.example.ui.theme.SpaceGroteskFontFamily
import com.example.ui.viewmodel.AnimeDetailUiState
import com.example.ui.viewmodel.EpisodeDisplayRow
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AnimeDetailScreen(
    uiState: AnimeDetailUiState,
    onBack: () -> Unit,
    onOpenWatchOrder: (String) -> Unit,
    onAskBot: (String) -> Unit,
    onToggleEpisodeWatched: (Int) -> Unit,
    onToggleBlockExpanded: (Int) -> Unit,
    onCycleWatchStatus: () -> Unit,
    onShowFillerGuide: () -> Unit,
    onDismissFillerGuide: () -> Unit,
    onToggleNightMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = CanonlyTheme.colors
    val spacing = CanonlyTheme.spacing
    val anime = uiState.anime
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    if (anime == null) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(colors.background),
            contentAlignment = Alignment.Center
        ) {
            Text("Anime not found", style = MaterialTheme.typography.titleLarge, color = colors.text)
        }
        return
    }

    val upNextRowIndex = uiState.displayRows.indexOfFirst {
        it is EpisodeDisplayRow.SingleEpisode && it.isUpNext
    }

    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
            .navigationBarsPadding(),
        contentPadding = PaddingValues(bottom = spacing.xxl)
    ) {
        // Accent Color-Block Header (No People/Character Images)
        item {
            DetailHatchedHeader(
                anime = anime,
                isNightMode = uiState.preferences.isNightMode,
                onBack = onBack,
                onCycleWatchStatus = onCycleWatchStatus,
                onToggleNightMode = onToggleNightMode
            )
        }

        // Metrics Row + Filler Map + 3-Way Segment Switcher
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.screenHorizontal, vertical = spacing.md),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // 3 Stat Cards
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    DetailMetricCard(
                        value = anime.canonCount.toString(),
                        label = "Canon eps",
                        inverted = false,
                        modifier = Modifier.weight(1f)
                    )
                    DetailMetricCard(
                        value = anime.skippableCount.toString(),
                        label = "Filler eps",
                        inverted = false,
                        modifier = Modifier.weight(1f)
                    )
                    DetailMetricCard(
                        value = "${anime.hoursSaved} hrs",
                        label = "You save",
                        inverted = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                // Filler Map Header + "What is filler?" button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Filler map",
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.text
                    )
                    Surface(
                        onClick = onShowFillerGuide,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("what_is_filler_button"),
                        shape = RoundedCornerShape(999.dp),
                        color = colors.surface,
                        border = BorderStroke(1.5.dp, colors.border)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Info,
                                contentDescription = "What is filler",
                                tint = colors.text,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "What is filler?",
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.text
                            )
                        }
                    }
                }

                // Segmented Filler Map Bar
                FillerMapBar(
                    episodes = anime.episodes,
                    height = 28.dp,
                    cornerRadius = 10.dp
                )

                // Legend Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Ep 1",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.mutedText
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = colors.text,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Canon",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.mutedText
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FastForward,
                                contentDescription = null,
                                tint = colors.text,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Filler / Recap",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.mutedText
                            )
                        }
                    }
                    Text(
                        text = "Ep ${anime.totalEpisodes}",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.mutedText
                    )
                }

                // 3-Way Segmented Switcher: Episodes | Watch order | Ask bot
                Surface(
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
                            onClick = { /* Active tab */ },
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("detail_tab_episodes"),
                            shape = RoundedCornerShape(10.dp),
                            color = colors.surface,
                            border = BorderStroke(1.5.dp, colors.border)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = "Episodes",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.text
                                )
                            }
                        }
                        Surface(
                            onClick = { onOpenWatchOrder(anime.id) },
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("detail_tab_watch_order"),
                            shape = RoundedCornerShape(10.dp),
                            color = Color.Transparent
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = "Watch order",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.text
                                )
                            }
                        }
                        Surface(
                            onClick = { onAskBot(anime.id) },
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("detail_tab_ask_bot"),
                            shape = RoundedCornerShape(10.dp),
                            color = Color.Transparent
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = "Ask bot",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.text
                                )
                            }
                        }
                    }
                }

                // Spoiler & Folding Status Helper + Jump to Up Next button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    val fillerNote = if (uiState.preferences.skipFillerEnabled) {
                        "Filler is folded away."
                    } else {
                        "All episodes shown."
                    }
                    val titleNote = if (uiState.preferences.hideEpisodeTitles) {
                        "Episode titles are hidden to avoid spoilers."
                    } else {
                        "Episode titles visible."
                    }
                    Text(
                        text = "$fillerNote $titleNote",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.mutedText,
                        modifier = Modifier.weight(1f)
                    )

                    if (upNextRowIndex > 4) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            onClick = {
                                scope.launch {
                                    // Offset by 2 header items in LazyColumn
                                    listState.animateScrollToItem((upNextRowIndex + 2).coerceAtLeast(0))
                                }
                            },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                            shape = RoundedCornerShape(12.dp),
                            color = anime.accentColor,
                            border = BorderStroke(1.5.dp, colors.border)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ArrowDownward,
                                    contentDescription = "Jump to up next",
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Up next",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Color.White
                                )
                            }
                        }
                    }
                }
            }
        }

        // Episode List Rows
        items(
            items = uiState.displayRows,
            key = { row ->
                when (row) {
                    is EpisodeDisplayRow.SingleEpisode -> "ep_${row.episode.number}"
                    is EpisodeDisplayRow.FoldedFillerBlock -> "fold_${row.startNumber}_${row.endNumber}"
                }
            }
        ) { row ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.screenHorizontal, vertical = 5.dp)
            ) {
                when (row) {
                    is EpisodeDisplayRow.SingleEpisode -> {
                        EpisodeRowItem(
                            episode = row.episode,
                            isUpNext = row.isUpNext,
                            hideTitles = uiState.preferences.hideEpisodeTitles,
                            accentColor = anime.accentColor,
                            onToggleWatched = { onToggleEpisodeWatched(row.episode.number) }
                        )
                    }
                    is EpisodeDisplayRow.FoldedFillerBlock -> {
                        FoldedFillerBlockRow(
                            block = row,
                            onExpand = { onToggleBlockExpanded(row.startNumber) }
                        )
                    }
                }
            }
        }
    }

    if (uiState.showFillerGuideDialog) {
        WhatIsFillerDialog(onDismiss = onDismissFillerGuide)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailHatchedHeader(
    anime: Anime,
    isNightMode: Boolean,
    onBack: () -> Unit,
    onCycleWatchStatus: () -> Unit,
    onToggleNightMode: () -> Unit
) {
    val colors = CanonlyTheme.colors

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(anime.accentColor)
    ) {
        // Diagonal manga speed-line hatch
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
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Top Action Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    onClick = onBack,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("detail_back_button"),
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

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DayNightToggleButton(
                        isNightMode = isNightMode,
                        onToggle = onToggleNightMode,
                        compact = true
                    )
                    Surface(
                        onClick = onCycleWatchStatus,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("detail_status_pill"),
                        shape = RoundedCornerShape(999.dp),
                        color = Color(0xFF15120F),
                        border = BorderStroke(1.5.dp, Color.White.copy(alpha = 0.35f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = if (anime.watchStatus == WatchStatus.NONE) {
                                    Icons.Rounded.Add
                                } else {
                                    Icons.Rounded.Check
                                },
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (anime.watchStatus == WatchStatus.NONE) {
                                    "Add to list"
                                } else {
                                    "In my list · ${anime.watchStatus.label}"
                                },
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            // Bold Title
            Text(
                text = anime.title,
                fontFamily = SpaceGroteskFontFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 36.sp,
                lineHeight = 40.sp,
                color = Color.White
            )

            // Metadata Pill Tags
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HeaderMetaPill("${anime.format} · ${anime.year}")
                HeaderMetaPill("${anime.totalEpisodes} episodes")
                HeaderMetaPill(anime.genres.take(2).joinToString(" · "))
            }
        }

        // Bottom crisp ink divider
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
private fun HeaderMetaPill(text: String) {
    val colors = CanonlyTheme.colors
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = colors.surface,
        border = BorderStroke(1.5.dp, colors.border)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = colors.text,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun DetailMetricCard(
    value: String,
    label: String,
    inverted: Boolean,
    modifier: Modifier = Modifier
) {
    val colors = CanonlyTheme.colors
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = if (inverted) colors.invertedSurface else colors.surface,
        border = BorderStroke(2.dp, colors.border)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = value,
                fontFamily = SpaceGroteskFontFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 24.sp,
                color = if (inverted) colors.onInvertedSurface else colors.text,
                maxLines = 1
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = if (inverted) colors.onInvertedSurface.copy(alpha = 0.82f) else colors.mutedText,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun EpisodeRowItem(
    episode: Episode,
    isUpNext: Boolean,
    hideTitles: Boolean,
    accentColor: Color,
    onToggleWatched: () -> Unit
) {
    val colors = CanonlyTheme.colors
    val typeName = when (episode.type) {
        EpisodeType.CANON -> "Canon"
        EpisodeType.FILLER -> "Filler"
        EpisodeType.RECAP -> "Recap"
    }
    val subText = if (isUpNext) {
        "$typeName · up next"
    } else {
        "$typeName · ${episode.durationMinutes} min"
    }
    val titleText = if (hideTitles) {
        "Episode ${episode.number}"
    } else {
        "Ep ${episode.number} · ${episode.title}"
    }

    Surface(
        onClick = onToggleWatched,
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 64.dp)
            .testTag("episode_row_${episode.number}"),
        shape = RoundedCornerShape(16.dp),
        color = colors.surface,
        border = BorderStroke(
            width = if (isUpNext) 2.dp else 1.5.dp,
            color = if (isUpNext) colors.border else colors.lines
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            EpisodeTypeBadgeIcon(
                type = episode.type,
                accentColor = accentColor,
                isWatched = episode.isWatched,
                isUpNext = isUpNext
            )

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = titleText,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (isUpNext) accentColor else colors.mutedText
                )
            }

            if (isUpNext) {
                MangaActionButton(
                    text = "Mark watched",
                    onClick = onToggleWatched,
                    containerColor = accentColor,
                    contentColor = Color.White,
                    borderColor = colors.border,
                    hasShadow = false,
                    cornerRadius = 12.dp
                )
            } else {
                Surface(
                    onClick = onToggleWatched,
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                    color = Color.Transparent
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (episode.isWatched) "Watched" else "Mark",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (episode.isWatched) colors.mutedText else colors.text
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FoldedFillerBlockRow(
    block: EpisodeDisplayRow.FoldedFillerBlock,
    onExpand: () -> Unit
) {
    val colors = CanonlyTheme.colors
    val count = block.episodes.size
    val label = if (block.startNumber == block.endNumber) {
        "Episode ${block.startNumber}"
    } else {
        "Episodes ${block.startNumber}–${block.endNumber}"
    }
    val hasRecap = block.episodes.any { it.type == EpisodeType.RECAP }
    val kindLabel = if (hasRecap && block.episodes.all { it.type == EpisodeType.RECAP }) "recap" else "filler"

    Surface(
        onClick = onExpand,
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 64.dp)
            .mangaDashedBorder(color = colors.border, strokeWidth = 1.5.dp, cornerRadius = 16.dp)
            .testTag("folded_filler_${block.startNumber}"),
        shape = RoundedCornerShape(16.dp),
        color = colors.background
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            EpisodeTypeBadgeIcon(
                type = EpisodeType.FILLER,
                accentColor = colors.red,
                isWatched = false,
                isUpNext = false
            )

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.text
                )
                Text(
                    text = "$count $kindLabel episode${if (count == 1) "" else "s"} skipped",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.mutedText
                )
            }

            Surface(
                onClick = onExpand,
                modifier = Modifier.defaultMinSize(minWidth = 64.dp, minHeight = 48.dp),
                shape = RoundedCornerShape(12.dp),
                color = colors.surface,
                border = BorderStroke(1.5.dp, colors.border)
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Show",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.text
                    )
                }
            }
        }
    }
}

@Composable
private fun WhatIsFillerDialog(onDismiss: () -> Unit) {
    val colors = CanonlyTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        titleContentColor = colors.text,
        textContentColor = colors.text,
        title = {
            Text(
                text = "Canon, Filler & Recap",
                style = MaterialTheme.typography.headlineMedium
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    EpisodeTypeBadgeIcon(
                        type = EpisodeType.CANON,
                        accentColor = colors.red,
                        isWatched = true,
                        isUpNext = false
                    )
                    Text(
                        text = "Canon (✓): Adapts the original manga story. Essential to watch.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.text
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    EpisodeTypeBadgeIcon(
                        type = EpisodeType.FILLER,
                        accentColor = colors.red,
                        isWatched = false,
                        isUpNext = false
                    )
                    Text(
                        text = "Filler / Recap (⏭): Anime-original detours or summary episodes you can safely skip.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.text
                    )
                }
            }
        },
        confirmButton = {
            MangaActionButton(
                text = "Got it",
                onClick = onDismiss,
                containerColor = colors.red,
                contentColor = colors.onRed,
                hasShadow = false
            )
        }
    )
}
