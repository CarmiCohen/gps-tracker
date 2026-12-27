package com.jd.app.sensor

import com.jd.core.shared.RestMark
import com.jd.core.shared.SentinelLogic.GeofenceResult
import com.jd.core.shared.SentinelLogic.GeofenceState
import com.jd.core.shared.SentinelLogic.GeofenceTransition

/**
 * Holds back a home-area exit while the phone has been felt at rest since its last fix inside (ISSUE-DEC25.6-O317):
 * a vehicle that leaves moves the phone, so an outside fix with no motion at all is a GPS fault, also one whose wrong
 * place held long enough to be trusted. While held, the state stays inside, so the first outside fix after a motion
 * exits at once. Without accelerometer samples nothing is held.
 */
class HomeExitAtRest {
    private var insideMark: RestMark? = null
    private var isHolding = false

    /** What the home area applies: [zone] itself, or, for an exit held back, still inside. */
    data class Judged(val zone: GeofenceResult, val isHoldStart: Boolean)

    /** Judges [zone], the home check of a fix, with [mark] taken at that fix. */
    fun judge(zone: GeofenceResult, mark: RestMark): Judged {
        if (zone.currentState == GeofenceState.INSIDE) {
            insideMark = mark
            isHolding = false
            return Judged(zone, isHoldStart = false)
        }
        val inside = insideMark
        if (zone.transition != GeofenceTransition.EXIT || inside == null || !mark.isRestSince(inside)) {
            isHolding = false
            return Judged(zone, isHoldStart = false)
        }
        val isHoldStart = !isHolding
        isHolding = true
        return Judged(zone.copy(transition = GeofenceTransition.NONE, currentState = GeofenceState.INSIDE), isHoldStart)
    }
}
