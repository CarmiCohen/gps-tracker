package com.jd.app.sensor

import com.jd.core.network.MONITOR_VIEW_LEASE_MS

/**
 * Whether someone looks at a Monitor of the room (SIMP-NOV22.8-S2). A Monitor's "foreground" counts for [leaseMs]
 * after it was heard, so a Monitor killed on screen stops counting; "background" ends it at once. Until a view is heard
 * after a Monitor joined, the room counts as watched: a Monitor before Nov29.33 sends none, and a new one sends its
 * view on joining. An empty room forgets every view.
 */
class MonitorViewers(private val leaseMs: Long = MONITOR_VIEW_LEASE_MS) {
    private val foregroundUntilMs = HashMap<String, Long>()
    private var hasHeardView = false

    @Synchronized
    fun onView(monitorId: String, isForeground: Boolean, nowMs: Long) {
        hasHeardView = true
        if (isForeground) foregroundUntilMs[monitorId] = nowMs + leaseMs else foregroundUntilMs.remove(monitorId)
    }

    /** The relay says no Monitor is in the room, or this Sensor's own link dropped. */
    @Synchronized
    fun onRoomEmpty() {
        foregroundUntilMs.clear()
        hasHeardView = false
    }

    @Synchronized
    fun isWatched(isMonitorInRoom: Boolean, nowMs: Long): Boolean {
        if (!isMonitorInRoom) return false
        if (!hasHeardView) return true
        foregroundUntilMs.values.removeAll { it <= nowMs }
        return foregroundUntilMs.isNotEmpty()
    }
}
