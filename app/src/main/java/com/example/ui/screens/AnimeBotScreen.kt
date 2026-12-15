package com.example.ui.screens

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.SampleAnimeRepository
import com.example.model.BotMessage
import com.example.model.BotSender
import com.example.model.WatchStatus
import com.example.ui.components.ConfirmRemoveFromListDialog
import com.example.ui.components.DayNightToggleButton
import com.example.ui.components.FillerMapBar
import com.example.ui.components.HatchedCoverBlock
import com.example.ui.components.MangaPanelCard
import com.example.ui.components.WatchlistStatusBottomSheet
import com.example.ui.components.mangaHardShadow
import com.example.ui.theme.CanonlyTheme
import com.example.ui.viewmodel.BotUiState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AnimeBotScreen(
    uiState: BotUiState,
    onDraftChange: (String) -> Unit,
    onSendDraft: () -> Unit,
    onSendSuggestion: (String) -> Unit,
    onOpenAnimeDetail: (String) -> Unit,
    onAddRecommendation: (String) -> Unit,
    onSaveWatchlistSheet: (WatchStatus, Int?, Int) -> Unit,
    onRequestRemoveFromSheet: () -> Unit,
    onConfirmRemoveFromSheet: () -> Unit,
    onDismissRemoveConfirm: () -> Unit,
    onDismissWatchlistSheet: () -> Unit,
    onToggleNightMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = CanonlyTheme.colors
    val spacing = CanonlyTheme.spacing
    val listState = rememberLazyListState()

    LaunchedEffect(uiState.messages.size) {
        if (uiState.messages.isNotEmpty()) {
            listState.animateScrollToItem(uiState.messages.lastIndex)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
    ) {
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
                        color = colors.text
                    )
                    Text(
                        text = "Answers from Canonly's own guides",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.mutedText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.width(6.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Remaining daily guide counter pill
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = colors.surfaceMuted
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            for (i in 1..5) {
                                Box(
                                    modifier = Modifier
                                        .size(width = 5.dp, height = 11.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(
                                            if (i <= uiState.questionsRemaining) colors.text else Color.Transparent
                                        )
                                        .border(1.dp, colors.text, RoundedCornerShape(2.dp))
                                )
                            }
                        }
                        Text(
                            text = "${uiState.questionsRemaining} of 5",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = colors.text
                        )
                    }
                }

                DayNightToggleButton(
                    isNightMode = uiState.isNightMode,
                    onToggle = onToggleNightMode,
                    compact = true
                )
            }
        }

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
                    onAddRecommendation = onAddRecommendation
                )
            }
        }

        // Quick Suggestion Chips
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.screenHorizontal, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("Fate watch order?", "Bleach filler?", "Next season dates").forEach { prompt ->
                Surface(
                    onClick = { onSendSuggestion(prompt) },
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("bot_chip_${prompt.take(4).lowercase()}"),
                    shape = RoundedCornerShape(999.dp),
                    color = colors.surface,
                    border = BorderStroke(1.5.dp, colors.border)
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = prompt,
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.text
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
                    top = 6.dp,
                    bottom = spacing.sm
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 50.dp),
                shape = RoundedCornerShape(16.dp),
                color = colors.surface,
                border = BorderStroke(spacing.borderThick, colors.border)
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (uiState.draftInput.isEmpty()) {
                        Text(
                            text = "Ask about order, filler, what's next...",
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.mutedText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = uiState.draftInput,
                        onValueChange = onDraftChange,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.text),
                        cursorBrush = SolidColor(colors.red),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("bot_input_field")
                    )
                }
            }

            Surface(
                onClick = onSendDraft,
                modifier = Modifier
                    .size(50.dp)
                    .testTag("bot_send_button"),
                shape = RoundedCornerShape(14.dp),
                color = colors.red,
                border = BorderStroke(spacing.borderThick, colors.border)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = "Send question to AnimeBot",
                        tint = colors.onRed,
                        modifier = Modifier.size(22.dp)
                    )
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
}

@Composable
private fun BotMessageBubble(
    message: BotMessage,
    addedIds: Set<String>,
    onOpenDetail: (String) -> Unit,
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
            hasShadow = true,
            shadowOffset = 4.dp,
            contentPadding = PaddingValues(14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.text
                )

                // Embedded Filler Guide Link Card
                message.fillerEmbed?.let { embed ->
                    val sampleAnime = SampleAnimeRepository.buildSeedCatalog()
                        .firstOrNull { it.id == embed.animeId }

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
                                    color = Color(0xFF15120F)
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "Open",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = Color(0xFF15120F)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                        contentDescription = "Open filler guide",
                                        tint = Color(0xFF15120F),
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Embedded Recommendation Cards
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
