package com.jd.core.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

/** ISSUE-DEC9.7-O227: the seat's calm reference for the live split into movements. */
class SeatCalmTest {
    /** The seat's calm: energy 0.05 with a spread of 0.01; the tilt never steps. */
    private val calm = SeatCalm(doubleArrayOf(0.05, 0.0), doubleArrayOf(0.01, 0.1))
    private val floor = SeatCalm(doubleArrayOf(0.05, 0.0), doubleArrayOf(0.004, 0.05))

    private fun row(timeMs: Long, energy: Double) = FeatureSample(timeMs, 0.0, 0.0, 0.0, 0.0, energy, 0.0, null)

    /** 57 s of steady fidgeting (energy up to 5 calm spreads over the calm), a gentle 1.5 s sit, 11 s more fidgeting. */
    private fun fidgetThenSit(): List<FeatureSample> {
        val random = Random(7)
        return (0 until 685).map { i ->
            row(i * 100L, if (i in SIT_ROWS) 0.15 else 0.05 + 0.05 * random.nextDouble())
        }
    }

    @Test
    fun `steady fidgeting hides a gentle sit from the window's own calm but not from the seat's`() {
        val rows = fidgetThenSit()
        assertTrue(MotionSegmenter.split(rows).none { it.active })
        val active = MotionSegmenter.split(rows, calm = calm).filter { it.active }
        assertEquals(1, active.size)
        assertTrue(active.single().startRow == SIT_ROWS.first)
        assertTrue(active.single().endRow - SIT_ROWS.last in 1..10)
    }

    @Test
    fun `a sit tapped during steady fidgeting is found with the seat's calm`() {
        fun taught(teacher: SeatTeacher): TaughtExample {
            val settled = ArrayList<TaughtExample>()
            fidgetThenSit().forEach { r ->
                if (r.timeMs == SIT_ROWS.first * 100L) teacher.onRequest(SeatTeachRequest.tap(1L, MotionLabel.SIT, 0L, 0L), r.timeMs)
                settled += teacher.onRow(r)
            }
            return settled.single()
        }
        assertFalse("no movement without the seat's calm", taught(SeatTeacher()).found)
        val found = taught(SeatTeacher(calm = { calm }))
        assertTrue(found.found)
        assertEquals(SIT_ROWS.first * 100L, found.startMs)
    }

    @Test
    fun `tremor within the floor is no movement however still the seat was`() {
        val tracker = CalmTracker(SeatCalmReference(calm, floor))
        val random = Random(3)
        val still = (0 until 600).map { DoubleArray(MotionRowFeatures.SIZE).apply { this[MotionRowFeatures.ENERGY] = 0.05 + 0.00005 * random.nextDouble() } }
        tracker.learn(still, CalmTracker.TRACK_MS)
        val learned = tracker.reference()!!
        assertEquals(floor.spread[0], learned.spread[0], 1e-12)
        // 50 s perfectly still, then 10 s of tremor within 1.5 floor spreads.
        val rows = (0 until 600).map { i ->
            row(i * 100L, 0.05 + if (i < 500) 0.00005 * random.nextDouble() else 0.006 * (2 * random.nextDouble() - 1))
        }
        assertTrue("the window's own calm takes tremor for movement", MotionSegmenter.split(rows).any { it.active })
        assertTrue(MotionSegmenter.split(rows, calm = learned).none { it.active })
    }

    @Test
    fun `the tracked calm moves slowly and only from long enough quiet stretches`() {
        val tracker = CalmTracker(SeatCalmReference(calm, floor))
        fun rows(n: Int, energy: Double) = (0 until n).map { i ->
            DoubleArray(MotionRowFeatures.SIZE).apply { this[MotionRowFeatures.ENERGY] = energy + 0.02 * (i % 2) }
        }
        tracker.learn(rows(CalmTracker.MIN_LEARN_ROWS - 1, 0.5), 60_000L)
        assertEquals(calm, tracker.reference())
        tracker.learn(rows(600, 0.35), 60_000L)
        val seen = SeatCalm.of(rows(600, 0.35))!!
        val expected = 0.05 + (seen.level[0] - 0.05) * 60_000.0 / CalmTracker.TRACK_MS
        assertEquals(expected, tracker.reference()!!.level[0], 1e-12)
    }

    @Test
    fun `without the takes' calm the first quiet stretch sets it`() {
        val tracker = CalmTracker(null)
        assertNull(tracker.reference())
        val rows = (0 until 50).map { i -> DoubleArray(MotionRowFeatures.SIZE).apply { this[MotionRowFeatures.ENERGY] = 0.1 + 0.01 * (i % 3) } }
        tracker.learn(rows, 5_000L)
        assertEquals(SeatCalm.of(rows)!!.level[0], tracker.reference()!!.level[0], 1e-12)
    }

    @Test
    fun `the takes' calm lies at or over its floor`() {
        val reference = SequenceTrainer.train(DryRunTakes.session1).model.calm
        assertNotNull(reference)
        for (i in 0 until SeatCalm.SIZE) {
            assertTrue(reference!!.calm.level[i] >= reference.floor.level[i])
            assertTrue(reference.calm.spread[i] >= reference.floor.spread[i])
            assertTrue(reference.floor.spread[i] > 0 && abs(reference.floor.level[i]) < 1e6)
        }
    }

    private companion object {
        val SIT_ROWS = 570 until 585
    }
}
