package com.jd.core.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** ISSUE-JAN1.11-O388: the sky's per-second trace around a candidate fall. */
class SkyTraceTest {

    private val lines = mutableListOf<String>()
    private val trace = SkyTrace(lines::add)

    private fun sky(level: Float) = (1..4).map { SkySatellite(it, 1575, level, it * 90f) }

    private fun second(s: Int, level: Float, gain: Float = 6f, measured: Boolean = true) = SkyTrace.Second(
        atMs = s * 1000L,
        sky = sky(level),
        measured = if (measured) (1..4).associate { SkySignal(it, 1575) to level } else null,
        gains = mapOf(1575 to gain),
        fixAgeS = 1,
        fixAccuracyM = 4f
    )

    @Test
    fun aSteadySkyLogsNothing() {
        for (s in 0..200) trace.onSecond(second(s, 35f))
        assertTrue(lines.isEmpty())
    }

    @Test
    fun aStatusFallLogsTheMinuteBeforeAndTheHalfMinuteAfter() {
        for (s in 0..69) trace.onSecond(second(s, 35f))
        trace.onSecond(second(70, 0f, measured = false))
        assertEquals("Sky trace: candidate, 1575 MHz status 35 -> 0 dB-Hz", lines[0])
        assertEquals("Sky trace: before, 61 s, oldest first", lines[1])
        assertTrue(lines[2], lines[2].startsWith("Sky trace: 1575 MHz status n/dB-Hz 4/35,") && lines[2].endsWith(",0/0"))
        assertTrue("The stopped measurements read -", lines[3].endsWith(",4/35,-"))
        assertTrue(lines[4].startsWith("Sky trace: 1575 MHz gain dB 6.0,"))
        assertTrue(lines[5].startsWith("Sky trace: fix age s/accuracy m 1/4,"))
        assertEquals(6, lines.size)

        for (s in 71..99) trace.onSecond(second(s, 0f))
        assertEquals(6, lines.size)
        trace.onSecond(second(100, 0f))
        assertEquals("Sky trace: after, 31 s, oldest first", lines[6])
    }

    @Test
    fun aBandOfFewSatellitesFallingIsNoCandidate() {
        // The A15 indoors: two satellites in a band, then none.
        fun few(s: Int, level: Float) = second(s, 35f).copy(sky = sky(35f) + (5..6).map { SkySatellite(it, 1561, level, 0f) })
        for (s in 0..69) trace.onSecond(few(s, 34f))
        trace.onSecond(few(70, 0f))
        assertTrue(lines.toString(), lines.isEmpty())
    }

    @Test
    fun aGainFallIsACandidateAndASecondOneWithinTenMinutesIsNot() {
        for (s in 0..69) trace.onSecond(second(s, 35f))
        trace.onSecond(second(70, 35f, gain = 0f))
        assertEquals("Sky trace: candidate, 1575 MHz gain 6.0 -> 0.0 dB", lines[0])
        for (s in 71..200) trace.onSecond(second(s, 35f))
        lines.clear()
        trace.onSecond(second(201, 35f, gain = 0f))
        assertTrue(lines.isEmpty())
    }

    @Test
    fun aMarkStartsATraceOrIsNotedInThePendingOne() {
        for (s in 0..69) trace.onSecond(second(s, 35f))
        trace.mark("jamming alarm: x", 70_000L)
        assertEquals("Sky trace: candidate, jamming alarm: x", lines[0])
        trace.mark("no jammer: y", 75_000L)
        assertEquals("Sky trace: also no jammer: y, 5 s after the candidate", lines.last())
    }

    @Test
    fun aStoppedEngineReadsAsDashes() {
        for (s in 0..69) trace.onSecond(second(s, 35f))
        trace.onSecond(SkyTrace.Second(70_000L, null, null, null, null, null))
        trace.mark("jamming alarm: x", 70_000L)
        val status = lines.first { it.startsWith("Sky trace: 1575 MHz status") }
        assertTrue(status, status.endsWith(",4/35,-"))
        assertTrue(lines.last().endsWith(",1/4,-"))
    }
}
