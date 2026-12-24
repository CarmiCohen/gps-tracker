package com.jd.app.monitor

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jd.core.shared.AlertSettings
import com.jd.core.ui.HudState
import com.jd.core.ui.RevolutionTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Verifies Chapter 127: no control on the real Monitor screen unpairs without confirmation (ISSUE-NOV5.2-O15),
 * and chapter 183: the Tools and Disconnect buttons are gone (ISSUE-NOV10.8-O76); since ISSUE-NOV25.22-O151 the menu has no
 * red X either (Back on the map sends the app away). Events (chapter 190) and Graphs (chapter 192) came back with
 * ISSUE-NOV10.8-O84 and close by Back.
 */
@RunWith(AndroidJUnit4::class)
class UnpairConfirmationTest {

    @get:Rule
    val composeRule = createComposeRule()

    private var resetCount = 0
    private var fullInitCount = 0
    private val maintenanceCalls = mutableListOf<String>()
    private val savedRelayUrls = mutableListOf<String>()

    private fun showMonitorScreen() {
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
                    onReset = { resetCount++ },
                    onUpdateRelayUrl = { savedRelayUrls += it },
                    onClearHomePoints = { maintenanceCalls += "clear" },
                    onResetStats = { maintenanceCalls += "stats" },
                    onFullInit = { fullInitCount++ },
                    graphsOverlay = { onClose, pageLinks ->
                        com.jd.core.ui.GraphsOverlay(
                            title = "GRAPHS",
                            state = com.jd.core.shared.monitorGraphScreen(emptyList(), emptyList(), com.jd.core.shared.ViewPeriod.DAY, System.currentTimeMillis()),
                            onPeriod = {},
                            onClose = onClose,
                            pageLinks = pageLinks
                        )
                    }
                )
            }
        }
    }

    private fun assertConfirmationShownWithoutUnpairing() {
        composeRule.onNodeWithText("Unpair from Sensor T?").assertExists()
        assertEquals(0, resetCount)
        assertEquals(0, fullInitCount)
    }

    private fun tapCleanAction(label: String) {
        composeRule.onNodeWithContentDescription("Setup").performClick()
        composeRule.onNodeWithText("MAINTENANCE").performClick()
        composeRule.onNodeWithText(label).performScrollTo().performClick()
    }

    /** One setup icon (ISSUE-NOV17.7-O109): unpairing is the UNPAIR on the Setup dialog's Sensor line (ISSUE-NOV25.25-O157). */
    private fun tapUnpair() {
        composeRule.onNodeWithContentDescription("Setup").performClick()
        composeRule.onNodeWithText("UNPAIR").performClick()
    }

    @Test
    fun gearAsksBeforeUnpairing() {
        showMonitorScreen()
        composeRule.onNodeWithContentDescription("Settings / Re-pair").assertDoesNotExist()
        tapUnpair()
        assertConfirmationShownWithoutUnpairing()
    }

    @Test
    fun menuHasNoRedXAndNothingUnpairs() {
        showMonitorScreen()
        composeRule.onNodeWithContentDescription("Close").assertDoesNotExist()

        composeRule.onNodeWithText("Unpair from Sensor T?").assertDoesNotExist()
        assertEquals(0, resetCount)
    }

    @Test
    fun deadMenuButtonsAreGone() {
        showMonitorScreen()
        listOf("Tools", "Disconnect").forEach {
            composeRule.onNodeWithContentDescription(it).assertDoesNotExist()
        }
    }

    /** The menu's Events button opens the Events list, and Back returns to the map (ISSUE-NOV10.8-O84, ISSUE-NOV25.22-O151). */
    @Test
    fun eventsButtonOpensTheEventsList() {
        showMonitorScreen()
        composeRule.onNodeWithContentDescription("Events").performClick()
        composeRule.onNodeWithText("EVENTS").assertExists()
        composeRule.onNodeWithText("Main").assertExists()
        composeRule.onNodeWithText("24 h").assertDoesNotExist() // ISSUE-DEC24.4-O294: no period chips.
        Espresso.pressBack()
        composeRule.onNodeWithText("EVENTS").assertDoesNotExist()
    }

    /** The menu's Graphs button opens the Graphs, and Back returns to the map (ISSUE-NOV10.8-O84 part 3, ISSUE-NOV25.22-O151). */
    @Test
    fun graphsButtonOpensTheGraphs() {
        showMonitorScreen()
        composeRule.onNodeWithContentDescription("Graphs").performClick()
        composeRule.onNodeWithText("GRAPHS").assertExists()
        // The graphs are a lazy list: a heading below the first screen exists only once scrolled to (ISSUE-DEC13.1-O234).
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("SENSOR - MOTION"))
        composeRule.onNodeWithText("SENSOR - MOTION").assertExists()
        composeRule.onNodeWithText("7 d").assertExists()
        Espresso.pressBack()
        composeRule.onNodeWithText("GRAPHS").assertDoesNotExist()
    }

    /**
     * The pages' header icons (Dec23.2) go straight to another page, to the map, or to the map's Setup dialog; Back
     * returns to the page before (ISSUE-DEC23.16-O271).
     */
    @Test
    fun pageHeaderIconsSwitchPages() {
        showMonitorScreen()
        composeRule.onNodeWithContentDescription("Graphs").performClick()
        composeRule.onNodeWithTag(com.jd.core.ui.pageLinkTag(com.jd.core.ui.MenuPage.EVENTS)).performClick()
        composeRule.onNodeWithText("EVENTS").assertExists()
        composeRule.onNodeWithText("GRAPHS").assertDoesNotExist()
        // Back from a page reached by an icon returns to the page before, the last Back to the map.
        Espresso.pressBack()
        composeRule.onNodeWithText("GRAPHS").assertExists()
        composeRule.onNodeWithText("EVENTS").assertDoesNotExist()
        Espresso.pressBack()
        composeRule.onNodeWithText("GRAPHS").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Setup").assertExists()

        // Going back to an earlier page by its icon builds no loop: one Back to the map.
        composeRule.onNodeWithContentDescription("Graphs").performClick()
        composeRule.onNodeWithTag(com.jd.core.ui.pageLinkTag(com.jd.core.ui.MenuPage.EVENTS)).performClick()
        composeRule.onNodeWithTag(com.jd.core.ui.pageLinkTag(com.jd.core.ui.MenuPage.GRAPHS)).performClick()
        composeRule.onNodeWithText("GRAPHS").assertExists()
        Espresso.pressBack()
        composeRule.onNodeWithText("GRAPHS").assertDoesNotExist()
        composeRule.onNodeWithText("EVENTS").assertDoesNotExist()

        // Setup's dialog over a page: Back returns to that page.
        composeRule.onNodeWithContentDescription("Events").performClick()
        composeRule.onNodeWithTag(com.jd.core.ui.pageLinkTag(com.jd.core.ui.MenuPage.SETUP)).performClick()
        composeRule.onNodeWithText("UNPAIR").assertExists()
        Espresso.pressBack()
        composeRule.onNodeWithText("UNPAIR").assertDoesNotExist()
        composeRule.onNodeWithText("EVENTS").assertExists()
        Espresso.pressBack()

        composeRule.onNodeWithContentDescription("Graphs").performClick()
        composeRule.onNodeWithTag(com.jd.core.ui.pageLinkTag(com.jd.core.ui.MenuPage.MAIN)).performClick()
        composeRule.onNodeWithText("GRAPHS").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Setup").assertExists()

        composeRule.onNodeWithContentDescription("Graphs").performClick()
        composeRule.onNodeWithTag(com.jd.core.ui.pageLinkTag(com.jd.core.ui.MenuPage.SETUP)).performClick()
        composeRule.onNodeWithText("GRAPHS").assertDoesNotExist()
        composeRule.onNodeWithText("UNPAIR").assertExists()

        // The Setup dialog's title carries the icons too (ISSUE-DEC24.7-O297): the map icon closes it; from the map's
        // Setup, Graphs opens over the dialog and Back returns to it.
        composeRule.onNodeWithTag(com.jd.core.ui.SETUP_DIALOG_TITLE_TAG).assertTextEquals("Monitor Setup")
        composeRule.onNodeWithTag(com.jd.core.ui.pageLinkTag(com.jd.core.ui.MenuPage.SETUP)).assertDoesNotExist()
        composeRule.onNodeWithTag(com.jd.core.ui.pageLinkTag(com.jd.core.ui.MenuPage.MAIN)).performClick()
        composeRule.onNodeWithText("UNPAIR").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Setup").performClick()
        composeRule.onNodeWithTag(com.jd.core.ui.pageLinkTag(com.jd.core.ui.MenuPage.GRAPHS)).performClick()
        composeRule.onNodeWithText("GRAPHS").assertExists()
        composeRule.onNodeWithText("UNPAIR").assertDoesNotExist()
        Espresso.pressBack()
        composeRule.onNodeWithText("UNPAIR").assertExists()
    }

    /** Phone Setup's Home Points item opens the map's home point editor (ISSUE-NOV10.8-O76). */
    /**
     * Chapter 200 (ISSUE-NOV17.0-O101): the map shows the installed version at its bottom left;
     * chapter 222 (ISSUE-NOV18.6-O116): the name alone, without "Version:".
     */
    @Test
    fun theMapShowsTheVersion() {
        showMonitorScreen()
        val version = com.jd.core.ui.getAppVersionName(androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext)
        composeRule.onNodeWithText(version).assertExists()
        composeRule.onNodeWithText("Version: $version").assertDoesNotExist()
    }

    /**
     * ISSUE-NOV17.7-O108: the map has a FENCE button, and tapping it twice leaves the map usable. The map buttons are
     * hidden until the wheel shows them (ISSUE-DEC22.6-O262).
     */
    @Test
    fun theFenceButtonToggles() {
        showMonitorScreen()
        composeRule.onNodeWithText("FENCE").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Toggle Map Controls").performClick()
        composeRule.onNodeWithText("FENCE").performClick()
        composeRule.onNodeWithText("FENCE").performClick()
        composeRule.onNodeWithText("FENCE").assertExists()
    }

    @Test
    fun phoneSetupOpenMapStartsHomePointEditing() {
        showMonitorScreen()
        composeRule.onNodeWithContentDescription("Setup").performClick()
        composeRule.onNodeWithText("PHONE").performClick()
        listOf("Authorize Exact Alarms", "Refresh Status", "Diagnostics").forEach {
            composeRule.onNodeWithText(it).assertDoesNotExist()
        }
        composeRule.onNodeWithText("Open Map").performScrollTo().performClick()

        composeRule.onNodeWithText("Phone Setup").assertDoesNotExist()
        composeRule.onNodeWithText("DONE").assertExists()
    }

    /** Full re-initialization unpairs and deletes the trail (ISSUE-NOV7.1-O35), so it asks first (ISSUE-NOV8.2-O46). */
    @Test
    fun fullReinitializationAsksBeforeUnpairing() {
        showMonitorScreen()
        tapCleanAction("Trigger Full System Re-Initialization")
        assertConfirmationShownWithoutUnpairing()

        composeRule.onNodeWithText("Cancel").performClick()
        assertEquals(0, fullInitCount)

        tapCleanAction("Trigger Full System Re-Initialization")
        composeRule.onNodeWithText("Re-initialize").performClick()
        composeRule.onNodeWithText("Unpair from Sensor T?").assertDoesNotExist()
        assertEquals(1, fullInitCount)
        assertEquals(0, resetCount)
    }

    /** The two maintenance actions that keep the pairing run at once and never show the unpair dialog (ISSUE-NOV7.1-O35). */
    @Test
    fun maintenanceActionsThatKeepThePairingDoNotAsk() {
        showMonitorScreen()
        tapCleanAction("Clear Home Points & Geofence")
        tapCleanAction("Reset Operational Statistics")

        composeRule.onNodeWithText("Unpair from Sensor T?").assertDoesNotExist()
        assertEquals(listOf("clear", "stats"), maintenanceCalls)
        assertEquals(0, resetCount)
        assertEquals(0, fullInitCount)
    }

    /** ISSUE-NOV25.25-O157: no Close button; Back closes the Setup dialog. */
    @Test
    fun setupDialogHasNoCloseButtonAndBackCloses() {
        showMonitorScreen()
        composeRule.onNodeWithContentDescription("Setup").performClick()
        composeRule.onNodeWithText("Monitor Setup").assertExists()
        composeRule.onNodeWithText("Close").assertDoesNotExist()
        Espresso.pressBack()
        composeRule.onNodeWithText("Monitor Setup").assertDoesNotExist()
        assertEquals(0, resetCount)
    }

    /** ISSUE-NOV25.25-O157: Monitor ID, Sensor and Relay URL in one group, each with its own action; no dialog-level relay button. */
    @Test
    fun identityGroupHasOneActionPerLine() {
        showMonitorScreen()
        composeRule.onNodeWithContentDescription("Setup").performClick()
        composeRule.onNodeWithText("Monitor ID: M").assertExists()
        composeRule.onNodeWithText("Sensor ID: T").assertExists()
        composeRule.onNodeWithText("Relay URL: https://relay.example").assertExists()
        composeRule.onAllNodesWithText("EDIT").assertCountEquals(2)
        composeRule.onAllNodesWithText("UNPAIR").assertCountEquals(1)
        composeRule.onNodeWithText("Edit Relay URL").assertDoesNotExist()
        composeRule.onNodeWithText("Tracker ID: T").assertDoesNotExist()
    }

    /** The Relay URL line's EDIT edits in place; Cancel keeps the URL, Save hands the new one over (ISSUE-NOV25.25-O157). */
    @Test
    fun relayUrlEditsInPlace() {
        showMonitorScreen()
        composeRule.onNodeWithContentDescription("Setup").performClick()
        composeRule.onAllNodesWithText("EDIT")[1].performClick()
        composeRule.onNodeWithText("Edit Relay URL").assertExists()
        composeRule.onNodeWithText("Cancel").performClick()
        composeRule.onNodeWithText("Relay URL: https://relay.example").assertExists()
        assertEquals(emptyList<String>(), savedRelayUrls)

        composeRule.onAllNodesWithText("EDIT")[1].performClick()
        composeRule.onNode(hasSetTextAction()).performTextReplacement("https://other.example")
        composeRule.onNodeWithText("Save").performClick()
        assertEquals(listOf("https://other.example"), savedRelayUrls)
        composeRule.onNodeWithText("Edit Relay URL").assertDoesNotExist()
    }

    @Test
    fun cancelKeepsThePairing() {
        showMonitorScreen()
        tapUnpair()
        composeRule.onNodeWithText("Cancel").performClick()

        composeRule.onNodeWithText("Unpair from Sensor T?").assertDoesNotExist()
        assertEquals(0, resetCount)
    }

    @Test
    fun confirmUnpairsOnce() {
        showMonitorScreen()
        tapUnpair()
        composeRule.onNodeWithText("Unpair").performClick()

        composeRule.onNodeWithText("Unpair from Sensor T?").assertDoesNotExist()
        assertEquals(1, resetCount)
    }
}
