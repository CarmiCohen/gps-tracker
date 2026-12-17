package com.jd.core.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The Monitor's Phone Setup shows an item's button while the item is missing and hides it once done, the map's
 * button excepted (ISSUE-DEC7.5-O210). The status is fixed here, so the result does not depend on what the test
 * phone grants (ISSUE-DEC13.1-O234).
 */
@RunWith(AndroidJUnit4::class)
class PhoneSetupStatusButtonsTest {

    @get:Rule
    val composeRule = createComposeRule()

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
        "Allow All the Time", "Allow Unrestricted", "Open Notification Settings", "Open Do Not Disturb Access", "Open Appear on Top"
    )

    @Test
    fun missingItemsShowTheirButtons() {
        show(all = false, homePoints = 0)
        itemButtons.forEach { composeRule.onNodeWithText(it).assertExists() }
        composeRule.onNodeWithText("Open Map").assertExists()
        composeRule.onNodeWithText("Done").assertDoesNotExist()
        assertTrue(composeRule.onAllNodesWithText("Missing").fetchSemanticsNodes().size >= itemButtons.size + 1)
    }

    @Test
    fun doneItemsHideTheirButtonsButTheMapButtonStays() {
        show(all = true, homePoints = 1)
        itemButtons.forEach { composeRule.onNodeWithText(it).assertDoesNotExist() }
        composeRule.onNodeWithText("Open Map").assertExists()
        composeRule.onNodeWithText("Missing").assertDoesNotExist()
        // The steps stay readable on a done item.
        composeRule.onNodeWithText("1. Turn on the top switch 'Allow notifications'.", substring = true).assertExists()
    }
}
