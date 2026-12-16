package com.jd.core.shared

import java.util.Locale
import kotlin.math.PI
import kotlin.math.ln

/**
 * Diagonal Gaussian over scaled rows (ISSUE-DEC1.6-O188). A NaN value is a column the row does not have (a take from a
 * phone or a version without that sensor): left out of the density for every state alike, so the states stay comparable.
 */
class RowGaussian(val mean: DoubleArray, val variance: DoubleArray) {
    private val norms = DoubleArray(variance.size) { -0.5 * ln(2 * PI * variance[it]) }

    fun logDensity(x: DoubleArray): Double {
        var s = 0.0
        for (i in mean.indices) {
            if (x[i].isNaN()) continue
            val d = x[i] - mean[i]
            s += norms[i] - 0.5 * d * d / variance[i]
        }
        return s
    }

    companion object {
        /** Keeps a state seen in a few nearly equal rows from matching only those exact values. */
        const val VARIANCE_FLOOR = 0.01

        /**
         * A column in units of its own noise ([SeatScale.NOISE_UNITS]) varies at least by that noise: a few examples
         * that happen to agree must not make a state reject the next one for its noise alone.
         */
        fun floor(d: Int) = if (d in SeatScale.NOISE_UNITS) 1.0 else VARIANCE_FLOOR

        /**
         * Per column over the rows that have it (not NaN); a column none of them has takes [prior]'s, so a state never
         * shown a sensor's values judges them as the seat's background does (mean 0, variance 1 without a prior).
         */
        fun fit(rows: List<DoubleArray>, prior: RowGaussian? = null): RowGaussian? {
            if (rows.isEmpty()) return null
            val size = rows[0].size
            val mean = DoubleArray(size); val variance = DoubleArray(size)
            for (d in 0 until size) {
                var n = 0; var sum = 0.0
                rows.forEach { if (!it[d].isNaN()) { n++; sum += it[d] } }
                if (n == 0) { mean[d] = prior?.mean?.get(d) ?: 0.0; variance[d] = prior?.variance?.get(d) ?: 1.0; continue }
                mean[d] = sum / n
                var square = 0.0
                rows.forEach { if (!it[d].isNaN()) square += (it[d] - mean[d]) * (it[d] - mean[d]) }
                variance[d] = (square / n).coerceAtLeast(floor(d))
            }
            return RowGaussian(mean, variance)
        }
    }
}

/**
 * One label's model: left-to-right states (e.g. push, sway, settle), each with its own rows and a chance
 * to stay, from which its typical duration follows (ISSUE-DEC1.6-O188).
 */
class LabelModel(val label: MotionLabel, val states: List<RowGaussian>, val stay: DoubleArray)

/** A stretch of rows [startRow, endRow) given to a label, or to the background (`label == null`: unknown). */
data class LabelSpan(val label: MotionLabel?, val startRow: Int, val endRow: Int, val meanLogRatio: Double)

/**
 * A seat's learned label models (ISSUE-DEC1.6-O188). The background model, fitted on all the seat's rows, stands
 * for anything not demonstrated: a stretch no label explains better than it stays unknown. [calm]: the takes' calm for
 * the live decoder (ISSUE-DEC9.7-O227), null in a model file before version 4; [leanAxis]: the seat's ([LeanAxis]),
 * null when its takes showed none.
 */
class SeatModel(
    val scale: SeatScale, val background: RowGaussian, val labels: Map<MotionLabel, LabelModel>, val calm: SeatCalmReference? = null,
    val leanAxis: Direction? = null
) {

    /** The labels in this order, each at least once, found in the rows; null when the rows are too short. */
    fun align(samples: List<FeatureSample>, sequence: List<MotionLabel>): List<LabelSpan>? {
        val obs = observe(samples)
        return alignScaled(obs, sequence)?.let { spans(it.graph, it.path, obs) }
    }

    /**
     * Any trained labels, in any order, with unknown stretches between; [startOccupied] is the seat's state before the
     * rows, null if unknown; movements judged against [calm] ([MotionSegmenter.split]), null: the rows' own, as in training.
     * Only the grid rows from [fromRow] on are decoded, [startOccupied] being the state there: the rows before it are
     * context for the rows' features only (a movement's settled seat before it).
     */
    fun decode(samples: List<FeatureSample>, startOccupied: Boolean? = null, calm: SeatCalm? = null, fromRow: Int = 0): List<LabelSpan> {
        if (samples.isEmpty() || labels.isEmpty()) return emptyList()
        val all = observe(samples, calm)
        if (fromRow >= all.size) return emptyList()
        val obs = all.subList(fromRow.coerceAtLeast(0), all.size)
        val graph = SequenceGraph.free(labels.values.toList(), background, startOccupied)
        val path = SequenceGraph.viterbi(graph, obs) ?: return emptyList()
        val offset = fromRow.coerceAtLeast(0)
        return spans(graph, path, obs).map { it.copy(startRow = it.startRow + offset, endRow = it.endRow + offset) }
    }

    /** Rows in time, null where sensor delivery paused ([MotionRowFeatures.grid]); spans count rows in this grid. */
    internal fun observe(samples: List<FeatureSample>, calm: SeatCalm? = null) =
        MotionRowFeatures.splitGain(scale.apply(MotionRowFeatures.raw(MotionRowFeatures.grid(samples), calm, leanAxis)))

    internal class Alignment(val graph: SequenceGraph, val path: IntArray)

    internal fun alignScaled(obs: List<DoubleArray?>, sequence: List<MotionLabel>): Alignment? {
        if (sequence.isEmpty() || sequence.any { it !in labels }) return null
        val graph = SequenceGraph.forced(sequence.map { labels.getValue(it) }, background)
        return SequenceGraph.viterbi(graph, obs)?.let { Alignment(graph, it) }
    }

    private fun spans(graph: SequenceGraph, path: IntArray, obs: List<DoubleArray?>): List<LabelSpan> {
        val result = ArrayList<LabelSpan>()
        var start = 0
        for (t in 1..path.size) {
            if (t == path.size || graph.startsNewSpan(path[t - 1], path[t])) {
                val node = graph.nodes[path[start]]
                var ratio = 0.0; var seen = 0
                for (r in start until t) {
                    val row = obs[r] ?: continue
                    ratio += graph.nodes[path[r]].gaussian.logDensity(row) - background.logDensity(row); seen++
                }
                result += LabelSpan(node.label, start, t, if (seen == 0) 0.0 else ratio / seen)
                start = t
            }
        }
        return result
    }
}

/**
 * The seat's state, empty or occupied, as the labels imply it (ISSUE-DEC1.6-O188): a still sitter and an empty seat
 * may look the same, so the decoder tells them apart by the sit or stand-up before them.
 */
object SeatOccupancy {
    fun allowed(label: MotionLabel, occupied: Boolean): Boolean = when (label) {
        MotionLabel.EMPTY, MotionLabel.SIT, MotionLabel.CHAIR_MOVED -> !occupied
        MotionLabel.STILL_SEATED, MotionLabel.SHIFT, MotionLabel.STAND_UP, MotionLabel.SEATED_MOVE -> occupied
        else -> true
    }

    /** The state a sequence starting with [label] starts in, null when the label fits both. */
    fun before(label: MotionLabel): Boolean? = when {
        !allowed(label, true) -> false
        !allowed(label, false) -> true
        else -> null
    }

    fun after(label: MotionLabel, occupied: Boolean): Boolean = when (label) {
        MotionLabel.SIT -> true
        MotionLabel.STAND_UP -> false
        else -> occupied
    }
}

/**
 * The state graph searched by Viterbi (ISSUE-DEC1.6-O188): label states plus background fillers. `Node.instance` tells
 * two neighbouring spans of the same label apart.
 */
internal class SequenceGraph(
    val nodes: List<Node>,
    val start: DoubleArray,
    val end: BooleanArray,
    val incoming: List<List<Arc>>
) {
    class Node(val gaussian: RowGaussian, val label: MotionLabel?, val state: Int, val instance: Int)
    class Arc(val from: Int, val logP: Double)

    fun startsNewSpan(from: Int, to: Int): Boolean {
        val a = nodes[from]; val b = nodes[to]
        return a.label != b.label || a.instance != b.instance || b.state < a.state
    }

    private class Builder {
        val nodes = ArrayList<Node>()
        val arcs = ArrayList<MutableList<Arc>>()
        fun node(n: Node): Int { nodes += n; arcs += ArrayList<Arc>(); return nodes.size - 1 }
        fun arc(from: Int, to: Int, p: Double) { if (p > 0) arcs[to] += Arc(from, ln(p)) }
    }

    companion object {
        /** A background filler's chance to stay one more row. */
        const val FILLER_STAY = 0.9
        private const val NEG = Double.NEGATIVE_INFINITY

        /** The given labels in order, an optional background stretch before, between and after them. */
        fun forced(sequence: List<LabelModel>, background: RowGaussian): SequenceGraph {
            val b = Builder()
            val fillers = IntArray(sequence.size + 1)
            val firsts = IntArray(sequence.size)
            val lasts = IntArray(sequence.size)
            fillers[0] = b.node(Node(background, null, 0, 0))
            sequence.forEachIndexed { i, model ->
                val ids = model.states.indices.map { s -> b.node(Node(model.states[s], model.label, s, i)) }
                firsts[i] = ids.first(); lasts[i] = ids.last()
                ids.forEachIndexed { s, id ->
                    b.arc(id, id, model.stay[s])
                    if (s + 1 < ids.size) b.arc(id, ids[s + 1], 1 - model.stay[s])
                }
                fillers[i + 1] = b.node(Node(background, null, 0, i + 1))
            }
            for (f in fillers) b.arc(f, f, FILLER_STAY)
            sequence.indices.forEach { i ->
                b.arc(fillers[i], firsts[i], 1 - FILLER_STAY)
                val leave = 1 - sequence[i].stay.last()
                b.arc(lasts[i], fillers[i + 1], leave / 2)
                if (i + 1 < sequence.size) b.arc(lasts[i], firsts[i + 1], leave / 2)
            }
            val start = DoubleArray(b.nodes.size) { NEG }
            start[fillers[0]] = ln(0.5); start[firsts[0]] = ln(0.5)
            val end = BooleanArray(b.nodes.size)
            end[lasts.last()] = true; end[fillers.last()] = true
            return SequenceGraph(b.nodes, start, end, b.arcs)
        }

        /**
         * Every label in any order and repeated, with background stretches between, in two layers by the seat's
         * state ([SeatOccupancy]): the quiet labels look alike, so the movements before them decide which one it is.
         * A movement is followed by a rest (the background or a quiet label), never directly by another movement: the
         * rows carry no direction, so a sit and a stand-up look alike and only the seat's state parts them; joined
         * directly they would split one movement into alternating pieces, each flipping the seat. A sit or stand-up
         * is followed by the new state's quiet label, not the background: the seat is seen empty (or sat on) before it
         * can change back, or one seated swivel or shift reads as a stand-up and a sit with a background row between
         * (ISSUE-DEC14.4-O242).
         */
        fun free(models: List<LabelModel>, background: RowGaussian, startOccupied: Boolean? = null): SequenceGraph {
            class Layer(val filler: Int) {
                val firsts = ArrayList<Int>()
                val quietFirsts = ArrayList<Int>()
                val lasts = ArrayList<Pair<Int, LabelModel>>()
                val entries get() = listOf(filler) + firsts
                val rests get() = listOf(filler) + quietFirsts
            }
            val b = Builder()
            val layers = listOf(false, true).mapIndexed { index, occupied ->
                val layer = Layer(b.node(Node(background, null, 0, index)))
                models.filter { SeatOccupancy.allowed(it.label, occupied) }.forEach { model ->
                    val ids = model.states.indices.map { s -> b.node(Node(model.states[s], model.label, s, index)) }
                    layer.firsts += ids.first(); layer.lasts += ids.last() to model
                    if (model.label in SequenceTrainer.QUIET_LABELS) layer.quietFirsts += ids.first()
                    ids.forEachIndexed { s, id ->
                        b.arc(id, id, model.stay[s])
                        if (s + 1 < ids.size) b.arc(id, ids[s + 1], 1 - model.stay[s])
                    }
                }
                layer
            }
            layers.forEachIndexed { index, layer ->
                b.arc(layer.filler, layer.filler, FILLER_STAY)
                layer.firsts.forEach { b.arc(layer.filler, it, (1 - FILLER_STAY) / layer.firsts.size) }
                layer.lasts.forEach { (last, model) ->
                    val afterOccupied = SeatOccupancy.after(model.label, index == 1)
                    val target = layers[if (afterOccupied) 1 else 0]
                    val next = when {
                        model.label in SequenceTrainer.QUIET_LABELS -> target.entries
                        afterOccupied != (index == 1) && target.quietFirsts.isNotEmpty() -> target.quietFirsts
                        else -> target.rests
                    }
                    val leave = 1 - model.stay.last()
                    next.forEach { b.arc(last, it, leave / next.size) }
                }
            }
            val entries = layers.filterIndexed { index, _ -> startOccupied == null || startOccupied == (index == 1) }.flatMap { it.entries }
            val start = DoubleArray(b.nodes.size) { NEG }
            entries.forEach { start[it] = ln(1.0 / entries.size) }
            val end = BooleanArray(b.nodes.size)
            layers.forEach { layer -> end[layer.filler] = true; layer.lasts.forEach { end[it.first] = true } }
            return SequenceGraph(b.nodes, start, end, b.arcs)
        }

        /** A missing row is equally likely in every state: only the durations decide its node. */
        private fun emission(node: Node, row: DoubleArray?) = if (row == null) 0.0 else node.gaussian.logDensity(row)

        /** The most likely node per row, or null when no path reaches an end node. */
        fun viterbi(graph: SequenceGraph, obs: List<DoubleArray?>): IntArray? {
            val n = graph.nodes.size
            val rows = obs.size
            if (rows == 0) return null
            val back = Array(rows) { IntArray(n) }
            var prev = DoubleArray(n) { j -> graph.start[j] + emission(graph.nodes[j], obs[0]) }
            for (t in 1 until rows) {
                val cur = DoubleArray(n) { NEG }
                for (j in 0 until n) {
                    var best = NEG; var arg = -1
                    for (arc in graph.incoming[j]) {
                        val v = prev[arc.from] + arc.logP
                        if (v > best) { best = v; arg = arc.from }
                    }
                    if (arg >= 0) {
                        cur[j] = best + emission(graph.nodes[j], obs[t])
                        back[t][j] = arg
                    }
                }
                prev = cur
            }
            var last = -1
            for (j in 0 until n) if (graph.end[j] && prev[j] > NEG && (last < 0 || prev[j] > prev[last])) last = j
            if (last < 0) return null
            val path = IntArray(rows)
            path[rows - 1] = last
            for (t in rows - 1 downTo 1) path[t - 1] = back[t][path[t]]
            return path
        }
    }
}

/** A recording's forced alignment after training; a poor fit is shown to the user for checking. */
data class AlignedRecording(val recording: MotionRecording, val spans: List<LabelSpan>?) {
    /** No alignment, or a label explaining its rows worse than the background does. */
    val poorFit: Boolean get() = spans == null || spans.any { it.label != null && it.meanLogRatio <= 0.0 }
}

data class TrainingResult(val model: SeatModel, val recordings: List<AlignedRecording>, val iterations: Int)

/**
 * A seat's lean axis (ISSUE-DEC1.6-O188): the direction, in the phone's frame, in which the settled gravity direction
 * moves under a sit and back under a stand-up, from the seat's own aligned sits and stand-ups. Posture and the chair's
 * place on the floor change a single movement's lean, so it feeds a weighted feature ([MotionRowFeatures.SETTLE_LEAN]),
 * not a rule.
 */
object LeanAxis {
    /** The [change] (after minus before, unit directions) along [axis], in degrees. */
    fun along(change: DoubleArray, axis: Direction): Double = Math.toDegrees(change[0] * axis.x + change[1] * axis.y + change[2] * axis.z)

    /** Sits' settled changes plus stand-ups' reversed, each between its quiet neighbours; null when none has one. */
    fun learn(grids: List<List<FeatureSample?>>, spans: List<List<LabelSpan>?>): Direction? {
        val sum = DoubleArray(3)
        grids.forEachIndexed { i, grid ->
            val s = spans[i] ?: return@forEachIndexed
            s.forEachIndexed { k, span ->
                val sign = when (span.label) { MotionLabel.SIT -> 1.0; MotionLabel.STAND_UP -> -1.0; else -> return@forEachIndexed }
                val before = s.getOrNull(k - 1)?.takeIf { it.label in SequenceTrainer.QUIET_LABELS } ?: return@forEachIndexed
                val after = s.getOrNull(k + 1)?.takeIf { it.label in SequenceTrainer.QUIET_LABELS } ?: return@forEachIndexed
                val b = grid.subList(maxOf(before.startRow, span.startRow - MotionRowFeatures.SETTLE_ROWS), span.startRow).filterNotNull()
                val a = grid.subList(span.endRow, minOf(after.endRow, span.endRow + MotionRowFeatures.SETTLE_ROWS)).filterNotNull()
                val v = MotionRowFeatures.settledVector(b, a) ?: return@forEachIndexed
                for (d in 0..2) sum[d] += sign * v[d]
            }
        }
        return Direction.of(sum[0], sum[1], sum[2])
    }
}

/**
 * Learns a seat's label models from demonstrations annotated only with the order of what happened
 * (ISSUE-DEC1.6-O188): Viterbi training. [MotionSegmenter]'s active and quiet stretches give the first models,
 * then forced alignment and re-estimation repeat until the alignments stop changing. With `learnLean` the seat's lean
 * axis follows from that alignment ([LeanAxis]) and training continues from it with the lean measured along the axis.
 */
object SequenceTrainer {
    const val MAX_ITERATIONS = 20
    const val MOVEMENT_STATES = 3
    private const val MIN_STAY = 0.01
    private const val MAX_STAY = 0.999

    /** Labels for a state rather than a movement: one state each. */
    val QUIET_LABELS = setOf(MotionLabel.STILL_SEATED, MotionLabel.EMPTY)

    fun stateCount(label: MotionLabel) = if (label in QUIET_LABELS) 1 else MOVEMENT_STATES

    /**
     * The settled lean as a feature: off, since it read the few bags and chair moves recorded as sits; to be weighed
     * again with more of those takes.
     */
    const val LEARN_LEAN_DEFAULT = false

    fun train(recordings: List<MotionRecording>, learnLean: Boolean = LEARN_LEAN_DEFAULT): TrainingResult {
        val usable = recordings.filter { it.samples.isNotEmpty() && it.annotation.isNotEmpty() }
        require(usable.isNotEmpty()) { "no annotated recording" }
        val grids = usable.map { MotionRowFeatures.grid(it.samples) }
        val first = fit(usable, grids, leanAxis = null, startCodes = null)
        if (!learnLean) return first.result
        val axis = LeanAxis.learn(grids, first.result.recordings.map { it.spans }) ?: return first.result
        val second = fit(usable, grids, axis, first.codes)
        return second.result.copy(iterations = first.result.iterations + second.result.iterations)
    }

    private class Fit(val result: TrainingResult, val codes: List<IntArray?>)

    /** Viterbi training with the lean measured along [leanAxis]; [startCodes]: a previous fit's alignment to start from. */
    private fun fit(usable: List<MotionRecording>, grids: List<List<FeatureSample?>>, leanAxis: Direction?, startCodes: List<IntArray?>?): Fit {
        val raw = grids.map { MotionRowFeatures.raw(it, leanAxis = leanAxis) }
        val scale = SeatScale.fit(raw.flatten())
        val obs = raw.map { MotionRowFeatures.splitGain(scale.apply(it)) }
        val background = RowGaussian.fit(obs.flatten().filterNotNull())!!
        val prior = signedPrior(raw, obs)

        val initial = initialModels(usable, grids, obs, background)
        var model = SeatModel(scale, background, if (startCodes == null) initial else reestimate(initial, obs, startCodes, prior, background), leanAxis = leanAxis)
        var previous: List<IntArray?>? = startCodes
        var iterations = 0
        while (iterations < MAX_ITERATIONS) {
            iterations++
            val alignments = usable.indices.map { model.alignScaled(obs[it], usable[it].annotation) }
            val codes = alignments.map { a -> a?.let { stateCodes(it, uniformWithinSpans = iterations == 1 && startCodes == null) } }
            if (previous != null && codes.indices.all { codes[it] contentEqualsNullable previous[it] }) break
            previous = codes
            model = SeatModel(scale, background, reestimate(model.labels, obs, codes, prior, background), leanAxis = leanAxis)
        }
        val aligned = usable.map { AlignedRecording(it, model.align(it.samples, it.annotation)) }
        val result = TrainingResult(SeatModel(scale, background, model.labels, SeatCalmReference.fromGrids(grids), leanAxis), aligned, iterations)
        return Fit(result, previous ?: emptyList())
    }

    private infix fun IntArray?.contentEqualsNullable(other: IntArray?) = this?.contentEquals(other) ?: (other == null)

    private fun initialModels(
        recordings: List<MotionRecording>, grids: List<List<FeatureSample?>>, obs: List<List<DoubleArray?>>, background: RowGaussian
    ): Map<MotionLabel, LabelModel> {
        val activeRows = ArrayList<DoubleArray>(); val quietRows = ArrayList<DoubleArray>()
        val activeLengths = ArrayList<Int>(); val quietLengths = ArrayList<Int>()
        grids.forEachIndexed { i, grid ->
            MotionSegmenter.split(grid).forEach { seg ->
                val span = obs[i].subList(seg.startRow, seg.endRow)
                val rows = span.filterNotNull()
                if (seg.active) { activeRows += rows; activeLengths += span.size } else { quietRows += rows; quietLengths += span.size }
            }
        }
        val active = RowGaussian.fit(activeRows, background) ?: background
        val quiet = RowGaussian.fit(quietRows, background) ?: background
        val activeMean = activeLengths.average().takeIf { !it.isNaN() } ?: MOVEMENT_STATES.toDouble()
        val quietMean = quietLengths.average().takeIf { !it.isNaN() } ?: 10.0
        return recordings.flatMap { it.annotation }.distinct().associateWith { label ->
            val k = stateCount(label)
            val quietLabel = label in QUIET_LABELS
            val rowsPerState = (if (quietLabel) quietMean else activeMean) / k
            LabelModel(label, List(k) { if (quietLabel) quiet else active }, DoubleArray(k) { stayFor(rowsPerState) })
        }
    }

    /** A state lasting [rows] rows on average stays with chance 1 - 1/rows. */
    private fun stayFor(rows: Double) = (1 - 1 / rows.coerceAtLeast(1.0)).coerceIn(MIN_STAY, MAX_STAY)

    /** Per row: -1 background, else label ordinal * 16 + state. The first pass splits each label's span evenly. */
    private fun stateCodes(a: SeatModel.Alignment, uniformWithinSpans: Boolean): IntArray {
        val codes = IntArray(a.path.size) { t -> a.graph.nodes[a.path[t]].let { if (it.label == null) -1 else it.label.ordinal * 16 + it.state } }
        if (!uniformWithinSpans) return codes
        var start = 0
        for (t in 1..a.path.size) {
            if (t == a.path.size || a.graph.startsNewSpan(a.path[t - 1], a.path[t])) {
                val label = a.graph.nodes[a.path[start]].label
                if (label != null) {
                    val k = stateCount(label); val length = t - start
                    for (r in start until t) codes[r] = label.ordinal * 16 + (r - start) * k / length
                }
                start = t
            }
        }
        return codes
    }

    /** The per-movement signed columns: one value per movement, so a state learns their sign from movements, not rows. */
    val SIGNED_COLUMNS = setOf(MotionRowFeatures.STRONGEST_VERTICAL, MotionRowFeatures.SETTLE_LEAN)

    /** Movements of unknown sign a movement state's signed columns start from ([withSignPrior]). */
    const val SIGN_PRIOR_MOVEMENTS = 1.0

    /** Per column: the mean square of the scaled signed column over the movements' rows (its spread when the sign is unknown); 0 elsewhere. */
    private fun signedPrior(raw: List<List<DoubleArray?>>, obs: List<List<DoubleArray?>>): DoubleArray {
        val size = obs.firstNotNullOfOrNull { rows -> rows.firstNotNullOfOrNull { it } }?.size ?: MotionRowFeatures.SIZE
        val prior = DoubleArray(size)
        SIGNED_COLUMNS.forEach { d ->
            var sum = 0.0; var n = 0
            raw.forEachIndexed { i, rows -> rows.forEachIndexed { t, r -> if (r != null && r[d] != 0.0) { obs[i][t]?.let { sum += it[d] * it[d]; n++ } } } }
            prior[d] = if (n == 0) 0.0 else sum / n
        }
        return prior
    }

    /**
     * A movement state's signed columns as if [SIGN_PRIOR_MOVEMENTS] more movements of unknown sign (mean 0, spread
     * [prior]) had been seen besides its [movements]: a label shown once or twice in one direction does not reject the
     * other, while many movements of one sign make it count.
     */
    internal fun withSignPrior(g: RowGaussian, movements: Int, prior: DoubleArray): RowGaussian {
        val mean = g.mean.copyOf(); val variance = g.variance.copyOf()
        val n = movements.toDouble(); val k = SIGN_PRIOR_MOVEMENTS
        SIGNED_COLUMNS.forEach { d ->
            if (d >= prior.size || prior[d] <= 0.0) return@forEach
            val m = n * mean[d] / (n + k)
            val square = (n * (variance[d] + mean[d] * mean[d]) + k * prior[d]) / (n + k)
            mean[d] = m
            variance[d] = (square - m * m).coerceAtLeast(RowGaussian.floor(d))
        }
        return RowGaussian(mean, variance)
    }

    /** A missing row counts for a state's duration, not for its Gaussian; a column no row of a state has, [background]'s. */
    private fun reestimate(
        old: Map<MotionLabel, LabelModel>, obs: List<List<DoubleArray?>>, codes: List<IntArray?>, prior: DoubleArray, background: RowGaussian
    ): Map<MotionLabel, LabelModel> =
        old.mapValues { (label, model) ->
            val states = model.states.indices.map { s ->
                val code = label.ordinal * 16 + s
                val rows = ArrayList<DoubleArray>(); var duration = 0; var visits = 0
                codes.forEachIndexed { i, c ->
                    if (c == null) return@forEachIndexed
                    for (t in c.indices) if (c[t] == code) {
                        obs[i][t]?.let { rows += it }
                        duration++
                        if (t == 0 || c[t - 1] != code) visits++
                    }
                }
                val fitted = RowGaussian.fit(rows, background)
                val gaussian = when {
                    fitted == null -> model.states[s]
                    label in QUIET_LABELS || visits == 0 -> fitted
                    else -> withSignPrior(fitted, visits, prior)
                }
                val stay = if (visits == 0) model.stay[s] else stayFor(duration.toDouble() / visits)
                gaussian to stay
            }
            LabelModel(label, states.map { it.first }, DoubleArray(states.size) { states[it].second })
        }
}

/** The spans as text lines for the user to check, e.g. `  4.1-  6.0 s  SIT           +3.2` (the number: how much better the label explains its rows than the background). */
object MotionTimeline {
    fun format(spans: List<LabelSpan>, periodMs: Long): String = spans.joinToString("\n") { s ->
        String.format(
            Locale.US, "%5.1f-%5.1f s  %-13s %+.1f",
            s.startRow * periodMs / 1000.0, s.endRow * periodMs / 1000.0, s.label?.name ?: "unknown", s.meanLogRatio
        )
    }
}
