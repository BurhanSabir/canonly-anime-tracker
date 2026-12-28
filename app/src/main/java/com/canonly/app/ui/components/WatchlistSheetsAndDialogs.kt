package com.canonly.app.ui.components

import android.content.Intent
import android.net.Uri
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.canonly.app.R
import com.canonly.app.data.anilist.AniListTextUtils
import com.canonly.app.data.watchlist.ListEntryEntity
import com.canonly.app.data.watchlist.WatchlistTarget
import com.canonly.app.model.WatchStatus
import com.canonly.app.ui.theme.CanonlyTheme
import com.canonly.app.ui.theme.SpaceGroteskFontFamily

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
                        target.totalEpisodes == 1 -> "1 episode"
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
                        text = "Remove",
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
                    hasShadow = false,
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

@Composable
fun ConfirmSignOutUnsyncedDialog(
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
                text = "Some changes haven\u2019t backed up yet. Sign out anyway?",
                style = MaterialTheme.typography.headlineMedium
            )
        },
        text = {
            Text(
                text = "Signing out clears the watchlist stored on this phone, so unsynced changes will be lost.",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.mutedText
            )
        },
        dismissButton = {
            MangaActionButton(
                text = "Stay signed in",
                onClick = onDismiss,
                containerColor = colors.background,
                contentColor = colors.text,
                hasShadow = false
            )
        },
        confirmButton = {
            MangaActionButton(
                text = "Sign out anyway",
                onClick = onConfirm,
                containerColor = colors.red,
                contentColor = colors.onRed,
                hasShadow = false,
                modifier = Modifier.testTag("confirm_sign_out_anyway_button")
            )
        }
    )
}

@Composable
fun ConfirmDeleteAccountDialog(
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
                text = "Delete account?",
                style = MaterialTheme.typography.headlineMedium
            )
        },
        text = {
            Text(
                text = "This permanently deletes your cloud watchlist backup, removes your Google-linked Firebase account, and clears your local list on this phone.",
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
                text = "Delete account",
                onClick = onConfirm,
                containerColor = colors.red,
                contentColor = colors.onRed,
                hasShadow = false,
                modifier = Modifier.testTag("confirm_delete_account_button")
            )
        }
    )
}

fun buildReportMistakeMailtoString(
    animeTitle: String,
    anilistId: Int,
    episodeNumber: Int,
    recipientEmail: String = "support@canonly.app"
): String {
    val subject = "Filler guide mistake: $animeTitle (AniList #$anilistId, Ep $episodeNumber)"
    val body = buildString {
        appendLine("Anime: $animeTitle")
        appendLine("AniList ID: $anilistId")
        appendLine("Episode: $episodeNumber")
        appendLine()
        appendLine("Describe the correction (Canon / Filler / Recap):")
    }
    val encodedSubject = java.net.URLEncoder.encode(subject, "UTF-8").replace("+", "%20")
    val encodedBody = java.net.URLEncoder.encode(body, "UTF-8").replace("+", "%20")
    return "mailto:$recipientEmail?subject=$encodedSubject&body=$encodedBody"
}

fun buildReportMistakeIntent(
    animeTitle: String,
    anilistId: Int,
    episodeNumber: Int,
    recipientEmail: String = "support@canonly.app"
): Intent {
    val subject = "Filler guide mistake: $animeTitle (AniList #$anilistId, Ep $episodeNumber)"
    val body = buildString {
        appendLine("Anime: $animeTitle")
        appendLine("AniList ID: $anilistId")
        appendLine("Episode: $episodeNumber")
        appendLine()
        appendLine("Describe the correction (Canon / Filler / Recap):")
    }
    val mailtoUri = Uri.parse(
        buildReportMistakeMailtoString(
            animeTitle = animeTitle,
            anilistId = anilistId,
            episodeNumber = episodeNumber,
            recipientEmail = recipientEmail
        )
    )
    return Intent(Intent.ACTION_SENDTO, mailtoUri).apply {
        putExtra(Intent.EXTRA_EMAIL, arrayOf(recipientEmail))
        putExtra(Intent.EXTRA_SUBJECT, subject)
        putExtra(Intent.EXTRA_TEXT, body)
    }
}

@Composable
fun ReportMistakeDialog(
    animeTitle: String,
    anilistId: Int,
    initialEpisode: Int,
    maxEpisode: Int?,
    onSendEmail: (episodeNumber: Int) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = CanonlyTheme.colors
    val safeMax = maxEpisode?.takeIf { it > 0 }
    val safeInitial = initialEpisode.coerceAtLeast(1).let { ep ->
        if (safeMax != null) ep.coerceAtMost(safeMax) else ep
    }

    var selectedEpisode by remember(anilistId, safeInitial) { mutableIntStateOf(safeInitial) }
    var episodeText by remember(anilistId, safeInitial) { mutableStateOf(safeInitial.toString()) }

    fun setEpisode(next: Int) {
        val clamped = next.coerceAtLeast(1).let { ep ->
            if (safeMax != null) ep.coerceAtMost(safeMax) else ep
        }
        selectedEpisode = clamped
        episodeText = clamped.toString()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        titleContentColor = colors.text,
        textContentColor = colors.text,
        title = {
            Text(
                text = "Report a mistake",
                style = MaterialTheme.typography.headlineMedium
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Pick the episode number for $animeTitle (AniList #$anilistId) to pre-fill an email to support.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.mutedText
                )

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
                        val canDecrement = selectedEpisode > 1
                        val canIncrement = safeMax == null || selectedEpisode < safeMax

                        Surface(
                            onClick = { if (canDecrement) setEpisode(selectedEpisode - 1) },
                            enabled = canDecrement,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("report_mistake_ep_minus"),
                            shape = RoundedCornerShape(12.dp),
                            color = if (canDecrement) colors.surface else colors.surfaceMuted,
                            border = BorderStroke(2.dp, colors.border)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Remove,
                                    contentDescription = "Previous episode",
                                    tint = if (canDecrement) colors.text else colors.mutedText,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Ep",
                                fontFamily = SpaceGroteskFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                color = colors.mutedText
                            )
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
                                        value = episodeText,
                                        onValueChange = { raw ->
                                            val digits = raw.filter { it.isDigit() }
                                            if (digits.isEmpty()) {
                                                episodeText = ""
                                            } else {
                                                val parsed = (digits.toIntOrNull() ?: 1).coerceAtLeast(1)
                                                val clamped = if (safeMax != null) parsed.coerceAtMost(safeMax) else parsed
                                                selectedEpisode = clamped
                                                episodeText = clamped.toString()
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
                                            .width(56.dp)
                                            .testTag("report_mistake_ep_input")
                                    )
                                }
                            }
                        }

                        Surface(
                            onClick = { if (canIncrement) setEpisode(selectedEpisode + 1) },
                            enabled = canIncrement,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("report_mistake_ep_plus"),
                            shape = RoundedCornerShape(12.dp),
                            color = if (canIncrement) colors.red else colors.surfaceMuted,
                            border = BorderStroke(2.dp, colors.border)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = "Next episode",
                                    tint = if (canIncrement) colors.onRed else colors.mutedText,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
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
                text = "Open email",
                onClick = { onSendEmail(selectedEpisode.coerceAtLeast(1)) },
                containerColor = colors.red,
                contentColor = colors.onRed,
                hasShadow = false,
                modifier = Modifier.testTag("report_mistake_send_button")
            )
        }
    )
}

@Composable
fun ConfirmAddAllToWatchDialog(
    count: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = CanonlyTheme.colors
    val noun = if (count == 1) "entry" else "entries"
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        titleContentColor = colors.text,
        textContentColor = colors.text,
        title = {
            Text(
                text = "Add $count $noun to Plan to Watch?",
                style = MaterialTheme.typography.headlineMedium
            )
        },
        text = {
            Text(
                text = "$count main-story $noun will be added to your watchlist as Plan to Watch at Episode 0. Entries already in your list stay unchanged.",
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
                text = "Add $count",
                onClick = onConfirm,
                containerColor = colors.red,
                contentColor = colors.onRed,
                hasShadow = false,
                modifier = Modifier.testTag("confirm_add_all_plan_button")
            )
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun QuickRatingBottomSheet(
    title: String,
    coverImageUrl: String?,
    accentColorLong: Long,
    initialRating: Int? = null,
    onSaveRating: (Int) -> Unit,
    onSkip: () -> Unit
) {
    val colors = CanonlyTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val accent = remember(accentColorLong) { Color(accentColorLong.toInt()) }
    val monogram = remember(title) { AniListTextUtils.buildMonogram(title) }
    var selectedRating by remember(title, initialRating) {
        mutableStateOf(initialRating?.takeIf { it in 1..10 } ?: 8)
    }

    ModalBottomSheet(
        onDismissRequest = onSkip,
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
                .padding(horizontal = 20.dp, vertical = 20.dp)
                .testTag("quick_rating_sheet"),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MangaCoverArtwork(
                    coverImageUrl = coverImageUrl,
                    monogram = monogram,
                    accentColor = accent,
                    contentDescription = "$title cover",
                    monogramSize = 14.sp,
                    modifier = Modifier.size(width = 50.dp, height = 68.dp)
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = stringResource(R.string.quick_rating_title),
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.red
                    )
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.text,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = stringResource(R.string.quick_rating_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.mutedText
                    )
                }
            }

            HorizontalDivider(color = colors.lines, thickness = 1.dp)

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                (1..10).forEach { score ->
                    val isSelected = selectedRating == score
                    Surface(
                        onClick = { selectedRating = score },
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .testTag("quick_rating_pill_$score"),
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSelected) colors.red else colors.background,
                        border = BorderStroke(2.dp, colors.border)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Star,
                                contentDescription = "Rate $score out of 10",
                                tint = if (isSelected) colors.onRed else colors.red,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = score.toString(),
                                fontFamily = SpaceGroteskFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = if (isSelected) colors.onRed else colors.text
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MangaActionButton(
                    text = stringResource(R.string.skip_action),
                    onClick = onSkip,
                    containerColor = colors.background,
                    contentColor = colors.text,
                    hasShadow = false,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("quick_rating_skip_button")
                )
                MangaActionButton(
                    text = stringResource(R.string.save_rating),
                    onClick = { onSaveRating(selectedRating) },
                    containerColor = colors.invertedSurface,
                    contentColor = colors.onInvertedSurface,
                    hasShadow = true,
                    modifier = Modifier
                        .weight(1.5f)
                        .testTag("quick_rating_save_button")
                )
            }
        }
    }
}



