package com.jd.core.shared

/**
 * One minute of the Graphs' Sitting panel (ISSUE-NOV30.1-O180): the seat's state, the sits that began and ended, and
 * the peak breathing band across the gravity of the minute's stillness windows.
 */
data class SitMinute(val state: SitGraphState, val starts: Int, val ends: Int, val breathAcrossPeakMg: Double?)

/** A minute's seat, in rising order of activity: a graph point spanning several minutes shows the highest. */
enum class SitGraphState(val code: Int) { EMPTY(0), UNCONFIRMED(1), CONFIRMED(2), MOVING(3) }

/**
 * Collects [SitMinute]s (ISSUE-NOV30.1-O180): the motion sensor thread reports the sitting period after each sample
 * ([onSeated]), its confirmation and each stillness window; the minute's sampler [take]s the minute. A minute is
 * [SitGraphState.MOVING] when one of its windows was a movement, else the highest seat state it saw.
 */
class SitGraphTracker {
    private var isSeated = false
    private var isConfirmed = false
    private var minuteState = SitGraphState.EMPTY
    private var starts = 0
    private var ends = 0
    private var breathPeak: Double? = null
    private var isMoving = false

    @Synchronized
    fun onSeated(seated: Boolean) {
        if (seated == isSeated) return
        isSeated = seated
        if (seated) {
            starts++
            isConfirmed = false
        } else {
            ends++
        }
        raise(current())
    }

    @Synchronized
    fun onConfirmed() {
        isConfirmed = true
        raise(current())
    }

    @Synchronized
    fun onWindow(window: StillnessMeter.Window) {
        breathPeak = maxOf(breathPeak ?: window.breathAcrossMg, window.breathAcrossMg)
        if (window.isMovement) isMoving = true
    }

    /** The minute since the last take; starts the next with the seat as it is now. */
    @Synchronized
    fun take(): SitMinute {
        val minute = SitMinute(if (isMoving) SitGraphState.MOVING else minuteState, starts, ends, breathPeak)
        minuteState = current()
        starts = 0
        ends = 0
        breathPeak = null
        isMoving = false
        return minute
    }

    private fun current(): SitGraphState = when {
        !isSeated -> SitGraphState.EMPTY
        isConfirmed -> SitGraphState.CONFIRMED
        else -> SitGraphState.UNCONFIRMED
    }

    private fun raise(state: SitGraphState) {
        if (state.code > minuteState.code) minuteState = state
    }
}

/**
 * The seat decoder's state for the Graphs (ISSUE-DEC1.6-O188), in rising order: a point spanning several minutes shows
 * the highest, so a known state beats unknown, a used seat beats an empty one, and a moved phone shows.
 */
enum class SeatGraphState(val code: Int) {
    UNKNOWN(0), EMPTY(1), OCCUPIED(2), MOVED(3);

    companion object {
        fun of(paused: Boolean, occupied: Boolean?): SeatGraphState = when {
            paused -> MOVED
            occupied == true -> OCCUPIED
            occupied == false -> EMPTY
            else -> UNKNOWN
        }
    }
}

/** One minute of the seat decoder for the Graphs' Sitting panel (ISSUE-DEC1.6-O188). */
data class SeatMinute(val state: SeatGraphState, val sits: Int, val standUps: Int)

/**
 * Collects [SeatMinute]s (ISSUE-DEC1.6-O188): the live decoder's loop [observe]s its state each step and each reported
 * sit or stand-up ([onSpan]); [take] returns the minute, null when no model ran in it.
 */
class SeatGraphTracker {
    private var state: SeatGraphState? = null
    private var sits = 0
    private var standUps = 0

    @Synchronized
    fun observe(seen: SeatGraphState) {
        if (state.let { it == null || seen.code > it.code }) state = seen
    }

    @Synchronized
    fun onSpan(label: MotionLabel) {
        when (label) {
            MotionLabel.SIT -> sits++
            MotionLabel.STAND_UP -> standUps++
            else -> Unit
        }
    }

    @Synchronized
    fun take(): SeatMinute? {
        val minute = state?.let { SeatMinute(it, sits, standUps) }
        state = null
        sits = 0
        standUps = 0
        return minute
    }
}

/** A minute's farthest fix from the nearest home point and the breach limit at that fix (ISSUE-NOV30.1-O180). */
data class HomeDistance(val distanceM: Double, val limitM: Double)

/** The farthest [HomeDistance] offered since the last [take], so a short breach between two samples is not lost. */
class HomeDistanceTracker {
    private var farthest: HomeDistance? = null

    @Synchronized
    fun offer(distance: HomeDistance) {
        if (farthest.let { it == null || distance.distanceM > it.distanceM }) farthest = distance
    }

    @Synchronized
    fun take(): HomeDistance? = farthest.also { farthest = null }
}
