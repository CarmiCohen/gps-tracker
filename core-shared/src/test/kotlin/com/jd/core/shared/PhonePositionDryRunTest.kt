package com.jd.core.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * ISSUE-DEC1.6-O188: the hard dry-run takes recorded by a phone turned or tilted on the seat decode exactly as with the
 * phone flat. Each take's rows are played back as raw accelerometer samples in the world (gravity up, the seat's own
 * tilt about a horizontal axis), turned into the phone's frame by its mounting, and passed through the Sensor's own path:
 * [MotionSentinel]'s gravity estimate and [FeatureBuffer]. A re-taped phone then needs no new features, only the
 * moved-phone watch ([SeatPosition]) for the tilt reference.
 */
class PhonePositionDryRunTest {
    private val takes = HardDryRunTakes.session1 + HardDryRunTakes.session2

    /** Phone mountings on the seat, as yaw, pitch, roll in degrees; the first one is flat, screen up. */
    private val mountings = mapOf(
        "flat" to Triple(0.0, 0.0, 0.0),
        "turned 90 deg on its surface" to Triple(90.0, 0.0, 0.0),
        "tilted 30 deg" to Triple(0.0, 30.0, 0.0),
        "standing on its edge" to Triple(0.0, 90.0, 0.0),
        "upside down" to Triple(0.0, 0.0, 180.0),
        "turned and tilted" to Triple(37.0, 25.0, -60.0)
    )

    @Test
    fun `turned or tilted phones give the flat phone's rows`() {
        val flat = takes.map { replay(it, mountings.getValue("flat")) }
        mountings.filterKeys { it != "flat" }.forEach { (name, mounting) ->
            takes.zip(flat).forEach { (take, reference) ->
                val rows = replay(take, mounting).samples
                assertEquals("$name ${take.name}: rows", reference.samples.size, rows.size)
                rows.zip(reference.samples).forEachIndexed { i, (a, b) ->
                    assertTrue("$name ${take.name} row $i: $a against $b", same(a, b))
                }
            }
        }
    }

    @Test
    fun `turned or tilted phones decode the takes as the flat phone`() {
        val flat = RecordingEvaluation.evaluate(takes.map { replay(it, mountings.getValue("flat")) })
        mountings.filterKeys { it != "flat" }.forEach { (name, mounting) ->
            val report = RecordingEvaluation.evaluate(takes.map { replay(it, mounting) })
            assertEquals("$name\n${report.text}", flat.summary, report.summary)
        }
    }

    private fun same(a: FeatureSample, b: FeatureSample): Boolean {
        fun close(x: Double, y: Double) = abs(x - y) <= 1e-6 * (1 + abs(y))
        return a.timeMs == b.timeMs && close(a.verticalMean, b.verticalMean) && close(a.verticalPeak, b.verticalPeak) &&
            close(a.horizontalMean, b.horizontalMean) && close(a.horizontalPeak, b.horizontalPeak) &&
            close(a.energy, b.energy) && close(a.tiltDegrees, b.tiltDegrees)
    }

    /**
     * Plays [take] back as 100 Hz samples (each row's mean, its peak in the middle sample, the horizontal part in a
     * direction drawn per row) through the Sensor's path, with the phone mounted at [mounting] on the seat.
     */
    private fun replay(take: MotionRecording, mounting: Triple<Double, Double, Double>): MotionRecording {
        val sentinel = MotionSentinel()
        val buffer = FeatureBuffer(capacity = take.samples.size + 1)
        val mount = rotation(mounting.first, mounting.second, mounting.third)
        val random = Random(take.name.hashCode().toLong())
        var t = 0L
        fun feed(world: DoubleArray, seatTilt: Double) {
            val onSeat = transposeTimes(rotation(0.0, seatTilt, 0.0), world)
            val phone = transposeTimes(mount, onSeat)
            sentinel.onAccelerometer(phone[0], phone[1], phone[2], t)
            buffer.onAccelerometer(phone[0], phone[1], phone[2], sentinel.gravity(), t)
            t += 10
        }
        take.samples.forEach { row ->
            val direction = random.nextDouble() * 2 * Math.PI
            repeat(10) { k ->
                val v = if (k == 5) row.verticalPeak else row.verticalMean
                val h = if (k == 5) row.horizontalPeak else row.horizontalMean
                feed(doubleArrayOf(h * cos(direction), h * sin(direction), G + v), row.tiltDegrees)
            }
        }
        feed(doubleArrayOf(0.0, 0.0, G), take.samples.last().tiltDegrees) // Closes the last row.
        return take.copy(samples = buffer.snapshot())
    }

    private companion object {
        const val G = 9.80665

        /** Z (yaw), then Y (pitch), then X (roll), degrees: the body's axes in the outer frame, row-major. */
        fun rotation(yaw: Double, pitch: Double, roll: Double): Array<DoubleArray> {
            val (a, b, c) = listOf(yaw, pitch, roll).map { Math.toRadians(it) }
            val z = arrayOf(doubleArrayOf(cos(a), -sin(a), 0.0), doubleArrayOf(sin(a), cos(a), 0.0), doubleArrayOf(0.0, 0.0, 1.0))
            val y = arrayOf(doubleArrayOf(cos(b), 0.0, sin(b)), doubleArrayOf(0.0, 1.0, 0.0), doubleArrayOf(-sin(b), 0.0, cos(b)))
            val x = arrayOf(doubleArrayOf(1.0, 0.0, 0.0), doubleArrayOf(0.0, cos(c), -sin(c)), doubleArrayOf(0.0, sin(c), cos(c)))
            return times(times(z, y), x)
        }

        fun times(p: Array<DoubleArray>, q: Array<DoubleArray>) =
            Array(3) { i -> DoubleArray(3) { j -> (0..2).sumOf { p[i][it] * q[it][j] } } }

        /** The vector [v] of the outer frame seen in the body's frame. */
        fun transposeTimes(r: Array<DoubleArray>, v: DoubleArray) = DoubleArray(3) { j -> (0..2).sumOf { r[it][j] * v[it] } }
    }
}
