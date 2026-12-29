package com.canonly.app.ui.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import com.canonly.app.ui.theme.CanonlyTheme
import com.canonly.app.ui.theme.DisplayFontFamily

/**
 * The episode number in the list sheet. A tap selects the whole number, so typing 141 over 1 gives
 * 141 and not 1141.
 */
@Composable
internal fun EpisodeNumberField(text: String, onTextChange: (String) -> Unit, modifier: Modifier = Modifier) {
    val colors = CanonlyTheme.colors
    val interactions = remember { MutableInteractionSource() }
    val isFocused by interactions.collectIsFocusedAsState()
    var edited by remember { mutableStateOf(TextFieldValue(text)) }
    // The sheet can change the number, for example to the last episode
    val shown = if (edited.text == text) edited else TextFieldValue(text, TextRange(text.length))

    LaunchedEffect(isFocused) {
        if (isFocused) edited = TextFieldValue(text, TextRange(0, text.length))
    }
    BasicTextField(
        value = shown,
        onValueChange = { new ->
            edited = new
            if (new.text != text) onTextChange(new.text)
        },
        singleLine = true,
        interactionSource = interactions,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        textStyle = TextStyle(
            fontFamily = DisplayFontFamily,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 18.sp,
            color = colors.text,
            textAlign = TextAlign.Center
        ),
        cursorBrush = SolidColor(colors.primary),
        modifier = modifier
    )
}
