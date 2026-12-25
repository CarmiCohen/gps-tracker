package com.jd.core.ui

import android.os.Build
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.jd.core.shared.SettingsNames
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The Monitor's Phone Setup shows an item's button while the item is missing and hides it once done, the map's
 * button excepted (ISSUE-DEC7.5-O210). The status is fixed here, so the result does not depend on what the test
 * phone grants (ISSUE-DEC13.1-O234). The texts come from the resources, so the test holds in the phone's language
 * (ISSUE-DEC23.6-O275).
 */
@RunWith(AndroidJUnit4::class)
class PhoneSetupStatusButtonsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val texts = context.texts()

    private fun status(all: Boolean) = MonitorSetupStatus(
        location = all, batteryUnrestricted = all, keptWhenUnused = all, notifications = all,
        dndAccess = all, fullScreenIntent = all, overlay = all,
        xiaomiAutostart = all, xiaomiBackgroundPopup = all, xiaomiLockScreen = all
    )

    private fun show(all: Boolean, homePoints: Int) {
        composeRule.setContent {
            RevolutionTheme {
                PhoneSetupOverlay(
                    onOpenLocationSettings = {},
                    onOpenBatterySettings = {},
                    onOpenNotificationSettings = {},
                    onOpenDndSettings = {},
                    onOpenFullScreenIntentSettings = {},
                    onClose = {},
                    homePointsCount = homePoints,
                    onOpenMap = {},
                    onOpenAppInfo = {},
                    onOpenOverlaySettings = {},
                    readStatus = { status(all) }
                )
            }
        }
    }

    // Shown on every supported phone (the overlay item from Android 10); the full-screen item only from Android 14.
    private val itemButtons = listOf(
        R.string.setup_location_button, R.string.setup_battery_button, R.string.setup_notifications_button,
        R.string.setup_dnd_button, R.string.setup_overlay_button
    ).map { texts.get(it) }
    private val mapButton = texts.get(R.string.setup_home_points_button)
    private val missing = texts.get(R.string.setup_status_missing)

    @Test
    fun missingItemsShowTheirButtons() {
        show(all = false, homePoints = 0)
        itemButtons.forEach { composeRule.onNodeWithText(it).assertExists() }
        composeRule.onNodeWithText(mapButton).assertExists()
        composeRule.onNodeWithText(texts.get(R.string.setup_status_done)).assertDoesNotExist()
        assertTrue(composeRule.onAllNodesWithText(missing).fetchSemanticsNodes().size >= itemButtons.size + 1)
    }

    @Test
    fun doneItemsHideTheirButtonsButTheMapButtonStays() {
        show(all = true, homePoints = 1)
        itemButtons.forEach { composeRule.onNodeWithText(it).assertDoesNotExist() }
        composeRule.onNodeWithText(mapButton).assertExists()
        composeRule.onNodeWithText(missing).assertDoesNotExist()
        // The steps stay readable on a done item.
        val firstStep = notificationSteps(Build.MANUFACTURER, texts, SettingsNames(systemLanguage(context))).lines().first()
        composeRule.onNodeWithText(firstStep, substring = true).assertExists()
    }
}
