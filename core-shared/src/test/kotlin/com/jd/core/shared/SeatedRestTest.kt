package com.jd.core.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

/** ISSUE-DEC10.2-O228: the seated tilt judged by the seat's recorded position and taught examples. */
class SeatedRestTest {
    private fun g(deg: Double): DoubleArray = Math.toRadians(deg).let { doubleArrayOf(9.81 * sin(it), 0.0, 9.81 * cos(it)) }

    private fun SeatedRest.judge(restDeg: Double, beforeDeg: Double): String? {
        val r = g(restDeg); val b = g(beforeDeg)
        return judge(r[0], r[1], r[2], b[0], b[1], b[2])?.english()
    }

    /** A taught [label] whose seat rested at 0 deg before its movement (1 to 2 s) and at [afterDeg] after it. */
    private fun example(label: MotionLabel, afterDeg: Double, found: Boolean = true): TaughtExample {
        val rows = (0 until 30L).map { i ->
            val t = i * 100L
            val deg = if (t < 1_000L) 0.0 else if (t < 2_000L) afterDeg / 2 else afterDeg
            val r = Math.toRadians(deg)
            FeatureSample(t, 0.0, 0.0, 0.0, 0.0, 0.0, deg, null, Direction(sin(r), 0.0, cos(r)))
        }
        return TaughtExample(1L, label, 1_000L, 1_000L, 2_000L, found, null, rows)
    }

    @Test
    fun `without seat evidence the fixed limit judges`() {
        val rest = SeatedRest.of(null, emptyList())
        assertEquals(SIT_PERIOD_NEW_REST_DEG, rest.leanLimitDegrees, 1e-9)
        assertNull(rest.judge(4.0, 0.0))
        val detail = rest.judge(5.4, 0.0)
        assertNotNull(detail)
        assertTrue(detail!!, detail.startsWith("new resting position, 5.4 deg from before the sit"))
    }

    @Test
    fun `a settled lean is measured across the example's movement`() {
        assertEquals(5.4, SeatedRest.settledLean(example(MotionLabel.SIT, 5.4))!!, 0.01)
    }

    @Test
    fun `taught sits, stand-ups and shifts widen the limit to twice their largest lean`() {
        val rest = SeatedRest.of(null, listOf(example(MotionLabel.SIT, 5.4), example(MotionLabel.STAND_UP, 3.0)))
        assertEquals(10.8, rest.leanLimitDegrees, 0.05)
        assertNull("the chair's frame leaning under its sitter (O228)", rest.judge(5.4, 0.0))
        val detail = rest.judge(12.0, 0.0)!!
        assertTrue(detail, detail.contains("learned from 2 taught examples"))
    }

    @Test
    fun `bags, knocks, other and examples without a movement found do not widen it`() {
        val rest = SeatedRest.of(
            null,
            listOf(example(MotionLabel.OBJECT_ON, 9.0), example(MotionLabel.KNOCK, 9.0), example(MotionLabel.SEATED_MOVE, 9.0), example(MotionLabel.SIT, 9.0, found = false))
        )
        assertEquals(SIT_PERIOD_NEW_REST_DEG, rest.leanLimitDegrees, 1e-9)
        assertNotNull(rest.judge(6.0, 0.0))
    }

    @Test
    fun `with a recorded position only a rest outside it alarms`() {
        val rest = SeatedRest.of(SeatPosition(g(0.0), 8.0), emptyList())
        assertNull("leaning 7 deg within the seat's recorded position", rest.judge(7.0, 0.0))
        val detail = rest.judge(9.0, 1.0)!!
        assertTrue(detail, detail.startsWith("new resting position, 9.0 deg from the seat's recorded position"))
    }

    @Test
    fun `a phone already off its recorded position before the sit is judged by the lean`() {
        val rest = SeatedRest.of(SeatPosition(g(0.0), 4.0), emptyList())
        assertNull(rest.judge(23.0, 20.0))
        val detail = rest.judge(26.0, 20.0)!!
        assertTrue(detail, detail.contains("from before the sit"))
    }
}
