package com.jd.app.sensor

/**
 * Which rows go to the relay (SIMP-NOV22.8-S1). While the relay says no Monitor is in the room, a live row reaches
 * nobody, so only one row per [intervalMs] goes, enough for the relay's last state and its silence watch; alarm rows
 * always go. Every row is still stored in the forensic buffer, and a Monitor that comes back fills the holes by
 * backfill. While offline every row is queued as before: the viewer status is unknown then.
 *
 * Not thread safe: the sensing loop alone calls it.
 */
class UnwatchedRowPacing(private val intervalMs: Long = UNWATCHED_ROW_INTERVAL_MS) {
    private var lastSentMs: Long? = null

    /** Whether the row taken at [nowMs] (monotonic) goes to the relay; a row that goes restarts the interval. */
    fun shouldSend(isConnected: Boolean, isWatched: Boolean, isCritical: Boolean, nowMs: Long): Boolean {
        val last = lastSentMs
        val send = !isConnected || isWatched || isCritical || last == null || nowMs - last >= intervalMs
        if (send) lastSentMs = nowMs
        return send
    }

    companion object {
        /** Well inside the relay's 35 s silence limit. */
        const val UNWATCHED_ROW_INTERVAL_MS = 10_000L
    }
}
