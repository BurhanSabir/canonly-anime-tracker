package com.canonly.app.ui.screens

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Schedule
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.canonly.app.R
import com.canonly.app.data.SampleAnimeRepository
import com.canonly.app.model.BotAnimeCard
import com.canonly.app.model.BotMessage
import com.canonly.app.model.BotSender
import com.canonly.app.model.WatchStatus
import com.canonly.app.ui.components.ConfirmRemoveFromListDialog
import com.canonly.app.ui.components.DayNightToggleButton
import com.canonly.app.ui.components.FillerMapBar
import com.canonly.app.ui.components.HatchedCoverBlock
import com.canonly.app.ui.components.MangaActionButton
import com.canonly.app.ui.components.MangaCoverArtwork
import com.canonly.app.ui.components.MangaPanelCard
import com.canonly.app.ui.components.QuickRatingBottomSheet
import com.canonly.app.ui.components.WatchlistStatusBottomSheet
import com.canonly.app.ui.components.mangaHardShadow
import com.canonly.app.ui.theme.CanonlyTheme
import com.canonly.app.ui.viewmodel.BotUiState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.emptyFlow

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AnimeBotScreen(
    uiState: BotUiState,
    events: Flow<String> = emptyFlow(),
    onDraftChange: (String) -> Unit,
    onSendDraft: () -> Unit,
    onSendSuggestion: (String) -> Unit,
    onSignInWithGoogle: (Context) -> Unit,
    onOpenAnimeDetail: (String) -> Unit,
    onAddAnimeCard: (BotAnimeCard) -> Unit,
    onAddRecommendation: (String) -> Unit,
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
    val context = LocalContext.current
    val listState = rememberLazyListState()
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

    LaunchedEffect(uiState.messages.size, uiState.isSending) {
        if (uiState.isSignedIn && uiState.messages.isNotEmpty()) {
            val targetIndex = if (uiState.isSending) {
                uiState.messages.size
            } else {
                uiState.messages.lastIndex
            }
            listState.animateScrollToItem(targetIndex)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.screenHorizontal, vertical = spacing.md),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.red)
                            .border(spacing.borderThick, colors.border, RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ChatBubbleOutline,
                            contentDescription = "AnimeBot icon",
                            tint = colors.onRed,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "AnimeBot",
                            style = MaterialTheme.typography.headlineMedium,
                            color = colors.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = stringResource(R.string.bot_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.mutedText,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(modifier = Modifier.width(6.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (uiState.isSignedIn && uiState.botEnabled) {
                        val barCount = uiState.dailyLimit.coerceIn(1, 10)
                        Surface(
                            modifier = Modifier.testTag("bot_quota_pill"),
                            shape = RoundedCornerShape(999.dp),
                            color = colors.surfaceMuted
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                    for (i in 1..barCount) {
                                        Box(
                                            modifier = Modifier
                                                .size(width = 4.dp, height = 10.dp)
                                                .clip(RoundedCornerShape(2.dp))
                                                .background(
                                                    if (i <= uiState.questionsRemaining) colors.text else Color.Transparent
                                                )
                                                .border(1.dp, colors.text, RoundedCornerShape(2.dp))
                                        )
                                    }
                                }
                                Text(
                                    text = "${uiState.questionsRemaining} of ${uiState.dailyLimit} left today",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = colors.text,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    DayNightToggleButton(
                        isNightMode = uiState.isNightMode,
                        onToggle = onToggleNightMode,
                        compact = true
                    )
                }
            }

            if (!uiState.isSignedIn) {
                // Signed-out state: show only the sign-in card in the chat area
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
                            .widthIn(max = 520.dp)
                            .testTag("bot_sign_in_card"),
                        hasShadow = true,
                        shadowOffset = 4.dp,
                        contentPadding = PaddingValues(20.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(
                                text = stringResource(R.string.bot_sign_in_title),
                                style = MaterialTheme.typography.titleLarge,
                                color = colors.text
                            )
                            Text(
                                text = stringResource(R.string.bot_sign_in_subtitle),
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.mutedText
                            )
                            MangaActionButton(
                                text = if (uiState.isAuthBusy) {
                                    "Signing in\u2026"
                                } else {
                                    stringResource(R.string.continue_with_google)
                                },
                                onClick = { onSignInWithGoogle(context) },
                                enabled = !uiState.isAuthBusy,
                                containerColor = colors.invertedSurface,
                                contentColor = colors.onInvertedSurface,
                                hasShadow = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("bot_sign_in_button"),
                                leadingIcon = {
                                    if (uiState.isAuthBusy) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            color = colors.onInvertedSurface,
                                            strokeWidth = 2.dp
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Rounded.AccountCircle,
                                            contentDescription = null,
                                            tint = colors.onInvertedSurface,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            )
                        }
                    }
                }
            } else if (!uiState.botEnabled) {
                // Remote Config disabled state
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
                            .widthIn(max = 520.dp)
                            .testTag("bot_resting_card"),
                        hasShadow = true,
                        shadowOffset = 4.dp,
                        contentPadding = PaddingValues(20.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(colors.surfaceMuted)
                                    .border(1.5.dp, colors.border, RoundedCornerShape(12.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Bedtime,
                                    contentDescription = stringResource(R.string.bot_resting_title),
                                    tint = colors.red,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.bot_resting_title),
                                    style = MaterialTheme.typography.titleLarge,
                                    color = colors.text
                                )
                                Text(
                                    text = stringResource(R.string.bot_resting_subtitle),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.mutedText
                                )
                            }
                        }
                    }
                }
            } else {
                val isLimitReached = uiState.questionsRemaining <= 0
                val canInteract = !isLimitReached && !uiState.isSending

                // Chat Messages
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(
                        horizontal = spacing.screenHorizontal,
                        vertical = spacing.xs
                    ),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    items(uiState.messages, key = { it.id }) { msg ->
                        BotMessageBubble(
                            message = msg,
                            addedIds = uiState.addedAnimeIds,
                            onOpenDetail = onOpenAnimeDetail,
                            onAddAnimeCard = onAddAnimeCard,
                            onAddRecommendation = onAddRecommendation
                        )
                    }

                    if (uiState.isSending) {
                        item(key = "bot_thinking_bubble") {
                            BotThinkingBubble()
                        }
                    }
                }

                // Limit reached banner (reset at midnight)
                if (isLimitReached) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = spacing.screenHorizontal, vertical = 4.dp)
                            .testTag("bot_limit_banner"),
                        shape = RoundedCornerShape(14.dp),
                        color = colors.surfaceMuted,
                        border = BorderStroke(1.5.dp, colors.border)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Schedule,
                                contentDescription = null,
                                tint = colors.red,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = stringResource(R.string.bot_limit_reached_banner),
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.text
                            )
                        }
                    }
                }

                // Quick Suggestion Chips
                val quickPrompts = listOf(
                    stringResource(R.string.bot_chip_filler) to "bot_chip_filler",
                    stringResource(R.string.bot_chip_watch_order) to "bot_chip_order",
                    stringResource(R.string.bot_chip_watch_next) to "bot_chip_next"
                )
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = spacing.screenHorizontal, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    quickPrompts.forEach { (prompt, tag) ->
                        Surface(
                            onClick = { onSendSuggestion(prompt) },
                            enabled = canInteract,
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag(tag),
                            shape = RoundedCornerShape(999.dp),
                            color = if (canInteract) colors.surface else colors.surfaceMuted,
                            border = BorderStroke(
                                1.5.dp,
                                if (canInteract) colors.border else colors.lines
                            )
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = prompt,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (canInteract) colors.text else colors.mutedText
                                )
                            }
                        }
                    }
                }

                // Input Composer Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = spacing.screenHorizontal,
                            end = spacing.screenHorizontal,
                            top = 4.dp,
                            bottom = 4.dp
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 50.dp),
                        shape = RoundedCornerShape(16.dp),
                        color = if (!isLimitReached) colors.surface else colors.surfaceMuted,
                        border = BorderStroke(
                            spacing.borderThick,
                            if (!isLimitReached) colors.border else colors.lines
                        )
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (uiState.draftInput.isEmpty()) {
                                Text(
                                    text = if (isLimitReached) {
                                        stringResource(R.string.bot_limit_reached_banner)
                                    } else {
                                        stringResource(R.string.bot_input_placeholder)
                                    },
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = colors.mutedText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = uiState.draftInput,
                                onValueChange = onDraftChange,
                                enabled = !isLimitReached && !uiState.isSending,
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                keyboardActions = KeyboardActions(
                                    onSend = {
                                        if (canInteract && uiState.draftInput.isNotBlank()) {
                                            onSendDraft()
                                        }
                                    }
                                ),
                                textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.text),
                                cursorBrush = SolidColor(colors.red),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("bot_input_field")
                            )
                        }
                    }

                    val canSendDraft = canInteract && uiState.draftInput.isNotBlank()
                    Surface(
                        onClick = onSendDraft,
                        enabled = canSendDraft,
                        modifier = Modifier
                            .size(50.dp)
                            .testTag("bot_send_button"),
                        shape = RoundedCornerShape(14.dp),
                        color = if (canSendDraft) colors.red else colors.surfaceMuted,
                        border = BorderStroke(
                            spacing.borderThick,
                            if (canSendDraft) colors.border else colors.lines
                        )
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (uiState.isSending) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = colors.text,
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                    contentDescription = "Send question to AnimeBot",
                                    tint = if (canSendDraft) colors.onRed else colors.mutedText,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }

                // Small note under input
                Text(
                    text = stringResource(R.string.bot_disclaimer),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.mutedText,
                    modifier = Modifier
                        .padding(
                            start = spacing.screenHorizontal,
                            end = spacing.screenHorizontal,
                            bottom = spacing.sm
                        )
                        .testTag("bot_disclaimer_note")
                )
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
private fun BotThinkingBubble() {
    val colors = CanonlyTheme.colors
    MangaPanelCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("bot_thinking_indicator"),
        hasShadow = false,
        contentPadding = PaddingValues(14.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                color = colors.red,
                strokeWidth = 2.dp
            )
            Text(
                text = stringResource(R.string.bot_thinking),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.mutedText
            )
        }
    }
}

@Composable
private fun BotMessageBubble(
    message: BotMessage,
    addedIds: Set<String>,
    onOpenDetail: (String) -> Unit,
    onAddAnimeCard: (BotAnimeCard) -> Unit,
    onAddRecommendation: (String) -> Unit
) {
    val colors = CanonlyTheme.colors

    if (message.sender == BotSender.USER) {
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.CenterEnd
        ) {
            Surface(
                modifier = Modifier.widthIn(max = 290.dp),
                shape = RoundedCornerShape(20.dp),
                color = colors.invertedSurface
            ) {
                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.onInvertedSurface,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                )
            }
        }
    } else {
        MangaPanelCard(
            modifier = Modifier.fillMaxWidth(),
            borderColor = if (message.isError) colors.red else colors.border,
            hasShadow = true,
            shadowOffset = 4.dp,
            contentPadding = PaddingValues(14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (message.isError) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = "AnimeBot error notice",
                            tint = colors.red,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .size(18.dp)
                        )
                    }
                    Text(
                        text = message.text,
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.text,
                        modifier = Modifier.weight(1f)
                    )
                }

                // Tappable Anime Cards populated directly from Gemini tool results
                if (message.animeCards.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        message.animeCards.forEach { card ->
                            val isAdded = card.animeId in addedIds ||
                                "anilist_${card.anilistId}" in addedIds
                            BotToolAnimeCard(
                                card = card,
                                isAdded = isAdded,
                                onOpenDetail = { onOpenDetail(card.animeId) },
                                onAddClick = { onAddAnimeCard(card) }
                            )
                        }
                    }
                }

                // Legacy Embedded Filler Guide Link Card (kept for backwards compatibility)
                message.fillerEmbed?.let { embed ->
                    val sampleAnime = SampleAnimeRepository.buildSeedCatalog()
                        .firstOrNull { it.id == embed.animeId }
                    val embedInk = if (embed.accentColor.luminance() > 0.62f) {
                        Color(0xFF15120F)
                    } else {
                        Color.White
                    }

                    Surface(
                        onClick = { onOpenDetail(embed.animeId) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("bot_embed_${embed.animeId}"),
                        shape = RoundedCornerShape(14.dp),
                        color = embed.accentColor,
                        border = BorderStroke(1.5.dp, colors.border)
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (sampleAnime != null) {
                                FillerMapBar(
                                    episodes = sampleAnime.episodes,
                                    height = 18.dp,
                                    cornerRadius = 8.dp
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = embed.title,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = embedInk,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = stringResource(R.string.bot_open_card),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = embedInk
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                        contentDescription = "Open filler guide",
                                        tint = embedInk,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Legacy Embedded Recommendation Cards
                if (message.recommendations.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        message.recommendations.forEach { rec ->
                            val isAdded = rec.animeId in addedIds
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 4.dp, bottom = 4.dp)
                                    .mangaHardShadow(
                                        shadowColor = colors.shadow,
                                        cornerRadius = 14.dp,
                                        offsetX = 4.dp,
                                        offsetY = 4.dp
                                    )
                                    .clickable { onOpenDetail(rec.animeId) },
                                shape = RoundedCornerShape(14.dp),
                                color = colors.background,
                                border = BorderStroke(2.dp, colors.border)
                            ) {
                                Row(
                                    modifier = Modifier.padding(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    HatchedCoverBlock(
                                        monogram = "",
                                        accentColor = rec.accentColor,
                                        cornerRadius = 8.dp,
                                        modifier = Modifier.size(width = 34.dp, height = 46.dp)
                                    )
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = rec.title,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = colors.text,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Surface(
                                            onClick = { onAddRecommendation(rec.animeId) },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .defaultMinSize(minHeight = 48.dp),
                                            shape = RoundedCornerShape(10.dp),
                                            color = if (isAdded) colors.surfaceMuted else colors.invertedSurface,
                                            border = BorderStroke(1.dp, colors.border)
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                                                horizontalArrangement = Arrangement.Center,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    imageVector = if (isAdded) Icons.Rounded.Check else Icons.Rounded.Add,
                                                    contentDescription = null,
                                                    tint = if (isAdded) colors.text else colors.onInvertedSurface,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(
                                                    text = if (isAdded) "Added" else "Add",
                                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                    color = if (isAdded) colors.text else colors.onInvertedSurface
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BotToolAnimeCard(
    card: BotAnimeCard,
    isAdded: Boolean,
    onOpenDetail: () -> Unit,
    onAddClick: () -> Unit
) {
    val colors = CanonlyTheme.colors
    val monogram = card.title
        .split(" ")
        .filter { it.isNotBlank() }
        .take(2)
        .joinToString("") { it.first().uppercaseChar().toString() }
        .ifEmpty { "AN" }

    val metaLine = buildList {
        card.format?.takeIf { it.isNotBlank() }?.let { add(it) }
        card.year?.takeIf { it > 0 }?.let { add(it.toString()) }
        card.knownTotalEpisodes?.takeIf { it > 0 }?.let { add(if (it == 1) "1 ep" else "$it eps") }
    }.joinToString(" · ")

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(end = 3.dp, bottom = 3.dp)
            .mangaHardShadow(
                shadowColor = colors.shadow,
                cornerRadius = 14.dp,
                offsetX = 3.dp,
                offsetY = 3.dp
            )
            .testTag("bot_tool_card_${card.anilistId}"),
        shape = RoundedCornerShape(14.dp),
        color = colors.background,
        border = BorderStroke(1.5.dp, colors.border)
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MangaCoverArtwork(
                    coverImageUrl = card.coverImageUrl,
                    monogram = monogram,
                    accentColor = card.accentColor,
                    contentDescription = "${card.title} cover",
                    monogramSize = 11.sp,
                    modifier = Modifier.size(width = 44.dp, height = 60.dp)
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = card.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.text,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (metaLine.isNotEmpty()) {
                        Text(
                            text = metaLine,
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
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    onClick = onOpenDetail,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("bot_card_open_${card.anilistId}"),
                    shape = RoundedCornerShape(10.dp),
                    color = colors.surface,
                    border = BorderStroke(1.5.dp, colors.border)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.bot_open_card),
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.text
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = "Open ${card.title}",
                            tint = colors.text,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }

                Surface(
                    onClick = onAddClick,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("bot_card_add_${card.anilistId}"),
                    shape = RoundedCornerShape(10.dp),
                    color = if (isAdded) colors.surfaceMuted else colors.invertedSurface,
                    border = BorderStroke(1.5.dp, colors.border)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (isAdded) Icons.Rounded.Check else Icons.Rounded.Add,
                            contentDescription = null,
                            tint = if (isAdded) colors.text else colors.onInvertedSurface,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (isAdded) {
                                stringResource(R.string.bot_added_card)
                            } else {
                                "+ ${stringResource(R.string.bot_add_card)}"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = if (isAdded) colors.text else colors.onInvertedSurface
                        )
                    }
                }
            }
        }
    }
}
