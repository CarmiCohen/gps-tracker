package com.jd.app.monitor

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
