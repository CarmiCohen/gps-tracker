package com.jd.app.monitor

import com.jd.core.shared.GeofenceConfig

/** A circle on the map: a Home Point's fence or a marked row's accuracy. */
internal data class CircleSpec(val lat: Double, val lng: Double, val radiusMeters: Double)

/** A trail line piece and its color. */
internal data class LineSpec(val points: List<MapPosition>, val color: Int)

/** A device's dot: where it is and how it looks. */
internal data class DeviceSpec(val position: MapPosition, val look: MarkerLook)

/**
 * What the map draws above its tiles, one list per layer of [MapOverlayLayers], in drawing order
 * (ISSUE-DEC27.16-O352 (18)). Plain values, so an unchanged layer compares equal and is left alone.
 */
internal data class MapLayerInput(
    val fences: List<CircleSpec> = emptyList(),
    val homes: List<MapPosition> = emptyList(),
    val breachCircles: List<CircleSpec> = emptyList(),
    val breaches: List<TrailEntity> = emptyList(),
    val reminders: List<BreachReminder> = emptyList(),
    val jumpCircles: List<CircleSpec> = emptyList(),
    val jumps: List<TrailEntity> = emptyList(),
    val localLines: List<LineSpec> = emptyList(),
    val local: DeviceSpec? = null,
    val sensorLines: List<LineSpec> = emptyList(),
    val sensor: DeviceSpec? = null,
)

/** The Sensor's trail while out of the home area (ISSUE-DEC6.4-O209, the user's choice: red). */
internal const val OUTSIDE_HOME_TRAIL_COLOR = 0xFFFF0000.toInt()

/** Marked rows' accuracy circles; none for a row without an accuracy (ISSUE-NOV25.22-O149). */
internal fun accuracyCircles(rows: List<TrailEntity>): List<CircleSpec> =
    rows.filter { it.accuracy > 0f }.map { CircleSpec(it.lat, it.lng, it.accuracy.toDouble()) }

/**
 * The map's layers from the screen's state: the fence circles only while [isFenceShown], the Home markers always
 * (ISSUE-NOV17.7-O108); the OUT markers and their reminders with [isBreachesShown] (ISSUE-DEC6.4-O209); the jump
 * markers with [isJumpsShown]; a Sensor piece red while out of the home area.
 */
internal fun mapLayerInput(
    geofence: GeofenceConfig,
    isFenceShown: Boolean,
    isBreachesShown: Boolean,
    isJumpsShown: Boolean,
    breaches: List<TrailEntity>,
    reminders: List<BreachReminder>,
    jumps: List<TrailEntity>,
    localSegments: List<List<MapPosition>>,
    localPosition: MapPosition?,
    localLook: MarkerLook,
    localColor: Int,
    sensorPieces: List<Pair<TrailPiece, Int>>,
    sensorPosition: MapPosition?,
    sensorLook: MarkerLook,
): MapLayerInput {
    val shownBreaches = if (isBreachesShown) breaches else emptyList()
    val shownJumps = if (isJumpsShown) jumps else emptyList()
    return MapLayerInput(
        fences = if (isFenceShown) geofence.points.map { CircleSpec(it.lat, it.lng, geofence.radiusMeters) } else emptyList(),
        homes = geofence.points.map { MapPosition(it.lat, it.lng) },
        breachCircles = accuracyCircles(shownBreaches),
        breaches = shownBreaches,
        reminders = if (isBreachesShown) reminders else emptyList(),
        jumpCircles = accuracyCircles(shownJumps),
        jumps = shownJumps,
        localLines = localSegments.map { LineSpec(it, localColor) },
        local = localPosition?.let { DeviceSpec(it, localLook) },
        sensorLines = sensorPieces.map { (piece, color) ->
            LineSpec(piece.points, if (piece.isOutsideHome) OUTSIDE_HOME_TRAIL_COLOR else color)
        },
        sensor = sensorPosition?.let { DeviceSpec(it, sensorLook) },
    )
}
