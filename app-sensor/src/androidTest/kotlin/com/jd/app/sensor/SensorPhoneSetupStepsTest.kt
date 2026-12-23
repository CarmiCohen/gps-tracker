package com.jd.app.sensor

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jd.core.shared.SensorSetupItem
import com.jd.core.shared.SettingsName.*
import com.jd.core.shared.SettingsNames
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
        // The page names in the phone's system language (ISSUE-NOV25.22-O152).
        val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val n = SettingsNames(com.jd.core.ui.systemLanguage(context))
        val steps = mapOf(
            SensorSetupItem.PRECISE_LOCATION to "3. Turn on the switch '${n[USE_PRECISE_LOCATION]}'.",
            SensorSetupItem.BACKGROUND_LOCATION to "2. Choose '${n[ALLOW_ALL_THE_TIME]}'.",
            // Microphone and Camera share the step "2. Tap 'While using the app'": each by its own permission row.
            SensorSetupItem.MICROPHONE to "'${n[MICROPHONE]}', then '${n[ALLOW_ONLY_WHILE_USING]}'.",
            SensorSetupItem.CAMERA to "'${n[CAMERA]}', then '${n[ALLOW_ONLY_WHILE_USING]}'.",
            SensorSetupItem.NOTIFICATIONS to
                "1. Turn on the top switch '${n[if (xiaomi) MIUI_SHOW_NOTIFICATIONS else ALLOW_NOTIFICATIONS]}'.",
            SensorSetupItem.BATTERY_UNRESTRICTED to "2. Tap '${n[if (xiaomi) MIUI_NO_RESTRICTIONS else ALLOW]}'.",
            SensorSetupItem.KEEP_WHEN_UNUSED to
                if (xiaomi) "2. Turn off the switch '${n[MIUI_REMOVE_PERMISSIONS]}'." else "2. Turn its switch off.",
            SensorSetupItem.SAMSUNG_NEVER_SLEEPING to
                "3. Tick 'GPS Sensor' in the list and tap '${n[SAMSUNG_ADD]}'. If it is not listed, it is already Unrestricted (the battery item)",
            SensorSetupItem.XIAOMI_AUTOSTART to "1. Turn on the switch '${n[MIUI_AUTOSTART]}', and tap '${n[MIUI_OK]}' in the question",
            SensorSetupItem.NOTIFICATION_ACCESS to
                if (xiaomi) "2. Under '${n[MIUI_NOT_ALLOWED]}', tap 'GPS Sensor'." else "1. Tap the button; the '${n[NOTIFICATION_ACCESS]}' list opens."
        )
        sensorSetupItems(usesCameraCheck = phoneUsesCameraLightCheck(context)).forEach { item ->
            composeRule.onNodeWithText(steps.getValue(item), substring = true).assertExists()
        }
    }
}
