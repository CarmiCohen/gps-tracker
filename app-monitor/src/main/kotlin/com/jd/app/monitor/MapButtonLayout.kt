package com.jd.app.monitor

/** A map control button on the Monitor map. */
enum class MapButton { SENSOR, LOCAL, HOME, RADIUS, FENCE, JUMPS, OUTS, SPAN, CLEAR, LOAD, SAVE, DAYS }

/**
 * The map buttons, two a row so they also fit a landscape map, grouped by purpose:
 * centering, the home area, the trail markers, the trail span and clearing, trail files and the saved days
 * (ISSUE-NOV25.22-O145).
 * Zoom is by pinch only (ISSUE-DEC6.2-O206).
 */
val MAP_BUTTON_ROWS: List<List<MapButton>> = listOf(
    listOf(MapButton.SENSOR, MapButton.LOCAL),
    listOf(MapButton.HOME, MapButton.RADIUS),
    listOf(MapButton.FENCE),
    listOf(MapButton.JUMPS, MapButton.OUTS),
    listOf(MapButton.SPAN, MapButton.CLEAR),
    listOf(MapButton.LOAD, MapButton.SAVE),
    listOf(MapButton.DAYS),
)
