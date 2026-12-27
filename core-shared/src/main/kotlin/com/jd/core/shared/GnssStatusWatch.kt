package com.jd.core.shared

/**
 * A satellite status that stays silent while the chip measures satellites (ISSUE-DEC25.15-O325, ISSUE-DEC26.5-O335).
 * A phone may drop a status registration made while the app counts as background: MIUI's battery saver does so 60 s
 * after the app's screens leave the front, a foreground service not counting, and only while one of them is in front
 * again does a new registration take. Measurements of satellites with no status bringing any for [silentForMs] declare
 * the status lost and ask for a new registration, again every [retryAfterMs], and at once when a Sensor screen comes to
 * the front. A registration made after [backgroundSettleMs] away from the front tells whether the phone withholds the
 * status in the background ([withheldInBackground]). Silence counts only across measurements no more than [maxGapMs]
 * apart: a chip that runs in short spells (the Monitor's, ISSUE-DEC26.5-O341) starts each spell before its status.
 * Times are monotonic; one thread calls it.
 */
class GnssStatusWatch(
    private val silentForMs: Long = 60_000L,
    private val retryAfterMs: Long = 300_000L,
    private val backgroundSettleMs: Long = 90_000L,
    private val maxGapMs: Long = 10_000L
) {
    enum class Action {
        NONE,
        /** The status is lost: register anew, and tell. */
        STATUS_LOST,
        /** Still lost, or a Sensor screen came to the front: register anew. */
        RESTART_GNSS,
        /** A registration in the background to check the phone's verdict, the status being alive. */
        CHECK_BACKGROUND,
        /** The first status after a loss. */
        STATUS_BACK
    }

    private var silentSinceMs = -1L
    private var lastMeasuredMs = -1L
    private var restartedAtMs = -1L
    private var isInFront = false
    private var leftFrontAtMs = -1L
    private var registeredInBackground = false
    private var isCheckDue = false

    /** The registrations since the status was lost. */
    var restarts = 0
        private set

    /** The status is lost: measured satellites, no status. */
    var isLost = false
        private set

    /** Whether the phone withholds the status from a registration made in the background; null until one is seen. */
    var withheldInBackground: Boolean? = null
        private set

    /** A status registration made now, with a Sensor screen in front or not. */
    fun onRegistered(nowMs: Long, screenInFront: Boolean) {
        isInFront = screenInFront
        registeredInBackground = isInBackground(nowMs)
        if (registeredInBackground) isCheckDue = false
    }

    /** A Sensor screen came to the front or left it; [Action.RESTART_GNSS] when it came and the status is lost. */
    fun onScreen(inFront: Boolean, nowMs: Long): Action {
        isInFront = inFront
        if (!inFront) {
            leftFrontAtMs = nowMs
            return Action.NONE
        }
        if (!isLost) return Action.NONE
        restartedAtMs = nowMs
        restarts++
        return Action.RESTART_GNSS
    }

    /** The user may have lifted the phone's background restriction: check again once the app is in the background. */
    fun requestBackgroundCheck() {
        isCheckDue = true
    }

    /** A satellite status with [satelliteCount] satellites; [Action.STATUS_BACK] the first one after a loss. */
    fun onStatus(satelliteCount: Int): Action {
        if (satelliteCount <= 0) return Action.NONE
        silentSinceMs = -1L
        if (registeredInBackground) withheldInBackground = false
        if (!isLost) return Action.NONE
        isLost = false
        restartedAtMs = -1L
        return Action.STATUS_BACK
    }

    /** A measurements event of [measurementCount] satellites. */
    fun onMeasurements(measurementCount: Int, nowMs: Long): Action {
        if (measurementCount < MIN_MEASURED_SATELLITES) return Action.NONE
        val isSameSpell = lastMeasuredMs >= 0L && nowMs - lastMeasuredMs <= maxGapMs
        lastMeasuredMs = nowMs
        if (silentSinceMs >= 0L && !isSameSpell) silentSinceMs = nowMs
        if (silentSinceMs < 0L) {
            silentSinceMs = nowMs
            if (isCheckDue && !isLost && isInBackground(nowMs)) {
                isCheckDue = false
                return Action.CHECK_BACKGROUND
            }
        }
        if (nowMs - silentSinceMs < silentForMs) return Action.NONE
        if (!isLost) {
            isLost = true
            if (registeredInBackground) withheldInBackground = true
            restartedAtMs = nowMs
            restarts = 1
            return Action.STATUS_LOST
        }
        if (nowMs - restartedAtMs < retryAfterMs) return Action.NONE
        restartedAtMs = nowMs
        restarts++
        return Action.RESTART_GNSS
    }

    /** Away from the front long enough for the phone's background rule; never in front in this process counts. */
    private fun isInBackground(nowMs: Long): Boolean =
        !isInFront && (leftFrontAtMs < 0L || nowMs - leftFrontAtMs >= backgroundSettleMs)

    companion object {
        /** As many as a fix needs: fewer measured satellites say nothing about the status. */
        const val MIN_MEASURED_SATELLITES = 4
    }
}
