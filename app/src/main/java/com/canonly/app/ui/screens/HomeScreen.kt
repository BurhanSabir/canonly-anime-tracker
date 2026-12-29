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
import androidx.compose.material.icons.rounded.Download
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
import com.canonly.app.model.AiringPick
import com.canonly.app.model.Anime
import com.canonly.app.model.RecommendedAnimeItem
import com.canonly.app.model.WatchStatus
import com.canonly.app.ui.components.ConfirmMarkCompletedDialog
import com.canonly.app.ui.components.ConfirmRemoveFromListDialog
import com.canonly.app.ui.components.EmptyState
import com.canonly.app.ui.components.FloatingHomeBar
import com.canonly.app.ui.components.MangaActionButton
import com.canonly.app.ui.components.MangaCoverArtwork
import com.canonly.app.ui.components.MangaPanelCard
import com.canonly.app.ui.components.QuickRatingBottomSheet
import com.canonly.app.ui.components.SectionHeader
import com.canonly.app.ui.components.StatusBarBackdrop
import com.canonly.app.ui.components.WatchlistStatusBottomSheet
import com.canonly.app.ui.components.artworkHeight
import com.canonly.app.ui.components.canonlySwitchColors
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
    onOpenImport: () -> Unit = {},
    onMarkNextWatched: (Anime) -> Unit,
    onOfferCompletion: (Anime) -> Unit = {},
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
    // Shows with something to watch come before those that are up to date or finished
    val watching = remember(hero, uiState.secondaryWatching, uiState.preferences.skipFillerEnabled) {
        (listOfNotNull(hero) + uiState.secondaryWatching)
            .sortedBy { it.nextEpisodeNumber(uiState.preferences.skipFillerEnabled) == null }
    }
    val discover = uiState.discoverShows
    val hasArtwork = hero != null || discover.isNotEmpty()
    val listState = rememberLazyListState()
    val artworkHeight = artworkHeight(HERO_HEIGHT)
    val heroHeightPx = with(LocalDensity.current) { artworkHeight.toPx() }
    val isOverArtwork by remember(hasArtwork, heroHeightPx) {
        derivedStateOf {
            hasArtwork && listState.firstVisibleItemIndex == 0 &&
                // The bar gets a solid ground just before the title slides under it
                listState.firstVisibleItemScrollOffset < heroHeightPx * 0.24f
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
                    HomeDeck(
                        shows = watching,
                        skipFiller = uiState.preferences.skipFillerEnabled,
                        height = artworkHeight,
                        onOpenDetail = { onOpenAnimeDetail(it.id) },
                        onMarkWatched = onMarkNextWatched,
                        onOfferCompletion = onOfferCompletion
                    )
                }
            } else if (discover.isNotEmpty()) {
                item(key = "discover") {
                    DiscoverDeck(
                        shows = discover,
                        label = when {
                            uiState.isListEmpty -> "A great first show"
                            else -> "Your next show"
                        },
                        height = artworkHeight,
                        onOpenDetail = { onOpenAnimeDetail(it.id) },
                        onAdd = onOpenWatchlistSheet
                    )
                }
            } else {
                // Still loading, or no internet
                item(key = "start") {
                    Box(
                        modifier = Modifier
                            .fillParentMaxHeight(0.72f)
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(top = 64.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (uiState.isDiscoveryLoading || uiState.isForYouLoading) {
                            CircularProgressIndicator(color = colors.primary, strokeWidth = 3.dp)
                        } else {
                            EmptyState(
                                icon = Icons.Rounded.Search,
                                title = if (uiState.isListEmpty) {
                                    stringResource(R.string.your_list_is_empty)
                                } else {
                                    "Nothing to continue"
                                },
                                body = "Find a show you are watching. Canonly keeps your place and skips the filler.",
                                modifier = Modifier.testTag("home_empty_list_card")
                            ) {
                                MangaActionButton(
                                    text = stringResource(R.string.find_an_anime),
                                    onClick = onOpenSearch,
                                    modifier = Modifier.testTag("home_find_anime_button")
                                )
                            }
                        }
                    }
                }
            }

            // Skip filler switch: about the user's own shows, so not on an empty Home
            if (hero != null) item {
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
                            colors = canonlySwitchColors()
                        )
                    }
                }
            }

            if (uiState.isListEmpty) {
                item(key = "already_watching") {
                    AlreadyWatchingRow(onOpenSearch = onOpenSearch, onOpenImport = onOpenImport, modifier = side)
                }
            }

            // Up to ten episodes that air soon (hidden when there is nothing to show)
            if (uiState.airingPicks.isNotEmpty()) {
                item(key = "airing_soon") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionHeader(
                            title = "Airing soon",
                            modifier = side,
                            actionLabel = "Calendar",
                            actionModifier = Modifier.testTag("see_calendar_button"),
                            onAction = onOpenCalendar
                        )
                        LazyRow(
                            contentPadding = rowPadding,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.testTag("home_airing_week_strip")
                        ) {
                            items(uiState.airingPicks, key = { it.entry.id }) { pick ->
                                AiringPickTile(pick = pick, onClick = { onOpenAnimeDetail(pick.entry.animeId) })
                            }
                        }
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

            // For you, or popular shows for a new user
            if (uiState.isNewUserForSuggestions) {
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

            if (uiState.isNewUserForSuggestions && !uiState.isListEmpty) {
                item {
                    RateThreeAnimeCard(
                        onOpenSearch = onOpenSearch,
                        modifier = side.testTag("home_rate_three_card")
                    )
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

        StatusBarBackdrop(visible = !isOverArtwork, extraHeight = 70.dp)

        FloatingHomeBar(
            onOpenSearch = onOpenSearch,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(start = 12.dp, end = 12.dp, top = 6.dp)
        )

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

/** Two quick ways in for someone who already watches anime. */
@Composable
private fun AlreadyWatchingRow(onOpenSearch: () -> Unit, onOpenImport: () -> Unit, modifier: Modifier = Modifier) {
    val colors = CanonlyTheme.colors
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionHeader(title = "Already watching something?", subtitle = "Canonly starts from the episode you are on")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(
                Triple("Find my show", Icons.Rounded.Search, onOpenSearch),
                Triple("Import a list", Icons.Rounded.Download, onOpenImport)
            ).forEach { (label, icon, action) ->
                MangaActionButton(
                    text = label,
                    onClick = action,
                    containerColor = colors.surface,
                    contentColor = colors.text,
                    modifier = Modifier.weight(1f),
                    leadingIcon = {
                        Icon(icon, contentDescription = null, tint = colors.primary, modifier = Modifier.size(20.dp))
                    }
                )
            }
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

private val HERO_HEIGHT = 480.dp
private val HOME_SECTION_GAP = 28.dp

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
    episodes <= 0 -> "On for every show you watch"
    hours <= 0 -> "$episodes filler episodes in your shows"
    else -> "$episodes filler episodes, about $hours hours"
}

@Composable
private fun AiringPickTile(pick: AiringPick, onClick: () -> Unit) {
    val colors = CanonlyTheme.colors
    val entry = pick.entry
    Column(
        modifier = Modifier
            .width(116.dp)
            .clickable(onClickLabel = "Open details", onClick = onClick)
            .testTag("home_airing_${entry.id}"),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        MangaCoverArtwork(
            coverImageUrl = entry.coverImageUrl,
            monogram = entry.monogram,
            accentColor = entry.accentColor,
            contentDescription = "${entry.title} cover",
            displayWidth = 116.dp,
            monogramSize = 18.sp,
            cornerRadius = 14.dp,
            modifier = Modifier.size(width = 116.dp, height = 160.dp)
        )
        Text(
            text = pick.whenLabel,
            style = MaterialTheme.typography.labelMedium,
            color = colors.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp)
        )
        Text(
            text = entry.title,
            style = MaterialTheme.typography.labelLarge,
            color = colors.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        entry.episodeNumber?.let { number ->
            Text(text = "Episode $number", style = MaterialTheme.typography.labelSmall, color = colors.mutedText)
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
