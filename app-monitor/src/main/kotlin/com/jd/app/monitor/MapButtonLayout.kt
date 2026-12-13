package com.jd.app.monitor

/** A map control button on the Monitor map. */
enum class MapButton { ZOOM_IN, ZOOM_OUT, SENSOR, LOCAL, HOME, RADIUS, FENCE, JUMPS, OUTS, SPAN, DAYS, LOAD, SAVE, CLEAR }

/** Widest row of [MAP_BUTTON_ROWS]; the map editors' start padding keeps clear of it. */
const val MAP_BUTTON_MAX_PER_ROW = 3

/**
 * The map buttons, grouped by purpose: zoom, centering, the home area, the trail markers,
 * the trail span and saved days, trail files (ISSUE-NOV25.22-O145, ISSUE-DEC13.2-O235).
 */
val MAP_BUTTON_ROWS: List<List<MapButton>> = listOf(
    listOf(MapButton.ZOOM_IN, MapButton.ZOOM_OUT),
    listOf(MapButton.SENSOR, MapButton.LOCAL),
    listOf(MapButton.HOME, MapButton.RADIUS, MapButton.FENCE),
    listOf(MapButton.JUMPS, MapButton.OUTS),
    listOf(MapButton.SPAN, MapButton.DAYS),
    listOf(MapButton.LOAD, MapButton.SAVE, MapButton.CLEAR),
)
