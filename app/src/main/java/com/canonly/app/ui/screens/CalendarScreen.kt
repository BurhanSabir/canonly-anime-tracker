package com.canonly.app.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.canonly.app.R
import com.canonly.app.model.AiringDay
import com.canonly.app.model.AiringEntry
import com.canonly.app.model.CalendarFilterMode
import com.canonly.app.notifications.CanonlyNotifier
import com.canonly.app.ui.components.ArtworkHero
import com.canonly.app.ui.components.BigText
import com.canonly.app.ui.components.MangaActionButton
import com.canonly.app.ui.components.MangaCoverArtwork
import com.canonly.app.ui.components.MangaPanelCard
import com.canonly.app.ui.components.RoundArtworkButton
import com.canonly.app.ui.components.bigTextSize
import com.canonly.app.ui.components.shortCountdown
import com.canonly.app.ui.theme.CanonlyTheme
import com.canonly.app.ui.theme.DisplayFontFamily
import com.canonly.app.ui.theme.vividOn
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
                            text = "Calendar",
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
                            text = "$subtitlePrefix$rangePart",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.mutedText
                        )
                    }
                }
            }

            // My shows / All airing Segmented Filter
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = colors.surface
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
                                color = when {
                                    !selected -> Color.Transparent
                                    colors.isNight -> colors.border
                                    else -> colors.background
                                }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = mode.label,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (selected) colors.text else colors.mutedText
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
                                .testTag("calendar_loading_card")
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
                                    color = colors.primary,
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
                                    tint = colors.primary,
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
                                    containerColor = colors.primary,
                                    contentColor = colors.onPrimary,
                                    modifier = Modifier.testTag("calendar_retry_button"),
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

                uiState.filterMode == CalendarFilterMode.MY_SHOWS && uiState.totalEntriesInFilter == 0 -> {
                    item {
                        MangaPanelCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("calendar_empty_my_shows_card"),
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
                                    containerColor = colors.primary,
                                    contentColor = colors.onPrimary,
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
                                style = MaterialTheme.typography.titleLarge,
                                color = colors.text,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${selectedDay.entries.size} new",
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.mutedText,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    if (selectedDay.entries.isEmpty()) {
                        item {
                            MangaPanelCard(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("calendar_empty_day_card"),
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
                                            modifier = Modifier.testTag("calendar_day_switch_all_button")
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        // The next show to air is the big one. The rest follow by time.
                        val nowSeconds = System.currentTimeMillis() / 1_000L
                        val upNext = selectedDay.entries.firstOrNull { (it.airingAtSeconds ?: 0L) > nowSeconds }
                        if (upNext != null) {
                            item(key = "next_${upNext.id}") {
                                NextToAirCard(
                                    entry = upNext,
                                    secondsLeft = ((upNext.airingAtSeconds ?: nowSeconds) - nowSeconds).toInt(),
                                    onOpenDetail = { onOpenAnimeDetail(upNext.animeId) },
                                    onToggleBell = { handleBellTap(upNext) }
                                )
                            }
                        }
                        items(selectedDay.entries.filter { it !== upNext }, key = { it.id }) { entry ->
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
        day.isToday && !isSelected -> colors.border
        else -> colors.cardBorder
    }

    Surface(
        onClick = onClick,
        modifier = modifier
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
                text = day.shortDay.lowercase().replaceFirstChar { it.uppercase() },
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 11.sp),
                color = if (isSelected) colors.onInvertedSurface else colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = day.dateNumber,
                fontFamily = DisplayFontFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 17.sp,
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
private fun NextToAirCard(
    entry: AiringEntry,
    secondsLeft: Int,
    onOpenDetail: () -> Unit,
    onToggleBell: () -> Unit
) {
    val accent = remember(entry.accentColor) { entry.accentColor.vividOn(isNight = true) }
    Box(modifier = Modifier.clip(RoundedCornerShape(22.dp))) {
        ArtworkHero(
            coverImageUrl = entry.coverImageUrl,
            accentColor = entry.accentColor,
            contentDescription = "${entry.title} cover",
            height = 270.dp,
            modifier = Modifier
                .clickable(onClickLabel = "Open details", onClick = onOpenDetail)
                .testTag("calendar_next_card")
        ) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 18.dp, end = 76.dp, top = 90.dp, bottom = 14.dp)
            ) {
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.titleLarge.copy(lineBreak = LineBreak.Heading),
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = entry.episodeNumber?.let { "Episode $it airs in Japan in" } ?: "Airs in Japan in",
                    style = MaterialTheme.typography.bodyLarge,
                    color = Color.White.copy(alpha = 0.88f)
                )
                val countdown = shortCountdown(secondsLeft)
                BigText(text = countdown, size = bigTextSize(countdown, largest = 84f).dp, color = accent)
                if (entry.airTimeLabel.isNotBlank()) {
                    Text(
                        text = "At ${entry.airTimeLabel} on your clock",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.88f)
                    )
                }
            }
            if (entry.showBell) {
                RoundArtworkButton(
                    icon = if (entry.reminderEnabled) Icons.Rounded.NotificationsActive else Icons.Outlined.NotificationsOff,
                    contentDescription = bellDescription(entry),
                    onClick = onToggleBell,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp)
                        .testTag("reminder_bell_${entry.id}")
                )
            }
        }
    }
}

private fun bellDescription(entry: AiringEntry): String =
    if (entry.reminderEnabled) "Notifications active for ${entry.title}" else "Notifications muted for ${entry.title}"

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
                if (entry.airTimeLabel.isNotBlank()) {
                    Text(text = entry.airTimeLabel, style = MaterialTheme.typography.titleLarge, color = colors.text)
                }
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.text,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (entry.airTimeLabel.isNotBlank() && entry.episodeNumber != null) {
                        "Episode ${entry.episodeNumber}"
                    } else {
                        entry.episodeNote
                    },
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
                    color = if (entry.reminderEnabled) colors.primary else colors.surfaceMuted,
                    border = BorderStroke(CanonlyTheme.spacing.borderThick, colors.cardBorder)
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
                            tint = if (entry.reminderEnabled) colors.onPrimary else colors.text,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }
    }
}
