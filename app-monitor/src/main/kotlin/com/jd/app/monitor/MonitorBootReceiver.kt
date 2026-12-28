package com.jd.app.monitor

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.ContextCompat
import com.jd.core.network.ForensicIdentityManager
import com.jd.core.shared.SystemLogger
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Starts [MonitorSessionService] after a reboot or an app update while the Monitor is paired (ISSUE-NOV27.30-O172), so
 * the relay link, the own trail and the after-drive question do not wait for a push or the screen. Both broadcasts may
 * start a foreground service from the background; the session's base type on API 34+ is `remoteMessaging`, which
 * Android 15 still allows from `BOOT_COMPLETED`. The location type is taken only with `Allow all the time`
 * (ISSUE-NOV29.36-O176), else the own trail waits for the app to be opened.
 * A reboot starts it at `LOCKED_BOOT_COMPLETED`, before the first unlock (ISSUE-DEC27.16-O354); the later
 * `BOOT_COMPLETED` finds it running.
 */
class MonitorBootReceiver : BroadcastReceiver() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun identityManager(): ForensicIdentityManager
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in START_ACTIONS) return
        val identityManager = EntryPointAccessors.fromApplication(context.applicationContext, Dependencies::class.java).identityManager()
        val reason = startReason(intent.action, wasForceStopped(context))
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val targetId = identityManager.targetId.first()
                if (startsSessionOn(intent.action, targetId)) {
                    SystemLogger.i("BootReceiver", "$reason while paired with $targetId: starting the session")
                    ContextCompat.startForegroundService(context, MonitorSessionService.backgroundStartIntent(context))
                } else {
                    SystemLogger.i("BootReceiver", "$reason while not paired: no session")
                }
            } catch (e: Exception) {
                SystemLogger.w("BootReceiver", "$reason: the session could not start: ${e.message}")
            } finally {
                pending.finish()
            }
        }
    }

    /** Android 15 also sends `BOOT_COMPLETED` to an app leaving the stopped state; its process start tells the two apart. */
    private fun wasForceStopped(context: Context): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM &&
            context.getSystemService(ActivityManager::class.java)
                ?.getHistoricalProcessStartReasons(1)?.firstOrNull()?.wasForceStopped() == true

    companion object {
        /** The log's name for what started the session (ISSUE-DEC2.3-O191: a force-stop was logged as a reboot). */
        fun startReason(action: String?, wasForceStopped: Boolean): String = when {
            action == Intent.ACTION_MY_PACKAGE_REPLACED -> "App update"
            // Android 15 sends both boot broadcasts to an app leaving the force-stopped state too.
            wasForceStopped -> "Start after a force-stop"
            action == Intent.ACTION_LOCKED_BOOT_COMPLETED -> "System reboot, before the first unlock"
            else -> "System reboot"
        }

        /** The broadcasts after which the session starts itself; the manifest declares the same. */
        val START_ACTIONS = setOf(Intent.ACTION_LOCKED_BOOT_COMPLETED, Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED)

        /** Only a paired Monitor runs a session, as on the screen ([sessionCommandFor]). */
        fun startsSessionOn(action: String?, targetId: String?): Boolean =
            action in START_ACTIONS && sessionCommandFor(Pairing(targetId)) == SessionCommand.START
    }
}
