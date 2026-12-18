package dev.spectrathefox.romify.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.VisualTransformation

/**
 * A text field that can only take focus once it is "armed" by a tap or a controller confirm.
 * With a controller, Android hands focus to the first focusable view in a window, which would
 * otherwise pop the keyboard up on its own (e.g. right after swapping screens).
 */
@Composable
fun ArmedTextField(
    value: String,
    onValueChange: (String) -> Unit,
    armed: Boolean,
    /** Called when the field is tapped while unarmed; the caller should arm it. */
    onArm: () -> Unit,
    onDisarm: () -> Unit,
    modifier: Modifier = Modifier,
    textStyle: TextStyle,
    cursorBrush: Brush,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    onFocus: (Boolean) -> Unit = {},
) {
    val requester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    var hadFocus by remember { mutableStateOf(false) }
    LaunchedEffect(armed) {
        if (armed) {
            requester.requestFocus()
            keyboard?.show()
        }
    }
    Box(modifier) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = textStyle,
        cursorBrush = cursorBrush,
        visualTransformation = visualTransformation,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        modifier = Modifier
            .fillMaxWidth()
            .focusRequester(requester)
            .focusProperties { canFocus = armed }
            .onFocusChanged {
                onFocus(it.isFocused)
                if (it.isFocused) hadFocus = true
                else if (hadFocus) {
                    hadFocus = false
                    onDisarm()
                }
            },
    )
    // While unarmed the field can't take focus, so it would swallow a tap without doing anything.
    // This layer catches the tap instead and arms the field, which then focuses and opens the keyboard.
    if (!armed) {
        Box(
            Modifier
                .matchParentSize()
                .clickable(interactionSource = null, indication = null, onClick = onArm),
        )
    }
    }
}
