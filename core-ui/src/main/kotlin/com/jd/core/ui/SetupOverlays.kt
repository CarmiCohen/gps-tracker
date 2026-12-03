package com.jd.core.ui

import android.os.Build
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
import androidx.compose.ui.text.font.FontWeight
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
    LOCATION, BATTERY_UNRESTRICTED, KEEP_WHEN_UNUSED, SAMSUNG_NEVER_SLEEPING, NOTIFICATIONS, DND_ACCESS,
    FULL_SCREEN_INTENT, OVERLAY, HOME_POINTS
}

/**
 * The items this phone shows (ISSUE-NOV29.36-O177): the unused-app pause exists from Android 11, the full-screen page
 * from Android 14, the sleeping-apps lists on Samsung only; an item without an action is left out (ISSUE-NOV10.8-O76).
 * The overlay item from Android 10, where a background app first needs it to open its alarm screen (ISSUE-DEC2.3-O191).
 */
fun monitorSetupItems(
    sdkInt: Int = Build.VERSION.SDK_INT,
    manufacturer: String = Build.MANUFACTURER,
    hasAppInfo: Boolean = true,
    hasSamsungBattery: Boolean = true,
    hasMap: Boolean = true,
    hasOverlay: Boolean = true
): List<MonitorSetupItem> = MonitorSetupItem.entries.filter { item ->
    when (item) {
        MonitorSetupItem.KEEP_WHEN_UNUSED -> hasAppInfo && sdkInt >= Build.VERSION_CODES.R
        MonitorSetupItem.SAMSUNG_NEVER_SLEEPING -> hasSamsungBattery && manufacturer.equals("samsung", ignoreCase = true)
        MonitorSetupItem.FULL_SCREEN_INTENT -> sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        MonitorSetupItem.OVERLAY -> hasOverlay && sdkInt >= Build.VERSION_CODES.Q
        MonitorSetupItem.HOME_POINTS -> hasMap
        else -> true
    }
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
    onOpenOverlaySettings: (() -> Unit)? = null
) {
    val manufacturer = remember { Build.MANUFACTURER.uppercase() }
    val model = remember { Build.MODEL.uppercase() }
    val items = monitorSetupItems(
        hasAppInfo = onOpenAppInfo != null,
        hasSamsungBattery = onOpenSamsungBattery != null,
        hasMap = onOpenMap != null,
        hasOverlay = onOpenOverlaySettings != null
    )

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
                when (item) {
                    MonitorSetupItem.LOCATION -> SetupGuideSection(
                        title = "$n. Location",
                        // All the time: the session started after a reboot records the own trail with the app closed (ISSUE-NOV29.36-O176).
                        description = "For this phone's own trail, also after a reboot while the Monitor stays closed.\n" +
                            "1. Tap the button; the 'Location permission' page opens. If App info opens instead, tap 'Permissions', then 'Location'.\n" +
                            "2. Choose 'Allow all the time'.\n" +
                            "3. Turn on 'Use precise location'.\n" +
                            "4. Press Back until you return here.",
                        buttonText = "Allow All the Time",
                        onClick = onOpenLocationSettings,
                        icon = Icons.Default.Info
                    )
                    MonitorSetupItem.BATTERY_UNRESTRICTED -> SetupGuideSection(
                        title = "$n. Battery Unrestricted",
                        description = "Keeps Android from putting the Monitor to sleep in the background.\n" +
                            "1. Tap the button. If a dialog opens, tap 'Allow'. No dialog means it is already allowed.\n" +
                            "2. To check, open Settings, 'Apps', 'GPS Monitor', tap 'Battery' and look for 'Unrestricted'.",
                        buttonText = "Allow Unrestricted",
                        onClick = onOpenBatterySettings,
                        icon = Icons.Default.Settings
                    )
                    // O177: a Monitor left unopened for months would otherwise lose its permissions or be put to sleep.
                    MonitorSetupItem.KEEP_WHEN_UNUSED -> SetupGuideSection(
                        title = "$n. Keep the Monitor When Unused",
                        description = "If the Monitor is not opened for a few months, Android would remove its permissions. On the App info page:\n" +
                            "1. Find the row 'Pause app activity if unused'. On Samsung it is the row whose second line reads 'Remove permissions if app is unused', in the first group of rows.\n" +
                            "2. Turn its switch off.\n" +
                            "3. Press Back to return here.",
                        buttonText = "Open App Info",
                        onClick = { onOpenAppInfo?.invoke() },
                        icon = Icons.Default.Refresh
                    )
                    MonitorSetupItem.SAMSUNG_NEVER_SLEEPING -> SetupGuideSection(
                        title = "$n. Samsung 'Never sleeping apps'",
                        description = "Samsung puts apps to sleep on its own. The Samsung Battery page opens:\n" +
                            "1. Scroll down and tap 'Background usage limits'.\n" +
                            "2. Tap 'Never sleeping apps', then the '+' at the top of the screen.\n" +
                            // ISSUE-NOV29.36-O178: One UI leaves an Unrestricted app out of this list.
                            "3. Tick 'GPS Monitor' in the list and tap 'Add'. If it is not listed, it is already Unrestricted (the battery item), which keeps it awake too.\n" +
                            "4. Press Back, open 'Sleeping apps' and then 'Deep sleeping apps'. If 'GPS Monitor' is listed, tap the three dots at the top, tap 'Remove' and select it.\n" +
                            "5. Press Back until you return here.",
                        buttonText = "Open Samsung Battery",
                        onClick = { onOpenSamsungBattery?.invoke() },
                        icon = Icons.Default.Settings
                    )
                    MonitorSetupItem.NOTIFICATIONS -> SetupGuideSection(
                        title = "$n. Notifications",
                        description = "Shows the running session and the alarms. The 'GPS Monitor' notification page opens:\n" +
                            "1. Turn on the top switch 'Allow notifications'.\n" +
                            "2. Scroll to the bottom and tap 'Notification categories'; turn on every switch listed.\n" +
                            "3. Press Back until you return here.",
                        buttonText = "Open Notification Settings",
                        onClick = onOpenNotificationSettings,
                        icon = Icons.Default.Notifications
                    )
                    MonitorSetupItem.DND_ACCESS -> SetupGuideSection(
                        title = "$n. Do Not Disturb Access",
                        description = "Lets the siren sound in Do not disturb mode. The 'Do not disturb access' list opens:\n" +
                            "1. Scroll to 'GPS Monitor'.\n" +
                            "2. Turn on the switch at the end of its row, and tap 'Allow' if a question appears.\n" +
                            "3. Press Back to return here.",
                        buttonText = "Open Do Not Disturb Access",
                        onClick = onOpenDndSettings,
                        icon = Icons.Default.Star
                    )
                    MonitorSetupItem.FULL_SCREEN_INTENT -> SetupGuideSection(
                        title = "$n. Full-Screen Alarms",
                        description = "Lets an alarm open its screen over the lock screen. The 'Full screen notifications' page opens:\n" +
                            "1. Turn on the switch 'Allow permission' under the GPS Monitor name.\n" +
                            "2. Press Back to return here.",
                        buttonText = "Open Full-Screen Setting",
                        onClick = onOpenFullScreenIntentSettings,
                        icon = Icons.Default.Lock
                    )
                    // O191: on a phone in use, Android opens the alarm screen only for an app allowed to appear on top.
                    MonitorSetupItem.OVERLAY -> SetupGuideSection(
                        title = "$n. Appear on Top",
                        description = "Lets an alarm open its screen while you use another app. The 'Appear on top' page opens (on some phones 'Display over other apps'):\n" +
                            "1. Turn on the switch for GPS Monitor.\n" +
                            "2. Press Back to return here.",
                        buttonText = "Open Appear on Top",
                        onClick = { onOpenOverlaySettings?.invoke() },
                        icon = Icons.Default.Warning
                    )
                    MonitorSetupItem.HOME_POINTS -> SetupGuideSection(
                        title = "$n. Home Points & Geofence Definition",
                        description = "Define secure zones on the map. Current defined home points: $homePointsCount.\n" +
                            "1. Tap the button; the map opens in home-point editing.\n" +
                            "2. Tap the map to add a point, or tap a point to remove it.\n" +
                            "3. Tap DONE when finished.",
                        buttonText = "Open Map",
                        onClick = {
                            onClose()
                            onOpenMap?.invoke()
                        },
                        icon = Icons.Default.LocationOn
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

@Composable
fun SetupGuideSection(
    title: String,
    description: String,
    buttonText: String,
    onClick: () -> Unit,
    icon: androidx.compose.ui.graphics.vector.ImageVector
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = BrandGold, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        }
        Text(
            text = description,
            color = Slate500,
            fontSize = 11.sp,
            lineHeight = 15.sp,
            modifier = Modifier.padding(start = 28.dp, top = 2.dp)
        )
        Spacer(Modifier.height(6.dp))
        Button(
            onClick = onClick,
            modifier = Modifier.padding(start = 28.dp).heightIn(min = 32.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
        ) {
            Text(buttonText, fontSize = 11.sp)
        }
    }
}
