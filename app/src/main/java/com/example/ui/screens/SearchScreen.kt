package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.Anime
import com.example.model.WatchStatus
import com.example.ui.components.DayNightToggleButton
import com.example.ui.components.HatchedCoverBlock
import com.example.ui.components.MangaPanelCard
import com.example.ui.theme.CanonlyTheme
import com.example.ui.viewmodel.SearchFilterChip
import com.example.ui.viewmodel.SearchUiState

@Composable
fun SearchScreen(
    uiState: SearchUiState,
    onQueryChange: (String) -> Unit,
    onSelectChip: (SearchFilterChip) -> Unit,
    onOpenAnimeDetail: (String) -> Unit,
    onAddToList: (String) -> Unit,
    onToggleNightMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = CanonlyTheme.colors
    val spacing = CanonlyTheme.spacing

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
            .padding(top = spacing.md)
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.screenHorizontal),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = "Search",
                    style = MaterialTheme.typography.headlineLarge,
                    color = colors.text
                )
                Text(
                    text = "Safe-filtered catalog · ${uiState.results.size} titles",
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

        Spacer(modifier = Modifier.height(14.dp))

        // Printed-manga Search Input
        MangaPanelCard(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.screenHorizontal),
            hasShadow = true,
            shadowOffset = 3.dp,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = "Search anime",
                    tint = colors.mutedText,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (uiState.query.isEmpty()) {
                        Text(
                            text = "Search Naruto, One Piece, AoT...",
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.mutedText
                        )
                    }
                    BasicTextField(
                        value = uiState.query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.text),
                        cursorBrush = SolidColor(colors.red),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("search_input")
                    )
                }
                if (uiState.query.isNotEmpty()) {
                    Surface(
                        onClick = { onQueryChange("") },
                        modifier = Modifier.size(48.dp),
                        color = androidx.compose.ui.graphics.Color.Transparent
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Clear search",
                                tint = colors.text,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Filter Chips
        LazyRow(
            contentPadding = PaddingValues(horizontal = spacing.screenHorizontal),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(SearchFilterChip.entries) { chip ->
                val selected = chip == uiState.selectedChip
                Surface(
                    onClick = { onSelectChip(chip) },
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("search_chip_${chip.name.lowercase()}"),
                    shape = RoundedCornerShape(999.dp),
                    color = if (selected) colors.invertedSurface else colors.surface,
                    border = BorderStroke(spacing.borderThick, colors.border)
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = chip.label,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (selected) colors.onInvertedSurface else colors.text
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (uiState.results.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(spacing.xl),
                contentAlignment = Alignment.Center
            ) {
                MangaPanelCard(hasShadow = false) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FilterList,
                            contentDescription = "No results",
                            tint = colors.red,
                            modifier = Modifier.size(36.dp)
                        )
                        Text(
                            text = "No matching anime found",
                            style = MaterialTheme.typography.titleLarge,
                            color = colors.text
                        )
                        Text(
                            text = "Try clearing your search or switching back to All.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.mutedText
                        )
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = spacing.screenHorizontal,
                    end = spacing.screenHorizontal,
                    bottom = spacing.xxl
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(uiState.results, key = { it.id }) { anime ->
                    SearchResultCard(
                        anime = anime,
                        onOpenDetail = { onOpenAnimeDetail(anime.id) },
                        onAddToList = { onAddToList(anime.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchResultCard(
    anime: Anime,
    onOpenDetail: () -> Unit,
    onAddToList: () -> Unit
) {
    val colors = CanonlyTheme.colors
    val inList = anime.watchStatus != WatchStatus.NONE

    MangaPanelCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("search_result_${anime.id}"),
        hasShadow = true,
        shadowOffset = 3.dp,
        onClick = onOpenDetail,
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
                monogramSize = 14.sp,
                modifier = Modifier.size(width = 62.dp, height = 78.dp)
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = anime.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${anime.year} · ${anime.totalEpisodes} eps · ${anime.genres.joinToString(" · ")}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.mutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = if (anime.skippableCount > 0) Icons.Rounded.FastForward else Icons.Rounded.Check,
                        contentDescription = null,
                        tint = if (anime.skippableCount > 0) colors.red else anime.accentColor,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = if (anime.skippableCount > 0) {
                            "${anime.canonCount} canon · ${anime.skippableCount} filler/recap"
                        } else {
                            "${anime.canonCount} canon · 0 filler"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.text
                    )
                }
            }

            Surface(
                onClick = if (inList) onOpenDetail else onAddToList,
                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                shape = RoundedCornerShape(12.dp),
                color = if (inList) colors.surfaceMuted else anime.accentColor,
                border = BorderStroke(1.5.dp, colors.border)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = if (inList) Icons.Rounded.Check else Icons.Rounded.Add,
                        contentDescription = if (inList) "In list" else "Add to list",
                        tint = if (inList) colors.text else androidx.compose.ui.graphics.Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (inList) "Saved" else "Add",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (inList) colors.text else androidx.compose.ui.graphics.Color.White
                    )
                }
            }
        }
    }
}
