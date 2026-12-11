package com.jd.core.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import kotlin.math.cos
import kotlin.math.sin

/** ISSUE-DEC1.6-O188: the phone's recorded position and the watch that tells it has moved. */
class SeatPositionTest {
    private fun row(t: Long, tilt: Double, energy: Double = 0.05) = FeatureSample(t, 0.0, 0.0, 0.0, 0.0, energy, tilt, null)

    /** Gravity tilted [degrees] from straight down the z axis, towards x. */
    private fun gravity(degrees: Double): DoubleArray {
        val r = Math.toRadians(degrees)
        return doubleArrayOf(9.8 * sin(r), 0.0, 9.8 * cos(r))
    }

    private fun take(name: String, g: DoubleArray?, tilts: List<Double>): MotionRecording {
        val header = if (g == null) emptyMap() else mapOf(SeatPosition.HEADER to SeatPosition.formatGravity(g))
        return MotionRecording(name, header, tilts.mapIndexed { i, tilt -> row(i * 100L, tilt) }, listOf(MotionLabel.EMPTY))
    }

    /** [seconds] of rows from [fromMs] at one tilt, a little noise so it is a real reading. */
    private fun feed(watch: PositionWatch, fromMs: Long, seconds: Int, tilt: (Int) -> Double): List<PositionWatch.Change> {
        val changes = ArrayList<PositionWatch.Change>()
        for (i in 0 until seconds * 10) watch.onRow(row(fromMs + i * 100L, tilt(i)))?.let { changes += it }
        return changes
    }

    @Test
    fun `takes without their gravity give no position`() {
        assertNull(SeatPosition.fromRecordings(listOf(take("a", null, List(100) { 0.0 }))))
    }

    @Test
    fun `takes from one still position give the floor`() {
        val p = SeatPosition.fromRecordings(listOf(take("a", gravity(0.0), List(100) { 0.2 }), take("b", gravity(0.0), List(100) { 0.1 })))!!
        assertEquals(SeatPosition.MIN_LIMIT_DEGREES, p.limitDegrees, 1e-9)
        assertEquals(0.0, SeatPosition.angleDegrees(p.gravity, gravity(0.0)), 1e-6)
    }

    @Test
    fun `a seat that leans under its sitter widens the limit, a movement's swing does not`() {
        // Quiet at 0, a short sharp swing (a sit) to 20 deg, then seated and leaning 3 deg.
        val tilts = List(100) { 0.0 } + List(10) { 20.0 } + List(100) { 3.0 }
        val energies = List(100) { 0.05 } + List(10) { 3.0 } + List(100) { 0.05 }
        val rec = MotionRecording("s", mapOf(SeatPosition.HEADER to SeatPosition.formatGravity(gravity(0.0))),
            tilts.indices.map { row(it * 100L, tilts[it], energies[it]) }, listOf(MotionLabel.SIT))
        val p = SeatPosition.fromRecordings(listOf(rec))!!
        assertEquals(6.0, p.limitDegrees, 0.01)
    }

    @Test
    fun `takes recorded a little apart widen the limit by their angle`() {
        val p = SeatPosition.fromRecordings(listOf(take("a", gravity(0.0), List(100) { 0.0 }), take("b", gravity(4.0), List(100) { 0.0 })))!!
        assertEquals(4.0, p.limitDegrees, 0.01) // each 2 deg from the mean direction
        assertEquals(2.0, SeatPosition.angleDegrees(p.gravity, gravity(0.0)), 0.01)
    }

    @Test
    fun `the gravity header round trips and a bad one is no position`() {
        val g = doubleArrayOf(0.1, -2.5, 9.4)
        assertEquals(g.toList(), SeatPosition.parseGravity(SeatPosition.formatGravity(g))!!.toList())
        assertNull(SeatPosition.parseGravity(""))
        assertNull(SeatPosition.parseGravity("1,2"))
        assertNull(SeatPosition.parseGravity("0,0,0"))
    }

    @Test
    fun `a sit's swing and a phone in a hand are not a move, a new settled tilt is`() {
        val watch = PositionWatch(limitDegrees = 4.0)
        assertTrue(feed(watch, 0, 15) { 0.3 }.isEmpty())
        // A sit: 2 s of swing up to 9 deg, then seated, leaning 1.5 deg.
        assertTrue(feed(watch, 15_000, 2) { 9.0 * sin(it / 3.0) }.isEmpty())
        assertTrue(feed(watch, 17_000, 15) { 1.5 }.isEmpty())
        // Picked up: 8 s of turning in a hand.
        assertTrue(feed(watch, 32_000, 8) { 30.0 + 25.0 * sin(it / 4.0) }.isEmpty())
        // Laid down elsewhere at 12 deg: told once, after the tilt has settled.
        val moved = feed(watch, 40_000, 20) { 12.0 + 0.1 * sin(it.toDouble()) }
        assertEquals(1, moved.size)
        assertTrue(moved[0].moved)
        assertEquals(12.0, moved[0].tiltDegrees, 0.2)
        assertTrue("only after a settled window, at ${moved[0].atMs}", moved[0].atMs >= 49_000)
        assertTrue(watch.moved)
        // Put back: told once more.
        val back = feed(watch, 60_000, 15) { 0.4 }
        assertEquals(listOf(false), back.map { it.moved })
        assertFalse(watch.moved)
    }

    @Test
    fun `a phone already moved when the watch starts is told`() {
        val watch = PositionWatch(limitDegrees = 3.0)
        val changes = feed(watch, 0, 12) { 40.0 }
        assertEquals(1, changes.size)
        assertTrue(changes[0].moved)
    }

    @Test
    fun `a model at the same position keeps the running watch, so a moved phone is told once (O223)`() {
        val here = SeatPosition(doubleArrayOf(0.0, 0.0, 9.81), 3.0)
        val running = PositionWatch(limitDegrees = 3.0)
        assertEquals(1, feed(running, 0, 12) { 40.0 }.size)
        val kept = PositionWatch.forModel(SeatPosition(doubleArrayOf(0.0, 0.0, 9.81), 3.0), here, running)
        assertSame(running, kept)
        assertTrue(kept.moved)
        assertTrue("no second report", feed(kept, 12_000, 12) { 40.0 }.isEmpty())

        val elsewhere = PositionWatch.forModel(SeatPosition(doubleArrayOf(0.0, 9.81, 0.0), 3.0), here, running)
        assertNotSame(running, elsewhere)
        assertFalse(elsewhere.moved)
        assertNotSame("no recorded position: tilt measured afresh", running, PositionWatch.forModel(null, null, running))
        assertNotSame("the first model", running, PositionWatch.forModel(here, null, running))
    }

    @Test
    fun `the live decoder pauses while the phone is moved and resumes back in place`() {
        val watch = PositionWatch(limitDegrees = 3.0)
        val decoder = LiveSeatDecoder(SequenceTrainer.train(DryRunTakes.session1).model, startOccupied = true)
        fun live(fromMs: Long, seconds: Int, tilt: Double): List<Boolean> {
            val followed = ArrayList<Boolean>()
            for (i in 0 until seconds * 10) {
                val r = row(fromMs + i * 100L, tilt)
                watch.onRow(r)?.let { followed += decoder.follow(it) }
                decoder.onRow(r)
            }
            return followed
        }
        assertTrue(live(0, 12, 0.3).isEmpty())
        assertEquals(true, decoder.occupied)
        assertEquals(listOf(true), live(12_000, 15, 20.0))
        assertTrue(decoder.paused)
        assertNull(decoder.occupied)
        assertNull(decoder.newestRowMs)
        assertEquals(listOf(true), live(27_000, 15, 0.3))
        assertFalse(decoder.paused)
        assertNull(decoder.occupied)
        assertNotNull(decoder.newestRowMs)
    }

    @Test
    fun `a window cut by a sensor pause is not yet settled`() {
        val watch = PositionWatch(limitDegrees = 3.0)
        assertTrue(feed(watch, 0, 3) { 40.0 }.isEmpty())
        // 6 s later, 3 s more: a 10 s span with only 6 s of rows.
        assertTrue(feed(watch, 9_000, 3) { 40.0 }.isEmpty())
        assertEquals(1, feed(watch, 12_000, 6) { 40.0 }.size)
    }

    @Test
    fun `the buffer measures tilt from a set reference, and a take carries its reference`() {
        val buffer = FeatureBuffer()
        buffer.setReference(gravity(10.0))
        var t = 0L
        while (t < 250) { buffer.onAccelerometer(0.0, 0.0, 9.8, gravity(0.0), t); t += 10 }
        assertEquals(10.0, buffer.snapshot().first().tiltDegrees, 1e-6)
        buffer.clear()
        t = 0L
        while (t < 250) { buffer.onAccelerometer(0.0, 0.0, 9.8, gravity(0.0), t); t += 10 }
        assertEquals(0.0, buffer.snapshot().first().tiltDegrees, 1e-6)
        val dir = Files.createTempDirectory("pos").toFile()
        try {
            val file = DemoRecorder(buffer, dir).save("p1", 1L)!!
            val rec = FeatureCsv.parse("p1", file.readText())
            assertEquals(0.0, SeatPosition.angleDegrees(SeatPosition.parseGravity(rec.header[SeatPosition.HEADER])!!, gravity(0.0)), 1e-3)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `the model file carries the position, and a file without one still loads`() {
        val model = SequenceTrainer.train(DryRunTakes.session1).model
        val p = SeatPosition(gravity(5.0), 4.5)
        val text = SeatModelFile.encode(model, position = p)
        val back = SeatModelFile.decodePosition(text)!!
        assertEquals(4.5, back.limitDegrees, 1e-9)
        assertEquals(0.0, SeatPosition.angleDegrees(back.gravity, p.gravity), 1e-6)
        assertEquals(model.labels.keys, SeatModelFile.decode(text).labels.keys)
        val old = SeatModelFile.encode(model)
        assertTrue("position" !in old)
        assertNull(SeatModelFile.decodePosition(old))
        assertNotNull(SeatModelFile.decode(old))
    }
}
