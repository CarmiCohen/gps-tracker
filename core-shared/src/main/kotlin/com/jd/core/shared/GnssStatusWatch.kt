package com.jd.core.shared

/**
 * A satellite status that stays silent while the chip measures satellites (ISSUE-DEC25.15-O325): the Redmi's GNSS
 * stack stopped sending the status for hours, which emptied the rows' satellites and the GPS light, and came back once
 * its callbacks were registered anew. Measurements of satellites with no status bringing any for [silentForMs] ask for
 * that; while the silence lasts, again every [retryAfterMs]. Times are monotonic; one thread calls it.
 */
class GnssStatusWatch(
    private val silentForMs: Long = 60_000L,
    private val retryAfterMs: Long = 300_000L
) {
    enum class Action { NONE, RESTART_GNSS, STATUS_BACK }

    private var silentSinceMs = -1L
    private var restartedAtMs = -1L

    /** The restarts since the status was last heard. */
    var restarts = 0
        private set

    /** A satellite status with [satelliteCount] satellites; [Action.STATUS_BACK] the first one after a restart. */
    fun onStatus(satelliteCount: Int): Action {
        if (satelliteCount <= 0) return Action.NONE
        silentSinceMs = -1L
        if (restartedAtMs < 0L) return Action.NONE
        restartedAtMs = -1L
        return Action.STATUS_BACK
    }

    /** A measurements event of [measurementCount] satellites. */
    fun onMeasurements(measurementCount: Int, nowMs: Long): Action {
        if (measurementCount < MIN_MEASURED_SATELLITES) return Action.NONE
        if (silentSinceMs < 0L) {
            silentSinceMs = nowMs
            restarts = 0
        }
        if (nowMs - silentSinceMs < silentForMs) return Action.NONE
        if (restartedAtMs >= 0L && nowMs - restartedAtMs < retryAfterMs) return Action.NONE
        restartedAtMs = nowMs
        restarts++
        return Action.RESTART_GNSS
    }

    companion object {
        /** As many as a fix needs: fewer measured satellites say nothing about the status. */
        const val MIN_MEASURED_SATELLITES = 4
    }
}
