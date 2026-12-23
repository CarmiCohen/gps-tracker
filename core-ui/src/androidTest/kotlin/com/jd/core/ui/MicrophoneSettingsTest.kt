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
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jd.core.shared.AlarmStyle
import com.jd.core.shared.AlertKind
import com.jd.core.shared.AlertSettings
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * ISSUE-DEC23.6-O273: the noise alert is greyed while the microphone is off and keeps its value. ISSUE-DEC23.9-O278:
 * each row a checkbox; the noise alarm's own Siren and Vibrate boxes.
 */
@RunWith(AndroidJUnit4::class)
class MicrophoneSettingsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private var settings by mutableStateOf(AlertSettings(useMicrophone = true, acousticAlert = true))

    // Labels from resources, so the test holds in the phone's language; a row's label and checkbox are one toggle.
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private fun microphoneSwitch() = composeRule.onNodeWithText(context.getString(R.string.alerts_use_microphone))
    private fun noiseAlertSwitch() = composeRule.onNodeWithText(context.getString(R.string.alerts_noise))
    private fun noiseSiren() = composeRule.onNodeWithTag("alarm_siren_NOISE")
    private fun noiseVibrate() = composeRule.onNodeWithTag("alarm_vibrate_NOISE")

    private fun show() {
        composeRule.setContent {
            RevolutionTheme { Column { MicrophoneSettings(settings) { settings = it } } }
        }
        microphoneSwitch().assertIsOn()
    }

    @Test
    fun microphoneOffGreysTheNoiseAlertAndKeepsItsValue() {
        show()
        noiseAlertSwitch().assertIsEnabled().assertIsOn()

        microphoneSwitch().performClick()
        noiseAlertSwitch().assertIsNotEnabled().assertIsOn()
        noiseSiren().assertIsNotEnabled()
        noiseVibrate().assertIsNotEnabled()
        assertTrue(!settings.useMicrophone && settings.acousticAlert)

        microphoneSwitch().performClick()
        noiseAlertSwitch().assertIsEnabled().assertIsOn()
    }

    @Test
    fun noiseAlertStillSwitchesWhileTheMicrophoneIsOn() {
        show()
        noiseAlertSwitch().performClick().assertIsOff()
        assertTrue(!settings.acousticAlert && settings.useMicrophone)
        noiseSiren().assertIsNotEnabled()
    }

    @Test
    fun theNoiseAlarmsOwnSirenAndVibrateBoxes() {
        show()
        noiseSiren().assertIsEnabled().assertIsOn().performClick().assertIsOff()
        assertTrue(settings.styleOf(AlertKind.NOISE) == AlarmStyle(sound = false, vibrate = true))
        noiseVibrate().performClick().assertIsOff()
        assertTrue("both off: a silent alarm, still on", settings.styleOf(AlertKind.NOISE) == AlarmStyle(false, false) && settings.acousticAlert)
        assertTrue("other alarms keep theirs", settings.styleOf(AlertKind.TILT) == AlarmStyle())

        settings = settings.copy(vibrationEnabled = false)
        composeRule.waitForIdle()
        noiseVibrate().assertIsNotEnabled()
        settings = settings.copy(globalMute = true)
        composeRule.waitForIdle()
        noiseSiren().assertIsNotEnabled()
    }
}
