package com.jd.app.monitor

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.jd.core.shared.AlertSettings
import com.jd.core.ui.HudState
import com.jd.core.ui.RevolutionTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Verifies Chapter 134: screen state, overlays, dialogs, and follow mode persist across configuration changes (ISSUE-NOV6.0-O22). */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class RotationStateRestorationTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun setupDialogPersistsAcrossRotation() {
        val restorationTester = StateRestorationTester(composeRule)

        restorationTester.setContent {
            RevolutionTheme {
                MonitorScreen(
                    localHudState = HudState(),
                    remoteHudState = HudState(),
                    localPosition = null,
                    trackerId = "T123",
                    monitorId = "M456",
                    relayUrl = "https://relay.example",
                    trail = emptyList(),
                    localTrail = emptyList(),
                    alertSettings = AlertSettings(),
                    isSirenPlaying = false,
                    onUpdateAlertSettings = {},
                    onUpdateAlarmVolume = {},
                    onTestSiren = {},
                    onReset = {},
                    onUpdateRelayUrl = {}
                )
            }
        }

        // Open Setup dialog
        composeRule.onNodeWithContentDescription("Setup").performClick()
        composeRule.onNodeWithText("Monitor Setup").assertExists()

        // Emulate configuration change / rotation save & restore state
        restorationTester.emulateSavedInstanceStateRestore()

        // Verify Setup dialog remains open after rotation
        composeRule.onNodeWithText("Monitor Setup").assertExists()
    }

    @Test
    fun followModePersistsAcrossRotation() {
        val restorationTester = StateRestorationTester(composeRule)

        restorationTester.setContent {
            RevolutionTheme {
                MonitorScreen(
                    localHudState = HudState(),
                    remoteHudState = HudState(),
                    localPosition = null,
                    trackerId = "T123",
                    monitorId = "M456",
                    relayUrl = "https://relay.example",
                    trail = emptyList(),
                    localTrail = emptyList(),
                    alertSettings = AlertSettings(),
                    isSirenPlaying = false,
                    onUpdateAlertSettings = {},
                    onUpdateAlarmVolume = {},
                    onTestSiren = {},
                    onReset = {},
                    onUpdateRelayUrl = {}
                )
            }
        }

        // The map buttons sit behind the settings wheel, as a user finds them; SENSOR picks the follow mode.
        val toggle = InstrumentationRegistry.getInstrumentation().targetContext.getString(R.string.map_toggle_controls)
        composeRule.onNodeWithContentDescription(toggle).performClick()
        composeRule.onNodeWithText("SENSOR").performClick()
        composeRule.onNodeWithText("SENSOR").assertIsSelected()

        // Emulate configuration change / rotation save & restore state
        restorationTester.emulateSavedInstanceStateRestore()

        // The buttons stay open and the follow mode stays SENSOR after restoration.
        composeRule.onNodeWithText("SENSOR").assertIsSelected()
    }
}
