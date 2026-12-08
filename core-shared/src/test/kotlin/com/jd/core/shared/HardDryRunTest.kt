package com.jd.core.shared

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * ISSUE-DEC1.6-O188: sessions 1 and 2 rehearsed on takes made hard to tell apart ([HardDryRunTakes]). Every sit and
 * stand-up must be found, none extra (a gentle sit beside knocks and thumps, a re-seat beside stand-ups). Labels that
 * keep the seat's state may be confused: a fidget with a shift, a bag put on the seat with a knock.
 */
class HardDryRunTest {
    @Test
    fun `hard takes of sessions 1 and 2 keep every seat change`() {
        val takes = HardDryRunTakes.session1 + HardDryRunTakes.session2
        val report = RecordingEvaluation.evaluate(takes)
        assertTrue(report.text, report.summary.startsWith("${takes.size} recordings, poor fits 0;"))
        assertTrue(report.text, report.summary.endsWith("seat changes right in ${takes.size}/${takes.size}"))
        // A sample of the evaluation's timelines page, to look at in a browser.
        File("build").takeIf { it.isDirectory }?.let { File(it, "hard-dry-run-timelines.html").writeText(report.html, Charsets.UTF_8) }
    }
}
