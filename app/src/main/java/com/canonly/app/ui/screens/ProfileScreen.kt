package com.canonly.app.ui.screens

import android.Manifest
import android.content.Context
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.canonly.app.BuildConfig
import com.canonly.app.R
import com.canonly.app.data.sync.AuthUser
import com.canonly.app.data.sync.SyncState
import com.canonly.app.model.Anime
import com.canonly.app.notifications.CanonlyNotifier
import com.canonly.app.ui.components.CanonlyLogoBadge
import com.canonly.app.ui.components.ConfirmDeleteAccountDialog
import com.canonly.app.ui.components.ConfirmSignOutUnsyncedDialog
import com.canonly.app.ui.components.DayNightToggleButton
import com.canonly.app.ui.components.ImportListBottomSheet
import com.canonly.app.ui.components.ImportProgressBanner
import com.canonly.app.ui.components.MangaActionButton
import com.canonly.app.ui.components.MangaCoverArtwork
import com.canonly.app.ui.components.MangaPanelCard
import com.canonly.app.ui.components.mangaHardShadow
import com.canonly.app.ui.theme.CanonlyTheme
import com.canonly.app.ui.theme.SpaceGroteskFontFamily
import com.canonly.app.ui.viewmodel.ImportSourceTab
import com.canonly.app.ui.viewmodel.ProfileListTab
import com.canonly.app.ui.viewmodel.ProfileUiState
import android.net.Uri
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest

@Composable
fun ProfileScreen(
    uiState: ProfileUiState,
    events: Flow<String>,
    onSelectTab: (ProfileListTab) -> Unit,
    onToggleNightMode: () -> Unit,
    onToggleSkipFiller: () -> Unit,
    onToggleHideTitles: () -> Unit,
    onSignInWithGoogle: (Context) -> Unit,
    onRequestSignOut: () -> Unit,
    onConfirmSignOutAnyway: () -> Unit,
    onDismissSignOutDialog: () -> Unit,
    onRequestDeleteAccount: () -> Unit,
    onConfirmDeleteAccount: (Context) -> Unit,
    onDismissDeleteAccountDialog: () -> Unit,
    onRetrySync: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenAnimeDetail: (String) -> Unit,
    onToggleEpisodeNotifications: (Boolean) -> Unit = {},
    onNotificationPermissionDenied: () -> Unit = {},
    onSendDebugTestNotification: () -> Unit = {},
    onOpenImportSheet: () -> Unit = {},
    onDismissImportSheet: () -> Unit = {},
    onDismissImportBanner: () -> Unit = {},
    onSelectImportSource: (ImportSourceTab) -> Unit = {},
    onAniListUsernameChanged: (String) -> Unit = {},
    onStartAniListImport: () -> Unit = {},
    onMalFilePicked: (Uri?) -> Unit = {},
    onStartMalImport: () -> Unit = {},
    onOpenAbout: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val colors = CanonlyTheme.colors
    val spacing = CanonlyTheme.spacing
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var pendingNotificationAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    val malDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        onMalFilePicked(uri)
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val action = pendingNotificationAction
        pendingNotificationAction = null
        if (granted) {
            action?.invoke()
        } else {
            onNotificationPermissionDenied()
        }
    }

    val runWithNotificationPermission: (() -> Unit) -> Unit = { action ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !CanonlyNotifier.hasNotificationPermission(context)
        ) {
            pendingNotificationAction = action
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            action()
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
            verticalArrangement = Arrangement.spacedBy(spacing.sectionGap)
        ) {
            // Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CanonlyLogoBadge()
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "Profile",
                                style = MaterialTheme.typography.headlineLarge,
                                color = colors.text
                            )
                            Text(
                                text = if (uiState.authUser != null) {
                                    "Cloud sync active · ${uiState.authUser.email ?: "Signed in"}"
                                } else {
                                    "Offline watchlist · Local storage"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.mutedText,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    DayNightToggleButton(
                        isNightMode = uiState.preferences.isNightMode,
                        onToggle = onToggleNightMode
                    )
                }
            }

            // Live list import progress / summary banner
            if (uiState.importState.showBanner) {
                item {
                    ImportProgressBanner(
                        importState = uiState.importState,
                        onOpenSheet = onOpenImportSheet,
                        onDismissBanner = onDismissImportBanner
                    )
                }
            }

            // Optional Cloud Backup & Account Card
            item {
                AccountSyncCard(
                    authUser = uiState.authUser,
                    syncState = uiState.syncState,
                    isBusy = uiState.isAuthBusy,
                    onSignInClick = { onSignInWithGoogle(context) },
                    onSignOutClick = onRequestSignOut,
                    onRetrySync = onRetrySync
                )
            }

            // Watchlist Stats Row (Computed strictly from Room)
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    StatTile(
                        value = uiState.totalEpisodesWatched.toString(),
                        label = "Eps watched",
                        inverted = false,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("profile_stat_watched")
                    )
                    StatTile(
                        value = uiState.totalFillerSkipped.toString(),
                        label = "Filler skipped",
                        inverted = false,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("profile_stat_skipped")
                    )
                    StatTile(
                        value = "${uiState.totalHoursSaved} hrs",
                        label = "Time saved",
                        inverted = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("profile_stat_hours")
                    )
                }
            }

            // Preferences, Spoiler/Filler Controls & Account Settings
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Settings",
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.text
                    )
                    MangaPanelCard(
                        modifier = Modifier.fillMaxWidth(),
                        hasShadow = true,
                        shadowOffset = 4.dp,
                        contentPadding = PaddingValues(0.dp)
                    ) {
                        Column {
                            SettingsSwitchRow(
                                title = "Night ink theme",
                                subtitle = if (uiState.preferences.isNightMode) {
                                    "Night colors active (#15120F)"
                                } else {
                                    "Paper day colors active (#F3EEE4)"
                                },
                                checked = uiState.preferences.isNightMode,
                                onToggle = onToggleNightMode,
                                testTag = "profile_night_switch"
                            )
                            HorizontalDivider(color = colors.lines, thickness = 1.dp)
                            SettingsSwitchRow(
                                title = "Skip filler by default",
                                subtitle = "Fold filler & recap runs away in episode lists",
                                checked = uiState.preferences.skipFillerEnabled,
                                onToggle = onToggleSkipFiller,
                                testTag = "profile_skip_filler_switch"
                            )
                            HorizontalDivider(color = colors.lines, thickness = 1.dp)
                            SettingsSwitchRow(
                                title = "Hide episode titles",
                                subtitle = "Keep episode numbers spoiler-free",
                                checked = uiState.preferences.hideEpisodeTitles,
                                onToggle = onToggleHideTitles,
                                testTag = "profile_hide_titles_switch"
                            )
                            HorizontalDivider(color = colors.lines, thickness = 1.dp)
                            SettingsSwitchRow(
                                title = stringResource(R.string.episode_notifications_title),
                                subtitle = stringResource(R.string.episode_notifications_subtitle),
                                checked = uiState.notificationsEnabled,
                                onToggle = {
                                    if (!uiState.notificationsEnabled) {
                                        runWithNotificationPermission {
                                            onToggleEpisodeNotifications(true)
                                        }
                                    } else {
                                        onToggleEpisodeNotifications(false)
                                    }
                                },
                                testTag = "profile_notifications_switch"
                            )
                            if (BuildConfig.DEBUG) {
                                HorizontalDivider(color = colors.lines, thickness = 1.dp)
                                Surface(
                                    onClick = {
                                        runWithNotificationPermission {
                                            onSendDebugTestNotification()
                                        }
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 56.dp)
                                        .testTag("profile_send_test_notification_button"),
                                    color = Color.Transparent
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.NotificationsActive,
                                            contentDescription = stringResource(R.string.send_test_notification),
                                            tint = colors.red,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = stringResource(R.string.send_test_notification),
                                                style = MaterialTheme.typography.titleMedium,
                                                color = colors.text
                                            )
                                            Text(
                                                text = "Debug build only · preview episode alert with Mark watched action",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = colors.mutedText
                                            )
                                        }
                                    }
                                }
                            }
                            HorizontalDivider(color = colors.lines, thickness = 1.dp)
                            Surface(
                                onClick = onOpenImportSheet,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 56.dp)
                                    .testTag("profile_import_my_list_row"),
                                color = Color.Transparent
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Download,
                                        contentDescription = stringResource(R.string.import_my_list_title),
                                        tint = colors.red,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = stringResource(R.string.import_my_list_title),
                                            style = MaterialTheme.typography.titleMedium,
                                            color = colors.text
                                        )
                                        Text(
                                            text = stringResource(R.string.import_my_list_subtitle),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = colors.mutedText
                                        )
                                    }
                                }
                            }
                            HorizontalDivider(color = colors.lines, thickness = 1.dp)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 14.dp)
                                    .testTag("content_filter_status"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Shield,
                                    contentDescription = "Hentai & Ecchi blocked",
                                    tint = colors.red,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = "Hentai & Ecchi blocked",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.text
                                )
                            }
                            HorizontalDivider(color = colors.lines, thickness = 1.dp)
                            Surface(
                                onClick = onOpenAbout,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 56.dp)
                                    .testTag("profile_about_row"),
                                color = Color.Transparent
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Info,
                                        contentDescription = null,
                                        tint = colors.red,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = stringResource(R.string.about_title),
                                            style = MaterialTheme.typography.titleMedium,
                                            color = colors.text
                                        )
                                        Text(
                                            text = stringResource(R.string.about_subtitle),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = colors.mutedText
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                        contentDescription = null,
                                        tint = colors.mutedText,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            if (uiState.authUser != null) {
                                HorizontalDivider(color = colors.lines, thickness = 1.dp)
                                Surface(
                                    onClick = {
                                        if (!uiState.isAuthBusy) onRequestDeleteAccount()
                                    },
                                    enabled = !uiState.isAuthBusy,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 56.dp)
                                        .testTag("profile_delete_account_row"),
                                    color = Color.Transparent
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteForever,
                                            contentDescription = stringResource(R.string.delete_account),
                                            tint = colors.red,
                                            modifier = Modifier.size(22.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = stringResource(R.string.delete_account),
                                                style = MaterialTheme.typography.titleMedium,
                                                color = colors.red
                                            )
                                            Text(
                                                text = "Erase cloud backup, Firebase account, and local list",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = colors.mutedText
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // My Watchlist 5 Status Tabs
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "My watchlist",
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.text
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(ProfileListTab.entries) { tab ->
                            val selected = tab == uiState.selectedTab
                            Surface(
                                onClick = { onSelectTab(tab) },
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("profile_tab_${tab.name.lowercase()}"),
                                shape = RoundedCornerShape(999.dp),
                                color = if (selected) colors.invertedSurface else colors.surface,
                                border = BorderStroke(2.dp, colors.border)
                            ) {
                                Box(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = tab.label,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (selected) colors.onInvertedSurface else colors.text,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Watchlist Items or Empty State
            if (uiState.watchlistAnime.isEmpty()) {
                item {
                    MangaPanelCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("profile_empty_watchlist_card"),
                        hasShadow = true,
                        shadowOffset = 4.dp,
                        contentPadding = PaddingValues(18.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = if (uiState.totalWatchlistCount == 0) {
                                    stringResource(R.string.your_list_is_empty)
                                } else {
                                    "Nothing in ${uiState.selectedTab.label}"
                                },
                                style = MaterialTheme.typography.titleLarge,
                                color = colors.text
                            )
                            Text(
                                text = if (uiState.totalWatchlistCount == 0) {
                                    "Anime you add from Search or Details will appear here and work offline."
                                } else {
                                    "Shows marked as ${uiState.selectedTab.label} will appear in this tab."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.mutedText
                            )
                            if (uiState.totalWatchlistCount == 0) {
                                MangaActionButton(
                                    text = stringResource(R.string.find_an_anime),
                                    onClick = onOpenSearch,
                                    containerColor = colors.red,
                                    contentColor = colors.onRed,
                                    hasShadow = false,
                                    modifier = Modifier.testTag("profile_find_anime_button"),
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
                }
            } else {
                items(uiState.watchlistAnime, key = { it.anilistId ?: it.id }) { anime ->
                    WatchlistRowCard(
                        anime = anime,
                        onClick = { onOpenAnimeDetail(anime.id) }
                    )
                }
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

    if (uiState.showSignOutUnsyncedDialog) {
        ConfirmSignOutUnsyncedDialog(
            onConfirm = onConfirmSignOutAnyway,
            onDismiss = onDismissSignOutDialog
        )
    }

    if (uiState.showDeleteAccountDialog) {
        ConfirmDeleteAccountDialog(
            onConfirm = { onConfirmDeleteAccount(context) },
            onDismiss = onDismissDeleteAccountDialog
        )
    }

    if (uiState.importState.isSheetOpen) {
        ImportListBottomSheet(
            importState = uiState.importState,
            onSelectSource = onSelectImportSource,
            onAniListUsernameChanged = onAniListUsernameChanged,
            onStartAniListImport = onStartAniListImport,
            onPickMalFile = {
                malDocumentLauncher.launch(
                    arrayOf(
                        "text/xml",
                        "application/xml",
                        "application/gzip",
                        "application/x-gzip",
                        "*/*"
                    )
                )
            },
            onStartMalImport = onStartMalImport,
            onDismiss = onDismissImportSheet
        )
    }
}

@Composable
private fun AccountSyncCard(
    authUser: AuthUser?,
    syncState: SyncState,
    isBusy: Boolean,
    onSignInClick: () -> Unit,
    onSignOutClick: () -> Unit,
    onRetrySync: () -> Unit
) {
    val colors = CanonlyTheme.colors
    MangaPanelCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("profile_account_sync_card"),
        hasShadow = true,
        shadowOffset = 4.dp,
        contentPadding = PaddingValues(16.dp)
    ) {
        if (authUser == null) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.backup_sync_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.text
                )
                Text(
                    text = stringResource(R.string.backup_sync_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.mutedText
                )
                MangaActionButton(
                    text = if (isBusy) "Signing in\u2026" else stringResource(R.string.continue_with_google),
                    onClick = onSignInClick,
                    enabled = !isBusy,
                    containerColor = colors.invertedSurface,
                    contentColor = colors.onInvertedSurface,
                    hasShadow = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("profile_continue_google_button"),
                    leadingIcon = {
                        if (isBusy) {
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
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    val syncIcon = when (syncState) {
                        SyncState.SYNCING, SyncState.PENDING -> Icons.Rounded.CloudSync
                        SyncState.ERROR -> Icons.Rounded.CloudOff
                        SyncState.SYNCED, SyncState.IDLE -> Icons.Rounded.CloudDone
                    }
                    val syncLabel = when (syncState) {
                        SyncState.PENDING -> "Waiting to back up changes\u2026"
                        SyncState.SYNCING -> "Syncing with cloud\u2026"
                        SyncState.ERROR -> "Backup paused \u00B7 will retry when online"
                        SyncState.SYNCED, SyncState.IDLE -> "All changes backed up"
                    }
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.red.copy(alpha = 0.14f))
                            .border(1.5.dp, colors.border, RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = syncIcon,
                            contentDescription = syncLabel,
                            tint = colors.red,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = authUser.email ?: authUser.displayName ?: "Signed-in account",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("profile_signed_in_email")
                        )
                        Text(
                            text = syncLabel,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.mutedText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (syncState == SyncState.ERROR || syncState == SyncState.PENDING) {
                        MangaActionButton(
                            text = "Sync now",
                            onClick = onRetrySync,
                            enabled = !isBusy,
                            containerColor = colors.background,
                            contentColor = colors.text,
                            hasShadow = false,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("profile_retry_sync_button")
                        )
                    }
                    MangaActionButton(
                        text = if (isBusy) "Working\u2026" else stringResource(R.string.sign_out),
                        onClick = onSignOutClick,
                        enabled = !isBusy,
                        containerColor = colors.surface,
                        contentColor = colors.text,
                        hasShadow = false,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("profile_sign_out_button"),
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Logout,
                                contentDescription = null,
                                tint = colors.text,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun StatTile(
    value: String,
    label: String,
    inverted: Boolean,
    modifier: Modifier = Modifier
) {
    val colors = CanonlyTheme.colors
    Surface(
        modifier = modifier
            .padding(end = 4.dp, bottom = 4.dp)
            .mangaHardShadow(
                shadowColor = colors.shadow,
                cornerRadius = 16.dp,
                offsetX = 4.dp,
                offsetY = 4.dp
            ),
        shape = RoundedCornerShape(16.dp),
        color = if (inverted) colors.invertedSurface else colors.surface,
        border = BorderStroke(2.dp, colors.border)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = value,
                fontFamily = SpaceGroteskFontFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 22.sp,
                color = if (inverted) colors.onInvertedSurface else colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = if (inverted) colors.onInvertedSurface.copy(alpha = 0.82f) else colors.mutedText,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onToggle: () -> Unit,
    testTag: String
) {
    val colors = CanonlyTheme.colors
    Surface(
        onClick = onToggle,
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp),
        color = Color.Transparent
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.text
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.mutedText
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Switch(
                checked = checked,
                onCheckedChange = { onToggle() },
                modifier = Modifier.testTag(testTag),
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = colors.red,
                    checkedBorderColor = colors.border,
                    uncheckedThumbColor = colors.text,
                    uncheckedTrackColor = colors.surfaceMuted,
                    uncheckedBorderColor = colors.border
                )
            )
        }
    }
}

@Composable
private fun WatchlistRowCard(
    anime: Anime,
    onClick: () -> Unit
) {
    val colors = CanonlyTheme.colors
    val progress = if (anime.totalEpisodes > 0) {
        anime.watchedCount.toFloat() / anime.totalEpisodes.toFloat()
    } else {
        0f
    }

    MangaPanelCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("profile_watchlist_${anime.id}"),
        hasShadow = true,
        shadowOffset = 4.dp,
        onClick = onClick,
        contentPadding = PaddingValues(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            MangaCoverArtwork(
                coverImageUrl = anime.coverImageUrl,
                monogram = anime.monogram,
                accentColor = anime.accentColor,
                contentDescription = "${anime.title} cover",
                monogramSize = 12.sp,
                modifier = Modifier.size(width = 54.dp, height = 74.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = anime.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.text,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    anime.userRating?.let { score ->
                        Spacer(modifier = Modifier.width(8.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Star,
                                contentDescription = "Rated $score out of 10",
                                tint = colors.red,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "$score/10",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = colors.text
                            )
                        }
                    }
                }
                Text(
                    text = if (anime.totalEpisodes > 0) {
                        "${anime.watchedCount} / ${anime.totalEpisodes} eps watched"
                    } else {
                        "${anime.watchedCount} eps watched · Ongoing"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.mutedText
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(colors.surfaceMuted)
                        .border(1.dp, colors.lines, RoundedCornerShape(999.dp))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress.coerceIn(0f, 1f))
                            .height(6.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(anime.accentColor)
                    )
                }
            }
        }
    }
}
