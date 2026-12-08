package com.jd.core.shared

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ISSUE-DEC1.6-O188: session 1 of TESTS/record_session1.txt rehearsed on synthetic takes ([DryRunTakes.session1]):
 * three sit takes of different strength (normal, gentle, drop-in) and two takes of three knocks of different strength.
 * Each take must be recognised from the other four, so an empty seat and a still sitter, alike in motion, are told
 * apart by the sit or stand-up before them, and a movement's strength does not decide its label.
 */
class Session1DryRunTest {
    @Test
    fun `session 1 takes are each recognised from the others`() {
        val report = RecordingEvaluation.evaluate(DryRunTakes.session1)
        assertTrue(report.text, report.summary.startsWith("5 recordings, poor fits 0; leave one out: exact 5/5"))
    }
}
