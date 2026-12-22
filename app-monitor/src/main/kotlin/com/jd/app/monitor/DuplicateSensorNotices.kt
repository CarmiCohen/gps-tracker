package com.jd.app.monitor

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.jd.core.shared.DuplicateSensorChange
import com.jd.core.shared.DuplicateSensorNotice
import com.jd.core.shared.DuplicateSensorState
import com.jd.core.shared.EventLevel
import com.jd.core.shared.EventRecorder
import com.jd.core.shared.SystemLogger
import com.jd.core.shared.duplicateSensorClearedText
import com.jd.core.shared.duplicateSensorText
import com.jd.core.ui.display
import com.jd.core.ui.texts
import javax.inject.Inject
import javax.inject.Singleton

/** The ID of the two-Sensors notification; the alarm is 2001, the Sensor phone warnings 2002. */
const val DUPLICATE_SENSOR_NOTIFICATION_ID = 2003

/** The two-Sensors warning of the followed Sensor, for the session service's notification and the map's banner. */
@Singleton
class DuplicateSensorWarning @Inject constructor() {
    val state = DuplicateSensorState()

    /**
     * Takes the relay's [notice], by the relay link or by push (ISSUE-DEC15.6-O244): the same notice by both roads is
     * announced once. When no warning is shown afterwards the notification goes too, also without a change, as after a
     * restarted process that no longer knows it posted one.
     */
    fun take(context: Context, eventLog: EventRecorder, notice: DuplicateSensorNotice): DuplicateSensorChange {
        val change = state.apply(notice)
        announceDuplicateSensorChange(context, eventLog, change)
        if (change == DuplicateSensorChange.None && state.shown.value == null) {
            NotificationManagerCompat.from(context).cancel(DUPLICATE_SENSOR_NOTIFICATION_ID)
        }
        return change
    }
}

/**
 * Whether the relay's [notice] concerns the followed tracker [targetId] (ISSUE-DEC15.4-O243). The relay sends it to
 * that Sensor's room only, so this guards against a notice left over from a pairing changed meanwhile.
 */
fun isFollowedSensorNotice(notice: DuplicateSensorNotice, targetId: String?): Boolean = notice.sensorId == targetId

/**
 * Announces a change of the two-Sensors warning (ISSUE-DEC15.4-O243): a raised one sounds once on its own loud channel,
 * never the siren (nothing is wrong at the watched place, but the rows of two phones mix), and stays until the relay
 * sees one phone again; a changed count updates it silently; the end removes it.
 */
fun announceDuplicateSensorChange(context: Context, eventLog: EventRecorder, change: DuplicateSensorChange) {
    when (change) {
        is DuplicateSensorChange.Raised -> {
            eventLog.record(EventLevel.WARNING, duplicateSensorText(change.notice))
            notifyDuplicate(context, change.notice)
        }
        is DuplicateSensorChange.Changed -> {
            eventLog.record(EventLevel.WARNING, duplicateSensorText(change.notice))
            notifyDuplicate(context, change.notice)
        }
        is DuplicateSensorChange.Cleared -> {
            eventLog.record(EventLevel.INFO, duplicateSensorClearedText(change.sensorId))
            NotificationManagerCompat.from(context).cancel(DUPLICATE_SENSOR_NOTIFICATION_ID)
        }
        DuplicateSensorChange.None -> Unit
    }
}

@SuppressLint("MissingPermission")
private fun notifyDuplicate(context: Context, notice: DuplicateSensorNotice) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    ) {
        SystemLogger.w("DuplicateSensor", "No notification permission: the two-Sensors warning is in the events and the banner only")
        return
    }
    val open = PendingIntent.getActivity(
        context, DUPLICATE_SENSOR_NOTIFICATION_ID, monitorOpenIntent(context),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )
    val message = duplicateSensorText(notice).display(context.texts())
    val notification = NotificationCompat.Builder(context, MonitorApp.DUPLICATE_CHANNEL_ID)
        .setSmallIcon(android.R.drawable.stat_sys_warning)
        .setContentTitle(context.texts().get(R.string.duplicate_title, notice.phones, notice.sensorId))
        .setContentText(message)
        .setStyle(NotificationCompat.BigTextStyle().bigText(message))
        .setCategory(NotificationCompat.CATEGORY_ERROR)
        .setPriority(NotificationCompat.PRIORITY_HIGH)
        .setDefaults(NotificationCompat.DEFAULT_ALL)
        .setOngoing(true)
        .setOnlyAlertOnce(true) // A changed count updates it without sounding again.
        .setContentIntent(open)
        .build()
    NotificationManagerCompat.from(context).notify(DUPLICATE_SENSOR_NOTIFICATION_ID, notification)
}
