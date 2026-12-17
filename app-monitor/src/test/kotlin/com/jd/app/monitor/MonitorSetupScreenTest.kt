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

    /** ISSUE-DEC2.3-O191 (replaces O175's no-overlay test): the overlay button opens this app's own "Appear on top" switch. */
    @Test
    fun overlayOpensThisAppsOwnAppearOnTopPage() {
        assertEquals(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, MonitorSetupScreen.OVERLAY.action)
        assertEquals(SetupTarget.PACKAGE_URI, MonitorSetupScreen.OVERLAY.target)
    }

    /** ISSUE-DEC13.5-O237 F6: MIUI's own 'Other permissions' page, which takes the app by its own extra. */
    @Test
    fun miuiOtherPermissionsOpensThisAppsMiuiPage() {
        val screen = MonitorSetupScreen.MIUI_OTHER_PERMISSIONS
        assertEquals("miui.intent.action.APP_PERM_EDITOR", screen.action)
        assertEquals(SetupTarget.MIUI_PACKAGE_EXTRA, screen.target)
        assertEquals("extra_pkgname", MIUI_EXTRA_PACKAGE)
    }

    @Test
    fun doNotDisturbAccessHasOnlyTheSystemList() {
        assertEquals(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS, MonitorSetupScreen.DND_ACCESS.action)
        assertEquals(SetupTarget.LIST, MonitorSetupScreen.DND_ACCESS.target)
    }
}
