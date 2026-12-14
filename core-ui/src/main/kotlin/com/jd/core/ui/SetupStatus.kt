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
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.jd.core.shared.SAMSUNG_NEVER_SLEEPING_LIST
import com.jd.core.shared.SAMSUNG_UNUSED_APP_ROW

/** Shared pieces of both apps' Phone Setup pages (ISSUE-DEC7.5-O210): each item's live status and its button. */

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

/** Step 1 of both apps' Keep When Unused item: the App info row as Android and Samsung name it (ISSUE-DEC13.5-O237). */
const val KEEP_WHEN_UNUSED_ROW_STEP =
    "1. Find the row 'Pause app activity if unused' (on Samsung '$SAMSUNG_UNUSED_APP_ROW', in the first group of rows).\n"

/** Both apps' steps for Samsung's sleeping-apps lists, from the Samsung Battery page, for the app named [appName]. */
fun samsungNeverSleepingSteps(appName: String): String =
    "Samsung puts apps to sleep on its own. Android does not let the app read these lists, so this item always shows 'Check yourself'. The Samsung Battery page opens:\n" +
        "1. Scroll down and tap 'Background usage limits'.\n" +
        "2. Tap '$SAMSUNG_NEVER_SLEEPING_LIST', then the '+' at the top of the screen.\n" +
        // ISSUE-NOV29.36-O178: One UI leaves an Unrestricted app out of this list.
        "3. Tick '$appName' in the list and tap 'Add'. If it is not listed, it is already Unrestricted (the battery item), which keeps it awake too.\n" +
        "4. Press Back, open 'Sleeping apps' and then 'Deep sleeping apps'. If '$appName' is listed, tap the three dots at the top, tap 'Remove' and select it.\n" +
        "5. Press Back until you return here."

/** Step 1 of both apps' Battery Unrestricted item: Android 16 renamed the question (ISSUE-DEC13.5-O237). */
fun batteryQuestionStep(sdkInt: Int): String {
    val question = if (sdkInt >= 36) "Stop optimizing battery usage?" else "Let app always run in background?"
    return "1. Tap the button; a question '$question' opens.\n"
}

fun readNotificationsFullyOn(context: Context): Boolean {
    val manager = NotificationManagerCompat.from(context)
    return notificationsFullyOn(manager.areNotificationsEnabled(), manager.notificationChannelsCompat.map { it.importance })
}

tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** A live status, read again each time the user comes back from a system settings page or permission dialog. */
@Composable
fun <T> rememberLiveSetupStatus(read: (Context) -> T): State<T> {
    val context = LocalContext.current
    val status = remember { mutableStateOf(read(context)) }
    val currentRead by rememberUpdatedState(read)
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) status.value = currentRead(context)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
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
        true -> Triple("Done", StatusGreen, Icons.Default.CheckCircle)
        false -> Triple("Missing", BrandGold, Icons.Default.Warning)
        null -> Triple("Check yourself", Slate500, Icons.Default.Info)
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
