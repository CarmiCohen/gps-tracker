package com.jd.core.shared

import com.jd.core.shared.MotionLabel.EMPTY
import com.jd.core.shared.MotionLabel.KNOCK
import com.jd.core.shared.MotionLabel.SIT
import com.jd.core.shared.MotionLabel.STAND_UP
import com.jd.core.shared.MotionLabel.STILL_SEATED
import com.jd.core.shared.MotionSynth.Phase
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ISSUE-DEC1.6-O188: session 1 of TESTS/record_session1.txt rehearsed on synthetic takes: three sit takes of
 * different strength (normal, gentle, drop-in) and two takes of three knocks of different strength. Each take must
 * be recognised from the other four, so an empty seat and a still sitter, alike in motion, are told apart by the
 * sit or stand-up before them, and a movement's strength does not decide its label.
 */
class Session1DryRunTest {
    private fun scaled(phases: List<Phase>, s: Double) =
        phases.map { it.copy(vertical = it.vertical * s, horizontal = it.horizontal * s, energy = it.energy * s, tiltStep = it.tiltStep * s) }

    private fun knock(s: Double) = listOf(Phase(2, -2.0 * s, 1.0 * s, 3.0 * s), Phase(2, 0.3 * s, 0.3 * s, 0.3 * s))

    private fun sitTake(name: String, seed: Long, sit: Double, stand: Double): MotionRecording =
        MotionSynth(seed).rest(60, EMPTY)
            .move(SIT, scaled(MotionSynth.shape(SIT), sit)).rest(120, STILL_SEATED)
            .move(STAND_UP, scaled(MotionSynth.shape(STAND_UP), stand)).rest(60, EMPTY)
            .recording(name)

    private fun knockTake(name: String, seed: Long, strengths: List<Double>): MotionRecording {
        val synth = MotionSynth(seed).rest(60, EMPTY)
        strengths.forEach { synth.move(KNOCK, knock(it)).rest(80, EMPTY) }
        return synth.recording(name)
    }

    @Test
    fun `session 1 takes are each recognised from the others`() {
        val session = listOf(
            sitTake("A01", 301, 1.0, 1.0),
            sitTake("A02", 302, 0.5, 0.6),
            sitTake("A03", 303, 1.6, 1.4),
            knockTake("C01", 304, listOf(0.4, 1.5, 0.8)),
            knockTake("C02", 305, listOf(1.2, 2.0, 0.5))
        )
        val report = RecordingEvaluation.evaluate(session)
        assertTrue(report.text, report.summary.startsWith("5 recordings, poor fits 0; leave one out: exact 5/5"))
    }
}
