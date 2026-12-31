package com.jd.app.sensor

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.jd.core.shared.*
import com.jd.core.ui.texts

/**
 * The foreground service's while-in-use types and what they allow: Android 11+ gives a background service the microphone
 * only through its type, and Android 14+ refuses the location and microphone types to a service started in the background
 * (after a reboot) unless the app may use location all the time. The service runs on with the types it was allowed until a
 * notification tap or opening the Sensor app restores the rest (ISSUE-NOV8.103-O60). Main thread only.
 * Part of [SensorService] (ISSUE-DEC27.16-O352 (19)).
 */
internal class SensorAccess(
    private val service: Service,
    private val serviceStatus: SensorServiceStatus,
    private val eventLog: EventLog,
    private val acousticMonitor: AcousticMonitor,
    private val lightMonitor: LightMonitor,
    private val isChaseOn: () -> Boolean,
    /** The Monitor's `Use microphone`, or null until the stored behaviour is read (ISSUE-NOV15.2-O97). */
    private val useMicrophone: () -> Boolean?,
    private val startLocationUpdates: () -> Unit
) {
    // What the last start command obtained; the noise switch can change after it.
    private var hasForegroundStart = false
    private var isLocationRefused = false
    private var hasMicrophoneType = false
    private var hasCameraType = false

    /** The while-in-use service types a start command obtained. */
    class ForegroundStart(val hasLocation: Boolean, val hasMicrophone: Boolean, val hasCamera: Boolean)

    /** Starts the foreground service and returns which while-in-use types it holds, or null if Android allowed none. */
    fun startForeground(): ForegroundStart? {
        val pendingIntent = PendingIntent.getActivity(service, 0, Intent(service, AdminActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(service, SensorApp.CHANNEL_ID)
            .setContentTitle(service.getString(R.string.sensor_service_notification_title))
            .setContentText(service.getString(R.string.sensor_service_notification_text))
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentIntent(pendingIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return try {
                service.startForeground(1, notification)
                ForegroundStart(hasLocation = true, hasMicrophone = hasMicrophonePermission(), hasCamera = hasCameraPermission())
            } catch (e: Exception) {
                SystemLogger.e("SensorService", "Foreground service start failed: ${e.message}")
                null
            }
        }
        val location = ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        val withMicrophone = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && hasMicrophonePermission()
        val microphone = if (withMicrophone) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0
        // The camera as a second light meter (ISSUE-DEC1.3-O187), only where the light sensor needs it.
        val withCamera = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && lightMonitor.usesCameraCheck && hasCameraPermission()
        val camera = if (withCamera) ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA else 0
        for (type in foregroundTypeAttempts(Build.VERSION.SDK_INT, withMicrophone, withCamera)) {
            try {
                service.startForeground(1, notification, type)
                return ForegroundStart(
                    hasLocation = type and location != 0,
                    // Before Android 11 the microphone needs no service type.
                    hasMicrophone = if (microphone != 0) type and microphone != 0 else Build.VERSION.SDK_INT < Build.VERSION_CODES.R && hasMicrophonePermission(),
                    hasCamera = if (camera != 0) type and camera != 0 else Build.VERSION.SDK_INT < Build.VERSION_CODES.R && hasCameraPermission()
                )
            } catch (e: Exception) {
                SystemLogger.w("SensorService", "Foreground service type 0x${type.toString(16)} refused: ${e.message}")
            }
        }
        return null
    }

    /**
     * Applies what this start command obtained. Every start command re-checks, so opening the app or tapping the
     * restart notification restores what a background start was refused; a start command that is still refused posts the
     * notification again, so a tap that did not help leaves it in place.
     */
    fun applyStart(start: ForegroundStart) {
        // Requested again once location is regained, so the updates resume at once.
        if (start.hasLocation && serviceStatus.refusedAccess.value.location) startLocationUpdates()
        if (!start.hasLocation) eventLog.record(EventLevel.WARNING, UserText(UserTextKey.STARTED_WITHOUT_LOCATION))
        hasForegroundStart = true
        isLocationRefused = !start.hasLocation
        hasMicrophoneType = start.hasMicrophone
        hasCameraType = start.hasCamera
        lightMonitor.canUseCamera = start.hasCamera
        apply()
    }

    /**
     * After each start command and each change of the Monitor's `Use microphone` (ISSUE-NOV25.9-O140): the microphone is
     * refused only while it is used, so an unused microphone posts no tap-to-enable notification.
     */
    fun apply() {
        if (!hasForegroundStart) return
        val isNoiseOn = useMicrophone() ?: return // The first read of the stored behaviour applies it.
        val refused = RefusedAccess(
            location = isLocationRefused,
            microphone = isNoiseOn && !hasMicrophoneType && hasMicrophonePermission(),
            camera = lightMonitor.usesCameraCheck && !hasCameraType && hasCameraPermission()
        )
        serviceStatus.setRefusedAccess(refused)
        updateMicrophone()
        updateRestartNotification(refused)
    }

    /** Listens while the microphone is used and the foreground service holds the microphone type; closed in chase mode. */
    fun updateMicrophone() {
        val isNoiseOn = useMicrophone() == true
        when {
            isChaseOn() -> {
                acousticMonitor.stop()
                serviceStatus.setMicrophone(MicrophoneState.CHASE_PAUSED)
            }
            !isNoiseOn -> {
                acousticMonitor.stop()
                serviceStatus.setMicrophone(MicrophoneState.TURNED_OFF)
            }
            hasMicrophoneType -> acousticMonitor.start(service)
            !hasMicrophonePermission() -> {
                acousticMonitor.stop()
                serviceStatus.setMicrophone(MicrophoneState.NO_PERMISSION)
            }
            else -> {
                acousticMonitor.stop()
                serviceStatus.setMicrophone(MicrophoneState.NEEDS_APP_OPEN)
                SystemLogger.w("Acoustic", "Started in the background: Android allows the microphone only after a notification tap or opening the Sensor app")
            }
        }
    }

    /** "Tracking off" or "Noise detection off - tap to enable": the tap starts this service from a notification, which may take both. */
    private fun updateRestartNotification(refused: RefusedAccess) {
        val manager = service.getSystemService(NotificationManager::class.java)
        val texts = service.texts()
        val title = restartNotificationTitle(refused, texts) ?: return manager.cancel(RESTART_NOTIFICATION_ID)
        val restore = PendingIntent.getForegroundService(
            service, RESTART_NOTIFICATION_ID,
            Intent(service, SensorService::class.java).setAction(SensorService.ACTION_RESTORE_ACCESS),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = NotificationCompat.Builder(service, SensorApp.WARNING_CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(restartNotificationText(refused, texts))
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentIntent(restore)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        try {
            manager.notify(RESTART_NOTIFICATION_ID, notification)
        } catch (e: Exception) {
            SystemLogger.e("SensorService", "Restart notification failed: ${e.message}")
        }
    }

    /** At the service's end. */
    fun cancelRestartNotification() {
        service.getSystemService(NotificationManager::class.java).cancel(RESTART_NOTIFICATION_ID)
    }

    private fun hasMicrophonePermission(): Boolean =
        ContextCompat.checkSelfPermission(service, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun hasCameraPermission(): Boolean =
        ContextCompat.checkSelfPermission(service, OPTIONAL_CAMERA_PERMISSION) == PackageManager.PERMISSION_GRANTED

    companion object {
        private const val RESTART_NOTIFICATION_ID = 2 // The foreground service notification is 1.

        /**
         * The foreground service types to try on API 29+, most first: the full set, then without the microphone, then
         * without location; each refusal throws before anything changes. The base type, which Android never refuses,
         * keeps the service and its relay connection running. On API 34+ it is `remoteMessaging` alone: Android 15
         * forbids starting a `dataSync` service from `BOOT_COMPLETED` once `targetSdk` is 35+, and limits `dataSync` to
         * 6 hours a day (ISSUE-NOV9.1-O61). Below API 34 `remoteMessaging` does not exist, so `dataSync` stays the base.
         * The camera (ISSUE-DEC1.3-O187) is dropped first, as it only checks the light sensor.
         * The type constants are compile-time ints, inlined, so reading them below their API level is safe.
         */
        @android.annotation.SuppressLint("InlinedApi")
        internal fun foregroundTypeAttempts(sdkInt: Int, withMicrophone: Boolean, withCamera: Boolean = false): List<Int> {
            val base = if (sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) ServiceInfo.FOREGROUND_SERVICE_TYPE_REMOTE_MESSAGING
                else ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            val location = ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            val microphone = if (withMicrophone) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0
            val camera = if (withCamera) ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA else 0
            return listOf(base or location or microphone or camera, base or location or microphone, base or location, base).distinct()
        }
    }
}
