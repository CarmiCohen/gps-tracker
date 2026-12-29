package com.jd.core.ui

import android.app.NotificationManager.IMPORTANCE_DEFAULT
import android.app.NotificationManager.IMPORTANCE_HIGH
import android.app.NotificationManager.IMPORTANCE_LOW
import android.app.NotificationManager.IMPORTANCE_NONE
import android.os.Build
import com.jd.core.shared.SettingsName
import com.jd.core.shared.SettingsNames
import com.jd.core.ui.MonitorSetupItem.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
@OptIn(ExperimentalCoroutinesApi::class)
class SetupStatusTest {

    // The steps' words from strings.xml (ISSUE-NOV25.22-O152).
    private val texts = StringsXmlTexts(listOf(R.string::class.java), listOf("core-ui"))
    private val names = SettingsNames.ENGLISH
    private val hebrew = SettingsNames("iw")

    private val allGranted = MonitorSetupStatus(
        location = true, batteryUnrestricted = true, keptWhenUnused = true, notifications = true,
        dndAccess = true, fullScreenIntent = true, overlay = true,
        xiaomiAutostart = true, xiaomiBackgroundPopup = true, xiaomiLockScreen = true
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

    /** ISSUE-DEC13.5-O237 F6: MIUI's three switches each follow their own app-op; unreadable ones show 'Check yourself'. */
    @Test
    fun eachMiuiItemFollowsItsOwnAppOp() {
        assertEquals(false, allGranted.copy(xiaomiAutostart = false).isGranted(XIAOMI_AUTOSTART, 1))
        assertEquals(false, allGranted.copy(xiaomiBackgroundPopup = false).isGranted(XIAOMI_BACKGROUND_POPUP, 1))
        assertEquals(false, allGranted.copy(xiaomiLockScreen = false).isGranted(XIAOMI_LOCK_SCREEN, 1))
        assertEquals(true, allGranted.copy(xiaomiLockScreen = false).isGranted(XIAOMI_BACKGROUND_POPUP, 1))
        assertNull(allGranted.copy(xiaomiBackgroundPopup = null).isGranted(XIAOMI_BACKGROUND_POPUP, 1))
    }

    /** MIUI's app-op numbers as `cmd appops get` lists them after each switch on the Redmi Note 9. */
    @Test
    fun miuiOpNumbersMatchTheirSwitches() {
        assertEquals(10008, MIUI_OP_AUTO_START)
        assertEquals(10020, MIUI_OP_SHOW_WHEN_LOCKED)
        assertEquals(10021, MIUI_OP_BACKGROUND_START_ACTIVITY)
    }

    /** Samsung's lists switch on each row; Android's own lists (the Redmi's) open the app's page with its switch. */
    @Test
    fun dndAndOverlayStepsFollowTheMakersList() {
        assertTrue(dndAccessSteps("samsung", "GPS Monitor", texts, names).contains("2. Turn on the switch at the end of its row, and tap 'Allow' if a question appears."))
        assertTrue(overlaySteps("samsung", "GPS Monitor", texts, names).contains("The 'Appear on top' list opens"))
        assertTrue(dndAccessSteps("Xiaomi", "GPS Monitor", texts, names).contains("1. Scroll to 'GPS Monitor' and tap it.\n2. Turn on the switch 'Allow Do Not Disturb'"))
        assertTrue(overlaySteps("Xiaomi", "GPS Monitor", texts, names).contains("The 'Display over other apps' list opens"))
        assertTrue(overlaySteps("Xiaomi", "GPS Monitor", texts, names).contains("2. Turn on the switch 'Allow display over other apps'."))
    }

    /** ISSUE-DEC22.4-O253: the Monitor copy B's steps name it as Android's lists do, in both languages. */
    @Test
    fun theStepsNameTheAppsOwnLabel() {
        val b = "GPS Monitor B"
        assertTrue(dndAccessSteps("samsung", b, texts, names).contains("1. Scroll to 'GPS Monitor B'.\n"))
        assertTrue(dndAccessSteps("Xiaomi", b, texts, names).contains("1. Scroll to 'GPS Monitor B' and tap it.\n"))
        assertTrue(overlaySteps("samsung", b, texts, names).contains("1. Scroll to 'GPS Monitor B'.\n"))
        assertTrue(overlaySteps("Xiaomi", b, texts, names).contains("1. Scroll to 'GPS Monitor B' and tap it.\n"))
        assertEquals(
            "Shows the running session and the alarms. The 'GPS Monitor B' notification page opens:",
            texts.get(R.string.setup_notifications_text, b)
        )
        assertTrue(texts.get(R.string.setup_full_screen_text, "P", "S", b).contains("Turn on the switch 'S' under the GPS Monitor B name."))
    }

    /** ISSUE-DEC22.4-O253: no setup step names the app by a fixed text, which copy B would show wrongly. */
    @Test
    fun noStringNamesTheMonitorByAFixedText() {
        listOf("values", "values-iw").forEach { folder ->
            val fixed = java.io.File("src/main/res/$folder/strings.xml").readLines(Charsets.UTF_8).filter { "GPS Monitor" in it }
            assertEquals(folder, emptyList<String>(), fixed)
        }
    }

    /**
     * ISSUE-NOV25.22-O152: the quoted page names follow the phone's system language, as the A15's own apps name them in
     * Hebrew; the sentences stay in the app's language.
     */
    @Test
    fun pageNamesFollowThePhonesSystemLanguage() {
        assertEquals(
            "The 'הרשאת 'נא לא להפריע'' list opens:\n1. Scroll to 'GPS Monitor'.\n" +
                "2. Turn on the switch at the end of its row, and tap 'אפשר' if a question appears.\n3. Press Back to return here.",
            dndAccessSteps("samsung", "GPS Monitor", texts, hebrew)
        )
        val location = monitorLocationSteps("samsung", texts, hebrew)
        assertTrue(location.contains("the 'הרשאה: מיקום' page opens. If App info opens instead, tap 'הרשאות', then 'מיקום'."))
        assertTrue(location.contains("2. Choose 'כן, כל הזמן'.\n3. Turn on 'שימוש במיקום מדויק'."))
        assertTrue(samsungNeverSleepingSteps("GPS Monitor", texts, hebrew).contains("2. Tap 'לעולם אין להפעיל אפליקציות שינה אוטומטית', then the '+'"))
        assertEquals("1. Tap the button; a question 'האם להפסיק את מיטוב השימוש בסוללה?' opens.\n", batteryQuestionStep(36, texts, hebrew))
    }

    /** Android gives Hebrew as `he` or `iw`; another language, or a page name not known in Hebrew (MIUI's), stays English. */
    @Test
    fun pageNamesFallBackToEnglish() {
        assertEquals("לא מוגבל", SettingsNames("he")[SettingsName.UNRESTRICTED])
        assertEquals("Unrestricted", SettingsNames("fr")[SettingsName.UNRESTRICTED])
        assertEquals("Autostart", hebrew[SettingsName.MIUI_AUTOSTART])
        assertEquals("App permissions", appInfoPermissionsRow("Xiaomi", hebrew))
    }

    @Test
    fun miuiOtherPermissionStepsNameTheRowAndMiuisAllowChoice() {
        val steps = miuiOtherPermissionSteps(SettingsName.MIUI_LOCK_SCREEN_ROW, texts, names)
        assertTrue(steps.contains("the 'Other permissions' page opens"))
        assertTrue(steps.contains("2. Tap 'Show on Lock screen', then 'Always allow' in the question."))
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
        val steps = samsungNeverSleepingSteps("GPS Sensor", texts, names)
        assertTrue(steps.contains("1. Scroll down and tap 'Background usage limits'."))
        assertTrue(steps.contains("2. Tap 'Never auto sleeping apps', then the '+' at the top of the screen."))
        assertTrue(steps.contains("3. Tick 'GPS Sensor' in the list and tap 'Add'."))
        assertTrue(steps.contains("4. Press Back, open 'Sleeping apps' and then 'Deep sleeping apps'. If 'GPS Sensor' is listed"))
        assertTrue(steps.contains("tap 'Remove' and select it."))
        val keep = keepWhenUnusedSteps("samsung", texts, names)
        assertTrue(keep.contains("on Samsung 'Manage app if unused'"))
        assertFalse(keep.contains("Remove permissions if app is unused"))
        assertEquals("Samsung 'Never auto sleeping apps'", com.jd.core.shared.SensorSetupItem.SAMSUNG_NEVER_SLEEPING.label)
    }

    /** ISSUE-DEC13.5-O237: the battery question as Android names it, read on the A15 (API 35) and the S21FE (API 36). */
    @Test
    fun batteryStepQuotesTheQuestionOfThePhonesAndroid() {
        assertEquals("1. Tap the button; a question 'Let app always run in background?' opens.\n", batteryQuestionStep(35, texts, names))
        assertEquals("1. Tap the button; a question 'Stop optimizing battery usage?' opens.\n", batteryQuestionStep(36, texts, names))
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
        assertEquals("App permissions", appInfoPermissionsRow("Xiaomi", names))
        assertTrue(batterySteps(31, "Xiaomi", texts, names).contains("2. Tap 'No restrictions'."))
        assertFalse(batterySteps(31, "Xiaomi", texts, names).contains("'Allow'"))
        assertTrue(keepWhenUnusedSteps("Xiaomi", texts, names).contains("1. Tap 'App permissions' and scroll to the bottom ('Unused apps')."))
        assertTrue(keepWhenUnusedSteps("Xiaomi", texts, names).contains("2. Turn off the switch 'Remove permissions and free up space'."))
        assertTrue(notificationSteps("Xiaomi", texts, names).contains("1. Turn on the top switch 'Show notifications'."))
        assertTrue(notificationSteps("Xiaomi", texts, names).contains("under 'Notification categories', tap each category, turn on its top switch 'Show notifications'"))
        assertTrue(autostartSteps(texts, names).startsWith("1. Turn on the switch 'Autostart', and tap 'OK' in the question"))
    }

    @Test
    fun otherMakersKeepAndroidsAndSamsungsSteps() {
        assertEquals("Permissions", appInfoPermissionsRow("samsung", names))
        assertEquals(batteryQuestionStep(35, texts, names) + "2. Tap 'Allow'.\n", batterySteps(35, "samsung", texts, names))
        assertEquals(
            "1. Find the row 'Pause app activity if unused' (on Samsung 'Manage app if unused', in the first group of rows).\n" +
                "2. Turn its switch off.\n3. Press Back to return here.\n",
            keepWhenUnusedSteps("samsung", texts, names)
        )
        assertTrue(notificationSteps("samsung", texts, names).contains("1. Turn on the top switch 'Allow notifications'."))
        assertTrue(notificationSteps("samsung", texts, names).contains("2. Scroll to the bottom and tap 'Notification categories'"))
        assertTrue(
            monitorLocationSteps("samsung", texts, names).contains(
                "1. Tap the button; the 'Location permission' page opens. If App info opens instead, tap 'Permissions', then 'Location'.\n" +
                    "2. Choose 'Allow all the time'.\n3. Turn on 'Use precise location'."
            )
        )
    }

    /** MIUI's app-ops: allowed is on, ignored is off (`MIUIOP(10008): ignore` on the Redmi), anything else unreadable. */
    @Test
    fun miuiAppOpFollowsItsMode() {
        assertEquals(true, miuiAppOpOn(android.app.AppOpsManager.MODE_ALLOWED))
        assertEquals(false, miuiAppOpOn(android.app.AppOpsManager.MODE_IGNORED))
        assertNull(miuiAppOpOn(android.app.AppOpsManager.MODE_DEFAULT))
        assertNull(miuiAppOpOn(null))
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
