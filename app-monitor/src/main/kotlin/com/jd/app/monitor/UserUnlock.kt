package com.jd.app.monitor

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.UserManager
import com.jd.core.shared.SystemLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first

/**
 * Whether the phone's user has unlocked once since the boot (ISSUE-DEC27.16-O354). Before that only device-protected
 * storage exists: the session, the relay link and the alarms run, while what needs the credential-protected trails
 * database ([MonitorRepository], [OwnTrailRecorder], the trail pruning) waits here.
 */
class UserUnlock(unlockedAtStart: Boolean) {
    private val state = MutableStateFlow(unlockedAtStart)

    val isUnlocked: Boolean get() = state.value

    /** Returns at once when unlocked, otherwise at the unlock. */
    suspend fun awaitUnlocked() {
        state.first { it }
    }

    fun markUnlocked() {
        if (!state.value) SystemLogger.i("UserUnlock", "The phone was unlocked: the trails are stored again")
        state.value = true
    }

    companion object {
        /** For code and tests that run only on an unlocked phone. */
        fun unlocked(): UserUnlock = UserUnlock(true)

        /** The app's state, followed by Android's `USER_UNLOCKED` broadcast while locked. */
        fun watch(context: Context): UserUnlock {
            val app = context.applicationContext
            val users = app.getSystemService(UserManager::class.java)
            val unlock = UserUnlock(users.isUserUnlocked)
            if (unlock.isUnlocked) return unlock
            SystemLogger.i("UserUnlock", "Started before the first unlock: the trails wait for it")
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    unlock.markUnlocked()
                }
            }
            com.jd.core.ui.registerSystemReceiver(app, receiver, IntentFilter(Intent.ACTION_USER_UNLOCKED))
            // An unlock between the first check and the registration is not missed.
            if (users.isUserUnlocked) unlock.markUnlocked()
            return unlock
        }
    }
}
