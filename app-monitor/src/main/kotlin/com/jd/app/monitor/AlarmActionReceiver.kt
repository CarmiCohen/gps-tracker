package com.jd.app.monitor

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

/** The alarm notification's Silence and Acknowledge buttons (ISSUE-DEC27.6-O344), the same as the alarm screen's. */
class AlarmActionReceiver : BroadcastReceiver() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Deps {
        fun alarmEngine(): MonitorAlarmEngine
    }

    override fun onReceive(context: Context, intent: Intent) {
        val engine = EntryPointAccessors.fromApplication(context.applicationContext, Deps::class.java).alarmEngine()
        runAlarmNotificationAction(AlarmNotificationAction.of(intent.action), silence = engine::silence, acknowledge = engine::acknowledge)
    }
}

/** Routes a notification button to the engine; an unknown action does nothing. */
fun runAlarmNotificationAction(action: AlarmNotificationAction?, silence: () -> Unit, acknowledge: () -> Unit) {
    when (action) {
        AlarmNotificationAction.SILENCE -> silence()
        AlarmNotificationAction.ACKNOWLEDGE -> acknowledge()
        null -> Unit
    }
}
