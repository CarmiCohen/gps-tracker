package com.jd.core.ui

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType

/** The keyboard for an ID or a relay address: no corrections, no capitals, Latin letters, Done (ISSUE-DEC30.1-O375). */
val IdentifierKeyboard = KeyboardOptions(
    capitalization = KeyboardCapitalization.None,
    autoCorrectEnabled = false,
    keyboardType = KeyboardType.Ascii,
    imeAction = ImeAction.Done
)

/** The text of an [IdentifierTextField], kept across rotation; [key] starts it again from [initialText] when it changes. */
@Composable
fun rememberIdentifierState(initialText: String, key: Any? = null): TextFieldState =
    rememberSaveable(key, saver = TextFieldState.Saver) { TextFieldState(initialText) }

/**
 * A one-line field for an ID or a relay address (ISSUE-DEC30.1-O375). State-based: the field and the keyboard edit one
 * text, so a redraw of the screen cannot drop the keyboard's word in progress, which Gboard then wrote in a second time.
 */
@Composable
fun IdentifierTextField(
    state: TextFieldState,
    label: String,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    supportingText: String? = null
) {
    TextField(
        state = state,
        modifier = modifier,
        label = { Text(label) },
        isError = isError,
        supportingText = supportingText?.let { { Text(it) } },
        keyboardOptions = IdentifierKeyboard,
        lineLimits = TextFieldLineLimits.SingleLine
    )
}
