package com.jd.core.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** ISSUE-NOV25.17-O143: the Graphs' time axis ticks fall on whole local clock times. */
class GraphTicksTest {

    private val hour = 3_600_000L
    private val israel: (Long) -> Int = { 2 * 3_600_000 } // UTC+2, no daylight saving in late November
    private val midnightUtc = 1_795_000_000_000L / (24 * hour) * (24 * hour)

    private fun localHours(ticks: List<GraphTick>) = ticks.map { ((it.timeMs + 2 * hour) % (24 * hour)) / 60_000.0 / 60.0 }

    @Test
    fun aDayPeriodTicksEveryFourWholeLocalHours() {
        // 18:11 to 18:11 next day, local time.
        val start = midnightUtc + 16 * hour + 11 * 60_000L
        val ticks = graphTicks(start, start + 24 * hour, israel)
        assertEquals(listOf(20.0, 0.0, 4.0, 8.0, 12.0, 16.0), localHours(ticks))
        ticks.forEach { assertEquals((it.timeMs - start).toFloat() / (24 * hour), it.fraction, 1e-6f) }
    }

    @Test
    fun anHourPeriodTicksEveryTenMinutes() {
        val start = midnightUtc + 7 * 60_000L
        val ticks = graphTicks(start, start + hour, israel)
        assertEquals(6, ticks.size)
        ticks.forEach { assertEquals(0L, it.timeMs % (10 * 60_000L)) }
    }

    @Test
    fun sixHoursTickHourlyAndAWeekAtLocalMidnight() {
        val start = midnightUtc + 30 * 60_000L
        assertEquals(6, graphTicks(start, start + 6 * hour, israel).size)
        val week = graphTicks(start, start + ViewPeriod.WEEK.durationMs, israel)
        week.forEach { assertEquals(0.0, localHours(listOf(it)).single(), 0.0) }
    }

    @Test
    fun aTickOnTheStartIsKept() {
        val start = midnightUtc - 2 * hour // local midnight
        assertEquals(start, graphTicks(start, start + 24 * hour, israel).first().timeMs)
    }

    @Test
    fun thePresetsKeepTheirStepsAndAnySpanGetsAHandfulOfRoundTicks() {
        // ISSUE-DEC24.2-O292: the step follows the span, so a pinch's 3.5 h ticks every half hour.
        val minute = 60_000L
        assertEquals(
            listOf(10_000L, minute, 10 * minute, hour, 4 * hour, 24 * hour),
            ViewPeriod.entries.map { graphTickStepMs(it.durationMs) }
        )
        assertEquals(30 * minute, graphTickStepMs(210 * minute))
        assertEquals(hour, graphTickStepMs(211 * minute))
        assertEquals(15 * minute, graphTickStepMs(90 * minute))
        val start = midnightUtc + 3 * minute
        listOf(minute, 4 * minute, 37 * minute, 210 * minute, 17 * hour, 3 * 24 * hour, 7 * 24 * hour).forEach { span ->
            val ticks = graphTicks(start, start + span, israel)
            assertTrue("$span: ${ticks.size} ticks", ticks.size in 2..8)
            ticks.forEach { assertEquals(0L, (it.timeMs + 2 * hour) % graphTickStepMs(span)) }
        }
    }
}
