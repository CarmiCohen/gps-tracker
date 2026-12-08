package com.jd.core.shared

import kotlin.math.abs
import kotlin.math.asinh
import kotlin.math.max

/** A pulled demonstration (ISSUE-DEC1.6-O188): its header, its rows and the user's ordered labels. */
data class MotionRecording(
    val name: String,
    val header: Map<String, String>,
    val samples: List<FeatureSample>,
    val annotation: List<MotionLabel>
)

/** Reads back what [FeatureBuffer.toCsv] wrote, plus the `annotation=` header line (ISSUE-DEC1.6-O188). */
object FeatureCsv {
    fun parse(name: String, text: String): MotionRecording {
        val header = LinkedHashMap<String, String>()
        val samples = ArrayList<FeatureSample>()
        var columnsSeen = false
        text.lineSequence().forEachIndexed { index, raw ->
            val line = raw.trim()
            when {
                line.isEmpty() -> Unit
                line.startsWith("#") -> {
                    val pair = line.removePrefix("#").trim()
                    val eq = pair.indexOf('=')
                    if (eq > 0) header[pair.substring(0, eq).trim()] = pair.substring(eq + 1).trim()
                }
                !columnsSeen -> {
                    require(line == FeatureBuffer.CSV_COLUMNS) { "$name: unexpected column line '$line'" }
                    columnsSeen = true
                }
                else -> samples += parseRow(name, index + 1, line)
            }
        }
        require(columnsSeen) { "$name: no column line" }
        return MotionRecording(name, header, samples, parseAnnotation(header["annotation"].orEmpty()))
    }

    /** Comma-separated label names, any case; an unknown name is an error, not skipped. */
    fun parseAnnotation(text: String): List<MotionLabel> =
        text.split(',').map { it.trim() }.filter { it.isNotEmpty() }.map { token ->
            MotionLabel.entries.firstOrNull { it.name == token.uppercase() }
                ?: throw IllegalArgumentException("unknown label '$token'")
        }

    private fun parseRow(name: String, lineNumber: Int, line: String): FeatureSample {
        val cells = line.split(',')
        require(cells.size == 8) { "$name line $lineNumber: ${cells.size} cells, 8 expected" }
        fun number(i: Int) = cells[i].trim().toDouble()
        return FeatureSample(
            timeMs = cells[0].trim().toLong(),
            verticalMean = number(1),
            verticalPeak = number(2),
            horizontalMean = number(3),
            horizontalPeak = number(4),
            energy = number(5),
            tiltDegrees = number(6),
            pressureHPa = cells[7].trim().takeIf { it.isNotEmpty() }?.toDouble()
        )
    }
}

/**
 * Per-row observations for the sequence models (ISSUE-DEC1.6-O188). Only sizes, never signs, so a
 * movement that begins up or down gives the same row; tilt and pressure as their change since the last row.
 */
object MotionRowFeatures {
    const val ENERGY = 0
    const val TILT_STEP = 5
    const val SIZE = 7

    fun raw(samples: List<FeatureSample>): List<DoubleArray> = samples.mapIndexed { i, s ->
        val prev = if (i > 0) samples[i - 1] else s
        val pressureNow = s.pressureHPa
        val pressureBefore = prev.pressureHPa
        doubleArrayOf(
            s.energy,
            abs(s.verticalMean),
            abs(s.verticalPeak),
            s.horizontalMean,
            s.horizontalPeak,
            abs(s.tiltDegrees - prev.tiltDegrees),
            if (pressureNow != null && pressureBefore != null) abs(pressureNow - pressureBefore) else 0.0
        )
    }

    /** The acceleration sizes, rows 0 to [ACCELERATIONS] - 1, move together with a movement's strength. */
    const val ACCELERATIONS = 5

    /**
     * Scaled rows with the acceleration sizes split into their common level (the gain) and the differences from it
     * (the shape; the last one is left out, the differences summing to 0). A gentler or stronger movement of the same
     * shape then differs in one value, not in five that a diagonal model would count five times.
     */
    fun splitGain(scaled: List<DoubleArray>): List<DoubleArray> = scaled.map { r ->
        val gain = (0 until ACCELERATIONS).sumOf { r[it] } / ACCELERATIONS
        DoubleArray(r.size) { i -> when {
            i == 0 -> gain
            i < ACCELERATIONS -> r[i - 1] - gain
            else -> r[i]
        } }
    }
}

/**
 * A seat's own level and spread per feature (median and MAD), so no measurement has a global limit
 * (ISSUE-DEC1.6-O188). Scaling every raw value by a factor leaves the scaled rows unchanged.
 */
class SeatScale(val median: DoubleArray, val spread: DoubleArray) {
    /** asinh keeps small differences linear and compresses the large ones of a sharp movement. */
    fun apply(raw: List<DoubleArray>): List<DoubleArray> =
        raw.map { r -> DoubleArray(r.size) { asinh((r[it] - median[it]) / spread[it]) } }

    companion object {
        fun fit(raw: List<DoubleArray>): SeatScale {
            val size = raw.firstOrNull()?.size ?: MotionRowFeatures.SIZE
            val median = DoubleArray(size)
            val spread = DoubleArray(size)
            for (d in 0 until size) {
                val values = raw.map { it[d] }
                median[d] = median(values)
                spread[d] = robustSpread(values, median[d])
            }
            return SeatScale(median, spread)
        }

        internal fun median(values: List<Double>): Double {
            if (values.isEmpty()) return 0.0
            val sorted = values.sorted()
            val mid = sorted.size / 2
            return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2
        }

        /** MAD as a standard deviation; a feature mostly at one value falls back to its mean deviation, a constant to 1. */
        internal fun robustSpread(values: List<Double>, median: Double): Double {
            val deviations = values.map { abs(it - median) }
            val mad = median(deviations) * 1.4826
            if (mad > 0) return mad
            val meanDeviation = if (deviations.isEmpty()) 0.0 else deviations.average()
            return if (meanDeviation > 0) meanDeviation else 1.0
        }
    }
}

/** One stretch of a recording, rows [startRow, endRow). */
data class MotionSegment(val startRow: Int, val endRow: Int, val active: Boolean)

/**
 * The first split of a recording into active and quiet stretches (ISSUE-DEC1.6-O188), measured against the
 * recording's own calm (robust z of energy and of the tilt change). It only starts the label models' training;
 * forced alignment decides the final boundaries.
 */
object MotionSegmenter {
    const val ENTER = 6.0
    const val LEAVE = 3.0
    /** A calm shorter than this between two active stretches belongs to one movement (push, pause, sway). */
    const val MERGE_GAP_ROWS = 5

    fun split(samples: List<FeatureSample>): List<MotionSegment> {
        val n = samples.size
        if (n == 0) return emptyList()
        val raw = MotionRowFeatures.raw(samples)
        val energy = robustZ(raw.map { it[MotionRowFeatures.ENERGY] })
        val tilt = robustZ(raw.map { it[MotionRowFeatures.TILT_STEP] })
        val active = BooleanArray(n)
        var on = false
        for (i in 0 until n) {
            val level = max(energy[i], tilt[i])
            on = if (on) level > LEAVE else level > ENTER
            active[i] = on
        }
        mergeShortGaps(active)
        val segments = ArrayList<MotionSegment>()
        var start = 0
        for (i in 1..n) {
            if (i == n || active[i] != active[start]) {
                segments += MotionSegment(start, i, active[start])
                start = i
            }
        }
        return segments
    }

    private fun mergeShortGaps(active: BooleanArray) {
        var i = 0
        while (i < active.size) {
            if (active[i]) { i++; continue }
            var j = i
            while (j < active.size && !active[j]) j++
            if (i > 0 && j < active.size && j - i < MERGE_GAP_ROWS) for (k in i until j) active[k] = true
            i = j
        }
    }

    private fun robustZ(values: List<Double>): DoubleArray {
        val median = SeatScale.median(values)
        val spread = SeatScale.robustSpread(values, median)
        return DoubleArray(values.size) { (values[it] - median) / spread }
    }
}
