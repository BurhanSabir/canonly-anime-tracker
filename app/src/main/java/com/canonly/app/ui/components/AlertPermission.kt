package com.canonly.app.ui.components

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.canonly.app.R
import com.canonly.app.data.CanonlyContainer
import com.canonly.app.model.WatchStatus
import com.canonly.app.notifications.CanonlyNotifier
import com.canonly.app.notifications.NotificationScheduler
import com.canonly.app.ui.theme.CanonlyTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * What the phone says about alerts. Every bell and switch must look at [isAllowed] too: the app's own setting
 * is on from the start, but Android 13 and newer show nothing until the user has agreed.
 */
class AlertPermission internal constructor(
    val isAllowed: Boolean,
    private val ask: (onAllowed: () -> Unit) -> Unit
) {
    /** Runs [ifAllowed] at once when alerts may show, or asks and then runs [onAllowed]. */
    fun use(onAllowed: () -> Unit, ifAllowed: () -> Unit = onAllowed) = if (isAllowed) ifAllowed() else ask(onAllowed)
}

@Composable
fun rememberAlertPermission(onDenied: () -> Unit): AlertPermission {
    val context = LocalContext.current
    var isAllowed by remember { mutableStateOf(CanonlyNotifier.canShowAlerts(context)) }
    var afterAnswer by remember { mutableStateOf<(() -> Unit)?>(null) }

    // The user can change it in the phone's settings and come back
    LifecycleResumeEffect(Unit) {
        isAllowed = CanonlyNotifier.canShowAlerts(context)
        onPauseOrDispose { }
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        val onAllowed = afterAnswer
        afterAnswer = null
        isAllowed = CanonlyNotifier.canShowAlerts(context)
        if (isAllowed) onAllowed?.invoke() else onDenied()
    }

    return AlertPermission(isAllowed) { onAllowed ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !CanonlyNotifier.hasNotificationPermission(context)) {
            afterAnswer = onAllowed
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            onDenied() // Switched off in the phone's settings: the app cannot ask again
        }
    }
}

/**
 * Offers alerts once, soon after the user starts to watch a first show. Before this, a user who never touched
 * a bell got no alerts and could not know why.
 */
@Composable
fun AlertOffer() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = CanonlyContainer.notificationPreferencesStore
    var isShown by remember { mutableStateOf(false) }
    val permission = rememberAlertPermission(onDenied = {})

    LaunchedEffect(permission.isAllowed) {
        if (permission.isAllowed) return@LaunchedEffect
        combine(
            CanonlyContainer.watchlistRepository.entries.map { list -> list.any { it.watchStatus == WatchStatus.WATCHING } },
            store.preferencesFlow
        ) { isWatching, prefs -> isWatching && prefs.notificationsEnabled && !prefs.hasOfferedAlerts }
            .distinctUntilChanged()
            .collect { shouldOffer ->
                if (shouldOffer) delay(OFFER_DELAY_MS) // Let the list sheet close first
                isShown = shouldOffer
            }
    }

    if (!isShown) return
    val close = {
        isShown = false
        scope.launch { store.markAlertsOffered() }
    }
    AlertOfferDialog(
        onAccept = {
            permission.use(onAllowed = { NotificationScheduler.syncMasterSchedule(context, true) })
            close()
        },
        onDecline = { close() }
    )
}

@Composable
internal fun AlertOfferDialog(onAccept: () -> Unit, onDecline: () -> Unit) {
    val colors = CanonlyTheme.colors
    AlertDialog(
        onDismissRequest = onDecline,
        containerColor = colors.surface,
        titleContentColor = colors.text,
        textContentColor = colors.text,
        title = { Text(stringResource(R.string.alert_offer_title), style = MaterialTheme.typography.headlineMedium) },
        text = {
            Text(
                text = stringResource(R.string.alert_offer_body),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.mutedText
            )
        },
        dismissButton = {
            MangaActionButton(
                text = stringResource(R.string.alert_offer_decline),
                onClick = onDecline,
                containerColor = colors.background,
                contentColor = colors.text
            )
        },
        confirmButton = {
            MangaActionButton(
                text = stringResource(R.string.alert_offer_accept),
                onClick = onAccept,
                modifier = Modifier.testTag("alert_offer_accept")
            )
        }
    )
}

private const val OFFER_DELAY_MS = 1_200L
