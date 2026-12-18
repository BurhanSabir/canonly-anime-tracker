package com.canonly.app.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Policy
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.canonly.app.BuildConfig
import com.canonly.app.R
import com.canonly.app.ui.components.CanonlyLogoBadge
import com.canonly.app.ui.components.DayNightToggleButton
import com.canonly.app.ui.components.MangaPanelCard
import com.canonly.app.ui.theme.CanonlyTheme
import kotlinx.coroutines.launch

@Composable
fun AboutScreen(
    isNightMode: Boolean,
    onBack: () -> Unit,
    onOpenLicenses: () -> Unit,
    onToggleNightMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = CanonlyTheme.colors
    val spacing = CanonlyTheme.spacing
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val showMessage: (String) -> Unit = { msg ->
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .navigationBarsPadding()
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
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        MangaPanelCard(
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("about_back_button"),
                            hasShadow = false,
                            cornerRadius = 14.dp,
                            contentPadding = PaddingValues(0.dp),
                            onClick = onBack
                        ) {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = stringResource(R.string.action_back),
                                    tint = colors.text,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Text(
                            text = stringResource(R.string.about_title),
                            style = MaterialTheme.typography.headlineLarge,
                            color = colors.text
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    DayNightToggleButton(
                        isNightMode = isNightMode,
                        onToggle = onToggleNightMode
                    )
                }
            }

            item {
                MangaPanelCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("about_version_card"),
                    hasShadow = true,
                    shadowOffset = 4.dp,
                    contentPadding = PaddingValues(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CanonlyLogoBadge()
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.titleLarge,
                                color = colors.text
                            )
                            Text(
                                text = "Version ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.mutedText,
                                modifier = Modifier.testTag("about_version_text")
                            )
                        }
                    }
                }
            }

            item {
                MangaPanelCard(
                    modifier = Modifier.fillMaxWidth(),
                    hasShadow = true,
                    shadowOffset = 4.dp,
                    contentPadding = PaddingValues(0.dp)
                ) {
                    Column {
                        AboutActionRow(
                            icon = Icons.Rounded.Policy,
                            title = stringResource(R.string.about_privacy_policy),
                            subtitle = AboutConstants.PRIVACY_POLICY_URL,
                            trailingIcon = Icons.AutoMirrored.Rounded.OpenInNew,
                            testTag = "about_privacy_row",
                            onClick = {
                                if (!AboutSupportHelpers.openExternalUrl(context, AboutConstants.PRIVACY_POLICY_URL)) {
                                    clipboardManager.setText(AnnotatedString(AboutConstants.PRIVACY_POLICY_URL))
                                    showMessage("No browser found. Privacy URL copied.")
                                }
                            }
                        )
                        HorizontalDivider(color = colors.lines, thickness = 1.dp)
                        AboutActionRow(
                            icon = Icons.Rounded.DeleteOutline,
                            title = stringResource(R.string.about_account_deletion),
                            subtitle = AboutConstants.ACCOUNT_DELETION_URL,
                            trailingIcon = Icons.AutoMirrored.Rounded.OpenInNew,
                            testTag = "about_account_deletion_row",
                            onClick = {
                                if (!AboutSupportHelpers.openExternalUrl(context, AboutConstants.ACCOUNT_DELETION_URL)) {
                                    clipboardManager.setText(AnnotatedString(AboutConstants.ACCOUNT_DELETION_URL))
                                    showMessage("No browser found. Deletion URL copied.")
                                }
                            }
                        )
                        HorizontalDivider(color = colors.lines, thickness = 1.dp)
                        AboutActionRow(
                            icon = Icons.Rounded.Email,
                            title = stringResource(R.string.about_contact_email),
                            subtitle = AboutConstants.SUPPORT_EMAIL,
                            trailingIcon = Icons.AutoMirrored.Rounded.OpenInNew,
                            testTag = "about_contact_email_row",
                            onClick = {
                                val mailto = AboutSupportHelpers.buildDirectEmailMailtoUri()
                                if (!AboutSupportHelpers.openEmailIntent(context, mailto)) {
                                    clipboardManager.setText(AnnotatedString(AboutConstants.SUPPORT_EMAIL))
                                    showMessage("No email app found. Copied ${AboutConstants.SUPPORT_EMAIL}")
                                }
                            }
                        )
                        HorizontalDivider(color = colors.lines, thickness = 1.dp)
                        AboutActionRow(
                            icon = Icons.Rounded.BugReport,
                            title = stringResource(R.string.about_report_problem),
                            subtitle = stringResource(R.string.about_report_problem_subtitle),
                            trailingIcon = Icons.AutoMirrored.Rounded.OpenInNew,
                            testTag = "about_report_problem_row",
                            onClick = {
                                val mailto = AboutSupportHelpers.buildProblemReportMailtoUri(
                                    versionName = BuildConfig.VERSION_NAME,
                                    versionCode = BuildConfig.VERSION_CODE
                                )
                                if (!AboutSupportHelpers.openEmailIntent(context, mailto)) {
                                    clipboardManager.setText(AnnotatedString(AboutConstants.SUPPORT_EMAIL))
                                    showMessage("No email app found. Send details to ${AboutConstants.SUPPORT_EMAIL}")
                                }
                            }
                        )
                        HorizontalDivider(color = colors.lines, thickness = 1.dp)
                        AboutActionRow(
                            icon = Icons.Rounded.Description,
                            title = stringResource(R.string.about_open_source_licenses),
                            subtitle = stringResource(R.string.about_open_source_licenses_subtitle),
                            trailingIcon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            testTag = "about_licenses_row",
                            onClick = onOpenLicenses
                        )
                    }
                }
            }

            item {
                MangaPanelCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("about_attribution_card"),
                    hasShadow = true,
                    shadowOffset = 4.dp,
                    contentPadding = PaddingValues(16.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = stringResource(R.string.about_attribution_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.text
                        )
                        Text(
                            text = stringResource(R.string.about_attribution_body),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.mutedText
                        )
                    }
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
}

@Composable
private fun AboutActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    trailingIcon: ImageVector,
    testTag: String,
    onClick: () -> Unit
) {
    val colors = CanonlyTheme.colors
    Surface(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .testTag(testTag),
        color = Color.Transparent
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.red,
                modifier = Modifier.size(20.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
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
            Icon(
                imageVector = trailingIcon,
                contentDescription = null,
                tint = colors.mutedText,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
