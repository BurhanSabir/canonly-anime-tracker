package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.CanonlyContainer
import com.example.ui.navigation.CanonlyApp
import com.example.ui.theme.CanonlyTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CanonlyContainer.init(applicationContext)
        enableEdgeToEdge()
        setContent {
            val preferences by CanonlyContainer.repository.preferences.collectAsStateWithLifecycle()
            CanonlyTheme(isNightMode = preferences.isNightMode) {
                CanonlyApp()
            }
        }
    }
}
