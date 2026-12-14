package com.jd.core.shared

import java.util.Locale
import kotlin.math.PI
import kotlin.math.ln

/** Diagonal Gaussian over scaled rows (ISSUE-DEC1.6-O188). */
class RowGaussian(val mean: DoubleArray, val variance: DoubleArray) {
    private val norm = -0.5 * variance.sumOf { ln(2 * PI * it) }

    fun logDensity(x: DoubleArray): Double {
        var s = norm
        for (i in mean.indices) {
            val d = x[i] - mean[i]
            s -= 0.5 * d * d / variance[i]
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

        fun fit(rows: List<DoubleArray>): RowGaussian? {
            if (rows.isEmpty()) return null
            val size = rows[0].size
            val mean = DoubleArray(size) { d -> rows.sumOf { it[d] } / rows.size }
            val variance = DoubleArray(size) { d ->
                (rows.sumOf { (it[d] - mean[d]) * (it[d] - mean[d]) } / rows.size).coerceAtLeast(floor(d))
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
 * the live decoder (ISSUE-DEC9.7-O227), null in a model file before version 4.
 */
class SeatModel(
    val scale: SeatScale, val background: RowGaussian, val labels: Map<MotionLabel, LabelModel>, val calm: SeatCalmReference? = null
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
        MotionRowFeatures.splitGain(scale.apply(MotionRowFeatures.raw(MotionRowFeatures.grid(samples), calm)))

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
        MotionLabel.EMPTY, MotionLabel.SIT -> !occupied
        MotionLabel.STILL_SEATED, MotionLabel.SHIFT, MotionLabel.STAND_UP -> occupied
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
 * Learns a seat's label models from demonstrations annotated only with the order of what happened
 * (ISSUE-DEC1.6-O188): Viterbi training. [MotionSegmenter]'s active and quiet stretches give the first models,
 * then forced alignment and re-estimation repeat until the alignments stop changing.
 */
object SequenceTrainer {
    const val MAX_ITERATIONS = 20
    const val MOVEMENT_STATES = 3
    private const val MIN_STAY = 0.01
    private const val MAX_STAY = 0.999

    /** Labels for a state rather than a movement: one state each. */
    val QUIET_LABELS = setOf(MotionLabel.STILL_SEATED, MotionLabel.EMPTY)

    fun stateCount(label: MotionLabel) = if (label in QUIET_LABELS) 1 else MOVEMENT_STATES

    fun train(recordings: List<MotionRecording>): TrainingResult {
        val usable = recordings.filter { it.samples.isNotEmpty() && it.annotation.isNotEmpty() }
        require(usable.isNotEmpty()) { "no annotated recording" }
        val grids = usable.map { MotionRowFeatures.grid(it.samples) }
        val raw = grids.map { MotionRowFeatures.raw(it) }
        val scale = SeatScale.fit(raw.flatten())
        val obs = raw.map { MotionRowFeatures.splitGain(scale.apply(it)) }
        val background = RowGaussian.fit(obs.flatten().filterNotNull())!!

        var model = SeatModel(scale, background, initialModels(usable, grids, obs, background))
        var previous: List<IntArray?>? = null
        var iterations = 0
        while (iterations < MAX_ITERATIONS) {
            iterations++
            val alignments = usable.indices.map { model.alignScaled(obs[it], usable[it].annotation) }
            val codes = alignments.map { a -> a?.let { stateCodes(it, uniformWithinSpans = iterations == 1) } }
            if (previous != null && codes.indices.all { codes[it] contentEqualsNullable previous[it] }) break
            previous = codes
            model = SeatModel(scale, background, reestimate(model.labels, obs, codes))
        }
        val aligned = usable.map { AlignedRecording(it, model.align(it.samples, it.annotation)) }
        return TrainingResult(SeatModel(scale, background, model.labels, SeatCalmReference.fromGrids(grids)), aligned, iterations)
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
        val active = RowGaussian.fit(activeRows) ?: background
        val quiet = RowGaussian.fit(quietRows) ?: background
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

    /** A missing row counts for a state's duration, not for its Gaussian. */
    private fun reestimate(old: Map<MotionLabel, LabelModel>, obs: List<List<DoubleArray?>>, codes: List<IntArray?>): Map<MotionLabel, LabelModel> =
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
                val gaussian = RowGaussian.fit(rows) ?: model.states[s]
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
