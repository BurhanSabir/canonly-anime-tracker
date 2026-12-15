package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.anilist.AniListTextUtils
import com.example.data.watchlist.ListEntryEntity
import com.example.data.watchlist.WatchlistTarget
import com.example.model.WatchStatus
import com.example.ui.theme.CanonlyTheme
import com.example.ui.theme.SpaceGroteskFontFamily

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun WatchlistStatusBottomSheet(
    target: WatchlistTarget,
    existingEntry: ListEntryEntity?,
    onSave: (status: WatchStatus, rating: Int?, episodeProgress: Int) -> Unit,
    onRequestRemove: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = CanonlyTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val accent = remember(target.accentColor) { Color(target.accentColor.toInt()) }
    val monogram = remember(target.title) { AniListTextUtils.buildMonogram(target.title) }
    val maxCap = target.effectiveMaxEpisode

    var selectedStatus by remember(target.anilistId, existingEntry) {
        mutableStateOf(
            existingEntry?.watchStatus?.takeIf { it != WatchStatus.NONE } ?: WatchStatus.WATCHING
        )
    }
    var selectedRating by remember(target.anilistId, existingEntry) {
        mutableStateOf(existingEntry?.rating)
    }
    var draftEpisode by remember(target.anilistId, existingEntry) {
        mutableIntStateOf(existingEntry?.currentEpisode ?: 0)
    }
    var draftEpisodeText by remember(target.anilistId, existingEntry) {
        mutableStateOf((existingEntry?.currentEpisode ?: 0).toString())
    }
    var showMarkAllCompletedDialog by remember(target.anilistId) {
        mutableStateOf(false)
    }

    fun updateDraftEpisode(nextValue: Int) {
        val clamped = nextValue.coerceAtLeast(0).let { ep ->
            if (maxCap != null) ep.coerceAtMost(maxCap) else ep
        }
        draftEpisode = clamped
        draftEpisodeText = clamped.toString()
        if (existingEntry?.watchStatus == WatchStatus.COMPLETED &&
            selectedStatus == WatchStatus.COMPLETED &&
            clamped < existingEntry.currentEpisode
        ) {
            selectedStatus = WatchStatus.WATCHING
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surface,
        contentColor = colors.text,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        dragHandle = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header: Cover + Title + Cap info
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MangaCoverArtwork(
                    coverImageUrl = target.coverImageUrl,
                    monogram = monogram,
                    accentColor = accent,
                    contentDescription = "${target.title} cover",
                    monogramSize = 14.sp,
                    modifier = Modifier.size(width = 52.dp, height = 72.dp)
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = if (existingEntry != null) "Update My List" else "Add to My List",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.red
                    )
                    Text(
                        text = target.title,
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.text,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    val totalHint = when {
                        target.totalEpisodes != null -> "${target.totalEpisodes} episodes"
                        target.maxAiredEpisode != null -> "Airing · Ep ${target.maxAiredEpisode} aired"
                        else -> "Ongoing series"
                    }
                    Text(
                        text = totalHint,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.mutedText
                    )
                }
            }

            HorizontalDivider(color = colors.lines, thickness = 1.dp)

            // 5 Watchlist Status Chips
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Watch status",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.text
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    WatchStatus.activeStatuses.forEach { status ->
                        val isSelected = selectedStatus == status
                        val chipBg = if (isSelected) accent else colors.background
                        val chipFg = if (isSelected) {
                            if (accent.luminance() > 0.62f) Color(0xFF15120F) else Color.White
                        } else {
                            colors.text
                        }

                        Surface(
                            onClick = {
                                if (status == WatchStatus.COMPLETED &&
                                    target.totalEpisodes != null &&
                                    draftEpisode < target.totalEpisodes
                                ) {
                                    showMarkAllCompletedDialog = true
                                } else {
                                    selectedStatus = status
                                }
                            },
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("sheet_status_${status.name.lowercase()}"),
                            shape = RoundedCornerShape(12.dp),
                            color = chipBg,
                            border = BorderStroke(2.dp, colors.border)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = chipFg,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                Text(
                                    text = status.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = chipFg
                                )
                            }
                        }
                    }
                }
            }

            // Episode Stepper
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Episode progress",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.text
                    )
                    if (target.totalEpisodes == null && target.maxAiredEpisode != null) {
                        Text(
                            text = "Max aired: Ep ${target.maxAiredEpisode}",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.red
                        )
                    }
                }

                MangaPanelCard(
                    modifier = Modifier.fillMaxWidth(),
                    backgroundColor = colors.background,
                    hasShadow = false,
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        horizontal = 12.dp,
                        vertical = 10.dp
                    )
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        val canDecrement = draftEpisode > 0
                        val canIncrement = maxCap == null || draftEpisode < maxCap

                        Surface(
                            onClick = { if (canDecrement) updateDraftEpisode(draftEpisode - 1) },
                            enabled = canDecrement,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("sheet_ep_minus"),
                            shape = RoundedCornerShape(12.dp),
                            color = if (canDecrement) colors.surface else colors.surfaceMuted,
                            border = BorderStroke(2.dp, colors.border)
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
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = colors.surface,
                                    border = BorderStroke(1.5.dp, colors.border),
                                    modifier = Modifier.defaultMinSize(minWidth = 56.dp, minHeight = 40.dp)
                                ) {
                                    Box(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        BasicTextField(
                                            value = draftEpisodeText,
                                            onValueChange = { raw ->
                                                val digits = raw.filter { it.isDigit() }
                                                if (digits.isEmpty()) {
                                                    draftEpisodeText = ""
                                                    draftEpisode = 0
                                                    if (existingEntry?.watchStatus == WatchStatus.COMPLETED &&
                                                        selectedStatus == WatchStatus.COMPLETED &&
                                                        0 < existingEntry.currentEpisode
                                                    ) {
                                                        selectedStatus = WatchStatus.WATCHING
                                                    }
                                                } else {
                                                    val parsed = digits.toIntOrNull() ?: 0
                                                    val clamped = if (maxCap != null) parsed.coerceAtMost(maxCap) else parsed
                                                    draftEpisode = clamped
                                                    draftEpisodeText = clamped.toString()
                                                    if (existingEntry?.watchStatus == WatchStatus.COMPLETED &&
                                                        selectedStatus == WatchStatus.COMPLETED &&
                                                        clamped < existingEntry.currentEpisode
                                                    ) {
                                                        selectedStatus = WatchStatus.WATCHING
                                                    }
                                                }
                                            },
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            textStyle = TextStyle(
                                                fontFamily = SpaceGroteskFontFamily,
                                                fontWeight = FontWeight.ExtraBold,
                                                fontSize = 18.sp,
                                                color = colors.text,
                                                textAlign = TextAlign.Center
                                            ),
                                            cursorBrush = SolidColor(colors.red),
                                            modifier = Modifier
                                                .width(52.dp)
                                                .testTag("sheet_ep_input")
                                        )
                                    }
                                }
                                val suffixText = when {
                                    target.totalEpisodes != null -> "/ ${target.totalEpisodes}"
                                    target.maxAiredEpisode != null -> "/ ${target.maxAiredEpisode} aired"
                                    else -> "eps"
                                }
                                Text(
                                    text = suffixText,
                                    fontFamily = SpaceGroteskFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 18.sp,
                                    color = colors.mutedText
                                )
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Tap number or +/-",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.mutedText
                            )
                        }

                        Surface(
                            onClick = { if (canIncrement) updateDraftEpisode(draftEpisode + 1) },
                            enabled = canIncrement,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("sheet_ep_plus"),
                            shape = RoundedCornerShape(12.dp),
                            color = if (canIncrement) accent else colors.surfaceMuted,
                            border = BorderStroke(2.dp, colors.border)
                        ) {
                            val plusFg = if (!canIncrement) {
                                colors.mutedText
                            } else if (accent.luminance() > 0.62f) {
                                Color(0xFF15120F)
                            } else {
                                Color.White
                            }
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = "Increase episode",
                                    tint = plusFg,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Optional 1-10 Rating Picker
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Star,
                            contentDescription = null,
                            tint = colors.red,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = selectedRating?.let { "Your rating: $it / 10" } ?: "Rating (optional)",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.text
                        )
                    }
                    if (selectedRating != null) {
                        Surface(
                            onClick = { selectedRating = null },
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("sheet_rating_clear"),
                            color = Color.Transparent
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Clear",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.red
                                )
                            }
                        }
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    for (score in 1..10) {
                        val isRated = selectedRating == score
                        Surface(
                            onClick = {
                                selectedRating = if (isRated) null else score
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("sheet_rating_$score"),
                            shape = RoundedCornerShape(12.dp),
                            color = if (isRated) colors.invertedSurface else colors.background,
                            border = BorderStroke(2.dp, colors.border)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = score.toString(),
                                    fontFamily = SpaceGroteskFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    color = if (isRated) colors.onInvertedSurface else colors.text
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(2.dp))

            // Footer Buttons: Remove (when existing) + Save
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (existingEntry != null) {
                    MangaActionButton(
                        text = "Remove from list",
                        onClick = onRequestRemove,
                        containerColor = colors.surface,
                        contentColor = colors.red,
                        borderColor = colors.red,
                        hasShadow = false,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("sheet_remove_button"),
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = null,
                                tint = colors.red,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    )
                }

                MangaActionButton(
                    text = if (existingEntry != null) "Save" else "Add to list",
                    onClick = { onSave(selectedStatus, selectedRating, draftEpisode) },
                    containerColor = colors.red,
                    contentColor = colors.onRed,
                    hasShadow = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("sheet_save_button")
                )
            }
        }
    }

    val knownTotal = target.totalEpisodes
    if (showMarkAllCompletedDialog && knownTotal != null) {
        ConfirmMarkAllWatchedDialog(
            totalEpisodes = knownTotal,
            onConfirm = {
                showMarkAllCompletedDialog = false
                selectedStatus = WatchStatus.COMPLETED
                draftEpisode = knownTotal
                draftEpisodeText = knownTotal.toString()
            },
            onDismiss = {
                showMarkAllCompletedDialog = false
            }
        )
    }
}

@Composable
fun ConfirmMarkAllWatchedDialog(
    totalEpisodes: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = CanonlyTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        titleContentColor = colors.text,
        textContentColor = colors.text,
        title = {
            Text(
                text = "Mark all $totalEpisodes episodes as watched?",
                style = MaterialTheme.typography.headlineMedium
            )
        },
        text = {
            Text(
                text = "This will set status to Completed and progress to $totalEpisodes episodes.",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.mutedText
            )
        },
        dismissButton = {
            MangaActionButton(
                text = "Cancel",
                onClick = onDismiss,
                containerColor = colors.background,
                contentColor = colors.text,
                hasShadow = false
            )
        },
        confirmButton = {
            MangaActionButton(
                text = "Mark all",
                onClick = onConfirm,
                containerColor = colors.red,
                contentColor = colors.onRed,
                hasShadow = false,
                modifier = Modifier.testTag("confirm_mark_all_watched_button")
            )
        }
    )
}

@Composable
fun ConfirmRemoveFromListDialog(
    title: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = CanonlyTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        titleContentColor = colors.text,
        textContentColor = colors.text,
        title = {
            Text(
                text = "Remove from list?",
                style = MaterialTheme.typography.headlineMedium
            )
        },
        text = {
            Text(
                text = "Remove \"$title\" from your watchlist and clear your watched episode progress?",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.mutedText
            )
        },
        dismissButton = {
            MangaActionButton(
                text = "Keep",
                onClick = onDismiss,
                containerColor = colors.background,
                contentColor = colors.text,
                hasShadow = false
            )
        },
        confirmButton = {
            MangaActionButton(
                text = "Remove",
                onClick = onConfirm,
                containerColor = colors.red,
                contentColor = colors.onRed,
                hasShadow = false,
                modifier = Modifier.testTag("confirm_remove_button")
            )
        }
    )
}

@Composable
fun ConfirmMarkCompletedDialog(
    title: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = CanonlyTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        titleContentColor = colors.text,
        textContentColor = colors.text,
        title = {
            Text(
                text = "Mark as Completed?",
                style = MaterialTheme.typography.headlineMedium
            )
        },
        text = {
            Text(
                text = "You reached the final episode of $title. Move it to Completed?",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.mutedText
            )
        },
        dismissButton = {
            MangaActionButton(
                text = "Not yet",
                onClick = onDismiss,
                containerColor = colors.background,
                contentColor = colors.text,
                hasShadow = false
            )
        },
        confirmButton = {
            MangaActionButton(
                text = "Complete",
                onClick = onConfirm,
                containerColor = colors.red,
                contentColor = colors.onRed,
                hasShadow = false,
                modifier = Modifier.testTag("confirm_completed_button")
            )
        }
    )
}

@Composable
fun ConfirmMarkRangeDialog(
    episodeNumber: Int,
    skipFillerEnabled: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = CanonlyTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        titleContentColor = colors.text,
        textContentColor = colors.text,
        title = {
            Text(
                text = "Mark episodes 1-$episodeNumber as watched?",
                style = MaterialTheme.typography.headlineMedium
            )
        },
        text = {
            val detail = if (skipFillerEnabled) {
                "Canon episodes from 1 to $episodeNumber will be marked watched. Filler and recap episodes along the way will be skipped."
            } else {
                "Episodes 1 through $episodeNumber will be marked as watched."
            }
            Text(
                text = detail,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.mutedText
            )
        },
        dismissButton = {
            MangaActionButton(
                text = "Cancel",
                onClick = onDismiss,
                containerColor = colors.background,
                contentColor = colors.text,
                hasShadow = false
            )
        },
        confirmButton = {
            MangaActionButton(
                text = "Mark 1-$episodeNumber",
                onClick = onConfirm,
                containerColor = colors.red,
                contentColor = colors.onRed,
                hasShadow = false,
                modifier = Modifier.testTag("confirm_mark_range_button")
            )
        }
    )
}

@Composable
fun ConfirmUnmarkFromDialog(
    episodeNumber: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = CanonlyTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        titleContentColor = colors.text,
        textContentColor = colors.text,
        title = {
            Text(
                text = "Unmark from Episode $episodeNumber onward?",
                style = MaterialTheme.typography.headlineMedium
            )
        },
        text = {
            Text(
                text = "Episode $episodeNumber and any watched episodes after it will be unmarked.",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.mutedText
            )
        },
        dismissButton = {
            MangaActionButton(
                text = "Cancel",
                onClick = onDismiss,
                containerColor = colors.background,
                contentColor = colors.text,
                hasShadow = false
            )
        },
        confirmButton = {
            MangaActionButton(
                text = "Unmark",
                onClick = onConfirm,
                containerColor = colors.red,
                contentColor = colors.onRed,
                hasShadow = false,
                modifier = Modifier.testTag("confirm_unmark_button")
            )
        }
    )
}
