package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.anilist.AniListTextUtils
import com.example.model.Anime
import com.example.model.Episode
import com.example.model.EpisodeType
import com.example.model.WatchStatus
import com.example.ui.components.DayNightToggleButton
import com.example.ui.components.EpisodeTypeBadgeIcon
import com.example.ui.components.FillerMapBar
import com.example.ui.components.MangaActionButton
import com.example.ui.components.MangaCoverArtwork
import com.example.ui.components.MangaPanelCard
import com.example.ui.components.mangaDashedBorder
import com.example.ui.components.mangaHardShadow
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
    onRetry: () -> Unit,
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
    val snackbarHostState = remember { SnackbarHostState() }
    val comingSoonMessage = stringResource(R.string.my_list_coming_soon)

    val showComingSoonSnackbar: () -> Unit = {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(
                message = comingSoonMessage,
                duration = SnackbarDuration.Short
            )
        }
    }

    if (anime == null) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .background(colors.background)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(spacing.screenHorizontal)
        ) {
            Spacer(modifier = Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                DetailBackButton(onBack = onBack)
                DayNightToggleButton(
                    isNightMode = uiState.preferences.isNightMode,
                    onToggle = onToggleNightMode,
                    compact = true
                )
            }
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                when {
                    uiState.isBlocked -> {
                        MangaPanelCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("detail_blocked_card"),
                            hasShadow = true,
                            shadowOffset = 4.dp
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(18.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Shield,
                                    contentDescription = "Blocked title",
                                    tint = colors.red,
                                    modifier = Modifier.size(36.dp)
                                )
                                Text(
                                    text = stringResource(R.string.title_unavailable_in_canonly),
                                    style = MaterialTheme.typography.titleLarge,
                                    color = colors.text,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = "Adult, Hentai, and Ecchi titles are filtered out across Canonly.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.mutedText,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }

                    uiState.isLoading -> {
                        MangaPanelCard(hasShadow = true, shadowOffset = 4.dp) {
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
                                    text = "Loading anime details...",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.text
                                )
                            }
                        }
                    }

                    uiState.errorMessage != null -> {
                        MangaPanelCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("detail_error_card"),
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
                                    contentDescription = uiState.errorMessage,
                                    tint = colors.red,
                                    modifier = Modifier.size(36.dp)
                                )
                                Text(
                                    text = uiState.errorMessage,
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
                                    modifier = Modifier.testTag("detail_retry_button"),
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

                    else -> {
                        MangaPanelCard(hasShadow = true, shadowOffset = 4.dp) {
                            Text(
                                text = stringResource(R.string.title_unavailable_in_canonly),
                                style = MaterialTheme.typography.titleLarge,
                                color = colors.text,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
            }
        }
        return
    }

    val upNextRowIndex = uiState.displayRows.indexOfFirst {
        it is EpisodeDisplayRow.SingleEpisode && it.isUpNext
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
            .navigationBarsPadding()
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = spacing.xxl)
        ) {
            // Accent Color-Block Header with Real Cover Artwork (No bannerImage)
            item {
                DetailHatchedHeader(
                    anime = anime,
                    isNightMode = uiState.preferences.isNightMode,
                    onBack = onBack,
                    onStatusAction = if (anime.hasSampleFillerGuide) {
                        onCycleWatchStatus
                    } else {
                        showComingSoonSnackbar
                    },
                    onToggleNightMode = onToggleNightMode
                )
            }

            // Body Section: Next Airing, Synopsis, Offline/Rate-limit Retry, & Filler Guide
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = spacing.screenHorizontal, vertical = spacing.md),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    if (uiState.errorMessage != null) {
                        MangaPanelCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("detail_refresh_error_banner"),
                            hasShadow = true,
                            shadowOffset = 4.dp,
                            onClick = onRetry,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "Retry",
                                    tint = colors.red,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = "${uiState.errorMessage} · Tap to retry",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.text,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    // Next Airing Episode Badge
                    anime.nextAiringEpisode?.let { nextAir ->
                        MangaPanelCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("detail_next_airing_card"),
                            backgroundColor = colors.invertedSurface,
                            hasShadow = true,
                            shadowOffset = 4.dp,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Schedule,
                                    contentDescription = "Next airing episode",
                                    tint = anime.accentColor,
                                    modifier = Modifier.size(20.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Episode ${nextAir.episode} airing ${AniListTextUtils.formatTimeUntilAiring(nextAir.timeUntilAiringSeconds)}",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = colors.onInvertedSurface
                                    )
                                    Text(
                                        text = "AniList schedule",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.onInvertedSurface.copy(alpha = 0.78f)
                                    )
                                }
                            }
                        }
                    }

                    // Synopsis Card (Spoilers & HTML stripped)
                    val synopsis = anime.description?.takeIf { it.isNotBlank() }
                    if (synopsis != null) {
                        var expandedSynopsis by remember(anime.id) { mutableStateOf(false) }
                        MangaPanelCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("detail_synopsis_card"),
                            hasShadow = true,
                            shadowOffset = 4.dp,
                            onClick = { expandedSynopsis = !expandedSynopsis },
                            contentPadding = PaddingValues(14.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Synopsis",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = colors.text
                                    )
                                    Text(
                                        text = if (expandedSynopsis) "Less" else "Read more",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = colors.red
                                    )
                                }
                                Text(
                                    text = synopsis,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.mutedText,
                                    maxLines = if (expandedSynopsis) Int.MAX_VALUE else 4,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    if (anime.hasSampleFillerGuide) {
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
                                fontFamily = SpaceGroteskFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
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
                                fontFamily = SpaceGroteskFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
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
                    } else {
                        // Non-core AniList anime: clean "Filler guide coming soon" manga card
                        MangaPanelCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("filler_coming_soon_card"),
                            hasShadow = true,
                            shadowOffset = 4.dp,
                            contentPadding = PaddingValues(18.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .background(anime.accentColor, RoundedCornerShape(12.dp))
                                        .padding(8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.FastForward,
                                        contentDescription = "Filler guide coming soon",
                                        tint = if (anime.accentColor.luminance() > 0.62f) {
                                            Color(0xFF15120F)
                                        } else {
                                            Color.White
                                        },
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.filler_guide_coming_soon),
                                        style = MaterialTheme.typography.titleLarge,
                                        color = colors.text
                                    )
                                    Text(
                                        text = "Canon & filler episode markers for this title are not mapped yet.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.mutedText
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Episode List Rows (for Core 6 sample filler guides)
            if (anime.hasSampleFillerGuide) {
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
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = spacing.screenHorizontal, vertical = 12.dp)
        ) { snackbarData ->
            Snackbar(
                containerColor = colors.invertedSurface,
                contentColor = colors.onInvertedSurface,
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(
                    text = snackbarData.visuals.message,
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.onInvertedSurface
                )
            }
        }
    }

    if (uiState.showFillerGuideDialog) {
        WhatIsFillerDialog(onDismiss = onDismissFillerGuide)
    }
}

@Composable
private fun DetailBackButton(onBack: () -> Unit) {
    val colors = CanonlyTheme.colors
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
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailHatchedHeader(
    anime: Anime,
    isNightMode: Boolean,
    onBack: () -> Unit,
    onStatusAction: () -> Unit,
    onToggleNightMode: () -> Unit
) {
    val colors = CanonlyTheme.colors
    val headerInk = if (anime.accentColor.luminance() > 0.62f) Color(0xFF15120F) else Color.White
    val hatchColor = headerInk.copy(alpha = 0.12f)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(anime.accentColor)
    ) {
        // Diagonal manga speed-line hatch
        Canvas(modifier = Modifier.matchParentSize()) {
            val step = 12.dp.toPx()
            clipRect {
                var x = -size.height
                while (x < size.width + size.height) {
                    drawLine(
                        color = hatchColor,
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
                DetailBackButton(onBack = onBack)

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
                        onClick = onStatusAction,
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
                                imageVector = if (anime.watchStatus == WatchStatus.NONE || !anime.hasSampleFillerGuide) {
                                    Icons.Rounded.Add
                                } else {
                                    Icons.Rounded.Check
                                },
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (anime.watchStatus == WatchStatus.NONE || !anime.hasSampleFillerGuide) {
                                    "Add"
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

            // Cover Artwork + Bold Title
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                MangaCoverArtwork(
                    coverImageUrl = anime.coverImageUrl,
                    monogram = anime.monogram,
                    accentColor = anime.accentColor,
                    contentDescription = "${anime.title} cover image",
                    monogramSize = 22.sp,
                    cornerRadius = 14.dp,
                    borderColor = colors.border,
                    modifier = Modifier
                        .size(width = 92.dp, height = 130.dp)
                        .mangaHardShadow(
                            shadowColor = colors.shadow,
                            cornerRadius = 14.dp,
                            offsetX = 4.dp,
                            offsetY = 4.dp
                        )
                        .testTag("detail_cover_image")
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    anime.averageScore?.let { score ->
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = Color(0xFF15120F),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.4f))
                        ) {
                            Text(
                                text = "Score $score%",
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Text(
                        text = anime.title,
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 28.sp,
                        lineHeight = 32.sp,
                        color = headerInk,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Metadata Pill Tags
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val seasonOrYear = anime.seasonLabel?.takeIf { it.isNotBlank() }
                    ?: if (anime.year > 0) anime.year.toString() else "TBA"
                HeaderMetaPill("${anime.format} · $seasonOrYear")

                val epPart = if (anime.totalEpisodes > 0) "${anime.totalEpisodes} eps" else "Ongoing"
                val durPart = anime.episodeDurationMinutes?.let { " · $it min" }.orEmpty()
                HeaderMetaPill("$epPart$durPart")

                anime.airingStatus?.takeIf { it.isNotBlank() }?.let { status ->
                    HeaderMetaPill(status)
                }

                if (anime.genres.isNotEmpty()) {
                    HeaderMetaPill(anime.genres.take(3).joinToString(" · "))
                }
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
            .padding(end = 4.dp, bottom = 4.dp)
            .mangaHardShadow(
                shadowColor = colors.shadow,
                cornerRadius = 16.dp,
                offsetX = 4.dp,
                offsetY = 4.dp
            )
            .defaultMinSize(minHeight = 64.dp)
            .testTag("episode_row_${episode.number}"),
        shape = RoundedCornerShape(16.dp),
        color = colors.surface,
        border = BorderStroke(2.dp, colors.border)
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
                    fontFamily = SpaceGroteskFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    lineHeight = 20.sp,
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
            .padding(end = 4.dp, bottom = 4.dp)
            .mangaHardShadow(
                shadowColor = colors.shadow,
                cornerRadius = 16.dp,
                offsetX = 4.dp,
                offsetY = 4.dp
            )
            .defaultMinSize(minHeight = 64.dp)
            .mangaDashedBorder(color = colors.border, strokeWidth = 2.dp, cornerRadius = 16.dp)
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
                    fontFamily = SpaceGroteskFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    lineHeight = 20.sp,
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
