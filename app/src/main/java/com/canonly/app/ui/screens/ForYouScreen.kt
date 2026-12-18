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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.WifiOff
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.canonly.app.R
import com.canonly.app.model.Anime
import com.canonly.app.model.RecommendedAnimeItem
import com.canonly.app.model.WatchStatus
import com.canonly.app.ui.components.ConfirmRemoveFromListDialog
import com.canonly.app.ui.components.DayNightToggleButton
import com.canonly.app.ui.components.MangaActionButton
import com.canonly.app.ui.components.MangaCoverArtwork
import com.canonly.app.ui.components.MangaPanelCard
import com.canonly.app.ui.components.QuickRatingBottomSheet
import com.canonly.app.ui.components.WatchlistStatusBottomSheet
import com.canonly.app.ui.theme.CanonlyTheme
import com.canonly.app.ui.theme.SpaceGroteskFontFamily
import com.canonly.app.ui.viewmodel.ForYouUiState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest

@Composable
fun ForYouScreen(
    uiState: ForYouUiState,
    events: Flow<String>,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenAnimeDetail: (String) -> Unit,
    onOpenWatchlistSheet: (Anime) -> Unit,
    onDismissNotInterested: (Int) -> Unit,
    onSaveWatchlistSheet: (WatchStatus, Int?, Int) -> Unit,
    onRequestRemoveFromSheet: () -> Unit,
    onConfirmRemoveFromSheet: () -> Unit,
    onDismissRemoveConfirm: () -> Unit,
    onDismissWatchlistSheet: () -> Unit,
    onSaveQuickRating: (Int) -> Unit,
    onSkipQuickRating: () -> Unit,
    onToggleNightMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = CanonlyTheme.colors
    val spacing = CanonlyTheme.spacing
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(events) {
        events.collectLatest { message ->
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(
                message = message,
                duration = SnackbarDuration.Short
            )
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.screenHorizontal, vertical = spacing.md),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    onClick = onBack,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("for_you_back_button"),
                    shape = RoundedCornerShape(14.dp),
                    color = colors.surface,
                    border = BorderStroke(spacing.borderThick, colors.border)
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
                        text = stringResource(R.string.for_you_title),
                        style = MaterialTheme.typography.headlineMedium,
                        color = colors.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (uiState.isNewUser) {
                            "Season hits & all-time favourites"
                        } else {
                            stringResource(R.string.for_you_subtitle)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.mutedText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Surface(
                    onClick = onRefresh,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("for_you_refresh_button"),
                    shape = RoundedCornerShape(14.dp),
                    color = colors.surface,
                    border = BorderStroke(spacing.borderThick, colors.border)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Refresh suggestions",
                            tint = colors.text,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                DayNightToggleButton(
                    isNightMode = uiState.isNightMode,
                    onToggle = onToggleNightMode,
                    compact = true
                )
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = spacing.screenHorizontal,
                    end = spacing.screenHorizontal,
                    top = 4.dp,
                    bottom = spacing.xxl
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (uiState.isNewUser) {
                    item(key = "rate_three_banner") {
                        RateThreeAnimeCard(
                            onOpenSearch = onOpenSearch,
                            modifier = Modifier.testTag("for_you_rate_three_card")
                        )
                    }

                    when {
                        uiState.isDiscoveryLoading -> {
                            item(key = "discovery_loading") {
                                SuggestionsLoadingCard(
                                    label = "Loading seasonal and all-time picks...",
                                    modifier = Modifier.testTag("for_you_discovery_loading")
                                )
                            }
                        }
                        uiState.discoveryErrorMessage != null -> {
                            item(key = "discovery_error") {
                                SuggestionsErrorCard(
                                    message = uiState.discoveryErrorMessage,
                                    onRetry = onRefresh
                                )
                            }
                        }
                        else -> {
                            if (uiState.popularThisSeason.isNotEmpty()) {
                                item(key = "popular_header") {
                                    Text(
                                        text = stringResource(R.string.popular_this_season),
                                        style = MaterialTheme.typography.titleLarge,
                                        color = colors.text,
                                        modifier = Modifier.padding(top = 4.dp)
                                    )
                                }
                                itemsIndexed(
                                    items = uiState.popularThisSeason,
                                    key = { _, item -> "pop_${item.anilistId}" }
                                ) { idx, item ->
                                    ForYouSuggestionRowCard(
                                        item = item,
                                        rank = idx + 1,
                                        onOpenDetail = { onOpenAnimeDetail(item.anime.id) },
                                        onAddClick = { onOpenWatchlistSheet(item.anime) },
                                        onDismissClick = { onDismissNotInterested(item.anilistId) }
                                    )
                                }
                            }

                            if (uiState.allTimeFavourites.isNotEmpty()) {
                                item(key = "all_time_header") {
                                    Text(
                                        text = stringResource(R.string.all_time_favourites),
                                        style = MaterialTheme.typography.titleLarge,
                                        color = colors.text,
                                        modifier = Modifier.padding(top = 8.dp)
                                    )
                                }
                                itemsIndexed(
                                    items = uiState.allTimeFavourites,
                                    key = { _, item -> "fav_${item.anilistId}" }
                                ) { idx, item ->
                                    ForYouSuggestionRowCard(
                                        item = item,
                                        rank = idx + 1,
                                        onOpenDetail = { onOpenAnimeDetail(item.anime.id) },
                                        onAddClick = { onOpenWatchlistSheet(item.anime) },
                                        onDismissClick = { onDismissNotInterested(item.anilistId) }
                                    )
                                }
                            }
                        }
                    }
                } else {
                    when {
                        uiState.isForYouLoading -> {
                            item(key = "for_you_loading") {
                                SuggestionsLoadingCard(
                                    label = "Scoring personal recommendations...",
                                    modifier = Modifier.testTag("for_you_loading_card")
                                )
                            }
                        }
                        uiState.forYouErrorMessage != null -> {
                            item(key = "for_you_error") {
                                SuggestionsErrorCard(
                                    message = uiState.forYouErrorMessage,
                                    onRetry = onRefresh
                                )
                            }
                        }
                        uiState.forYouItems.isEmpty() -> {
                            item(key = "for_you_empty") {
                                MangaPanelCard(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("for_you_empty_card"),
                                    hasShadow = true,
                                    shadowOffset = 4.dp,
                                    contentPadding = PaddingValues(18.dp)
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Text(
                                            text = "No fresh picks right now",
                                            style = MaterialTheme.typography.titleLarge,
                                            color = colors.text
                                        )
                                        Text(
                                            text = "Add or rate more anime in your list, or tap refresh to compute a new batch.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = colors.mutedText
                                        )
                                        MangaActionButton(
                                            text = "Refresh picks",
                                            onClick = onRefresh,
                                            containerColor = colors.red,
                                            contentColor = colors.onRed,
                                            hasShadow = false
                                        )
                                    }
                                }
                            }
                        }
                        else -> {
                            itemsIndexed(
                                items = uiState.forYouItems,
                                key = { _, item -> item.anilistId }
                            ) { idx, item ->
                                ForYouSuggestionRowCard(
                                    item = item,
                                    rank = idx + 1,
                                    onOpenDetail = { onOpenAnimeDetail(item.anime.id) },
                                    onAddClick = { onOpenWatchlistSheet(item.anime) },
                                    onDismissClick = { onDismissNotInterested(item.anilistId) }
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
        ) { data ->
            Snackbar(
                containerColor = colors.invertedSurface,
                contentColor = colors.onInvertedSurface,
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(
                    text = data.visuals.message,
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
fun RateThreeAnimeCard(
    onOpenSearch: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = CanonlyTheme.colors
    MangaPanelCard(
        modifier = modifier.fillMaxWidth(),
        backgroundColor = colors.invertedSurface,
        hasShadow = true,
        shadowOffset = 4.dp,
        onClick = onOpenSearch,
        contentPadding = PaddingValues(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .background(colors.red, RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = colors.onRed,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.rate_three_card_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.onInvertedSurface
                    )
                }
            }
            Text(
                text = stringResource(R.string.rate_three_card_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onInvertedSurface.copy(alpha = 0.80f)
            )
            MangaActionButton(
                text = stringResource(R.string.find_an_anime),
                onClick = onOpenSearch,
                containerColor = colors.red,
                contentColor = colors.onRed,
                hasShadow = false,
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
private fun ForYouSuggestionRowCard(
    item: RecommendedAnimeItem,
    rank: Int,
    onOpenDetail: () -> Unit,
    onAddClick: () -> Unit,
    onDismissClick: () -> Unit
) {
    val colors = CanonlyTheme.colors
    val anime = item.anime
    val epsLabel = if (anime.totalEpisodes > 0) "${anime.totalEpisodes} eps" else "Ongoing"
    val scoreLabel = anime.averageScore?.let { " · $it%" }.orEmpty()
    val metaLine = "${anime.format} · $epsLabel$scoreLabel"
    val addBg = anime.accentColor
    val addFg = if (anime.accentColor.luminance() > 0.62f) Color(0xFF15120F) else Color.White

    MangaPanelCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("for_you_card_${item.anilistId}"),
        hasShadow = true,
        shadowOffset = 4.dp,
        onClick = onOpenDetail,
        contentPadding = PaddingValues(12.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top
            ) {
                MangaCoverArtwork(
                    coverImageUrl = anime.coverImageUrl,
                    monogram = anime.monogram,
                    accentColor = anime.accentColor,
                    contentDescription = "${anime.title} cover",
                    monogramSize = 14.sp,
                    modifier = Modifier.size(width = 66.dp, height = 94.dp)
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = colors.invertedSurface
                        ) {
                            Text(
                                text = "#$rank",
                                fontFamily = SpaceGroteskFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                color = colors.onInvertedSurface,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                        Text(
                            text = metaLine,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.mutedText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Text(
                        text = anime.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.text,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    item.reasonText?.takeIf { it.isNotBlank() }?.let { reason ->
                        Text(
                            text = reason,
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.red,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (anime.genres.isNotEmpty()) {
                        Text(
                            text = anime.genres.take(3).joinToString(" · "),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.mutedText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    onClick = onDismissClick,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .testTag("for_you_dismiss_${item.anilistId}"),
                    shape = RoundedCornerShape(12.dp),
                    color = colors.background,
                    border = BorderStroke(1.5.dp, colors.border)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.not_interested),
                            tint = colors.mutedText,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.not_interested),
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.text,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Surface(
                    onClick = onAddClick,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .testTag("for_you_add_${item.anilistId}"),
                    shape = RoundedCornerShape(12.dp),
                    color = addBg,
                    border = BorderStroke(2.dp, colors.border)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "Add ${anime.title} to watchlist",
                            tint = addFg,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Add",
                            style = MaterialTheme.typography.labelLarge,
                            color = addFg,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SuggestionsLoadingCard(
    label: String,
    modifier: Modifier = Modifier
) {
    val colors = CanonlyTheme.colors
    MangaPanelCard(
        modifier = modifier.fillMaxWidth(),
        hasShadow = true,
        shadowOffset = 4.dp,
        contentPadding = PaddingValues(18.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(26.dp),
                color = colors.red,
                strokeWidth = 3.dp
            )
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium,
                color = colors.text
            )
        }
    }
}

@Composable
private fun SuggestionsErrorCard(
    message: String,
    onRetry: () -> Unit
) {
    val colors = CanonlyTheme.colors
    MangaPanelCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("for_you_error_card"),
        hasShadow = true,
        shadowOffset = 4.dp,
        onClick = onRetry,
        contentPadding = PaddingValues(18.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.WifiOff,
                contentDescription = message,
                tint = colors.red,
                modifier = Modifier.size(32.dp)
            )
            Text(
                text = message,
                style = MaterialTheme.typography.titleMedium,
                color = colors.text,
                textAlign = TextAlign.Center
            )
            MangaActionButton(
                text = "Tap to retry",
                onClick = onRetry,
                containerColor = colors.red,
                contentColor = colors.onRed,
                hasShadow = false,
                modifier = Modifier.testTag("for_you_retry_button"),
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
