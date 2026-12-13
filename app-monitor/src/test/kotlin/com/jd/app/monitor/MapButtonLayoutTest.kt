package com.jd.app.monitor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** ISSUE-DEC6.2-O206, ISSUE-DEC13.2-O235: the map buttons are grouped by purpose, zoom buttons included. */
class MapButtonLayoutTest {

    private fun rowOf(button: MapButton) = MAP_BUTTON_ROWS.single { button in it }

    @Test
    fun `every button appears exactly once`() {
        val all = MAP_BUTTON_ROWS.flatten()
        assertEquals(MapButton.entries.toSet(), all.toSet())
        assertEquals(all.size, all.toSet().size)
    }

    @Test
    fun `outs sits next to jumps`() {
        assertEquals(listOf(MapButton.JUMPS, MapButton.OUTS), rowOf(MapButton.OUTS))
    }

    @Test
    fun `home, radius and fence share one row`() {
        assertEquals(listOf(MapButton.HOME, MapButton.RADIUS, MapButton.FENCE), rowOf(MapButton.HOME))
    }

    @Test
    fun `span and days share one row`() {
        assertEquals(listOf(MapButton.SPAN, MapButton.DAYS), rowOf(MapButton.SPAN))
    }

    @Test
    fun `load, save and clear share one row`() {
        assertEquals(listOf(MapButton.LOAD, MapButton.SAVE, MapButton.CLEAR), rowOf(MapButton.LOAD))
    }

    @Test
    fun `zoom in and zoom out share one row`() {
        assertEquals(listOf(MapButton.ZOOM_IN, MapButton.ZOOM_OUT), rowOf(MapButton.ZOOM_IN))
    }

    @Test
    fun `no row is wider than the editors' clearance`() {
        assertTrue(MAP_BUTTON_ROWS.all { it.size in 1..MAP_BUTTON_MAX_PER_ROW })
    }
}
