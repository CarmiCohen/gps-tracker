package com.jd.app.sensor

import com.jd.core.shared.SentinelLogic

/**
 * The home-area breach as a state (ISSUE-DEC2.11-O194): it starts when the tracker leaves home (an EXIT) and lasts
 * until it is home again (INSIDE, already [SentinelLogic.HOME_HYSTERESIS_METERS] within the edge) or no home area is
 * set. Being away when the check begins, or a changed home area, starts none; a breach [restore]d after a service
 * restart goes on until home again.
 */
class HomeBreach {
    @Volatile
    var isBreached: Boolean = false
        private set

    /** The breach stored before a restart; called before the first fix is read. */
    fun restore(isBreached: Boolean) {
        this.isBreached = isBreached
    }

    /** Reads one fix's [zone]; true when it ends the breach, so its row is sent at once. Sensing loop only. */
    fun onZone(zone: SentinelLogic.GeofenceResult, isAreaSet: Boolean): Boolean {
        if (zone.transition == SentinelLogic.GeofenceTransition.EXIT) {
            isBreached = true
            return false
        }
        if (isBreached && (zone.currentState == SentinelLogic.GeofenceState.INSIDE || !isAreaSet)) {
            isBreached = false
            return true
        }
        return false
    }
}
