package com.jd.core.shared

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * ISSUE-DEC1.6-O188: sessions 1 and 2 rehearsed on takes made hard to tell apart ([HardDryRunTakes]). Every sit and
 * stand-up must be found, none extra (a gentle sit beside knocks and thumps, a re-seat beside stand-ups). A bag put on
 * or taken off is told from a knock by the seat settling elsewhere after it ([MotionRowFeatures.SETTLE_SHIFT]); an
 * unannotated fidget may still be found as a shift (harmless: it keeps the seat's state).
 */
class HardDryRunTest {
    @Test
    fun `hard takes of sessions 1 and 2 keep every seat change`() {
        val takes = HardDryRunTakes.session1 + HardDryRunTakes.session2
        val report = RecordingEvaluation.evaluate(takes)
        assertTrue(report.text, report.summary.startsWith("${takes.size} recordings, poor fits 0;"))
        // Only the fidget found as a shift may differ.
        val exact = Regex("exact (\\d+)/").find(report.summary)!!.groupValues[1].toInt()
        assertTrue(report.text, exact >= takes.size - 1)
        assertTrue(report.text, report.summary.endsWith("seat changes right in ${takes.size}/${takes.size}"))
        // The bag takes: on and off found as such, not as knocks.
        listOf("HD01", "HD02").forEach { name ->
            val line = report.text.lines().first { it.startsWith("  $name: ") }
            val (typed, found) = line.substringAfter(": ").split(" -> ")
            assertTrue(report.text, typed == found)
        }
        // A sample of the evaluation's timelines page, to look at in a browser.
        File("build").takeIf { it.isDirectory }?.let { File(it, "hard-dry-run-timelines.html").writeText(report.html, Charsets.UTF_8) }
    }
}
