package com.canonly.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.canonly.app.ai.configureAppCheck
import com.canonly.app.data.CanonlyContainer
import com.canonly.app.notifications.CanonlyNotifier
import com.canonly.app.ui.components.CanonlyImageLoader
import com.canonly.app.ui.navigation.CanonlyApp
import com.canonly.app.ui.theme.CanonlyTheme

class MainActivity : ComponentActivity() {
    private val pendingDetailAnimeId = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        // Keep the splash until the saved theme is known, so a night user never sees a white flash.
        installSplashScreen().setKeepOnScreenCondition { !CanonlyContainer.arePreferencesLoaded }
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        CanonlyContainer.init(applicationContext)
        CanonlyContainer.onAppOpened()
        CanonlyImageLoader.install(applicationContext)
        extractNotificationTarget(intent)
        setContent {
            val preferences by CanonlyContainer.repository.preferences.collectAsStateWithLifecycle()
            CanonlyTheme(isNightMode = preferences.isNightMode) {
                CanonlyApp(
                    deepLinkAnimeId = pendingDetailAnimeId.value,
                    onDeepLinkConsumed = { pendingDetailAnimeId.value = null }
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        CanonlyContainer.syncCoordinator.onAppVisibilityChanged(isOnScreen = true)
    }

    override fun onStop() {
        CanonlyContainer.syncCoordinator.onAppVisibilityChanged(isOnScreen = false)
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractNotificationTarget(intent)
    }

    private fun extractNotificationTarget(intent: Intent?) {
        val targetAnimeId = intent?.getStringExtra(CanonlyNotifier.EXTRA_ANIME_ID)
        if (!targetAnimeId.isNullOrBlank()) {
            pendingDetailAnimeId.value = targetAnimeId
        }
    }
}
