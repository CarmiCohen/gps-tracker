package com.jd.app.monitor

import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.jd.core.shared.SystemLogger
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import kotlinx.coroutines.launch

/**
 * MonitorApp: Hardened for Revol30.1.
 * Standardizes Alert Channels (Point 164) and initializes forensic logging.
 * Supplies the Hilt worker factory, which @HiltWorker classes need to be created (ISSUE-NOV5.2-O14).
 */
@HiltAndroidApp
class MonitorApp : Application(), Configuration.Provider {

    companion object {
        /** High importance; the siren is played by [SirenPlayer], so the channel itself is silent. */
        const val ALARM_CHANNEL_ID = "monitor_alarm"
        /** Low importance, for the ongoing tracking session notification. */
        const val SESSION_CHANNEL_ID = "monitor_session"
        /** Default importance: what the Sensor phone lacks, never with the siren (ISSUE-NOV10.8-O86, user decision 2026-11-18). */
        const val SETUP_CHANNEL_ID = "monitor_sensor_setup"
        /** High importance, sound and vibration, no siren: two phones connected as the followed Sensor (ISSUE-DEC15.4-O243). */
        const val DUPLICATE_CHANNEL_ID = "monitor_duplicate_sensor"
        /** Shared by both until Nov7.2; the session service had lowered it to low importance. */
        const val LEGACY_CHANNEL_ID = "critical_violation_channel"
    }

    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var userUnlock: UserUnlock

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        super.onCreate()
        
        // Initialize SystemLogger delegate to bridge to Logcat (Point 62)
        SystemLogger.logDelegate = { level, tag, message ->
            when(level) {
                "I" -> Log.i("REV_$tag", message)
                "W" -> Log.w("REV_$tag", message)
                "E" -> Log.e("REV_$tag", message)
                else -> Log.v("REV_$tag", message)
            }
        }

        // English until the user picks another language in Setup (ISSUE-DEC22.6-O262).
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) com.jd.core.ui.applyDefaultLanguage(this)
        createMonitorNotificationChannels(this)
        // WorkManager's database and the trails are credential-protected (ISSUE-DEC27.16-O354).
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default).launch {
            userUnlock.awaitUnlocked()
            TrailPruningWorker.schedule(this@MonitorApp)
        }
    }
}

/**
 * The only definition of the Monitor channels. Calling it again recreates the same importances, so no caller can
 * lower the alarm channel, as the session service did with its own definition until Nov7.2.
 */
fun createMonitorNotificationChannels(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
    val manager = context.getSystemService(NotificationManager::class.java)
    manager.deleteNotificationChannel(MonitorApp.LEGACY_CHANNEL_ID)
    manager.createNotificationChannel(
        NotificationChannel(MonitorApp.ALARM_CHANNEL_ID, context.getString(R.string.channel_alarms), NotificationManager.IMPORTANCE_HIGH).apply {
            description = context.getString(R.string.channel_alarms_text)
            setBypassDnd(true)
            enableLights(true)
            enableVibration(false)
            setSound(null, null)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
    )
    manager.createNotificationChannel(
        NotificationChannel(MonitorApp.SESSION_CHANNEL_ID, context.getString(R.string.channel_session), NotificationManager.IMPORTANCE_LOW).apply {
            description = context.getString(R.string.channel_session_text)
        }
    )
    manager.createNotificationChannel(
        NotificationChannel(MonitorApp.SETUP_CHANNEL_ID, context.getString(R.string.channel_setup), NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = context.getString(R.string.channel_setup_text)
        }
    )
    manager.createNotificationChannel(
        NotificationChannel(MonitorApp.DUPLICATE_CHANNEL_ID, context.getString(R.string.channel_duplicate), NotificationManager.IMPORTANCE_HIGH).apply {
            description = context.getString(R.string.channel_duplicate_text)
            enableVibration(true)
        }
    )
}

/**
 * Opens the Monitor the way the launcher does: an open Monitor task comes back to the front with its screen, otherwise
 * the Monitor starts. Android's Active apps list and the session notification open the app through it (ISSUE-NOV17.14-O113).
 */
fun monitorOpenIntent(context: Context): Intent =
    Intent(context, MonitorActivity::class.java)
        .setAction(Intent.ACTION_MAIN)
        .addCategory(Intent.CATEGORY_LAUNCHER)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)

/** The ongoing tracking session notification; a tap opens the Monitor ([monitorOpenIntent]). */
fun buildSessionNotification(context: Context): Notification {
    val open = PendingIntent.getActivity(
        context, 0, monitorOpenIntent(context),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )
    return NotificationCompat.Builder(context, MonitorApp.SESSION_CHANNEL_ID)
        .setContentTitle(context.getString(R.string.session_title))
        .setContentText(context.getString(R.string.session_text))
        .setSmallIcon(android.R.drawable.ic_menu_mylocation)
        .setPriority(NotificationCompat.PRIORITY_LOW)
        .setContentIntent(open)
        .build()
}
