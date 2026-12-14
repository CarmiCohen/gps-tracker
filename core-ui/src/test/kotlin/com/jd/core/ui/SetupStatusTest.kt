package com.jd.core.ui

import android.app.NotificationManager.IMPORTANCE_DEFAULT
import android.app.NotificationManager.IMPORTANCE_HIGH
import android.app.NotificationManager.IMPORTANCE_LOW
import android.app.NotificationManager.IMPORTANCE_NONE
import android.os.Build
import com.jd.core.ui.MonitorSetupItem.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** ISSUE-DEC7.5-O210: each Phone Setup item's live status, and the buttons that must open a page that can grant it. */
class SetupStatusTest {

    private val allGranted = MonitorSetupStatus(
        location = true, batteryUnrestricted = true, keptWhenUnused = true, notifications = true,
        dndAccess = true, fullScreenIntent = true, overlay = true
    )

    @Test
    fun everyReadableMonitorItemIsDoneWhenGranted() {
        MonitorSetupItem.entries.filter { it != SAMSUNG_NEVER_SLEEPING }.forEach { item ->
            assertEquals(item.name, true, allGranted.isGranted(item, homePointsCount = 1))
        }
    }

    @Test
    fun eachMonitorItemFollowsItsOwnSetting() {
        assertEquals(false, allGranted.copy(location = false).isGranted(LOCATION, 1))
        assertEquals(false, allGranted.copy(batteryUnrestricted = false).isGranted(BATTERY_UNRESTRICTED, 1))
        assertEquals(false, allGranted.copy(keptWhenUnused = false).isGranted(KEEP_WHEN_UNUSED, 1))
        assertEquals(false, allGranted.copy(notifications = false).isGranted(NOTIFICATIONS, 1))
        assertEquals(false, allGranted.copy(dndAccess = false).isGranted(DND_ACCESS, 1))
        assertEquals(false, allGranted.copy(fullScreenIntent = false).isGranted(FULL_SCREEN_INTENT, 1))
        assertEquals(false, allGranted.copy(overlay = false).isGranted(OVERLAY, 1))
        assertEquals(true, allGranted.copy(overlay = false).isGranted(DND_ACCESS, 1))
    }

    @Test
    fun samsungListsCannotBeReadOnTheMonitor() {
        assertNull(allGranted.isGranted(SAMSUNG_NEVER_SLEEPING, 1))
    }

    @Test
    fun homePointsDoneWithAtLeastOnePoint() {
        assertEquals(false, allGranted.isGranted(HOME_POINTS, 0))
        assertEquals(true, allGranted.isGranted(HOME_POINTS, 2))
    }

    @Test
    fun monitorLocationNeedsPreciseAndAllTheTimeFromAndroid10() {
        assertTrue(monitorLocationDone(Build.VERSION_CODES.UPSIDE_DOWN_CAKE, precise = true, background = true))
        assertFalse(monitorLocationDone(Build.VERSION_CODES.UPSIDE_DOWN_CAKE, precise = true, background = false))
        assertFalse(monitorLocationDone(Build.VERSION_CODES.UPSIDE_DOWN_CAKE, precise = false, background = true))
        assertTrue(monitorLocationDone(Build.VERSION_CODES.P, precise = true, background = false))
    }

    @Test
    fun notificationsOffWhenAnyCategoryIsOff() {
        assertTrue(notificationsFullyOn(true, listOf(IMPORTANCE_HIGH, IMPORTANCE_LOW, IMPORTANCE_DEFAULT)))
        assertTrue(notificationsFullyOn(true, emptyList()))
        assertFalse(notificationsFullyOn(true, listOf(IMPORTANCE_HIGH, IMPORTANCE_NONE)))
        assertFalse(notificationsFullyOn(false, listOf(IMPORTANCE_HIGH)))
    }

    /** Android stops asking after two refusals: the button must then open App info instead of a request that shows nothing. */
    @Test
    fun aPermissionAndroidNoLongerAsksNeedsAppInfo() {
        assertTrue(permissionNeedsAppInfo(granted = false, showRationale = false))
        assertFalse(permissionNeedsAppInfo(granted = false, showRationale = true))
        assertFalse(permissionNeedsAppInfo(granted = true, showRationale = false))
    }

    /** ISSUE-DEC13.5-O237: the Samsung steps quote One UI's own English names, the same on both apps' pages. */
    @Test
    fun samsungStepsQuoteOneUiNames() {
        val steps = samsungNeverSleepingSteps("GPS Sensor")
        assertTrue(steps.contains("2. Tap 'Never auto sleeping apps', then the '+' at the top of the screen."))
        assertTrue(steps.contains("3. Tick 'GPS Sensor' in the list"))
        assertTrue(steps.contains("If 'GPS Sensor' is listed"))
        assertTrue(KEEP_WHEN_UNUSED_ROW_STEP.contains("on Samsung 'Manage app if unused'"))
        assertFalse(KEEP_WHEN_UNUSED_ROW_STEP.contains("Remove permissions if app is unused"))
        assertEquals("Samsung 'Never auto sleeping apps'", com.jd.core.shared.SensorSetupItem.SAMSUNG_NEVER_SLEEPING.label)
    }

    /** ISSUE-DEC13.5-O237: the battery question as Android names it, read on the A15 (API 35) and the S21FE (API 36). */
    @Test
    fun batteryStepQuotesTheQuestionOfThePhonesAndroid() {
        assertEquals("1. Tap the button; a question 'Let app always run in background?' opens.\n", batteryQuestionStep(35))
        assertEquals("1. Tap the button; a question 'Stop optimizing battery usage?' opens.\n", batteryQuestionStep(36))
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
}
