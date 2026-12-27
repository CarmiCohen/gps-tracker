package com.jd.app.sensor

import android.os.Build
import com.jd.core.shared.SensorSetupItem
import com.jd.core.ui.batteryUnrestricted
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Chapter 185 (ISSUE-NOV10.8-O81): the Sensor's Phone Setup lists only what the Sensor needs, for this phone. */
class SensorPhoneSetupTest {

    // The steps come from the Sensor's and core-ui's strings.xml (ISSUE-NOV25.22-O152, ISSUE-DEC23.2-O272).
    private val texts = com.jd.core.ui.StringsXmlTexts(
        listOf(R.string::class.java, com.jd.core.ui.R.string::class.java), listOf("app-sensor", "core-ui")
    )
    private val names = com.jd.core.shared.SettingsNames.ENGLISH

    private val allGranted = SensorSetupStatus(
        preciseLocation = true,
        backgroundLocation = true,
        microphone = true,
        notifications = true,
        batteryUnrestricted = true,
        keptWhenUnused = true,
        notificationAccess = true
    )

    @Test
    fun samsungOnAndroid14ShowsAllEightItemsInOrder() {
        assertEquals(
            listOf(
                SensorSetupItem.PRECISE_LOCATION,
                SensorSetupItem.BACKGROUND_LOCATION,
                SensorSetupItem.MICROPHONE,
                SensorSetupItem.NOTIFICATIONS,
                SensorSetupItem.BATTERY_UNRESTRICTED,
                SensorSetupItem.KEEP_WHEN_UNUSED,
                SensorSetupItem.SAMSUNG_NEVER_SLEEPING,
                SensorSetupItem.NOTIFICATION_ACCESS
            ),
            sensorSetupItems(Build.VERSION_CODES.UPSIDE_DOWN_CAKE, "samsung")
        )
    }

    @Test
    fun otherMakersHaveNoSamsungItem() {
        val items = sensorSetupItems(Build.VERSION_CODES.UPSIDE_DOWN_CAKE, "Google")
        assertFalse(SensorSetupItem.SAMSUNG_NEVER_SLEEPING in items)
        assertEquals(7, items.size)
    }

    /** ISSUE-DEC1.3-O187: the camera only where the light sensor can read 0 without measuring, last and optional. */
    @Test
    fun cameraItemOnlyWhereTheLightCheckUsesIt() {
        assertFalse(SensorSetupItem.CAMERA in sensorSetupItems(Build.VERSION_CODES.UPSIDE_DOWN_CAKE, "samsung"))
        val items = sensorSetupItems(Build.VERSION_CODES.UPSIDE_DOWN_CAKE, "samsung", usesCameraCheck = true)
        assertEquals(SensorSetupItem.CAMERA, items.last())
        assertTrue(SensorSetupItem.CAMERA.optional)
    }

    /** ISSUE-DEC13.5-O237 F5: on the Redmi Note 9 (Android 12) MIUI's Autostart replaces Samsung's list. */
    @Test
    fun xiaomiOnAndroid12ShowsAutostartAndNoSamsungItem() {
        assertEquals(
            listOf(
                SensorSetupItem.PRECISE_LOCATION,
                SensorSetupItem.BACKGROUND_LOCATION,
                SensorSetupItem.MICROPHONE,
                SensorSetupItem.NOTIFICATIONS,
                SensorSetupItem.BATTERY_UNRESTRICTED,
                SensorSetupItem.KEEP_WHEN_UNUSED,
                SensorSetupItem.XIAOMI_AUTOSTART,
                SensorSetupItem.NOTIFICATION_ACCESS
            ),
            sensorSetupItems(Build.VERSION_CODES.S, "Xiaomi")
        )
        assertFalse(SensorSetupItem.XIAOMI_AUTOSTART in sensorSetupItems(Build.VERSION_CODES.S, "samsung"))
    }

    /** Autostart off is missing and told to the Monitor; where MIUI does not let it be read it is never counted. */
    @Test
    fun autostartOffIsMissingAndUnreadableIsNotCounted() {
        val items = sensorSetupItems(Build.VERSION_CODES.S, "Xiaomi")
        assertEquals(listOf(SensorSetupItem.XIAOMI_AUTOSTART), allGranted.copy(xiaomiAutostart = false).missingItems(items))
        assertEquals(true, allGranted.copy(xiaomiAutostart = true).isGranted(SensorSetupItem.XIAOMI_AUTOSTART))
        assertNull(allGranted.isGranted(SensorSetupItem.XIAOMI_AUTOSTART))
        assertEquals(0, allGranted.missingCount(items))
    }

    /** Each step names MIUI's own page, as read on the Redmi Note 9 (MIUI 13). */
    @Test
    fun xiaomiStepsNameMiuisPages() {
        fun steps(item: SensorSetupItem) = sensorSetupSteps(item, Build.VERSION_CODES.S, "Xiaomi", texts, names)
        assertTrue(steps(SensorSetupItem.PRECISE_LOCATION).contains("1. Tap 'App permissions', then 'Location'."))
        assertTrue(steps(SensorSetupItem.BACKGROUND_LOCATION).contains("tap 'App permissions', then 'Location'"))
        assertTrue(steps(SensorSetupItem.MICROPHONE).contains("tap 'App permissions', 'Microphone'"))
        assertTrue(steps(SensorSetupItem.NOTIFICATIONS).contains("1. Turn on the top switch 'Show notifications'."))
        assertTrue(steps(SensorSetupItem.BATTERY_UNRESTRICTED).endsWith("2. Tap 'No restrictions'."))
        assertTrue(steps(SensorSetupItem.KEEP_WHEN_UNUSED).contains("2. Turn off the switch 'Remove permissions and free up space'."))
        assertTrue(steps(SensorSetupItem.XIAOMI_AUTOSTART).contains("1. Turn on the switch 'Autostart', and tap 'OK' in the question"))
        assertTrue(steps(SensorSetupItem.NOTIFICATION_ACCESS).contains("3. Turn on the switch 'Allow notification access'"))
    }

    @Test
    fun samsungStepsAreUnchanged() {
        fun steps(item: SensorSetupItem) = sensorSetupSteps(item, Build.VERSION_CODES.VANILLA_ICE_CREAM, "samsung", texts, names)
        assertTrue(steps(SensorSetupItem.PRECISE_LOCATION).contains("1. Tap 'Permissions', then 'Location'."))
        assertTrue(steps(SensorSetupItem.PRECISE_LOCATION).contains("2. Choose 'Allow all the time' (with 'Don't allow' the switch below is grey)."))
        assertTrue(steps(SensorSetupItem.MICROPHONE).contains("2. Tap 'While using the app'."))
        assertTrue(steps(SensorSetupItem.CAMERA).contains("tap 'Permissions', 'Camera', then 'Allow only while using the app'."))
        assertTrue(steps(SensorSetupItem.NOTIFICATION_ACCESS).contains("1. Tap the button; the 'Notification access' list opens."))
        assertTrue(steps(SensorSetupItem.BATTERY_UNRESTRICTED).endsWith("2. Tap 'Allow'."))
        assertTrue(steps(SensorSetupItem.KEEP_WHEN_UNUSED).contains("2. Turn its switch off."))
        assertTrue(steps(SensorSetupItem.NOTIFICATIONS).contains("1. Turn on the top switch 'Allow notifications'."))
        assertTrue(steps(SensorSetupItem.NOTIFICATION_ACCESS).contains("2. Turn on the switch at the end of the 'GPS Sensor' row"))
    }

    /** ISSUE-NOV25.22-O152: on a Hebrew phone the page names are its own Hebrew ones, the sentences in the app's language. */
    @Test
    fun stepsQuoteThePageNamesInThePhonesSystemLanguage() {
        fun steps(item: SensorSetupItem) =
            sensorSetupSteps(item, Build.VERSION_CODES.VANILLA_ICE_CREAM, "samsung", texts, com.jd.core.shared.SettingsNames("iw"))
        assertTrue(steps(SensorSetupItem.PRECISE_LOCATION).contains("1. Tap 'הרשאות', then 'מיקום'.\n2. Choose 'כן, כל הזמן' (with 'אין אישור' the switch below is grey)."))
        assertTrue(steps(SensorSetupItem.MICROPHONE).contains("2. Tap 'בזמן השימוש באפליקציה'."))
        assertTrue(steps(SensorSetupItem.BATTERY_UNRESTRICTED).endsWith("2. Tap 'אפשר'."))
    }

    @Test
    fun manufacturerMatchIgnoresCase() {
        assertTrue(SensorSetupItem.SAMSUNG_NEVER_SLEEPING in sensorSetupItems(Build.VERSION_CODES.TIRAMISU, "SAMSUNG"))
    }

    @Test
    fun android8HasNeitherAllTheTimeNorUnusedPause() {
        val items = sensorSetupItems(Build.VERSION_CODES.O, "Google")
        assertFalse(SensorSetupItem.BACKGROUND_LOCATION in items)
        assertFalse(SensorSetupItem.KEEP_WHEN_UNUSED in items)
    }

    @Test
    fun android10HasAllTheTimeButNoUnusedPause() {
        val items = sensorSetupItems(Build.VERSION_CODES.Q, "Google")
        assertTrue(SensorSetupItem.BACKGROUND_LOCATION in items)
        assertFalse(SensorSetupItem.KEEP_WHEN_UNUSED in items)
        assertTrue(SensorSetupItem.KEEP_WHEN_UNUSED in sensorSetupItems(Build.VERSION_CODES.R, "Google"))
    }

    @Test
    fun noMonitorItemExists() {
        val names = SensorSetupItem.entries.map { it.name }
        listOf("OVERLAY", "DND", "FULL_SCREEN", "EXACT_ALARM").forEach { monitorItem ->
            assertTrue(names.none { it.contains(monitorItem) })
        }
    }

    @Test
    fun samsungListCannotBeRead() {
        assertNull(allGranted.isGranted(SensorSetupItem.SAMSUNG_NEVER_SLEEPING))
    }

    @Test
    fun missingCountIgnoresOptionalAndUnreadableItems() {
        val items = sensorSetupItems(Build.VERSION_CODES.UPSIDE_DOWN_CAKE, "samsung")
        assertEquals(0, allGranted.missingCount(items))
        assertEquals(0, allGranted.copy(notificationAccess = false).missingCount(items))
        assertEquals(2, allGranted.copy(microphone = false, batteryUnrestricted = false).missingCount(items))
    }

    /** ISSUE-DEC26.5-O335: MIUI's battery saver withholds the satellite status although Android reports the exemption. */
    @Test
    fun batteryItemNeedsTheSatelliteStatusGivenInTheBackground() {
        assertTrue(batteryUnrestricted(isIgnoringBatteryOptimizations = true, isStatusWithheld = false))
        assertFalse(batteryUnrestricted(isIgnoringBatteryOptimizations = true, isStatusWithheld = true))
        assertFalse(batteryUnrestricted(isIgnoringBatteryOptimizations = false, isStatusWithheld = false))
        assertEquals(
            listOf(SensorSetupItem.BATTERY_UNRESTRICTED),
            allGranted.copy(batteryUnrestricted = batteryUnrestricted(true, isStatusWithheld = true))
                .missingItems(sensorSetupItems(Build.VERSION_CODES.S, "Xiaomi"))
        )
    }

    @Test
    fun missingCountSkipsItemsThisPhoneDoesNotShow() {
        val items = sensorSetupItems(Build.VERSION_CODES.O, "Google")
        assertEquals(0, allGranted.copy(backgroundLocation = false, keptWhenUnused = false).missingCount(items))
    }

    @Test
    fun keptWhenUnusedBeforeAndroid11Always() {
        assertTrue(keptWhenUnused(Build.VERSION_CODES.Q, autoRevokeWhitelisted = false, notificationAccess = false))
    }

    @Test
    fun keptWhenUnusedFromAndroid11FollowsTheUsersSwitch() {
        assertFalse(keptWhenUnused(Build.VERSION_CODES.VANILLA_ICE_CREAM, autoRevokeWhitelisted = false, notificationAccess = false))
        assertTrue(keptWhenUnused(Build.VERSION_CODES.VANILLA_ICE_CREAM, autoRevokeWhitelisted = true, notificationAccess = false))
    }

    /** ISSUE-DEC13.5-O237 frame F3: with notification access Android exempts the app and greys out the switch. */
    @Test
    fun keptWhenUnusedWithNotificationAccessAlthoughTheSwitchIsOn() {
        assertTrue(keptWhenUnused(Build.VERSION_CODES.VANILLA_ICE_CREAM, autoRevokeWhitelisted = false, notificationAccess = true))
        assertTrue(keptWhenUnused(Build.VERSION_CODES.R, autoRevokeWhitelisted = false, notificationAccess = true))
    }

    @Test
    fun consoleLineText() {
        assertEquals("PHONE SETUP: COMPLETE", phoneSetupLineText(0, texts))
        assertEquals("PHONE SETUP: 3 MISSING", phoneSetupLineText(3, texts))
    }

    /** ISSUE-DEC23.2-O272: an item's title numbers its name, a page name in the phone's language. */
    @Test
    fun itemTitleNumbersTheItemsName() {
        assertEquals("2. Microphone", sensorSetupItemTitle(2, SensorSetupItem.MICROPHONE, texts, "en"))
        assertEquals(SensorSetupItem.BATTERY_UNRESTRICTED.label, sensorSetupItemTitle(5, SensorSetupItem.BATTERY_UNRESTRICTED, texts, "en").substringAfter("5. "))
    }

    /** ISSUE-DEC23.2-O272: every item's steps are whole, with no placeholder left unfilled. */
    @Test
    fun everyItemsStepsFillTheirPlaceholders() {
        listOf("samsung", "Xiaomi", "Google").forEach { maker ->
            SensorSetupItem.entries.forEach { item ->
                val steps = sensorSetupSteps(item, Build.VERSION_CODES.VANILLA_ICE_CREAM, maker, texts, names)
                assertFalse("$maker $item: $steps", steps.contains('%') || steps.isBlank())
            }
        }
    }
}
