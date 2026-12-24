package com.jd.app.monitor

import android.os.Build
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jd.core.shared.AlertSettings
import com.jd.core.shared.EventEntry
import com.jd.core.shared.EventLevel
import com.jd.core.shared.EventSource
import com.jd.core.shared.SettingsName.*
import com.jd.core.shared.SettingsNames
import com.jd.core.ui.HudState
import com.jd.core.ui.RevolutionTheme
import com.jd.core.ui.batteryQuestionStep
import com.jd.core.ui.systemLanguage
import com.jd.core.ui.texts
import com.jd.core.ui.isXiaomi
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Chapter 178: Back on a Monitor setup screen returns to the map instead of closing the app (ISSUE-NOV10.8-O78), and
 * every overlay's shared header (SIMP-NOV10.8-S1) handles Back, on Alerts, Siren, Clean Setup and Events too
 * (ISSUE-NOV10.7-O74). Since ISSUE-NOV25.22-O151 Back is the only way: no overlay shows a close X or a Close button,
 * and Back in an event's details closes the details before the list.
 */
@RunWith(AndroidJUnit4::class)
class SetupNavigationTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val phoneSetupTitle = "Phone Setup"

    // The quoted page names in the phone's system language, the sentences in the app's (pinned English) (ISSUE-NOV25.22-O152).
    private val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
    private val n = SettingsNames(systemLanguage(context))

    private fun showMap(events: List<EventEntry> = emptyList()) {
        composeRule.setContent {
            RevolutionTheme {
                MonitorScreen(
                    localHudState = HudState(),
                    remoteHudState = HudState(),
                    localPosition = null,
                    trackerId = "T",
                    monitorId = "M",
                    relayUrl = "https://relay.example",
                    trail = emptyList(),
                    localTrail = emptyList(),
                    alertSettings = AlertSettings(),
                    isSirenPlaying = false,
                    onUpdateAlertSettings = {},
                    onUpdateAlarmVolume = {},
                    onTestSiren = {},
                    onReset = {},
                    onUpdateRelayUrl = {},
                    events = events
                )
            }
        }
    }

    /** Opens a setup screen with its button in the Setup dialog and checks its [title] is shown. */
    private fun openFromSetup(button: String, title: String) {
        showMap()
        composeRule.onNodeWithContentDescription("Setup").performClick()
        composeRule.onNodeWithText(button).performClick()
        composeRule.onNodeWithText(title).assertExists()
    }

    private fun openPhoneSetup() = openFromSetup("PHONE", phoneSetupTitle)

    /**
     * Each Phone Setup item lists the exact steps to take on the page its button opens (ISSUE-NOV25.25-O159), on a
     * Samsung its own lists, on MIUI its own pages (ISSUE-DEC13.5-O237 F6, ISSUE-DEC17.4-O250).
     */
    @Test
    fun phoneSetupItemsListTheStepsOnTheOpenedPage() {
        openPhoneSetup()
        val samsung = Build.MANUFACTURER.equals("samsung", ignoreCase = true)
        val xiaomi = isXiaomi(Build.MANUFACTURER)
        val common = listOf(
            "2. Choose '${n[ALLOW_ALL_THE_TIME]}'.",
            "3. Tap DONE when finished."
        )
        val byMaker = when {
            xiaomi -> listOf(
                "1. Tap the button; the '${n[LOCATION_PERMISSION_PAGE]}' page opens. If App info opens instead, tap '${n[MIUI_APP_PERMISSIONS]}', then '${n[LOCATION]}'.",
                "2. Tap '${n[MIUI_NO_RESTRICTIONS]}'.",
                "2. Turn off the switch '${n[MIUI_REMOVE_PERMISSIONS]}'.",
                "1. Turn on the top switch '${n[MIUI_SHOW_NOTIFICATIONS]}'.",
                "2. Turn on the switch '${n[ALLOW_DND]}', and tap '${n[ALLOW]}' in the question.",
                "2. Turn on the switch '${n[ALLOW_DISPLAY_OVER_OTHER_APPS]}'.",
                "1. Turn on the switch '${n[MIUI_AUTOSTART]}', and tap '${n[MIUI_OK]}' in the question",
                "2. Tap '${n[MIUI_POPUP_ROW]}', then '${n[MIUI_ALWAYS_ALLOW]}' in the question.",
                "2. Tap '${n[MIUI_LOCK_SCREEN_ROW]}', then '${n[MIUI_ALWAYS_ALLOW]}' in the question."
            )
            else -> listOf(
                "1. Tap the button; the '${n[LOCATION_PERMISSION_PAGE]}' page opens. If App info opens instead, tap '${n[PERMISSIONS]}', then '${n[LOCATION]}'.",
                batteryQuestionStep(Build.VERSION.SDK_INT, context.texts(), n).trimEnd(),
                "1. Turn on the top switch '${n[ALLOW_NOTIFICATIONS]}'.",
                "2. Scroll to the bottom and tap '${n[NOTIFICATION_CATEGORIES]}'; turn on every switch listed."
            )
        }
        // ISSUE-NOV29.36-O177: Samsung's lists have a switch on each row, and its sleeping-apps item is shown.
        val samsungOnly = if (!samsung) emptyList() else listOf(
            "1. Scroll to 'GPS Monitor'.\n2. Turn on the switch at the end of its row.",
            "2. Turn on the switch at the end of its row, and tap '${n[ALLOW]}' if a question appears.",
            "1. Find the row '${n[PAUSE_APP_ACTIVITY_IF_UNUSED]}' (on Samsung '${n[SAMSUNG_MANAGE_APP_IF_UNUSED]}', in the first group of rows).",
            "2. Tap '${n[SAMSUNG_NEVER_SLEEPING_APPS]}', then the '+' at the top of the screen.",
            "3. Tick 'GPS Monitor' in the list and tap '${n[SAMSUNG_ADD]}'. If it is not listed, it is already Unrestricted (the battery item)"
        )
        (common + byMaker + samsungOnly).forEach { step ->
            composeRule.onNodeWithText(step, substring = true).assertExists()
        }
    }

    private fun assertBackOnMap(title: String = phoneSetupTitle) {
        composeRule.onNodeWithText(title).assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Setup").assertExists()
        assertFalse(composeRule.activity.isFinishing)
    }

    /** Back from a Setup sub-page returns one level up, to the Setup dialog; the next Back to the map (O271). */
    private fun assertBackOnSetupThenMap(title: String = phoneSetupTitle) {
        composeRule.onNodeWithText(title).assertDoesNotExist()
        composeRule.onNodeWithText("UNPAIR").assertExists()
        Espresso.pressBack()
        composeRule.onNodeWithText("UNPAIR").assertDoesNotExist()
        assertBackOnMap(title)
    }

    /** The header shows no close X (ISSUE-NOV25.22-O151) and Back closes; a second open closes by Back again. */
    private fun assertNoXAndBackCloses(button: String, title: String) {
        openFromSetup(button, title)
        composeRule.onNodeWithContentDescription("Close").assertDoesNotExist()
        Espresso.pressBack()
        composeRule.onNodeWithText(title).assertDoesNotExist()
        composeRule.onNodeWithText(button).performClick()
        composeRule.onNodeWithText(title).assertExists()
        Espresso.pressBack()
        assertBackOnSetupThenMap(title)
    }

    @Test
    fun backFromPhoneSetupReturnsToSetupThenTheMap() {
        openPhoneSetup()
        Espresso.pressBack()
        assertBackOnSetupThenMap()
    }

    @Test
    fun phoneSetupHeaderShowsNoCloseX() {
        openPhoneSetup()
        composeRule.onNodeWithContentDescription("Close").assertDoesNotExist()
        Espresso.pressBack()
        assertBackOnSetupThenMap()
    }

    @Test
    fun phoneSetupHasNoBottomCloseButton() {
        openPhoneSetup()
        composeRule.onNodeWithText("Close").assertDoesNotExist()
        Espresso.pressBack()
        assertBackOnSetupThenMap()
    }

    /**
     * ISSUE-NOV25.25-O159: each item names its exact steps; the siren test is only on the SIREN screen. The items are
     * checked by their titles, always shown: a done item hides its button (ISSUE-DEC7.5-O210), so the buttons are
     * checked with a fixed status in core-ui's `PhoneSetupStatusButtonsTest` (ISSUE-DEC13.1-O234).
     */
    @Test
    fun phoneSetupNamesStepsAndHasNoSirenTest() {
        openPhoneSetup()
        composeRule.onNodeWithText("Phone Setup & Capabilities").assertDoesNotExist()
        composeRule.onNodeWithText("Test Remote Alarm Overlay").assertDoesNotExist()
        // ISSUE-NOV29.36-O176: location all the time, for the own trail after a reboot.
        composeRule.onNodeWithText("2. Choose '${n[ALLOW_ALL_THE_TIME]}'.", substring = true).assertExists()
        composeRule.onNodeWithText(n[ALLOW_ONLY_WHILE_USING], substring = true).assertDoesNotExist()
        composeRule.onNodeWithText(". Location", substring = true).assertExists()
        // ISSUE-DEC2.3-O191: the overlay access, so an alarm opens its screen on a phone in use.
        composeRule.onNodeWithText(". Appear on Top", substring = true).assertExists()
        composeRule.onNodeWithText(". Battery Unrestricted", substring = true).assertExists()
        composeRule.onNodeWithText(". Notifications", substring = true).assertExists()
        Espresso.pressBack()
        assertBackOnSetupThenMap()
    }

    @Test
    fun alertsHeaderAndBackClose() = assertNoXAndBackCloses("ALERTS", "ALERTS & SENSORS SETUP")

    @Test
    fun sirenHeaderAndBackClose() = assertNoXAndBackCloses("SIREN", "SIREN & AUDIO SETUP")

    @Test
    fun cleanSetupHeaderAndBackClose() = assertNoXAndBackCloses("MAINTENANCE", "MAINTENANCE & CLEAN SETUP")

    /** The four page buttons are at the Setup dialog's top, above the identities (ISSUE-DEC24.5-O295). */
    @Test
    fun pageButtonsAreAboveTheIdentities() {
        showMap()
        composeRule.onNodeWithContentDescription("Setup").performClick()
        val firstIdentityTop = composeRule.onNodeWithText("Monitor ID", substring = true).fetchSemanticsNode().boundsInRoot.top
        listOf("ALERTS", "SIREN", "PHONE", "MAINTENANCE").forEach { button ->
            val bottom = composeRule.onNodeWithText(button).fetchSemanticsNode().boundsInRoot.bottom
            assertTrue("$button below the identities", bottom <= firstIdentityTop)
        }
    }

    @Test
    fun backFromEventsReturnsToTheMap() {
        showMap()
        composeRule.onNodeWithContentDescription("Events").performClick()
        composeRule.onNodeWithText("EVENTS").assertExists()
        Espresso.pressBack()
        assertBackOnMap("EVENTS")
    }

    /** An event's details have no X (ISSUE-NOV25.22-O151): the first Back closes them, the second the list. */
    @Test
    fun backClosesEventDetailsBeforeTheList() {
        val event = EventEntry("e1", System.currentTimeMillis(), EventSource.MONITOR, EventLevel.INFO, "Test event")
        showMap(listOf(event))
        composeRule.onNodeWithContentDescription("Events").performClick()
        composeRule.onNodeWithText("Test event").performClick()
        composeRule.onNodeWithText("Graphs at this time").assertExists()
        composeRule.onNodeWithContentDescription("Close details").assertDoesNotExist()
        Espresso.pressBack()
        composeRule.onNodeWithText("Graphs at this time").assertDoesNotExist()
        composeRule.onNodeWithText("EVENTS").assertExists()
        Espresso.pressBack()
        assertBackOnMap("EVENTS")
    }
}
