package com.jd.core.shared

import java.io.File
import java.util.Locale
import kotlin.math.ln
import kotlin.math.max

/**
 * Offline probe (ISSUE-DEC1.6-O188): which measures of a movement's own shape tell apart the labels the decoder still
 * confuses (a stand-up and a seated move, a knock and a sit, a chair moved and a sit or a bag)? For every aligned
 * movement of the takes in RECORDINGS/ it measures candidate shape values and prints, per confused pair, how well each
 * separates them (AUC, 0.5 chance, 1 perfect, either direction); run by `:core-shared:probeMovementShape`.
 */
object MovementShapeProbe {
    private val QUIET = setOf(MotionLabel.EMPTY, MotionLabel.STILL_SEATED)

    class Move(val take: String, val label: MotionLabel, val startS: Double, val values: DoubleArray)

    /** Candidate measures over a movement's rows. */
    val MEASURES: List<Pair<String, (List<FeatureSample>) -> Double>> = listOf(
        "log_dur" to { r -> ln(r.size.toDouble()) },
        "conc3" to ::concentration,
        "vert_share" to { r -> share(r.sumOf { it.verticalMean * it.verticalMean }, r.sumOf { it.horizontalMean * it.horizontalMean }) },
        "vib_share" to { r -> share(r.sumOf { (it.vibration ?: 0.0).let { v -> v * v } }, r.sumOf { it.energy * it.energy - (it.vibration ?: 0.0).let { v -> v * v } }) },
        "peak_mean" to { r -> r.maxOf { it.energy } / r.map { it.energy }.average().coerceAtLeast(1e-9) },
        "peak_pos" to { r -> r.indexOf(r.maxBy { it.energy }).toDouble() / max(1, r.size - 1) },
        "tilt_path" to { r -> r.zipWithNext { a, b -> MotionRowFeatures.tiltStep(b, a) }.sum() },
        "tilt_net" to { r -> if (r.size < 2) 0.0 else MotionRowFeatures.tiltStep(r.last(), r.first()) },
        "wobble" to { r ->
            val path = r.zipWithNext { a, b -> MotionRowFeatures.tiltStep(b, a) }.sum()
            val net = if (r.size < 2) 0.0 else MotionRowFeatures.tiltStep(r.last(), r.first())
            path / (net + 0.05)
        },
        "bursts" to ::bursts,
        "horiz_peak_mean" to { r -> r.maxOf { it.horizontalPeak } / r.map { it.horizontalMean }.average().coerceAtLeast(1e-9) },
    )

    /** The measures plus the settled heading (NaN in takes without the magnetometer). */
    val NAMES = MEASURES.map { it.first } + "heading" + "height_cm"

    /** Quiet rows on each side of a movement the height is integrated over: the seat at rest, its speed zero. */
    private const val HEIGHT_MARGIN_ROWS = 5

    /**
     * The seat's height after the rows [start, end) minus before, cm, up positive. A row's vertical mean is measured
     * against [MotionSentinel]'s gravity, a first-order low-pass (time constant 0.3 s) that absorbs a held push: the
     * acceleration is rebuilt as the deviation plus its integral over the time constant (the low-pass's own change),
     * integrated to a speed, which is set back to zero at the far end by removing a linear drift (the seat rests on both
     * sides), and integrated again. NaN when a row is missing.
     */
    fun heightChange(grid: List<FeatureSample?>, start: Int, end: Int, periodS: Double = 0.1): Double =
        heightCurve(grid, start, end, periodS)?.second?.last() ?: Double.NaN

    /** The first row of the integration and the height after each row from it, cm; null when a row is missing. */
    fun heightCurve(grid: List<FeatureSample?>, start: Int, end: Int, periodS: Double = 0.1): Pair<Int, DoubleArray>? {
        val from = maxOf(0, start - HEIGHT_MARGIN_ROWS); val to = minOf(grid.size, end + HEIGHT_MARGIN_ROWS)
        val rows = grid.subList(from, to)
        if (rows.size < 3 || rows.any { it == null }) return null
        val tau = 0.3 // MotionSentinel's GRAVITY_TIME_CONSTANT_S (private there).
        var held = 0.0
        val accel = rows.map { r -> val d = r!!.verticalMean; held += d * periodS / tau; d + held }
        val speed = DoubleArray(accel.size)
        var v = 0.0
        accel.forEachIndexed { i, a -> v += a * periodS; speed[i] = v }
        val last = speed.last()
        var h = 0.0
        val curve = DoubleArray(speed.size) { i -> h += (speed[i] - last * (i + 1) / speed.size) * periodS; h * 100 }
        return from to curve
    }

    /**
     * Per row, cm: each movement ([MotionSegmenter]'s active stretch) integrated from 0 with its quiet margins, its end
     * held until the next movement; 0 before the first. For the timelines page: a sit dips a few cm, a knock runs away.
     */
    fun heightTrace(grid: List<FeatureSample?>): DoubleArray {
        val values = DoubleArray(grid.size)
        var hold = 0.0; var next = 0
        MotionSegmenter.split(grid).filter { it.active }.forEach { seg ->
            val (from, curve) = heightCurve(grid, seg.startRow, seg.endRow) ?: return@forEach
            for (r in next until from) values[r] = hold
            curve.forEachIndexed { i, h -> if (from + i >= next) values[from + i] = h }
            next = from + curve.size; hold = curve.last()
        }
        for (r in next until grid.size) values[r] = hold
        return values
    }

    /** The same height change over quiet windows of [rows] rows inside the aligned EMPTY and STILL_SEATED spans: the noise. */
    fun quietHeights(recordings: List<MotionRecording>, rows: Int = 15): List<Double> {
        val trained = SequenceTrainer.train(recordings)
        return trained.recordings.flatMap { a ->
            val grid = MotionRowFeatures.grid(a.recording.samples)
            (a.spans ?: emptyList()).filter { it.label in QUIET }.flatMap { span ->
                val inner = (span.startRow + HEIGHT_MARGIN_ROWS) until (span.endRow - HEIGHT_MARGIN_ROWS - rows)
                inner.step(rows * 2).map { s -> heightChange(grid, s, s + rows) }.filter { !it.isNaN() }
            }
        }
    }

    val PAIRS = listOf(
        MotionLabel.STAND_UP to MotionLabel.SEATED_MOVE,
        MotionLabel.SIT to MotionLabel.KNOCK,
        MotionLabel.SIT to MotionLabel.CHAIR_MOVED,
        MotionLabel.OBJECT_ON to MotionLabel.CHAIR_MOVED,
        MotionLabel.KNOCK to MotionLabel.CHAIR_MOVED,
        MotionLabel.SIT to MotionLabel.OBJECT_ON,
    )

    /** The strongest 3 consecutive rows' share of the movement's energy². */
    private fun concentration(r: List<FeatureSample>): Double {
        val e = r.map { it.energy * it.energy }
        val total = e.sum().coerceAtLeast(1e-12)
        if (e.size <= 3) return 1.0
        return (0..e.size - 3).maxOf { e[it] + e[it + 1] + e[it + 2] } / total
    }

    /** Separate rises of the energy above half its peak. */
    private fun bursts(r: List<FeatureSample>): Double {
        val half = r.maxOf { it.energy } / 2
        var count = 0; var above = false
        r.forEach { s -> val now = s.energy > half; if (now && !above) count++; above = now }
        return count.toDouble()
    }

    private fun share(a: Double, b: Double) = if (a + b <= 0) 0.5 else a / (a + b)

    fun moves(recordings: List<MotionRecording>, periodMs: Long = 100): List<Move> {
        val trained = SequenceTrainer.train(recordings)
        return trained.recordings.flatMap { a ->
            val spans = a.spans ?: return@flatMap emptyList()
            val grid = MotionRowFeatures.grid(a.recording.samples)
            spans.filter { it.label != null && it.label !in QUIET }.mapNotNull { span ->
                val rows = grid.subList(span.startRow, span.endRow).filterNotNull()
                if (rows.isEmpty()) null
                else Move(a.recording.name, span.label!!, span.startRow * periodMs / 1000.0, DoubleArray(MEASURES.size + 2) { k ->
                    if (k < MEASURES.size) MEASURES[k].second(rows)
                    else if (k == MEASURES.size + 1) heightChange(grid, span.startRow, span.endRow)
                    else MotionRowFeatures.settleHeading(
                        grid.subList(maxOf(0, span.startRow - MotionRowFeatures.SETTLE_ROWS), span.startRow).filterNotNull(),
                        grid.subList(span.endRow, minOf(grid.size, span.endRow + MotionRowFeatures.SETTLE_ROWS)).filterNotNull())
                })
            }
        }
    }

    /** Mann-Whitney AUC of [a] over [b], folded so either direction counts. */
    fun auc(a: List<Double>, b: List<Double>): Double {
        if (a.isEmpty() || b.isEmpty()) return Double.NaN
        var wins = 0.0
        a.forEach { x -> b.forEach { y -> wins += if (x > y) 1.0 else if (x == y) 0.5 else 0.0 } }
        val u = wins / (a.size * b.size)
        return max(u, 1 - u)
    }

    fun report(moves: List<Move>): String {
        val sb = StringBuilder()
        sb.append(String.format(Locale.US, "%-5s %-12s %6s", "take", "label", "at s"))
        NAMES.forEach { sb.append(String.format(Locale.US, " %10s", it)) }
        sb.append('\n')
        moves.forEach { m ->
            sb.append(String.format(Locale.US, "%-5s %-12s %6.1f", m.take, m.label, m.startS))
            m.values.forEach { sb.append(String.format(Locale.US, " %10.3f", it)) }
            sb.append('\n')
        }
        sb.append("\nAUC per pair (n each):\n")
        sb.append(String.format(Locale.US, "%-26s", "pair"))
        NAMES.forEach { sb.append(String.format(Locale.US, " %10s", it)) }
        sb.append('\n')
        PAIRS.forEach { (x, y) ->
            val a = moves.filter { it.label == x }; val b = moves.filter { it.label == y }
            sb.append(String.format(Locale.US, "%-26s", "$x/$y ${a.size}/${b.size}"))
            NAMES.indices.forEach { k ->
                sb.append(String.format(Locale.US, " %10.2f", auc(a.map { it.values[k] }.filter { !it.isNaN() }, b.map { it.values[k] }.filter { !it.isNaN() })))
            }
            sb.append('\n')
        }
        return sb.toString()
    }
}

fun main(args: Array<String>) {
    val dir = File(args.firstOrNull() ?: "RECORDINGS")
    val takes = RecordingEvaluation.load(dir)
    if (args.getOrNull(1) == "nomag") {
        val stripped = takes.map { it.copy(samples = it.samples.map { s -> s.copy(magnetic = null) }) }
        val report = RecordingEvaluation.evaluate(stripped)
        println("without the magnetometer: " + report.summary)
        report.text.lines().filter { it.contains("SEAT WRONG") }.forEach(::println)
        return
    }
    if (args.getOrNull(1) == "height") {
        val quiet = MovementShapeProbe.quietHeights(takes).map { kotlin.math.abs(it) }.sorted()
        if (quiet.isNotEmpty()) println(String.format(Locale.US, "quiet windows %d: |height| median %.2f cm, 90%% %.2f cm, max %.2f cm",
            quiet.size, quiet[quiet.size / 2], quiet[(quiet.size * 9) / 10], quiet.last()))
        val moves = MovementShapeProbe.moves(takes)
        moves.groupBy { it.label }.forEach { (label, ms) ->
            val h = ms.map { it.values.last() }.filter { !it.isNaN() }.sorted()
            println(String.format(Locale.US, "%-12s n=%2d height cm: %s", label, h.size, h.joinToString(" ") { String.format(Locale.US, "%+.1f", it) }))
        }
        return
    }
    println(MovementShapeProbe.report(MovementShapeProbe.moves(takes)))
}
