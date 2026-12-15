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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.HorizontalDivider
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
import com.example.model.Anime
import com.example.ui.components.CanonlyLogoBadge
import com.example.ui.components.DayNightToggleButton
import com.example.ui.components.HatchedCoverBlock
import com.example.ui.components.MangaPanelCard
import com.example.ui.components.mangaHardShadow
import com.example.ui.theme.CanonlyTheme
import com.example.ui.theme.SpaceGroteskFontFamily
import com.example.ui.viewmodel.ProfileListTab
import com.example.ui.viewmodel.ProfileUiState

@Composable
fun ProfileScreen(
    uiState: ProfileUiState,
    onSelectTab: (ProfileListTab) -> Unit,
    onToggleNightMode: () -> Unit,
    onToggleSkipFiller: () -> Unit,
    onToggleHideTitles: () -> Unit,
    onOpenAnimeDetail: (String) -> Unit,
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
        // Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CanonlyLogoBadge()
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "Profile",
                            style = MaterialTheme.typography.headlineLarge,
                            color = colors.text
                        )
                        Text(
                            text = "Sample mode · Local tracker",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.mutedText
                        )
                    }
                }
                DayNightToggleButton(
                    isNightMode = uiState.preferences.isNightMode,
                    onToggle = onToggleNightMode
                )
            }
        }

        // Watchlist Stats Row
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StatTile(
                    value = uiState.totalEpisodesWatched.toString(),
                    label = "Eps watched",
                    inverted = false,
                    modifier = Modifier.weight(1f)
                )
                StatTile(
                    value = uiState.totalFillerSkipped.toString(),
                    label = "Filler skipped",
                    inverted = false,
                    modifier = Modifier.weight(1f)
                )
                StatTile(
                    value = "${uiState.totalHoursSaved} hrs",
                    label = "Time saved",
                    inverted = true,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Preferences & Spoiler/Filler Controls
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Reading & filler settings",
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.text
                )
                MangaPanelCard(
                    modifier = Modifier.fillMaxWidth(),
                    hasShadow = true,
                    shadowOffset = 4.dp,
                    contentPadding = PaddingValues(0.dp)
                ) {
                    Column {
                        SettingsSwitchRow(
                            title = "Night ink theme",
                            subtitle = if (uiState.preferences.isNightMode) {
                                "Night colors active (#15120F)"
                            } else {
                                "Paper day colors active (#F3EEE4)"
                            },
                            checked = uiState.preferences.isNightMode,
                            onToggle = onToggleNightMode,
                            testTag = "profile_night_switch"
                        )
                        HorizontalDivider(color = colors.lines, thickness = 1.dp)
                        SettingsSwitchRow(
                            title = "Skip filler by default",
                            subtitle = "Fold filler & recap runs away in episode lists",
                            checked = uiState.preferences.skipFillerEnabled,
                            onToggle = onToggleSkipFiller,
                            testTag = "profile_skip_filler_switch"
                        )
                        HorizontalDivider(color = colors.lines, thickness = 1.dp)
                        SettingsSwitchRow(
                            title = "Hide episode titles",
                            subtitle = "Keep episode numbers spoiler-free",
                            checked = uiState.preferences.hideEpisodeTitles,
                            onToggle = onToggleHideTitles,
                            testTag = "profile_hide_titles_switch"
                        )
                        HorizontalDivider(color = colors.lines, thickness = 1.dp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 14.dp)
                                .testTag("content_filter_status"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Shield,
                                contentDescription = "Hentai & Ecchi blocked",
                                tint = colors.red,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "Hentai & Ecchi blocked",
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.text
                            )
                        }
                    }
                }
            }
        }

        // My Watchlist Tabs
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "My watchlist",
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.text
                )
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
                        ProfileListTab.entries.forEach { tab ->
                            val selected = tab == uiState.selectedTab
                            Surface(
                                onClick = { onSelectTab(tab) },
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("profile_tab_${tab.name.lowercase()}"),
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) colors.surface else Color.Transparent,
                                border = if (selected) BorderStroke(1.5.dp, colors.border) else null
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = tab.label,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (selected) colors.text else colors.mutedText,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Watchlist Items
        items(uiState.watchlistAnime, key = { it.id }) { anime ->
            WatchlistRowCard(
                anime = anime,
                onClick = { onOpenAnimeDetail(anime.id) }
            )
        }
    }
}

@Composable
private fun StatTile(
    value: String,
    label: String,
    inverted: Boolean,
    modifier: Modifier = Modifier
) {
    val colors = CanonlyTheme.colors
    Surface(
        modifier = modifier
            .padding(end = 4.dp, bottom = 4.dp)
            .mangaHardShadow(
                shadowColor = colors.shadow,
                cornerRadius = 16.dp,
                offsetX = 4.dp,
                offsetY = 4.dp
            ),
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
                fontSize = 22.sp,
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
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onToggle: () -> Unit,
    testTag: String
) {
    val colors = CanonlyTheme.colors
    Surface(
        onClick = onToggle,
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp),
        color = Color.Transparent
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.text
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.mutedText
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Switch(
                checked = checked,
                onCheckedChange = { onToggle() },
                modifier = Modifier.testTag(testTag),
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

@Composable
private fun WatchlistRowCard(
    anime: Anime,
    onClick: () -> Unit
) {
    val colors = CanonlyTheme.colors
    val progress = if (anime.totalEpisodes > 0) {
        anime.watchedCount.toFloat() / anime.totalEpisodes.toFloat()
    } else {
        0f
    }

    MangaPanelCard(
        modifier = Modifier.fillMaxWidth(),
        hasShadow = true,
        shadowOffset = 4.dp,
        onClick = onClick,
        contentPadding = PaddingValues(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            HatchedCoverBlock(
                monogram = anime.monogram,
                accentColor = anime.accentColor,
                monogramSize = 12.sp,
                modifier = Modifier.size(width = 54.dp, height = 68.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = anime.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = anime.watchStatus.label,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = colors.red
                    )
                }
                Text(
                    text = if (anime.totalEpisodes > 0) {
                        "${anime.watchedCount} / ${anime.totalEpisodes} eps watched"
                    } else {
                        "${anime.watchedCount} / ? eps · ${anime.format}"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.mutedText
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(colors.surfaceMuted)
                        .border(1.dp, colors.lines, RoundedCornerShape(999.dp))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress.coerceIn(0f, 1f))
                            .height(6.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(anime.accentColor)
                    )
                }
            }
        }
    }
}
