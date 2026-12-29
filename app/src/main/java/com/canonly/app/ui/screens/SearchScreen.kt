package com.canonly.app.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.canonly.app.R
import com.canonly.app.model.Anime
import com.canonly.app.model.WatchStatus
import com.canonly.app.ui.components.ConfirmRemoveFromListDialog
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
    onBack: () -> Unit,
    onQueryChange: (String) -> Unit,
    onRememberSearch: () -> Unit = {},
    onClearRecentSearches: () -> Unit = {},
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
    modifier: Modifier = Modifier
) {
    val colors = CanonlyTheme.colors
    val spacing = CanonlyTheme.spacing

    val subtitleText = when (val state = uiState.contentState) {
        is SearchContentState.Success -> when {
            state.isRefreshing -> "Searching..."
            state.isTrending -> "Find a show by any part of its name"
            state.results.size == 1 -> "1 result"
            else -> "${state.results.size} results"
        }
        is SearchContentState.Loading -> if (uiState.isTrendingMode) {
            "Loading trending anime..."
        } else {
            "Searching..."
        }
        is SearchContentState.Empty -> "No anime found"
        is SearchContentState.Error -> state.message
    }

    // The text box keeps its own text, so fast typing never loses a letter
    var input by rememberSaveable(stateSaver = TextFieldValue.Saver) { 
        mutableStateOf(TextFieldValue(uiState.query, TextRange(uiState.query.length)))
    }
    val changeInput: (TextFieldValue) -> Unit = { value ->
        val isNewText = value.text != input.text
        input = value
        if (isNewText) onQueryChange(value.text)
    }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }
    var hasOpened by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (hasOpened) {
            if (input.text != uiState.query) onQueryChange(input.text)
        } else {
            hasOpened = true
            focusRequester.requestFocus()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = spacing.sm)
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.screenHorizontal),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    onClick = onBack,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("search_back_button"),
                    shape = RoundedCornerShape(14.dp),
                    color = colors.surface,
                    border = BorderStroke(spacing.borderThick, colors.cardBorder)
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
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Printed-manga Search Input
            MangaPanelCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.screenHorizontal),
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
                        if (input.text.isEmpty()) {
                            Text(
                                text = "Search anime by name...",
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.mutedText
                            )
                        }
                        BasicTextField(
                            value = input,
                            onValueChange = changeInput,
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(
                                onSearch = {
                                    onRememberSearch()
                                    keyboard?.hide()
                                }
                            ),
                            textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.text),
                            cursorBrush = SolidColor(colors.primary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(focusRequester)
                                .testTag("search_input")
                        )
                    }
                    if (input.text.isNotEmpty()) {
                        Surface(
                            onClick = { changeInput(TextFieldValue("")) },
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
                        border = BorderStroke(spacing.borderThick, colors.cardBorder)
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
                            modifier = Modifier.testTag("search_loading_card")
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.padding(20.dp)
                            ) {
                                CircularProgressIndicator(
                                    color = colors.primary,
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
                            modifier = Modifier.testTag("search_empty_card")
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(16.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.FilterList,
                                    contentDescription = "No anime found",
                                    tint = colors.primary,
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
                                    tint = colors.primary,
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
                                    containerColor = colors.primary,
                                    contentColor = colors.onPrimary,
                                    modifier = Modifier.testTag("search_retry_button"),
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.Refresh,
                                            contentDescription = null,
                                            tint = colors.onPrimary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                )
                            }
                        }
                    }
                }

                is SearchContentState.Success -> {
                    val listState = rememberLazyListState()
                    val resultIds = remember(content.results) { content.results.joinToString(",") { it.id } }
                    var shownIds by rememberSaveable { mutableStateOf(resultIds) }
                    // The list holds on to the row it shows, so better results that arrive above
                    // that row would stay out of sight. Other results always start from the top.
                    SideEffect {
                        if (shownIds != resultIds) {
                            shownIds = resultIds
                            listState.requestScrollToItem(0)
                        }
                    }
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .alpha(if (content.isRefreshing) 0.55f else 1f),
                        contentPadding = PaddingValues(
                            start = spacing.screenHorizontal,
                            end = spacing.screenHorizontal,
                            bottom = spacing.xxl
                        ),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (input.text.isBlank() && uiState.recentSearches.isNotEmpty()) {
                            item(key = "recent_searches") {
                                RecentSearches(
                                    searches = uiState.recentSearches,
                                    onSelect = { text -> changeInput(TextFieldValue(text, TextRange(text.length))) },
                                    onClear = onClearRecentSearches
                                )
                            }
                        }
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
                                onOpenDetail = {
                                    onRememberSearch()
                                    onOpenAnimeDetail(anime.id)
                                },
                                onOpenSheet = {
                                    onRememberSearch()
                                    onOpenWatchlistSheet(anime)
                                }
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecentSearches(
    searches: List<String>,
    onSelect: (String) -> Unit,
    onClear: () -> Unit
) {
    val colors = CanonlyTheme.colors
    Column(modifier = Modifier.testTag("search_recent")) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = "Recent searches", style = MaterialTheme.typography.titleLarge, color = colors.text)
            Surface(
                onClick = onClear,
                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                color = Color.Transparent
            ) {
                Box(contentAlignment = Alignment.CenterEnd) {
                    Text(text = "Clear", style = MaterialTheme.typography.labelLarge, color = colors.primary)
                }
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            searches.forEach { search ->
                Surface(
                    onClick = { onSelect(search) },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = colors.surfaceMuted
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = search,
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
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
    val buttonBg = if (inList) colors.invertedSurface else colors.surfaceMuted
    val buttonFg = if (inList) {
        colors.onInvertedSurface
    } else colors.text

    MangaPanelCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("search_result_${anime.id}"),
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
                            tint = colors.mutedText,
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
                border = BorderStroke(2.dp, colors.cardBorder)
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
