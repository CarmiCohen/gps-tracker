package com.jd.app.monitor

import com.jd.core.shared.TrailPoint
import com.jd.core.shared.breaksTrailLine
import com.jd.core.shared.hasPosition
import com.jd.core.shared.isJump
import com.jd.core.shared.isLinePoint

data class MapPosition(val lat: Double, val lng: Double)

/** The three centering modes the Monitor can reach: AUTO at start, TRACKER or VIEWER from the HUD (SIMP-NOV22.5-S1). */
enum class MapFollowMode { TRACKER, VIEWER, AUTO }

/** Trail positions in stored order, without the rows sent before the sensor had a fix (ISSUE-NOV5.0-O7). */
fun knownPositions(trail: List<TrailEntity>): List<MapPosition> =
    trail.filter { it.toTrailPoint().hasPosition() }.map { MapPosition(it.lat, it.lng) }

/**
 * The newest known position of a newest-first trail. Taken from the whole stored trail, not the map's SPAN, so a span
 * with no rows still shows the device's marker (ISSUE-DEC3.3-O198).
 */
fun newestKnownPosition(trail: List<TrailEntity>): MapPosition? =
    trail.firstOrNull { it.toTrailPoint().hasPosition() }?.let { MapPosition(it.lat, it.lng) }

/** The row as the shared trail rules see it (ISSUE-NOV27.1-O168). */
fun TrailEntity.toTrailPoint() = TrailPoint(timestamp, lat, lng, accuracy, status)

/**
 * The trail line as separate pieces (ISSUE-NOV25.22-O153): only [isLinePoint] rows, so no (0,0) rows, no JUMP or
 * OUTLIER rows (shown as jump markers instead, O149) and no coarse fixes; a new piece starts where [breaksTrailLine].
 * The thinning of older rows keeps both ends of every break (ISSUE-NOV27.1-O168). Works on either time order.
 */
fun trailSegments(trail: List<TrailEntity>): List<List<MapPosition>> {
    val segments = mutableListOf<MutableList<MapPosition>>()
    var previous: TrailPoint? = null
    for (row in trail) {
        val point = row.toTrailPoint()
        if (!point.isLinePoint()) continue
        val last = previous
        if (last == null || breaksTrailLine(last, point)) segments.add(mutableListOf())
        segments.last().add(MapPosition(row.lat, row.lng))
        previous = point
    }
    return segments
}

/** A piece of the Sensor's trail line, drawn red when the tracker was out of the home area (ISSUE-DEC6.4-O209). */
data class TrailPiece(val points: List<MapPosition>, val isOutsideHome: Boolean)

/**
 * The Sensor's trail line as [trailSegments] cuts it, cut also where the tracker leaves or comes back home
 * (ISSUE-DEC6.4-O209). A row without the Sensor's verdict ([TrailEntity.isOutsideHome] null: a backfilled row) takes
 * the last verdict before it: the Sensor sends the rows of both changes at once, so the stored rows hold every change.
 * Rows before any verdict count as at home. A piece after a change starts at the last point before it, so the line
 * stays joined. Works on either time order.
 */
fun sensorTrailPieces(trail: List<TrailEntity>): List<TrailPiece> {
    val pieces = mutableListOf<TrailPiece>()
    var points = mutableListOf<MapPosition>()
    var isPieceOutside = false
    fun finishPiece() {
        if (points.isNotEmpty()) pieces.add(TrailPiece(points, isPieceOutside))
    }
    var verdict: Boolean? = null
    var previous: TrailPoint? = null
    for (row in trail.sortedBy { it.timestamp }) {
        row.isOutsideHome?.let { verdict = it } // Also from rows off the line: a jump still carries the verdict.
        val point = row.toTrailPoint()
        if (!point.isLinePoint()) continue
        val isOutside = verdict == true
        val position = MapPosition(row.lat, row.lng)
        val last = previous
        when {
            last == null || breaksTrailLine(last, point) -> {
                finishPiece()
                points = mutableListOf(position)
                isPieceOutside = isOutside
            }
            isOutside != isPieceOutside -> {
                val joint = points.last()
                finishPiece()
                points = mutableListOf(joint, position)
                isPieceOutside = isOutside
            }
            else -> points.add(position)
        }
        previous = point
    }
    finishPiece()
    return pieces
}

/** How far in time a reminder's position may be from it: the Sensor's rows come at least every 10 s while it is heard. */
const val REMINDER_POSITION_MAX_MS = 60_000L

/** A 5-minute reminder of a held breach and where the tracker was at that time (ISSUE-DEC6.4-O209). */
data class BreachReminder(val atMs: Long, val row: TrailEntity)

/**
 * The Monitor's breach reminders (`Alarm: Geofence boundary breach, again: ...`) placed on the Sensor's [trail]: each at
 * the row with a position nearest in time, within [REMINDER_POSITION_MAX_MS]; a reminder with no such row (the Sensor
 * not heard, or the row outside the map's span) is left out.
 */
fun breachReminders(events: List<com.jd.core.shared.EventEntry>, trail: List<TrailEntity>): List<BreachReminder> {
    val rows = trail.filter { it.toTrailPoint().hasPosition() }.sortedBy { it.timestamp }
    if (rows.isEmpty()) return emptyList()
    val times = rows.map { it.timestamp }
    return events.filter {
        it.source == com.jd.core.shared.EventSource.MONITOR && it.level == com.jd.core.shared.EventLevel.ALARM &&
            it.kind == AlarmType.GEOFENCE_BREACH.name && REPEAT_INFIX in it.message
    }.mapNotNull { event ->
        val at = times.binarySearch(event.timestampMs).let { if (it >= 0) it else -it - 1 }
        val nearest = listOfNotNull(rows.getOrNull(at - 1), rows.getOrNull(at))
            .minByOrNull { kotlin.math.abs(it.timestamp - event.timestampMs) }
        nearest?.takeIf { kotlin.math.abs(it.timestamp - event.timestampMs) <= REMINDER_POSITION_MAX_MS }
            ?.let { BreachReminder(event.timestampMs, it) }
    }
}

/** Trail rows the tracker marked as GPS jumps (JUMP, OUTLIER), shown as jump markers (ISSUE-NOV25.22-O149). */
fun gpsJumps(trail: List<TrailEntity>): List<TrailEntity> =
    trail.filter { it.toTrailPoint().let { point -> point.isJump() && point.hasPosition() } }

/** Trail rows where the tracker reported leaving every Home Point, shown as OUT markers (ISSUE-NOV8.13-O51). */
fun geofenceBreaches(trail: List<TrailEntity>): List<TrailEntity> =
    trail.filter { it.status == com.jd.core.shared.GEOFENCE_BREACH_STATUS && it.toTrailPoint().hasPosition() }

/**
 * Selects the device the map should center on, or null when no real position is known.
 * Explicit follow modes lock to their device. AUTO prefers the sensor while it is connected
 * and the local device otherwise, falling back to whichever position is known.
 */
fun resolveMapCenter(
    followMode: MapFollowMode,
    isPeerActive: Boolean,
    sensorPosition: MapPosition?,
    localPosition: MapPosition?
): MapPosition? = when (followMode) {
    MapFollowMode.TRACKER -> sensorPosition
    MapFollowMode.VIEWER -> localPosition
    MapFollowMode.AUTO ->
        if (isPeerActive) sensorPosition ?: localPosition else localPosition ?: sensorPosition
}

/** One automatic centering of the map: where, and whether to zoom in first. */
data class MapCentering(val center: MapPosition, val zoomIn: Boolean)

/**
 * The automatic centering due now, or null (ISSUE-NOV22.5-O131): the map centers only while a centering is pending
 * (set at each start or return to the foreground) and a position is known, so new positions do not pull a panned
 * map back; only the first centering zooms in, so a later one keeps the user's zoom.
 */
fun pendingCentering(isCenterPending: Boolean, hasZoomed: Boolean, center: MapPosition?): MapCentering? =
    if (isCenterPending && center != null) MapCentering(center, zoomIn = !hasZoomed) else null
