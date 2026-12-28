package com.canonly.app.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Refresh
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.canonly.app.R
import com.canonly.app.model.AiringDay
import com.canonly.app.model.AiringEntry
import com.canonly.app.model.CalendarFilterMode
import com.canonly.app.notifications.CanonlyNotifier
import com.canonly.app.ui.components.DayNightToggleButton
import com.canonly.app.ui.components.MangaActionButton
import com.canonly.app.ui.components.MangaCoverArtwork
import com.canonly.app.ui.components.MangaPanelCard
import com.canonly.app.ui.components.mangaHardShadow
import com.canonly.app.ui.theme.CanonlyTheme
import com.canonly.app.ui.theme.SpaceGroteskFontFamily
import com.canonly.app.ui.viewmodel.CalendarUiState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest

@Composable
fun CalendarScreen(
    uiState: CalendarUiState,
    events: Flow<String>,
    onSelectDay: (String) -> Unit,
    onSelectFilterMode: (CalendarFilterMode) -> Unit,
    onToggleBell: (AiringEntry) -> Unit,
    onEnableBell: (AiringEntry) -> Unit = onToggleBell,
    onPermissionDenied: () -> Unit,
    onRetry: () -> Unit,
    onOpenAnimeDetail: (String) -> Unit,
    onToggleNightMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = CanonlyTheme.colors
    val spacing = CanonlyTheme.spacing
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var pendingBellEntry by remember { mutableStateOf<AiringEntry?>(null) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val pending = pendingBellEntry
        pendingBellEntry = null
        if (granted) {
            if (pending != null) {
                onEnableBell(pending)
            }
        } else {
            onPermissionDenied()
        }
    }

    LaunchedEffect(events) {
        events.collectLatest { message ->
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(
                message = message,
                duration = SnackbarDuration.Short
            )
        }
    }

    val handleBellTap: (AiringEntry) -> Unit = { entry ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !CanonlyNotifier.hasNotificationPermission(context)
        ) {
            pendingBellEntry = entry
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            onToggleBell(entry)
        }
    }

    val selectedDay = uiState.selectedDay

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = spacing.screenHorizontal,
                end = spacing.screenHorizontal,
                top = spacing.md,
                bottom = spacing.xxl
            ),
            verticalArrangement = Arrangement.spacedBy(spacing.md)
        ) {
            // Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Airing",
                            style = MaterialTheme.typography.displayLarge,
                            color = colors.text
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        val subtitlePrefix = if (uiState.filterMode == CalendarFilterMode.MY_SHOWS) {
                            "My shows"
                        } else {
                            "All simulcasts"
                        }
                        val rangePart = uiState.dateRangeLabel.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
                        Text(
                            text = "$subtitlePrefix$rangePart · Local time",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.mutedText
                        )
                    }
                    DayNightToggleButton(
                        isNightMode = uiState.isNightMode,
                        onToggle = onToggleNightMode,
                        compact = true
                    )
                }
            }

            // My shows / All airing Segmented Filter
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = colors.surfaceMuted,
                    border = BorderStroke(1.5.dp, colors.border)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        CalendarFilterMode.entries.forEach { mode ->
                            val selected = uiState.filterMode == mode
                            Surface(
                                onClick = { onSelectFilterMode(mode) },
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("calendar_filter_${mode.name.lowercase()}"),
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) colors.invertedSurface else Color.Transparent
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = mode.label,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (selected) colors.onInvertedSurface else colors.text
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 7-day Horizontal Selector
            if (uiState.days.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        uiState.days.forEach { day ->
                            WeekDayChip(
                                day = day,
                                isSelected = day.id == uiState.selectedDayId,
                                onClick = { onSelectDay(day.id) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            when {
                uiState.isLoading -> {
                    item {
                        MangaPanelCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("calendar_loading_card"),
                            hasShadow = true,
                            shadowOffset = 4.dp
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(24.dp),
                                    color = colors.red,
                                    strokeWidth = 3.dp
                                )
                                Text(
                                    text = "Loading airing schedule…",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.text
                                )
                            }
                        }
                    }
                }

                uiState.errorMessage != null -> {
                    item {
                        MangaPanelCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("calendar_error_card"),
                            hasShadow = true,
                            shadowOffset = 4.dp,
                            onClick = onRetry
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 14.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.WifiOff,
                                    contentDescription = uiState.errorMessage,
                                    tint = colors.red,
                                    modifier = Modifier.size(32.dp)
                                )
                                Text(
                                    text = uiState.errorMessage,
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
                                    modifier = Modifier.testTag("calendar_retry_button"),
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

                uiState.filterMode == CalendarFilterMode.MY_SHOWS && uiState.totalEntriesInFilter == 0 -> {
                    item {
                        MangaPanelCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("calendar_empty_my_shows_card"),
                            hasShadow = true,
                            shadowOffset = 4.dp,
                            contentPadding = PaddingValues(18.dp)
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CalendarMonth,
                                    contentDescription = null,
                                    tint = colors.mutedText,
                                    modifier = Modifier.size(32.dp)
                                )
                                Text(
                                    text = stringResource(R.string.calendar_empty_my_shows_title),
                                    style = MaterialTheme.typography.titleLarge,
                                    color = colors.text,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = stringResource(R.string.calendar_empty_my_shows_body),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.mutedText,
                                    textAlign = TextAlign.Center
                                )
                                MangaActionButton(
                                    text = stringResource(R.string.calendar_switch_all_airing),
                                    onClick = { onSelectFilterMode(CalendarFilterMode.ALL_AIRING) },
                                    containerColor = colors.red,
                                    contentColor = colors.onRed,
                                    hasShadow = false,
                                    modifier = Modifier.testTag("calendar_switch_all_airing_button")
                                )
                            }
                        }
                    }
                }

                selectedDay != null -> {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = selectedDay.fullDay,
                                style = MaterialTheme.typography.headlineMedium,
                                color = colors.text
                            )
                            Text(
                                text = "${selectedDay.entries.size} new episode${if (selectedDay.entries.size == 1) "" else "s"}",
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.red
                            )
                        }
                    }

                    if (selectedDay.entries.isEmpty()) {
                        item {
                            MangaPanelCard(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("calendar_empty_day_card"),
                                hasShadow = true,
                                shadowOffset = 4.dp,
                                contentPadding = PaddingValues(18.dp)
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CalendarMonth,
                                        contentDescription = "No airing episodes",
                                        tint = colors.mutedText,
                                        modifier = Modifier.size(32.dp)
                                    )
                                    Text(
                                        text = "No episodes airing on ${selectedDay.fullDay}",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = colors.text,
                                        textAlign = TextAlign.Center
                                    )
                                    Text(
                                        text = stringResource(R.string.calendar_empty_day_body),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.mutedText,
                                        textAlign = TextAlign.Center
                                    )
                                    if (uiState.filterMode == CalendarFilterMode.MY_SHOWS) {
                                        Spacer(modifier = Modifier.height(4.dp))
                                        MangaActionButton(
                                            text = stringResource(R.string.calendar_switch_all_airing),
                                            onClick = { onSelectFilterMode(CalendarFilterMode.ALL_AIRING) },
                                            containerColor = colors.invertedSurface,
                                            contentColor = colors.onInvertedSurface,
                                            hasShadow = false,
                                            modifier = Modifier.testTag("calendar_day_switch_all_button")
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        items(selectedDay.entries, key = { it.id }) { entry ->
                            AiringEntryCard(
                                entry = entry,
                                onOpenDetail = { onOpenAnimeDetail(entry.animeId) },
                                onToggleBell = { handleBellTap(entry) }
                            )
                        }
                    }
                }
            }

            // Honest Japan air-time footnote
            item {
                Text(
                    text = "Times show when episodes air in Japan in your local clock; streaming sites often release later.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.mutedText,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = spacing.screenHorizontal, vertical = 12.dp)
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
}

@Composable
private fun WeekDayChip(
    day: AiringDay,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = CanonlyTheme.colors
    val shape = RoundedCornerShape(12.dp)
    val borderColor = when {
        isSelected -> colors.border
        day.isToday -> colors.red
        else -> colors.border
    }

    val shadowColor = if (isSelected) colors.red else colors.shadow

    Surface(
        onClick = onClick,
        modifier = modifier
            .padding(end = 4.dp, bottom = 4.dp)
            .mangaHardShadow(
                shadowColor = shadowColor,
                cornerRadius = 12.dp,
                offsetX = 4.dp,
                offsetY = 4.dp
            )
            .defaultMinSize(minHeight = 68.dp)
            .testTag("calendar_day_${day.id}"),
        shape = shape,
        color = if (isSelected) colors.invertedSurface else colors.surface,
        border = BorderStroke(2.dp, borderColor)
    ) {
        Column(
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = day.shortDay,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = if (isSelected) colors.onInvertedSurface else colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = day.dateNumber,
                fontFamily = SpaceGroteskFontFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 18.sp,
                color = if (isSelected) colors.onInvertedSurface else colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                modifier = Modifier.height(10.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                day.entries.take(3).forEach { entry ->
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(entry.accentColor)
                            .border(0.8.dp, if (isSelected) colors.onInvertedSurface else colors.border, CircleShape)
                    )
                }
            }
        }
    }
}

@Composable
private fun AiringEntryCard(
    entry: AiringEntry,
    onOpenDetail: () -> Unit,
    onToggleBell: () -> Unit
) {
    val colors = CanonlyTheme.colors
    MangaPanelCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("airing_card_${entry.id}"),
        hasShadow = true,
        shadowOffset = 4.dp,
        onClick = onOpenDetail,
        contentPadding = PaddingValues(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            MangaCoverArtwork(
                coverImageUrl = entry.coverImageUrl,
                monogram = entry.monogram,
                accentColor = entry.accentColor,
                contentDescription = "${entry.title} cover",
                monogramSize = 11.sp,
                cornerRadius = 12.dp,
                modifier = Modifier.size(width = 58.dp, height = 74.dp)
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.text,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = entry.episodeNote,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.mutedText
                )
            }

            if (entry.showBell) {
                Surface(
                    onClick = onToggleBell,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("reminder_bell_${entry.id}"),
                    shape = RoundedCornerShape(14.dp),
                    color = if (entry.reminderEnabled) colors.red else colors.surfaceMuted,
                    border = BorderStroke(CanonlyTheme.spacing.borderThick, colors.border)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (entry.reminderEnabled) {
                                Icons.Rounded.NotificationsActive
                            } else {
                                Icons.Outlined.NotificationsOff
                            },
                            contentDescription = if (entry.reminderEnabled) {
                                "Notifications active for ${entry.title}"
                            } else {
                                "Notifications muted for ${entry.title}"
                            },
                            tint = if (entry.reminderEnabled) colors.onRed else colors.text,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }
    }
}
