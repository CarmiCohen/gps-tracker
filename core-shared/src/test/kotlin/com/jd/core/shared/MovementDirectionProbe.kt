package com.jd.core.shared

import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.sign

/**
 * Offline probe (ISSUE-DEC1.6-O188): does a movement's most significant part tell a sit from a stand-up, whatever its
 * first move? For every aligned SIT and STAND_UP of the takes in RECORDINGS/ it measures the sign of the strongest
 * vertical sample (up positive), of the sharpest change between rows, of the strongest row mean, and the settled lean
 * along the axis learned from the other takes' sits and stand-ups; run by `:core-shared:probeMovementDirection`.
 */
object MovementDirectionProbe {
    private const val QUIET_ROWS = 30
    private const val GAP_ROWS = 3
    private val QUIET = setOf(MotionLabel.EMPTY, MotionLabel.STILL_SEATED)
    private val MOVES = setOf(MotionLabel.SIT, MotionLabel.STAND_UP)

    class Move(
        val take: String, val label: MotionLabel, val startS: Double,
        val peak: Double, val sharpest: Double, val strongestMean: Double,
        /** Settled change of gravity's direction (after minus before), phone frame, null without quiet rows on both sides. */
        val lean: DoubleArray?
    ) {
        var leanAlongAxis: Double? = null
    }

    fun moves(recordings: List<MotionRecording>, periodMs: Long = 100): List<Move> {
        val trained = SequenceTrainer.train(recordings)
        val result = trained.recordings.flatMap { a ->
            val spans = a.spans ?: return@flatMap emptyList()
            val rows = a.recording.samples
            spans.withIndex().filter { it.value.label in MOVES }.map { (i, span) ->
                val inside = rows.subList(span.startRow, span.endRow)
                val means = rows.subList((span.startRow - 1).coerceAtLeast(0), span.endRow).map { it.verticalMean }
                val sharpest = means.zipWithNext { x, y -> y - x }.maxByOrNull { abs(it) } ?: 0.0
                Move(
                    a.recording.name, span.label!!, span.startRow * periodMs / 1000.0,
                    peak = inside.maxBy { abs(it.verticalPeak) }.verticalPeak,
                    sharpest = sharpest,
                    strongestMean = inside.maxBy { abs(it.verticalMean) }.verticalMean,
                    lean = settledChange(rows, spans, i)
                )
            }
        }
        // The lean's axis from the other takes only: a sit counts its change, a stand-up the opposite.
        result.forEach { move ->
            val lean = move.lean ?: return@forEach
            val axis = DoubleArray(3)
            result.filter { it.take != move.take && it.lean != null }.forEach { other ->
                val s = if (other.label == MotionLabel.SIT) 1.0 else -1.0
                for (k in 0..2) axis[k] += s * other.lean!![k]
            }
            val n = kotlin.math.sqrt(axis.sumOf { it * it })
            if (n > 0) move.leanAlongAxis = Math.toDegrees((0..2).sumOf { lean[it] * axis[it] } / n)
        }
        return result
    }

    private fun settledChange(rows: List<FeatureSample>, spans: List<LabelSpan>, i: Int): DoubleArray? {
        val before = spans.getOrNull(i - 1)?.takeIf { it.label in QUIET } ?: return null
        val after = spans.getOrNull(i + 1)?.takeIf { it.label in QUIET } ?: return null
        val b = meanDown(rows.subList((before.endRow - GAP_ROWS - QUIET_ROWS).coerceAtLeast(before.startRow), (before.endRow - GAP_ROWS).coerceAtLeast(before.startRow)))
        val c = meanDown(rows.subList((after.startRow + GAP_ROWS).coerceAtMost(after.endRow), (after.startRow + GAP_ROWS + QUIET_ROWS).coerceAtMost(after.endRow)))
        if (b == null || c == null) return null
        return doubleArrayOf(c.x - b.x, c.y - b.y, c.z - b.z)
    }

    private fun meanDown(rows: List<FeatureSample>): Direction? =
        if (rows.isEmpty() || rows.any { it.down == null }) null else Direction.mean(rows.map { it.down!! })

    fun report(moves: List<Move>): String {
        val sb = StringBuilder()
        sb.append("take  label      at s   peak m/s2  sharpest m/s2  mean m/s2  lean deg\n")
        moves.forEach {
            sb.append(String.format(Locale.US, "%-5s %-9s %6.1f  %9.2f  %13.2f  %9.2f  %8s\n", it.take, it.label, it.startS,
                it.peak, it.sharpest, it.strongestMean, it.leanAlongAxis?.let { v -> String.format(Locale.US, "%.2f", v) } ?: "-"))
        }
        sb.append("\nsigns (+ up, or along the sits' lean): sits +/-, stand-ups +/-, best split right\n")
        listOf<Pair<String, (Move) -> Double?>>(
            "peak" to { it.peak }, "sharpest" to { it.sharpest }, "mean" to { it.strongestMean }, "lean" to { it.leanAlongAxis }
        ).forEach { (name, f) ->
            val sits = moves.filter { it.label == MotionLabel.SIT }.mapNotNull(f)
            val ups = moves.filter { it.label == MotionLabel.STAND_UP }.mapNotNull(f)
            val sp = sits.count { sign(it) > 0 }; val sm = sits.size - sp
            val up = ups.count { sign(it) > 0 }; val um = ups.size - up
            val right = maxOf(sp + um, sm + up)
            sb.append(String.format(Locale.US, "%-9s sits %2d/%2d  stand-ups %2d/%2d  right %d/%d\n",
                name, sp, sm, up, um, right, sits.size + ups.size))
        }
        return sb.toString()
    }
}

fun main(args: Array<String>) {
    val dir = File(args.firstOrNull() ?: "RECORDINGS")
    println(MovementDirectionProbe.report(MovementDirectionProbe.moves(RecordingEvaluation.load(dir))))
}
