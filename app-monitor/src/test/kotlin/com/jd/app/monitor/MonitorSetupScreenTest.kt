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
            MonitorSetupScreen.OVERLAY to Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            MonitorSetupScreen.FULL_SCREEN_INTENT to Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT
        ).forEach { (screen, action) ->
            assertEquals(action, screen.action)
            assertEquals(SetupTarget.PACKAGE_URI, screen.target)
        }
    }

    @Test
    fun doNotDisturbAccessHasOnlyTheSystemList() {
        assertEquals(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS, MonitorSetupScreen.DND_ACCESS.action)
        assertEquals(SetupTarget.LIST, MonitorSetupScreen.DND_ACCESS.target)
    }
}
