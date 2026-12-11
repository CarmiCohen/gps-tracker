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
 * A graph sample carries the seat decoder's minute before its own (ISSUE-DEC9.6-O224): the decoder reports a span
 * [LiveSeatDecoder.lagMs] and its length after it began, so the minute it began in is complete only a while later.
 */
const val SEAT_GRAPH_DELAY_MS = GRAPH_SAMPLE_INTERVAL_MS

/**
 * Collects [SeatMinute]s (ISSUE-DEC1.6-O188): the live decoder's loop [observe]s its state each step, dated when the
 * decoder had settled, and each reported sit or stand-up ([onSpan]), dated when it began; each goes to the minute of
 * its time ((T - 1 min, T]). [take] at a sample time T returns the minute [SEAT_GRAPH_DELAY_MS] before it, null when no
 * model ran in it; a span reported after its minute was taken goes to the oldest minute still open.
 */
class SeatGraphTracker(private val intervalMs: Long = GRAPH_SAMPLE_INTERVAL_MS) {
    private class Bucket(var state: SeatGraphState? = null, var sits: Int = 0, var standUps: Int = 0)

    private val buckets = sortedMapOf<Long, Bucket>()
    private var takenUntilMs = Long.MIN_VALUE

    private fun bucket(atMs: Long): Bucket {
        val end = Math.floorDiv(atMs - 1, intervalMs) * intervalMs + intervalMs
        val open = if (takenUntilMs == Long.MIN_VALUE) end else maxOf(end, takenUntilMs + intervalMs)
        return buckets.getOrPut(open) { Bucket() }
    }

    @Synchronized
    fun observe(seen: SeatGraphState, atMs: Long) {
        val b = bucket(atMs)
        if (b.state.let { it == null || seen.code > it.code }) b.state = seen
    }

    @Synchronized
    fun onSpan(label: MotionLabel, startMs: Long) {
        when (label) {
            MotionLabel.SIT -> bucket(startMs).sits++
            MotionLabel.STAND_UP -> bucket(startMs).standUps++
            else -> Unit
        }
    }

    /** The minute ending [SEAT_GRAPH_DELAY_MS] before the sample time [sampleMs]; older minutes are dropped. */
    @Synchronized
    fun take(sampleMs: Long): SeatMinute? {
        val end = sampleMs - SEAT_GRAPH_DELAY_MS
        val b = buckets[end]
        buckets.headMap(end + 1).clear()
        takenUntilMs = maxOf(takenUntilMs, end)
        return b?.state?.let { SeatMinute(it, b.sits, b.standUps) }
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
