package com.jd.app.monitor

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** SIMP-NOV22.8-S2: holes the Sensor's pacing left are not asked for; holes from real losses still are. */
class PacedSpansTest {

    @Test
    fun consecutivePacedRowsGrowOneSpan() {
        val spans = null.withPaced("T", 100, 110).withPaced("T", 110, 120).withPaced("T", 120, 130)
        assertEquals(listOf(100L..130L), spans.spans)
    }

    @Test
    fun aHoleInsideASpanIsPacedAndOneReachingOutIsNot() {
        val spans = null.withPaced("T", 100, 110).withPaced("T", 110, 120)
        assertTrue(spans.covers("T", SequenceGap(101, 109)))
        assertTrue(spans.covers("T", SequenceGap(111, 119)))
        assertFalse("Rows before the span", spans.covers("T", SequenceGap(95, 109)))
        assertFalse("Rows after the span", spans.covers("T", SequenceGap(121, 125)))
        assertFalse("Another tracker", spans.covers("U", SequenceGap(101, 109)))
    }

    @Test
    fun aLostPacedRowLeavesItsHoleToBeAskedFor() {
        // Sent 100, 110 (paced from 100), 120 (from 110), 130 (from 120); 110 lost, so the Monitor holds 100, 120, 130.
        val spans = null.withPaced("T", 110, 120).withPaced("T", 120, 130)
        assertFalse(spans.covers("T", SequenceGap(101, 119)))
        assertTrue(spans.covers("T", SequenceGap(121, 129)))
    }

    @Test
    fun aForegroundSpellSplitsTheSpans() {
        val spans = null.withPaced("T", 100, 110).withPaced("T", 200, 210)
        assertEquals(listOf(100L..110L, 200L..210L), spans.spans)
        assertFalse(spans.covers("T", SequenceGap(111, 199)))
    }

    @Test
    fun spansBelowTheOldestRowAndBeyondTheCapGo() {
        val spans = null.withPaced("T", 100, 110).withPaced("T", 200, 210, keepFromSeq = 150)
        assertEquals(listOf(200L..210L), spans.spans)

        var many: PacedSpans? = null
        for (i in 0 until MAX_PACED_SPANS + 5) many = many.withPaced("T", i * 100L, i * 100L + 10)
        assertEquals(MAX_PACED_SPANS, many!!.spans.size)
        assertEquals(500L, many.spans.first().first)
    }

    /** ISSUE-JAN1.11-O393: the Sensor paced rows 100 to 110, sent 111 to 113 at once (alarms), then paced again. */
    private fun spanStartAfterBurst(stored: Set<Long>): Long = runBlocking {
        null.withPaced("T", 100, 110).spanStart("T", 113) { range -> range.count { it in stored }.toLong() }
    }

    @Test
    fun rowsSentAtOnceBetweenPacedRowsDoNotSplitTheSpans() {
        val from = spanStartAfterBurst(setOf(111L, 112L, 113L))
        assertEquals(110L, from)
        val spans = null.withPaced("T", 100, 110).withPaced("T", from, 123)
        assertEquals(listOf(100L..123L), spans.spans)
        assertTrue(spans.covers("T", SequenceGap(114, 122)))
    }

    @Test
    fun aLostRowBetweenTwoSpansKeepsThemApart() {
        assertEquals("112 lost", 113L, spanStartAfterBurst(setOf(111L, 113L)))
        assertEquals("113 itself lost", 113L, spanStartAfterBurst(setOf(111L, 112L)))
        assertEquals("No span below", 50L, runBlocking { null.spanStart("T", 50) { 0L } })
        assertEquals("Another tracker's span", 113L, runBlocking { null.withPaced("U", 100, 110).spanStart("T", 113) { 3L } })
    }

    @Test
    fun aNightOfAlarmBurstsStaysOneSpan() {
        // More bursts than the cap: each new span starts at the last one's end, so no old span is pushed out.
        var spans: PacedSpans? = null
        var last = 100L
        repeat(MAX_PACED_SPANS + 50) {
            val from = runBlocking { spans.spanStart("T", last + 2) { range -> range.last - range.first + 1 } }
            spans = spans.withPaced("T", from, last + 12)
            last += 12
        }
        assertEquals(1, spans!!.spans.size)
        assertTrue(spans.covers("T", SequenceGap(103, 111)))
    }

    @Test
    fun anotherTrackerReplacesTheSpans() {
        val spans = null.withPaced("T", 100, 110).withPaced("U", 5, 15)
        assertEquals(PacedSpans("U", listOf(5L..15L)), spans)
    }

    @Test
    fun spansSurviveTheirStoredText() {
        val spans = null.withPaced("T", 100, 110).withPaced("T", 200, 210)
        assertEquals(spans.spans, decodeSpans(spans.encodeSpans()))
        assertEquals(emptyList<LongRange>(), decodeSpans(""))
        assertEquals(listOf(1L..2L), decodeSpans("1-2;x-3;5"))
    }
}
