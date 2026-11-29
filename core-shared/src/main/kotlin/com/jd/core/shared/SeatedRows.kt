package com.jd.core.shared

import java.util.concurrent.atomic.AtomicReference

/**
 * Tells the Monitor about the Sensor's sitting period on its telemetry rows (ISSUE-NOV29.4-O173): `seated` while it is
 * open, and its length once, on the first row after its end, which goes as a critical row so it is never dropped.
 * The motion thread reports ends ([onSitPeriod]); the sensing loop stamps rows ([stamp]). Times are elapsed realtime.
 */
class SeatedRows {
    private val pendingEnd = AtomicReference<SitPeriodEvent?>(null)

    fun onSitPeriod(event: SitPeriodEvent) {
        if (event.isEnd) pendingEnd.set(event)
    }

    /**
     * Stamps [update]; returns true when it carries an end. [isSeated] must be read before this runs: the sentinel reports
     * an end before its period closes, so a row that saw the period closed always finds the end here.
     */
    fun stamp(update: LocationUpdate, isSeated: Boolean, nowMs: Long): Boolean {
        val end = pendingEnd.getAndSet(null)
        update.isSeated = isSeated && end == null
        update.sitForMs = end?.let { it.atMs - it.startMs }
        update.sitAgoMs = end?.let { (nowMs - it.atMs).coerceAtLeast(0L) }
        return end != null
    }
}
