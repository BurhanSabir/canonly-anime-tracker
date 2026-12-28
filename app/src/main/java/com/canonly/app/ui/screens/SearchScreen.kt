package com.canonly.app.ui.screens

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
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.canonly.app.R
import com.canonly.app.model.Anime
import com.canonly.app.model.WatchStatus
import com.canonly.app.ui.components.ConfirmRemoveFromListDialog
import com.canonly.app.ui.components.DayNightToggleButton
import com.canonly.app.ui.components.MangaActionButton
import com.canonly.app.ui.components.MangaCoverArtwork
import com.canonly.app.ui.components.MangaPanelCard
import com.canonly.app.ui.components.QuickRatingBottomSheet
import com.canonly.app.ui.components.WatchlistStatusBottomSheet
import com.canonly.app.ui.theme.CanonlyTheme
import com.canonly.app.ui.viewmodel.SearchContentState
import com.canonly.app.ui.viewmodel.SearchFilterChip
import com.canonly.app.ui.viewmodel.SearchUiState

@Composable
fun SearchScreen(
    uiState: SearchUiState,
    onQueryChange: (String) -> Unit,
    onSelectChip: (SearchFilterChip) -> Unit,
    onRetry: () -> Unit,
    onOpenAnimeDetail: (String) -> Unit,
    onOpenWatchlistSheet: (Anime) -> Unit,
    onSaveWatchlistSheet: (WatchStatus, Int?, Int) -> Unit,
    onRequestRemoveFromSheet: () -> Unit,
    onConfirmRemoveFromSheet: () -> Unit,
    onDismissRemoveConfirm: () -> Unit,
    onDismissWatchlistSheet: () -> Unit,
    onSaveQuickRating: (Int) -> Unit = {},
    onSkipQuickRating: () -> Unit = {},
    onToggleNightMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = CanonlyTheme.colors
    val spacing = CanonlyTheme.spacing

    val subtitleText = when (val state = uiState.contentState) {
        is SearchContentState.Success -> if (state.isTrending) {
            "Trending now · ${state.results.size} titles"
        } else {
            "${state.results.size} results"
        }
        is SearchContentState.Loading -> if (uiState.isTrendingMode) {
            "Loading trending anime..."
        } else {
            "Searching..."
        }
        is SearchContentState.Empty -> "No anime found"
        is SearchContentState.Error -> state.message
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Search",
                        style = MaterialTheme.typography.headlineLarge,
                        color = colors.text
                    )
                    Text(
                        text = subtitleText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.mutedText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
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
                shadowOffset = 4.dp,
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
                                text = "Search anime by name...",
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
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("search_clear_button"),
                            color = Color.Transparent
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

            // AniList Filter Chips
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

            when (val content = uiState.contentState) {
                is SearchContentState.Loading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(spacing.xl),
                        contentAlignment = Alignment.Center
                    ) {
                        MangaPanelCard(
                            modifier = Modifier.testTag("search_loading_card"),
                            hasShadow = true,
                            shadowOffset = 4.dp
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.padding(20.dp)
                            ) {
                                CircularProgressIndicator(
                                    color = colors.red,
                                    strokeWidth = 3.dp,
                                    modifier = Modifier.size(32.dp)
                                )
                                Text(
                                    text = if (uiState.isTrendingMode) {
                                        "Loading trending anime..."
                                    } else {
                                        "Searching..."
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.text
                                )
                            }
                        }
                    }
                }

                is SearchContentState.Empty -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(spacing.xl),
                        contentAlignment = Alignment.Center
                    ) {
                        MangaPanelCard(
                            modifier = Modifier.testTag("search_empty_card"),
                            hasShadow = true,
                            shadowOffset = 4.dp
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(16.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.FilterList,
                                    contentDescription = "No anime found",
                                    tint = colors.red,
                                    modifier = Modifier.size(36.dp)
                                )
                                Text(
                                    text = stringResource(R.string.search_empty_title),
                                    style = MaterialTheme.typography.titleLarge,
                                    color = colors.text,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = if (uiState.selectedChip == SearchFilterChip.ALL) {
                                        "Check the spelling or try another name."
                                    } else {
                                        "You are only searching in ${uiState.selectedChip.label}."
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.mutedText,
                                    textAlign = TextAlign.Center
                                )
                                if (uiState.selectedChip != SearchFilterChip.ALL) {
                                    MangaActionButton(
                                        text = "Search all anime",
                                        onClick = { onSelectChip(SearchFilterChip.ALL) },
                                        hasShadow = false,
                                        modifier = Modifier.testTag("search_all_button")
                                    )
                                }
                            }
                        }
                    }
                }

                is SearchContentState.Error -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(spacing.xl),
                        contentAlignment = Alignment.Center
                    ) {
                        MangaPanelCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("search_error_card"),
                            hasShadow = true,
                            shadowOffset = 4.dp,
                            onClick = onRetry
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.WifiOff,
                                    contentDescription = content.message,
                                    tint = colors.red,
                                    modifier = Modifier.size(36.dp)
                                )
                                Text(
                                    text = content.message,
                                    style = MaterialTheme.typography.titleLarge,
                                    color = colors.text,
                                    textAlign = TextAlign.Center
                                )
                                MangaActionButton(
                                    text = "Tap to retry",
                                    onClick = onRetry,
                                    containerColor = colors.red,
                                    contentColor = colors.onRed,
                                    hasShadow = false,
                                    modifier = Modifier.testTag("search_retry_button"),
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.Refresh,
                                            contentDescription = null,
                                            tint = colors.onRed,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                )
                            }
                        }
                    }
                }

                is SearchContentState.Success -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = spacing.screenHorizontal,
                            end = spacing.screenHorizontal,
                            bottom = spacing.xxl
                        ),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (content.isTrending) {
                            item(key = "trending_header") {
                                Text(
                                    text = stringResource(R.string.search_trending_now),
                                    style = MaterialTheme.typography.titleLarge,
                                    color = colors.text,
                                    modifier = Modifier
                                        .padding(top = 2.dp, bottom = 2.dp)
                                        .testTag("search_trending_header")
                                )
                            }
                        }
                        items(content.results, key = { it.id }) { anime ->
                            SearchResultCard(
                                anime = anime,
                                onOpenDetail = { onOpenAnimeDetail(anime.id) },
                                onOpenSheet = { onOpenWatchlistSheet(anime) }
                            )
                        }
                    }
                }
            }
        }
    }

    uiState.sheetState?.let { sheet ->
        WatchlistStatusBottomSheet(
            target = sheet.target,
            existingEntry = sheet.existingEntry,
            onSave = onSaveWatchlistSheet,
            onRequestRemove = onRequestRemoveFromSheet,
            onDismiss = onDismissWatchlistSheet
        )
        if (sheet.showRemoveConfirm) {
            ConfirmRemoveFromListDialog(
                title = sheet.target.title,
                onConfirm = onConfirmRemoveFromSheet,
                onDismiss = onDismissRemoveConfirm
            )
        }
    }

    uiState.pendingRatingPrompt?.let { prompt ->
        QuickRatingBottomSheet(
            title = prompt.title,
            coverImageUrl = prompt.coverImageUrl,
            accentColorLong = prompt.accentColor,
            initialRating = prompt.initialRating,
            onSaveRating = onSaveQuickRating,
            onSkip = onSkipQuickRating
        )
    }
}

@Composable
private fun SearchResultCard(
    anime: Anime,
    onOpenDetail: () -> Unit,
    onOpenSheet: () -> Unit
) {
    val colors = CanonlyTheme.colors
    val yearLabel = if (anime.year > 0) anime.year.toString() else "TBA"
    val episodesLabel = if (anime.totalEpisodes > 0) "${anime.totalEpisodes} eps" else "Ongoing"
    val metaLine = "$yearLabel · ${anime.format} · $episodesLabel"
    val genreLine = buildString {
        if (anime.genres.isNotEmpty()) {
            append(anime.genres.take(2).joinToString(" · "))
        }
        anime.averageScore?.let { score ->
            if (isNotEmpty()) append(" · ")
            append("${score}%")
        }
    }
    val inList = anime.watchStatus != WatchStatus.NONE
    val buttonBg = if (inList) colors.invertedSurface else anime.accentColor
    val buttonFg = if (inList) {
        colors.onInvertedSurface
    } else if (anime.accentColor.luminance() > 0.62f) {
        Color(0xFF15120F)
    } else {
        Color.White
    }

    MangaPanelCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("search_result_${anime.id}"),
        hasShadow = true,
        shadowOffset = 4.dp,
        onClick = onOpenDetail,
        contentPadding = PaddingValues(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            MangaCoverArtwork(
                coverImageUrl = anime.coverImageUrl,
                monogram = anime.monogram,
                accentColor = anime.accentColor,
                contentDescription = "${anime.title} cover",
                monogramSize = 14.sp,
                modifier = Modifier.size(width = 64.dp, height = 90.dp)
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = anime.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.text,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = metaLine,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.mutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (anime.hasFillerGuide) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = if (anime.skippableCount > 0) Icons.Rounded.FastForward else Icons.Rounded.Check,
                            contentDescription = null,
                            tint = if (anime.skippableCount > 0) colors.red else anime.accentColor,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = when {
                                anime.isLongShowWithNoMalFillerMarked -> stringResource(R.string.no_filler_marked_mal)
                                anime.skippableCount > 0 -> "${anime.canonCount} canon · ${anime.skippableCount} filler"
                                else -> "${anime.canonCount} canon · 0 filler"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else if (genreLine.isNotEmpty()) {
                    Text(
                        text = genreLine,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Surface(
                onClick = onOpenSheet,
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .testTag("search_add_${anime.id}"),
                shape = RoundedCornerShape(12.dp),
                color = buttonBg,
                border = BorderStroke(2.dp, colors.border)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = if (inList) Icons.Rounded.Check else Icons.Rounded.Add,
                        contentDescription = if (inList) anime.watchStatus.label else "Add to list",
                        tint = buttonFg,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (inList) anime.watchStatus.label else "Add",
                        style = MaterialTheme.typography.labelLarge,
                        color = buttonFg,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
