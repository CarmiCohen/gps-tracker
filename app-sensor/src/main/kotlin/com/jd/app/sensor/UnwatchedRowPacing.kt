package com.jd.app.sensor

import com.jd.core.shared.LocationUpdate
import com.jd.core.shared.RowStatus

/**
 * Which rows go to the relay (SIMP-NOV22.8-S1, SIMP-NOV22.8-S2). While nobody looks at a Monitor (no Monitor in the
 * room, or all of them in the background), a live row reaches no eye, so only one row per [intervalMs] goes, enough for
 * the relay's last state, its silence watch and a background Monitor's alarms. Always sent: alarm rows, rows with
 * alerts held back by the cool-down, and a row whose state differs from the last row sent, so a state alarm (charger,
 * fix, microphone, sit) starts without the interval's delay. Every row is still stored in the forensic buffer.
 *
 * Rows left out while a Monitor was in the room are paced on purpose: the next row sent names the previous one
 * ([LocationUpdate.pacedFromSeq]) and the Monitor does not ask for them. Rows left out while the room was empty are
 * not named, so a Monitor that comes back fills them by backfill. While offline every row is queued as before.
 *
 * Not thread safe: the sensing loop alone calls it.
 */
class UnwatchedRowPacing(private val intervalMs: Long = UNWATCHED_ROW_INTERVAL_MS) {
    private var lastSentMs: Long? = null
    private var lastSentSeq: Long? = null
    private var lastSentState: RowState? = null
    private var hasSkipped = false
    private var hasSkippedWithoutMonitor = false

    /**
     * The row to send for [update], taken at [nowMs] (monotonic), or null when it does not go to the relay; a row that
     * goes restarts the interval and may carry [LocationUpdate.pacedFromSeq] (a copy: rows are immutable, ISSUE-DEC28.16-O364).
     */
    fun rowToSend(update: LocationUpdate, isConnected: Boolean, isMonitorInRoom: Boolean, isWatched: Boolean, nowMs: Long): LocationUpdate? {
        val state = RowState.of(update)
        val last = lastSentMs
        val send = !isConnected || isWatched || update.isCritical || update.heldBackAlerts > 0 ||
            last == null || nowMs - last >= intervalMs || state != lastSentState
        if (!send) {
            hasSkipped = true
            if (!isMonitorInRoom) hasSkippedWithoutMonitor = true
            return null
        }
        val sent = if (hasSkipped && !hasSkippedWithoutMonitor) update.copy(pacedFromSeq = lastSentSeq) else update
        lastSentMs = nowMs
        lastSentSeq = update.sequenceId
        lastSentState = state
        hasSkipped = false
        hasSkippedWithoutMonitor = false
        return sent
    }

    /** What the Monitor's state alarms read from a row. */
    private data class RowState(
        val status: RowStatus,
        val isPluggedIn: Boolean?,
        val isCharging: Boolean,
        val isNoiseDetectionOff: Boolean,
        val isSeated: Boolean
    ) {
        companion object {
            fun of(row: LocationUpdate) = RowState(row.status, row.isPluggedIn, row.isCharging, row.isNoiseDetectionOff, row.isSeated)
        }
    }

    companion object {
        /** Well inside the relay's 35 s silence limit. */
        const val UNWATCHED_ROW_INTERVAL_MS = 10_000L
    }
}
