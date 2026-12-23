package com.jd.app.sensor

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.jd.core.shared.DuplicateSensorChange
import com.jd.core.shared.DuplicateSensorNotice
import com.jd.core.shared.EventLevel
import com.jd.core.shared.EventRecorder
import com.jd.core.shared.SystemLogger
import com.jd.core.shared.duplicateSensorClearedText
import com.jd.core.shared.duplicateSensorText
import com.jd.core.ui.display
import com.jd.core.ui.texts

/** The two-Sensors notification; the foreground service is 1, the restart warning 2. */
const val DUPLICATE_SENSOR_NOTIFICATION_ID = 3

/**
 * Announces a change of the two-Sensors warning (ISSUE-DEC15.4-O243): a raised one sounds once on its loud channel
 * and stays until the relay sees one phone again; a changed count updates it silently; the end removes it.
 */
fun announceDuplicateSensorChange(context: Context, eventLog: EventRecorder, change: DuplicateSensorChange) {
    val manager = context.getSystemService(NotificationManager::class.java)
    when (change) {
        is DuplicateSensorChange.Raised -> {
            eventLog.record(EventLevel.WARNING, duplicateSensorText(change.notice))
            notifyDuplicate(context, manager, change.notice)
        }
        is DuplicateSensorChange.Changed -> {
            eventLog.record(EventLevel.WARNING, duplicateSensorText(change.notice))
            notifyDuplicate(context, manager, change.notice)
        }
        is DuplicateSensorChange.Cleared -> {
            eventLog.record(EventLevel.INFO, duplicateSensorClearedText(change.sensorId))
            manager.cancel(DUPLICATE_SENSOR_NOTIFICATION_ID)
        }
        DuplicateSensorChange.None -> Unit
    }
}

private fun notifyDuplicate(context: Context, manager: NotificationManager, notice: DuplicateSensorNotice) {
    val open = PendingIntent.getActivity(
        context, DUPLICATE_SENSOR_NOTIFICATION_ID,
        Intent(context, AdminActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )
    val texts = context.texts()
    val message = duplicateSensorText(notice).display(texts)
    val notification = NotificationCompat.Builder(context, SensorApp.DUPLICATE_CHANNEL_ID)
        .setSmallIcon(android.R.drawable.stat_sys_warning)
        .setContentTitle(texts.get(R.string.sensor_duplicate_title, notice.phones, notice.sensorId))
        .setContentText(message)
        .setStyle(NotificationCompat.BigTextStyle().bigText(message))
        .setCategory(NotificationCompat.CATEGORY_ERROR)
        .setPriority(NotificationCompat.PRIORITY_HIGH)
        .setDefaults(NotificationCompat.DEFAULT_ALL)
        .setOngoing(true)
        .setOnlyAlertOnce(true) // A changed count updates it without sounding again.
        .setContentIntent(open)
        .build()
    try {
        manager.notify(DUPLICATE_SENSOR_NOTIFICATION_ID, notification)
    } catch (e: Exception) {
        SystemLogger.e("SensorService", "Two-Sensors notification failed: ${e.message}")
    }
}
