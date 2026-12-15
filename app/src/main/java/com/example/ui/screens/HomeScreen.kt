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
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.watchlist.WatchlistUndoSnapshot
import com.example.data.watchlist.resolveAniListIdOrNull
import com.example.model.AiringDay
import com.example.model.Anime
import com.example.model.WatchStatus
import com.example.ui.components.CanonlyLogoBadge
import com.example.ui.components.ConfirmMarkCompletedDialog
import com.example.ui.components.ConfirmRemoveFromListDialog
import com.example.ui.components.DayNightToggleButton
import com.example.ui.components.HatchedCoverBlock
import com.example.ui.components.MangaActionButton
import com.example.ui.components.MangaPanelCard
import com.example.ui.components.WatchlistStatusBottomSheet
import com.example.ui.components.mangaHardShadow
import com.example.ui.theme.CanonlyTheme
import com.example.ui.theme.SpaceGroteskFontFamily
import com.example.ui.viewmodel.HomeUiState
import com.example.ui.viewmodel.ProgressSnackbarEvent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest

@Composable
fun HomeScreen(
    uiState: HomeUiState,
    events: Flow<ProgressSnackbarEvent>,
    onOpenSearch: () -> Unit,
    onOpenCalendar: () -> Unit,
    onOpenAnimeDetail: (String) -> Unit,
    onOpenWatchOrder: (String) -> Unit,
    onMarkNextWatched: (Anime) -> Unit,
    onUndoProgress: (WatchlistUndoSnapshot) -> Unit,
    onConfirmMarkCompleted: () -> Unit,
    onDismissMarkCompleted: () -> Unit,
    onToggleSkipFiller: () -> Unit,
    onOpenWatchlistSheet: (Anime) -> Unit,
    onSaveWatchlistSheet: (WatchStatus, Int?, Int) -> Unit,
    onRequestRemoveFromSheet: () -> Unit,
    onConfirmRemoveFromSheet: () -> Unit,
    onDismissRemoveConfirm: () -> Unit,
    onDismissWatchlistSheet: () -> Unit,
    onToggleNightMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = CanonlyTheme.colors
    val spacing = CanonlyTheme.spacing
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(events) {
        events.collectLatest { event ->
            snackbarHostState.currentSnackbarData?.dismiss()
            when (event) {
                is ProgressSnackbarEvent.Undoable -> {
                    val result = snackbarHostState.showSnackbar(
                        message = event.message,
                        actionLabel = "UNDO",
                        duration = SnackbarDuration.Short
                    )
                    if (result == SnackbarResult.ActionPerformed) {
                        onUndoProgress(event.snapshot)
                    }
                }
                is ProgressSnackbarEvent.Info -> {
                    snackbarHostState.showSnackbar(
                        message = event.message,
                        duration = SnackbarDuration.Short
                    )
                }
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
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

            // Up Next Hero Card OR Friendly Empty State Card
            val hero = uiState.heroAnime
            if (hero != null) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Up next for you",
                            style = MaterialTheme.typography.titleLarge,
                            color = colors.text
                        )
                        HeroUpNextCard(
                            anime = hero,
                            skipFillerEnabled = uiState.preferences.skipFillerEnabled,
                            onCardClick = { onOpenAnimeDetail(hero.id) },
                            onMarkWatched = { onMarkNextWatched(hero) },
                            onSecondaryAction = {
                                if (hero.watchOrder.isNotEmpty()) {
                                    onOpenWatchOrder(hero.id)
                                } else {
                                    onOpenAnimeDetail(hero.id)
                                }
                            }
                        )
                    }
                }
            } else {
                item {
                    HomeEmptyListCard(
                        isListCompletelyEmpty = uiState.isListEmpty,
                        onFindAnime = onOpenSearch
                    )
                }
            }

            // Secondary Watching Mini-Cards
            if (uiState.secondaryWatching.isNotEmpty()) {
                item {
                    if (uiState.secondaryWatching.size <= 2) {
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
                    } else {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(uiState.secondaryWatching, key = { it.id }) { anime ->
                                SecondaryWatchingCard(
                                    anime = anime,
                                    skipFillerEnabled = uiState.preferences.skipFillerEnabled,
                                    onClick = { onOpenAnimeDetail(anime.id) },
                                    modifier = Modifier.width(172.dp)
                                )
                            }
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
                                onOpenSheet = { onOpenWatchlistSheet(anime) }
                            )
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
                shape = RoundedCornerShape(14.dp),
                action = {
                    snackbarData.visuals.actionLabel?.let { label ->
                        Surface(
                            onClick = { snackbarData.performAction() },
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("home_undo_button"),
                            color = Color.Transparent
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.red
                                )
                            }
                        }
                    }
                }
            ) {
                Text(
                    text = snackbarData.visuals.message,
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.onInvertedSurface
                )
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

    uiState.pendingCompletion?.let { prompt ->
        ConfirmMarkCompletedDialog(
            title = prompt.title,
            onConfirm = onConfirmMarkCompleted,
            onDismiss = onDismissMarkCompleted
        )
    }
}

@Composable
private fun HomeEmptyListCard(
    isListCompletelyEmpty: Boolean,
    onFindAnime: () -> Unit
) {
    val colors = CanonlyTheme.colors
    MangaPanelCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("home_empty_list_card"),
        hasShadow = true,
        shadowOffset = 4.dp,
        contentPadding = PaddingValues(18.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = if (isListCompletelyEmpty) {
                    stringResource(R.string.your_list_is_empty)
                } else {
                    "Nothing watching right now"
                },
                style = MaterialTheme.typography.headlineMedium,
                color = colors.text
            )
            Text(
                text = if (isListCompletelyEmpty) {
                    "Search AniList to add shows, skip filler automatically, and track your episodes offline."
                } else {
                    "Pick up a show or find a new anime on AniList to start tracking."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = colors.mutedText
            )
            MangaActionButton(
                text = stringResource(R.string.find_an_anime),
                onClick = onFindAnime,
                containerColor = colors.red,
                contentColor = colors.onRed,
                hasShadow = true,
                modifier = Modifier.testTag("home_find_anime_button"),
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = colors.onRed,
                        modifier = Modifier.size(18.dp)
                    )
                }
            )
        }
    }
}

@Composable
private fun HeroUpNextCard(
    anime: Anime,
    skipFillerEnabled: Boolean,
    onCardClick: () -> Unit,
    onMarkWatched: () -> Unit,
    onSecondaryAction: () -> Unit
) {
    val colors = CanonlyTheme.colors
    val cardInk = if (anime.accentColor.luminance() > 0.62f) Color(0xFF15120F) else Color.White

    val nextEpisodeNum: Int? = if (anime.hasSampleFillerGuide) {
        if (skipFillerEnabled) {
            (anime.nextCanonEpisode ?: anime.nextAnyEpisode)?.number
        } else {
            anime.nextAnyEpisode?.number
        }
    } else {
        val candidate = anime.currentEpisode + 1
        val cap = anime.maxAiredEpisode
        if (cap != null && candidate > cap) null else candidate
    }

    val epLabel = if (nextEpisodeNum != null) {
        "Episode $nextEpisodeNum"
    } else if (anime.knownTotalEpisodes == null && anime.maxAiredEpisode != null) {
        "Up to date"
    } else {
        "Completed!"
    }

    val progress = if (anime.totalEpisodes > 0) {
        anime.watchedCount.toFloat() / anime.totalEpisodes.toFloat()
    } else {
        0f
    }

    val badgeLabel = when {
        anime.hasSampleFillerGuide && anime.hasNoFillerAhead -> "Canon · no filler ahead"
        anime.hasSampleFillerGuide -> "Canon · filler skipped"
        anime.knownTotalEpisodes == null && anime.maxAiredEpisode != null ->
            "Aired up to Ep ${anime.maxAiredEpisode}"
        else -> "Watching · My List"
    }

    val progressText = if (anime.totalEpisodes > 0) {
        "${anime.watchedCount} of ${anime.totalEpisodes} watched · about ${anime.hoursLeftCanon} hrs left"
    } else {
        "${anime.watchedCount} eps watched · Ongoing"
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
                        color = cardInk.copy(alpha = 0.92f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = epLabel,
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 30.sp,
                        lineHeight = 32.sp,
                        color = cardInk,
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
                                contentDescription = "Status badge",
                                tint = anime.accentColor,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = badgeLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = Color(0xFF15120F),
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
                            .background(cardInk.copy(alpha = 0.30f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progress.coerceIn(0.05f, 1f))
                                .height(6.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(cardInk)
                        )
                    }

                    Text(
                        text = progressText,
                        style = MaterialTheme.typography.labelSmall,
                        color = cardInk.copy(alpha = 0.92f),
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
                    text = if (nextEpisodeNum != null) "Mark Ep $nextEpisodeNum watched" else "View episodes",
                    onClick = if (nextEpisodeNum != null) onMarkWatched else onCardClick,
                    containerColor = Color.White,
                    contentColor = Color(0xFF15120F),
                    borderColor = Color(0xFF15120F),
                    hasShadow = false,
                    modifier = Modifier
                        .weight(1.4f)
                        .testTag("hero_mark_watched_button")
                )
                MangaActionButton(
                    text = if (anime.watchOrder.isNotEmpty()) "Watch order" else "Details",
                    onClick = onSecondaryAction,
                    containerColor = anime.accentColor,
                    contentColor = cardInk,
                    borderColor = cardInk.copy(alpha = 0.85f),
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
    val nextEpNum = if (anime.hasSampleFillerGuide) {
        if (skipFillerEnabled) anime.nextCanonEpisode?.number else anime.nextAnyEpisode?.number
    } else {
        val candidate = anime.currentEpisode + 1
        val cap = anime.maxAiredEpisode
        if (cap != null && candidate > cap) null else candidate
    }
    val subLine = when {
        nextEpNum != null && anime.hasSampleFillerGuide -> "Ep $nextEpNum · filler skipped"
        nextEpNum != null -> "Ep $nextEpNum up next"
        else -> "Up to date"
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
    onOpenSheet: () -> Unit
) {
    val colors = CanonlyTheme.colors
    val inList = anime.watchStatus != WatchStatus.NONE
    val canAddToList = anime.resolveAniListIdOrNull() != null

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
                if (canAddToList) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .size(48.dp)
                            .clickable(onClick = onOpenSheet)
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
