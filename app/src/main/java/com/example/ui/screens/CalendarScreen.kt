package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import com.example.model.AiringEntry
import com.example.ui.components.DayNightToggleButton
import com.example.ui.components.HatchedCoverBlock
import com.example.ui.components.MangaPanelCard
import com.example.ui.components.mangaHardShadow
import com.example.ui.theme.CanonlyTheme
import com.example.ui.theme.SpaceGroteskFontFamily
import com.example.ui.viewmodel.CalendarUiState

@Composable
fun CalendarScreen(
    uiState: CalendarUiState,
    onSelectDay: (String) -> Unit,
    onToggleReminder: (String) -> Unit,
    onOpenAnimeDetail: (String) -> Unit,
    onToggleNightMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = CanonlyTheme.colors
    val spacing = CanonlyTheme.spacing
    val selectedDay = uiState.selectedDay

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
        verticalArrangement = Arrangement.spacedBy(spacing.md)
    ) {
        // Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Airing",
                        style = MaterialTheme.typography.displayLarge,
                        color = colors.text
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "New episodes from your list · Dec 7–13",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.mutedText
                    )
                }
                DayNightToggleButton(
                    isNightMode = uiState.isNightMode,
                    onToggle = onToggleNightMode,
                    compact = true
                )
            }
        }

        // 7-day Horizontal Selector
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                uiState.days.forEach { day ->
                    WeekDayChip(
                        day = day,
                        isSelected = day.id == uiState.selectedDayId,
                        onClick = { onSelectDay(day.id) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Selected Day Heading
        if (selectedDay != null) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = selectedDay.fullDay,
                        style = MaterialTheme.typography.headlineMedium,
                        color = colors.text
                    )
                    Text(
                        text = "${selectedDay.entries.size} new episode${if (selectedDay.entries.size == 1) "" else "s"}",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.red
                    )
                }
            }

            if (selectedDay.entries.isEmpty()) {
                item {
                    MangaPanelCard(
                        modifier = Modifier.fillMaxWidth(),
                        hasShadow = false
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CalendarMonth,
                                contentDescription = "No airing episodes",
                                tint = colors.mutedText,
                                modifier = Modifier.size(32.dp)
                            )
                            Text(
                                text = "No episodes airing on ${selectedDay.fullDay}",
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.text
                            )
                            Text(
                                text = "Check Friday, Saturday, or Sunday for active simulcasts.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.mutedText
                            )
                        }
                    }
                }
            } else {
                items(selectedDay.entries, key = { it.id }) { entry ->
                    AiringEntryCard(
                        entry = entry,
                        onOpenDetail = { onOpenAnimeDetail(entry.animeId) },
                        onToggleReminder = { onToggleReminder(entry.id) }
                    )
                }
            }
        }

        // Footer Note
        item {
            Text(
                text = "Sample airing schedule · Tap the bell to turn a reminder on or off.",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.mutedText,
                modifier = Modifier.padding(top = 12.dp)
            )
        }
    }
}

@Composable
private fun WeekDayChip(
    day: AiringDay,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = CanonlyTheme.colors
    val shape = RoundedCornerShape(12.dp)
    val borderColor = when {
        isSelected -> colors.border
        day.isToday -> colors.red
        else -> colors.border
    }

    val shadowMod = if (isSelected) {
        Modifier
            .padding(end = 2.dp, bottom = 3.dp)
            .mangaHardShadow(
                shadowColor = colors.red,
                cornerRadius = 12.dp,
                offsetX = 2.dp,
                offsetY = 3.dp
            )
    } else {
        Modifier
    }

    Surface(
        onClick = onClick,
        modifier = modifier
            .then(shadowMod)
            .defaultMinSize(minHeight = 68.dp)
            .testTag("calendar_day_${day.id}"),
        shape = shape,
        color = if (isSelected) colors.invertedSurface else colors.surface,
        border = BorderStroke(if (isSelected || day.isToday) 2.dp else 1.5.dp, borderColor)
    ) {
        Column(
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = day.shortDay,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = if (isSelected) colors.onInvertedSurface else colors.text,
                maxLines = 1
            )
            Text(
                text = day.dateNumber,
                fontFamily = SpaceGroteskFontFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 18.sp,
                color = if (isSelected) colors.onInvertedSurface else colors.text
            )
            Row(
                modifier = Modifier.height(10.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                day.entries.forEach { entry ->
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(entry.accentColor)
                            .border(0.8.dp, if (isSelected) colors.onInvertedSurface else colors.border, CircleShape)
                    )
                }
            }
        }
    }
}

@Composable
private fun AiringEntryCard(
    entry: AiringEntry,
    onOpenDetail: () -> Unit,
    onToggleReminder: () -> Unit
) {
    val colors = CanonlyTheme.colors
    MangaPanelCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("airing_card_${entry.id}"),
        hasShadow = false,
        onClick = onOpenDetail,
        contentPadding = PaddingValues(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            HatchedCoverBlock(
                monogram = entry.monogram,
                accentColor = entry.accentColor,
                monogramSize = 11.sp,
                cornerRadius = 12.dp,
                modifier = Modifier.size(width = 62.dp, height = 74.dp)
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.text,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = entry.episodeNote,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.mutedText
                )
            }

            Surface(
                onClick = onToggleReminder,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("reminder_bell_${entry.id}"),
                shape = RoundedCornerShape(14.dp),
                color = if (entry.reminderEnabled) colors.red else colors.surfaceMuted,
                border = BorderStroke(CanonlyTheme.spacing.borderThick, colors.border)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (entry.reminderEnabled) {
                            Icons.Rounded.NotificationsActive
                        } else {
                            Icons.Outlined.NotificationsOff
                        },
                        contentDescription = if (entry.reminderEnabled) {
                            "Reminder active for ${entry.title}"
                        } else {
                            "Reminder off for ${entry.title}"
                        },
                        tint = if (entry.reminderEnabled) colors.onRed else colors.text,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    }
}
