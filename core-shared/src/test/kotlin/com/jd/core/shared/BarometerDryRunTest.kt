package com.jd.core.shared

import com.jd.core.shared.HardDryRunTakes.Seat
import com.jd.core.shared.MotionLabel.EMPTY
import com.jd.core.shared.MotionLabel.KNOCK
import com.jd.core.shared.MotionLabel.SIT
import com.jd.core.shared.MotionLabel.STAND_UP
import com.jd.core.shared.MotionLabel.STILL_SEATED
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

/**
 * ISSUE-DEC1.6-O188 part 4: the barometer's settled pressure change ([MotionRowFeatures.SETTLE_PRESSURE]) on synthetic
 * takes with a phone barometer's noise and drift ([MotionSynth.Barometer]): it must not cost the hard takes anything,
 * and it must tell a sit from a knock where the motion cannot.
 */
class BarometerDryRunTest {

    @Test
    fun `the hard takes with a barometer keep every seat change`() {
        val takes = HardDryRunTakes.session1(Seat(barometer = true)) + HardDryRunTakes.session2(Seat(barometer = true))
        val report = RecordingEvaluation.evaluate(takes)
        assertTrue(report.text, report.summary.startsWith("${takes.size} recordings, poor fits 0;"))
        val exact = Regex("exact (\\d+)/").find(report.summary)!!.groupValues[1].toInt()
        // Exact on synthetic takes is a weak signal (O212): up to two unannotated fidgets found as shifts or knocks.
        assertTrue(report.text, exact >= takes.size - 2)
        assertTrue(report.text, report.summary.endsWith("seat changes right in ${takes.size}/${takes.size}"))
    }

    /** A sit that moves like a knock, on a seat that does not tilt: only the seat going down tells it apart. */
    private fun sitLikeKnock(s: Double) =
        DryRunTakes.knock(s).mapIndexed { i, p -> if (i == 0) p.copy(pressureStep = MotionSynth.SIT_PRESSURE_HPA) else p }

    private val levelStandUp = MotionSynth.shape(STAND_UP).map { it.copy(tiltStep = 0.0) }

    private fun synth(seed: Long, barometer: Boolean) = MotionSynth(seed, barometer = if (barometer) MotionSynth.Barometer(seed) else null)

    private fun strength(random: Random) = 0.6 + 0.8 * random.nextDouble()

    private fun training(barometer: Boolean): List<MotionRecording> {
        val sits = (0 until 4).map { k ->
            val r = Random(700L + k)
            synth(700L + k, barometer).rest(60, EMPTY).move(SIT, sitLikeKnock(strength(r))).rest(120, STILL_SEATED)
                .move(STAND_UP, levelStandUp).rest(60, EMPTY).recording("S$k")
        }
        val knocks = (0 until 3).map { k ->
            val r = Random(710L + k)
            val take = synth(710L + k, barometer).rest(60, EMPTY)
            repeat(3) { take.move(KNOCK, DryRunTakes.knock(strength(r))).rest(80, EMPTY) }
            take.recording("K$k")
        }
        return sits + knocks
    }

    /**
     * The first movement found in each of 20 new takes of a sit, or a knock, and the quiet after it: no stand-up
     * follows, so the seat's state cannot tell the sit afterwards.
     */
    private fun firstMovements(barometer: Boolean, sit: Boolean): List<MotionLabel?> {
        val model = SequenceTrainer.train(training(barometer)).model
        return (0 until 20).map { k ->
            val seed = 800L + k
            val r = Random(seed)
            val take = synth(seed, barometer).rest(60, EMPTY)
            if (sit) take.move(SIT, sitLikeKnock(strength(r))).rest(80, STILL_SEATED)
            else take.move(KNOCK, DryRunTakes.knock(strength(r))).rest(80, EMPTY)
            model.decode(take.samples, startOccupied = false).mapNotNull { it.label }.firstOrNull { it != EMPTY && it != STILL_SEATED }
        }
    }

    @Test
    fun `a sit that moves like a knock is told apart by the seat going down`() {
        // Without a barometer the motion alone gives the same answers for sits and knocks: a guess.
        assertEquals(firstMovements(barometer = false, sit = true), firstMovements(barometer = false, sit = false))
        val sits = firstMovements(barometer = true, sit = true)
        val knocks = firstMovements(barometer = true, sit = false)
        assertTrue("sits $sits", sits.count { it == SIT } >= 15)
        assertTrue("knocks $knocks", knocks.count { it == KNOCK } >= 15)
    }
}
