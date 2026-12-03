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
}
