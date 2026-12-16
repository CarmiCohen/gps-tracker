package com.jd.app.sensor

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jd.core.shared.SensorSetupItem
import com.jd.core.ui.RevolutionTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Each Sensor Phone Setup item lists the exact steps on the page its button opens (ISSUE-NOV25.25-O159). */
@RunWith(AndroidJUnit4::class)
class SensorPhoneSetupStepsTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun everyShownItemNamesItsSteps() {
        composeRule.setContent { RevolutionTheme { SensorPhoneSetupOverlay(isServiceRunning = false, onClose = {}) } }
        // MIUI's own pages on a Xiaomi phone (ISSUE-DEC13.5-O237 F5).
        val xiaomi = com.jd.core.ui.isXiaomi(android.os.Build.MANUFACTURER)
        val steps = mapOf(
            SensorSetupItem.PRECISE_LOCATION to "3. Turn on the switch 'Use precise location'.",
            SensorSetupItem.BACKGROUND_LOCATION to "2. Choose 'Allow all the time'.",
            SensorSetupItem.MICROPHONE to "2. Tap 'While using the app'.",
            SensorSetupItem.NOTIFICATIONS to if (xiaomi) "1. Turn on the top switch 'Show notifications'." else "1. Turn on the top switch 'Allow notifications'.",
            SensorSetupItem.BATTERY_UNRESTRICTED to if (xiaomi) "2. Tap 'No restrictions'." else "2. Tap 'Allow'.",
            SensorSetupItem.KEEP_WHEN_UNUSED to
                if (xiaomi) "2. Turn off the switch 'Remove permissions and free up space'." else "2. Turn its switch off.",
            SensorSetupItem.SAMSUNG_NEVER_SLEEPING to "3. Tick 'GPS Sensor' in the list and tap 'Add'. If it is not listed, it is already Unrestricted (the battery item)",
            SensorSetupItem.XIAOMI_AUTOSTART to "1. Turn on the switch 'Autostart', and tap 'OK' in the question",
            SensorSetupItem.NOTIFICATION_ACCESS to
                if (xiaomi) "2. Under 'Not allowed', tap 'GPS Sensor'." else "1. Tap the button; the 'Notification access' list opens."
        )
        sensorSetupItems().forEach { item ->
            composeRule.onNodeWithText(steps.getValue(item), substring = true).assertExists()
        }
    }
}
