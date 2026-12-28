package com.jd.app.monitor

import com.jd.core.shared.LocationUpdate
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * The Sensor's live rows as they arrive: the newest arrival per Sensor (the thinning guard, ISSUE-NOV27.1-O168) and
 * the stored count for the Monitor's Graphs (ISSUE-NOV10.8-O84 part 3). The relay's join replay of the last row is
 * neither: it is old news a dead Sensor's room also gives (ISSUE-DEC27.16-O352 (9)).
 */
internal class LiveRowTally {
    private val stored = AtomicInteger()
    private val lastLiveMs = ConcurrentHashMap<String, Long>()

    /** [update] arrived at [nowMs], before the trail clear may drop it. */
    fun onArrival(update: LocationUpdate, nowMs: Long) {
        if (!update.isRelayReplay) lastLiveMs[update.deviceId] = nowMs
    }

    /** [update] was stored in the trail. */
    fun onStored(update: LocationUpdate) {
        if (!update.isRelayReplay) stored.incrementAndGet()
    }

    fun lastLiveMs(deviceId: String): Long? = lastLiveMs[deviceId]

    /** The live rows stored since the last call. */
    fun takeStored(): Int = stored.getAndSet(0)

    fun markLive(deviceId: String, nowMs: Long) {
        lastLiveMs[deviceId] = nowMs
    }
}
