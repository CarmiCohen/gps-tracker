package com.jd.app.monitor

/** A map control button on the Monitor map. */
enum class MapButton { ZOOM_IN, ZOOM_OUT, SENSOR, LOCAL, HOME, RADIUS, FENCE, JUMPS, OUTS, SPAN, DAYS, LOAD, SAVE, CLEAR }

/** The map buttons at the start edge's middle: zoom, centering (ISSUE-NOV25.22-O145, ISSUE-DEC13.2-O235). */
val MAP_BUTTON_UPPER_ROWS: List<List<MapButton>> = listOf(
    listOf(MapButton.ZOOM_IN, MapButton.ZOOM_OUT),
    listOf(MapButton.SENSOR, MapButton.LOCAL),
)

/**
 * The map buttons at the bottom, just above the version name and the scale: the home area with the trail markers,
 * then the trail's span, saved days and files.
 */
val MAP_BUTTON_LOWER_ROWS: List<List<MapButton>> = listOf(
    listOf(MapButton.HOME, MapButton.RADIUS, MapButton.FENCE, MapButton.JUMPS, MapButton.OUTS),
    listOf(MapButton.SPAN, MapButton.DAYS, MapButton.LOAD, MapButton.SAVE, MapButton.CLEAR),
)

/** All the map buttons, top to bottom. */
val MAP_BUTTON_ROWS: List<List<MapButton>> = MAP_BUTTON_UPPER_ROWS + MAP_BUTTON_LOWER_ROWS

/** Widest row of [MAP_BUTTON_UPPER_ROWS]; the map editors' start padding keeps clear of it. */
const val MAP_BUTTON_UPPER_MAX_PER_ROW = 2

/** Widest row of [MAP_BUTTON_LOWER_ROWS]; it must fit a phone's width. */
const val MAP_BUTTON_LOWER_MAX_PER_ROW = 5
