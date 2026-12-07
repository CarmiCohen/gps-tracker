package com.jd.app.monitor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

/** The map's view of saved days (ISSUE-NOV25.22-O145). */
class TrailDayViewTest {
    private val utc = ZoneOffset.UTC
    private val nov25 = LocalDate.of(2026, 11, 25).atStartOfDay(utc).toInstant().toEpochMilli()
    private val day = 86_400_000L

    private fun rows(from: Long, count: Int, stepMs: Long = 1_000L) =
        (0 until count).map { TrailEntity("T", from + it * stepMs, from + it, 32.0, 35.0, 5f, "VALID") }

    @Test
    fun `a file is labelled by its day, or its first and last day`() {
        assertEquals("Nov25", viewedDayOf(rows(nov25, 10), utc)?.label)
        assertEquals("Nov25-Nov26", viewedDayOf(rows(nov25, 2, stepMs = day), utc)?.label)
        assertNull(viewedDayOf(emptyList(), utc))
    }

    @Test
    fun `days are combined in time order and a day opened again replaces itself`() {
        val d25 = viewedDayOf(rows(nov25, 5), utc)!!
        val d26 = viewedDayOf(rows(nov25 + day, 5), utc)!!
        val again = viewedDayOf(rows(nov25, 7), utc)!!
        val shown = withViewedDays(withViewedDays(emptyList(), listOf(d26)), listOf(d25))
        assertEquals(listOf("Nov25", "Nov26"), shown.map { it.label })
        assertEquals(7, withViewedDays(shown, listOf(again)).first().rows.size)
    }

    @Test
    fun `all viewed days together stay within the point budget, each its share`() {
        val days = listOf(viewedDayOf(rows(nov25, 30_000), utc)!!, viewedDayOf(rows(nov25 + day, 10_000), utc)!!)
        val thinned = thinViewedDays(days)
        assertTrue(thinned.sumOf { it.rows.size } <= VIEW_MAX_POINTS + 4)
        assertEquals(750.0, thinned[0].rows.size.toDouble(), 2.0)
        assertEquals(250.0, thinned[1].rows.size.toDouble(), 2.0)
        assertEquals("A day is drawn to its end", days[0].rows.last(), thinned[0].rows.last())
        assertEquals(days[0].rows.first(), thinned[0].rows.first())
    }

    @Test
    fun `small views are not thinned`() {
        val days = listOf(viewedDayOf(rows(nov25, 100), utc)!!)
        assertEquals(days, thinViewedDays(days))
    }

    @Test
    fun `thinning keeps jumps and out-of-home changes`() {
        val base = rows(nov25, 5_000).toMutableList()
        base[1234] = base[1234].copy(status = "JUMP")
        base[2000] = base[2000].copy(isOutsideHome = true)
        base[3000] = base[3000].copy(isOutsideHome = false)
        val kept = thinEvenly(base, 100)
        assertTrue(base[1234] in kept)
        assertTrue(base[2000] in kept)
        assertTrue(base[3000] in kept)
        assertTrue(kept.size <= 100)
        assertEquals(kept.sortedBy { it.timestamp }, kept)
    }
}
