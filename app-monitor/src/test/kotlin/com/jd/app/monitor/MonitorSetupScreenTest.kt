package com.jd.app.monitor

import android.provider.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** Each Phone Setup button opens the screen its item asks for (ISSUE-NOV25.25-O159). */
class MonitorSetupScreenTest {

    @Test
    fun batteryOpensThisAppsUnrestrictedDialogNotTheAllAppsList() {
        val screen = MonitorSetupScreen.BATTERY_UNRESTRICTED
        assertEquals(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, screen.action)
        assertEquals(SetupTarget.PACKAGE_URI, screen.target)
        assertFalse(MonitorSetupScreen.entries.any { it.action == Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS })
    }

    @Test
    fun notificationsOpenThisAppsNotificationPageNotAppInfo() {
        val screen = MonitorSetupScreen.NOTIFICATIONS
        assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, screen.action)
        assertEquals(SetupTarget.PACKAGE_EXTRA, screen.target)
    }

    @Test
    fun appOwnPagesNameThisApp() {
        mapOf(
            MonitorSetupScreen.APP_INFO to Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            MonitorSetupScreen.FULL_SCREEN_INTENT to Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT
        ).forEach { (screen, action) ->
            assertEquals(action, screen.action)
            assertEquals(SetupTarget.PACKAGE_URI, screen.target)
        }
    }

    /** ISSUE-NOV29.35-O175: no button opens the overlay list, where the Monitor (no SYSTEM_ALERT_WINDOW) is never listed. */
    @Test
    fun noButtonOpensTheOverlayList() {
        assertFalse(MonitorSetupScreen.entries.any { it.action == Settings.ACTION_MANAGE_OVERLAY_PERMISSION })
    }

    /** ISSUE-NOV29.36-O176: the Location button asks for `Allow all the time` only where the request opens a page. */
    @Test
    fun locationAsksForAllTheTimeAfterAFirstGrant() {
        assertEquals(LocationSetupAction.ASK_ALL_THE_TIME, locationSetupAction(36, hasLocation = true, hasBackgroundLocation = false))
        assertEquals(LocationSetupAction.ASK_ALL_THE_TIME, locationSetupAction(29, hasLocation = true, hasBackgroundLocation = false))
    }

    @Test
    fun locationOpensAppInfoWithoutAFirstGrantOrOnceGranted() {
        assertEquals(LocationSetupAction.APP_INFO, locationSetupAction(36, hasLocation = false, hasBackgroundLocation = false))
        assertEquals(LocationSetupAction.APP_INFO, locationSetupAction(36, hasLocation = true, hasBackgroundLocation = true))
        assertEquals(LocationSetupAction.APP_INFO, locationSetupAction(28, hasLocation = true, hasBackgroundLocation = false))
    }

    @Test
    fun doNotDisturbAccessHasOnlyTheSystemList() {
        assertEquals(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS, MonitorSetupScreen.DND_ACCESS.action)
        assertEquals(SetupTarget.LIST, MonitorSetupScreen.DND_ACCESS.target)
    }
}
