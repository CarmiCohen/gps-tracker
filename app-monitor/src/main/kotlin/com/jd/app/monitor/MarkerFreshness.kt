package com.jd.app.monitor

import com.jd.core.ui.GPS_NO_INFO_AFTER_MS

/**
 * How a device's dot on the map looks: in the device color while its position is current, gray with a [label] under
 * it once it is old, so an old position is not read as a live one (ISSUE-DEC13.1-O233).
 */
data class MarkerLook(val isStale: Boolean = false, val label: String? = null)

/**
 * The Sensor's dot, by when it was last heard ([lastHeardAtMs], its clock): gray once that is [TRACKER_PRESENT_MS]
 * old, the TRK chip's rule, so the dot and the chip agree.
 */
fun sensorMarkerLook(lastHeardAtMs: Long?, nowMs: Long): MarkerLook = when {
    lastHeardAtMs == null -> MarkerLook(isStale = true, label = "Not seen yet")
    nowMs - lastHeardAtMs < TRACKER_PRESENT_MS -> MarkerLook()
    else -> MarkerLook(isStale = true, label = "Last seen ${agoText(nowMs - lastHeardAtMs)} ago")
}

/**
 * The Monitor's own dot, by the age of this phone's last satellite fix ([satelliteFixAgeMs], null before the first):
 * gray from [GPS_NO_INFO_AFTER_MS], when its GPS LED turns gray. Its fixes wait for 10 m of movement, so their own age
 * would gray a phone standing still.
 */
fun monitorMarkerLook(satelliteFixAgeMs: Long?): MarkerLook = when {
    satelliteFixAgeMs == null -> MarkerLook(isStale = true, label = "No GPS fix")
    satelliteFixAgeMs < GPS_NO_INFO_AFTER_MS -> MarkerLook()
    else -> MarkerLook(isStale = true, label = "Last GPS fix ${agoText(satelliteFixAgeMs)} ago")
}

/** Whole minutes (`1 min`, `3 h 07 min`, `2 d 4 h`), so the label, and the map with it, changes once a minute. */
internal fun agoText(ms: Long): String {
    val min = ms.coerceAtLeast(0L) / 60_000L
    return when {
        min < 60 -> "${min.coerceAtLeast(1L)} min"
        min < 1440 -> "${min / 60} h %02d min".format(java.util.Locale.US, min % 60)
        else -> "${min / 1440} d ${(min % 1440) / 60} h"
    }
}
