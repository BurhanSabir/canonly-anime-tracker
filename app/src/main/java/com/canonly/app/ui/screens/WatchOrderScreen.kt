package com.canonly.app.ui.screens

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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Timeline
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.canonly.app.R
import com.canonly.app.model.WatchOrderAlternative
import com.canonly.app.model.WatchOrderEntry
import com.canonly.app.model.WatchOrderKind
import com.canonly.app.model.WatchOrderMode
import com.canonly.app.model.WatchStatus
import com.canonly.app.ui.components.ArtworkHero
import com.canonly.app.ui.components.ConfirmAddAllToWatchDialog
import com.canonly.app.ui.components.MangaActionButton
import com.canonly.app.ui.components.MangaCoverArtwork
import com.canonly.app.ui.components.MangaPanelCard
import com.canonly.app.ui.components.RoundArtworkButton
import com.canonly.app.ui.components.posterTitleSize
import com.canonly.app.ui.theme.AnimeTint
import com.canonly.app.ui.theme.CanonlyTheme
import com.canonly.app.ui.theme.StatusBarOverArtwork
import com.canonly.app.ui.viewmodel.WatchOrderUiState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.emptyFlow

@Composable
fun WatchOrderScreen(
    uiState: WatchOrderUiState,
    events: Flow<String> = emptyFlow(),
    onBack: () -> Unit,
    onRetry: () -> Unit = {},
    onSetIncludeSideStories: (Boolean) -> Unit,
    onSetOrderMode: (WatchOrderMode) -> Unit = {},
    onOpenAnimeDetail: (String) -> Unit = {},
    onAskBot: () -> Unit = {},
    onRequestAddAllPlanToWatch: () -> Unit = {},
    onConfirmAddAllPlanToWatch: () -> Unit = {},
    onDismissAddAllPlanToWatch: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    AnimeTint(uiState.accentColor) {
        WatchOrderContent(
            uiState = uiState,
            events = events,
            onBack = onBack,
            onRetry = onRetry,
            onSetIncludeSideStories = onSetIncludeSideStories,
            onSetOrderMode = onSetOrderMode,
            onOpenAnimeDetail = onOpenAnimeDetail,
            onAskBot = onAskBot,
            onRequestAddAllPlanToWatch = onRequestAddAllPlanToWatch,
            onConfirmAddAllPlanToWatch = onConfirmAddAllPlanToWatch,
            onDismissAddAllPlanToWatch = onDismissAddAllPlanToWatch,
            modifier = modifier
        )
    }
}

@Composable
private fun WatchOrderContent(
    uiState: WatchOrderUiState,
    events: Flow<String>,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onSetIncludeSideStories: (Boolean) -> Unit,
    onSetOrderMode: (WatchOrderMode) -> Unit,
    onOpenAnimeDetail: (String) -> Unit,
    onAskBot: () -> Unit,
    onRequestAddAllPlanToWatch: () -> Unit,
    onConfirmAddAllPlanToWatch: () -> Unit,
    onDismissAddAllPlanToWatch: () -> Unit,
    modifier: Modifier
) {
    val colors = CanonlyTheme.colors
    val spacing = CanonlyTheme.spacing
    val headerAccent = uiState.accentColor ?: colors.primary
    StatusBarOverArtwork(true)
    val selectedTab = if (colors.isNight) colors.border else colors.background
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
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            WatchOrderHeader(
                title = uiState.title.ifBlank { stringResource(R.string.watch_order_title) },
                accentColor = headerAccent,
                coverImageUrl = uiState.anime?.coverImageUrl,
                completedMain = uiState.completedMainCount,
                totalMain = uiState.totalMainCount,
                showProgress = !uiState.isLoading && !uiState.isBlocked && uiState.errorMessage == null &&
                    !uiState.isStandalone && uiState.totalMainCount > 0,
                onBack = onBack
            )

            when {
                uiState.isBlocked -> {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = spacing.screenHorizontal),
                        contentAlignment = Alignment.Center
                    ) {
                        MangaPanelCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("watch_order_blocked_card")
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
                }

                uiState.isLoading -> {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = spacing.screenHorizontal),
                        contentAlignment = Alignment.Center
                    ) {
                        MangaPanelCard(
                            modifier = Modifier.testTag("watch_order_loading_card")
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.padding(20.dp)
                            ) {
                                CircularProgressIndicator(
                                    color = headerAccent,
                                    strokeWidth = 3.dp,
                                    modifier = Modifier.size(32.dp)
                                )
                                Text(
                                    text = stringResource(R.string.watch_order_loading),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.text
                                )
                            }
                        }
                    }
                }

                uiState.errorMessage != null -> {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = spacing.screenHorizontal),
                        contentAlignment = Alignment.Center
                    ) {
                        MangaPanelCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("watch_order_error_card"),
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
                                    modifier = Modifier.testTag("watch_order_retry_button"),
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

                uiState.isStandalone -> {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = spacing.screenHorizontal),
                        contentAlignment = Alignment.Center
                    ) {
                        MangaPanelCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("watch_order_standalone_card")
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Timeline,
                                    contentDescription = null,
                                    tint = colors.text,
                                    modifier = Modifier.size(36.dp)
                                )
                                Text(
                                    text = stringResource(R.string.watch_order_no_sequels),
                                    style = MaterialTheme.typography.titleLarge,
                                    color = colors.text,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = "You can watch it on its own. Not sure? Ask AnimeBot.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.mutedText,
                                    textAlign = TextAlign.Center
                                )
                                MangaActionButton(
                                    text = stringResource(R.string.ask_animebot),
                                    onClick = onAskBot,
                                    modifier = Modifier.testTag("watch_order_ask_bot_button")
                                )
                            }
                        }
                    }
                }

                else -> {
                    Column(modifier = Modifier.weight(1f)) {
                        // Main story vs + Side stories Toggle
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    start = spacing.screenHorizontal,
                                    end = spacing.screenHorizontal,
                                    top = 14.dp,
                                    bottom = if (uiState.hasDualOrder) 8.dp else 14.dp
                                ),
                            shape = RoundedCornerShape(14.dp),
                            color = colors.surface
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(4.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Surface(
                                    onClick = { onSetIncludeSideStories(false) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("watch_order_main_tab"),
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (!uiState.includeSideStories) selectedTab else Color.Transparent
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = "Main story",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = colors.text
                                        )
                                    }
                                }
                                Surface(
                                    onClick = { onSetIncludeSideStories(true) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("watch_order_side_tab"),
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (uiState.includeSideStories) selectedTab else Color.Transparent
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = "+ Side stories",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = colors.text
                                        )
                                    }
                                }
                            }
                        }

                        // Conditional Release Order / Story Order Switch (only when guide defines both)
                        if (uiState.hasDualOrder) {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(
                                        start = spacing.screenHorizontal,
                                        end = spacing.screenHorizontal,
                                        bottom = 12.dp
                                    )
                                    .testTag("watch_order_mode_switch"),
                                shape = RoundedCornerShape(14.dp),
                                color = colors.surface
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    val isRelease = uiState.selectedOrderMode == WatchOrderMode.RELEASE
                                    Surface(
                                        onClick = { onSetOrderMode(WatchOrderMode.RELEASE) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .defaultMinSize(minHeight = 48.dp)
                                            .testTag("watch_order_release_tab"),
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (isRelease) selectedTab else Color.Transparent
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = stringResource(R.string.watch_order_release_order),
                                                style = MaterialTheme.typography.labelLarge,
                                                color = colors.text
                                            )
                                        }
                                    }
                                    Surface(
                                        onClick = { onSetOrderMode(WatchOrderMode.STORY) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .defaultMinSize(minHeight = 48.dp)
                                            .testTag("watch_order_story_tab"),
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (!isRelease) selectedTab else Color.Transparent
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = stringResource(
                                                    if (uiState.isStoryOrderBest) R.string.watch_order_best_order
                                                    else R.string.watch_order_story_order
                                                ),
                                                style = MaterialTheme.typography.labelLarge,
                                                color = colors.text
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Connected Timeline Steps + Alternative Versions Bottom Section
                        LazyColumn(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentPadding = PaddingValues(
                                start = spacing.screenHorizontal,
                                end = spacing.screenHorizontal,
                                bottom = spacing.md
                            )
                        ) {
                            itemsIndexed(
                                items = uiState.visibleSteps,
                                key = { index, step -> "${step.canonicalAnimeId}_$index" }
                            ) { index, step ->
                                TimelineOrderRow(
                                    entry = step,
                                    onClick = { onOpenAnimeDetail(step.canonicalAnimeId) }
                                )
                            }

                            if (uiState.missingMainCount > 0) {
                                item(key = "add_all") {
                                    Spacer(modifier = Modifier.height(12.dp))
                                    MangaActionButton(
                                        text = "${stringResource(R.string.watch_order_add_all_plan)} (${uiState.missingMainCount})",
                                        onClick = onRequestAddAllPlanToWatch,
                                        enabled = !uiState.isAddingAll,
                                        containerColor = colors.surface,
                                        contentColor = colors.text,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("watch_order_add_all_button"),
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Rounded.PlaylistAdd,
                                                contentDescription = null,
                                                tint = colors.text,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    )
                                }
                            }

                            if (uiState.hiddenCount > 0) {
                                item(key = "hidden_note") {
                                    Text(
                                        text = pluralStringResource(
                                            R.plurals.watch_order_hidden, uiState.hiddenCount, uiState.hiddenCount
                                        ),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.mutedText,
                                        modifier = Modifier
                                            .padding(top = 12.dp)
                                            .testTag("watch_order_hidden_note")
                                    )
                                }
                            }

                            if (uiState.alternatives.isNotEmpty()) {
                                item(key = "alternatives_header") {
                                    Spacer(modifier = Modifier.height(18.dp))
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("watch_order_alternatives_section"),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.watch_order_alternatives_title),
                                            style = MaterialTheme.typography.titleLarge,
                                            color = colors.text
                                        )
                                        Text(
                                            text = stringResource(R.string.watch_order_alternatives_note),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = colors.mutedText
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(10.dp))
                                }

                                itemsIndexed(
                                    items = uiState.alternatives,
                                    key = { _, alt -> "alt_${alt.anilistId}" }
                                ) { _, alt ->
                                    AlternativeVersionCard(
                                        alternative = alt,
                                        onClick = { onOpenAnimeDetail(alt.canonicalAnimeId) }
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                }
                            }
                        }

                        // Bottom Sticky CTAs
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(colors.background)
                                .navigationBarsPadding()
                                .padding(horizontal = spacing.screenHorizontal, vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val isFinished = uiState.totalMainCount > 0 &&
                                uiState.completedMainCount == uiState.totalMainCount
                            MangaActionButton(
                                text = uiState.nextContinueLabel,
                                onClick = {
                                    val targetId = uiState.continueTargetAnimeId ?: uiState.anime?.id
                                    if (targetId != null) {
                                        onOpenAnimeDetail(targetId)
                                    }
                                },
                                enabled = uiState.continueTargetAnimeId != null || uiState.anime != null,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("watch_order_continue_button"),
                                leadingIcon = {
                                    Icon(
                                        // Nothing left to play once every main part is finished
                                        imageVector = if (isFinished) Icons.Rounded.Check else Icons.Rounded.PlayArrow,
                                        contentDescription = null,
                                        tint = colors.onPrimary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            )

                            if (uiState.isFromGuide && LocalConfiguration.current.screenHeightDp >= 480) {
                                Text(
                                    text = stringResource(R.string.watch_order_source_guide),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.mutedText,
                                    textAlign = TextAlign.Center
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
                .navigationBarsPadding()
                .padding(horizontal = spacing.screenHorizontal, vertical = 14.dp)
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

    if (uiState.showAddAllConfirmDialog) {
        ConfirmAddAllToWatchDialog(
            count = uiState.missingMainCount,
            onConfirm = onConfirmAddAllPlanToWatch,
            onDismiss = onDismissAddAllPlanToWatch
        )
    }
}

@Composable
private fun WatchOrderHeader(
    title: String,
    accentColor: Color,
    coverImageUrl: String?,
    completedMain: Int,
    totalMain: Int,
    showProgress: Boolean,
    onBack: () -> Unit
) {
    // Sideways there is little height, so the title moves next to the back button
    val isShort = LocalConfiguration.current.screenHeightDp < 480
    ArtworkHero(
        coverImageUrl = coverImageUrl,
        accentColor = accentColor,
        contentDescription = "$title cover",
        height = if (isShort) 96.dp else 236.dp
    ) {
        RoundArtworkButton(
            icon = Icons.AutoMirrored.Rounded.ArrowBack,
            contentDescription = "Back",
            onClick = onBack,
            modifier = Modifier
                .statusBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .testTag("watch_order_back_button")
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .statusBarsPadding()
                .padding(
                    start = if (isShort) 78.dp else 20.dp,
                    end = 20.dp,
                    top = if (isShort) 8.dp else 72.dp,
                    bottom = 12.dp
                ),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val titleSize = posterTitleSize(title, 320.dp, largest = 28f, LocalDensity.current.fontScale)
            Text(
                text = title,
                style = MaterialTheme.typography.headlineLarge.copy(lineBreak = LineBreak.Heading),
                fontSize = titleSize,
                letterSpacing = titleSize * -0.03f,
                lineHeight = titleSize * 1.1f,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = if (showProgress) {
                    "Watch order, $completedMain of $totalMain finished"
                } else {
                    stringResource(R.string.watch_order_title)
                },
                style = MaterialTheme.typography.bodyLarge,
                color = Color.White.copy(alpha = 0.9f),
                modifier = Modifier.testTag("watch_order_progress_text")
            )
            if (showProgress) {
                val progress = if (totalMain > 0) completedMain.toFloat() / totalMain else 0f
                Box(
                    modifier = Modifier
                        .padding(top = 6.dp)
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.White.copy(alpha = 0.32f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress.coerceIn(0f, 1f))
                            .height(4.dp)
                            .background(Color.White)
                    )
                }
            }
        }
    }
}

@Composable
private fun TimelineOrderRow(
    entry: WatchOrderEntry,
    onClick: () -> Unit
) {
    val colors = CanonlyTheme.colors
    val isQuiet = entry.isCompleted && !entry.isCurrent

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (entry.isCurrent) colors.surface else Color.Transparent)
            .clickable(onClick = onClick)
            .defaultMinSize(minHeight = 78.dp)
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag("order_step_${entry.id}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = if (entry.kind == WatchOrderKind.RECAP_SKIP) "" else entry.stepNumber.toString(),
            style = MaterialTheme.typography.titleMedium,
            color = if (entry.isCurrent) colors.text else colors.mutedText,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(22.dp)
        )
        MangaCoverArtwork(
            coverImageUrl = entry.coverImageUrl,
            monogram = "",
            accentColor = entry.accentColor ?: colors.surfaceMuted,
            contentDescription = "${entry.title} cover",
            cornerRadius = 8.dp,
            modifier = Modifier
                .size(width = 46.dp, height = 62.dp)
                .alpha(if (isQuiet) 0.6f else 1f)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.title,
                style = MaterialTheme.typography.titleMedium,
                color = if (isQuiet) colors.mutedText else colors.text,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
            Text(text = entry.subtitle, style = MaterialTheme.typography.bodyMedium, color = colors.mutedText)
            entry.note?.takeIf { it.isNotBlank() }?.let { note ->
                Text(text = note, style = MaterialTheme.typography.bodyMedium, color = colors.mutedText)
            }
        }
        when {
            entry.isCompleted -> Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = "Finished",
                tint = colors.mutedText,
                modifier = Modifier.size(22.dp)
            )
            // "Main" is the normal case, so only the others get a label
            entry.kind != WatchOrderKind.MAIN -> Text(
                text = entry.kind.badgeLabel,
                style = MaterialTheme.typography.labelMedium,
                color = colors.mutedText
            )
        }
    }
}

@Composable
private fun AlternativeVersionCard(
    alternative: WatchOrderAlternative,
    onClick: () -> Unit
) {
    val colors = CanonlyTheme.colors
    val badgeBg = when (alternative.watchStatus) {
        WatchStatus.COMPLETED -> colors.invertedSurface
        WatchStatus.NONE -> colors.surfaceMuted
        else -> alternative.accentColor.copy(alpha = 0.2f)
    }
    val badgeFg = if (alternative.watchStatus == WatchStatus.COMPLETED) {
        colors.onInvertedSurface
    } else {
        colors.text
    }

    MangaPanelCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("order_alt_${alternative.anilistId}"),
        backgroundColor = colors.surface,
        borderColor = colors.lines,
        borderWidth = 1.dp,
        onClick = onClick,
        contentPadding = PaddingValues(12.dp)
    ) {
        OrderStepContent(
            title = alternative.title,
            subtitle = alternative.subtitle,
            note = null,
            badgeText = "Alt",
            titleColor = colors.text,
            subtitleColor = colors.mutedText,
            noteColor = colors.mutedText,
            badgeBg = badgeBg,
            badgeFg = badgeFg,
            badgeBorder = Color.Transparent
        )
    }
}

@Composable
private fun OrderStepContent(
    title: String,
    subtitle: String,
    note: String?,
    badgeText: String,
    titleColor: Color,
    subtitleColor: Color,
    noteColor: Color,
    badgeBg: Color,
    badgeFg: Color,
    badgeBorder: Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = titleColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = subtitleColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (!note.isNullOrBlank()) {
                Text(
                    text = note,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = noteColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = badgeBg,
            border = BorderStroke(1.dp, badgeBorder)
        ) {
            Text(
                text = badgeText,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = badgeFg,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
            )
        }
    }
}
