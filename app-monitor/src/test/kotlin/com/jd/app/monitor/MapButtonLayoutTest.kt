package com.jd.app.monitor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** ISSUE-DEC6.2-O206, ISSUE-DEC13.2-O235: the map buttons are grouped by purpose, zoom buttons included. */
class MapButtonLayoutTest {

    private val rows = MAP_BUTTON_UPPER_ROWS + MAP_BUTTON_LOWER_ROWS

    private fun rowOf(button: MapButton) = rows.single { button in it }

    @Test
    fun `every button appears exactly once`() {
        val all = rows.flatten()
        assertEquals(MapButton.entries.toSet(), all.toSet())
        assertEquals(all.size, all.toSet().size)
    }

    @Test
    fun `outs sits next to jumps`() {
        val row = rowOf(MapButton.OUTS)
        assertEquals(row.indexOf(MapButton.JUMPS) + 1, row.indexOf(MapButton.OUTS))
    }

    @Test
    fun `home, radius, fence, jumps and outs share one row`() {
        assertEquals(
            listOf(MapButton.HOME, MapButton.RADIUS, MapButton.FENCE, MapButton.JUMPS, MapButton.OUTS),
            rowOf(MapButton.OUTS)
        )
    }

    @Test
    fun `span, days, load, save and clear share one row`() {
        assertEquals(
            listOf(MapButton.SPAN, MapButton.DAYS, MapButton.LOAD, MapButton.SAVE, MapButton.CLEAR),
            rowOf(MapButton.SPAN)
        )
    }

    @Test
    fun `the trails row is the bottom row and the home area row is just above it`() {
        assertEquals(rowOf(MapButton.SPAN), MAP_BUTTON_LOWER_ROWS.last())
        assertEquals(rowOf(MapButton.HOME), MAP_BUTTON_LOWER_ROWS.first())
        assertEquals(2, MAP_BUTTON_LOWER_ROWS.size)
    }

    @Test
    fun `zoom and centering stay in the upper rows`() {
        assertEquals(
            listOf(listOf(MapButton.ZOOM_IN, MapButton.ZOOM_OUT), listOf(MapButton.SENSOR, MapButton.LOCAL)),
            MAP_BUTTON_UPPER_ROWS
        )
    }

    @Test
    fun `no row is wider than its group's clearance`() {
        assertTrue(MAP_BUTTON_UPPER_ROWS.all { it.size in 1..MAP_BUTTON_UPPER_MAX_PER_ROW })
        assertTrue("A lower row fits a phone's width", MAP_BUTTON_LOWER_ROWS.all { it.size in 1..5 })
    }
}
