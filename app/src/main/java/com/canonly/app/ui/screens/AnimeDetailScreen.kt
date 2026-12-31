package com.canonly.app.ui.screens

import android.Manifest
import android.content.ActivityNotFoundException
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.canonly.app.R
import com.canonly.app.data.anilist.AniListTextUtils
import com.canonly.app.data.watchlist.WatchlistUndoSnapshot
import com.canonly.app.data.watchlist.resolveAniListIdOrNull
import com.canonly.app.model.Anime
import com.canonly.app.model.Episode
import com.canonly.app.model.EpisodeType
import com.canonly.app.model.RecommendedAnimeItem
import com.canonly.app.model.WatchStatus
import com.canonly.app.notifications.CanonlyNotifier
import com.canonly.app.ui.components.ARTWORK_TOP_BAR_HEIGHT
import com.canonly.app.ui.components.ArtworkHero
import com.canonly.app.ui.components.ArtworkTopBar
import com.canonly.app.ui.components.ConfirmMarkCompletedDialog
import com.canonly.app.ui.components.ConfirmMarkRangeDialog
import com.canonly.app.ui.components.ConfirmRemoveFromListDialog
import com.canonly.app.ui.components.ConfirmUnmarkFromDialog
import com.canonly.app.ui.components.EpisodeListSkeleton
import com.canonly.app.ui.components.EpisodeTypeBadgeIcon
import com.canonly.app.ui.components.FillerMapBar
import com.canonly.app.ui.components.MangaActionButton
import com.canonly.app.ui.components.MangaCoverArtwork
import com.canonly.app.ui.components.MangaPanelCard
import com.canonly.app.ui.components.QuickRatingBottomSheet
import com.canonly.app.ui.components.ReportMistakeDialog
import com.canonly.app.ui.components.RoundArtworkButton
import com.canonly.app.ui.components.SectionHeader
import com.canonly.app.ui.components.SmallTag
import com.canonly.app.ui.components.WatchlistStatusBottomSheet
import com.canonly.app.ui.components.artworkHeight
import com.canonly.app.ui.components.buildReportMistakeIntent
import com.canonly.app.ui.components.posterTitleSize
import com.canonly.app.ui.theme.AnimeTint
import com.canonly.app.ui.theme.CanonlyTheme
import com.canonly.app.ui.theme.DisplayFontFamily
import com.canonly.app.ui.theme.StatusBarOverArtwork
import com.canonly.app.ui.viewmodel.AnimeDetailUiState
import com.canonly.app.ui.viewmodel.EpisodeDisplayRow
import com.canonly.app.ui.viewmodel.ProgressSnackbarEvent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AnimeDetailScreen(
    uiState: AnimeDetailUiState,
    events: Flow<ProgressSnackbarEvent>,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onOpenWatchOrder: (String) -> Unit,
    onAskBot: (String) -> Unit,
    onOpenAnimeDetail: (String) -> Unit = {},
    onEpisodeClick: (Int) -> Unit,
    onConfirmMarkRange: () -> Unit,
    onDismissMarkRange: () -> Unit,
    onConfirmUnmarkFrom: () -> Unit,
    onDismissUnmarkFrom: () -> Unit,
    onMarkNextWatched: () -> Unit,
    onStepEpisode: (Int) -> Unit,
    onUndoProgress: (WatchlistUndoSnapshot) -> Unit,
    onConfirmMarkCompleted: () -> Unit,
    onDismissMarkCompleted: () -> Unit,
    onSaveQuickRating: (Int) -> Unit = {},
    onSkipQuickRating: () -> Unit = {},
    onSetStoryOnly: (Boolean) -> Unit = {},
    onRetryGuide: () -> Unit = {},
    onToggleBlockExpanded: (Int) -> Unit,
    onOpenStatusSheet: () -> Unit,
    onSaveWatchlistSheet: (WatchStatus, Int?, Int) -> Unit,
    onRequestRemoveFromSheet: () -> Unit,
    onConfirmRemoveFromSheet: () -> Unit,
    onDismissRemoveConfirm: () -> Unit,
    onDismissStatusSheet: () -> Unit,
    onShowFillerGuide: () -> Unit,
    onDismissFillerGuide: () -> Unit,
    onOpenReportMistake: () -> Unit = {},
    onDismissReportMistake: () -> Unit = {},
    onNotifyMessage: (String) -> Unit = {},
    onToggleNotificationBell: () -> Unit = {},
    onEnableNotificationBell: () -> Unit = {},
    onNotificationPermissionDenied: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    AnimeTint(uiState.anime?.accentColor) {
        DetailContent(
            uiState = uiState,
            events = events,
            onBack = onBack,
            onRetry = onRetry,
            onOpenWatchOrder = onOpenWatchOrder,
            onAskBot = onAskBot,
            onOpenAnimeDetail = onOpenAnimeDetail,
            onEpisodeClick = onEpisodeClick,
            onConfirmMarkRange = onConfirmMarkRange,
            onDismissMarkRange = onDismissMarkRange,
            onConfirmUnmarkFrom = onConfirmUnmarkFrom,
            onDismissUnmarkFrom = onDismissUnmarkFrom,
            onMarkNextWatched = onMarkNextWatched,
            onStepEpisode = onStepEpisode,
            onUndoProgress = onUndoProgress,
            onConfirmMarkCompleted = onConfirmMarkCompleted,
            onDismissMarkCompleted = onDismissMarkCompleted,
            onSaveQuickRating = onSaveQuickRating,
            onSkipQuickRating = onSkipQuickRating,
            onSetStoryOnly = onSetStoryOnly,
            onRetryGuide = onRetryGuide,
            onToggleBlockExpanded = onToggleBlockExpanded,
            onOpenStatusSheet = onOpenStatusSheet,
            onSaveWatchlistSheet = onSaveWatchlistSheet,
            onRequestRemoveFromSheet = onRequestRemoveFromSheet,
            onConfirmRemoveFromSheet = onConfirmRemoveFromSheet,
            onDismissRemoveConfirm = onDismissRemoveConfirm,
            onDismissStatusSheet = onDismissStatusSheet,
            onShowFillerGuide = onShowFillerGuide,
            onDismissFillerGuide = onDismissFillerGuide,
            onOpenReportMistake = onOpenReportMistake,
            onDismissReportMistake = onDismissReportMistake,
            onNotifyMessage = onNotifyMessage,
            onToggleNotificationBell = onToggleNotificationBell,
            onEnableNotificationBell = onEnableNotificationBell,
            onNotificationPermissionDenied = onNotificationPermissionDenied,
            modifier = modifier
        )
    }
}

@Composable
private fun DetailContent(
    uiState: AnimeDetailUiState,
    events: Flow<ProgressSnackbarEvent>,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onOpenWatchOrder: (String) -> Unit,
    onAskBot: (String) -> Unit,
    onOpenAnimeDetail: (String) -> Unit,
    onEpisodeClick: (Int) -> Unit,
    onConfirmMarkRange: () -> Unit,
    onDismissMarkRange: () -> Unit,
    onConfirmUnmarkFrom: () -> Unit,
    onDismissUnmarkFrom: () -> Unit,
    onMarkNextWatched: () -> Unit,
    onStepEpisode: (Int) -> Unit,
    onUndoProgress: (WatchlistUndoSnapshot) -> Unit,
    onConfirmMarkCompleted: () -> Unit,
    onDismissMarkCompleted: () -> Unit,
    onSaveQuickRating: (Int) -> Unit,
    onSkipQuickRating: () -> Unit,
    onSetStoryOnly: (Boolean) -> Unit,
    onRetryGuide: () -> Unit,
    onToggleBlockExpanded: (Int) -> Unit,
    onOpenStatusSheet: () -> Unit,
    onSaveWatchlistSheet: (WatchStatus, Int?, Int) -> Unit,
    onRequestRemoveFromSheet: () -> Unit,
    onConfirmRemoveFromSheet: () -> Unit,
    onDismissRemoveConfirm: () -> Unit,
    onDismissStatusSheet: () -> Unit,
    onShowFillerGuide: () -> Unit,
    onDismissFillerGuide: () -> Unit,
    onOpenReportMistake: () -> Unit,
    onDismissReportMistake: () -> Unit,
    onNotifyMessage: (String) -> Unit,
    onToggleNotificationBell: () -> Unit,
    onEnableNotificationBell: () -> Unit,
    onNotificationPermissionDenied: () -> Unit,
    modifier: Modifier
) {
    val colors = CanonlyTheme.colors
    val spacing = CanonlyTheme.spacing
    val anime = uiState.anime
    val context = LocalContext.current
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            onEnableNotificationBell()
        } else {
            onNotificationPermissionDenied()
        }
    }

    val handleBellTap: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !CanonlyNotifier.hasNotificationPermission(context)
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            onToggleNotificationBell()
        }
    }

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
            DetailBackButton(onBack = onBack)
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
                                    tint = colors.primary,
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
                        MangaPanelCard {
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
                                    tint = colors.primary,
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
                                    containerColor = colors.primary,
                                    contentColor = colors.onPrimary,
                                    modifier = Modifier.testTag("detail_retry_button"),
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

                    else -> {
                        MangaPanelCard {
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
    val nextEpisode = anime.nextEpisodeNumber(uiState.preferences.skipFillerEnabled)
    // Where the title starts on the artwork. The bar takes over before the title slides under it.
    var titleTopPx by remember { mutableStateOf(Float.MAX_VALUE) }
    val topBarPx = WindowInsets.statusBars.getTop(LocalDensity.current) +
        with(LocalDensity.current) { ARTWORK_TOP_BAR_HEIGHT.roundToPx() }
    val isOverArtwork by remember(topBarPx) {
        derivedStateOf {
            listState.firstVisibleItemIndex == 0 &&
                listState.firstVisibleItemScrollOffset < (titleTopPx - topBarPx).coerceAtLeast(1f)
        }
    }
    StatusBarOverArtwork(isOverArtwork)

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
            item(key = "header") {
                DetailHeader(
                    anime = anime,
                    nextEpisode = nextEpisode,
                    onTitlePlaced = { titleTopPx = it },
                    onStatusAction = onOpenStatusSheet,
                    onMarkNextWatched = onMarkNextWatched
                )
            }

            item(key = "body") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = spacing.screenHorizontal, end = spacing.screenHorizontal, top = 18.dp, bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    if (uiState.errorMessage != null) {
                        MangaPanelCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("detail_refresh_error_banner"),
                            onClick = onRetry,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    tint = colors.text,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = "${uiState.errorMessage.removeSuffix(". Tap to retry")}. Tap to retry.",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.text,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    anime.nextAiringEpisode?.let { nextAir ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("detail_next_airing_card"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Schedule,
                                contentDescription = null,
                                tint = colors.mutedText,
                                modifier = Modifier.size(20.dp)
                            )
                            val time = AniListTextUtils.formatTimeUntilAiring(nextAir.secondsFromNow())
                                .lowercase().removePrefix("airing ")
                            Text(
                                text = "Episode ${nextAir.episode} airs in Japan $time",
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.text
                            )
                        }
                    }

                    DetailSynopsis(
                        animeId = anime.id,
                        synopsis = anime.description?.takeIf { it.isNotBlank() },
                        showMissingNote = !uiState.isLoading && uiState.errorMessage == null
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        MangaActionButton(
                            text = stringResource(R.string.watch_order_title),
                            onClick = { onOpenWatchOrder(anime.id) },
                            containerColor = colors.surface,
                            contentColor = colors.text,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .testTag("detail_watch_order_button")
                        )
                        MangaActionButton(
                            text = stringResource(R.string.ask_animebot),
                            onClick = { onAskBot(anime.id) },
                            containerColor = colors.surface,
                            contentColor = colors.text,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .testTag("detail_ask_bot_button")
                        )
                    }

                    if (anime.hasFillerGuide) {
                        StoryGuideSection(
                            anime = anime,
                            nextEpisode = nextEpisode,
                            isStoryOnly = uiState.isStoryOnly,
                            onSetStoryOnly = onSetStoryOnly,
                            onShowFillerGuide = onShowFillerGuide,
                            onOpenReportMistake = onOpenReportMistake,
                            onJumpToUpNext = if (upNextRowIndex > 4) {
                                { scope.launch { listState.animateScrollToItem(upNextRowIndex + ROWS_BEFORE_EPISODES, -topBarPx) } }
                            } else {
                                null
                            }
                        )
                    } else {
                        // Nothing to count before the first episode
                        if (!anime.isUpcoming) EpisodeStepperCard(anime = anime, onStepEpisode = onStepEpisode)

                        when {
                            // Names are here already: show them, and say that the filler marks are coming
                            uiState.isGuideLoading && uiState.basicEpisodes.any { it.number in anime.episodeNames } -> {
                                Row(
                                    modifier = Modifier.testTag("filler_loading_card"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        color = colors.primary,
                                        strokeWidth = 2.dp
                                    )
                                    Text(
                                        text = "Checking which episodes are filler\u2026",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = colors.mutedText
                                    )
                                }
                            }
                            uiState.isGuideLoading -> EpisodeListSkeleton(
                                label = stringResource(R.string.loading_episodes),
                                modifier = Modifier.testTag("filler_loading_card")
                            )
                            uiState.hasGuideFailed || anime.isFillerGuideEligible -> GuideMissingNote(
                                hasFailed = uiState.hasGuideFailed,
                                isUpcoming = anime.isUpcoming,
                                onRetry = onRetryGuide
                            )
                        }
                    }
                }
            }

            // Names and numbers only, while there is no filler guide
            val showsBasicList = !uiState.isGuideLoading ||
                uiState.basicEpisodes.any { it.number in anime.episodeNames }
            if (!anime.hasFillerGuide && showsBasicList) {
                items(uiState.basicEpisodes, key = { "ep_${it.number}" }) { episode ->
                    val isUpNext = episode.number == nextEpisode && anime.watchStatus != WatchStatus.NONE
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = spacing.screenHorizontal)
                    ) {
                        EpisodeRowItem(
                            episode = episode,
                            isUpNext = isUpNext,
                            hideTitles = uiState.preferences.hideEpisodeTitles,
                            showsType = false,
                            onEpisodeClick = { onEpisodeClick(episode.number) },
                            onQuickMark = onMarkNextWatched
                        )
                    }
                }
            }

            // Episode List Rows (any anime with filler guide data)
            if (anime.hasFillerGuide) {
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
                            .padding(horizontal = spacing.screenHorizontal)
                    ) {
                        when (row) {
                            is EpisodeDisplayRow.SingleEpisode -> {
                                EpisodeRowItem(
                                    episode = row.episode,
                                    isUpNext = row.isUpNext,
                                    hideTitles = uiState.preferences.hideEpisodeTitles,
                                    onEpisodeClick = { onEpisodeClick(row.episode.number) },
                                    onQuickMark = {
                                        if (row.isUpNext) onMarkNextWatched() else onEpisodeClick(row.episode.number)
                                    }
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

            if (uiState.fansAlsoLiked.isNotEmpty()) {
                item(key = "fans_also_liked_section") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 18.dp, bottom = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.fans_also_liked),
                            style = MaterialTheme.typography.titleLarge,
                            color = colors.text,
                            modifier = Modifier.padding(horizontal = spacing.screenHorizontal)
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = spacing.screenHorizontal),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.testTag("detail_fans_also_liked_strip")
                        ) {
                            items(
                                items = uiState.fansAlsoLiked,
                                key = { "fan_${it.anilistId}" }
                            ) { rec ->
                                DetailFansAlsoLikedTile(
                                    item = rec,
                                    onClick = { onOpenAnimeDetail(rec.anime.id) }
                                )
                            }
                        }
                    }
                }
            }
        }

        ArtworkTopBar(
            title = anime.title,
            isOverArtwork = isOverArtwork,
            leading = {
                RoundArtworkButton(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    onClick = onBack,
                    modifier = Modifier.testTag("detail_back_button"),
                    isOverArtwork = isOverArtwork
                )
            },
            trailing = {
                val isWatching = anime.watchStatus == WatchStatus.WATCHING
                if (isWatching || anime.nextAiringEpisode != null) {
                    val bellActive = uiState.notificationsEnabled && isWatching && !uiState.isNotificationMuted
                    RoundArtworkButton(
                        icon = if (bellActive) Icons.Rounded.NotificationsActive else Icons.Outlined.NotificationsOff,
                        contentDescription = if (bellActive) "Mute episode notifications" else "Enable episode notifications",
                        onClick = handleBellTap,
                        modifier = Modifier.testTag("detail_notification_bell"),
                        isOverArtwork = isOverArtwork
                    )
                }
            }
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
                                .testTag("detail_undo_button"),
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

    if (uiState.showFillerGuideDialog) {
        WhatIsFillerDialog(onDismiss = onDismissFillerGuide)
    }

    uiState.sheetState?.let { sheet ->
        WatchlistStatusBottomSheet(
            target = sheet.target,
            existingEntry = sheet.existingEntry,
            onSave = onSaveWatchlistSheet,
            onRequestRemove = onRequestRemoveFromSheet,
            onDismiss = onDismissStatusSheet
        )
        if (sheet.showRemoveConfirm) {
            ConfirmRemoveFromListDialog(
                title = sheet.target.title,
                onConfirm = onConfirmRemoveFromSheet,
                onDismiss = onDismissRemoveConfirm
            )
        }
    }

    uiState.pendingMarkRangeEpisode?.let { epNum ->
        ConfirmMarkRangeDialog(
            episodeNumber = epNum,
            skipFillerEnabled = uiState.preferences.skipFillerEnabled,
            onConfirm = onConfirmMarkRange,
            onDismiss = onDismissMarkRange
        )
    }

    uiState.pendingUnmarkFromEpisode?.let { epNum ->
        ConfirmUnmarkFromDialog(
            episodeNumber = epNum,
            onConfirm = onConfirmUnmarkFrom,
            onDismiss = onDismissUnmarkFrom
        )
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

    if (uiState.showReportMistakeDialog) {
        val resolvedId = anime.resolveAniListIdOrNull() ?: 0
        val defaultEp = (anime.nextCanonEpisode?.number ?: anime.currentEpisode.takeIf { it > 0 } ?: 1)
        val recipient = stringResource(R.string.report_mistake_email)
        ReportMistakeDialog(
            animeTitle = anime.title,
            anilistId = resolvedId,
            initialEpisode = defaultEp,
            maxEpisode = anime.totalEpisodes.takeIf { it > 0 },
            onSendEmail = { epNum ->
                onDismissReportMistake()
                val intent = buildReportMistakeIntent(
                    animeTitle = anime.title,
                    anilistId = resolvedId,
                    episodeNumber = epNum,
                    recipientEmail = recipient
                )
                try {
                    context.startActivity(intent)
                } catch (_: ActivityNotFoundException) {
                    onNotifyMessage("No email app installed on this device")
                }
            },
            onDismiss = onDismissReportMistake
        )
    }
}

@Composable
private fun DetailFansAlsoLikedTile(
    item: RecommendedAnimeItem,
    onClick: () -> Unit
) {
    val colors = CanonlyTheme.colors
    val rec = item.anime
    val factLine = listOfNotNull(rec.episodeCountLabel, rec.averageScore?.let { "$it%" }).joinToString(" · ")

    Column(
        modifier = Modifier
            .width(124.dp)
            .defaultMinSize(minHeight = 48.dp)
            .clickable(onClick = onClick)
            .testTag("detail_fan_rec_${item.anilistId}")
    ) {
        MangaCoverArtwork(
            coverImageUrl = rec.coverImageUrl,
            monogram = rec.monogram,
            accentColor = rec.accentColor,
            contentDescription = "${rec.title} cover",
            displayWidth = 124.dp,
            monogramSize = 16.sp,
            cornerRadius = 14.dp,
            modifier = Modifier
                .fillMaxWidth()
                .height(166.dp)
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = rec.title,
            style = MaterialTheme.typography.labelLarge,
            color = colors.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = factLine,
            style = MaterialTheme.typography.labelSmall,
            color = colors.mutedText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun EpisodeStepperCard(
    anime: Anime,
    onStepEpisode: (Int) -> Unit
) {
    val colors = CanonlyTheme.colors
    val current = anime.currentEpisode
    val cap = anime.maxAiredEpisode
    val canDecrement = current > 0
    val canIncrement = cap == null || current < cap

    MangaPanelCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("detail_episode_stepper_card"),
        contentPadding = PaddingValues(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Episode progress",
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.text
                )
                if (anime.hasUnairedEpisodes) {
                    Text(
                        text = "Aired up to Ep ${anime.maxAiredEpisode}",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.primary
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    onClick = { if (canDecrement) onStepEpisode(-1) },
                    enabled = canDecrement,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("detail_stepper_minus"),
                    shape = RoundedCornerShape(12.dp),
                    color = colors.surfaceMuted,
                    border = BorderStroke(2.dp, colors.cardBorder)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Remove,
                            contentDescription = "Decrease episode",
                            tint = if (canDecrement) colors.text else colors.mutedText,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val progressLabel = when {
                        anime.knownTotalEpisodes != null -> "$current / ${anime.knownTotalEpisodes}"
                        anime.maxAiredEpisode != null -> "$current / ${anime.maxAiredEpisode} aired"
                        else -> "$current watched"
                    }
                    Text(
                        text = progressLabel,
                        fontFamily = DisplayFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 24.sp,
                        color = colors.text
                    )
                    Text(
                        text = "Episodes tracked",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.mutedText
                    )
                }

                Surface(
                    onClick = { if (canIncrement) onStepEpisode(1) },
                    enabled = canIncrement,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("detail_stepper_plus"),
                    shape = RoundedCornerShape(12.dp),
                    color = if (canIncrement) colors.primary else colors.surfaceMuted,
                    border = BorderStroke(2.dp, colors.cardBorder)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "Increase episode",
                            tint = if (canIncrement) colors.onPrimary else colors.mutedText,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

        }
    }
}

/** Says honestly why there are no filler marks: the service failed, or nobody has made a guide yet. */
@Composable
private fun GuideMissingNote(hasFailed: Boolean, isUpcoming: Boolean, onRetry: () -> Unit) {
    val colors = CanonlyTheme.colors
    val (title, body) = when {
        isUpcoming -> R.string.guide_upcoming_title to R.string.guide_upcoming_body
        hasFailed -> R.string.guide_failed_title to R.string.guide_failed_body
        else -> R.string.filler_guide_coming_soon to R.string.filler_guide_missing_body
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("filler_coming_soon_card"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = stringResource(title),
            style = MaterialTheme.typography.titleLarge,
            color = colors.text,
            textAlign = TextAlign.Center
        )
        Text(
            text = stringResource(body),
            style = MaterialTheme.typography.bodyLarge,
            color = colors.mutedText,
            textAlign = TextAlign.Center
        )
        if (hasFailed && !isUpcoming) {
            MangaActionButton(
                text = "Try again",
                onClick = onRetry,
                containerColor = colors.surfaceMuted,
                contentColor = colors.text,
                modifier = Modifier
                    .padding(top = 6.dp)
                    .testTag("detail_retry_guide_button")
            )
        }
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
        shape = CircleShape,
        color = colors.surface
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

private val DETAIL_HERO_HEIGHT = 400.dp

// The artwork and the page body come before the first episode
private const val ROWS_BEFORE_EPISODES = 2

/** "2011, TV, 148 episodes, 84% score" */
internal fun detailFacts(anime: Anime): String = listOfNotNull(
    anime.seasonLabel?.takeIf { it.isNotBlank() } ?: anime.year.takeIf { it > 0 }?.toString() ?: "Date not known",
    anime.format.takeIf { it.isNotBlank() },
    when {
        anime.isUpcoming -> "Not out yet"
        anime.totalEpisodes == 1 -> anime.episodeDurationMinutes?.let { "$it min" }
        anime.totalEpisodes > 1 -> "${anime.totalEpisodes} episodes"
        else -> anime.episodeCountLabel
    },
    anime.averageScore?.let { "$it% score" }
).joinToString(", ")

@Composable
private fun DetailHeader(
    anime: Anime,
    nextEpisode: Int?,
    onTitlePlaced: (Float) -> Unit,
    onStatusAction: () -> Unit,
    onMarkNextWatched: () -> Unit
) {
    val colors = CanonlyTheme.colors
    val isInList = anime.watchStatus != WatchStatus.NONE

    Column {
        ArtworkHero(
            coverImageUrl = anime.coverImageUrl,
            accentColor = anime.accentColor,
            contentDescription = "${anime.title} cover",
            height = artworkHeight(DETAIL_HERO_HEIGHT),
            modifier = Modifier.testTag("detail_cover_image")
        ) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 20.dp, end = 20.dp, top = 130.dp, bottom = 14.dp)
                    .onPlaced { onTitlePlaced(it.positionInParent().y) },
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val titleSize = posterTitleSize(anime.title, TITLE_WIDTH, largest = 32f, LocalDensity.current.fontScale)
                Text(
                    text = anime.title,
                    style = MaterialTheme.typography.displayLarge.copy(lineBreak = LineBreak.Heading),
                    fontSize = titleSize,
                    letterSpacing = titleSize * -0.03f,
                    lineHeight = titleSize * 1.08f,
                    color = Color.White,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = detailFacts(anime),
                    style = MaterialTheme.typography.bodyLarge,
                    color = Color.White.copy(alpha = 0.9f)
                )
                if (anime.genres.isNotEmpty()) {
                    Text(
                        text = anime.genres.take(3).joinToString(", "),
                        style = MaterialTheme.typography.bodyLarge,
                        color = Color.White.copy(alpha = 0.9f)
                    )
                }
                if (anime.contentWarnings.isNotEmpty()) {
                    Row(
                        modifier = Modifier.testTag("detail_content_warnings"),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        // As high as one line of the text, so both stay level, also with large text or two lines
                        val lineHeight = with(LocalDensity.current) { WARNING_LINE_HEIGHT.toDp() }
                        Box(modifier = Modifier.height(lineHeight), contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Warning,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Text(
                            text = "${stringResource(R.string.content_warnings_prefix)} ${anime.contentWarnings.joinToString(", ")}",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .padding(start = 20.dp, end = 20.dp, top = if (colors.isNight) 4.dp else 16.dp)
                .height(IntrinsicSize.Max),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val canMark = isInList && nextEpisode != null
            if (canMark) {
                MangaActionButton(
                    text = if (anime.totalEpisodes == 1) "Mark watched" else "Mark episode $nextEpisode",
                    onClick = onMarkNextWatched,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("detail_mark_next_button"),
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
            val rating = anime.userRating?.let { ", $it/10" }.orEmpty()
            MangaActionButton(
                text = if (isInList) "${anime.watchStatus.label}$rating" else "Add to my list",
                onClick = onStatusAction,
                containerColor = if (isInList) colors.surfaceMuted else colors.primary,
                contentColor = if (isInList) colors.text else colors.onPrimary,
                modifier = (if (canMark) Modifier else Modifier.weight(1f)).fillMaxHeight().testTag("detail_status_pill")
            )
        }
    }
}

// How high one line of labelLarge is drawn
private val WARNING_LINE_HEIGHT = 17.sp

// The narrowest phone we design for is 360dp, less the side margins
private val TITLE_WIDTH = 320.dp

@Composable
private fun DetailSynopsis(animeId: String, synopsis: String?, showMissingNote: Boolean) {
    val colors = CanonlyTheme.colors
    if (synopsis == null) {
        if (showMissingNote) {
            Text(
                text = stringResource(R.string.synopsis_missing),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.mutedText,
                modifier = Modifier.testTag("detail_no_synopsis_card")
            )
        }
        return
    }
    var isExpanded by remember(animeId) { mutableStateOf(false) }
    var isCut by remember(animeId) { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = isCut || isExpanded) { isExpanded = !isExpanded }
            .testTag("detail_synopsis_card"),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = synopsis,
            style = MaterialTheme.typography.bodyLarge,
            color = colors.mutedText,
            maxLines = if (isExpanded) Int.MAX_VALUE else 3,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { if (!isExpanded) isCut = it.hasVisualOverflow }
        )
        if (isCut || isExpanded) {
            Text(
                text = if (isExpanded) "Show less" else "Read more",
                style = MaterialTheme.typography.labelLarge,
                color = colors.text
            )
        }
    }
}

@Composable
private fun StoryGuideSection(
    anime: Anime,
    nextEpisode: Int?,
    isStoryOnly: Boolean,
    onSetStoryOnly: (Boolean) -> Unit,
    onShowFillerGuide: () -> Unit,
    onOpenReportMistake: () -> Unit,
    onJumpToUpNext: (() -> Unit)?
) {
    val colors = CanonlyTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionHeader(
            title = "Story guide",
            subtitle = if (anime.hoursSaved > 0) "Skipping filler saves ${anime.hoursSaved} hours" else null
        )
        FillerMapBar(episodes = anime.episodes, nextEpisode = nextEpisode)
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
            MapLegend(text = "${anime.canonCount} story", isStory = true)
            val skipText = listOfNotNull(
                anime.fillerCount.takeIf { it > 0 }?.let { "$it filler" },
                anime.recapCount.takeIf { it > 0 }?.let { "$it recap" }
            ).joinToString(", ")
            if (skipText.isNotEmpty()) MapLegend(text = skipText, isStory = false)
        }

        if (anime.isLongShowWithNoMalFillerMarked) {
            Text(
                text = stringResource(R.string.no_filler_marked_mal),
                style = MaterialTheme.typography.labelLarge,
                color = colors.text,
                modifier = Modifier.testTag("detail_no_mal_filler_note")
            )
        }

        if (anime.isGuideLoadingMore) {
            Row(
                modifier = Modifier.testTag("detail_loading_more_episodes"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), color = colors.text, strokeWidth = 2.dp)
                Text(
                    text = stringResource(R.string.loading_episodes),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.mutedText
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            QuietLink(text = "What is filler?", onClick = onShowFillerGuide, modifier = Modifier.testTag("what_is_filler_button"))
            QuietLink(
                text = stringResource(R.string.report_mistake),
                onClick = onOpenReportMistake,
                modifier = Modifier.testTag("detail_report_mistake_button"),
                isMinor = true
            )
        }

        Surface(shape = RoundedCornerShape(13.dp), color = colors.surface) {
            Row(modifier = Modifier.padding(3.dp)) {
                listOf(true to "Story only", false to "All episodes").forEach { (value, label) ->
                    val isSelected = isStoryOnly == value
                    Surface(
                        selected = isSelected,
                        onClick = { onSetStoryOnly(value) },
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag(if (value) "detail_story_only" else "detail_all_episodes"),
                        shape = RoundedCornerShape(10.dp),
                        color = when {
                            !isSelected -> Color.Transparent
                            colors.isNight -> colors.border
                            else -> colors.background
                        }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (isSelected) colors.text else colors.mutedText
                            )
                        }
                    }
                }
            }
        }

        if (onJumpToUpNext != null && nextEpisode != null) {
            QuietLink(text = "Jump to episode $nextEpisode", onClick = onJumpToUpNext)
        }
    }
}

@Composable
private fun MapLegend(text: String, isStory: Boolean) {
    val colors = CanonlyTheme.colors
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            modifier = Modifier
                .size(width = if (isStory) 8.dp else 16.dp, height = if (isStory) 18.dp else 6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(if (isStory) colors.primary else colors.border)
        )
        Text(text = text, style = MaterialTheme.typography.bodyLarge, color = if (isStory) colors.text else colors.mutedText)
    }
}

@Composable
private fun QuietLink(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, isMinor: Boolean = false) {
    Surface(
        onClick = onClick,
        modifier = modifier.defaultMinSize(minHeight = 48.dp),
        color = Color.Transparent
    ) {
        Box(contentAlignment = Alignment.CenterStart) {
            Text(
                text = text,
                style = if (isMinor) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelLarge,
                color = if (isMinor) CanonlyTheme.colors.mutedText else CanonlyTheme.colors.text
            )
        }
    }
}

@Composable
private fun EpisodeRowItem(
    episode: Episode,
    isUpNext: Boolean,
    hideTitles: Boolean,
    showsType: Boolean = true,
    onEpisodeClick: () -> Unit,
    onQuickMark: () -> Unit
) {
    val colors = CanonlyTheme.colors
    val typeName = when (episode.type) {
        EpisodeType.CANON -> "Story"
        EpisodeType.FILLER -> "Filler"
        EpisodeType.RECAP -> "Recap"
    }
    val isQuiet = episode.isWatched || (episode.type != EpisodeType.CANON && !isUpNext)

    Column {
        HorizontalDivider(color = colors.lines, thickness = 1.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onEpisodeClick)
                .defaultMinSize(minHeight = 64.dp)
                .testTag("episode_row_${episode.number}")
                .padding(vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = episode.number.toString(),
                style = if (isUpNext) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
                color = if (isQuiet) colors.mutedText else colors.text,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.defaultMinSize(minWidth = 40.dp)
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(
                    text = if (hideTitles) "Episode ${episode.number}" else episode.title,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isQuiet) colors.mutedText else colors.text,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isUpNext) SmallTag(text = "Up next", color = colors.primary, isStrong = true)
                    if (showsType) {
                        SmallTag(
                            text = typeName,
                            color = if (episode.type == EpisodeType.CANON) colors.primary else colors.mutedText
                        )
                    }
                    if (episode.isWatched) {
                        SmallTag(text = "Watched", color = colors.done)
                    } else {
                        Text(
                            text = "${episode.durationMinutes} min",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.mutedText,
                            maxLines = 1
                        )
                    }
                }
            }
            Surface(
                onClick = if (isUpNext) onQuickMark else onEpisodeClick,
                modifier = Modifier.size(48.dp),
                shape = CircleShape,
                color = if (isUpNext) colors.primary else Color.Transparent
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (isUpNext || episode.isWatched) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = if (isUpNext) "Mark episode ${episode.number} watched" else "Watched",
                            tint = if (isUpNext) colors.onPrimary else colors.mutedText,
                            modifier = Modifier.size(22.dp)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.Circle,
                            contentDescription = "Mark episode ${episode.number} watched",
                            tint = colors.border,
                            modifier = Modifier.size(24.dp)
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
    val kind = if (block.episodes.all { it.type == EpisodeType.RECAP }) "recap" else "filler"
    val label = if (count == 1) {
        "Skip $kind episode ${block.startNumber}"
    } else {
        "Skip $count $kind episodes, ${block.startNumber} to ${block.endNumber}"
    }

    Column {
        HorizontalDivider(color = colors.lines, thickness = 1.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClickLabel = "Show these episodes", onClick = onExpand)
                .defaultMinSize(minHeight = 48.dp)
                .testTag("folded_filler_${block.startNumber}"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 14.sp),
                color = colors.mutedText,
                modifier = Modifier.weight(1f)
            )
            Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = null,
                    tint = colors.mutedText,
                    modifier = Modifier.size(22.dp)
                )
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
                        accentColor = colors.primary,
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
                        accentColor = colors.primary,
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
                containerColor = colors.primary,
                contentColor = colors.onPrimary
            )
        }
    )
}
