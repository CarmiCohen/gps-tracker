package com.jd.core.shared

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * ISSUE-DEC1.6-O188: sessions 1 and 2 rehearsed on takes made hard to tell apart ([HardDryRunTakes]). Every sit and
 * stand-up must be found, none extra (a gentle sit beside knocks and thumps, a re-seat beside stand-ups). A bag put on
 * or taken off is told from a knock by the seat settling elsewhere after it ([MotionRowFeatures.SETTLE_SHIFT]); an
 * unannotated fidget may still be found as a shift or a knock (harmless: both keep the seat's state).
 */
class HardDryRunTest {
    @Test
    fun `hard takes of sessions 1 and 2 keep every seat change`() {
        val takes = HardDryRunTakes.session1 + HardDryRunTakes.session2
        val report = RecordingEvaluation.evaluate(takes)
        assertTrue(report.text, report.summary.startsWith("${takes.size} recordings, poor fits 0;"))
        // Only fidgets found as shifts or knocks while seated may differ: every annotated shift found, nothing else extra.
        report.text.lines().filter { it.contains(" -> ") }.forEach { line ->
            val (typed, found) = line.substringAfter(": ").split(" -> ").map { it.substringBefore("  ").split(",") }
            assertTrue(report.text, withoutShifts(typed) == withoutShifts(seatedKnocksAsShifts(found)))
            assertTrue(report.text, found.count { it == "SHIFT" } >= typed.count { it == "SHIFT" })
        }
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

    /** A knock between two still-seated spans is a fidget, counted as a shift. */
    private fun seatedKnocksAsShifts(labels: List<String>): List<String> = labels.mapIndexed { i, l ->
        if (l == "KNOCK" && labels.getOrNull(i - 1) == "STILL_SEATED" && labels.getOrNull(i + 1) == "STILL_SEATED") "SHIFT" else l
    }

    /** The labels with the shifts left out and the still sitting around them joined into one. */
    private fun withoutShifts(labels: List<String>): List<String> =
        labels.filter { it != "SHIFT" }.fold(emptyList()) { acc, l -> if (acc.lastOrNull() == l) acc else acc + l }
}
