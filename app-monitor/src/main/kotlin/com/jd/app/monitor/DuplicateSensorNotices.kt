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
import com.jd.core.shared.DuplicateSensorNotice
import com.jd.core.shared.EventRecorder
import com.jd.core.shared.EventLevel
import com.jd.core.shared.SystemLogger
import com.jd.core.shared.duplicateSensorMessage

/** The ID of the two-Sensors notification; the alarm is 2001, the Sensor phone warnings 2002. */
const val DUPLICATE_SENSOR_NOTIFICATION_ID = 2003

/**
 * Whether the relay's [notice] concerns the followed tracker [targetId] (ISSUE-DEC15.4-O243). The relay sends it to
 * that Sensor's room only, so this guards against a notice left over from a pairing changed meanwhile.
 */
fun isFollowedSensorNotice(notice: DuplicateSensorNotice, targetId: String?): Boolean = notice.sensorId == targetId

/**
 * Two phones joined as the followed Sensor (ISSUE-DEC15.4-O243): a WARNING event and a plain notification on the
 * setup channel, never the siren: nothing is wrong at the watched place, but the rows of two phones mix.
 */
@SuppressLint("MissingPermission")
fun announceDuplicateSensor(context: Context, eventLog: EventRecorder, notice: DuplicateSensorNotice) {
    val message = duplicateSensorMessage(notice)
    eventLog.record(EventLevel.WARNING, message)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    ) {
        SystemLogger.w("DuplicateSensor", "No notification permission: the two-Sensors warning is in the events only")
        return
    }
    val open = PendingIntent.getActivity(
        context, DUPLICATE_SENSOR_NOTIFICATION_ID, monitorOpenIntent(context),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )
    val notification = NotificationCompat.Builder(context, MonitorApp.SETUP_CHANNEL_ID)
        .setSmallIcon(android.R.drawable.stat_sys_warning)
        .setContentTitle("${notice.phones} Sensor phones use the ID '${notice.sensorId}'")
        .setContentText(message)
        .setStyle(NotificationCompat.BigTextStyle().bigText(message))
        .setCategory(NotificationCompat.CATEGORY_STATUS)
        .setAutoCancel(true)
        .setContentIntent(open)
        .build()
    NotificationManagerCompat.from(context).notify(DUPLICATE_SENSOR_NOTIFICATION_ID, notification)
}
