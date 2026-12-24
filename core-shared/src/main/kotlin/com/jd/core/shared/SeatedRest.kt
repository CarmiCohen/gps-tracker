package com.jd.core.shared

import java.util.Locale
import kotlin.math.acos
import kotlin.math.sqrt

/**
 * How far the phone may come to rest, while seated, from where it lay before the sit (ISSUE-DEC10.2-O228): judged by
 * the seat, not by one limit for every seat, since a chair's frame may lean more under its sitter than a cushion.
 * With [position] (a seat model's recorded position) and the phone lying within it before the sit, only a rest outside
 * the position alarms: its limit was measured from the seat's own takes, sits included. Otherwise the rest's angle
 * from before the sit is compared with [leanLimitDegrees], learned from the seat's taught examples ([of]) and never
 * below the fixed [SIT_PERIOD_NEW_REST_DEG].
 */
class SeatedRest(val position: SeatPosition?, val leanLimitDegrees: Double, private val learnedFrom: Int = 0) {

    /** The alarm's detail when the rest [rx], [ry], [rz] does not fit the seat, from the gravity [bx], [by], [bz] before the sit; else null. */
    fun judge(rx: Double, ry: Double, rz: Double, bx: Double, by: Double, bz: Double): UserText? {
        val p = position
        if (p != null && angle(bx, by, bz, p.gravity[0], p.gravity[1], p.gravity[2]) <= p.limitDegrees) {
            val off = angle(rx, ry, rz, p.gravity[0], p.gravity[1], p.gravity[2])
            return if (off <= p.limitDegrees) null else userText(UserTextKey.SEATED_REST_OFF_POSITION, oneDecimal(off), oneDecimal(p.limitDegrees))
        }
        val lean = angle(rx, ry, rz, bx, by, bz)
        if (lean < leanLimitDegrees) return null
        return if (learnedFrom > 0) userText(UserTextKey.SEATED_REST_LEARNED, oneDecimal(lean), oneDecimal(leanLimitDegrees), learnedFrom)
        else userText(UserTextKey.SEATED_REST_FIXED, oneDecimal(lean), oneDecimal(leanLimitDegrees))
    }

    private fun oneDecimal(degrees: Double): String = String.format(Locale.US, "%.1f", degrees)

    /** For the log: which evidence judges the seated tilt. */
    fun describe(): String {
        val lean = if (learnedFrom > 0) String.format(Locale.US, "%.1f deg, learned from %d taught examples", leanLimitDegrees, learnedFrom)
        else String.format(Locale.US, "%.1f deg, fixed", leanLimitDegrees)
        val where = position?.let { String.format(Locale.US, "recorded position, limit %.1f deg; otherwise ", it.limitDegrees) }.orEmpty()
        return "$where$lean from before the sit"
    }

    companion object {
        /** The labels whose settled change is the seat's own lean under a sitter; a bag, a knock or other are not. */
        val LEAN_LABELS = setOf(MotionLabel.SIT, MotionLabel.STAND_UP, MotionLabel.SHIFT)

        /** No seat evidence: the fixed limit. */
        val FIXED = SeatedRest(null, SIT_PERIOD_NEW_REST_DEG)

        /**
         * The seat's rule from its model's [position] and its taught or judged [examples]: the lean limit is twice the
         * largest settled change of a found sit, stand-up or shift (the margin [SeatPosition] gives its takes), at
         * least [SIT_PERIOD_NEW_REST_DEG].
         */
        fun of(position: SeatPosition?, examples: List<TaughtExample>): SeatedRest {
            val leans = examples.filter { it.found && it.label in LEAN_LABELS }.mapNotNull(::settledLean)
            val learned = leans.maxOrNull()?.let { 2 * it }
            return if (learned == null || learned <= SIT_PERIOD_NEW_REST_DEG) SeatedRest(position, SIT_PERIOD_NEW_REST_DEG)
            else SeatedRest(position, learned, leans.size)
        }

        /** The angle between the mean gravity directions of the example's rows before and after its movement; null without both. */
        fun settledLean(example: TaughtExample): Double? {
            val before = example.rows.filter { it.timeMs < example.startMs }.mapNotNull { it.down }
            val after = example.rows.filter { it.timeMs >= example.endMs }.mapNotNull { it.down }
            val a = Direction.mean(before) ?: return null
            val b = Direction.mean(after) ?: return null
            return a.angleDegrees(b)
        }

        private fun angle(ax: Double, ay: Double, az: Double, bx: Double, by: Double, bz: Double): Double {
            val lengths = sqrt(ax * ax + ay * ay + az * az) * sqrt(bx * bx + by * by + bz * bz)
            if (lengths < 1e-9) return 0.0
            return Math.toDegrees(acos(((ax * bx + ay * by + az * bz) / lengths).coerceIn(-1.0, 1.0)))
        }
    }
}
