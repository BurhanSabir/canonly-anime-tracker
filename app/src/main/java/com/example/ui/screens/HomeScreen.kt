package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.AiringDay
import com.example.model.Anime
import com.example.model.WatchStatus
import com.example.ui.components.CanonlyLogoBadge
import com.example.ui.components.DayNightToggleButton
import com.example.ui.components.HatchedCoverBlock
import com.example.ui.components.MangaActionButton
import com.example.ui.components.MangaPanelCard
import com.example.ui.components.mangaHardShadow
import com.example.ui.theme.CanonlyTheme
import com.example.ui.theme.SpaceGroteskFontFamily
import com.example.ui.viewmodel.HomeUiState

@Composable
fun HomeScreen(
    uiState: HomeUiState,
    onOpenSearch: () -> Unit,
    onOpenCalendar: () -> Unit,
    onOpenAnimeDetail: (String) -> Unit,
    onOpenWatchOrder: (String) -> Unit,
    onMarkNextWatched: (String) -> Unit,
    onToggleSkipFiller: () -> Unit,
    onToggleAddToList: (String) -> Unit,
    onToggleNightMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = CanonlyTheme.colors
    val spacing = CanonlyTheme.spacing

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background),
        contentPadding = PaddingValues(
            start = spacing.screenHorizontal,
            end = spacing.screenHorizontal,
            top = spacing.md,
            bottom = spacing.xxl
        ),
        verticalArrangement = Arrangement.spacedBy(spacing.sectionGap)
    ) {
        // Brand Top Bar
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CanonlyLogoBadge()
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Canonly",
                        style = MaterialTheme.typography.headlineLarge,
                        color = colors.text
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DayNightToggleButton(
                        isNightMode = uiState.preferences.isNightMode,
                        onToggle = onToggleNightMode,
                        compact = true
                    )
                    Surface(
                        onClick = onOpenSearch,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("home_search_button"),
                        shape = RoundedCornerShape(14.dp),
                        color = colors.surface,
                        border = BorderStroke(spacing.borderThick, colors.border)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = "Open Search",
                                tint = colors.text,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }
        }

        // Up Next Hero Card
        uiState.heroAnime?.let { hero ->
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Up next for you",
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.text
                    )
                    HeroUpNextCard(
                        anime = hero,
                        onCardClick = { onOpenAnimeDetail(hero.id) },
                        onMarkWatched = { onMarkNextWatched(hero.id) },
                        onOpenWatchOrder = { onOpenWatchOrder(hero.id) }
                    )
                }
            }
        }

        // Secondary Watching Mini-Cards
        if (uiState.secondaryWatching.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    uiState.secondaryWatching.forEach { anime ->
                        SecondaryWatchingCard(
                            anime = anime,
                            skipFillerEnabled = uiState.preferences.skipFillerEnabled,
                            onClick = { onOpenAnimeDetail(anime.id) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // Skip Filler Toggle Panel
        item {
            MangaPanelCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("skip_filler_card"),
                hasShadow = true,
                shadowOffset = 4.dp,
                onClick = onToggleSkipFiller
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFFEB7824))
                                .border(1.5.dp, colors.border, RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FastForward,
                                contentDescription = "Skip filler icon",
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = if (uiState.preferences.skipFillerEnabled) {
                                    "Skip filler is on"
                                } else {
                                    "Skip filler is off"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.text
                            )
                            Text(
                                text = if (uiState.preferences.skipFillerEnabled) {
                                    "Naruto: ${uiState.narutoFillerCount} filler eps hidden · ${uiState.narutoHoursSaved} hrs saved"
                                } else {
                                    "Showing all canon & filler episodes"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.mutedText
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = uiState.preferences.skipFillerEnabled,
                        onCheckedChange = { onToggleSkipFiller() },
                        modifier = Modifier.testTag("home_skip_filler_switch"),
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = colors.red,
                            checkedBorderColor = colors.border,
                            uncheckedThumbColor = colors.text,
                            uncheckedTrackColor = colors.surfaceMuted,
                            uncheckedBorderColor = colors.border
                        )
                    )
                }
            }
        }

        // New This Week Strip
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "New this week",
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.text
                    )
                    Surface(
                        onClick = onOpenCalendar,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("see_calendar_button"),
                        color = Color.Transparent
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "See calendar",
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.red
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    uiState.airingPreviewDays.forEach { day ->
                        AiringPreviewTile(
                            day = day,
                            onClick = onOpenCalendar,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // Recommendations Strip
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Column {
                    Text(
                        text = "Because you finished FMA: Brotherhood",
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.text
                    )
                    Text(
                        text = "Fans of it also liked",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.mutedText
                    )
                }

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(uiState.recommendations, key = { it.id }) { anime ->
                        RecommendationCoverTile(
                            anime = anime,
                            onOpenDetail = { onOpenAnimeDetail(anime.id) },
                            onToggleAdd = { onToggleAddToList(anime.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroUpNextCard(
    anime: Anime,
    onCardClick: () -> Unit,
    onMarkWatched: () -> Unit,
    onOpenWatchOrder: () -> Unit
) {
    val colors = CanonlyTheme.colors
    val nextEp = anime.nextCanonEpisode ?: anime.nextAnyEpisode
    val epLabel = if (nextEp != null) "Episode ${nextEp.number}" else "Completed!"
    val progress = if (anime.totalEpisodes > 0) {
        anime.watchedCount.toFloat() / anime.totalEpisodes.toFloat()
    } else {
        0f
    }

    MangaPanelCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("hero_anime_card"),
        backgroundColor = anime.accentColor,
        borderColor = colors.border,
        shadowColor = colors.shadow,
        hasShadow = true,
        onClick = onCardClick,
        contentPadding = PaddingValues(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                HatchedCoverBlock(
                    monogram = anime.monogram,
                    accentColor = anime.accentColor.copy(alpha = 0.85f),
                    showHalftoneDots = true,
                    monogramSize = 24.sp,
                    borderColor = Color.White.copy(alpha = 0.45f),
                    modifier = Modifier.size(width = 92.dp, height = 122.dp)
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = anime.title,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.92f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = epLabel,
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 30.sp,
                        lineHeight = 32.sp,
                        color = Color.White,
                        maxLines = 1
                    )
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = Color.White,
                        border = BorderStroke(1.dp, colors.border)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "Canon badge",
                                tint = anime.accentColor,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = if (anime.hasNoFillerAhead) {
                                    "Canon · no filler ahead"
                                } else {
                                    "Canon · filler skipped"
                                },
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = anime.accentColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(2.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color.White.copy(alpha = 0.30f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progress.coerceIn(0.05f, 1f))
                                .height(6.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color.White)
                        )
                    }

                    Text(
                        text = "${anime.watchedCount} of ${anime.totalEpisodes} watched · about ${anime.hoursLeftCanon} hrs left",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.92f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MangaActionButton(
                    text = if (nextEp != null) "Mark Ep ${nextEp.number} watched" else "View episodes",
                    onClick = if (nextEp != null) onMarkWatched else onCardClick,
                    containerColor = Color.White,
                    contentColor = Color(0xFF15120F),
                    borderColor = Color(0xFF15120F),
                    hasShadow = false,
                    modifier = Modifier
                        .weight(1.4f)
                        .testTag("hero_mark_watched_button")
                )
                MangaActionButton(
                    text = "Watch order",
                    onClick = onOpenWatchOrder,
                    containerColor = anime.accentColor,
                    contentColor = Color.White,
                    borderColor = Color.White.copy(alpha = 0.85f),
                    hasShadow = false,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("hero_watch_order_button")
                )
            }
        }
    }
}

@Composable
private fun SecondaryWatchingCard(
    anime: Anime,
    skipFillerEnabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = CanonlyTheme.colors
    val nextEp = if (skipFillerEnabled) anime.nextCanonEpisode else anime.nextAnyEpisode
    val subLine = when (anime.id) {
        "attack_on_titan" -> "Season 3 · Ep 1"
        else -> if (nextEp != null) "Ep ${nextEp.number} · filler skipped" else "Up to date"
    }

    MangaPanelCard(
        modifier = modifier.testTag("secondary_anime_${anime.id}"),
        hasShadow = true,
        shadowOffset = 4.dp,
        onClick = onClick,
        contentPadding = PaddingValues(10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            HatchedCoverBlock(
                monogram = anime.monogram,
                accentColor = anime.accentColor,
                monogramSize = 11.sp,
                modifier = Modifier.size(width = 44.dp, height = 56.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = anime.title,
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subLine,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.mutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun AiringPreviewTile(
    day: AiringDay,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = CanonlyTheme.colors
    val isHighlighted = day.isToday

    Surface(
        onClick = onClick,
        modifier = modifier
            .padding(end = 4.dp, bottom = 4.dp)
            .mangaHardShadow(
                shadowColor = colors.shadow,
                cornerRadius = 14.dp,
                offsetX = 4.dp,
                offsetY = 4.dp
            )
            .defaultMinSize(minHeight = 76.dp),
        shape = RoundedCornerShape(14.dp),
        color = if (isHighlighted) colors.invertedSurface else colors.surface,
        border = BorderStroke(2.dp, colors.border)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = day.shortDay,
                style = MaterialTheme.typography.labelLarge,
                color = if (isHighlighted) colors.onInvertedSurface else colors.text
            )
            Spacer(modifier = Modifier.height(8.dp))
            if (isHighlighted) {
                Text(
                    text = "Catch up",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onInvertedSurface.copy(alpha = 0.85f),
                    maxLines = 1
                )
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    day.entries.forEach { entry ->
                        Box(
                            modifier = Modifier
                                .size(11.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(entry.accentColor)
                                .border(1.dp, colors.border, RoundedCornerShape(3.dp))
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "${day.entries.size} new",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.mutedText
                )
            }
        }
    }
}

@Composable
private fun RecommendationCoverTile(
    anime: Anime,
    onOpenDetail: () -> Unit,
    onToggleAdd: () -> Unit
) {
    val colors = CanonlyTheme.colors
    val inList = anime.watchStatus != WatchStatus.NONE

    Column(
        modifier = Modifier
            .width(130.dp)
            .clickable(onClick = onOpenDetail)
            .testTag("rec_card_${anime.id}")
    ) {
        HatchedCoverBlock(
            monogram = anime.monogram,
            accentColor = anime.accentColor,
            monogramSize = 15.sp,
            cornerRadius = 14.dp,
            borderWidth = 2.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(end = 4.dp, bottom = 4.dp)
                .mangaHardShadow(
                    shadowColor = colors.shadow,
                    cornerRadius = 14.dp,
                    offsetX = 4.dp,
                    offsetY = 4.dp
                )
                .height(86.dp),
            overlayTopEnd = {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(48.dp)
                        .clickable(onClick = onToggleAdd)
                        .testTag("rec_add_${anime.id}"),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(if (inList) colors.invertedSurface else Color.White)
                            .border(1.5.dp, Color(0xFF15120F), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (inList) Icons.Rounded.Check else Icons.Rounded.Add,
                            contentDescription = if (inList) "In watchlist" else "Add to watchlist",
                            tint = if (inList) colors.onInvertedSurface else Color(0xFF15120F),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = anime.title,
            style = MaterialTheme.typography.labelLarge,
            color = colors.text,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}
