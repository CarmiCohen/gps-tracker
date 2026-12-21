package com.jd.core.ui

import android.app.Activity
import android.app.NotificationManager
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.jd.core.shared.SettingsName
import com.jd.core.shared.SettingsNames

/** Shared pieces of both apps' Phone Setup pages (ISSUE-DEC7.5-O210): each item's live status and its button. */

/**
 * The phone's system language, not the app's own (Android 13's per-app language): its settings pages show that one
 * (ISSUE-NOV25.22-O152).
 */
fun systemLanguage(context: Context): String {
    val locales = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
        context.getSystemService(android.app.LocaleManager::class.java).systemLocales
    else android.content.res.Resources.getSystem().configuration.locales
    return if (locales.isEmpty) "en" else locales[0].language
}

/** This phone's settings page names, renewed when the configuration (a language) changes. */
@Composable
fun rememberSettingsNames(): SettingsNames {
    val context = LocalContext.current
    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    return remember(context, configuration) { SettingsNames(systemLanguage(context)) }
}

/** What the Location button does (ISSUE-NOV29.36-O176). */
enum class LocationSetupAction { ASK_ALL_THE_TIME, APP_INFO }

/**
 * Asks for `Allow all the time`, which opens this app's Location permission page, when the app already has a location
 * grant but not that one; Android ignores the request without a first grant, and opens nothing once it is given, so
 * then the button opens App info.
 */
fun locationSetupAction(sdkInt: Int, hasLocation: Boolean, hasBackgroundLocation: Boolean): LocationSetupAction =
    if (sdkInt >= Build.VERSION_CODES.Q && hasLocation && !hasBackgroundLocation) LocationSetupAction.ASK_ALL_THE_TIME
    else LocationSetupAction.APP_INFO

/**
 * After a runtime permission request: refused with no rationale to show means Android no longer asks (refused twice, or
 * "Don't ask again"), so only App info can grant it and the button must open it, not a request that shows nothing.
 */
fun permissionNeedsAppInfo(granted: Boolean, showRationale: Boolean): Boolean = !granted && !showRationale

/** Notifications are on only with the app's switch on and none of its categories turned off (ISSUE-DEC7.5-O210). */
fun notificationsFullyOn(appEnabled: Boolean, categoryImportances: List<Int>): Boolean =
    appEnabled && categoryImportances.none { it == NotificationManager.IMPORTANCE_NONE }

/** Xiaomi's phones (Xiaomi, Redmi, POCO) run MIUI, whose own pages differ from Android's (ISSUE-DEC13.5-O237 F5). */
fun isXiaomi(manufacturer: String): Boolean = manufacturer.lowercase() in setOf("xiaomi", "redmi", "poco")

/** The App info row that lists the app's permissions: MIUI's own App info calls it 'App permissions'. */
fun appInfoPermissionsRow(manufacturer: String, names: SettingsNames): String =
    names[if (isXiaomi(manufacturer)) SettingsName.MIUI_APP_PERMISSIONS else SettingsName.PERMISSIONS]

/**
 * Both apps' Keep When Unused steps from App info, its row as Android and Samsung name it (ISSUE-DEC13.5-O237). MIUI's
 * App info has no such row: the switch is at the bottom of its 'App permissions' page, under 'Unused apps', named as
 * Android 12 names it. The page names in [names], the sentences in [texts] (ISSUE-NOV25.22-O152), as in the steps below.
 */
fun keepWhenUnusedSteps(manufacturer: String, texts: Texts, names: SettingsNames): String =
    if (isXiaomi(manufacturer)) texts.get(
        R.string.setup_keep_steps_miui,
        names[SettingsName.MIUI_APP_PERMISSIONS], names[SettingsName.MIUI_UNUSED_APPS], names[SettingsName.MIUI_REMOVE_PERMISSIONS]
    )
    else texts.get(R.string.setup_keep_steps, names[SettingsName.PAUSE_APP_ACTIVITY_IF_UNUSED], names[SettingsName.SAMSUNG_MANAGE_APP_IF_UNUSED])

/** Both apps' Battery Unrestricted steps: MIUI answers the battery request with its own battery saver choices. */
fun batterySteps(sdkInt: Int, manufacturer: String, texts: Texts, names: SettingsNames): String =
    if (isXiaomi(manufacturer)) texts.get(R.string.setup_battery_steps_miui, names[SettingsName.MIUI_NO_RESTRICTIONS])
    else batteryQuestionStep(sdkInt, texts, names) + texts.get(R.string.setup_battery_allow_step, names[SettingsName.ALLOW])

/** Both apps' Notifications steps on the app's notification page; MIUI lists the categories, each on a page of its own. */
fun notificationSteps(manufacturer: String, texts: Texts, names: SettingsNames): String =
    if (isXiaomi(manufacturer)) texts.get(
        R.string.setup_notification_steps_miui, names[SettingsName.MIUI_SHOW_NOTIFICATIONS], names[SettingsName.MIUI_NOTIFICATION_CATEGORIES]
    )
    else texts.get(R.string.setup_notification_steps, names[SettingsName.ALLOW_NOTIFICATIONS], names[SettingsName.NOTIFICATION_CATEGORIES])

/** Both apps' MIUI Autostart steps on App info. */
fun autostartSteps(texts: Texts, names: SettingsNames): String =
    texts.get(R.string.setup_autostart_steps, names[SettingsName.MIUI_AUTOSTART], names[SettingsName.MIUI_OK])

/** MIUI's own app-ops (`MIUIOP(n)` in `cmd appops get`), not part of Android's API: Autostart. */
const val MIUI_OP_AUTO_START = 10008

/** MIUI's `Show on Lock screen` (Other permissions): without it MIUI keeps the app's screens off the lock screen (ISSUE-DEC13.5-O237 F6). */
const val MIUI_OP_SHOW_WHEN_LOCKED = 10020

/** MIUI's `Display pop-up windows while running in the background`: without it MIUI drops the app's screen starts from the background. */
const val MIUI_OP_BACKGROUND_START_ACTIVITY = 10021

/** A MIUI app-op's mode: allowed, ignored (MIUI's off), or null for a mode MIUI does not use for its switches (not readable). */
fun miuiAppOpOn(mode: Int?): Boolean? = when (mode) {
    android.app.AppOpsManager.MODE_ALLOWED -> true
    android.app.AppOpsManager.MODE_IGNORED -> false
    else -> null
}

/**
 * Whether MIUI allows [op] for this app, or null where it cannot be read: Android has no public call for MIUI's
 * app-ops, so the hidden `checkOpNoThrow(int, int, String)`.
 */
fun readMiuiAppOp(context: Context, op: Int): Boolean? = miuiAppOpOn(
    runCatching {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as android.app.AppOpsManager
        android.app.AppOpsManager::class.java
            .getMethod("checkOpNoThrow", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, String::class.java)
            .invoke(appOps, op, android.os.Process.myUid(), context.packageName) as Int
    }.getOrNull()
)

/** Whether MIUI lets this app start on its own (after a reboot, its boot broadcast is dropped without it). */
fun readMiuiAutostart(context: Context): Boolean? = readMiuiAppOp(context, MIUI_OP_AUTO_START)

/**
 * Steps for one row of MIUI's 'Other permissions' page (its button opens that page); each row asks in a question.
 * Where MIUI's page cannot be opened, App info opens and the page is its row 'Other permissions'.
 */
fun miuiOtherPermissionSteps(row: SettingsName, texts: Texts, names: SettingsNames): String =
    texts.get(R.string.setup_miui_other_steps, names[SettingsName.MIUI_OTHER_PERMISSIONS], names[row], names[SettingsName.MIUI_ALWAYS_ALLOW])

/**
 * Both apps' steps for Samsung's sleeping-apps lists, from the Samsung Battery page, for the app named [appName]; One UI
 * leaves an Unrestricted app out of this list (ISSUE-NOV29.36-O178).
 */
fun samsungNeverSleepingSteps(appName: String, texts: Texts, names: SettingsNames): String = texts.get(
    R.string.setup_samsung_steps,
    names[SettingsName.SAMSUNG_NEVER_SLEEPING_APPS], appName, names[SettingsName.SAMSUNG_BACKGROUND_USAGE_LIMITS],
    names[SettingsName.SAMSUNG_ADD], names[SettingsName.SAMSUNG_SLEEPING_APPS], names[SettingsName.SAMSUNG_DEEP_SLEEPING_APPS],
    names[SettingsName.SAMSUNG_REMOVE]
)

/** Step 1 of both apps' Battery Unrestricted item: Android 16 renamed the question (ISSUE-DEC13.5-O237). */
fun batteryQuestionStep(sdkInt: Int, texts: Texts, names: SettingsNames): String = texts.get(
    R.string.setup_battery_question_step, names[if (sdkInt >= 36) SettingsName.BATTERY_QUESTION_36 else SettingsName.BATTERY_QUESTION]
)

fun readNotificationsFullyOn(context: Context): Boolean {
    val manager = NotificationManagerCompat.from(context)
    return notificationsFullyOn(manager.areNotificationsEnabled(), manager.notificationChannelsCompat.map { it.importance })
}

tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** After each return to the front, a setup page reads its status again every [LIVE_SETUP_STATUS_INTERVAL_MS] for [LIVE_SETUP_STATUS_FOLLOW_UP_MS]. */
const val LIVE_SETUP_STATUS_INTERVAL_MS = 500L
const val LIVE_SETUP_STATUS_FOLLOW_UP_MS = 5_000L

/**
 * Reads the status on each return to the front and again every [intervalMs] for [followUpMs] after it: a settings page
 * may apply its change only after the app is back (MIUI's battery saver adds the app to Android's list a moment later),
 * so a read on return alone would keep showing the old status. It stops then, so the page becomes idle (a Compose test
 * waits for that) until the next return.
 */
suspend fun <T> refreshAfterResume(lifecycle: Lifecycle, intervalMs: Long, followUpMs: Long, read: () -> T, publish: (T) -> Unit) {
    lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
        publish(read())
        var waited = 0L
        while (waited < followUpMs) {
            kotlinx.coroutines.delay(intervalMs)
            waited += intervalMs
            publish(read())
        }
    }
}

/** A live status, read again when the user comes back from a system settings page or permission dialog. */
@Composable
fun <T> rememberLiveSetupStatus(read: (Context) -> T): State<T> {
    val context = LocalContext.current
    val status = remember { mutableStateOf(read(context)) }
    val currentRead by rememberUpdatedState(read)
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner) {
        refreshAfterResume(
            lifecycleOwner.lifecycle, LIVE_SETUP_STATUS_INTERVAL_MS, LIVE_SETUP_STATUS_FOLLOW_UP_MS, { currentRead(context) }
        ) { status.value = it }
    }
    return status
}

/**
 * One item: its status (Done, Missing, or Check yourself where Android does not let the app read it), its steps, and
 * its button while the item is not done; [alwaysShowButton] for an item the user may want to change when done.
 */
@Composable
fun SetupStatusItem(
    title: String,
    granted: Boolean?,
    description: String,
    buttonText: String,
    alwaysShowButton: Boolean = false,
    onClick: () -> Unit
) {
    val (statusText, statusColor, icon) = when (granted) {
        true -> Triple(androidx.compose.ui.res.stringResource(R.string.setup_status_done), StatusGreen, Icons.Default.CheckCircle)
        false -> Triple(androidx.compose.ui.res.stringResource(R.string.setup_status_missing), BrandGold, Icons.Default.Warning)
        null -> Triple(androidx.compose.ui.res.stringResource(R.string.setup_status_check), Slate500, Icons.Default.Info)
    }
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = statusColor, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.weight(1f))
            Text(statusText, color = statusColor, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
        Text(
            text = description,
            color = Slate500,
            fontSize = 11.sp,
            lineHeight = 15.sp,
            modifier = Modifier.padding(start = 28.dp, top = 2.dp)
        )
        if (granted != true || alwaysShowButton) {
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
}
