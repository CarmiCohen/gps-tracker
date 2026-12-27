package com.jd.core.ui

import android.Manifest
import com.jd.core.shared.SettingsName
import com.jd.core.shared.SettingsNames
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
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
            OverlayHeader(title = stringResource(R.string.clean_title), color = Rose500, onClose = onClose)

            if (onExportSettings != null && onImportSettings != null) {
                Spacer(Modifier.height(16.dp))
                SetupGroupHeader(stringResource(R.string.clean_settings_file), BrandGold)
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = onExportSettings,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Default.Share, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.clean_export), fontSize = 13.sp)
                }
                Spacer(Modifier.height(12.dp))
                OutlinedButton(
                    onClick = { confirmImport = true },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, tint = Color.White)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.clean_import), color = Color.White, fontSize = 13.sp)
                }
            }

            Spacer(Modifier.height(16.dp))
            SetupGroupHeader(stringResource(R.string.clean_maintenance), Rose500)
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
                    Text(stringResource(R.string.clean_clear_home_points), fontSize = 13.sp)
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
                Text(stringResource(R.string.clean_reset_stats), fontSize = 13.sp)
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
                Text(stringResource(R.string.clean_full_init), fontSize = 13.sp)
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
fun dndAccessSteps(manufacturer: String, appName: String, texts: Texts, names: SettingsNames): String =
    if (manufacturer.equals("samsung", ignoreCase = true))
        texts.get(R.string.setup_dnd_steps_samsung, names[SettingsName.SAMSUNG_DND_ACCESS], names[SettingsName.ALLOW], appName)
    else texts.get(R.string.setup_dnd_steps, names[SettingsName.DND_ACCESS], names[SettingsName.ALLOW_DND], names[SettingsName.ALLOW], appName)

/** The Appear on top steps: Samsung's 'Appear on top' list has a switch on each row; Android's own list opens the app's page. */
fun overlaySteps(manufacturer: String, appName: String, texts: Texts, names: SettingsNames): String =
    if (manufacturer.equals("samsung", ignoreCase = true))
        texts.get(R.string.setup_overlay_steps_samsung, names[SettingsName.SAMSUNG_APPEAR_ON_TOP], appName)
    else texts.get(R.string.setup_overlay_steps, names[SettingsName.DISPLAY_OVER_OTHER_APPS], names[SettingsName.ALLOW_DISPLAY_OVER_OTHER_APPS], appName)

/** The app's launcher label, as Android's settings lists name it: `GPS Monitor`, or `GPS Monitor B` in copy B (ISSUE-DEC22.4-O253). */
fun appListName(context: Context): String = context.applicationInfo.loadLabel(context.packageManager).toString()

/** The Monitor's Location steps: its permission page, or App info's permissions row, and the choices on it. */
fun monitorLocationSteps(manufacturer: String, texts: Texts, names: SettingsNames): String = texts.get(
    R.string.setup_location_text,
    names[SettingsName.LOCATION_PERMISSION_PAGE], appInfoPermissionsRow(manufacturer, names), names[SettingsName.LOCATION],
    names[SettingsName.ALLOW_ALL_THE_TIME], names[SettingsName.USE_PRECISE_LOCATION]
)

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
        // ISSUE-DEC26.5-O341: judged by its effect too, as on the Sensor (O335).
        batteryUnrestricted = batteryUnrestricted(power.isIgnoringBatteryOptimizations(context.packageName), GnssBackgroundVerdict.isWithheld(context)),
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
    val texts = rememberTexts()
    val names = rememberSettingsNames()
    val context = LocalContext.current
    val appName = remember(context) { appListName(context) }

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
                title = stringResource(R.string.phone_setup_title),
                color = BrandGold,
                onClose = onClose,
                fontSize = 22.sp,
                subtitle = textResource(R.string.phone_setup_device, manufacturer, model)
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
                        title = textResource(R.string.setup_location_title, n),
                        // All the time: the session started after a reboot records the own trail with the app closed (ISSUE-NOV29.36-O176).
                        description = monitorLocationSteps(Build.MANUFACTURER, texts, names),
                        buttonText = stringResource(R.string.setup_location_button),
                        onClick = onOpenLocationSettings
                    )
                    MonitorSetupItem.BATTERY_UNRESTRICTED -> SetupStatusItem(
                        granted = granted,
                        title = textResource(R.string.setup_battery_title, n),
                        description = stringResource(R.string.setup_battery_text) + "\n" +
                            batterySteps(Build.VERSION.SDK_INT, Build.MANUFACTURER, texts, names).trimEnd(),
                        buttonText = stringResource(R.string.setup_battery_button),
                        onClick = onOpenBatterySettings
                    )
                    // O177: a Monitor left unopened for months would otherwise lose its permissions or be put to sleep.
                    MonitorSetupItem.KEEP_WHEN_UNUSED -> SetupStatusItem(
                        granted = granted,
                        title = textResource(R.string.setup_keep_title, n),
                        description = stringResource(R.string.setup_keep_text) + "\n" +
                            keepWhenUnusedSteps(Build.MANUFACTURER, texts, names).trimEnd(),
                        buttonText = stringResource(R.string.setup_open_app_info),
                        onClick = { onOpenAppInfo?.invoke() }
                    )
                    MonitorSetupItem.SAMSUNG_NEVER_SLEEPING -> SetupStatusItem(
                        granted = granted,
                        title = textResource(R.string.setup_samsung_title, n, names[SettingsName.SAMSUNG_NEVER_SLEEPING_APPS]),
                        description = samsungNeverSleepingSteps(appName, texts, names),
                        buttonText = stringResource(R.string.setup_samsung_button),
                        onClick = { onOpenSamsungBattery?.invoke() }
                    )
                    MonitorSetupItem.XIAOMI_AUTOSTART -> SetupStatusItem(
                        granted = granted,
                        title = textResource(R.string.setup_autostart_title, n, names[SettingsName.MIUI_AUTOSTART]),
                        description = stringResource(R.string.setup_autostart_text) + "\n" + autostartSteps(texts, names),
                        buttonText = stringResource(R.string.setup_open_app_info),
                        onClick = { onOpenAppInfo?.invoke() }
                    )
                    MonitorSetupItem.NOTIFICATIONS -> SetupStatusItem(
                        granted = granted,
                        title = textResource(R.string.setup_notifications_title, n),
                        description = textResource(R.string.setup_notifications_text, appName) + "\n" +
                            notificationSteps(Build.MANUFACTURER, texts, names).trimEnd(),
                        buttonText = stringResource(R.string.setup_notifications_button),
                        onClick = onOpenNotificationSettings
                    )
                    MonitorSetupItem.DND_ACCESS -> SetupStatusItem(
                        granted = granted,
                        title = textResource(R.string.setup_dnd_title, n),
                        description = stringResource(R.string.setup_dnd_text) + " " + dndAccessSteps(Build.MANUFACTURER, appName, texts, names),
                        buttonText = stringResource(R.string.setup_dnd_button),
                        onClick = onOpenDndSettings
                    )
                    MonitorSetupItem.FULL_SCREEN_INTENT -> SetupStatusItem(
                        granted = granted,
                        title = textResource(R.string.setup_full_screen_title, n),
                        description = textResource(
                            R.string.setup_full_screen_text, names[SettingsName.FULL_SCREEN_NOTIFICATIONS], names[SettingsName.ALLOW_PERMISSION], appName
                        ),
                        buttonText = stringResource(R.string.setup_full_screen_button),
                        onClick = onOpenFullScreenIntentSettings
                    )
                    // O191: on a phone in use, Android opens the alarm screen only for an app allowed to appear on top.
                    MonitorSetupItem.OVERLAY -> SetupStatusItem(
                        granted = granted,
                        title = textResource(R.string.setup_overlay_title, n),
                        description = stringResource(R.string.setup_overlay_text) + " " + overlaySteps(Build.MANUFACTURER, appName, texts, names),
                        buttonText = stringResource(R.string.setup_overlay_button),
                        onClick = { onOpenOverlaySettings?.invoke() }
                    )
                    // O237 F6: MIUI drops a background app's screen start, and keeps it off the lock screen, without its own switches.
                    MonitorSetupItem.XIAOMI_BACKGROUND_POPUP -> SetupStatusItem(
                        granted = granted,
                        title = textResource(R.string.setup_popup_title, n),
                        description = stringResource(R.string.setup_popup_text) + "\n" +
                            miuiOtherPermissionSteps(SettingsName.MIUI_POPUP_ROW, texts, names),
                        buttonText = stringResource(R.string.setup_other_permissions_button),
                        onClick = { onOpenMiuiOtherPermissions?.invoke() }
                    )
                    MonitorSetupItem.XIAOMI_LOCK_SCREEN -> SetupStatusItem(
                        granted = granted,
                        title = textResource(R.string.setup_lock_screen_title, n),
                        description = stringResource(R.string.setup_lock_screen_text) + "\n" +
                            miuiOtherPermissionSteps(SettingsName.MIUI_LOCK_SCREEN_ROW, texts, names),
                        buttonText = stringResource(R.string.setup_other_permissions_button),
                        onClick = { onOpenMiuiOtherPermissions?.invoke() }
                    )
                    MonitorSetupItem.HOME_POINTS -> SetupStatusItem(
                        granted = granted,
                        title = textResource(R.string.setup_home_points_title, n),
                        description = textResource(R.string.setup_home_points_text, homePointsCount),
                        buttonText = stringResource(R.string.setup_home_points_button),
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
        title = { Text(stringResource(R.string.import_title)) },
        text = { Text(stringResource(R.string.import_text)) },
        confirmButton = { Button(onClick = onConfirm) { Text(stringResource(R.string.import_choose_file)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

@Composable
fun SetupGroupHeader(title: String, color: Color) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(title, color = color, fontSize = 14.sp)
        HorizontalDivider(color = color.copy(alpha = 0.3f), thickness = 1.dp)
    }
}
