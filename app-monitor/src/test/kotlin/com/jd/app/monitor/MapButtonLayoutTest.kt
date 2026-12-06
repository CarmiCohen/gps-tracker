package com.jd.app.monitor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** ISSUE-DEC6.2-O206: the map buttons are grouped by purpose; zoom is by pinch only. */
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
        assertEquals(setOf(MapButton.JUMPS, MapButton.OUTS), rowOf(MapButton.OUTS).toSet())
    }

    @Test
    fun `radius sits next to home`() {
        assertEquals(setOf(MapButton.HOME, MapButton.RADIUS), rowOf(MapButton.RADIUS).toSet())
    }

    @Test
    fun `no row is wider than two buttons, so the column fits a landscape map`() {
        assertTrue(MAP_BUTTON_ROWS.all { it.size in 1..2 })
    }

    @Test
    fun `no zoom buttons`() {
        assertTrue(MapButton.entries.none { it.name.contains("ZOOM") || it.name == "IN" || it.name == "OUT" })
    }
}
