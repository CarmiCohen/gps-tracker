package com.jd.core.shared

import com.jd.core.shared.MotionLabel.EMPTY
import com.jd.core.shared.MotionLabel.KNOCK
import com.jd.core.shared.MotionLabel.OBJECT_OFF
import com.jd.core.shared.MotionLabel.OBJECT_ON
import com.jd.core.shared.MotionLabel.OTHER
import com.jd.core.shared.MotionLabel.SHIFT
import com.jd.core.shared.MotionLabel.SIT
import com.jd.core.shared.MotionLabel.STAND_UP
import com.jd.core.shared.MotionLabel.STILL_SEATED
import com.jd.core.shared.MotionSynth.Phase
import java.util.Random
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * ISSUE-DEC1.6-O188: the planned sessions' takes made hard to tell apart, at the sizes of the real chair traces
 * (100 ms vertical means up to about 1 m/s², a still seat about 0.07 m/s²): every phase of a movement with its own
 * length and size, a movement's first direction up or down at random, a gentle sit as strong as a knock, a long
 * thump among the knocks, a re-seat among the shifts, and small fidgets no one annotates while seated.
 */
object HardDryRunTakes {
    /** A thump on the seat: longer than a knock, as long as a quick part of a sit. */
    val thump = listOf(Phase(3, -1.2, 0.6, 1.5), Phase(3, 0.4, 0.3, 0.4))

    /** Half a rise and down again, annotated `SHIFT`. */
    val reSeat = listOf(Phase(4, 1.2, 1.2, 1.0, tiltStep = 1.0), Phase(4, -1.2, 0.8, 1.0, tiltStep = -1.0), Phase(3, 0.3, 0.3, 0.3))

    /** A seated person's small movement: about a tenth of a sit. */
    val fidget = listOf(Phase(2, 0.4, 0.5, 0.4))

    private class Take(seed: Long) {
        val synth = MotionSynth(seed)
        val random = Random(seed * 31 + 7)

        /**
         * Each phase its own length and strength; the tilt where the seat settles follows the load (the sitter's
         * weight, the bag), not how gently it was put on, so it varies a little per movement only.
         */
        fun vary(phases: List<Phase>, s: Double): List<Phase> {
            val load = 0.8 + 0.45 * random.nextDouble()
            return phases.map { p ->
                val size = s * (0.7 + 0.7 * random.nextDouble())
                p.copy(
                    rows = max(1, (p.rows * (0.6 + 0.9 * random.nextDouble())).roundToInt()),
                    vertical = p.vertical * size, horizontal = p.horizontal * size, energy = p.energy * size, tiltStep = p.tiltStep * load
                )
            }
        }

        fun sign() = if (random.nextBoolean()) 1.0 else -1.0

        fun move(label: MotionLabel, s: Double, phases: List<Phase> = MotionSynth.shape(label)) = apply {
            synth.move(label, vary(phases, s), sign())
        }

        fun rest(rows: Int, label: MotionLabel) = apply { synth.rest(rows, label) }

        /** [rows] of a still sitter with [fidgets] unannotated small movements spread through them. */
        fun seated(rows: Int, fidgets: Int) = apply {
            val part = rows / (fidgets + 1)
            synth.rest(part, STILL_SEATED)
            repeat(fidgets) { synth.unlabeled(vary(fidget, 0.5 + random.nextDouble()), sign()).rest(part) }
        }

        fun recording(name: String) = synth.recording(name)
    }

    private fun sitTake(name: String, seed: Long, sit: Double, stand: Double, fidgets: Int) =
        Take(seed).rest(60, EMPTY).move(SIT, sit).seated(120, fidgets).move(STAND_UP, stand).rest(60, EMPTY).recording(name)

    /** Knocks of [strengths]; a negative strength is a thump of that size. */
    private fun knockTake(name: String, seed: Long, strengths: List<Double>): MotionRecording {
        val take = Take(seed).rest(60, EMPTY)
        strengths.forEach { s ->
            if (s < 0) take.move(KNOCK, -s, thump) else take.move(KNOCK, s, DryRunTakes.knock(1.0))
            take.rest(80, EMPTY)
        }
        return take.recording(name)
    }

    /** Sit, a small shift and a re-seat in [reSeatFirst] order, stand up. */
    private fun shiftTake(name: String, seed: Long, sit: Double, reSeatFirst: Boolean, stand: Double): MotionRecording {
        val take = Take(seed).rest(50, EMPTY).move(SIT, sit).seated(80, 1)
        val shifts = listOf<Take.() -> Unit>({ move(SHIFT, 1.0) }, { move(SHIFT, 1.0, reSeat) })
        (if (reSeatFirst) shifts.reversed() else shifts).forEach { it(take); take.seated(80, 1) }
        return take.move(STAND_UP, stand).rest(50, EMPTY).recording(name)
    }

    private fun bagTake(name: String, seed: Long, on: Double, off: Double) =
        Take(seed).rest(60, EMPTY).move(OBJECT_ON, on).rest(100, EMPTY).move(OBJECT_OFF, off).rest(60, EMPTY).recording(name)

    private fun rollTake(name: String, seed: Long, strengths: List<Double>): MotionRecording {
        val take = Take(seed).rest(60, EMPTY)
        strengths.forEach { take.move(OTHER, it, DryRunTakes.roll(1.0)).rest(90, EMPTY) }
        return take.recording(name)
    }

    val session1: List<MotionRecording> get() = listOf(
        sitTake("HA01", 501, 1.0, 1.0, 2),
        sitTake("HA02", 502, 0.35, 0.4, 1),
        sitTake("HA03", 503, 1.8, 1.5, 2),
        knockTake("HC01", 504, listOf(0.3, 1.5, -0.6)),
        knockTake("HC02", 505, listOf(1.0, -0.4, 2.0))
    )

    val session2: List<MotionRecording> get() = listOf(
        shiftTake("HB01", 601, 1.0, false, 1.0),
        shiftTake("HB02", 602, 0.6, true, 0.8),
        bagTake("HD01", 603, 1.0, 1.0),
        bagTake("HD02", 604, 0.7, 1.3),
        rollTake("HR01", 605, listOf(1.0, 0.8)),
        rollTake("HR02", 606, listOf(1.4, 0.6)),
        Take(607).rest(60, EMPTY).move(SIT, 1.2).seated(380, 5).recording("HL01"),
        Take(608).rest(450, EMPTY).recording("HL02")
    )
}
