package com.jd.core.shared

import java.util.Random
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Synthetic demonstrations for the O188 tests (ISSUE-DEC1.6-O188): a calm seat with movements of a fixed
 * shape per label at known rows, so segmentation and alignment can be checked against the truth. With a [barometer]
 * each row carries its reading: the seat's height change as pressure, plus the sensor's noise and the weather's drift.
 */
class MotionSynth(
    seed: Long, private val restLevel: Double = 0.05, private val restJitter: Double = 0.01, private val barometer: Barometer? = null
) {
    private val random = Random(seed)

    /**
     * One phase of a movement: [rows] rows of these sizes (vertical signed); [pressureStep] in hPa, positive when the
     * seat goes down (a load put on it).
     */
    data class Phase(
        val rows: Int, val vertical: Double, val horizontal: Double, val energy: Double, val tiltStep: Double = 0.0,
        val pressureStep: Double = 0.0
    )

    /**
     * A phone barometer: [noiseHPa] per reading (about 0.5 Pa, a phone sensor's RMS noise without heavy filtering) and
     * a weather drift of [driftHPaPerMinute]; its own random numbers, so the motion rows are the same with or without it.
     */
    class Barometer(
        seed: Long, val noiseHPa: Double = 0.005, val driftHPaPerMinute: Double = 0.005, val levelHPa: Double = 1013.25
    ) {
        val random = Random(seed * 17 + 3)
    }

    data class Placed(val label: MotionLabel, val startRow: Int, val endRow: Int)

    val samples = ArrayList<FeatureSample>()
    val placed = ArrayList<Placed>()
    private var tilt = 0.0
    /** The seat's height change since the start, as pressure. */
    private var seatPressure = 0.0

    fun rest(rows: Int, label: MotionLabel? = null, level: Double = restLevel): MotionSynth {
        val start = samples.size
        repeat(rows) { add(Phase(1, 0.0, 0.0, 0.0), level) }
        if (label != null) placed += Placed(label, start, samples.size)
        return this
    }

    fun move(label: MotionLabel, phases: List<Phase> = shape(label), sign: Double = 1.0): MotionSynth {
        val start = samples.size
        unlabeled(phases, sign)
        placed += Placed(label, start, samples.size)
        return this
    }

    /** A movement no one annotates, e.g. a sitter's fidget inside a quiet state. */
    fun unlabeled(phases: List<Phase>, sign: Double = 1.0): MotionSynth {
        phases.forEach { p ->
            repeat(p.rows) { add(p.copy(vertical = p.vertical * sign, tiltStep = p.tiltStep / p.rows, pressureStep = p.pressureStep / p.rows), restLevel) }
        }
        return this
    }

    private fun add(p: Phase, level: Double) {
        fun noisy(x: Double) = x * (1 + 0.1 * random.nextGaussian())
        tilt += p.tiltStep + 0.005 * random.nextGaussian()
        seatPressure += p.pressureStep
        val pressure = barometer?.let { b ->
            b.levelHPa + seatPressure + b.driftHPaPerMinute * samples.size / 600.0 + b.noiseHPa * b.random.nextGaussian()
        }
        val calm = abs(level + restJitter * random.nextGaussian())
        val direction = if (p.vertical < 0) -1.0 else 1.0
        val vertical = direction * (noisy(abs(p.vertical)) + 0.3 * calm * random.nextGaussian())
        val horizontal = abs(noisy(p.horizontal)) + calm * 0.5
        samples += FeatureSample(
            timeMs = samples.size * 100L,
            verticalMean = vertical * 0.5,
            verticalPeak = vertical + if (vertical >= 0) calm else -calm,
            horizontalMean = horizontal * 0.5,
            horizontalPeak = horizontal + calm,
            energy = abs(noisy(p.energy)) + calm,
            tiltDegrees = abs(tilt),
            pressureHPa = pressure,
            // The seat tilts about one axis, so the tilt is the angle from the take's start.
            down = Direction(sin(Math.toRadians(tilt)), 0.0, cos(Math.toRadians(tilt)))
        )
    }

    fun recording(name: String, annotation: List<MotionLabel> = placed.map { it.label }) =
        MotionRecording(name, emptyMap(), samples.toList(), annotation)

    companion object {
        /** A sitter lowers the seat about 3.5 cm: the pressure rises this much. */
        const val SIT_PRESSURE_HPA = 0.004
        /** A bag lowers it about 1 cm. */
        const val BAG_PRESSURE_HPA = 0.001

        fun shape(label: MotionLabel): List<Phase> = when (label) {
            MotionLabel.SIT -> listOf(
                Phase(4, -3.0, 0.5, 2.0, tiltStep = 3.0, pressureStep = SIT_PRESSURE_HPA), Phase(6, 0.5, 1.5, 1.0), Phase(5, 0.3, 0.3, 0.3)
            )
            MotionLabel.STAND_UP -> listOf(
                Phase(5, 0.5, 2.5, 1.8), Phase(4, 3.0, 0.5, 2.0, tiltStep = -3.0, pressureStep = -SIT_PRESSURE_HPA), Phase(4, 0.3, 0.3, 0.3)
            )
            MotionLabel.SHIFT -> listOf(Phase(5, 0.3, 0.8, 0.5))
            MotionLabel.OBJECT_ON -> listOf(Phase(2, -1.5, 0.2, 2.5, tiltStep = 0.5, pressureStep = BAG_PRESSURE_HPA), Phase(3, 0.2, 0.1, 0.2))
            MotionLabel.OBJECT_OFF -> listOf(Phase(6, 0.6, 2.0, 0.6, tiltStep = -0.5, pressureStep = -BAG_PRESSURE_HPA), Phase(3, 0.2, 0.1, 0.2))
            else -> listOf(Phase(5, 1.0, 1.0, 1.0))
        }

        /** A recording of rest, the labels' movements with rest between them, then rest; gaps vary with [seed]. */
        fun demoSynth(seed: Long, labels: List<MotionLabel>): MotionSynth {
            val synth = MotionSynth(seed)
            val random = Random(seed + 1)
            synth.rest(40 + random.nextInt(40))
            labels.forEach { synth.move(it).rest(60 + random.nextInt(80)) }
            return synth
        }

        fun demo(seed: Long, labels: List<MotionLabel>, scale: Double = 1.0): MotionRecording {
            val rec = demoSynth(seed, labels).recording("demo$seed")
            return if (scale == 1.0) rec else rec.copy(samples = rec.samples.map { it.scaled(scale) })
        }

        fun FeatureSample.scaled(f: Double) = copy(
            verticalMean = verticalMean * f, verticalPeak = verticalPeak * f,
            horizontalMean = horizontalMean * f, horizontalPeak = horizontalPeak * f,
            energy = energy * f, tiltDegrees = tiltDegrees * f
        )
    }
}
