package com.jd.core.shared

import java.util.Locale
import kotlin.math.acos
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Where the phone lay when a seat's examples were recorded (ISSUE-DEC1.6-O188): the direction of gravity in the
 * phone's frame, and how far the tilt may settle from it before the examples no longer fit, measured from the
 * seat's own takes (a chair that leans under its sitter stays in place).
 */
data class SeatPosition(val gravity: DoubleArray, val limitDegrees: Double) {
    init { require(gravity.size == 3 && norm(gravity) > 0) { "gravity needs 3 values, not all 0" } }

    override fun equals(other: Any?) = other is SeatPosition && gravity.contentEquals(other.gravity) && limitDegrees == other.limitDegrees
    override fun hashCode() = 31 * gravity.contentHashCode() + limitDegrees.hashCode()

    companion object {
        /** The take's tilt reference, written by [DemoRecorder] as `x,y,z`. */
        const val HEADER = "gravity"

        /**
         * A settled tilt below this is not told from the mount's own give and the gravity estimate's wander; the
         * limit is also at least twice the largest settled tilt in the takes.
         */
        const val MIN_LIMIT_DEGREES = 3.0

        fun formatGravity(g: DoubleArray): String = g.joinToString(",") { String.format(Locale.US, "%.4f", it) }

        /** null for an absent or malformed header value. */
        fun parseGravity(text: String?): DoubleArray? {
            val values = text?.split(',')?.mapNotNull { it.trim().toDoubleOrNull() } ?: return null
            return values.takeIf { it.size == 3 && norm(it.toDoubleArray()) > 0 }?.toDoubleArray()
        }

        /**
         * The seat's position from the takes that carry their gravity: the mean direction, and a limit twice the
         * furthest a take's quiet rows settled from it (its own tilt plus its reference's angle from the mean).
         * null when no take carries it (recorded before Dec8.10).
         */
        fun fromRecordings(recordings: List<MotionRecording>): SeatPosition? {
            val withGravity = recordings.mapNotNull { r -> parseGravity(r.header[HEADER])?.let { r to it } }
            if (withGravity.isEmpty()) return null
            val sum = DoubleArray(3)
            withGravity.forEach { (_, g) -> val n = norm(g); for (i in 0..2) sum[i] += g[i] / n }
            if (norm(sum) == 0.0) return null
            val mean = DoubleArray(3) { sum[it] / withGravity.size }
            val furthest = withGravity.maxOf { (r, g) -> angleDegrees(mean, g) + quietTilt(r.samples) }
            return SeatPosition(mean, max(2 * furthest, MIN_LIMIT_DEGREES))
        }

        /** The largest tilt from the take's reference in its quiet stretches; a movement's own swing is not a position. */
        private fun quietTilt(samples: List<FeatureSample>): Double {
            val grid = MotionRowFeatures.grid(samples)
            return MotionSegmenter.split(grid).filter { !it.active }
                .maxOfOrNull { seg -> (seg.startRow until seg.endRow).maxOf { grid[it]?.tiltDegrees ?: 0.0 } } ?: 0.0
        }

        internal fun norm(g: DoubleArray) = sqrt(g[0] * g[0] + g[1] * g[1] + g[2] * g[2])

        fun angleDegrees(a: DoubleArray, b: DoubleArray): Double {
            val na = norm(a); val nb = norm(b)
            if (na == 0.0 || nb == 0.0) return 0.0
            return Math.toDegrees(acos(((a[0] * b[0] + a[1] * b[1] + a[2] * b[2]) / (na * nb)).coerceIn(-1.0, 1.0)))
        }
    }
}

/**
 * Tells when the phone's tilt settles away from the seat's recorded position, or back (ISSUE-DEC1.6-O188). The rows'
 * tilt must be measured from that position ([FeatureBuffer.setReference]). Settled: over [settleMs] the tilt moved
 * less than half the limit, so a sit's or a knock's swing and a phone in a hand never count; only the settled level
 * is compared with the limit. Reports changes only; the first settled level away from the position is one.
 */
class PositionWatch(val limitDegrees: Double, val settleMs: Long = 10_000L, val periodMs: Long = MotionRowFeatures.PERIOD_MS) {
    data class Change(val moved: Boolean, val tiltDegrees: Double, val atMs: Long) {
        fun describe(limitDegrees: Double): String = if (moved) String.format(
            Locale.US, "phone moved: tilt settled %.1f deg from the recorded position (limit %.1f); the seat's examples need re-recording",
            tiltDegrees, limitDegrees
        ) else String.format(Locale.US, "phone back in place: tilt settled %.1f deg from the recorded position (limit %.1f)", tiltDegrees, limitDegrees)
    }

    private val recent = ArrayDeque<FeatureSample>()

    @Volatile var moved = false
        private set

    @Synchronized
    fun onRow(sample: FeatureSample): Change? {
        recent.addLast(sample)
        while (recent.first().timeMs <= sample.timeMs - settleMs) recent.removeFirst()
        // A full window of rows: a short stretch, or one cut by a sensor pause, is not yet a settled level.
        if (recent.size < settleMs / periodMs * 8 / 10) return null
        val tilts = recent.map { it.tiltDegrees }
        if (tilts.max() - tilts.min() > limitDegrees / 2) return null
        val level = SeatScale.median(tilts)
        val nowMoved = level > limitDegrees
        if (nowMoved == moved) return null
        moved = nowMoved
        return Change(nowMoved, level, sample.timeMs)
    }

    companion object {
        /**
         * The watch for a newly loaded model at [position] (ISSUE-DEC9.6-O223): the [running] one, kept with what it
         * knows, when the model before was recorded at the same position (a retrain or an undo keeps it), so a phone
         * already moved stays moved without a second report; else a new one. Without a recorded position the tilt is
         * measured afresh from the next row, so the watch is new too.
         */
        fun forModel(position: SeatPosition?, previousPosition: SeatPosition?, running: PositionWatch?): PositionWatch =
            if (running != null && position != null && position == previousPosition) running
            else PositionWatch(position?.limitDegrees ?: SeatPosition.MIN_LIMIT_DEGREES)
    }
}
