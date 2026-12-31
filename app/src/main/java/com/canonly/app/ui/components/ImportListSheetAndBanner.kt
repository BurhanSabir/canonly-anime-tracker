package com.canonly.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.canonly.app.ui.theme.CanonlyTheme
import com.canonly.app.ui.viewmodel.ImportSourceTab
import com.canonly.app.ui.viewmodel.ListImportUiState

@Composable
fun ImportProgressBanner(
    importState: ListImportUiState,
    onOpenSheet: () -> Unit,
    onDismissBanner: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = CanonlyTheme.colors
    val isError = importState.errorMessage != null && !importState.isRunning
    val isSuccess = importState.summaryMessage != null && !importState.isRunning

    MangaPanelCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("profile_import_banner"),
        backgroundColor = colors.surface,
        borderColor = if (isError) colors.danger else colors.border,
        onClick = onOpenSheet,
        contentPadding = PaddingValues(start = 14.dp, top = 12.dp, end = 6.dp, bottom = 12.dp)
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
                    imageVector = when {
                        isError -> Icons.Rounded.ErrorOutline
                        isSuccess -> Icons.Rounded.CheckCircle
                        else -> Icons.Rounded.CloudDownload
                    },
                    contentDescription = "List import status",
                    tint = colors.primary,
                    modifier = Modifier.size(20.dp)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                val titleText = when {
                    importState.isRunning -> importState.phaseText.ifBlank { "Importing list\u2026" }
                    isSuccess -> "Import finished"
                    else -> "Import issue"
                }
                Text(
                    text = titleText,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (importState.isRunning) {
                    if (importState.totalCount > 0) {
                        val fraction = (importState.processedCount.toFloat() / importState.totalCount.toFloat())
                            .coerceIn(0f, 1f)
                        LinearProgressIndicator(
                            progress = { fraction },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(999.dp)),
                            color = colors.primary,
                            trackColor = colors.surfaceMuted
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(999.dp)),
                            color = colors.primary,
                            trackColor = colors.surfaceMuted
                        )
                    }
                } else {
                    Text(
                        text = importState.summaryMessage ?: importState.errorMessage.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isError) colors.danger else colors.mutedText
                    )
                }
            }

            if (!importState.isRunning) {
                IconButton(
                    onClick = onDismissBanner,
                    modifier = Modifier.testTag("profile_import_banner_dismiss")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Dismiss import summary",
                        tint = colors.mutedText,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportListBottomSheet(
    importState: ListImportUiState,
    onSelectSource: (ImportSourceTab) -> Unit,
    onAniListUsernameChanged: (String) -> Unit,
    onStartAniListImport: () -> Unit,
    onPickMalFile: () -> Unit,
    onStartMalImport: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = CanonlyTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surface,
        contentColor = colors.text,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                // Moves above the keyboard, and scrolls on small phones, so the button is always in reach
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 10.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Import my list",
                        style = MaterialTheme.typography.headlineMedium,
                        color = colors.text
                    )
                    Text(
                        text = "Existing anime in your list won\u2019t be overwritten.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.mutedText
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("import_sheet_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close import sheet",
                        tint = colors.text
                    )
                }
            }

            // Source selector tabs
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ImportSourceTab.entries.forEach { tab ->
                    val selected = tab == importState.selectedSource
                    Surface(
                        onClick = { if (!importState.isRunning) onSelectSource(tab) },
                        enabled = !importState.isRunning,
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("import_source_${tab.name.lowercase()}"),
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) colors.primary else colors.background,
                        border = BorderStroke(2.dp, colors.cardBorder)
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selected) colors.onPrimary else colors.text
                            )
                        }
                    }
                }
            }

            when (importState.selectedSource) {
                ImportSourceTab.ANILIST -> {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = importState.anilistUsername,
                            onValueChange = onAniListUsernameChanged,
                            enabled = !importState.isRunning,
                            singleLine = true,
                            label = { Text("AniList username") },
                            placeholder = { Text("e.g. canonly_fan") },
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(
                                onDone = { if (!importState.isRunning) onStartAniListImport() }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("import_anilist_username_input"),
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = colors.border,
                                unfocusedBorderColor = colors.lines,
                                focusedTextColor = colors.text,
                                unfocusedTextColor = colors.text,
                                focusedLabelColor = colors.text,
                                unfocusedLabelColor = colors.mutedText,
                                cursorColor = colors.primary
                            )
                        )
                        Text(
                            text = "Public AniList profiles only. Adult and Ecchi entries are filtered out.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.mutedText
                        )
                        MangaActionButton(
                            text = if (importState.isRunning) "Importing\u2026" else "Import from AniList",
                            onClick = onStartAniListImport,
                            enabled = !importState.isRunning && importState.anilistUsername.isNotBlank(),
                            containerColor = colors.primary,
                            contentColor = colors.onPrimary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("import_anilist_start_button")
                        )
                    }
                }

                ImportSourceTab.MYANIMELIST -> {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        MangaPanelCard(
                            modifier = Modifier.fillMaxWidth(),
                            backgroundColor = colors.background,
                            contentPadding = PaddingValues(14.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Description,
                                    contentDescription = "Selected MAL file",
                                    tint = colors.primary,
                                    modifier = Modifier.size(22.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = importState.selectedMalFileName ?: "No file chosen yet",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = colors.text,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "Pick an exported .xml or .xml.gz file from MyAnimeList",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.mutedText
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            MangaActionButton(
                                text = "Choose file",
                                onClick = onPickMalFile,
                                enabled = !importState.isRunning,
                                containerColor = colors.background,
                                contentColor = colors.text,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("import_mal_pick_file_button"),
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.FolderOpen,
                                        contentDescription = null,
                                        tint = colors.text,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            )
                            MangaActionButton(
                                text = if (importState.isRunning) "Importing\u2026" else "Import file",
                                onClick = onStartMalImport,
                                enabled = !importState.isRunning && importState.selectedMalUriString != null,
                                containerColor = colors.primary,
                                contentColor = colors.onPrimary,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("import_mal_start_button")
                            )
                        }
                    }
                }
            }

            // Live progress inside modal
            if (importState.isRunning) {
                MangaPanelCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("import_sheet_progress_card"),
                    backgroundColor = colors.background,
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = importState.phaseText.ifBlank { "Importing\u2026" },
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.text
                        )
                        if (importState.totalCount > 0) {
                            val fraction = (importState.processedCount.toFloat() / importState.totalCount.toFloat())
                                .coerceIn(0f, 1f)
                            LinearProgressIndicator(
                                progress = { fraction },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(999.dp)),
                                color = colors.primary,
                                trackColor = colors.surfaceMuted
                            )
                        } else {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(999.dp)),
                                color = colors.primary,
                                trackColor = colors.surfaceMuted
                            )
                        }
                        Text(
                            text = "You can close this sheet while the import finishes in the background.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.mutedText
                        )
                    }
                }
            }

            // Summary or Error card
            if (!importState.isRunning && importState.summaryMessage != null) {
                MangaPanelCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("import_sheet_summary_card"),
                    backgroundColor = colors.background,
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = "Import complete",
                            tint = colors.primary,
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            text = importState.summaryMessage,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = colors.text
                        )
                    }
                }
            }

            if (!importState.isRunning && importState.errorMessage != null) {
                MangaPanelCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("import_sheet_error_card"),
                    backgroundColor = colors.background,
                    borderColor = colors.primary,
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = "Import error",
                            tint = colors.primary,
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            text = importState.errorMessage,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                            color = colors.primary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}
