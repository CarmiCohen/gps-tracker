package com.jd.app.sensor

import com.jd.core.shared.GeofenceConfig
import com.jd.core.shared.HomeDistance
import com.jd.core.shared.HomeDistanceTracker
import com.jd.core.shared.RestMark
import com.jd.core.shared.RowStatus
import com.jd.core.shared.SentinelLogic
import com.jd.core.shared.UserText
import com.jd.core.shared.UserTextKey
import com.jd.core.shared.userText

/** One new fix as the home area reads it; [speed] is negative without one, [elapsedRealtimeNanos] the fix's monotonic time. */
data class HomeFix(val lat: Double, val lng: Double, val accuracy: Float, val speed: Float, val elapsedRealtimeNanos: Long)

/**
 * Each fix judged by the movement check and the home area (ISSUE-DEC27.16-O352 (19)): a fix off the trusted path is
 * judged before the home area, which must not see it (ISSUE-DEC26.4-O334); a held position's step by the motion felt
 * since the previous fix (ISSUE-DEC27.6-O343); no exit while the phone has been felt at rest since its last fix inside
 * (ISSUE-DEC25.6-O317); the breach as a state (ISSUE-DEC2.11-O194).
 * The sensing loop alone calls [judge]; [setArea] comes from the geofence collector, [isBreached] is read anywhere.
 */
class HomeAreaWatch {
    /** What one fix found; [events] are INFO lines for the Events, in order. */
    data class Judgment(
        val verdict: SentinelLogic.ValidationResult?,
        val breach: PendingAlarms.Alarm? = null,
        val isBreachEnded: Boolean = false,
        /** The breach state changed to this value: to be stored. */
        val breachChangedTo: Boolean? = null,
        val events: List<UserText> = emptyList()
    )

    private val movementCheck = MovementCheck()
    private var checkedFixRestMark = RestMark(samples = 0, motions = 0) // Taken at the last fix the movement check judged.
    private val exitAtRest = HomeExitAtRest()
    private val breach = HomeBreach()
    private var state = SentinelLogic.GeofenceState.UNKNOWN
    @Volatile private var area = GeofenceConfig()
    @Volatile private var isAreaChanged = false
    /** The Graphs' Distance from home points (ISSUE-NOV30.1-O180). */
    val distances = HomeDistanceTracker()

    val isBreached: Boolean get() = breach.isBreached

    /** The breach stored before a restart; called before the first fix is judged. */
    fun restore(isBreached: Boolean) = breach.restore(isBreached)

    /** The Monitor user's Home Points; the state restarts from the next fix, without a transition. */
    fun setArea(config: GeofenceConfig) {
        area = config
        isAreaChanged = true
    }

    /** Judges [fix], with the motion sentinel's [restMark] taken now. */
    fun judge(fix: HomeFix, restMark: RestMark): Judgment {
        val verdict = movementCheck.check(
            fixForMovementCheck(fix.lat, fix.lng, fix.accuracy, fix.speed, fix.elapsedRealtimeNanos),
            isPhoneAtRest = restMark.isRestSince(checkedFixRestMark)
        )
        if (verdict != null) checkedFixRestMark = restMark
        if (movementCheck.isSuspect(fix.elapsedRealtimeNanos / 1_000_000L)) return Judgment(verdict)

        if (isAreaChanged) {
            isAreaChanged = false
            state = SentinelLogic.GeofenceState.UNKNOWN
        }
        val home = area
        val events = mutableListOf<UserText>()
        val measuredZone = SentinelLogic.evaluateHomeZone(fix.lat, fix.lng, fix.accuracy, home, state)
        val judged = exitAtRest.judge(measuredZone, restMark)
        if (judged.isHoldStart) {
            events += userText(UserTextKey.OUTSIDE_AT_REST, measuredZone.distanceToCenter.toInt(), fix.accuracy.toInt())
        }
        val zone = judged.zone
        state = zone.currentState
        if (home.isActive) {
            distances.offer(HomeDistance(zone.distanceToCenter, SentinelLogic.homeBoundaryMeters(home.radiusMeters, fix.accuracy)))
        }
        val wasBreached = breach.isBreached
        val isBreachEnded = breach.onZone(zone, home.isActive)
        if (isBreachEnded) {
            events += if (home.isActive) userText(UserTextKey.HOME_AGAIN, zone.distanceToCenter.toInt())
            else UserText(UserTextKey.BREACH_ENDED_NO_HOME)
        }
        val alarm = if (zone.transition == SentinelLogic.GeofenceTransition.EXIT) {
            PendingAlarms.Alarm(
                RowStatus.GEOFENCE_BREACH,
                userText(UserTextKey.GEOFENCE_BREACH, zone.distanceToCenter.toInt(), home.radiusMeters.toInt(), fix.accuracy.toInt())
            )
        } else null
        return Judgment(
            verdict = verdict,
            breach = alarm,
            isBreachEnded = isBreachEnded,
            breachChangedTo = breach.isBreached.takeIf { it != wasBreached },
            events = events
        )
    }

    /** The home area the Info tells. */
    val currentArea: GeofenceConfig get() = area
}
