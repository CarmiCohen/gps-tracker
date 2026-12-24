package com.jd.app.monitor

import javax.inject.Inject
import javax.inject.Singleton

/**
 * Whether the Monitor's map is the screen an alarm shown over it goes back to (ISSUE-DEC24.11-O305): the map is
 * started (the alarm opened over it), or it stopped only because the screen went off (it shows again on unlock).
 * Then going back and opening the app are the same, so the alarm offers one acknowledgement.
 */
@Singleton
class MonitorScreenTracker @Inject constructor() {

    @Volatile private var started = false
    @Volatile private var stoppedByScreenOff = false

    val isMapBehind: Boolean get() = started || stoppedByScreenOff

    fun onMapStarted() {
        started = true
        stoppedByScreenOff = false
    }

    fun onMapStopped(screenOn: Boolean) {
        started = false
        stoppedByScreenOff = !screenOn
    }
}
