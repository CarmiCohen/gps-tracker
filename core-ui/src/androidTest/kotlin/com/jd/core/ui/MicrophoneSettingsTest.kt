package com.jd.core.ui

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jd.core.shared.AlertSettings
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** ISSUE-DEC23.6-O273: the noise alert is greyed while the microphone is off and keeps its value. */
@RunWith(AndroidJUnit4::class)
class MicrophoneSettingsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private var settings by mutableStateOf(AlertSettings(useMicrophone = true, acousticAlert = true))

    // The rows' texts and switches are siblings, so the switches go by screen position: the microphone on top.
    private fun switchAt(row: Int): SemanticsNodeInteraction {
        val ids = composeRule.onAllNodes(isToggleable()).fetchSemanticsNodes().sortedBy { it.boundsInRoot.top }.map { it.id }
        return composeRule.onNode(SemanticsMatcher("switch $row") { it.id == ids[row] })
    }
    private fun microphoneSwitch() = switchAt(0)
    private fun noiseAlertSwitch() = switchAt(1)

    private fun show() {
        composeRule.setContent {
            RevolutionTheme { Column { MicrophoneSettings(settings) { settings = it } } }
        }
        // Labels from resources, so the test holds in the phone's language.
        val context = ApplicationProvider.getApplicationContext<Context>()
        composeRule.onNodeWithText(context.getString(R.string.alerts_use_microphone)).assertExists()
        composeRule.onNodeWithText(context.getString(R.string.alerts_noise)).assertExists()
    }

    @Test
    fun microphoneOffGreysTheNoiseAlertAndKeepsItsValue() {
        show()
        noiseAlertSwitch().assertIsEnabled().assertIsOn()

        microphoneSwitch().performClick()
        noiseAlertSwitch().assertIsNotEnabled().assertIsOn()
        assertTrue(!settings.useMicrophone && settings.acousticAlert)

        microphoneSwitch().performClick()
        noiseAlertSwitch().assertIsEnabled().assertIsOn()
    }

    @Test
    fun noiseAlertStillSwitchesWhileTheMicrophoneIsOn() {
        show()
        noiseAlertSwitch().performClick().assertIsOff()
        assertTrue(!settings.acousticAlert && settings.useMicrophone)
    }
}
