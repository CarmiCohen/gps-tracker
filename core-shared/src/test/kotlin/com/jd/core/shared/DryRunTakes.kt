package com.jd.core.shared

import com.jd.core.shared.MotionLabel.EMPTY
import com.jd.core.shared.MotionLabel.KNOCK
import com.jd.core.shared.MotionLabel.OBJECT_OFF
import com.jd.core.shared.MotionLabel.OBJECT_ON
import com.jd.core.shared.MotionLabel.CHAIR_MOVED
import com.jd.core.shared.MotionLabel.SEATED_MOVE
import com.jd.core.shared.MotionLabel.SHIFT
import com.jd.core.shared.MotionLabel.SIT
import com.jd.core.shared.MotionLabel.STAND_UP
import com.jd.core.shared.MotionLabel.STILL_SEATED
import com.jd.core.shared.MotionSynth.Phase

/**
 * ISSUE-DEC1.6-O188: synthetic takes of the planned recording sessions (TESTS/record_session1.txt and
 * record_session2.txt), each movement at its own strength, for rehearsing the evaluation before the chair.
 */
object DryRunTakes {
    fun scaled(phases: List<Phase>, s: Double) =
        phases.map { it.copy(vertical = it.vertical * s, horizontal = it.horizontal * s, energy = it.energy * s, tiltStep = it.tiltStep * s) }

    fun knock(s: Double) = listOf(Phase(2, -2.0 * s, 1.0 * s, 3.0 * s), Phase(2, 0.3 * s, 0.3 * s, 0.3 * s))

    /** The empty chair rolled or turned: a long sway across, little up and down. */
    fun roll(s: Double) = listOf(Phase(15, 0.2 * s, 1.2 * s, 0.8 * s, tiltStep = 0.3 * s), Phase(3, 0.3 * s, 0.3 * s, 0.3 * s))

    private fun MotionSynth.moveAt(label: MotionLabel, s: Double) = move(label, scaled(MotionSynth.shape(label), s))

    fun sitTake(name: String, seed: Long, sit: Double, stand: Double): MotionRecording =
        MotionSynth(seed).rest(60, EMPTY)
            .moveAt(SIT, sit).rest(120, STILL_SEATED)
            .moveAt(STAND_UP, stand).rest(60, EMPTY)
            .recording(name)

    fun knockTake(name: String, seed: Long, strengths: List<Double>): MotionRecording {
        val synth = MotionSynth(seed).rest(60, EMPTY)
        strengths.forEach { synth.move(KNOCK, knock(it)).rest(80, EMPTY) }
        return synth.recording(name)
    }

    /** Sit, two shifts while seated, stand up. */
    fun shiftTake(name: String, seed: Long, sit: Double, shifts: List<Double>, stand: Double): MotionRecording {
        val synth = MotionSynth(seed).rest(50, EMPTY).moveAt(SIT, sit).rest(80, STILL_SEATED)
        shifts.forEach { synth.moveAt(SHIFT, it).rest(80, STILL_SEATED) }
        return synth.moveAt(STAND_UP, stand).rest(50, EMPTY).recording(name)
    }

    /** A bag put on the empty seat and taken off: the seat stays empty for the sit. */
    fun bagTake(name: String, seed: Long, on: Double, off: Double): MotionRecording =
        MotionSynth(seed).rest(60, EMPTY)
            .moveAt(OBJECT_ON, on).rest(100, EMPTY)
            .moveAt(OBJECT_OFF, off).rest(60, EMPTY)
            .recording(name)

    fun rollTake(name: String, seed: Long, strengths: List<Double>): MotionRecording {
        val synth = MotionSynth(seed).rest(60, EMPTY)
        strengths.forEach { synth.move(CHAIR_MOVED, roll(it)).rest(90, EMPTY) }
        return synth.recording(name)
    }

    /** Sit, swivel half round and roll the chair while seated (the same movement as an empty roll, the seat staying occupied), stand up. */
    fun wheelTake(name: String, seed: Long, sit: Double, moves: List<Double>, stand: Double): MotionRecording {
        val synth = MotionSynth(seed).rest(50, EMPTY).moveAt(SIT, sit).rest(80, STILL_SEATED)
        moves.forEach { synth.move(SEATED_MOVE, roll(it)).rest(80, STILL_SEATED) }
        return synth.moveAt(STAND_UP, stand).rest(50, EMPTY).recording(name)
    }

    fun longSeatedTake(name: String, seed: Long, sit: Double): MotionRecording =
        MotionSynth(seed).rest(60, EMPTY).moveAt(SIT, sit).rest(380, STILL_SEATED).recording(name)

    fun longEmptyTake(name: String, seed: Long): MotionRecording = MotionSynth(seed).rest(450, EMPTY).recording(name)

    val session1: List<MotionRecording> get() = listOf(
        sitTake("A01", 301, 1.0, 1.0),
        sitTake("A02", 302, 0.5, 0.6),
        sitTake("A03", 303, 1.6, 1.4),
        knockTake("C01", 304, listOf(0.4, 1.5, 0.8)),
        knockTake("C02", 305, listOf(1.2, 2.0, 0.5))
    )

    val session2: List<MotionRecording> get() = listOf(
        shiftTake("B01", 401, 1.0, listOf(1.0, 1.3), 1.0),
        shiftTake("B02", 402, 0.8, listOf(0.7, 1.5), 1.2),
        bagTake("D01", 403, 1.0, 1.0),
        bagTake("D02", 404, 0.7, 1.3),
        rollTake("R01", 405, listOf(1.0, 0.8)),
        rollTake("R02", 406, listOf(1.4, 0.6)),
        wheelTake("W01", 409, 1.0, listOf(1.0, 0.8), 1.0),
        wheelTake("W02", 410, 1.3, listOf(0.6, 1.3), 0.8),
        longSeatedTake("L01", 407, 1.2),
        longEmptyTake("L02", 408)
    )
}
