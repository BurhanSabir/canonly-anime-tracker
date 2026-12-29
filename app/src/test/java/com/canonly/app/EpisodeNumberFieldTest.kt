package com.canonly.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.canonly.app.ui.components.EpisodeNumberField
import com.canonly.app.ui.theme.CanonlyTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class EpisodeNumberFieldTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun typingReplacesTheOldNumber() {
        var text by mutableStateOf("1")
        compose.setContent {
            CanonlyTheme(isNightMode = false) {
                EpisodeNumberField(text = text, onTextChange = { text = it }, modifier = Modifier.testTag("number"))
            }
        }
        compose.onNodeWithTag("number").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("number").performTextInput("141")
        compose.runOnIdle { assertEquals("141", text) }
        // The next digit is added as usual, it does not start again
        compose.onNodeWithTag("number").performTextInput("2")
        compose.runOnIdle { assertEquals("1412", text) }
    }
}
