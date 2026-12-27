package com.jd.app.sensor

import com.jd.core.shared.LocationUpdate
import com.jd.core.shared.SentinelLogic

/**
 * Runs [SentinelLogic.validateMovement] once per new GPS fix, against the previous fix, timed by the fixes' own clock
 * (ISSUE-NOV7.17-O42). The sensing loop sends the newest fix again on every tick (100 ms to 10 s) while fixes arrive
 * about every 5 s, so checking each tick divided the drift between two fixes by one tick and reported a phone lying
 * still as `JUMP` or `OUTLIER`.
 *
 * A fix coarser than [MOVEMENT_CHECK_MAX_ACCURACY_M], or without an accuracy, is neither judged nor kept as the
 * reference (ISSUE-NOV7.19-O43): when the GPS came back after a loss, the A15's first fix was a cell fix 3352 m off at
 * 700 m accuracy, reported as `JUMP`, and the GPS fix after it as `OUTLIER 488 m/s`, on a phone lying still.
 *
 * A jump is a filter for the home area (ISSUE-DEC26.4-O334): fixes are judged against the last trusted fix, not the
 * last fix, so a jumped fix never becomes the reference and the snap back is no second jump. The jumped fix, and the
 * fixes that hold its place after it, are suspect ([isSuspect]) until [NEW_PLACE_CONFIRM_FIXES] fixes in a row hold
 * it; then the new place is trusted. Only the fix that leaves the trusted path carries the JUMP or OUTLIER verdict.
 *
 * A held position (ISSUE-DEC27.6-O343): a GNSS chip pins its fix while its speed reads near zero, so the following
 * fixes repeat the exact coordinates and measure nothing new; when the pin lets go, the way walked meanwhile comes as one
 * step. If the phone was not at rest during the hold, the step is judged against the hold's first fix, the last
 * measured place, and its time.
 *
 * A phone felt at rest through the hold and its step (ISSUE-DEC25.6-O317): the step is the chip's estimate, drifted
 * while pinned, caught up; the phone did not move, so it is no jump and the new place is trusted. The home area is kept
 * from such a place by [HomeExitAtRest], not here.
 */
class MovementCheck {
    private var lastTimestamp: Long? = null
    private var trusted: LocationUpdate? = null
    /** The first fix of the place the following fixes repeat exactly; null while the fixes move. */
    private var holdStart: LocationUpdate? = null
    private var isDisturbedInHold = false
    /** The suspect fixes in a row that hold one new place, oldest first. */
    private val newPlace = mutableListOf<LocationUpdate>()

    /**
     * The verdict for [fix], whose [LocationUpdate.timestamp] is the fix time. Returns null when [fix] is not newer than
     * the last checked fix, because a fix sent again is not a movement, and when [fix] is too coarse to tell a movement.
     * The first usable fix has nothing to compare with. [isPhoneAtRest]: no motion felt since the previous fix.
     */
    fun check(fix: LocationUpdate, isPhoneAtRest: Boolean = true): SentinelLogic.ValidationResult? {
        lastTimestamp?.let { if (fix.timestamp <= it) return null }
        if (fix.accuracy <= 0f || fix.accuracy > MOVEMENT_CHECK_MAX_ACCURACY_M) return null
        lastTimestamp = fix.timestamp
        val reference = trusted ?: return trust(fix, SentinelLogic.ValidationResult(SentinelLogic.SentinelStatus.VALID))
        if (fix.lat == reference.lat && fix.lng == reference.lng) {
            if (holdStart == null) holdStart = reference
            isDisturbedInHold = isDisturbedInHold || !isPhoneAtRest
            return trust(fix, SentinelLogic.ValidationResult(SentinelLogic.SentinelStatus.VALID, "Held position"))
        }
        val hold = holdStart
        val isDisturbed = isDisturbedInHold || !isPhoneAtRest
        holdStart = null
        isDisturbedInHold = false
        if (hold != null && !isDisturbed) {
            return trust(fix, SentinelLogic.ValidationResult(SentinelLogic.SentinelStatus.VALID, "Held position released at rest"))
        }
        val verdict = SentinelLogic.validateMovement(hold ?: reference, fix)
        if (verdict.status == SentinelLogic.SentinelStatus.VALID) return trust(fix, verdict)

        val holdsNewPlace = newPlace.lastOrNull()
            ?.let { SentinelLogic.validateMovement(it, fix).status == SentinelLogic.SentinelStatus.VALID } == true
        if (!holdsNewPlace) {
            newPlace.clear()
            newPlace.add(fix.snapshot())
            return verdict
        }
        newPlace.add(fix.snapshot())
        if (newPlace.size >= NEW_PLACE_CONFIRM_FIXES) {
            return trust(fix, SentinelLogic.ValidationResult(SentinelLogic.SentinelStatus.VALID, "New position confirmed"))
        }
        return SentinelLogic.ValidationResult(
            SentinelLogic.SentinelStatus.VALID, "Holds the jumped position (${newPlace.size} of $NEW_PLACE_CONFIRM_FIXES)"
        )
    }

    /** Whether the fix checked at [fixTimestamp] is off the trusted path: the home area must not judge it. */
    fun isSuspect(fixTimestamp: Long): Boolean = newPlace.lastOrNull()?.timestamp == fixTimestamp

    private fun trust(fix: LocationUpdate, verdict: SentinelLogic.ValidationResult): SentinelLogic.ValidationResult {
        trusted = fix.snapshot()
        newPlace.clear()
        return verdict
    }
}

/** The fixes in a row, the jumped one included, that must hold a new place before it is trusted (ISSUE-DEC26.4-O334). */
const val NEW_PLACE_CONFIRM_FIXES = 3

/**
 * The JUMP or OUTLIER verdict a row carries as a map marker and an INFO event, never as an alarm (ISSUE-DEC26.5-O338):
 * a jump only keeps its fix from the home area; a place it holds is judged there once trusted.
 */
fun jumpMark(verdict: SentinelLogic.ValidationResult?): SentinelLogic.ValidationResult? =
    verdict?.takeIf { it.status != SentinelLogic.SentinelStatus.VALID }

/**
 * The coarsest fix that can tell a movement. Wi-Fi and GPS fixes on the A15 stay well inside it (14 m to 83 m seen);
 * cell fixes (700 m seen) do not, and their error can reach kilometres.
 */
const val MOVEMENT_CHECK_MAX_ACCURACY_M = 100f

/**
 * The fields [SentinelLogic.validateMovement] reads, timed by the fix's monotonic clock, so a wall clock change cannot
 * fake a speed; [speed] is the fix's measured speed, negative when it has none.
 */
fun fixForMovementCheck(lat: Double, lng: Double, accuracy: Float, speed: Float, elapsedRealtimeNanos: Long) =
    LocationUpdate(lat = lat, lng = lng, accuracy = accuracy, speed = speed, timestamp = elapsedRealtimeNanos / 1_000_000L)
