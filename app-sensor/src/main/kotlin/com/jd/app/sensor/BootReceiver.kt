package com.jd.app.sensor

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.jd.core.shared.SystemLogger

/**
 * BootReceiver: starts [SensorService] after a reboot and after an app update, both of which leave it stopped. A reboot
 * starts it before the phone's first unlock (`LOCKED_BOOT_COMPLETED`, ISSUE-DEC24.20-O313), so a phone restarted with
 * its screen locked keeps watching; the later `BOOT_COMPLETED` finds it running. An update comes as
 * `MY_PACKAGE_REPLACED` (ISSUE-NOV12.6-O92); the same permission list as the app and the service applies. These
 * broadcasts are exempt from Android 12's background start restriction; location and the microphone may still be
 * refused from the background, which the service handles with its restart notification (ISSUE-NOV8.103-O60).
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!startsSensorOn(intent.action)) return
        val reason = when (intent.action) {
            Intent.ACTION_MY_PACKAGE_REPLACED -> "App update"
            Intent.ACTION_LOCKED_BOOT_COMPLETED -> "System reboot, before the first unlock"
            else -> "System reboot"
        }
        if (hasRequiredSensorPermissions(context)) {
            SystemLogger.i("BootReceiver", "$reason detected. Permissions verified. Starting SensorService...")
            startSensorService(context)
        } else {
            SystemLogger.w("BootReceiver", "$reason detected. Critical permissions missing. Service start aborted.")
        }
    }

    companion object {
        /** The broadcasts after which the Sensor starts itself (ISSUE-NOV12.6-O92); the manifest declares the same. */
        val START_ACTIONS = setOf(
            Intent.ACTION_LOCKED_BOOT_COMPLETED,
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED
        )

        fun startsSensorOn(action: String?): Boolean = action in START_ACTIONS
    }
}
