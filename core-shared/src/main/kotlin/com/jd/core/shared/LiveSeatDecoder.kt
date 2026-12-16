package com.jd.core.shared

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.Locale
import kotlin.random.Random

/**
 * A seat's trained models as a file (ISSUE-DEC1.6-O188): written on the PC by the evaluation, read by the Sensor's
 * live decoder. A file of another format version is refused rather than misread.
 */
object SeatModelFile {
    /**
     * 2: the settled-change feature ([MotionRowFeatures.SETTLE_SHIFT]); 3: the tilt step between rows' directions
     * ([MotionRowFeatures.tiltStep]); 4: the takes' calm ([SeatCalmReference]); 5: the settled pressure change
     * ([MotionRowFeatures.SETTLE_PRESSURE]) in place of the pressure step between rows, so an older file is misread;
     * 6: the signed per-movement columns ([MotionRowFeatures.STRONGEST_VERTICAL], [MotionRowFeatures.SETTLE_LEAN]) and
     * the seat's lean axis; 7: the movement's shape ([MotionRowFeatures.CONCENTRATION], [MotionRowFeatures.TILT_PATH])
     * and the settled heading ([MotionRowFeatures.SETTLE_HEADING]).
     */
    const val VERSION = 7
    const val OLDEST_VERSION = 7

    @Serializable private class Gaussian(val mean: List<Double>, val variance: List<Double>)
    @Serializable private class Label(val label: String, val states: List<Gaussian>, val stay: List<Double>)
    @Serializable private class Position(val gravity: List<Double>, val limitDegrees: Double)
    /** Per [SeatCalm.FEATURES]. */
    @Serializable private class Calm(val level: List<Double>, val spread: List<Double>, val floorLevel: List<Double>, val floorSpread: List<Double>)
    /** [position]: absent in a model from takes without their gravity; [calm], [leanAxis]: absent when the model has none. */
    @Serializable private class File(
        val version: Int, val periodMs: Long, val median: List<Double>, val spread: List<Double>,
        val background: Gaussian, val labels: List<Label>, val position: Position? = null, val calm: Calm? = null,
        val leanAxis: List<Double>? = null
    )

    private val json = Json { prettyPrint = true }

    fun encode(model: SeatModel, periodMs: Long = MotionRowFeatures.PERIOD_MS, position: SeatPosition? = null): String = json.encodeToString(
        File.serializer(),
        File(
            VERSION, periodMs, model.scale.median.toList(), model.scale.spread.toList(), model.background.toFile(),
            model.labels.values.map { m -> Label(m.label.name, m.states.map { it.toFile() }, m.stay.toList()) },
            position?.let { Position(it.gravity.toList(), it.limitDegrees) },
            model.calm?.let { Calm(it.calm.level.toList(), it.calm.spread.toList(), it.floor.level.toList(), it.floor.spread.toList()) },
            model.leanAxis?.let { listOf(it.x, it.y, it.z) }
        )
    )

    /** The recorded position, null when the file has none; throws [IllegalArgumentException] on a malformed one. */
    fun decodePosition(text: String): SeatPosition? {
        val f = runCatching { Json.decodeFromString(File.serializer(), text) }
            .getOrElse { throw IllegalArgumentException("not a seat model: ${it.message}") }
        val p = f.position ?: return null
        require(p.limitDegrees > 0) { "seat position limit ${p.limitDegrees}" }
        return runCatching { SeatPosition(p.gravity.toDoubleArray(), p.limitDegrees) }
            .getOrElse { throw IllegalArgumentException("seat position: ${it.message}") }
    }

    /** Throws [IllegalArgumentException] on another version, an unknown label or a size mismatch. */
    fun decode(text: String): SeatModel {
        val f = runCatching { Json.decodeFromString(File.serializer(), text) }
            .getOrElse { throw IllegalArgumentException("not a seat model: ${it.message}") }
        require(f.version in OLDEST_VERSION..VERSION) { "seat model version ${f.version}, $OLDEST_VERSION to $VERSION expected" }
        require(f.periodMs == MotionRowFeatures.PERIOD_MS) { "seat model rows of ${f.periodMs} ms, ${MotionRowFeatures.PERIOD_MS} expected" }
        val size = MotionRowFeatures.SIZE
        require(f.median.size == size && f.spread.size == size) { "seat model scale of ${f.median.size} features, $size expected" }
        val labels = f.labels.associate { l ->
            val label = MotionLabel.entries.firstOrNull { it.name == l.label } ?: throw IllegalArgumentException("unknown label '${l.label}'")
            require(l.states.isNotEmpty() && l.states.size == l.stay.size) { "${l.label}: ${l.states.size} states, ${l.stay.size} stay chances" }
            label to LabelModel(label, l.states.map { it.toGaussian(size) }, l.stay.toDoubleArray())
        }
        val calm = f.calm?.let { c ->
            runCatching {
                SeatCalmReference(SeatCalm(c.level.toDoubleArray(), c.spread.toDoubleArray()), SeatCalm(c.floorLevel.toDoubleArray(), c.floorSpread.toDoubleArray()))
            }.getOrElse { throw IllegalArgumentException("seat calm: ${it.message}") }
        }
        val axis = f.leanAxis?.let { a ->
            require(a.size == 3) { "seat lean axis of ${a.size} values, 3 expected" }
            Direction.of(a[0], a[1], a[2]) ?: throw IllegalArgumentException("seat lean axis of zero length")
        }
        return SeatModel(SeatScale(f.median.toDoubleArray(), f.spread.toDoubleArray()), f.background.toGaussian(size), labels, calm, axis)
    }

    private fun RowGaussian.toFile() = Gaussian(mean.toList(), variance.toList())

    private fun Gaussian.toGaussian(size: Int): RowGaussian {
        require(mean.size == size && variance.size == size && variance.all { it > 0 }) { "a state of ${mean.size} features, $size expected" }
        return RowGaussian(mean.toDoubleArray(), variance.toDoubleArray())
    }
}

/**
 * A stretch the live decoder settled: a label, or unknown (null), and the seat's state after it (null: not known).
 * [rows]: the span's rows with up to [LiveSeatDecoder.contextMs] on each side, so a correction can teach the seat;
 * [decoderRun]: the decoder's [LiveSeatDecoder.run] that reported it; [carriedBefore]: the state the decoder held when
 * the span began (null: unknown), which tells whether the decoder was in charge of the seat ([SeatAlarmJudge]).
 */
data class LiveSpan(
    val label: MotionLabel?, val startMs: Long, val endMs: Long, val meanLogRatio: Double, val occupiedAfter: Boolean?,
    val rows: List<FeatureSample> = emptyList(), val decoderRun: Long = 0L, val carriedBefore: Boolean? = null
) {
    fun describe(nowMs: Long): String = String.format(
        Locale.US, "%s %.1f s, ended %.1f s ago, %+.1f, seat %s",
        label?.name ?: "unknown", (endMs - startMs) / 1000.0, (nowMs - endMs) / 1000.0, meanLogRatio, seatText(occupiedAfter)
    )

    companion object {
        fun seatText(occupied: Boolean?) = when (occupied) { true -> "occupied"; false -> "empty"; null -> "unknown" }
    }
}

/** A span the live decoder has not settled yet ([LiveSeatDecoder.provisional]); times on the rows' clock. */
data class ProvisionalSpan(val label: MotionLabel?, val startMs: Long, val endMs: Long)

/**
 * The seat's label models run on the live rows (ISSUE-DEC1.6-O188). Each [step] decodes the last [windowMs] with the
 * offline decoder, starting from the seat's state at the window's start, and reports the spans that ended at least
 * [lagMs] before the newest row: by then later rows rarely move them. A sit or stand-up changes the carried state;
 * a quiet label tells it too ([SeatOccupancy]), so an unknown start state is learned from the first label that implies it.
 * While [paused] (the phone moved from where the examples were recorded) rows are ignored and the state is unknown.
 * Movements are judged against the seat's tracked calm ([calm], ISSUE-DEC9.7-O227), which learns from the spans it
 * decodes empty or still seated. [onRow] runs on the sensor thread, [step] on one worker thread.
 */
class LiveSeatDecoder(
    private val model: SeatModel,
    startOccupied: Boolean? = null,
    val windowMs: Long = 60_000L,
    val lagMs: Long = 5_000L,
    val periodMs: Long = MotionRowFeatures.PERIOD_MS,
    /** The settled seat on each side of a movement ([MotionRowFeatures.SETTLE_ROWS]) goes with a span's rows. */
    val contextMs: Long = MotionRowFeatures.SETTLE_ROWS * periodMs
) {
    /** The seat's calm, shared with teach mode; kept across pauses and resets (the seat's calm does not change with them). */
    val calm = CalmTracker(model.calm)
    private val rows = ArrayDeque<FeatureSample>()
    /** The seat's state from each time on, in time order; the first entry holds from the start. */
    private val changes = ArrayList<Pair<Long, Boolean?>>().apply { add(Long.MIN_VALUE to startOccupied) }
    /** The end of the last settled span: what ends by then was reported (or deliberately not). */
    private var settledUntilMs = Long.MIN_VALUE
    /** Raised by [setOccupied], so a step decoded before it does not report. */
    private var generation = 0
    /** A taught state's time: rows before it are kept as context but not decoded, so the decoder does not argue with it. */
    private var decodeFromMs = Long.MIN_VALUE
    /** The time of the newest evidence for the present state (a span, a taught label, a correction); a reset's state has none. */
    private var evidenceMs = Long.MIN_VALUE

    /**
     * This run's id, carried by its spans: a new one at each reset (a pause, a resume, a state set from the PC) and in
     * each new decoder (a model loaded, a Sensor restart), so a correction knows whether the state's story since its
     * span is all this decoder's own.
     */
    @Volatile var run: Long = Random.nextLong()
        private set

    /** Not decoding: the seat's examples do not fit the phone's present position. */
    @Volatile var paused = false
        private set

    /**
     * The spans of the newest [step] not settled yet, the last one usually still going: they may still change, so they
     * only confirm what the fixed rules saw ([SeatAlarmJudge]). Empty after a reset.
     */
    @Volatile var provisional: List<ProvisionalSpan> = emptyList()
        private set

    val occupied: Boolean? @Synchronized get() = if (paused) null else changes.last().second

    /** The newest row's time, the clock of the spans' times. */
    val newestRowMs: Long? @Synchronized get() = rows.lastOrNull()?.timeMs

    @Synchronized
    fun onRow(sample: FeatureSample) {
        if (paused) return
        rows.addLast(sample)
        while (rows.first().timeMs <= sample.timeMs - windowMs) rows.removeFirst()
    }

    /** The seat's state from now on, e.g. told by the PC: the rows so far are dropped, so nothing before it is decoded against it. */
    @Synchronized
    fun setOccupied(state: Boolean?) {
        reset(state)
    }

    /**
     * Stops decoding until [resume]: the rows so far are dropped (the move's own rows among them) and the state is
     * forgotten, since the seat may change unseen meanwhile. Returns false when already paused.
     */
    @Synchronized
    fun pause(): Boolean {
        if (paused) return false
        reset(null)
        paused = true
        return true
    }

    /** Decodes again from the next row, the state unknown until a label tells it (or as set while paused). */
    @Synchronized
    fun resume(): Boolean {
        if (!paused) return false
        reset(changes.last().second)
        paused = false
        return true
    }

    /**
     * A taught [label] ([SeatTeach]) ending at [endMs]: when the seat's state it implies differs from the decoder's,
     * that state holds from [endMs] on, decoding restarts there and nothing ending by then is reported; the rows are
     * kept. Returns the state set, null when unchanged (the label implies none, the decoder agrees, or paused).
     */
    @Synchronized
    fun teach(label: MotionLabel, endMs: Long): Boolean? {
        if (paused) return null
        val after = SeatOccupancy.before(label)?.let { SeatOccupancy.after(label, it) } ?: return null
        // Agreeing or not, the person said it: a correction of an earlier span no longer overrides it.
        evidenceMs = maxOf(evidenceMs, endMs)
        if (changes.last().second == after) return null
        // The first entry, from the start, is never later than endMs.
        changes.removeAll { it.first > endMs }
        changes += maxOf(endMs, changes.last().first) to after
        decodeFromMs = maxOf(decodeFromMs, endMs)
        settledUntilMs = maxOf(settledUntilMs, endMs)
        generation++
        return after
    }

    /**
     * A Monitor's correction of an earlier span ([SeatVerdict]), reported by run [spanRun] and ending at [spanEndMs], left
     * the seat [state]: it holds from the last settled span on, the rows kept and decoded again from there. Only when
     * the present state's story is all after that span's own: the same run (no pause, reset or restart since), and no
     * newer evidence (a later sit or stand-up, a quiet span that told an unknown state, a taught label). An unknown
     * state held since before the span is corrected too. Returns the state set, null when unchanged or not allowed.
     */
    @Synchronized
    fun correct(state: Boolean, spanRun: Long, spanEndMs: Long): Boolean? {
        if (paused || spanRun != run || evidenceMs > spanEndMs) return null
        evidenceMs = spanEndMs
        if (changes.last().second == state) return null
        val fromMs = maxOf(settledUntilMs, changes.last().first)
        changes += fromMs to state
        decodeFromMs = maxOf(decodeFromMs, fromMs)
        generation++
        return state
    }

    /** A [PositionWatch]'s change: paused while the phone is away from the recorded position. False when no change. */
    fun follow(change: PositionWatch.Change): Boolean = if (change.moved) pause() else resume()

    private fun reset(state: Boolean?) {
        rows.clear()
        changes.clear()
        changes += Long.MIN_VALUE to state
        settledUntilMs = Long.MIN_VALUE
        decodeFromMs = Long.MIN_VALUE
        evidenceMs = Long.MIN_VALUE
        run = Random.nextLong()
        provisional = emptyList()
        generation++
    }

    /**
     * Decodes from the end of what was reported, in the state it left: the rows before are context for the features
     * only, so a new decoding cannot change the seat unseen in rows already reported and then report a quiet label
     * that implies the other state.
     */
    fun step(): List<LiveSpan> {
        val window: List<FeatureSample>
        val startState: Boolean?
        val fromMs: Long
        val decodedGeneration: Int
        synchronized(this) {
            window = rows.filter { it.timeMs >= decodeFromMs }
            if (window.isEmpty()) return emptyList()
            fromMs = maxOf(settledUntilMs, window.first().timeMs)
            startState = stateAt(fromMs)
            decodedGeneration = generation
        }
        val times = rowTimes(window)
        val fromRow = times.indexOfFirst { it >= fromMs }.let { if (it < 0) times.size else it }
        val spans = model.decode(window, startState, calm.reference(), fromRow)
        val lastMs = window.last().timeMs
        val quiet = ArrayList<LabelSpan>()
        val result = ArrayList<LiveSpan>()
        val open = ArrayList<ProvisionalSpan>()
        synchronized(this) {
            if (decodedGeneration != generation) return emptyList()
            for (span in spans) {
                val startMs = times[span.startRow]
                val endMs = if (span.endRow < times.size) times[span.endRow] else lastMs + periodMs
                // A label explaining its rows worse than the background is no evidence: unknown.
                val label = span.label?.takeIf { span.meanLogRatio > 0 }
                if (endMs > lastMs + periodMs - lagMs) {
                    open += ProvisionalSpan(label, startMs, endMs)
                    continue
                }
                if (endMs <= settledUntilMs) continue
                settledUntilMs = endMs
                val rows = window.filter { it.timeMs >= startMs - contextMs && it.timeMs < endMs + contextMs }
                val carried = changes.last().second
                result += LiveSpan(label, startMs, endMs, span.meanLogRatio, apply(label, startMs, endMs), rows, run, carried)
                if (label in SequenceTrainer.QUIET_LABELS) quiet += span
                // The spans after a rejected one were decoded from the seat it implied: the next step decodes them again.
                if (label != span.label) break
            }
            provisional = open
            val windowStart = window.first().timeMs
            while (changes.size > 1 && changes[1].first <= windowStart) changes.removeAt(0)
        }
        if (quiet.isNotEmpty()) {
            val base = MotionRowFeatures.base(MotionRowFeatures.grid(window, periodMs))
            quiet.forEach { s -> calm.learn(base.subList(s.startRow, s.endRow).filterNotNull(), (s.endRow - s.startRow) * periodMs) }
        }
        return result
    }

    /** The state after a span of [label]; the newest evidence wins over the carried state. */
    private fun apply(label: MotionLabel?, startMs: Long, endMs: Long): Boolean? {
        val current = changes.last().second
        if (label == null) return current
        val before = SeatOccupancy.before(label) ?: current
        if (before != current) change(startMs, before)
        val after = before?.let { SeatOccupancy.after(label, it) }
        if (after != before) change(endMs, after)
        return after
    }

    private fun change(atMs: Long, state: Boolean?) {
        changes += maxOf(atMs, changes.last().first) to state
        evidenceMs = maxOf(evidenceMs, atMs)
    }

    private fun stateAt(timeMs: Long): Boolean? = changes.last { it.first <= timeMs }.second

    /** Each grid row's time ([MotionRowFeatures.grid]): a sample's own, a missing row one period after the row before. */
    private fun rowTimes(window: List<FeatureSample>): LongArray {
        val grid = MotionRowFeatures.grid(window, periodMs)
        val times = LongArray(grid.size)
        grid.forEachIndexed { r, s -> times[r] = s?.timeMs ?: (times[r - 1] + periodMs) }
        return times
    }
}
