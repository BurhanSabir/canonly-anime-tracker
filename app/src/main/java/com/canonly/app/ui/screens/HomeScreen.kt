package com.canonly.app.ui.screens

import android.content.Context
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.canonly.app.R
import com.canonly.app.data.watchlist.WatchlistUndoSnapshot
import com.canonly.app.data.watchlist.resolveAniListIdOrNull
import com.canonly.app.model.AiringDay
import com.canonly.app.model.Anime
import com.canonly.app.model.RecommendedAnimeItem
import com.canonly.app.model.WatchStatus
import com.canonly.app.ui.components.ArtworkHero
import com.canonly.app.ui.components.ConfirmMarkCompletedDialog
import com.canonly.app.ui.components.ConfirmRemoveFromListDialog
import com.canonly.app.ui.components.MangaActionButton
import com.canonly.app.ui.components.MangaCoverArtwork
import com.canonly.app.ui.components.MangaPanelCard
import com.canonly.app.ui.components.PosterTile
import com.canonly.app.ui.components.ProgressLine
import com.canonly.app.ui.components.QuickRatingBottomSheet
import com.canonly.app.ui.components.RoundArtworkButton
import com.canonly.app.ui.components.SectionHeader
import com.canonly.app.ui.components.StatusBarBackdrop
import com.canonly.app.ui.components.WatchlistStatusBottomSheet
import com.canonly.app.ui.components.posterTitleSize
import com.canonly.app.ui.components.upNextNote
import com.canonly.app.ui.components.watchPosition
import com.canonly.app.ui.theme.AnimeTint
import com.canonly.app.ui.theme.CanonlyTheme
import com.canonly.app.ui.theme.PrintInk
import com.canonly.app.ui.theme.StatusBarOverArtwork
import com.canonly.app.ui.viewmodel.HomeUiState
import com.canonly.app.ui.viewmodel.ProgressSnackbarEvent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest

@Composable
fun HomeScreen(
    uiState: HomeUiState,
    events: Flow<ProgressSnackbarEvent>,
    onOpenSearch: () -> Unit,
    onOpenCalendar: () -> Unit,
    onOpenAnimeDetail: (String) -> Unit,
    onOpenForYou: () -> Unit = {},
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
    onDismissRecommendation: (Int) -> Unit = {},
    onRetrySuggestions: () -> Unit = {},
    onSaveQuickRating: (Int) -> Unit = {},
    onSkipQuickRating: () -> Unit = {},
    onSignInWithGoogle: (Context) -> Unit,
    onDismissSyncBanner: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimeTint(uiState.heroAnime?.accentColor) {
        HomeContent(
            uiState = uiState,
            events = events,
            onOpenSearch = onOpenSearch,
            onOpenCalendar = onOpenCalendar,
            onOpenAnimeDetail = onOpenAnimeDetail,
            onOpenForYou = onOpenForYou,
            onMarkNextWatched = onMarkNextWatched,
            onUndoProgress = onUndoProgress,
            onConfirmMarkCompleted = onConfirmMarkCompleted,
            onDismissMarkCompleted = onDismissMarkCompleted,
            onToggleSkipFiller = onToggleSkipFiller,
            onOpenWatchlistSheet = onOpenWatchlistSheet,
            onSaveWatchlistSheet = onSaveWatchlistSheet,
            onRequestRemoveFromSheet = onRequestRemoveFromSheet,
            onConfirmRemoveFromSheet = onConfirmRemoveFromSheet,
            onDismissRemoveConfirm = onDismissRemoveConfirm,
            onDismissWatchlistSheet = onDismissWatchlistSheet,
            onDismissRecommendation = onDismissRecommendation,
            onRetrySuggestions = onRetrySuggestions,
            onSaveQuickRating = onSaveQuickRating,
            onSkipQuickRating = onSkipQuickRating,
            onSignInWithGoogle = onSignInWithGoogle,
            onDismissSyncBanner = onDismissSyncBanner,
            modifier = modifier
        )
    }
}

@Composable
private fun HomeContent(
    uiState: HomeUiState,
    events: Flow<ProgressSnackbarEvent>,
    onOpenSearch: () -> Unit,
    onOpenCalendar: () -> Unit,
    onOpenAnimeDetail: (String) -> Unit,
    onOpenForYou: () -> Unit,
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
    onDismissRecommendation: (Int) -> Unit,
    onRetrySuggestions: () -> Unit,
    onSaveQuickRating: (Int) -> Unit,
    onSkipQuickRating: () -> Unit,
    onSignInWithGoogle: (Context) -> Unit,
    onDismissSyncBanner: () -> Unit,
    modifier: Modifier
) {
    val colors = CanonlyTheme.colors
    val spacing = CanonlyTheme.spacing
    val context = LocalContext.current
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

    val hero = uiState.heroAnime
    val listState = rememberLazyListState()
    val heroHeightPx = with(LocalDensity.current) { HERO_HEIGHT.toPx() }
    val isOverArtwork by remember(hero != null) {
        derivedStateOf {
            hero != null && listState.firstVisibleItemIndex == 0 &&
                listState.firstVisibleItemScrollOffset < heroHeightPx * 0.8f
        }
    }
    StatusBarOverArtwork(isOverArtwork)
    val side = Modifier.padding(horizontal = spacing.screenHorizontal)
    val rowPadding = PaddingValues(horizontal = spacing.screenHorizontal)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = spacing.xxl),
            verticalArrangement = Arrangement.spacedBy(HOME_SECTION_GAP)
        ) {
            // The show to watch next, or a friendly start for an empty list
            if (hero != null) {
                item(key = "hero") {
                    HomeHero(
                        anime = hero,
                        skipFillerEnabled = uiState.preferences.skipFillerEnabled,
                        onOpenSearch = onOpenSearch,
                        onOpenDetail = { onOpenAnimeDetail(hero.id) },
                        onMarkWatched = { onMarkNextWatched(hero) }
                    )
                }
            } else {
                item(key = "header") {
                    Column(
                        modifier = side
                            .statusBarsPadding()
                            .padding(top = spacing.md),
                        verticalArrangement = Arrangement.spacedBy(20.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "Canonly",
                                style = MaterialTheme.typography.headlineLarge,
                                color = colors.text,
                                modifier = Modifier.weight(1f)
                            )
                            Surface(
                                onClick = onOpenSearch,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("home_search_button"),
                                shape = CircleShape,
                                color = colors.surface
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Search,
                                        contentDescription = "Search",
                                        tint = colors.text,
                                        modifier = Modifier.size(23.dp)
                                    )
                                }
                            }
                        }
                        HomeEmptyListCard(
                            isListCompletelyEmpty = uiState.isListEmpty,
                            onFindAnime = onOpenSearch
                        )
                    }
                }
            }

            if (uiState.showSyncBanner) {
                item {
                    HomeSyncBanner(
                        isBusy = uiState.isAuthBusy,
                        onSignInClick = { onSignInWithGoogle(context) },
                        onDismissClick = onDismissSyncBanner,
                        modifier = side
                    )
                }
            }

            if (uiState.secondaryWatching.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SectionHeader(title = "Continue watching", modifier = side)
                        LazyRow(
                            contentPadding = rowPadding,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(uiState.secondaryWatching, key = { it.id }) { anime ->
                                val skipFiller = uiState.preferences.skipFillerEnabled
                                val next = anime.nextEpisodeNumber(skipFiller)
                                PosterTile(
                                    title = anime.title,
                                    subtitle = if (next != null) "Episode $next" else "Up to date",
                                    coverImageUrl = anime.coverImageUrl,
                                    monogram = anime.monogram,
                                    accentColor = anime.accentColor,
                                    progress = anime.watchPosition(skipFiller),
                                    onClick = { onOpenAnimeDetail(anime.id) },
                                    modifier = Modifier.testTag("secondary_anime_${anime.id}")
                                )
                            }
                        }
                    }
                }
            }

            // Skip filler switch
            item {
                Surface(
                    onClick = onToggleSkipFiller,
                    modifier = side
                        .fillMaxWidth()
                        .testTag("skip_filler_card"),
                    shape = RoundedCornerShape(spacing.cornerMd),
                    color = colors.surface
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Skip filler",
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.text
                            )
                            Text(
                                text = if (uiState.preferences.skipFillerEnabled) {
                                    skipFillerSummary(
                                        episodes = uiState.skippableEpisodeCount,
                                        hours = uiState.skippableHours
                                    )
                                } else {
                                    "Off. Every episode is shown, filler too."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.mutedText
                            )
                        }
                        Switch(
                            checked = uiState.preferences.skipFillerEnabled,
                            onCheckedChange = { onToggleSkipFiller() },
                            modifier = Modifier.testTag("home_skip_filler_switch"),
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = colors.onPrimary,
                                checkedTrackColor = colors.primary,
                                checkedBorderColor = colors.primary,
                                uncheckedThumbColor = colors.mutedText,
                                uncheckedTrackColor = colors.surfaceMuted,
                                uncheckedBorderColor = colors.border
                            )
                        )
                    }
                }
            }

            // New episodes this week (hidden when there is nothing to show)
            if (uiState.airingPreviewDays.isNotEmpty() || uiState.isAiringPreviewLoading) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionHeader(
                            title = "New this week",
                            modifier = side,
                            actionLabel = "See calendar",
                            actionModifier = Modifier.testTag("see_calendar_button"),
                            onAction = onOpenCalendar
                        )
                        if (uiState.airingPreviewDays.isEmpty()) {
                            HomeSuggestionsLoadingTile(label = "Loading new episodes...", modifier = side)
                        } else {
                            LazyRow(
                                contentPadding = rowPadding,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.testTag("home_airing_week_strip")
                            ) {
                                items(uiState.airingPreviewDays, key = { it.id }) { day ->
                                    AiringPreviewTile(day = day, onClick = onOpenCalendar)
                                }
                            }
                        }
                    }
                }
            }

            // For you, or popular shows for a new user
            if (uiState.isNewUserForSuggestions) {
                item {
                    RateThreeAnimeCard(
                        onOpenSearch = onOpenSearch,
                        modifier = side.testTag("home_rate_three_card")
                    )
                }

                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionHeader(
                            title = stringResource(R.string.popular_this_season),
                            modifier = side,
                            actionLabel = stringResource(R.string.for_you_see_all),
                            actionModifier = Modifier.testTag("home_for_you_see_all_button"),
                            onAction = onOpenForYou
                        )
                        when {
                            uiState.isDiscoveryLoading -> HomeSuggestionsLoadingTile(
                                label = "Loading popular anime...",
                                modifier = side.testTag("home_discovery_loading")
                            )
                            uiState.discoveryErrorMessage != null -> HomeSuggestionsErrorTile(
                                message = uiState.discoveryErrorMessage,
                                onRetry = onRetrySuggestions,
                                modifier = side.testTag("home_discovery_retry_button")
                            )
                            else -> RecommendedRow(
                                items = uiState.popularThisSeason,
                                keyPrefix = "pop",
                                showReason = false,
                                onOpenAnimeDetail = onOpenAnimeDetail,
                                onOpenWatchlistSheet = onOpenWatchlistSheet,
                                onDismissRecommendation = onDismissRecommendation,
                                modifier = Modifier.testTag("home_popular_season_strip")
                            )
                        }
                    }
                }

                if (uiState.allTimeFavourites.isNotEmpty()) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            SectionHeader(title = stringResource(R.string.all_time_favourites), modifier = side)
                            RecommendedRow(
                                items = uiState.allTimeFavourites,
                                keyPrefix = "fav",
                                showReason = false,
                                onOpenAnimeDetail = onOpenAnimeDetail,
                                onOpenWatchlistSheet = onOpenWatchlistSheet,
                                onDismissRecommendation = onDismissRecommendation,
                                modifier = Modifier.testTag("home_all_time_favs_strip")
                            )
                        }
                    }
                }
            } else {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionHeader(
                            title = stringResource(R.string.for_you_title),
                            subtitle = stringResource(R.string.for_you_subtitle),
                            modifier = side,
                            actionLabel = stringResource(R.string.for_you_see_all),
                            actionModifier = Modifier.testTag("home_for_you_see_all_button"),
                            onAction = onOpenForYou
                        )
                        when {
                            uiState.isForYouLoading -> HomeSuggestionsLoadingTile(
                                label = "Building your picks...",
                                modifier = side.testTag("home_for_you_loading")
                            )
                            uiState.forYouErrorMessage != null -> HomeSuggestionsErrorTile(
                                message = uiState.forYouErrorMessage,
                                onRetry = onRetrySuggestions,
                                modifier = side.testTag("home_for_you_retry_button")
                            )
                            uiState.forYouItems.isEmpty() -> Text(
                                text = "No fresh recommendations right now. Open See all to refresh.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.mutedText,
                                modifier = side
                            )
                            else -> RecommendedRow(
                                items = uiState.forYouItems.take(12),
                                keyPrefix = "foryou",
                                showReason = true,
                                onOpenAnimeDetail = onOpenAnimeDetail,
                                onOpenWatchlistSheet = onOpenWatchlistSheet,
                                onDismissRecommendation = onDismissRecommendation,
                                modifier = Modifier.testTag("home_for_you_strip")
                            )
                        }
                    }
                }
            }

            val finishedTitle = uiState.becauseFinishedTitle
            if (!finishedTitle.isNullOrBlank() && uiState.becauseFinishedItems.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SectionHeader(
                            title = "Because you finished $finishedTitle",
                            subtitle = "Fans of it also liked",
                            modifier = side
                        )
                        RecommendedRow(
                            items = uiState.becauseFinishedItems,
                            keyPrefix = "fin",
                            showReason = false,
                            onOpenAnimeDetail = onOpenAnimeDetail,
                            onOpenWatchlistSheet = onOpenWatchlistSheet,
                            onDismissRecommendation = onDismissRecommendation,
                            modifier = Modifier.testTag("home_because_finished_strip")
                        )
                    }
                }
            }
        }

        StatusBarBackdrop(visible = !isOverArtwork)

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
                                    color = colors.onInvertedSurface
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
private fun HomeEmptyListCard(
    isListCompletelyEmpty: Boolean,
    onFindAnime: () -> Unit
) {
    val colors = CanonlyTheme.colors
    MangaPanelCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("home_empty_list_card"),
        contentPadding = PaddingValues(18.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = if (isListCompletelyEmpty) {
                    stringResource(R.string.your_list_is_empty)
                } else {
                    "Nothing watching right now"
                },
                style = MaterialTheme.typography.headlineSmall,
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
                containerColor = colors.primary,
                contentColor = colors.onPrimary,
                modifier = Modifier.testTag("home_find_anime_button"),
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = colors.onPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            )
        }
    }
}

@Composable
private fun HomeSyncBanner(
    isBusy: Boolean,
    onSignInClick: () -> Unit,
    onDismissClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = CanonlyTheme.colors
    MangaPanelCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("home_sync_banner"),
        backgroundColor = colors.surface,
        contentPadding = PaddingValues(start = 14.dp, top = 10.dp, end = 6.dp, bottom = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.primary.copy(alpha = 0.14f))
                    .border(1.5.dp, colors.cardBorder, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.CloudUpload,
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = stringResource(R.string.backup_sync_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.text,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Keep your list safe across devices",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.mutedText,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            MangaActionButton(
                text = if (isBusy) "..." else "Sign in",
                onClick = onSignInClick,
                enabled = !isBusy,
                containerColor = colors.invertedSurface,
                contentColor = colors.onInvertedSurface,
                modifier = Modifier.testTag("home_sync_banner_signin"),
                leadingIcon = if (isBusy) {
                    {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = colors.onInvertedSurface,
                            strokeWidth = 2.dp
                        )
                    }
                } else null
            )
            IconButton(
                onClick = onDismissClick,
                modifier = Modifier.testTag("home_sync_banner_dismiss")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Dismiss backup banner",
                    tint = colors.mutedText,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

private val HERO_HEIGHT = 430.dp
private val HOME_SECTION_GAP = 28.dp

@Composable
private fun HomeHero(
    anime: Anime,
    skipFillerEnabled: Boolean,
    onOpenSearch: () -> Unit,
    onOpenDetail: () -> Unit,
    onMarkWatched: () -> Unit
) {
    val colors = CanonlyTheme.colors
    val next = anime.nextEpisodeNumber(skipFillerEnabled)
    val nextLine = when {
        next != null -> "Next is episode $next"
        anime.hasUnairedEpisodes || anime.knownTotalEpisodes == null -> "Up to date"
        else -> "Finished"
    }

    Column(modifier = Modifier.testTag("hero_anime_card")) {
        ArtworkHero(
            coverImageUrl = anime.coverImageUrl,
            accentColor = anime.accentColor,
            contentDescription = "${anime.title} cover",
            height = HERO_HEIGHT,
            modifier = Modifier.clickable(onClickLabel = "Open details", onClick = onOpenDetail)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(start = 20.dp, end = 16.dp, top = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Canonly",
                    style = MaterialTheme.typography.headlineSmall,
                    color = Color.White,
                    modifier = Modifier.weight(1f)
                )
                RoundArtworkButton(
                    icon = Icons.Rounded.Search,
                    contentDescription = "Search",
                    onClick = onOpenSearch,
                    modifier = Modifier.testTag("home_search_button")
                )
            }
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 20.dp, end = 20.dp, top = 130.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val titleSize = posterTitleSize(anime.title, HERO_TITLE_WIDTH, largest = 46f)
                Text(
                    text = anime.title,
                    style = MaterialTheme.typography.displayLarge,
                    fontSize = titleSize,
                    lineHeight = titleSize * 1.06f,
                    color = Color.White,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = nextLine,
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, lineHeight = 22.sp),
                    color = Color.White
                )
            }
        }
        Column(
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = if (colors.isNight) 0.dp else 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ProgressLine(progress = anime.watchPosition(skipFillerEnabled))
            Text(
                text = anime.upNextNote(skipFillerEnabled),
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp),
                color = colors.mutedText
            )
            Row(
                modifier = Modifier.padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (next != null) {
                    MangaActionButton(
                        text = "Mark watched",
                        onClick = onMarkWatched,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("hero_mark_watched_button"),
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = colors.onPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    )
                }
                MangaActionButton(
                    text = "Details",
                    onClick = onOpenDetail,
                    containerColor = colors.surfaceMuted,
                    contentColor = colors.text,
                    modifier = (if (next == null) Modifier.weight(1f) else Modifier).testTag("hero_details_button")
                )
            }
        }
    }
}

// The narrowest phone we design for is 360dp, less the side margins
private val HERO_TITLE_WIDTH = 320.dp

@Composable
private fun RecommendedRow(
    items: List<RecommendedAnimeItem>,
    keyPrefix: String,
    showReason: Boolean,
    onOpenAnimeDetail: (String) -> Unit,
    onOpenWatchlistSheet: (Anime) -> Unit,
    onDismissRecommendation: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = CanonlyTheme.spacing.screenHorizontal),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
    ) {
        items(items = items, key = { "${keyPrefix}_${it.anilistId}" }) { item ->
            RecommendedCoverTile(
                item = item,
                showReason = showReason,
                onOpenDetail = { onOpenAnimeDetail(item.anime.id) },
                onOpenSheet = { onOpenWatchlistSheet(item.anime) },
                onDismiss = { onDismissRecommendation(item.anilistId) }
            )
        }
    }
}

internal fun skipFillerSummary(episodes: Int, hours: Int): String = when {
    episodes <= 0 -> "Filler is skipped in every show you watch"
    hours <= 0 -> "$episodes filler episodes skipped in your shows"
    else -> "$episodes filler episodes skipped, $hours hours saved"
}

@Composable
private fun AiringPreviewTile(
    day: AiringDay,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = CanonlyTheme.colors
    val isHighlighted = day.isToday
    val cardTextColor = if (isHighlighted) colors.onInvertedSurface else colors.text
    val mutedTextColor = if (isHighlighted) {
        colors.onInvertedSurface.copy(alpha = 0.78f)
    } else {
        colors.mutedText
    }

    Surface(
        onClick = onClick,
        modifier = modifier
            .width(172.dp)
            .defaultMinSize(minHeight = 132.dp)
            .testTag("home_airing_day_${day.id}"),
        shape = RoundedCornerShape(14.dp),
        color = if (isHighlighted) colors.invertedSurface else colors.surface
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${day.shortDay.lowercase().replaceFirstChar { it.uppercase() }} ${day.dateNumber}",
                    style = MaterialTheme.typography.labelLarge,
                    color = cardTextColor
                )
                if (day.entries.isNotEmpty()) {
                    Text(
                        text = "${day.entries.size} new",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isHighlighted) colors.onInvertedSurface else colors.primary
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                day.entries.take(3).forEach { entry ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MangaCoverArtwork(
                            coverImageUrl = entry.coverImageUrl,
                            monogram = entry.monogram,
                            accentColor = entry.accentColor,
                            contentDescription = "${entry.title} cover",
                            monogramSize = 8.sp,
                            cornerRadius = 6.dp,
                            modifier = Modifier.size(width = 22.dp, height = 30.dp)
                        )
                        Text(
                            text = entry.title,
                            style = MaterialTheme.typography.labelMedium,
                            color = cardTextColor,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                if (day.entries.size > 3) {
                    Text(
                        text = "+${day.entries.size - 3} more",
                        style = MaterialTheme.typography.labelSmall,
                        color = mutedTextColor
                    )
                }
            }
        }
    }
}

@Composable
private fun RecommendedCoverTile(
    item: RecommendedAnimeItem,
    showReason: Boolean,
    onOpenDetail: () -> Unit,
    onOpenSheet: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = CanonlyTheme.colors
    val anime = item.anime
    val inList = anime.watchStatus != WatchStatus.NONE
    val canAddToList = anime.resolveAniListIdOrNull() != null

    Column(
        modifier = Modifier
            .width(146.dp)
            .clickable(onClick = onOpenDetail)
            .testTag("rec_card_${item.anilistId}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(182.dp)
        ) {
            MangaCoverArtwork(
                coverImageUrl = anime.coverImageUrl,
                monogram = anime.monogram,
                accentColor = anime.accentColor,
                contentDescription = "${anime.title} cover",
                displayWidth = 146.dp,
                monogramSize = 18.sp,
                cornerRadius = 14.dp,
                modifier = Modifier.fillMaxSize()
            )

            // 48.dp touch target for Not Interested dismiss
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(48.dp)
                    .clickable(onClick = onDismiss)
                    .testTag("home_dismiss_rec_${item.anilistId}"),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color(0x9E141416)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.not_interested),
                        tint = Color.White,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }

            if (canAddToList) {
                // 48.dp touch target for + Add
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
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(Color.White),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (inList) Icons.Rounded.Check else Icons.Rounded.Add,
                            contentDescription = if (inList) "In watchlist" else "Add to watchlist",
                            tint = PrintInk,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = anime.title,
            style = MaterialTheme.typography.labelLarge,
            color = colors.text,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (showReason && !item.reasonText.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = item.reasonText,
                style = MaterialTheme.typography.labelSmall,
                color = colors.mutedText,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        } else {
            val epsPart = if (anime.totalEpisodes > 0) "${anime.totalEpisodes} eps" else "Ongoing"
            val scorePart = anime.averageScore?.let { " · $it%" }.orEmpty()
            Text(
                text = "$epsPart$scorePart",
                style = MaterialTheme.typography.labelSmall,
                color = colors.mutedText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun HomeSuggestionsLoadingTile(
    label: String,
    modifier: Modifier = Modifier
) {
    val colors = CanonlyTheme.colors
    MangaPanelCard(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(14.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                color = colors.primary,
                strokeWidth = 2.5.dp
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.text
            )
        }
    }
}

@Composable
private fun HomeSuggestionsErrorTile(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = CanonlyTheme.colors
    MangaPanelCard(
        modifier = modifier.fillMaxWidth(),
        onClick = onRetry,
        contentPadding = PaddingValues(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.WifiOff,
                contentDescription = message,
                tint = colors.primary,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.text,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = Icons.Rounded.Refresh,
                contentDescription = "Retry",
                tint = colors.primary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
