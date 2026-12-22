package com.jd.app.sensor

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationManagerCompat
import com.jd.core.shared.SensorFault
import com.jd.core.shared.SensorSetupItem
import com.jd.core.shared.SensorSetupReport
import com.jd.core.shared.SettingsName
import com.jd.core.shared.SettingsNames
import com.jd.core.ui.BrandGold
import com.jd.core.ui.appInfoPermissionsRow
import com.jd.core.ui.autostartSteps
import com.jd.core.ui.batterySteps
import com.jd.core.ui.rememberSettingsNames
import com.jd.core.ui.Texts
import com.jd.core.ui.rememberTexts
import com.jd.core.ui.isXiaomi
import com.jd.core.ui.keepWhenUnusedSteps
import com.jd.core.ui.notificationSteps
import com.jd.core.ui.readMiuiAutostart
import com.jd.core.ui.LocationSetupAction
import com.jd.core.ui.OverlayHeader
import com.jd.core.ui.SetupStatusItem
import com.jd.core.ui.Slate900
import com.jd.core.ui.findActivity
import com.jd.core.ui.locationSetupAction
import com.jd.core.ui.permissionNeedsAppInfo
import com.jd.core.ui.readNotificationsFullyOn
import com.jd.core.ui.rememberLiveSetupStatus
import com.jd.core.ui.samsungNeverSleepingSteps

/**
 * The Sensor's one-time Phone Setup (ISSUE-NOV10.8-O81, user decision 2026-11-12): only what the Sensor needs
 * ([SensorSetupItem]), for this phone maker and Android version, each item with its live status. The Monitor keeps its
 * own page (`core-ui` `PhoneSetupOverlay`): overlay, DND and full-screen intents are Monitor needs, the Sensor makes no
 * sound. What is missing here is also reported to the Monitor ([sensorSetupReport], ISSUE-NOV10.8-O83 part 2).
 *
 * This class: what this phone grants the Sensor now.
 */
internal data class SensorSetupStatus(
    val preciseLocation: Boolean,
    val backgroundLocation: Boolean,
    val microphone: Boolean,
    val notifications: Boolean,
    val batteryUnrestricted: Boolean,
    val keptWhenUnused: Boolean,
    val notificationAccess: Boolean,
    val camera: Boolean = false,
    val xiaomiAutostart: Boolean? = null
) {
    /** True or false, or null where Android does not let an app read the setting (Samsung's sleeping-apps lists). */
    fun isGranted(item: SensorSetupItem): Boolean? = when (item) {
        SensorSetupItem.PRECISE_LOCATION -> preciseLocation
        SensorSetupItem.BACKGROUND_LOCATION -> backgroundLocation
        SensorSetupItem.MICROPHONE -> microphone
        SensorSetupItem.NOTIFICATIONS -> notifications
        SensorSetupItem.BATTERY_UNRESTRICTED -> batteryUnrestricted
        SensorSetupItem.KEEP_WHEN_UNUSED -> keptWhenUnused
        SensorSetupItem.SAMSUNG_NEVER_SLEEPING -> null
        SensorSetupItem.XIAOMI_AUTOSTART -> xiaomiAutostart
        SensorSetupItem.NOTIFICATION_ACCESS -> notificationAccess
        SensorSetupItem.CAMERA -> camera
    }

    /** The items of [items] known to be missing, optional ones not counted: what the Monitor is told. */
    fun missingItems(items: List<SensorSetupItem>): List<SensorSetupItem> =
        items.filter { !it.optional && isGranted(it) == false }

    /** The number on the console's Phone Setup line. */
    fun missingCount(items: List<SensorSetupItem>): Int = missingItems(items).size
}

/**
 * What the Sensor tells the Monitor about its phone (ISSUE-NOV10.8-O83 part 2): the [missing] setup items, and what
 * the running service lacks although the setup allows it. A microphone without permission is the missing Microphone
 * item, and one switched off on the Monitor is the Monitor user's own choice: neither is a fault here. A phone without
 * a light sensor is one whatever the switch: the Monitor shows it only while its light detection is on (ISSUE-NOV22.4-O130).
 * [language] is this phone's system language, in which the Monitor quotes its settings page names (ISSUE-NOV25.22-O152).
 */
internal fun sensorSetupReport(
    missing: List<SensorSetupItem>,
    microphone: MicrophoneState,
    refused: RefusedAccess,
    behaviourRevision: Long,
    language: String,
    hasLightSensor: Boolean = true
): SensorSetupReport = SensorSetupReport(
    missing = missing,
    faults = listOfNotNull(
        SensorFault.LOCATION_NEEDS_TAP.takeIf { refused.location },
        when (microphone) {
            MicrophoneState.NEEDS_APP_OPEN -> SensorFault.MICROPHONE_NEEDS_TAP
            MicrophoneState.SILENCED -> SensorFault.MICROPHONE_SILENCED
            MicrophoneState.UNAVAILABLE -> SensorFault.MICROPHONE_UNAVAILABLE
            MicrophoneState.OFF, MicrophoneState.NO_PERMISSION, MicrophoneState.LISTENING, MicrophoneState.TURNED_OFF, MicrophoneState.CHASE_PAUSED -> null
        },
        SensorFault.NO_LIGHT_SENSOR.takeUnless { hasLightSensor },
        SensorFault.CAMERA_NEEDS_TAP.takeIf { refused.camera }
    ),
    behaviourRevision = behaviourRevision,
    language = language
)

/**
 * The items this phone shows: "all the time" exists from Android 10, the unused-app pause from Android 11, the camera
 * only where the light check uses it ([usesCameraCheck], ISSUE-DEC1.3-O187), each maker's own item only on its phones.
 */
internal fun sensorSetupItems(
    sdkInt: Int = Build.VERSION.SDK_INT,
    manufacturer: String = Build.MANUFACTURER,
    usesCameraCheck: Boolean = false
): List<SensorSetupItem> =
    SensorSetupItem.entries.filter { item ->
        when (item) {
            SensorSetupItem.BACKGROUND_LOCATION -> sdkInt >= Build.VERSION_CODES.Q
            SensorSetupItem.KEEP_WHEN_UNUSED -> sdkInt >= Build.VERSION_CODES.R
            SensorSetupItem.SAMSUNG_NEVER_SLEEPING -> manufacturer.equals("samsung", ignoreCase = true)
            SensorSetupItem.XIAOMI_AUTOSTART -> isXiaomi(manufacturer)
            SensorSetupItem.CAMERA -> usesCameraCheck
            else -> true
        }
    }

/**
 * True where the light sensor can read 0 without measuring (Samsung's second reading on the same chip) and a front
 * camera can tell darkness from saturation (ISSUE-DEC1.3-O187); the same test as [LightMonitor.usesCameraCheck].
 */
internal fun phoneUsesCameraLightCheck(context: Context): Boolean {
    val sensors = context.getSystemService(Context.SENSOR_SERVICE) as android.hardware.SensorManager
    return sensors.getDefaultSensor(android.hardware.Sensor.TYPE_LIGHT) != null &&
        sensors.getSensorList(android.hardware.Sensor.TYPE_ALL).any { it.stringType == com.jd.core.shared.SAMSUNG_LIGHT_CCT_TYPE } &&
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_FRONT)
}

/**
 * True where Android will not pause the Sensor when unused (ISSUE-DEC13.5-O237): before Android 11 nothing pauses it;
 * from 11 the user's switch is off ([autoRevokeWhitelisted]), or Android exempts the app itself because it holds
 * notification access (an enabled notification listener), and then greys out that switch.
 */
internal fun keptWhenUnused(sdkInt: Int, autoRevokeWhitelisted: Boolean, notificationAccess: Boolean): Boolean =
    sdkInt < Build.VERSION_CODES.R || autoRevokeWhitelisted || notificationAccess

internal fun readSensorSetupStatus(context: Context): SensorSetupStatus {
    fun granted(permission: String) = context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
    val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    val notificationAccess = context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)
    return SensorSetupStatus(
        preciseLocation = granted(Manifest.permission.ACCESS_FINE_LOCATION),
        backgroundLocation = hasBackgroundLocation(context),
        microphone = granted(OPTIONAL_MICROPHONE_PERMISSION),
        notifications = readNotificationsFullyOn(context),
        batteryUnrestricted = powerManager.isIgnoringBatteryOptimizations(context.packageName),
        keptWhenUnused = keptWhenUnused(
            Build.VERSION.SDK_INT,
            autoRevokeWhitelisted = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && context.packageManager.isAutoRevokeWhitelisted,
            notificationAccess = notificationAccess
        ),
        notificationAccess = notificationAccess,
        camera = granted(OPTIONAL_CAMERA_PERMISSION),
        xiaomiAutostart = if (isXiaomi(Build.MANUFACTURER)) readMiuiAutostart(context) else null
    )
}

/** The live status, read again each time the user comes back from a system settings page or permission dialog. */
@Composable
internal fun rememberSensorSetupStatus(): State<SensorSetupStatus> = rememberLiveSetupStatus(::readSensorSetupStatus)

/**
 * Each item's steps on the page its button opens, as this phone's maker and Android version name them
 * (ISSUE-NOV25.25-O159; MIUI's pages read on the Redmi Note 9, ISSUE-DEC13.5-O237 F5); the page names in the phone's
 * system language ([names], ISSUE-NOV25.22-O152), the Sensor's own sentences in English.
 */
internal fun sensorSetupSteps(item: SensorSetupItem, sdkInt: Int, manufacturer: String, texts: Texts, names: SettingsNames): String {
    val permissionsRow = appInfoPermissionsRow(manufacturer, names)
    val location = names[SettingsName.LOCATION]
    val allTheTime = names[SettingsName.ALLOW_ALL_THE_TIME]
    val whileUsing = names[SettingsName.WHILE_USING_THE_APP]
    val onlyWhileUsing = names[SettingsName.ALLOW_ONLY_WHILE_USING]
    val allow = names[SettingsName.ALLOW]
    return when (item) {
        SensorSetupItem.PRECISE_LOCATION ->
            "Tracking needs precise location. On the App info page:\n" +
                "1. Tap '$permissionsRow', then '$location'.\n" +
                "2. Choose '$allTheTime' (with '${names[SettingsName.DONT_ALLOW]}' the switch below is grey).\n" +
                "3. Turn on the switch '${names[SettingsName.USE_PRECISE_LOCATION]}'.\n" +
                "4. Press Back until you return here."
        SensorSetupItem.BACKGROUND_LOCATION ->
            "Lets a Sensor restarted after a reboot track at once, without a tap on its notification.\n" +
                "1. Tap the button; the '${names[SettingsName.LOCATION_PERMISSION_PAGE]}' page opens. If App info opens instead, tap '$permissionsRow', then '$location'.\n" +
                "2. Choose '$allTheTime'.\n" +
                "3. Press Back until you return here."
        SensorSetupItem.MICROPHONE ->
            "Used to detect noise. Without it the Sensor runs without noise detection.\n" +
                "1. Tap the button; a question opens.\n" +
                "2. Tap '$whileUsing'.\n" +
                "If Android no longer asks (refused twice), App info opens: tap '$permissionsRow', '${names[SettingsName.MICROPHONE]}', then '$onlyWhileUsing'."
        SensorSetupItem.NOTIFICATIONS ->
            "Android shows the running Sensor as a notification; after a reboot, a tap on it lets the Sensor take location and the microphone. The 'GPS Sensor' notification page opens:\n" +
                notificationSteps(manufacturer, texts, names).trimEnd()
        SensorSetupItem.BATTERY_UNRESTRICTED ->
            "Keeps Android from putting the Sensor to sleep in the background.\n" + batterySteps(sdkInt, manufacturer, texts, names).trimEnd()
        SensorSetupItem.KEEP_WHEN_UNUSED ->
            "The Sensor is rarely opened; Android would stop it after a few months. On the App info page:\n" +
                keepWhenUnusedSteps(manufacturer, texts, names) +
                "With Notification Access on (the item below), Android keeps the Sensor itself and greys out this switch; this item is then done."
        SensorSetupItem.SAMSUNG_NEVER_SLEEPING ->
            samsungNeverSleepingSteps(texts.get(com.jd.core.ui.R.string.setup_app_name_sensor), texts, names)
        SensorSetupItem.XIAOMI_AUTOSTART ->
            "Without it MIUI does not let the Sensor start on its own: after the phone restarts, it stays off until it is opened (with Notification Access on, Android keeps it ready and it starts anyway). On the App info page:\n" +
                autostartSteps(texts, names)
        SensorSetupItem.NOTIFICATION_ACCESS ->
            "Lets the Sensor tell a silent notification's vibration from a knock at the highest sensitivity settings. Only the fact that a notification vibrates is used; its content is not read.\n" +
                if (isXiaomi(manufacturer)) {
                    "1. Tap the button; the '${names[SettingsName.MIUI_DEVICE_APP_NOTIFICATIONS]}' list opens.\n" +
                        "2. Under '${names[SettingsName.MIUI_NOT_ALLOWED]}', tap 'GPS Sensor'.\n" +
                        "3. Turn on the switch '${names[SettingsName.MIUI_ALLOW_NOTIFICATION_ACCESS]}', and tap '$allow' in the question.\n" +
                        "4. Press Back until you return here."
                } else {
                    "1. Tap the button; the '${names[SettingsName.NOTIFICATION_ACCESS]}' list opens.\n" +
                        "2. Turn on the switch at the end of the 'GPS Sensor' row, and tap '$allow' if a question appears.\n" +
                        "3. Press Back to return here."
                }
        SensorSetupItem.CAMERA ->
            "This phone's light sensor reads 0 lx both in darkness and under a light too strong for it. When it does, the front camera takes one short look to tell which; no picture is kept. Without it the last light is kept, so a room going dark is not learned. Android shows a green dot while the camera looks.\n" +
                "1. Tap the button; a question opens.\n" +
                "2. Tap '$whileUsing'.\n" +
                "If Android no longer asks (refused twice), App info opens: tap '$permissionsRow', '${names[SettingsName.CAMERA]}', then '$onlyWhileUsing'."
    }
}

@Composable
internal fun SensorPhoneSetupOverlay(
    isServiceRunning: Boolean,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val status by rememberSensorSetupStatus()
    val items = remember { sensorSetupItems(usesCameraCheck = phoneUsesCameraLightCheck(context)) }
    val texts = rememberTexts()
    val names = rememberSettingsNames()

    fun open(intent: Intent) = context.startActivity(intent)
    fun appInfo() = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
    // Once Android no longer asks (refused twice), only App info can grant the permission.
    fun afterRequest(permission: String, granted: Boolean) {
        val activity = context.findActivity() ?: return
        if (permissionNeedsAppInfo(granted, ActivityCompat.shouldShowRequestPermissionRationale(activity, permission))) open(appInfo())
        else if (granted && isServiceRunning) startSensorService(context) // The service takes it on its next start command.
    }

    val microphoneLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        afterRequest(OPTIONAL_MICROPHONE_PERMISSION, granted)
    }
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        afterRequest(OPTIONAL_CAMERA_PERMISSION, granted)
    }
    val backgroundLocationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    Surface(modifier = Modifier.fillMaxSize(), color = Slate900) {
        Column(
            modifier = Modifier.padding(20.dp).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            OverlayHeader(
                title = "Sensor Phone Setup",
                color = BrandGold,
                onClose = onClose,
                fontSize = 22.sp,
                subtitle = "${Build.MANUFACTURER.uppercase()} ${Build.MODEL.uppercase()}, Android ${Build.VERSION.RELEASE}"
            )
            Spacer(Modifier.height(16.dp))

            items.forEachIndexed { index, item ->
                val number = index + 1
                val granted = status.isGranted(item)
                val steps = sensorSetupSteps(item, Build.VERSION.SDK_INT, Build.MANUFACTURER, texts, names)
                when (item) {
                    SensorSetupItem.PRECISE_LOCATION, SensorSetupItem.KEEP_WHEN_UNUSED, SensorSetupItem.XIAOMI_AUTOSTART ->
                        SetupStatusItem("$number. ${item.label}", granted, steps, "Open App Info") { open(appInfo()) }
                    SensorSetupItem.BACKGROUND_LOCATION -> SetupStatusItem("$number. ${item.label}", granted, steps, "Allow All the Time") {
                        // Android ignores the request without a first location grant: then App info.
                        val action = locationSetupAction(
                            Build.VERSION.SDK_INT,
                            hasLocation = status.preciseLocation ||
                                context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED,
                            hasBackgroundLocation = status.backgroundLocation
                        )
                        when (action) {
                            LocationSetupAction.ASK_ALL_THE_TIME -> backgroundLocationLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                            LocationSetupAction.APP_INFO -> open(appInfo())
                        }
                    }
                    SensorSetupItem.MICROPHONE -> SetupStatusItem("$number. ${item.label}", granted, steps, "Grant Microphone") {
                        microphoneLauncher.launch(OPTIONAL_MICROPHONE_PERMISSION)
                    }
                    SensorSetupItem.NOTIFICATIONS -> SetupStatusItem("$number. ${item.label}", granted, steps, "Open Notification Settings") {
                        open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                    }
                    SensorSetupItem.BATTERY_UNRESTRICTED -> SetupStatusItem("$number. ${item.label}", granted, steps, "Allow Unrestricted") {
                        @android.annotation.SuppressLint("BatteryLife") // The Sensor must run all the time.
                        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
                        open(intent)
                    }
                    SensorSetupItem.SAMSUNG_NEVER_SLEEPING -> SetupStatusItem("$number. ${item.label}", granted, steps, "Open Samsung Battery") {
                        try {
                            open(Intent("com.samsung.android.sm.ACTION_BATTERY"))
                        } catch (_: ActivityNotFoundException) { // Not a Samsung battery page: the general list.
                            open(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                        }
                    }
                    SensorSetupItem.NOTIFICATION_ACCESS -> SetupStatusItem("$number. ${item.label}", granted, steps, "Grant Notification Access") {
                        open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                    }
                    SensorSetupItem.CAMERA -> SetupStatusItem("$number. ${item.label}", granted, steps, "Grant Camera") {
                        cameraLauncher.launch(OPTIONAL_CAMERA_PERMISSION)
                    }
                }
                Spacer(Modifier.height(12.dp))
            }

            // No Close button: Back closes the screen (ISSUE-NOV25.22-O151).
            Spacer(Modifier.height(48.dp))
        }
    }
}

/** The console's Phone Setup line. */
internal fun phoneSetupLineText(missing: Int): String =
    if (missing == 0) "PHONE SETUP: COMPLETE" else "PHONE SETUP: $missing MISSING"
