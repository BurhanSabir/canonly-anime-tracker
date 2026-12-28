package com.canonly.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FastForward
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
import androidx.compose.ui.draw.clip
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
import com.canonly.app.R
import com.canonly.app.model.WatchOrderAlternative
import com.canonly.app.model.WatchOrderEntry
import com.canonly.app.model.WatchOrderKind
import com.canonly.app.model.WatchOrderMode
import com.canonly.app.model.WatchStatus
import com.canonly.app.ui.components.ConfirmAddAllToWatchDialog
import com.canonly.app.ui.components.DayNightToggleButton
import com.canonly.app.ui.components.MangaActionButton
import com.canonly.app.ui.components.MangaPanelCard
import com.canonly.app.ui.components.mangaDashedBorder
import com.canonly.app.ui.components.mangaHardShadow
import com.canonly.app.ui.theme.CanonlyTheme
import com.canonly.app.ui.theme.SpaceGroteskFontFamily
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
    onToggleNightMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = CanonlyTheme.colors
    val spacing = CanonlyTheme.spacing
    val headerAccent = uiState.accentColor ?: colors.red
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
                completedMain = uiState.completedMainCount,
                totalMain = uiState.totalMainCount,
                showProgress = !uiState.isLoading && !uiState.isBlocked && uiState.errorMessage == null &&
                    !uiState.isStandalone && uiState.totalMainCount > 0,
                isNightMode = uiState.isNightMode,
                onBack = onBack,
                onToggleNightMode = onToggleNightMode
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
                                .testTag("watch_order_blocked_card"),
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
                            modifier = Modifier.testTag("watch_order_loading_card"),
                            hasShadow = true,
                            shadowOffset = 4.dp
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
                                    modifier = Modifier.testTag("watch_order_retry_button"),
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
                                .testTag("watch_order_standalone_card"),
                            hasShadow = true,
                            shadowOffset = 4.dp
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
                                    tint = headerAccent,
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
                                    hasShadow = false,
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
                            color = colors.surfaceMuted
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
                                    color = if (!uiState.includeSideStories) colors.surface else Color.Transparent,
                                    border = if (!uiState.includeSideStories) BorderStroke(1.5.dp, colors.border) else null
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
                                    color = if (uiState.includeSideStories) colors.surface else Color.Transparent,
                                    border = if (uiState.includeSideStories) BorderStroke(1.5.dp, colors.border) else null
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
                                color = colors.surfaceMuted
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
                                        color = if (isRelease) colors.surface else Color.Transparent,
                                        border = if (isRelease) BorderStroke(1.5.dp, colors.border) else null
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
                                        color = if (!isRelease) colors.surface else Color.Transparent,
                                        border = if (!isRelease) BorderStroke(1.5.dp, colors.border) else null
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = stringResource(R.string.watch_order_story_order),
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
                                    accentColor = headerAccent,
                                    isFirst = index == 0,
                                    isLast = index == uiState.visibleSteps.lastIndex,
                                    onClick = { onOpenAnimeDetail(step.canonicalAnimeId) }
                                )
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
                            if (uiState.missingMainCount > 0) {
                                MangaActionButton(
                                    text = "${stringResource(R.string.watch_order_add_all_plan)} (${uiState.missingMainCount})",
                                    onClick = onRequestAddAllPlanToWatch,
                                    enabled = !uiState.isAddingAll,
                                    containerColor = colors.surface,
                                    contentColor = colors.text,
                                    borderColor = colors.border,
                                    hasShadow = false,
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

                            val continueFg = if (headerAccent.luminance() > 0.62f) Color(0xFF15120F) else Color.White
                            MangaActionButton(
                                text = uiState.nextContinueLabel,
                                onClick = {
                                    val targetId = uiState.continueTargetAnimeId ?: uiState.anime?.id
                                    if (targetId != null) {
                                        onOpenAnimeDetail(targetId)
                                    }
                                },
                                enabled = uiState.continueTargetAnimeId != null || uiState.anime != null,
                                containerColor = headerAccent,
                                contentColor = continueFg,
                                borderColor = colors.border,
                                hasShadow = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("watch_order_continue_button"),
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.PlayArrow,
                                        contentDescription = null,
                                        tint = continueFg,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            )

                            Text(
                                text = if (uiState.isFromGuide) {
                                    stringResource(R.string.watch_order_source_guide)
                                } else {
                                    stringResource(R.string.watch_order_source_anilist)
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.mutedText,
                                textAlign = TextAlign.Center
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
    completedMain: Int,
    totalMain: Int,
    showProgress: Boolean,
    isNightMode: Boolean,
    onBack: () -> Unit,
    onToggleNightMode: () -> Unit
) {
    val colors = CanonlyTheme.colors
    val headerInk = if (accentColor.luminance() > 0.62f) Color(0xFF15120F) else Color.White
    val progress = if (totalMain > 0) completedMain.toFloat() / totalMain.toFloat() else 0f

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(accentColor)
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val step = 12.dp.toPx()
            val stripe = headerInk.copy(alpha = 0.12f)
            clipRect {
                var x = -size.height
                while (x < size.width + size.height) {
                    drawLine(
                        color = stripe,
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
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        onClick = onBack,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("watch_order_back_button"),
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
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = stringResource(R.string.watch_order_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = headerInk
                    )
                }

                DayNightToggleButton(
                    isNightMode = isNightMode,
                    onToggle = onToggleNightMode,
                    compact = true
                )
            }

            Text(
                text = title,
                fontFamily = SpaceGroteskFontFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 30.sp,
                lineHeight = 34.sp,
                color = headerInk,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            if (showProgress) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(7.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(headerInk.copy(alpha = 0.28f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progress.coerceIn(if (completedMain > 0) 0.04f else 0f, 1f))
                                .height(7.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(headerInk)
                        )
                    }
                    Text(
                        text = "$completedMain of $totalMain done",
                        style = MaterialTheme.typography.labelLarge,
                        color = headerInk,
                        modifier = Modifier.testTag("watch_order_progress_text")
                    )
                }
            }
        }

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
private fun TimelineOrderRow(
    entry: WatchOrderEntry,
    accentColor: Color,
    isFirst: Boolean,
    isLast: Boolean,
    onClick: () -> Unit
) {
    val colors = CanonlyTheme.colors
    val currentCardFg = if (accentColor.luminance() > 0.62f) Color(0xFF15120F) else Color.White

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
    ) {
        // Vertical Connector + Step Node
        Box(
            modifier = Modifier
                .width(42.dp)
                .fillMaxHeight(),
            contentAlignment = Alignment.Center
        ) {
            Column(modifier = Modifier.fillMaxHeight()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .width(2.dp)
                        .align(Alignment.CenterHorizontally)
                        .background(if (isFirst) Color.Transparent else colors.border)
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .width(2.dp)
                        .align(Alignment.CenterHorizontally)
                        .background(if (isLast) Color.Transparent else colors.border)
                )
            }

            TimelineNodeBadge(
                entry = entry,
                accentColor = accentColor
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

        // Step Card
        Box(
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 5.dp)
        ) {
            when {
                entry.isCurrent -> {
                    MangaPanelCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("order_step_${entry.id}"),
                        backgroundColor = accentColor,
                        borderColor = colors.border,
                        hasShadow = true,
                        shadowOffset = 4.dp,
                        onClick = onClick,
                        contentPadding = PaddingValues(12.dp)
                    ) {
                        OrderStepContent(
                            title = entry.title,
                            subtitle = entry.subtitle,
                            note = entry.note,
                            badgeText = entry.kind.badgeLabel,
                            titleColor = currentCardFg,
                            subtitleColor = currentCardFg.copy(alpha = 0.88f),
                            noteColor = currentCardFg,
                            badgeBg = Color.White,
                            badgeFg = Color(0xFF15120F),
                            badgeBorder = colors.border
                        )
                    }
                }
                entry.kind == WatchOrderKind.RECAP_SKIP -> {
                    Surface(
                        onClick = onClick,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = 4.dp, bottom = 4.dp)
                            .mangaHardShadow(
                                shadowColor = colors.shadow,
                                cornerRadius = 16.dp,
                                offsetX = 4.dp,
                                offsetY = 4.dp
                            )
                            .defaultMinSize(minHeight = 60.dp)
                            .mangaDashedBorder(colors.border, strokeWidth = 2.dp, cornerRadius = 16.dp)
                            .testTag("order_step_${entry.id}"),
                        shape = RoundedCornerShape(16.dp),
                        color = colors.background
                    ) {
                        Box(modifier = Modifier.padding(12.dp)) {
                            OrderStepContent(
                                title = entry.title,
                                subtitle = entry.subtitle,
                                note = entry.note,
                                badgeText = entry.kind.badgeLabel,
                                titleColor = colors.text,
                                subtitleColor = colors.mutedText,
                                noteColor = colors.text,
                                badgeBg = colors.surface,
                                badgeFg = colors.text,
                                badgeBorder = colors.border
                            )
                        }
                    }
                }
                else -> {
                    MangaPanelCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("order_step_${entry.id}"),
                        backgroundColor = colors.surface,
                        borderColor = colors.border,
                        hasShadow = true,
                        shadowOffset = 4.dp,
                        onClick = onClick,
                        contentPadding = PaddingValues(12.dp)
                    ) {
                        OrderStepContent(
                            title = entry.title,
                            subtitle = entry.subtitle,
                            note = entry.note,
                            badgeText = entry.kind.badgeLabel,
                            titleColor = colors.text,
                            subtitleColor = colors.mutedText,
                            noteColor = colors.red,
                            badgeBg = colors.surfaceMuted,
                            badgeFg = colors.text,
                            badgeBorder = colors.border
                        )
                    }
                }
            }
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
        borderColor = colors.border,
        hasShadow = true,
        shadowOffset = 4.dp,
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
            badgeBorder = colors.border
        )
    }
}

@Composable
private fun TimelineNodeBadge(
    entry: WatchOrderEntry,
    accentColor: Color
) {
    val colors = CanonlyTheme.colors
    val size = 32.dp
    val accentFg = if (accentColor.luminance() > 0.62f) Color(0xFF15120F) else Color.White

    when {
        entry.kind == WatchOrderKind.RECAP_SKIP -> {
            Box(
                modifier = Modifier
                    .size(size)
                    .clip(CircleShape)
                    .background(colors.surface)
                    .border(2.dp, colors.border, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.FastForward,
                    contentDescription = "Skip recap",
                    tint = colors.text,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
        entry.isCompleted -> {
            Box(
                modifier = Modifier
                    .size(size)
                    .clip(CircleShape)
                    .background(colors.invertedSurface)
                    .border(2.dp, colors.border, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "Completed",
                    tint = colors.onInvertedSurface,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
        entry.isCurrent -> {
            Box(
                modifier = Modifier
                    .size(size)
                    .clip(CircleShape)
                    .background(accentColor)
                    .border(2.dp, colors.border, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = entry.stepNumber.toString(),
                    fontFamily = SpaceGroteskFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = accentFg
                )
            }
        }
        else -> {
            Box(
                modifier = Modifier
                    .size(size)
                    .clip(CircleShape)
                    .background(colors.surface)
                    .border(2.dp, colors.border, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = entry.stepNumber.toString(),
                    fontFamily = SpaceGroteskFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = colors.text
                )
            }
        }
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
