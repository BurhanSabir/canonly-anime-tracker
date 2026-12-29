package com.canonly.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.canonly.app.R
import com.canonly.app.data.watchlist.WatchlistUndoSnapshot
import com.canonly.app.model.Anime
import com.canonly.app.model.WatchStatus
import com.canonly.app.ui.components.ConfirmMarkCompletedDialog
import com.canonly.app.ui.components.MangaActionButton
import com.canonly.app.ui.components.MangaCoverArtwork
import com.canonly.app.ui.components.MangaPanelCard
import com.canonly.app.ui.components.ProgressLine
import com.canonly.app.ui.components.QuickRatingBottomSheet
import com.canonly.app.ui.components.RollingEpisodeNumber
import com.canonly.app.ui.components.watchPosition
import com.canonly.app.ui.theme.CanonlyTheme
import com.canonly.app.ui.theme.readableInk
import com.canonly.app.ui.theme.vividOn
import com.canonly.app.ui.viewmodel.MyListSort
import com.canonly.app.ui.viewmodel.MyListTab
import com.canonly.app.ui.viewmodel.MyListUiState
import com.canonly.app.ui.viewmodel.ProgressSnackbarEvent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest

@Composable
fun MyListScreen(
    uiState: MyListUiState,
    events: Flow<ProgressSnackbarEvent>,
    onSelectTab: (MyListTab) -> Unit,
    onSelectSort: (MyListSort) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenAnimeDetail: (String) -> Unit,
    onMarkNextWatched: (Anime) -> Unit,
    onUndoProgress: (WatchlistUndoSnapshot) -> Unit,
    onConfirmMarkCompleted: () -> Unit,
    onDismissMarkCompleted: () -> Unit,
    onSaveQuickRating: (Int) -> Unit,
    onSkipQuickRating: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = CanonlyTheme.colors
    val spacing = CanonlyTheme.spacing
    val snackbarHostState = remember { SnackbarHostState() }
    val listState = rememberLazyGridState()
    // Shows being watched are big, because that is where the work is. The rest is a library.
    val columns = if (uiState.selectedTab == MyListTab.WATCHING) 140.dp else 96.dp

    LaunchedEffect(events) {
        events.collectLatest { event ->
            snackbarHostState.currentSnackbarData?.dismiss()
            when (event) {
                is ProgressSnackbarEvent.Undoable -> {
                    val result = snackbarHostState.showSnackbar(event.message, "UNDO", duration = SnackbarDuration.Short)
                    if (result == SnackbarResult.ActionPerformed) onUndoProgress(event.snapshot)
                }
                is ProgressSnackbarEvent.Info ->
                    snackbarHostState.showSnackbar(event.message, duration = SnackbarDuration.Short)
            }
        }
    }

    // A new tab or order starts from the top
    var shownView by remember { mutableStateOf(uiState.selectedTab to uiState.sort) }
    LaunchedEffect(uiState.selectedTab, uiState.sort) {
        val view = uiState.selectedTab to uiState.sort
        if (view != shownView) {
            shownView = view
            listState.scrollToItem(0)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            MyListHeader(totalCount = uiState.totalCount, onOpenSearch = onOpenSearch)
            MyListTabs(uiState = uiState, onSelectTab = onSelectTab)

            LazyVerticalGrid(
                columns = GridCells.Adaptive(columns),
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("my_list"),
                contentPadding = PaddingValues(
                    start = spacing.screenHorizontal,
                    end = spacing.screenHorizontal,
                    bottom = spacing.xxl
                ),
                verticalArrangement = Arrangement.spacedBy(20.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when {
                    uiState.isLoading -> item(key = "loading", span = { GridItemSpan(maxLineSpan) }) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = colors.primary, strokeWidth = 3.dp)
                        }
                    }
                    uiState.shows.isEmpty() -> item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                        MyListEmptyCard(
                            isWholeListEmpty = uiState.totalCount == 0,
                            tab = uiState.selectedTab,
                            onOpenSearch = onOpenSearch,
                            onOpenProfile = onOpenProfile
                        )
                    }
                    else -> {
                        item(key = "sort", span = { GridItemSpan(maxLineSpan) }) {
                            MyListSortRow(tab = uiState.selectedTab, sort = uiState.sort, onSelectSort = onSelectSort)
                        }
                        items(uiState.shows, key = { it.anilistId ?: it.id }) { anime ->
                            MyListShowTile(
                                anime = anime,
                                isLarge = uiState.selectedTab == MyListTab.WATCHING,
                                skipFillerEnabled = uiState.skipFillerEnabled,
                                onClick = { onOpenAnimeDetail(anime.id) },
                                onMarkNextWatched = { onMarkNextWatched(anime) },
                                modifier = Modifier.animateItem()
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
        ) { data ->
            Snackbar(
                snackbarData = data,
                containerColor = colors.invertedSurface,
                contentColor = colors.onInvertedSurface,
                actionColor = colors.onInvertedSurface,
                shape = RoundedCornerShape(14.dp)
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
private fun MyListHeader(totalCount: Int, onOpenSearch: () -> Unit) {
    val colors = CanonlyTheme.colors
    val spacing = CanonlyTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = spacing.screenHorizontal, end = spacing.screenHorizontal, top = spacing.md),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = "My list", style = MaterialTheme.typography.displayLarge, color = colors.text)
            Text(
                text = if (totalCount == 1) "1 show" else "$totalCount shows",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.mutedText
            )
        }
        Surface(
            onClick = onOpenSearch,
            modifier = Modifier
                .size(48.dp)
                .testTag("my_list_search_button"),
            shape = RoundedCornerShape(14.dp),
            color = colors.surface,
            border = BorderStroke(spacing.borderThick, colors.cardBorder)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = "Find an anime to add",
                    tint = colors.text,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

@Composable
private fun MyListTabs(uiState: MyListUiState, onSelectTab: (MyListTab) -> Unit) {
    val colors = CanonlyTheme.colors
    LazyRow(
        contentPadding = PaddingValues(horizontal = CanonlyTheme.spacing.screenHorizontal, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(MyListTab.entries) { tab ->
            val selected = tab == uiState.selectedTab
            val ink = if (selected) colors.onInvertedSurface else colors.text
            Surface(
                onClick = { onSelectTab(tab) },
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("my_list_tab_${tab.name.lowercase()}"),
                shape = RoundedCornerShape(999.dp),
                color = if (selected) colors.invertedSurface else colors.surface,
                border = BorderStroke(1.5.dp, colors.cardBorder)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(text = tab.label, style = MaterialTheme.typography.labelLarge, color = ink)
                    Text(
                        text = (uiState.countByTab[tab] ?: 0).toString(),
                        style = MaterialTheme.typography.labelMedium,
                        color = ink.copy(alpha = 0.72f)
                    )
                }
            }
        }
    }
}

@Composable
private fun MyListSortRow(tab: MyListTab, sort: MyListSort, onSelectSort: (MyListSort) -> Unit) {
    val colors = CanonlyTheme.colors
    var isMenuOpen by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = if (tab == MyListTab.WATCHING) "Tap a tick after each episode" else "",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.mutedText,
            modifier = Modifier.weight(1f)
        )
        Box {
            Surface(
                onClick = { isMenuOpen = true },
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("my_list_sort_button"),
                color = Color.Transparent
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(text = sort.label, style = MaterialTheme.typography.labelLarge, color = colors.text)
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = "Change the order",
                        tint = colors.text,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            DropdownMenu(
                expanded = isMenuOpen,
                onDismissRequest = { isMenuOpen = false },
                containerColor = colors.surface,
                border = BorderStroke(1.5.dp, colors.cardBorder)
            ) {
                MyListSort.entries.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(option.label, style = MaterialTheme.typography.labelLarge, color = colors.text) },
                        onClick = {
                            isMenuOpen = false
                            onSelectSort(option)
                        },
                        trailingIcon = if (option == sort) {
                            { Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = colors.primary) }
                        } else {
                            null
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun MyListEmptyCard(
    isWholeListEmpty: Boolean,
    tab: MyListTab,
    onOpenSearch: () -> Unit,
    onOpenProfile: () -> Unit
) {
    val colors = CanonlyTheme.colors
    MangaPanelCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("my_list_empty_card"),
        contentPadding = PaddingValues(18.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = if (isWholeListEmpty) stringResource(R.string.your_list_is_empty) else "Nothing in ${tab.label}",
                style = MaterialTheme.typography.headlineSmall,
                color = colors.text
            )
            Text(
                text = if (isWholeListEmpty) {
                    "Add the shows you watch. Your list also works offline."
                } else {
                    "Shows you mark as ${tab.label} appear here."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = colors.mutedText
            )
            MangaActionButton(
                text = stringResource(R.string.find_an_anime),
                onClick = onOpenSearch,
                modifier = Modifier.testTag("my_list_find_anime_button"),
                leadingIcon = {
                    Icon(Icons.Rounded.Search, contentDescription = null, tint = colors.onPrimary, modifier = Modifier.size(18.dp))
                }
            )
            if (isWholeListEmpty) {
                MangaActionButton(
                    text = "Import a list you already have",
                    onClick = onOpenProfile,
                    containerColor = colors.surface,
                    contentColor = colors.text,
                    borderColor = colors.cardBorder,
                    modifier = Modifier.testTag("my_list_import_button")
                )
            }
        }
    }
}

@Composable
private fun MyListShowTile(
    anime: Anime,
    isLarge: Boolean,
    skipFillerEnabled: Boolean,
    onClick: () -> Unit,
    onMarkNextWatched: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = CanonlyTheme.colors
    val isWatching = anime.watchStatus == WatchStatus.WATCHING
    val nextEpisode = if (isWatching) anime.nextEpisodeNumber(skipFillerEnabled) else null
    val onArtwork = remember(anime.accentColor) { anime.accentColor.vividOn(isNight = true) }
    val shape = RoundedCornerShape(if (isLarge) 18.dp else 14.dp)

    Column(
        modifier = modifier
            .clickable(onClick = onClick)
            .testTag("my_list_show_${anime.id}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.7f)
                .clip(shape)
        ) {
            MangaCoverArtwork(
                coverImageUrl = anime.coverImageUrl,
                monogram = anime.monogram,
                accentColor = anime.accentColor,
                contentDescription = "${anime.title} cover",
                cornerRadius = 0.dp,
                monogramSize = 22.sp,
                displayWidth = if (isLarge) 170.dp else 112.dp,
                modifier = Modifier.fillMaxSize()
            )
            if (nextEpisode != null) {
                Box(modifier = Modifier.matchParentSize().background(TILE_SHADE))
                RollingEpisodeNumber(
                    show = anime.id,
                    number = nextEpisode,
                    // Longer numbers are smaller, so they never reach the tick
                    size = when {
                        nextEpisode > 999 -> 32.dp
                        nextEpisode > 99 -> 42.dp
                        else -> 52.dp
                    },
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 12.dp, bottom = 8.dp)
                )
                Surface(
                    onClick = onMarkNextWatched,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .size(48.dp)
                        .testTag("my_list_mark_${anime.id}"),
                    shape = CircleShape,
                    color = onArtwork
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Mark episode $nextEpisode watched",
                            tint = onArtwork.readableInk(),
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }
        }
        Column(modifier = Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (isWatching) {
                ProgressLine(
                    progress = anime.watchPosition(skipFillerEnabled),
                    color = remember(anime.accentColor, colors.isNight) { anime.accentColor.vividOn(colors.isNight) },
                    modifier = Modifier.padding(bottom = 6.dp)
                )
            }
            Text(
                text = anime.title,
                style = MaterialTheme.typography.titleMedium.copy(fontSize = if (isLarge) 15.sp else 13.sp),
                color = colors.text,
                maxLines = if (isLarge) 1 else 2,
                overflow = TextOverflow.Ellipsis
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = myListProgressText(anime.watchStatus, anime.watchedCount, anime.totalEpisodes, nextEpisode),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.mutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                anime.userRating?.let { rating ->
                    Icon(
                        imageVector = Icons.Rounded.Star,
                        contentDescription = "Your rating",
                        tint = colors.text,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(text = "$rating", style = MaterialTheme.typography.labelMedium, color = colors.text)
                }
            }
        }
    }
}

// Darkens the lower part of a cover, so the number is readable on any artwork
private val TILE_SHADE = Brush.verticalGradient(
    0.45f to Color.Transparent,
    1f to Color.Black.copy(alpha = 0.82f)
)

internal fun myListProgressText(status: WatchStatus, watched: Int, total: Int, nextEpisode: Int?): String = when {
    nextEpisode != null && total > 0 -> "Episode $nextEpisode of $total"
    nextEpisode != null -> "Episode $nextEpisode"
    status == WatchStatus.WATCHING -> "Up to date"
    status == WatchStatus.COMPLETED && total > 0 -> if (total == 1) "Watched" else "$total episodes"
    watched > 0 && total > 0 -> "$watched of $total watched"
    watched > 0 -> "$watched watched"
    total > 0 -> "$total episodes"
    else -> "Not started"
}
