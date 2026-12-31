package com.jd.core.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** ISSUE-DEC30.0-O371: the barometer's 10 s lines and the trace around a barometric lift candidate. */
class PressureLogTest {

    private val lines = mutableListOf<String>()
    private val log = PressureLog(onLine = { lines += it }, traceBeforeMs = 10_000L, traceAfterMs = 5_000L)

    /** Samples at 5 Hz from [fromMs] for [durationMs]; [hPa] and [gap] by time. */
    private fun feed(fromMs: Long, durationMs: Long, hPa: (Long) -> Double, gap: (Long) -> Double? = { 0.0 }) {
        var t = fromMs
        while (t < fromMs + durationMs) {
            log.onSample(hPa(t), gap(t), t)
            t += 200L
        }
    }

    @Test
    fun eachWindowGivesOneSummaryLineWithTheSwingAndTheGap() {
        // 0.1 hPa between the window's lowest and highest sample: about 83 cm.
        feed(0, 10_200, { t -> if (t < 5_000) 1013.25 else 1013.15 }, { -0.3 })
        assertEquals(1, lines.size)
        val line = lines.single()
        assertTrue(line, line.contains("min/max 1013.150/1013.250"))
        assertTrue(line, line.contains("swing 83 cm"))
        assertTrue(line, line.contains("lift gap -30 cm"))
    }

    @Test
    fun aWindowWhileNotArmedHasNoGap() {
        feed(0, 10_200, { 1013.25 }, { null })
        assertTrue(lines.single(), lines.single().endsWith("lift gap -"))
    }

    @Test
    fun aCandidateLogsTheSecondsBeforeAndAfterIt() {
        // Level for 12 s, then 1 m up (0.12 hPa) with the gap over the lift's limit, held for 8 s.
        feed(0, 12_000, { 1013.25 })
        feed(12_000, 8_000, { 1013.13 }, { 1.0 })
        val traces = lines.filter { it.startsWith("Lift candidate") }
        assertEquals(traces.toString(), 2, traces.size)
        val before = traces[0].substringAfterLast("candidate: ").split(",").map { it.trim().toInt() }
        assertTrue(traces[0], traces[0].startsWith("Lift candidate: gap 100 cm;"))
        assertTrue("$before", before.size in 9..11)
        assertTrue("$before", before.all { it == -100 }) // The room 1 m below the candidate's height.
        val after = traces[1].substringAfterLast("candidate: ").split(",").map { it.trim().toInt() }
        assertTrue("$after", after.isNotEmpty() && after.all { it == 0 })
    }

    @Test
    fun aGapStayingOverTheLimitIsOneCandidate() {
        feed(0, 2_000, { 1013.25 })
        feed(2_000, 20_000, { 1013.13 }, { 1.0 })
        assertEquals(2, lines.count { it.startsWith("Lift candidate") }) // One before, one after.
    }
}
