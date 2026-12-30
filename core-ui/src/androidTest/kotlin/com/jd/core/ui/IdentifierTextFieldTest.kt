package com.jd.core.ui

import android.text.InputType
import android.view.View
import android.view.inputmethod.EditorInfo
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The ID field asks the keyboard for an ID (ISSUE-DEC30.1-O375): no corrections, no capitals, one line, Latin letters
 * and Done. Typing is not simulated here: the phone's own keyboard is bound to the focused field as well and ends
 * a test connection's word in progress.
 */
@RunWith(AndroidJUnit4::class)
class IdentifierTextFieldTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun theKeyboardIsAskedForAnId() {
        lateinit var view: View
        composeRule.setContent {
            view = LocalView.current
            RevolutionTheme(appColor = SensorGreen) {
                IdentifierTextField(TextFieldState("T"), label = "ID", modifier = Modifier.testTag(TAG))
            }
        }
        composeRule.onNodeWithTag(TAG).performClick()
        val info = EditorInfo()
        composeRule.runOnIdle { assertNotNull("the focused field opens an input connection", view.onCreateInputConnection(info)) }

        assertEquals(InputType.TYPE_CLASS_TEXT, info.inputType and InputType.TYPE_MASK_CLASS)
        val unwanted = InputType.TYPE_TEXT_FLAG_AUTO_CORRECT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS or
            InputType.TYPE_TEXT_FLAG_CAP_WORDS or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        assertEquals("no corrections, capitals or second line", 0, info.inputType and unwanted)
        assertEquals(EditorInfo.IME_ACTION_DONE, info.imeOptions and EditorInfo.IME_MASK_ACTION)
        assertTrue("Latin letters", info.imeOptions and EditorInfo.IME_FLAG_FORCE_ASCII != 0)
    }

    private companion object {
        const val TAG = "identifier_field"
    }
}
