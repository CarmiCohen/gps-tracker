package com.jd.core.shared

import kotlin.math.abs
import kotlin.math.asinh
import kotlin.math.max
import kotlin.math.sqrt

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
        var columns = 0
        text.lineSequence().forEachIndexed { index, raw ->
            val line = raw.trim()
            when {
                line.isEmpty() -> Unit
                line.startsWith("#") -> {
                    val pair = line.removePrefix("#").trim()
                    val eq = pair.indexOf('=')
                    if (eq > 0) header[pair.substring(0, eq).trim()] = pair.substring(eq + 1).trim()
                }
                columns == 0 -> {
                    columns = when (line) {
                        FeatureBuffer.CSV_COLUMNS -> 15
                        FeatureBuffer.CSV_COLUMNS_NO_MAGNETIC -> 12
                        FeatureBuffer.CSV_COLUMNS_NO_VIBRATION -> 11
                        FeatureBuffer.CSV_COLUMNS_NO_DOWN -> 8
                        else -> throw IllegalArgumentException("$name: unexpected column line '$line'")
                    }
                }
                else -> samples += parseRow(name, index + 1, line, columns)
            }
        }
        require(columns > 0) { "$name: no column line" }
        return MotionRecording(name, header, samples, parseAnnotation(header["annotation"].orEmpty()))
    }

    /** Comma-separated label names, any case; an unknown name is an error, not skipped. */
    fun parseAnnotation(text: String): List<MotionLabel> =
        text.split(',').map { it.trim() }.filter { it.isNotEmpty() }.map { token ->
            MotionLabel.entries.firstOrNull { it.name == token.uppercase() }
                ?: throw IllegalArgumentException("unknown label '$token'")
        }

    private fun parseRow(name: String, lineNumber: Int, line: String, columns: Int): FeatureSample {
        val cells = line.split(',')
        require(cells.size == columns) { "$name line $lineNumber: ${cells.size} cells, $columns expected" }
        fun number(i: Int) = cells[i].trim().toDouble()
        fun optional(i: Int) = cells.getOrNull(i)?.trim()?.takeIf { it.isNotEmpty() }?.toDouble()
        val dx = optional(8); val dy = optional(9); val dz = optional(10)
        val mx = optional(12); val my = optional(13); val mz = optional(14)
        return FeatureSample(
            timeMs = cells[0].trim().toLong(),
            verticalMean = number(1),
            verticalPeak = number(2),
            horizontalMean = number(3),
            horizontalPeak = number(4),
            energy = number(5),
            tiltDegrees = number(6),
            pressureHPa = optional(7),
            down = if (dx != null && dy != null && dz != null) Direction.of(dx, dy, dz) else null,
            vibration = optional(11),
            magnetic = if (mx != null && my != null && mz != null) FieldVector(mx, my, mz) else null
        )
    }
}

/**
 * Per-row observations for the sequence models (ISSUE-DEC1.6-O188). Per row only sizes, never signs, so a
 * movement that begins up or down gives the same row; signed only per movement, by its most significant part
 * ([STRONGEST_VERTICAL], [SETTLE_LEAN]), so the models may weigh which way it went, never its first move. The tilt
 * as its change since the last row (the angle the gravity direction turned, [tiltStep], so it does not depend on
 * where the tilt is measured from). A missing row (null, a pause in sensor delivery) stays null: the models skip it.
 */
object MotionRowFeatures {
    const val ENERGY = 0
    const val TILT_STEP = 5
    /** How far the seat's air pressure settled from its level before the movement the row belongs to ([settlePressure]). */
    const val SETTLE_PRESSURE = 6
    /** How far the seat settled from where it was before the movement the row belongs to ([settleShift]). */
    const val SETTLE_SHIFT = 7
    /** The movement's strongest row mean along gravity, signed, up positive ([strongestVertical]). */
    const val STRONGEST_VERTICAL = 8
    /** How far the seat settled along the seat's learned lean axis ([settleLean]). */
    const val SETTLE_LEAN = 9
    /** The movement's shape: its strongest 3 rows' share of its energy² ([concentration]). */
    const val CONCENTRATION = 10
    /** The movement's shape: the path gravity's direction travelled over it ([tiltPath]). */
    const val TILT_PATH = 11
    /** How far the seat's heading turned over the movement the row belongs to ([settleHeading]). */
    const val SETTLE_HEADING = 12
    const val SIZE = 13
    const val PERIOD_MS = 100L
    /** The settled seat before and after a movement: up to 3 s of the quiet rows on each side. */
    const val SETTLE_ROWS = 30

    /**
     * One row per [periodMs] in time: a pause in sensor delivery becomes missing (null) rows, so a row's index stays
     * its time and the rows on either side of the pause are not joined. Rows a little over a period apart (the
     * accelerometer's own timing) are not a pause.
     */
    fun grid(samples: List<FeatureSample>, periodMs: Long = PERIOD_MS): List<FeatureSample?> {
        val result = ArrayList<FeatureSample?>(samples.size)
        samples.forEachIndexed { i, s ->
            if (i > 0) repeat(missingBetween(samples[i - 1].timeMs, s.timeMs, periodMs)) { result += null }
            result += s
        }
        return result
    }

    fun missingRows(samples: List<FeatureSample>, periodMs: Long = PERIOD_MS): Int =
        (1 until samples.size).sumOf { missingBetween(samples[it - 1].timeMs, samples[it].timeMs, periodMs) }

    private fun missingBetween(beforeMs: Long, afterMs: Long, periodMs: Long): Int =
        (Math.round((afterMs - beforeMs).toDouble() / periodMs) - 1).toInt().coerceAtLeast(0)

    /**
     * The rows to scale: [base] plus the per-movement columns [SETTLE_PRESSURE] to [SETTLE_HEADING]; the movements they
     * are measured around are judged against [calm] ([MotionSegmenter.split]); [leanAxis]: the seat's ([LeanAxis]).
     */
    fun raw(samples: List<FeatureSample?>, calm: SeatCalm? = null, leanAxis: Direction? = null): List<DoubleArray?> {
        val base = base(samples)
        val segments = MotionSegmenter.split(samples, base, calm)
        val pressure = settlePressure(samples, segments)
        val shift = settleShift(samples, segments)
        val strongest = strongestVertical(samples, segments)
        val lean = settleLean(samples, segments, leanAxis)
        val concentration = shape(samples, segments, ::concentration)
        val path = shape(samples, segments, ::tiltPath)
        val heading = perMovement(samples, segments, ::settleHeading)
        return base.mapIndexed { i, r ->
            r?.let { it + doubleArrayOf(pressure[i], shift[i], strongest[i], lean[i], concentration[i], path[i], heading[i]) }
        }
    }

    /**
     * Degrees the seat's heading turned from the quiet rows before a movement to those after it (0 to 180): a turn about
     * the vertical (a swivel, a turned chair), which gravity's direction cannot show. Each side's heading is a compass's:
     * the field across gravity measured from the phone's axis most across gravity, so a lean of the seat barely counts.
     * NaN (not measured) when a side lacks the field: a take without a magnetometer says nothing of the turn, and a 0 would
     * teach every label that it never turns; 0 when a side has no rows or lacks gravity's direction.
     */
    internal fun settleHeading(before: List<FeatureSample>, after: List<FeatureSample>): Double {
        if ((before + after).any { it.magnetic == null }) return Double.NaN
        val down = sideDown(before) ?: return 0.0
        val axis = listOf(Direction(1.0, 0.0, 0.0), Direction(0.0, 1.0, 0.0), Direction(0.0, 0.0, 1.0))
            .minBy { abs(it.x * down.x + it.y * down.y + it.z * down.z) }
        val b = heading(before, axis) ?: return 0.0
        val a = heading(after, axis) ?: return 0.0
        val turn = abs(a - b) % 360.0
        return if (turn > 180.0) 360.0 - turn else turn
    }

    private fun sideDown(rows: List<FeatureSample>): Direction? =
        if (rows.isEmpty() || rows.any { it.down == null }) null else Direction.mean(rows.map { it.down!! })

    /** Degrees from [axis] to the rows' mean field, both across their mean gravity direction, about it; null without both. */
    private fun heading(rows: List<FeatureSample>, axis: Direction): Double? {
        if (rows.any { it.magnetic == null }) return null
        val d = sideDown(rows) ?: return null
        val h = across(rows.sumOf { it.magnetic!!.x }, rows.sumOf { it.magnetic!!.y }, rows.sumOf { it.magnetic!!.z }, d) ?: return null
        val r = across(axis.x, axis.y, axis.z, d) ?: return null
        val cross = doubleArrayOf(r[1] * h[2] - r[2] * h[1], r[2] * h[0] - r[0] * h[2], r[0] * h[1] - r[1] * h[0])
        val sin = cross[0] * d.x + cross[1] * d.y + cross[2] * d.z
        val cos = r[0] * h[0] + r[1] * h[1] + r[2] * h[2]
        return Math.toDegrees(kotlin.math.atan2(sin, cos))
    }

    /** The vector with its part along [d] removed; null when nothing is left. */
    private fun across(x: Double, y: Double, z: Double, d: Direction): DoubleArray? {
        val along = x * d.x + y * d.y + z * d.z
        val v = doubleArrayOf(x - along * d.x, y - along * d.y, z - along * d.z)
        return if (v.all { it == 0.0 }) null else v
    }

    /** Each active stretch's rows get [measure] of its rows (missing ones left out); quiet rows 0. */
    private fun shape(samples: List<FeatureSample?>, segments: List<MotionSegment>, measure: (List<FeatureSample>) -> Double): DoubleArray {
        val values = DoubleArray(samples.size)
        segments.forEach { seg ->
            if (!seg.active) return@forEach
            val rows = samples.subList(seg.startRow, seg.endRow).filterNotNull()
            if (rows.isEmpty()) return@forEach
            val value = measure(rows)
            for (r in seg.startRow until seg.endRow) values[r] = value
        }
        return values
    }

    /** Rows whose share of a movement's energy² [concentration] weighs: a knock's lies in a few, a sit's or a roll's is spread. */
    const val CONCENTRATION_ROWS = 3

    /** The strongest [CONCENTRATION_ROWS] consecutive rows' share of the movement's energy², 1 for a movement as short. */
    internal fun concentration(rows: List<FeatureSample>): Double {
        val e = rows.map { it.energy * it.energy }
        val total = e.sum()
        if (e.size <= CONCENTRATION_ROWS || total <= 0.0) return 1.0
        return (0..e.size - CONCENTRATION_ROWS).maxOf { s -> (s until s + CONCENTRATION_ROWS).sumOf { e[it] } } / total
    }

    /** Degrees gravity's direction travelled over the movement, row to row: a swivel or a roll wobbles the seat long. */
    internal fun tiltPath(rows: List<FeatureSample>): Double = rows.zipWithNext { a, b -> tiltStep(b, a) }.sum()

    /**
     * Per row, m/s²: for each active stretch the row mean along gravity of largest size, with its sign (up positive);
     * 0 in quiet rows. A sit's strongest part is the body landing (up, as it stops), a stand-up's the weight leaving
     * (down), whichever way either began; the row mean, not the sample peak, whose sign the seat's ringing decides.
     */
    internal fun strongestVertical(samples: List<FeatureSample?>, segments: List<MotionSegment>): DoubleArray {
        val values = DoubleArray(samples.size)
        segments.forEach { seg ->
            if (!seg.active) return@forEach
            val strongest = samples.subList(seg.startRow, seg.endRow).filterNotNull().maxByOrNull { abs(it.verticalMean) } ?: return@forEach
            for (r in seg.startRow until seg.endRow) values[r] = strongest.verticalMean
        }
        return values
    }

    /**
     * Per row, in degrees: for each active stretch, the change of the seat's settled gravity direction ([settledVector])
     * along [axis], signed; 0 in quiet rows, without an axis or without the direction.
     */
    internal fun settleLean(samples: List<FeatureSample?>, segments: List<MotionSegment>, axis: Direction?): DoubleArray {
        if (axis == null) return DoubleArray(samples.size)
        return perMovement(samples, segments) { before, after -> settledVector(before, after)?.let { LeanAxis.along(it, axis) } ?: 0.0 }
    }

    /** The mean gravity direction after minus before, phone frame; null when a side is empty or lacks the direction. */
    internal fun settledVector(before: List<FeatureSample>, after: List<FeatureSample>): DoubleArray? {
        if (before.isEmpty() || after.isEmpty() || (before + after).any { it.down == null }) return null
        val b = Direction.mean(before.map { it.down!! }) ?: return null
        val a = Direction.mean(after.map { it.down!! }) ?: return null
        return doubleArrayOf(a.x - b.x, a.y - b.y, a.z - b.z)
    }

    /** The per-row features alone, columns 0 to [TILT_STEP]; a tilt step after a missing stretch is measured from the last row before it. */
    internal fun base(samples: List<FeatureSample?>): List<DoubleArray?> {
        var prev: FeatureSample? = null
        return samples.map { s -> s?.let { row(it, prev ?: it).also { _ -> prev = it } } }
    }

    /**
     * Per row, in degrees: for each active stretch, how far the seat settled after it from where it rested before it
     * (the mean gravity direction of up to [SETTLE_ROWS] quiet rows on each side); 0 in quiet rows. A bag put on the
     * seat leaves it changed, a knock does not, though the two movements may look alike. 0 too when a side has no quiet
     * row (a movement at the take's start or end).
     */
    internal fun settleShift(samples: List<FeatureSample?>, segments: List<MotionSegment>): DoubleArray =
        perMovement(samples, segments, ::settledChange)

    /** A side needs this many barometer readings for its settled level. */
    const val MIN_PRESSURE_READINGS = 3
    /** A median's standard error over a mean's, for normal noise: sqrt(pi / 2). */
    private const val MEDIAN_EFFICIENCY = 1.2533

    /**
     * Per row (ISSUE-DEC1.6-O188 part 4, the barometer): for each active stretch, the median air pressure of up to
     * [SETTLE_ROWS] quiet rows after it minus that before it, in units of that difference's own noise ([pressureNoise]);
     * 0 in quiet rows, without a barometer, or when a side has fewer than [MIN_PRESSURE_READINGS] readings. A sit lowers
     * the seat a few cm, about 0.003 to 0.005 hPa, near a phone barometer's noise per reading: the medians of the settled
     * seat on each side show it where a step between rows cannot, a door's pressure wave during a side barely moves them,
     * and in noise units a knock's value stays as small as the noise says on any phone. Signed: the seat goes down under
     * a load whichever way the movement began.
     */
    internal fun settlePressure(samples: List<FeatureSample?>, segments: List<MotionSegment>): DoubleArray {
        val noise = pressureNoise(samples) ?: return DoubleArray(samples.size)
        return perMovement(samples, segments) { before, after ->
            val a = readings(after); val b = readings(before)
            if (a.size < MIN_PRESSURE_READINGS || b.size < MIN_PRESSURE_READINGS) 0.0
            else (SeatScale.median(a) - SeatScale.median(b)) / (MEDIAN_EFFICIENCY * noise * sqrt(1.0 / a.size + 1.0 / b.size))
        }
    }

    /**
     * One barometer reading's noise in hPa, from the differences between consecutive readings (a robust spread, so the
     * weather's drift and a few movements' steps do not count); null without two different readings.
     */
    internal fun pressureNoise(samples: List<FeatureSample?>): Double? {
        val r = readings(samples.filterNotNull())
        if (r.size < 2) return null
        val steps = (1 until r.size).map { abs(r[it] - r[it - 1]) }
        return 1.4826 * SeatScale.median(steps) / sqrt(2.0)
    }

    /** The rows' readings, a row that carries the one before it (a barometer slower than the rows) left out. */
    private fun readings(rows: List<FeatureSample>): List<Double> {
        val result = ArrayList<Double>()
        rows.forEach { s -> s.pressureHPa?.let { if (result.isEmpty() || it != result.last()) result += it } }
        return result
    }

    /** Each active stretch's rows get [change] of the quiet rows on each side of it (up to [SETTLE_ROWS] each), quiet rows 0. */
    private fun perMovement(
        samples: List<FeatureSample?>, segments: List<MotionSegment>, change: (List<FeatureSample>, List<FeatureSample>) -> Double
    ): DoubleArray {
        val values = DoubleArray(samples.size)
        segments.forEachIndexed { k, seg ->
            if (!seg.active) return@forEachIndexed
            val beforeStart = segments.getOrNull(k - 1)?.takeIf { !it.active }?.startRow ?: seg.startRow
            val afterEnd = segments.getOrNull(k + 1)?.takeIf { !it.active }?.endRow ?: seg.endRow
            val before = samples.subList(maxOf(beforeStart, seg.startRow - SETTLE_ROWS), seg.startRow).filterNotNull()
            val after = samples.subList(seg.endRow, minOf(afterEnd, seg.endRow + SETTLE_ROWS)).filterNotNull()
            val value = change(before, after)
            for (r in seg.startRow until seg.endRow) values[r] = value
        }
        return values
    }

    /** The angle between the two sides' mean directions; from the tilt alone in takes without the direction. */
    private fun settledChange(before: List<FeatureSample>, after: List<FeatureSample>): Double {
        if (before.isEmpty() || after.isEmpty()) return 0.0
        if ((before + after).all { it.down != null }) {
            val a = Direction.mean(before.map { it.down!! }); val b = Direction.mean(after.map { it.down!! })
            if (a != null && b != null) return a.angleDegrees(b)
        }
        return abs(after.map { it.tiltDegrees }.average() - before.map { it.tiltDegrees }.average())
    }

    private fun row(s: FeatureSample, prev: FeatureSample) = doubleArrayOf(
        s.energy,
        abs(s.verticalMean),
        abs(s.verticalPeak),
        s.horizontalMean,
        s.horizontalPeak,
        tiltStep(s, prev)
    )

    /**
     * The angle between two rows' gravity directions: the same wobble gives the same step whether the phone lies at the
     * recording's start (a take's reference) or away from it (the seat's recorded position, live). From the tilt only in
     * takes without the direction, where it is the change of the angle from the take's start.
     */
    internal fun tiltStep(s: FeatureSample, prev: FeatureSample): Double {
        val a = s.down; val b = prev.down
        return if (a != null && b != null) a.angleDegrees(b) else abs(s.tiltDegrees - prev.tiltDegrees)
    }

    /** The acceleration sizes, rows 0 to [ACCELERATIONS] - 1, move together with a movement's strength. */
    const val ACCELERATIONS = 5

    /**
     * Scaled rows with the acceleration sizes split into their common level (the gain) and the differences from it
     * (the shape; the last one is left out, the differences summing to 0). A gentler or stronger movement of the same
     * shape then differs in one value, not in five that a diagonal model would count five times.
     */
    fun splitGain(scaled: List<DoubleArray?>): List<DoubleArray?> = scaled.map { r ->
        if (r == null) return@map null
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
    /**
     * asinh keeps small differences linear and compresses the large ones of a sharp movement; a column already in
     * units of its own noise ([NOISE_UNITS]) stays linear, so its noise keeps its size.
     */
    fun apply(raw: List<DoubleArray?>): List<DoubleArray?> = raw.map { r ->
        r?.let { DoubleArray(it.size) { d -> ((it[d] - median[d]) / spread[d]).let { z -> if (d in NOISE_UNITS) z else asinh(z) } } }
    }

    companion object {
        /** Columns measured in units of their own noise: not rescaled by the seat (median 0, spread 1). */
        val NOISE_UNITS = setOf(MotionRowFeatures.SETTLE_PRESSURE)

        /** Missing rows are left out. */
        fun fit(rows: List<DoubleArray?>): SeatScale {
            val raw = rows.filterNotNull()
            val size = raw.firstOrNull()?.size ?: MotionRowFeatures.SIZE
            val median = DoubleArray(size)
            val spread = DoubleArray(size)
            for (d in 0 until size) {
                if (d in NOISE_UNITS) { median[d] = 0.0; spread[d] = 1.0; continue }
                val values = raw.map { it[d] }.filter { !it.isNaN() } // NaN: not measured (a missing sensor).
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
 * The first split of a recording into active and quiet stretches (ISSUE-DEC1.6-O188): robust z of energy and of the
 * tilt change against a calm. In training the recording's own; live (decoder, teach mode) the seat's tracked calm
 * ([CalmTracker], ISSUE-DEC9.7-O227), so a minute of fidgeting or of perfect stillness does not move the baseline.
 * It only starts the label models' training; forced alignment decides the final boundaries.
 */
object MotionSegmenter {
    const val ENTER = 6.0
    const val LEAVE = 3.0
    /** A calm shorter than this between two active stretches belongs to one movement (push, pause, sway). */
    const val MERGE_GAP_ROWS = 5

    /** [samples] as [MotionRowFeatures.grid] gives them; a missing row counts as calm; [calm] null: the samples' own. */
    fun split(
        samples: List<FeatureSample?>, raw: List<DoubleArray?> = MotionRowFeatures.base(samples), calm: SeatCalm? = null
    ): List<MotionSegment> {
        val n = samples.size
        if (n == 0) return emptyList()
        val energy = z(raw, 0, calm)
        val tilt = z(raw, 1, calm)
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

    /** Feature [i] of [SeatCalm.FEATURES] against [calm], or against the rows' own median and spread. */
    private fun z(raw: List<DoubleArray?>, i: Int, calm: SeatCalm?): DoubleArray {
        val values = raw.map { it?.get(SeatCalm.FEATURES[i]) }
        val median: Double; val spread: Double
        if (calm != null) {
            median = calm.level[i]; spread = calm.spread[i]
        } else {
            val known = values.filterNotNull()
            median = SeatScale.median(known)
            spread = SeatScale.robustSpread(known, median)
        }
        return DoubleArray(values.size) { r -> values[r]?.let { (it - median) / spread } ?: 0.0 }
    }
}
