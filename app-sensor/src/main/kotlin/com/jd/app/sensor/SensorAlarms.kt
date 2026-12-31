package com.jd.app.sensor

import android.os.SystemClock
import com.jd.core.shared.*
import java.util.concurrent.atomic.AtomicInteger

/**
 * The alarms the detectors find on their own threads, and the loop's geofence and movement findings: each is sent by a
 * sensing tick with the current position, one per tick (SIMP-NOV8.103-S1), after one alert per kind a minute
 * (ISSUE-NOV17.10-O111). Part of [SensorService] (ISSUE-DEC27.16-O352 (19)).
 */
internal class SensorAlarms(
    private val eventLog: EventLog,
    private val behaviour: () -> SensorBehaviour,
    private val preemptLoop: () -> Unit
) {
    private val pendingAlarms = PendingAlarms()
    private val alertCoolDown = AlertCoolDown()
    // Alerts the cool-down held back since the last row, sent as tamper evidence (ISSUE-NOV25.9-O140).
    private val heldBackAlerts = AtomicInteger(0)

    /** Monotonic; starts the alarm window (ISSUE-NOV22.8-O136). */
    @Volatile var lastAlarmElapsedMs: Long? = null
        private set

    /**
     * Any thread. Every kind is sent, also one silent on the Monitor, which counts it as tamper evidence
     * (ISSUE-NOV25.9-O140); [detail]: what was measured, sent on the alarm row for the Monitor's alarm (ISSUE-DEC26.3-O332).
     */
    fun queue(status: RowStatus, logLine: UserText, detail: UserText? = null) {
        if (!alertCoolDown.tryPass(status, SystemClock.elapsedRealtime())) {
            heldBackAlerts.incrementAndGet()
            eventLog.record(EventLevel.DETAIL, userText(UserTextKey.ALERT_COOLED_DOWN, logLine, ALERT_COOL_DOWN_MS / 1000))
            return
        }
        pendingAlarms.add(PendingAlarms.Alarm(status, logLine, detail))
        preemptLoop() // Sent now, not after up to 10 s of a slow sampling interval.
    }

    /** The alerts held back since the last row. Sensing loop only. */
    fun takeHeldBack(): Int = heldBackAlerts.getAndSet(0)

    /** The one alarm the tick's row carries, the oldest waiting; the others follow on the next ticks, run at once. Sensing loop only. */
    fun takeForTick(breach: PendingAlarms.Alarm?): PendingAlarms.Alarm? {
        val alarm = pendingAlarms.takeForTick(breach)
        if (pendingAlarms.isNotEmpty()) preemptLoop()
        alarm?.let(::recordViolation)
        return alarm
    }

    /**
     * The Sensor's side of [alarm], which its tick's row carries as a critical row, sent at once and pushed by the relay:
     * the violation's only path to the Monitor (SIMP-NOV8.13-S2).
     */
    private fun recordViolation(alarm: PendingAlarms.Alarm) {
        val status = alarm.status
        val logLine = alarm.logLine
        lastAlarmElapsedMs = SystemClock.elapsedRealtime() // Every alarm restarts the alarm window (ISSUE-NOV22.8-O136).
        // The Monitor matches an alarm with its own (ISSUE-NOV23.4-O139); a silent kind is no alarm (ISSUE-NOV25.9-O140).
        if (behaviour().allows(status)) eventLog.record(EventLevel.ALARM, logLine, kind = status.code)
        else eventLog.record(EventLevel.INFO, userText(UserTextKey.INHIBITED_ON_MONITOR, logLine), kind = status.code)
    }
}
