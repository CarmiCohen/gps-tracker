package com.jd.core.shared

import kotlin.math.max

/**
 * A calm for [MotionSegmenter] (ISSUE-DEC9.7-O227): per measured feature (energy and tilt step, [FEATURES]) the
 * level and robust spread a quiet row has. A row is active by how far above this calm it lies.
 */
class SeatCalm(val level: DoubleArray, val spread: DoubleArray) {
    init {
        require(level.size == SIZE && spread.size == SIZE && spread.all { it > 0 }) { "a calm of ${level.size} features, $SIZE expected" }
    }

    /** Never below [floor], level or spread. */
    fun atLeast(floor: SeatCalm) = SeatCalm(
        DoubleArray(SIZE) { max(level[it], floor.level[it]) },
        DoubleArray(SIZE) { max(spread[it], floor.spread[it]) }
    )

    /** [weight] of the way from this calm to [other]. */
    fun towards(other: SeatCalm, weight: Double) = SeatCalm(
        DoubleArray(SIZE) { level[it] + weight * (other.level[it] - level[it]) },
        DoubleArray(SIZE) { spread[it] + weight * (other.spread[it] - spread[it]) }
    )

    companion object {
        /** The [MotionRowFeatures.base] columns judged, in the calm's order. */
        val FEATURES = intArrayOf(MotionRowFeatures.ENERGY, MotionRowFeatures.TILT_STEP)
        val SIZE = FEATURES.size

        /** The calm of [rows] ([MotionRowFeatures.base] rows); null when there are none. */
        fun of(rows: List<DoubleArray>): SeatCalm? {
            if (rows.isEmpty()) return null
            val level = DoubleArray(SIZE); val spread = DoubleArray(SIZE)
            FEATURES.forEachIndexed { i, f ->
                val values = rows.map { it[f] }
                level[i] = SeatScale.median(values)
                spread[i] = SeatScale.robustSpread(values, level[i])
            }
            return SeatCalm(level, spread)
        }
    }
}

/**
 * A seat's calm learned from its takes (ISSUE-DEC9.7-O227): [calm], the quiet rows' level and spread, and [floor], the
 * quietest stretches' (the sensor's own noise): no calm the live decoder tracks goes below it, so tremor within the
 * noise of a perfectly still phone is never a movement.
 */
class SeatCalmReference(val calm: SeatCalm, val floor: SeatCalm) {
    companion object {
        /** A stretch judged for the floor: 2 s of rows with none missing. */
        const val FLOOR_BLOCK_ROWS = 20
        /** The floor: this quantile of the stretches' levels and spreads, so one odd stretch does not set it. */
        const val FLOOR_QUANTILE = 0.1

        /**
         * From the quiet rows of [grids] ([MotionRowFeatures.grid]), split by each take's own calm as in training;
         * null when no take has a quiet row.
         */
        fun fromGrids(grids: List<List<FeatureSample?>>): SeatCalmReference? {
            val quiet = ArrayList<DoubleArray>()
            val blocks = ArrayList<SeatCalm>()
            grids.forEach { grid ->
                val base = MotionRowFeatures.base(grid)
                MotionSegmenter.split(grid, base).filter { !it.active }.forEach { seg ->
                    val run = ArrayList<DoubleArray>()
                    for (r in seg.startRow..seg.endRow) {
                        val row = if (r < seg.endRow) base[r] else null
                        if (row != null) {
                            quiet += row
                            run += row
                            if (run.size == FLOOR_BLOCK_ROWS) { SeatCalm.of(run)?.let { blocks += it }; run.clear() }
                        } else run.clear()
                    }
                }
            }
            val calm = SeatCalm.of(quiet) ?: return null
            if (blocks.isEmpty()) return SeatCalmReference(calm, calm)
            val floor = SeatCalm(
                DoubleArray(SeatCalm.SIZE) { i -> quantile(blocks.map { it.level[i] }) },
                DoubleArray(SeatCalm.SIZE) { i -> quantile(blocks.map { it.spread[i] }) }
            )
            return SeatCalmReference(calm.atLeast(floor), floor)
        }

        private fun quantile(values: List<Double>): Double {
            val sorted = values.sorted()
            return sorted[((sorted.size - 1) * FLOOR_QUANTILE).toInt()]
        }
    }
}

/**
 * The live seat's calm (ISSUE-DEC9.7-O227): starts at the takes' calm and follows the seat slowly, learning only from
 * stretches the decoder judged quiet (empty or still seated), so steady fidgeting does not raise it; never below the
 * takes' floor. Without a takes' calm (a model file before version 4) it starts at the first quiet stretch's.
 * Thread-safe.
 */
class CalmTracker(private val start: SeatCalmReference?, val trackMs: Long = TRACK_MS) {
    private var current: SeatCalm? = start?.calm

    @Synchronized
    fun reference(): SeatCalm? = current

    /** A quiet stretch's [rows] ([MotionRowFeatures.base] rows) lasting [durationMs] move the calm that share of [trackMs] towards theirs. */
    @Synchronized
    fun learn(rows: List<DoubleArray>, durationMs: Long) {
        if (rows.size < MIN_LEARN_ROWS) return
        val seen = SeatCalm.of(rows) ?: return
        val now = current
        val next = if (now == null) seen else now.towards(seen, (durationMs.toDouble() / trackMs).coerceIn(0.0, 1.0))
        current = start?.floor?.let { next.atLeast(it) } ?: next
    }

    companion object {
        /** A quiet stretch as long as this replaces the calm; a shorter one moves it its share. */
        const val TRACK_MS = 30 * 60_000L
        /** Fewer quiet rows give no spread worth learning. */
        const val MIN_LEARN_ROWS = 20
    }
}
