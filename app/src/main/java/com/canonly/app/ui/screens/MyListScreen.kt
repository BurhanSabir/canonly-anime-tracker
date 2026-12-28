package com.canonly.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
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
import com.canonly.app.ui.components.QuickRatingBottomSheet
import com.canonly.app.ui.theme.CanonlyTheme
import com.canonly.app.ui.theme.readableInk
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
    val listState = rememberLazyListState()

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

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("my_list"),
                contentPadding = PaddingValues(
                    start = spacing.screenHorizontal,
                    end = spacing.screenHorizontal,
                    bottom = spacing.xxl
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when {
                    uiState.isLoading -> item(key = "loading") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = colors.red, strokeWidth = 3.dp)
                        }
                    }
                    uiState.shows.isEmpty() -> item(key = "empty") {
                        MyListEmptyCard(
                            isWholeListEmpty = uiState.totalCount == 0,
                            tab = uiState.selectedTab,
                            onOpenSearch = onOpenSearch,
                            onOpenProfile = onOpenProfile
                        )
                    }
                    else -> {
                        item(key = "sort") {
                            MyListSortRow(tab = uiState.selectedTab, sort = uiState.sort, onSelectSort = onSelectSort)
                        }
                        items(uiState.shows, key = { it.anilistId ?: it.id }) { anime ->
                            MyListShowCard(
                                anime = anime,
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
                actionColor = colors.red,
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
                border = BorderStroke(1.5.dp, if (selected) colors.border else colors.cardBorder)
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
            text = if (tab == MyListTab.WATCHING) "Tap the tick after each episode" else "",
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
                            { Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = colors.red) }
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
                hasShadow = isWholeListEmpty,
                modifier = Modifier.testTag("my_list_find_anime_button"),
                leadingIcon = {
                    Icon(Icons.Rounded.Search, contentDescription = null, tint = colors.onRed, modifier = Modifier.size(18.dp))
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
private fun MyListShowCard(
    anime: Anime,
    skipFillerEnabled: Boolean,
    onClick: () -> Unit,
    onMarkNextWatched: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = CanonlyTheme.colors
    val nextEpisode = if (anime.watchStatus == WatchStatus.WATCHING) anime.nextEpisodeNumber(skipFillerEnabled) else null
    val total = anime.totalEpisodes

    MangaPanelCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("my_list_show_${anime.id}"),
        onClick = onClick,
        contentPadding = PaddingValues(10.dp)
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
                monogramSize = 12.sp,
                modifier = Modifier.size(width = 56.dp, height = 78.dp)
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = myListProgressText(anime.watchStatus, anime.watchedCount, total, nextEpisode),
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
                            tint = colors.red,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(text = "$rating", style = MaterialTheme.typography.labelMedium, color = colors.text)
                    }
                }
                if (anime.watchedCount > 0 && total > 0 && anime.watchStatus != WatchStatus.COMPLETED) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(colors.surfaceMuted)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth((anime.watchedCount.toFloat() / total).coerceIn(0.02f, 1f))
                                .height(6.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(anime.accentColor)
                        )
                    }
                }
            }
            if (nextEpisode != null) {
                Surface(
                    onClick = onMarkNextWatched,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("my_list_mark_${anime.id}"),
                    shape = RoundedCornerShape(14.dp),
                    color = anime.accentColor,
                    border = BorderStroke(2.dp, colors.border)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Mark episode $nextEpisode watched",
                            tint = anime.accentColor.readableInk(),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }
    }
}

internal fun myListProgressText(status: WatchStatus, watched: Int, total: Int, nextEpisode: Int?): String = when {
    nextEpisode != null && total > 0 -> "Next: Ep $nextEpisode of $total"
    nextEpisode != null -> "Next: Ep $nextEpisode"
    status == WatchStatus.WATCHING -> "Up to date · Ep $watched"
    status == WatchStatus.COMPLETED && total > 0 -> "All $total episodes watched"
    watched > 0 && total > 0 -> "$watched of $total watched"
    watched > 0 -> "$watched watched"
    total > 0 -> "$total episodes"
    else -> "Not started"
}
