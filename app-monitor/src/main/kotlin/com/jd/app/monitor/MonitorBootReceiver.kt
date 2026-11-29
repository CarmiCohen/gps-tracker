package com.jd.app.monitor

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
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
        val reason = if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) "App update" else "System reboot"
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

    companion object {
        /** The broadcasts after which the session starts itself; the manifest declares the same. */
        val START_ACTIONS = setOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED)

        /** Only a paired Monitor runs a session, as on the screen ([sessionCommandFor]). */
        fun startsSessionOn(action: String?, targetId: String?): Boolean =
            action in START_ACTIONS && sessionCommandFor(Pairing(targetId)) == SessionCommand.START
    }
}
