package com.jd.core.shared

import com.jd.core.shared.MotionSynth.Companion.scaled
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** ISSUE-DEC1.6-O188: reading recordings back, direction-free and seat-scaled row features, the first split. */
class MotionRecordingTest {

    @Test
    fun `csv round trip with the annotation line`() {
        val rows = MotionSynth(1).rest(5).move(MotionLabel.SIT).samples.mapIndexed { i, s -> if (i == 2) s.copy(pressureHPa = 1013.25) else s }
        val text = "# annotation=sit, STAND_UP\n" + FeatureBuffer.toCsv(rows, mapOf("name" to "x"))
        val rec = FeatureCsv.parse("x", text)
        assertEquals(listOf(MotionLabel.SIT, MotionLabel.STAND_UP), rec.annotation)
        assertEquals("x", rec.header["name"])
        assertEquals(rows.size, rec.samples.size)
        rows.zip(rec.samples).forEach { (a, b) ->
            assertEquals(a.timeMs, b.timeMs)
            assertEquals(a.energy, b.energy, 1e-4)
            assertEquals(a.verticalPeak, b.verticalPeak, 1e-4)
        }
        assertEquals(1013.25, rec.samples[2].pressureHPa!!, 1e-3)
        assertNull(rec.samples[3].pressureHPa)
    }

    @Test
    fun `an unknown label is an error, not skipped`() {
        assertThrows(IllegalArgumentException::class.java) { FeatureCsv.parseAnnotation("SIT,JUMP") }
        assertTrue(FeatureCsv.parse("x", FeatureBuffer.toCsv(emptyList(), emptyMap())).annotation.isEmpty())
    }

    @Test
    fun `a sign-flipped movement gives the same rows`() {
        val up = MotionSynth(7).rest(10).move(MotionLabel.SIT, sign = 1.0).samples
        val down = MotionSynth(7).rest(10).move(MotionLabel.SIT, sign = -1.0).samples
        assertTrue(up.zip(down).any { (a, b) -> a.verticalPeak != b.verticalPeak })
        MotionRowFeatures.raw(up).zip(MotionRowFeatures.raw(down)).forEach { (a, b) -> assertArrayEquals(a, b, 1e-12) }
    }

    @Test
    fun `scaling a seat's values leaves the scaled rows unchanged`() {
        val rows = MotionSynth.demo(3, listOf(MotionLabel.SIT, MotionLabel.STAND_UP)).samples
        val twice = rows.map { it.scaled(2.0) }
        val a = MotionRowFeatures.raw(rows).let { SeatScale.fit(it).apply(it) }
        val b = MotionRowFeatures.raw(twice).let { SeatScale.fit(it).apply(it) }
        a.zip(b).forEach { (x, y) -> assertArrayEquals(x, y, 1e-9) }
    }

    @Test
    fun `segmenter finds the bursts and keeps the calm between them`() {
        val synth = MotionSynth(11).rest(50).move(MotionLabel.SIT).rest(230).move(MotionLabel.STAND_UP).rest(100)
        val segments = MotionSegmenter.split(synth.samples)
        assertEquals(listOf(false, true, false, true, false), segments.map { it.active })
        synth.placed.zip(segments.filter { it.active }).forEach { (truth, seg) ->
            assertTrue("start ${seg.startRow} vs ${truth.startRow}", abs(seg.startRow - truth.startRow) <= 1)
            assertTrue("end ${seg.endRow} vs ${truth.endRow}", abs(seg.endRow - truth.endRow) <= 1)
        }
        assertEquals(synth.samples.size, segments.last().endRow)
    }

    @Test
    fun `a short calm inside a movement is merged, a long one splits it`() {
        val burst = MotionSynth.Phase(5, 2.0, 1.0, 1.5)
        val short = MotionSynth(5).rest(50).move(MotionLabel.SIT, listOf(burst)).rest(3).move(MotionLabel.SIT, listOf(burst)).rest(50)
        assertEquals(1, MotionSegmenter.split(short.samples).count { it.active })
        val long = MotionSynth(5).rest(50).move(MotionLabel.SIT, listOf(burst)).rest(20).move(MotionLabel.SIT, listOf(burst)).rest(50)
        assertEquals(2, MotionSegmenter.split(long.samples).count { it.active })
    }

    @Test
    fun `a louder, jittery seat gives the same segments`() {
        fun build(level: Double, jitter: Double) =
            MotionSynth(13, restLevel = level, restJitter = jitter).rest(60).move(MotionLabel.SIT).rest(200).move(MotionLabel.SHIFT).rest(150).samples
        val quiet = MotionSegmenter.split(build(0.05, 0.01))
        val loud = MotionSegmenter.split(build(0.15, 0.03))
        assertEquals(5, quiet.size)
        assertEquals(quiet.map { it.active }, loud.map { it.active })
        quiet.zip(loud).forEach { (a, b) -> assertTrue("$a vs $b", abs(a.startRow - b.startRow) <= 1 && abs(a.endRow - b.endRow) <= 1) }
    }

    @Test
    fun `a pause in sensor delivery becomes missing rows, the accelerometer's own timing does not`() {
        val base = MotionSynth(1).rest(1).samples[0]
        val samples = listOf(0L, 100L, 219L, 320L, 2320L, 2420L).mapIndexed { i, t -> base.copy(timeMs = t, tiltDegrees = i.toDouble()) }
        val grid = MotionRowFeatures.grid(samples)
        assertEquals(listOf<Long?>(0, 100, 219, 320) + List(19) { null } + listOf<Long?>(2320, 2420), grid.map { it?.timeMs })
        assertEquals(19, MotionRowFeatures.missingRows(samples))
        val raw = MotionRowFeatures.raw(grid)
        assertEquals(19, raw.count { it == null })
        assertEquals("The tilt step after the pause is from the last row before it", 1.0, raw[23]!![MotionRowFeatures.TILT_STEP], 1e-9)
        assertEquals(listOf(false), MotionSegmenter.split(grid).map { it.active })
    }

    private fun abs(x: Int) = kotlin.math.abs(x)
}
