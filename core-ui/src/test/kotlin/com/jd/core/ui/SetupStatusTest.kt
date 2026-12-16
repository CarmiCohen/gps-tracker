package com.jd.core.ui

import android.app.NotificationManager.IMPORTANCE_DEFAULT
import android.app.NotificationManager.IMPORTANCE_HIGH
import android.app.NotificationManager.IMPORTANCE_LOW
import android.app.NotificationManager.IMPORTANCE_NONE
import android.os.Build
import com.jd.core.ui.MonitorSetupItem.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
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

    /** ISSUE-DEC13.5-O237 F5: MIUI's own pages, read on the Redmi Note 9 (MIUI 13, Android 12). */
    @Test
    fun xiaomiPhonesAreKnownByTheirMakerNames() {
        assertTrue(isXiaomi("Xiaomi"))
        assertTrue(isXiaomi("Redmi"))
        assertTrue(isXiaomi("POCO"))
        assertFalse(isXiaomi("samsung"))
        assertFalse(isXiaomi("Google"))
    }

    @Test
    fun xiaomiStepsNameMiuisPages() {
        assertEquals("App permissions", appInfoPermissionsRow("Xiaomi"))
        assertTrue(batterySteps(31, "Xiaomi").contains("2. Tap 'No restrictions'."))
        assertFalse(batterySteps(31, "Xiaomi").contains("'Allow'"))
        assertTrue(keepWhenUnusedSteps("Xiaomi").contains("1. Tap 'App permissions' and scroll to the bottom ('Unused apps')."))
        assertTrue(keepWhenUnusedSteps("Xiaomi").contains("2. Turn off the switch 'Remove permissions and free up space'."))
        assertTrue(notificationSteps("Xiaomi").contains("1. Turn on the top switch 'Show notifications'."))
        assertTrue(notificationSteps("Xiaomi").contains("under 'Notification categories', tap each category"))
    }

    @Test
    fun otherMakersKeepAndroidsAndSamsungsSteps() {
        assertEquals("Permissions", appInfoPermissionsRow("samsung"))
        assertEquals(batteryQuestionStep(35) + "2. Tap 'Allow'.\n", batterySteps(35, "samsung"))
        assertTrue(keepWhenUnusedSteps("samsung").startsWith(KEEP_WHEN_UNUSED_ROW_STEP + "2. Turn its switch off."))
        assertTrue(notificationSteps("samsung").contains("1. Turn on the top switch 'Allow notifications'."))
    }

    /** MIUI's Autostart app-op: allowed is on, ignored is off (`MIUIOP(10008): ignore` on the Redmi), anything else unreadable. */
    @Test
    fun miuiAutostartFollowsItsAppOpMode() {
        assertEquals(true, miuiAutostartOn(android.app.AppOpsManager.MODE_ALLOWED))
        assertEquals(false, miuiAutostartOn(android.app.AppOpsManager.MODE_IGNORED))
        assertNull(miuiAutostartOn(android.app.AppOpsManager.MODE_DEFAULT))
        assertNull(miuiAutostartOn(null))
    }

    /**
     * MIUI's battery saver adds the app to Android's list only after the app is back in front: the shown status must be
     * read again shortly after the return, not only on it; then the reads stop (the page becomes idle) until the next return.
     */
    @Test
    fun liveStatusIsReadAgainShortlyAfterEachReturn() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val owner = object : androidx.lifecycle.LifecycleOwner {
                val registry = androidx.lifecycle.LifecycleRegistry.createUnsafe(this)
                override val lifecycle: androidx.lifecycle.Lifecycle get() = registry
            }
            var setting = false
            var reads = 0
            var shown: Boolean? = null
            val job = launch {
                refreshAfterResume(owner.lifecycle, 500L, 5_000L, { reads++; setting }) { shown = it }
            }
            owner.registry.currentState = androidx.lifecycle.Lifecycle.State.RESUMED
            runCurrent()
            assertEquals(false, shown)

            setting = true // Applied by the settings page a moment after the return.
            advanceTimeBy(501L)
            assertEquals(true, shown)

            advanceTimeBy(10_000L) // Then no more reads while in front: one on return, ten in the 5 s after it.
            assertEquals(11, reads)

            owner.registry.currentState = androidx.lifecycle.Lifecycle.State.STARTED
            owner.registry.currentState = androidx.lifecycle.Lifecycle.State.RESUMED
            runCurrent()
            assertEquals(12, reads) // The next return reads again.
            job.cancel()
        } finally {
            Dispatchers.resetMain()
        }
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
