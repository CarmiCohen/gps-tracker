package com.jd.app.monitor

import com.jd.core.shared.LocationUpdate
import com.jd.core.ui.GPS_NO_INFO_AFTER_MS
import com.jd.core.ui.Texts

/**
 * How a device's dot on the map looks: in the device color while its position is current, gray with a [label] under
 * it once it is old, so an old position is not read as a live one (ISSUE-DEC13.1-O233).
 */
data class MarkerLook(val isStale: Boolean = false, val label: String? = null)

/**
 * When the Monitor last heard a Sensor's row and its last satellite fix, on the Monitor's clock (ISSUE-DEC28.7-O361):
 * a row's arrival less the time the Sensor held it, so a step of the Sensor's clock never makes a live Sensor look old.
 */
data class HeardTimes(val deviceId: String, val rowAtMs: Long? = null, val fixAtMs: Long? = null)

/** [this] after [update] arrived at [arrivedAtMs]; the relay's join replay is old news of unknown age and is skipped. */
fun HeardTimes?.onRow(update: LocationUpdate, arrivedAtMs: Long, isFix: Boolean): HeardTimes? {
    if (update.isRelayReplay) return this
    val heardAtMs = arrivedAtMs - update.ageMs
    val base = this?.takeIf { it.deviceId == update.deviceId } ?: HeardTimes(update.deviceId)
    return base.copy(
        rowAtMs = maxOf(base.rowAtMs ?: heardAtMs, heardAtMs),
        fixAtMs = if (isFix) maxOf(base.fixAtMs ?: heardAtMs, heardAtMs) else base.fixAtMs
    )
}

/** When [target] was last heard: by the Monitor's clock once a live row came, before that by [sensorTimeMs], its newest row's own time. */
fun lastHeardAtMs(heard: HeardTimes?, target: String?, sensorTimeMs: Long?): Long? =
    heard?.takeIf { it.deviceId == target }?.rowAtMs ?: sensorTimeMs

/**
 * The Sensor's dot, by when it was last heard ([lastHeardAtMs], see [lastHeardAtMs]): gray once that is
 * [TRACKER_PRESENT_MS] old, the TRK chip's rule, so the dot and the chip agree.
 */
fun sensorMarkerLook(lastHeardAtMs: Long?, nowMs: Long, texts: Texts): MarkerLook = when {
    lastHeardAtMs == null -> MarkerLook(isStale = true, label = texts.get(R.string.marker_not_seen))
    nowMs - lastHeardAtMs < TRACKER_PRESENT_MS -> MarkerLook()
    else -> MarkerLook(isStale = true, label = texts.get(R.string.marker_last_seen, agoText(nowMs - lastHeardAtMs, texts)))
}

/**
 * The Monitor's own dot, by the age of this phone's last satellite fix ([satelliteFixAgeMs], null before the first):
 * gray from [GPS_NO_INFO_AFTER_MS], when its GPS LED turns gray. Its fixes wait for 10 m of movement, so their own age
 * would gray a phone standing still.
 */
fun monitorMarkerLook(satelliteFixAgeMs: Long?, texts: Texts): MarkerLook = when {
    satelliteFixAgeMs == null -> MarkerLook(isStale = true, label = texts.get(R.string.marker_no_fix))
    satelliteFixAgeMs < GPS_NO_INFO_AFTER_MS -> MarkerLook()
    else -> MarkerLook(isStale = true, label = texts.get(R.string.marker_last_fix, agoText(satelliteFixAgeMs, texts)))
}

/** Whole minutes (`1 min`, `3 h 07 min`, `2 d 4 h`), so the label, and the map with it, changes once a minute. */
internal fun agoText(ms: Long, texts: Texts): String {
    val min = ms.coerceAtLeast(0L) / 60_000L
    return when {
        min < 60 -> texts.get(R.string.ago_minutes, min.coerceAtLeast(1L))
        min < 1440 -> texts.get(R.string.ago_hours, min / 60, min % 60)
        else -> texts.get(R.string.ago_days, min / 1440, (min % 1440) / 60)
    }
}
