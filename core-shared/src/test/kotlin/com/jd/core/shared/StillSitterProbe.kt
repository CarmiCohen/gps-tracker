package com.jd.core.shared

import java.io.File
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Offline probe (ISSUE-DEC1.6-O188): can a still sitter be told from an empty seat by tiny movements? For every
 * aligned EMPTY and STILL_SEATED stretch of the takes in RECORDINGS/ (1 s trimmed at each end, away from the
 * movements) it measures the sway of gravity's direction (breathing, posture) and the vertical motion (pulse),
 * each detrended, as RMS and as the share in its band; run by `:core-shared:probeStillSitter`.
 */
object StillSitterProbe {
    private const val TRIM_ROWS = 10
    private const val MIN_ROWS = 30

    data class Stretch(
        val take: String, val label: MotionLabel, val seconds: Double,
        val swayMdeg: Double, val swayBreathMdeg: Double,
        val verticalMms2: Double, val verticalPulseMms2: Double,
        val vibration: Double, val energy: Double
    )

    fun stretches(recordings: List<MotionRecording>, periodMs: Long = 100): List<Stretch> {
        val trained = SequenceTrainer.train(recordings)
        val rate = 1000.0 / periodMs
        return trained.recordings.flatMap { a ->
            val spans = a.spans ?: return@flatMap emptyList()
            spans.filter { it.label == MotionLabel.EMPTY || it.label == MotionLabel.STILL_SEATED }.mapNotNull { span ->
                val from = span.startRow + TRIM_ROWS
                val to = span.endRow - TRIM_ROWS
                if (to - from < MIN_ROWS) return@mapNotNull null
                val rows = a.recording.samples.subList(from, to)
                if (rows.any { it.down == null }) return@mapNotNull null
                val (u, v) = swayAxes(rows.map { it.down!! })
                val vertical = rows.map { it.verticalMean }
                Stretch(
                    a.recording.name, span.label!!, rows.size / rate,
                    swayMdeg = 1000.0 * sqrt(rms2(detrend(u)) + rms2(detrend(v))),
                    swayBreathMdeg = 1000.0 * sqrt(bandPower(detrend(u), rate, 0.1, 0.7) + bandPower(detrend(v), rate, 0.1, 0.7)),
                    verticalMms2 = 1000.0 * sqrt(rms2(detrend(vertical))),
                    verticalPulseMms2 = 1000.0 * sqrt(bandPower(detrend(vertical), rate, 0.7, 2.5)),
                    vibration = median(rows.mapNotNull { it.vibration }),
                    energy = median(rows.map { it.energy })
                )
            }
        }
    }

    /** Gravity's direction as two small angles (degrees) across the stretch's mean direction. */
    private fun swayAxes(down: List<Direction>): Pair<List<Double>, List<Double>> {
        val m = Direction.mean(down) ?: return down.map { 0.0 } to down.map { 0.0 }
        // Two unit axes perpendicular to the mean.
        val helper = if (kotlin.math.abs(m.x) < 0.9) doubleArrayOf(1.0, 0.0, 0.0) else doubleArrayOf(0.0, 1.0, 0.0)
        val e1 = normalize(cross(doubleArrayOf(m.x, m.y, m.z), helper))
        val e2 = cross(doubleArrayOf(m.x, m.y, m.z), e1)
        val toDeg = 180.0 / PI
        return down.map { (it.x * e1[0] + it.y * e1[1] + it.z * e1[2]) * toDeg } to
            down.map { (it.x * e2[0] + it.y * e2[1] + it.z * e2[2]) * toDeg }
    }

    private fun cross(a: DoubleArray, b: DoubleArray) =
        doubleArrayOf(a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])

    private fun normalize(a: DoubleArray): DoubleArray {
        val n = sqrt(a.sumOf { it * it })
        return DoubleArray(3) { a[it] / n }
    }

    private fun detrend(x: List<Double>): DoubleArray {
        val n = x.size
        val tMean = (n - 1) / 2.0
        val xMean = x.average()
        var num = 0.0; var den = 0.0
        for (i in 0 until n) { num += (i - tMean) * (x[i] - xMean); den += (i - tMean) * (i - tMean) }
        val slope = if (den == 0.0) 0.0 else num / den
        return DoubleArray(n) { x[it] - xMean - slope * (it - tMean) }
    }

    private fun rms2(x: DoubleArray) = x.sumOf { it * it } / x.size

    /** Mean square of [x] in [lowHz, highHz] (Hann window, power corrected), by a direct Fourier sum. */
    private fun bandPower(x: DoubleArray, rate: Double, lowHz: Double, highHz: Double): Double {
        val n = x.size
        val w = DoubleArray(n) { 0.5 - 0.5 * cos(2 * PI * it / (n - 1)) }
        val wPower = w.sumOf { it * it } / n
        var total = 0.0
        for (k in 1 until n / 2) {
            val f = k * rate / n
            if (f < lowHz || f > highHz) continue
            var re = 0.0; var im = 0.0
            for (i in 0 until n) { val a = 2 * PI * k * i / n; re += x[i] * w[i] * cos(a); im -= x[i] * w[i] * sin(a) }
            total += 2 * (re * re + im * im) / (n.toDouble() * n)
        }
        return total / wPower
    }

    private fun median(x: List<Double>): Double {
        if (x.isEmpty()) return Double.NaN
        val s = x.sorted()
        return if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2
    }

    fun report(stretches: List<Stretch>): String {
        val sb = StringBuilder()
        sb.append("take  label         s     sway mdeg  breath mdeg  vert mm/s2  pulse mm/s2  vibration  energy\n")
        stretches.forEach {
            sb.append(String.format(Locale.US, "%-5s %-12s %5.1f  %9.1f  %11.1f  %10.1f  %11.1f  %9.4f  %6.4f\n",
                it.take, it.label, it.seconds, it.swayMdeg, it.swayBreathMdeg, it.verticalMms2, it.verticalPulseMms2, it.vibration, it.energy))
        }
        sb.append("\nmedians (n):\n")
        listOf(MotionLabel.EMPTY, MotionLabel.STILL_SEATED).forEach { label ->
            val s = stretches.filter { it.label == label }
            sb.append(String.format(Locale.US, "%-12s n=%2d  sway %.1f  breath %.1f  vert %.1f  pulse %.1f  vibration %.4f  energy %.4f\n",
                label, s.size, median(s.map { it.swayMdeg }), median(s.map { it.swayBreathMdeg }), median(s.map { it.verticalMms2 }),
                median(s.map { it.verticalPulseMms2 }), median(s.map { it.vibration }), median(s.map { it.energy })))
        }
        // Per feature: each state's range, and how many stretches fall inside the other state's range.
        sb.append("\nranges (min to max), overlap:\n")
        val empty = stretches.filter { it.label == MotionLabel.EMPTY }
        val seated = stretches.filter { it.label == MotionLabel.STILL_SEATED }
        listOf<Pair<String, (Stretch) -> Double>>(
            "sway" to { it.swayMdeg }, "breath" to { it.swayBreathMdeg }, "vert" to { it.verticalMms2 },
            "pulse" to { it.verticalPulseMms2 }, "vibration" to { it.vibration }, "energy" to { it.energy }
        ).forEach { (name, f) ->
            val e = empty.map(f).filter { !it.isNaN() }
            val s = seated.map(f).filter { !it.isNaN() }
            if (e.isEmpty() || s.isEmpty()) return@forEach
            val sInE = s.count { it in e.min()..e.max() }
            val eInS = e.count { it in s.min()..s.max() }
            sb.append(String.format(Locale.US, "%-9s EMPTY %.4f to %.4f  STILL_SEATED %.4f to %.4f  seated inside empty %d/%d, empty inside seated %d/%d\n",
                name, e.min(), e.max(), s.min(), s.max(), sInE, s.size, eInS, e.size))
        }
        return sb.toString()
    }
}

fun main(args: Array<String>) {
    val dir = File(args.firstOrNull() ?: "RECORDINGS")
    println(StillSitterProbe.report(StillSitterProbe.stretches(RecordingEvaluation.load(dir))))
}
