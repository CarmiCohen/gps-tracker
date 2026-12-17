package com.jd.core.ui

import android.Manifest
import com.jd.core.shared.SAMSUNG_NEVER_SLEEPING_LIST
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Clean Setup for both apps; Phone Setup for the Monitor only (the Sensor has its own page, `SensorPhoneSetup.kt`,
 * ISSUE-NOV10.8-O81).
 */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CleanSetupOverlay(
    onResetStats: () -> Unit,
    onFullInit: () -> Unit,
    onClose: () -> Unit,
    /** Null where there are no home points to clear (the Sensor), so the button is not shown (ISSUE-NOV10.8-O76). */
    onClearHomePoints: (() -> Unit)? = null,
    /** Opens the file picker to save the settings file (ISSUE-NOV10.8-O80); null hides the Settings File group. */
    onExportSettings: (() -> Unit)? = null,
    /** Opens the file picker to read a settings file, after the user confirms (ISSUE-NOV10.8-O80). */
    onImportSettings: (() -> Unit)? = null
) {
    var confirmImport by remember { mutableStateOf(false) }
    if (confirmImport && onImportSettings != null) {
        ImportSettingsDialog(
            onConfirm = {
                confirmImport = false
                onImportSettings()
            },
            onDismiss = { confirmImport = false }
        )
    }
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Slate900
    ) {
        Column(
            modifier = Modifier
                .padding(20.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            OverlayHeader(title = "MAINTENANCE & CLEAN SETUP", color = Rose500, onClose = onClose)

            if (onExportSettings != null && onImportSettings != null) {
                Spacer(Modifier.height(16.dp))
                SetupGroupHeader("SETTINGS FILE (KEEPS THE SETUP ACROSS A REINSTALL)", BrandGold)
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = onExportSettings,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Default.Share, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Export Settings to File", fontSize = 13.sp)
                }
                Spacer(Modifier.height(12.dp))
                OutlinedButton(
                    onClick = { confirmImport = true },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, tint = Color.White)
                    Spacer(Modifier.width(8.dp))
                    Text("Import Settings from File", color = Color.White, fontSize = 13.sp)
                }
            }

            Spacer(Modifier.height(16.dp))
            SetupGroupHeader("SYSTEM MAINTENANCE ACTIONS", Rose500)
            Spacer(Modifier.height(12.dp))

            if (onClearHomePoints != null) {
                Button(
                    onClick = {
                        onClearHomePoints()
                        onClose()
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Rose500)
                ) {
                    Icon(Icons.Default.Delete, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Clear Home Points & Geofence", fontSize = 13.sp)
                }
                Spacer(Modifier.height(16.dp))
            }

            Button(
                onClick = {
                    onResetStats()
                    onClose()
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Rose500)
            ) {
                Icon(Icons.Default.Refresh, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Reset Operational Statistics", fontSize = 13.sp)
            }

            Spacer(Modifier.height(16.dp))

            Button(
                onClick = {
                    onFullInit()
                    onClose()
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Rose500.copy(alpha = 0.8f))
            ) {
                Icon(Icons.Default.Warning, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Trigger Full System Re-Initialization", fontSize = 13.sp)
            }

            Spacer(Modifier.height(32.dp))
        }
    }
}

/** The Monitor's Phone Setup items, in screen order. */
enum class MonitorSetupItem {
    LOCATION, BATTERY_UNRESTRICTED, KEEP_WHEN_UNUSED, SAMSUNG_NEVER_SLEEPING, XIAOMI_AUTOSTART, NOTIFICATIONS, DND_ACCESS,
    FULL_SCREEN_INTENT, OVERLAY, XIAOMI_BACKGROUND_POPUP, XIAOMI_LOCK_SCREEN, HOME_POINTS
}

/**
 * The items this phone shows (ISSUE-NOV29.36-O177): the unused-app pause exists from Android 11, the full-screen page
 * from Android 14, the sleeping-apps lists on Samsung only; an item without an action is left out (ISSUE-NOV10.8-O76).
 * The overlay item from Android 10, where a background app first needs it to open its alarm screen (ISSUE-DEC2.3-O191).
 * On MIUI also its Autostart and the two 'Other permissions' rows the alarm screen needs (ISSUE-DEC13.5-O237 F6).
 */
fun monitorSetupItems(
    sdkInt: Int = Build.VERSION.SDK_INT,
    manufacturer: String = Build.MANUFACTURER,
    hasAppInfo: Boolean = true,
    hasSamsungBattery: Boolean = true,
    hasMap: Boolean = true,
    hasOverlay: Boolean = true,
    hasMiuiOtherPermissions: Boolean = true
): List<MonitorSetupItem> = MonitorSetupItem.entries.filter { item ->
    when (item) {
        MonitorSetupItem.KEEP_WHEN_UNUSED -> hasAppInfo && sdkInt >= Build.VERSION_CODES.R
        MonitorSetupItem.SAMSUNG_NEVER_SLEEPING -> hasSamsungBattery && manufacturer.equals("samsung", ignoreCase = true)
        MonitorSetupItem.XIAOMI_AUTOSTART -> hasAppInfo && isXiaomi(manufacturer)
        MonitorSetupItem.XIAOMI_BACKGROUND_POPUP, MonitorSetupItem.XIAOMI_LOCK_SCREEN -> hasMiuiOtherPermissions && isXiaomi(manufacturer)
        MonitorSetupItem.FULL_SCREEN_INTENT -> sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        MonitorSetupItem.OVERLAY -> hasOverlay && sdkInt >= Build.VERSION_CODES.Q
        MonitorSetupItem.HOME_POINTS -> hasMap
        else -> true
    }
}

/** What this phone grants the Monitor now (ISSUE-DEC7.5-O210); Home Points are done with at least one point. */
data class MonitorSetupStatus(
    val location: Boolean,
    val batteryUnrestricted: Boolean,
    val keptWhenUnused: Boolean,
    val notifications: Boolean,
    val dndAccess: Boolean,
    val fullScreenIntent: Boolean,
    val overlay: Boolean,
    // MIUI's own switches; null off MIUI or where MIUI does not let them be read.
    val xiaomiAutostart: Boolean?,
    val xiaomiBackgroundPopup: Boolean?,
    val xiaomiLockScreen: Boolean?
) {
    /** True or false, or null where Android does not let an app read the setting (Samsung's sleeping-apps lists). */
    fun isGranted(item: MonitorSetupItem, homePointsCount: Int): Boolean? = when (item) {
        MonitorSetupItem.LOCATION -> location
        MonitorSetupItem.BATTERY_UNRESTRICTED -> batteryUnrestricted
        MonitorSetupItem.KEEP_WHEN_UNUSED -> keptWhenUnused
        MonitorSetupItem.SAMSUNG_NEVER_SLEEPING -> null
        MonitorSetupItem.NOTIFICATIONS -> notifications
        MonitorSetupItem.DND_ACCESS -> dndAccess
        MonitorSetupItem.FULL_SCREEN_INTENT -> fullScreenIntent
        MonitorSetupItem.OVERLAY -> overlay
        MonitorSetupItem.XIAOMI_AUTOSTART -> xiaomiAutostart
        MonitorSetupItem.XIAOMI_BACKGROUND_POPUP -> xiaomiBackgroundPopup
        MonitorSetupItem.XIAOMI_LOCK_SCREEN -> xiaomiLockScreen
        MonitorSetupItem.HOME_POINTS -> homePointsCount > 0
    }
}

/**
 * The Do not disturb access steps on the list its button opens: Samsung's list has a switch on each row; Android's own
 * list (MIUI's too) opens the app's page with its switch (ISSUE-DEC13.5-O237 F6).
 */
fun dndAccessSteps(manufacturer: String): String =
    if (manufacturer.equals("samsung", ignoreCase = true)) {
        "The 'Do not disturb access' list opens:\n" +
            "1. Scroll to 'GPS Monitor'.\n" +
            "2. Turn on the switch at the end of its row, and tap 'Allow' if a question appears.\n" +
            "3. Press Back to return here."
    } else {
        "The 'Do Not Disturb access' list opens:\n" +
            "1. Scroll to 'GPS Monitor' and tap it.\n" +
            "2. Turn on the switch 'Allow Do Not Disturb', and tap 'Allow' in the question.\n" +
            "3. Press Back until you return here."
    }

/** The Appear on top steps: Samsung's 'Appear on top' list has a switch on each row; Android's own list opens the app's page. */
fun overlaySteps(manufacturer: String): String =
    if (manufacturer.equals("samsung", ignoreCase = true)) {
        "The 'Appear on top' list opens:\n" +
            "1. Scroll to 'GPS Monitor'.\n" +
            "2. Turn on the switch at the end of its row.\n" +
            "3. Press Back to return here."
    } else {
        "The 'Display over other apps' list opens:\n" +
            "1. Scroll to 'GPS Monitor' and tap it.\n" +
            "2. Turn on the switch 'Allow display over other apps'.\n" +
            "3. Press Back until you return here."
    }

/** Location is done with precise location and, from Android 10, `Allow all the time`: what the item asks for. */
fun monitorLocationDone(sdkInt: Int, precise: Boolean, background: Boolean): Boolean =
    precise && (sdkInt < Build.VERSION_CODES.Q || background)

fun readMonitorSetupStatus(context: Context): MonitorSetupStatus {
    fun granted(permission: String) = context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
    val power = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    val notifications = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    val miui = isXiaomi(Build.MANUFACTURER)
    return MonitorSetupStatus(
        location = monitorLocationDone(
            Build.VERSION.SDK_INT,
            precise = granted(Manifest.permission.ACCESS_FINE_LOCATION),
            background = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && granted(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        ),
        batteryUnrestricted = power.isIgnoringBatteryOptimizations(context.packageName),
        keptWhenUnused = Build.VERSION.SDK_INT < Build.VERSION_CODES.R || context.packageManager.isAutoRevokeWhitelisted,
        notifications = readNotificationsFullyOn(context),
        dndAccess = notifications.isNotificationPolicyAccessGranted,
        fullScreenIntent = Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE || notifications.canUseFullScreenIntent(),
        overlay = Settings.canDrawOverlays(context),
        xiaomiAutostart = if (miui) readMiuiAutostart(context) else null,
        xiaomiBackgroundPopup = if (miui) readMiuiAppOp(context, MIUI_OP_BACKGROUND_START_ACTIVITY) else null,
        xiaomiLockScreen = if (miui) readMiuiAppOp(context, MIUI_OP_SHOW_WHEN_LOCKED) else null
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhoneSetupOverlay(
    onOpenLocationSettings: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onOpenDndSettings: () -> Unit,
    onOpenFullScreenIntentSettings: () -> Unit,
    onClose: () -> Unit,
    // An item or button is shown only when its action is given, so no app shows a button that does nothing (ISSUE-NOV10.8-O76).
    homePointsCount: Int = 0,
    onOpenMap: (() -> Unit)? = null,
    onOpenAppInfo: (() -> Unit)? = null,
    onOpenSamsungBattery: (() -> Unit)? = null,
    onOpenOverlaySettings: (() -> Unit)? = null,
    onOpenMiuiOtherPermissions: (() -> Unit)? = null,
    // The live status by default; a test passes a fixed one, so it does not depend on the phone's permissions (ISSUE-DEC13.1-O234).
    readStatus: (Context) -> MonitorSetupStatus = ::readMonitorSetupStatus
) {
    val manufacturer = remember { Build.MANUFACTURER.uppercase() }
    val model = remember { Build.MODEL.uppercase() }
    val items = monitorSetupItems(
        hasAppInfo = onOpenAppInfo != null,
        hasSamsungBattery = onOpenSamsungBattery != null,
        hasMap = onOpenMap != null,
        hasOverlay = onOpenOverlaySettings != null,
        hasMiuiOtherPermissions = onOpenMiuiOtherPermissions != null
    )
    val status by rememberLiveSetupStatus(readStatus)

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Slate900
    ) {
        Column(
            modifier = Modifier
                .padding(20.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            OverlayHeader(
                title = "Phone Setup",
                color = BrandGold,
                onClose = onClose,
                fontSize = 22.sp,
                subtitle = "Detected Device: $manufacturer $model"
            )

            Spacer(Modifier.height(16.dp))

            // Each item names the exact steps on the screen its button opens (ISSUE-NOV25.25-O159).
            items.forEachIndexed { index, item ->
                if (index > 0) Spacer(Modifier.height(12.dp))
                val n = index + 1
                val granted = status.isGranted(item, homePointsCount)
                when (item) {
                    MonitorSetupItem.LOCATION -> SetupStatusItem(
                        granted = granted,
                        title = "$n. Location",
                        // All the time: the session started after a reboot records the own trail with the app closed (ISSUE-NOV29.36-O176).
                        description = "For this phone's own trail, also after a reboot while the Monitor stays closed.\n" +
                            "1. Tap the button; the 'Location permission' page opens. If App info opens instead, tap '${appInfoPermissionsRow(Build.MANUFACTURER)}', then 'Location'.\n" +
                            "2. Choose 'Allow all the time'.\n" +
                            "3. Turn on 'Use precise location'.\n" +
                            "4. Press Back until you return here.",
                        buttonText = "Allow All the Time",
                        onClick = onOpenLocationSettings
                    )
                    MonitorSetupItem.BATTERY_UNRESTRICTED -> SetupStatusItem(
                        granted = granted,
                        title = "$n. Battery Unrestricted",
                        description = "Keeps Android from putting the Monitor to sleep in the background.\n" +
                            batterySteps(Build.VERSION.SDK_INT, Build.MANUFACTURER).trimEnd(),
                        buttonText = "Allow Unrestricted",
                        onClick = onOpenBatterySettings
                    )
                    // O177: a Monitor left unopened for months would otherwise lose its permissions or be put to sleep.
                    MonitorSetupItem.KEEP_WHEN_UNUSED -> SetupStatusItem(
                        granted = granted,
                        title = "$n. Keep the Monitor When Unused",
                        description = "If the Monitor is not opened for a few months, Android would remove its permissions. On the App info page:\n" +
                            keepWhenUnusedSteps(Build.MANUFACTURER).trimEnd(),
                        buttonText = "Open App Info",
                        onClick = { onOpenAppInfo?.invoke() }
                    )
                    MonitorSetupItem.SAMSUNG_NEVER_SLEEPING -> SetupStatusItem(
                        granted = granted,
                        title = "$n. Samsung '$SAMSUNG_NEVER_SLEEPING_LIST'",
                        description = samsungNeverSleepingSteps("GPS Monitor"),
                        buttonText = "Open Samsung Battery",
                        onClick = { onOpenSamsungBattery?.invoke() }
                    )
                    MonitorSetupItem.XIAOMI_AUTOSTART -> SetupStatusItem(
                        granted = granted,
                        title = "$n. Xiaomi 'Autostart'",
                        description = "Without it MIUI does not let the Monitor start on its own: after the phone restarts, its relay link and alarms stay off until it is opened. On the App info page:\n" +
                            MIUI_AUTOSTART_STEPS,
                        buttonText = "Open App Info",
                        onClick = { onOpenAppInfo?.invoke() }
                    )
                    MonitorSetupItem.NOTIFICATIONS -> SetupStatusItem(
                        granted = granted,
                        title = "$n. Notifications",
                        description = "Shows the running session and the alarms. The 'GPS Monitor' notification page opens:\n" +
                            notificationSteps(Build.MANUFACTURER).trimEnd(),
                        buttonText = "Open Notification Settings",
                        onClick = onOpenNotificationSettings
                    )
                    MonitorSetupItem.DND_ACCESS -> SetupStatusItem(
                        granted = granted,
                        title = "$n. Do Not Disturb Access",
                        description = "Lets the siren sound in Do not disturb mode. " + dndAccessSteps(Build.MANUFACTURER),
                        buttonText = "Open Do Not Disturb Access",
                        onClick = onOpenDndSettings
                    )
                    MonitorSetupItem.FULL_SCREEN_INTENT -> SetupStatusItem(
                        granted = granted,
                        title = "$n. Full-Screen Alarms",
                        description = "Lets an alarm open its screen over the lock screen. The 'Full screen notifications' page opens:\n" +
                            "1. Turn on the switch 'Allow permission' under the GPS Monitor name.\n" +
                            "2. Press Back to return here.",
                        buttonText = "Open Full-Screen Setting",
                        onClick = onOpenFullScreenIntentSettings
                    )
                    // O191: on a phone in use, Android opens the alarm screen only for an app allowed to appear on top.
                    MonitorSetupItem.OVERLAY -> SetupStatusItem(
                        granted = granted,
                        title = "$n. Appear on Top",
                        description = "Lets an alarm open its screen while you use another app. " + overlaySteps(Build.MANUFACTURER),
                        buttonText = "Open Appear on Top",
                        onClick = { onOpenOverlaySettings?.invoke() }
                    )
                    // O237 F6: MIUI drops a background app's screen start, and keeps it off the lock screen, without its own switches.
                    MonitorSetupItem.XIAOMI_BACKGROUND_POPUP -> SetupStatusItem(
                        granted = granted,
                        title = "$n. Xiaomi Pop-Up Windows",
                        description = "MIUI lets an alarm open its screen while the Monitor runs in the background only with this switch, even with Appear on top.\n" +
                            miuiOtherPermissionSteps("Display pop-up windows while running in the background"),
                        buttonText = "Open Other Permissions",
                        onClick = { onOpenMiuiOtherPermissions?.invoke() }
                    )
                    MonitorSetupItem.XIAOMI_LOCK_SCREEN -> SetupStatusItem(
                        granted = granted,
                        title = "$n. Xiaomi Lock Screen",
                        description = "MIUI lets an alarm open its screen over the lock screen only with this switch.\n" +
                            miuiOtherPermissionSteps("Show on Lock screen"),
                        buttonText = "Open Other Permissions",
                        onClick = { onOpenMiuiOtherPermissions?.invoke() }
                    )
                    MonitorSetupItem.HOME_POINTS -> SetupStatusItem(
                        granted = granted,
                        title = "$n. Home Points & Geofence Definition",
                        description = "Define secure zones on the map; done with at least one point. Current defined home points: $homePointsCount.\n" +
                            "1. Tap the button; the map opens in home-point editing.\n" +
                            "2. Tap the map to add a point, or tap a point to remove it.\n" +
                            "3. Tap DONE when finished.",
                        buttonText = "Open Map",
                        onClick = {
                            onClose()
                            onOpenMap?.invoke()
                        },
                        alwaysShowButton = true
                    )
                }
            }

            // No siren test here: the SIREN screen has it (ISSUE-NOV25.25-O159). No Close button: Back closes the screen (ISSUE-NOV25.22-O151).
            Spacer(Modifier.height(48.dp))
        }
    }
}

/**
 * Asks before an import replaces this phone's settings and pairing (ISSUE-NOV10.8-O80). The pairing is restored too, so
 * a file imported on another phone makes it a copy of the exported one (accepted by the user, 2026-11-10).
 */
@Composable
fun ImportSettingsDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Import Settings?") },
        text = {
            Text(
                "The file's settings and pairing replace this phone's. Import only a file exported from this app; " +
                    "imported on another phone, it makes that phone a copy of this one."
            )
        },
        confirmButton = { Button(onClick = onConfirm) { Text("Choose File") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun SetupGroupHeader(title: String, color: Color) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(title, color = color, fontSize = 14.sp)
        HorizontalDivider(color = color.copy(alpha = 0.3f), thickness = 1.dp)
    }
}
