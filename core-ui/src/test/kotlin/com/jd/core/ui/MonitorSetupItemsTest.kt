package com.jd.core.ui

import android.os.Build
import com.jd.core.ui.MonitorSetupItem.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** ISSUE-NOV29.36-O177, chapter 256: the Monitor's Phone Setup items for each phone, numbered in this order. */
class MonitorSetupItemsTest {

    @Test
    fun aSamsungOnAndroid14ShowsEveryItem() {
        assertEquals(
            listOf(
                LOCATION, BATTERY_UNRESTRICTED, KEEP_WHEN_UNUSED, SAMSUNG_NEVER_SLEEPING, NOTIFICATIONS, DND_ACCESS,
                FULL_SCREEN_INTENT, OVERLAY, HOME_POINTS
            ),
            monitorSetupItems(Build.VERSION_CODES.UPSIDE_DOWN_CAKE, "samsung")
        )
    }

    @Test
    fun anotherMakerHasNoSamsungItem() {
        assertFalse(SAMSUNG_NEVER_SLEEPING in monitorSetupItems(Build.VERSION_CODES.UPSIDE_DOWN_CAKE, "Google"))
    }

    @Test
    fun belowAndroid11ThereIsNoUnusedAppPause() {
        val items = monitorSetupItems(Build.VERSION_CODES.Q, "samsung")
        assertFalse(KEEP_WHEN_UNUSED in items)
        assertFalse(FULL_SCREEN_INTENT in items)
    }

    /** ISSUE-DEC2.3-O191: from Android 10 a background app needs "Appear on top" to open its alarm screen; before, it did not. */
    @Test
    fun appearOnTopFromAndroid10() {
        assertTrue(OVERLAY in monitorSetupItems(Build.VERSION_CODES.Q, "samsung"))
        assertFalse(OVERLAY in monitorSetupItems(Build.VERSION_CODES.P, "samsung"))
    }

    @Test
    fun anItemWithoutItsActionIsLeftOut() {
        val items = monitorSetupItems(
            Build.VERSION_CODES.UPSIDE_DOWN_CAKE, "samsung",
            hasAppInfo = false, hasSamsungBattery = false, hasMap = false, hasOverlay = false
        )
        assertEquals(listOf(LOCATION, BATTERY_UNRESTRICTED, NOTIFICATIONS, DND_ACCESS, FULL_SCREEN_INTENT), items)
    }

    /** ISSUE-DEC13.5-O237 F6: on the Redmi Note 9 (Android 12) MIUI's three switches, no Samsung list, no full-screen page. */
    @Test
    fun xiaomiOnAndroid12ShowsMiuisItems() {
        assertEquals(
            listOf(
                LOCATION, BATTERY_UNRESTRICTED, KEEP_WHEN_UNUSED, XIAOMI_AUTOSTART, NOTIFICATIONS, DND_ACCESS,
                OVERLAY, XIAOMI_BACKGROUND_POPUP, XIAOMI_LOCK_SCREEN, HOME_POINTS
            ),
            monitorSetupItems(Build.VERSION_CODES.S, "Xiaomi")
        )
    }

    @Test
    fun miuiItemsOnlyOnXiaomiAndWithTheirAction() {
        listOf(XIAOMI_AUTOSTART, XIAOMI_BACKGROUND_POPUP, XIAOMI_LOCK_SCREEN).forEach {
            assertFalse(it in monitorSetupItems(Build.VERSION_CODES.S, "samsung"))
        }
        val items = monitorSetupItems(Build.VERSION_CODES.S, "Redmi", hasAppInfo = false, hasMiuiOtherPermissions = false)
        assertFalse(XIAOMI_AUTOSTART in items)
        assertFalse(XIAOMI_BACKGROUND_POPUP in items)
        assertFalse(XIAOMI_LOCK_SCREEN in items)
    }
}
