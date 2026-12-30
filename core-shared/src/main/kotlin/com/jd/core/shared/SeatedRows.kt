package com.jd.core.shared

import java.util.concurrent.atomic.AtomicReference

/**
 * Tells the Monitor about the Sensor's sitting period on its telemetry rows (ISSUE-NOV29.4-O173): `seated` while it is
 * open, and its length once, on the first row after its end, which goes as a critical row so it is never dropped.
 * The motion thread reports sit alerts ([onSitAlert]) and ends ([onSitPeriod]); the sensing loop takes each row's [Stamp] ([take]).
 * Times are elapsed realtime.
 *
 * Only a period whose sit alert was sent reaches the rows, start to end (ISSUE-DEC1.6-O188): the Monitor raises its sit
 * alarm from `seated` too, so a period opened by a held alert (the teach page) on the rows would undo the hold.
 */
class SeatedRows {
    private val pendingEnd = AtomicReference<SitPeriodEvent?>(null)

    /**
     * Whether the sit alert that opened the current period was sent. The sentinel opens the period before the alert
     * reaches [onSitAlert], so until then a row reads the period as not sent: at worst `seated` starts one row late,
     * never a held one. Kept past the period's end until the next sit, so a row that read the period open just before
     * its end is judged by it too.
     */
    @Volatile
    private var isPeriodSent = false

    /** Each sit alert opens a period; [isHeld] when it was not sent. */
    fun onSitAlert(isHeld: Boolean) {
        isPeriodSent = !isHeld
    }

    fun onSitPeriod(event: SitPeriodEvent) {
        if (event.isEnd && isPeriodSent) pendingEnd.set(event)
    }

    /** A row's sitting fields; [hasEnd] when it carries a period's end. */
    data class Stamp(val isSeated: Boolean, val sitForMs: Long?, val sitAgoMs: Long?) {
        val hasEnd: Boolean get() = sitForMs != null
    }

    /**
     * The next row's [Stamp], taking a pending end once. [isSeated] must be read before this runs: the sentinel reports
     * an end before its period closes, so a row that saw the period closed always finds the end here.
     */
    fun take(isSeated: Boolean, nowMs: Long): Stamp {
        val end = pendingEnd.getAndSet(null)
        return Stamp(
            isSeated = isSeated && end == null && isPeriodSent,
            sitForMs = end?.let { it.atMs - it.startMs },
            sitAgoMs = end?.let { (nowMs - it.atMs).coerceAtLeast(0L) }
        )
    }
}
