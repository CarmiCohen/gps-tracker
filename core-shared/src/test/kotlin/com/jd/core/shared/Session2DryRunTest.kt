package com.jd.core.shared

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ISSUE-DEC1.6-O188: session 2 of TESTS/record_session2.txt rehearsed on synthetic takes, evaluated together with
 * session 1 as RECORDINGS/ will hold both: shifts while seated, a bag on and off the empty seat, the empty chair
 * rolled, the chair swivelled and rolled with a sitter (OTHER, never a stand-up), a long still sitter and a long empty seat. Each take must be recognised from all the others.
 */
class Session2DryRunTest {
    @Test
    fun `sessions 1 and 2 takes are each recognised from the others`() {
        val takes = DryRunTakes.session1 + DryRunTakes.session2
        val report = RecordingEvaluation.evaluate(takes)
        assertTrue(report.text, report.summary.startsWith("${takes.size} recordings, poor fits 0; leave one out: exact ${takes.size}/${takes.size}"))
    }
}
