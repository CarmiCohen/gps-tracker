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

    /**
     * Dec9.6 bug 5: a take measures the tilt from its start, the live rows from the seat's recorded position; the same
     * 1 deg wobble near either reference or 20 deg away from it gives the same step, from the rows' directions.
     */
    @Test
    fun `the tilt step is the turn between rows whatever the tilt's reference`() {
        fun row(tiltDeg: Double, aroundDeg: Double): FeatureSample {
            val a = Math.toRadians(tiltDeg); val b = Math.toRadians(aroundDeg)
            val down = Direction.of(Math.sin(a) * Math.cos(b), Math.sin(a) * Math.sin(b), Math.cos(a))
            return FeatureSample(0L, 0.0, 0.0, 0.0, 0.0, 0.0, tiltDeg, null, down)
        }
        // A wobble across the reference: the tilt from it barely changes (0.5 to 0.5), the direction turns 1 deg.
        val nearStep = MotionRowFeatures.tiltStep(row(0.5, 0.0), row(0.5, 180.0))
        // The same 1 deg turn 20 deg away from the reference, sideways to it: the tilt changes little either.
        val awayStep = MotionRowFeatures.tiltStep(row(20.0, 0.0), row(20.0, 1.0 / Math.sin(Math.toRadians(20.0))))
        assertEquals(1.0, nearStep, 0.01)
        assertEquals(1.0, awayStep, 0.01)
        // Without directions (a take before Dec8.14) the tilt's change is all there is.
        val old = MotionRowFeatures.tiltStep(row(3.0, 0.0).copy(down = null), row(1.0, 0.0).copy(down = null))
        assertEquals(2.0, old, 1e-9)
        assertEquals("only one row with a direction", 2.0, MotionRowFeatures.tiltStep(row(3.0, 0.0), row(1.0, 0.0).copy(down = null)), 1e-9)
        assertEquals(nearStep, MotionRowFeatures.base(listOf(row(0.5, 180.0), row(0.5, 0.0)))[1]!![MotionRowFeatures.TILT_STEP], 1e-12)
    }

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
        rows.zip(rec.samples).forEach { (a, b) -> assertTrue("$a vs $b", a.down!!.angleDegrees(b.down!!) < 1e-3) }
    }

    @Test
    fun `a take recorded before the gravity direction per row still reads`() {
        val text = FeatureBuffer.CSV_COLUMNS_NO_DOWN + "\n100,1.0,2.0,0.5,0.75,2.5,10.0,1013.25\n"
        val row = FeatureCsv.parse("old", text).samples.single()
        assertEquals(10.0, row.tiltDegrees, 1e-9)
        assertEquals(1013.25, row.pressureHPa!!, 1e-9)
        assertNull(row.down)
    }

    @Test
    fun `a bag leaves the seat settled elsewhere, a knock does not`() {
        val knock = listOf(MotionSynth.Phase(2, -3.0, 1.0, 3.0), MotionSynth.Phase(2, 0.5, 0.3, 0.5))
        val bag = listOf(MotionSynth.Phase(2, -3.0, 1.0, 3.0, tiltStep = 0.5), MotionSynth.Phase(2, 0.5, 0.3, 0.5))
        val synth = MotionSynth(21).rest(60).move(MotionLabel.KNOCK, knock).rest(60).move(MotionLabel.OBJECT_ON, bag).rest(60)
        val shift = MotionRowFeatures.raw(synth.samples).map { it!![MotionRowFeatures.SETTLE_SHIFT] }
        val (k, b) = synth.placed
        assertTrue("knock ${shift[k.startRow]}", shift[k.startRow] < 0.1)
        assertEquals(0.5, shift[b.startRow], 0.1)
        assertTrue("the movement's rows share it", (b.startRow until b.endRow).all { shift[it] == shift[b.startRow] })
        assertEquals("quiet rows", 0.0, (0 until k.startRow).maxOf { shift[it] }, 0.0)
    }

    @Test
    fun `the settled change is measured in any direction, not as the tilt from a reference`() {
        // The phone 5 deg from the reference, then 5 deg from it on the other side of the circle around it: the same
        // tilt, 10 deg apart. A knock between the two rests.
        val rest = MotionSynth(3).rest(60).samples[0]
        fun at(t: Int, azimuth: Double, energy: Double = rest.energy): FeatureSample {
            val tilt = Math.toRadians(5.0)
            val down = Direction(sin(tilt) * cos(azimuth), sin(tilt) * sin(azimuth), cos(tilt))
            return rest.copy(timeMs = t * 100L, energy = energy, tiltDegrees = 5.0, down = down)
        }
        val rows = (0 until 40).map { at(it, 0.0) } + (40 until 43).map { at(it, Math.PI / 2, energy = 3.0) } + (43 until 83).map { at(it, Math.PI) }
        val shift = MotionRowFeatures.raw(rows).map { it!![MotionRowFeatures.SETTLE_SHIFT] }
        assertEquals(10.0, shift[41], 0.01)
    }

    /**
     * O188 part 4: a sit's 0.004 hPa, under a phone barometer's 0.005 hPa noise per reading, shows in the settled
     * pressure as about 2.5 of its noise units, a stand-up as about -2.5, a knock as noise alone (about 0 with a spread
     * of about 1); quiet rows stay 0.
     */
    @Test
    fun `the settled pressure shows a sit through the barometer's noise, in units of that noise`() {
        val knock = listOf(MotionSynth.Phase(2, -3.0, 1.0, 3.0), MotionSynth.Phase(2, 0.5, 0.3, 0.5))
        val sits = ArrayList<Double>(); val knocks = ArrayList<Double>(); val stands = ArrayList<Double>()
        for (seed in 1L..60L) {
            // No weather drift here: it would add its own change between the two sides.
            val synth = MotionSynth(seed, barometer = MotionSynth.Barometer(seed, driftHPaPerMinute = 0.0)).rest(60).move(MotionLabel.SIT).rest(60)
                .move(MotionLabel.KNOCK, knock).rest(60).move(MotionLabel.STAND_UP).rest(60)
            val p = MotionRowFeatures.raw(synth.samples).map { it!![MotionRowFeatures.SETTLE_PRESSURE] }
            val (s, k, u) = synth.placed.map { p[(it.startRow + it.endRow) / 2] }
            sits += s; knocks += k; stands += u
            assertEquals("quiet rows", 0.0, (0 until synth.placed[0].startRow).maxOf { kotlin.math.abs(p[it]) }, 0.0)
        }
        val expected = MotionSynth.SIT_PRESSURE_HPA / (1.2533 * 0.005 * Math.sqrt(2.0 / 30))
        assertEquals(expected, sits.average(), 0.4)
        assertEquals(-expected, stands.average(), 0.4)
        assertEquals(0.0, knocks.average(), 0.4)
        val knockSpread = Math.sqrt(knocks.sumOf { it * it } / knocks.size)
        assertTrue("knock spread $knockSpread", knockSpread in 0.6..1.5)
    }

    @Test
    fun `without a barometer the settled pressure is 0`() {
        val synth = MotionSynth(4).rest(60).move(MotionLabel.SIT).rest(60)
        assertTrue(MotionRowFeatures.raw(synth.samples).all { it!![MotionRowFeatures.SETTLE_PRESSURE] == 0.0 })
    }

    /** A door's pressure wave (+0.3 hPa for 0.6 s) in the seat's quiet before a knock: the medians barely move. */
    @Test
    fun `a door's pressure wave beside a movement barely moves its settled pressure`() {
        val knock = listOf(MotionSynth.Phase(2, -3.0, 1.0, 3.0), MotionSynth.Phase(2, 0.5, 0.3, 0.5))
        val synth = MotionSynth(9, barometer = MotionSynth.Barometer(9)).rest(60).move(MotionLabel.KNOCK, knock).rest(60)
        val start = synth.placed[0].startRow
        val rows = synth.samples.mapIndexed { i, s -> if (i in start - 20 until start - 14) s.copy(pressureHPa = s.pressureHPa!! + 0.3) else s }
        val p = MotionRowFeatures.raw(rows)[start + 1]!![MotionRowFeatures.SETTLE_PRESSURE]
        assertTrue("door $p", kotlin.math.abs(p) < 2.0)
    }

    /** A barometer slower than the rows: each reading carried over three rows counts once in the noise. */
    @Test
    fun `the barometer's noise is measured per reading, not per row`() {
        val synth = MotionSynth(5, barometer = MotionSynth.Barometer(5)).rest(600)
        val slow = synth.samples.mapIndexed { i, s -> s.copy(pressureHPa = synth.samples[i - i % 3].pressureHPa) }
        assertEquals(0.005, MotionRowFeatures.pressureNoise(synth.samples)!!, 0.0008)
        assertEquals(0.005, MotionRowFeatures.pressureNoise(slow)!!, 0.0008)
        assertEquals(null, MotionRowFeatures.pressureNoise(MotionSynth(5).rest(10).samples))
    }

    @Test
    fun `an unknown label is an error, not skipped`() {
        assertThrows(IllegalArgumentException::class.java) { FeatureCsv.parseAnnotation("SIT,JUMP") }
        assertTrue(FeatureCsv.parse("x", FeatureBuffer.toCsv(emptyList(), emptyMap())).annotation.isEmpty())
    }

    /** The sizes stay direction-free; only the movement's strongest part carries its sign. */
    @Test
    fun `a sign-flipped movement gives the same sizes and the opposite strongest vertical`() {
        val up = MotionSynth(7).rest(10).move(MotionLabel.SIT, sign = 1.0).samples
        val down = MotionSynth(7).rest(10).move(MotionLabel.SIT, sign = -1.0).samples
        assertTrue(up.zip(down).any { (a, b) -> a.verticalPeak != b.verticalPeak })
        val a = MotionRowFeatures.raw(up); val b = MotionRowFeatures.raw(down)
        a.zip(b).forEach { (x, y) ->
            for (d in 0 until MotionRowFeatures.SIZE) {
                val expected = if (d == MotionRowFeatures.STRONGEST_VERTICAL) -x!![d] else x!![d]
                assertEquals("column $d", expected, y!![d], 1e-12)
            }
        }
        assertTrue(a.any { it!![MotionRowFeatures.STRONGEST_VERTICAL] != 0.0 })
    }

    @Test
    fun `each movement's rows carry its strongest row mean with its sign, quiet rows 0`() {
        fun row(v: Double) = FeatureSample(0L, v, -3 * v, 0.0, 0.0, 0.0, 0.0, null)
        val rows = listOf(row(0.0), row(-0.4), row(1.2), row(-0.8), row(0.0), row(0.5), row(-2.0), row(0.0))
        val segments = listOf(
            MotionSegment(0, 1, false), MotionSegment(1, 4, true), MotionSegment(4, 5, false),
            MotionSegment(5, 7, true), MotionSegment(7, 8, false)
        )
        // The row mean decides, not the sample peak of the opposite sign.
        assertArrayEquals(doubleArrayOf(0.0, 1.2, 1.2, 1.2, 0.0, -2.0, -2.0, 0.0), MotionRowFeatures.strongestVertical(rows, segments), 0.0)
    }

    /** The movement's shape: a knock's energy lies in a few rows, a sit's or a roll's is spread over many. */
    @Test
    fun `a knock's energy is concentrated, a long movement's spread`() {
        fun row(e: Double) = FeatureSample(0L, 0.0, 0.0, 0.0, 0.0, e, 0.0, null)
        val knock = listOf(0.1, 3.0, 0.5, 0.1, 0.1, 0.1, 0.1, 0.1, 0.1, 0.1).map(::row)
        val spread = List(10) { row(1.0) }
        assertTrue(MotionRowFeatures.concentration(knock) > 0.95)
        assertEquals(0.3, MotionRowFeatures.concentration(spread), 1e-9)
        assertEquals("as short as the window", 1.0, MotionRowFeatures.concentration(spread.take(MotionRowFeatures.CONCENTRATION_ROWS)), 0.0)
        // A stronger knock of the same shape: the same value (a share, no global limit).
        assertEquals(MotionRowFeatures.concentration(knock), MotionRowFeatures.concentration(knock.map { it.copy(energy = 5 * it.energy) }), 1e-12)
    }

    /** A swivel or a roll wobbles the seat back and forth: a long path, though the seat may settle where it was. */
    @Test
    fun `the tilt path sums the wobble, the settled change does not`() {
        val wobble = listOf(0.0, 1.0, 0.0, 1.0, 0.0).map { tilted(it) }
        assertEquals(4.0, MotionRowFeatures.tiltPath(wobble), 0.01)
        assertEquals(0.0, MotionRowFeatures.tiltPath(wobble.take(1)), 0.0)
    }

    /**
     * The phone on its long edge (gravity along its x axis), the earth's field 30 µT across gravity and 35 µT along it; a
     * swivel by [yawDeg] turns the part across gravity about it; [leanDeg] tilts the phone about its z axis, which turns
     * gravity and the field alike.
     */
    private fun edgeRow(yawDeg: Double, leanDeg: Double = 0.0, magnetic: Boolean = true): FeatureSample {
        val y = Math.toRadians(yawDeg); val l = Math.toRadians(leanDeg)
        fun lean(v: DoubleArray) = doubleArrayOf(v[0] * cos(l) - v[1] * sin(l), v[0] * sin(l) + v[1] * cos(l), v[2])
        val d = lean(doubleArrayOf(1.0, 0.0, 0.0))
        val m = lean(doubleArrayOf(35.0, 30 * cos(y), 30 * sin(y)))
        return FeatureSample(0L, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, null, Direction.of(d[0], d[1], d[2]),
            magnetic = if (magnetic) FieldVector(m[0], m[1], m[2]) else null)
    }

    /** A swivel turns the seat's heading, which gravity's direction cannot show; a lean of the seat barely does. */
    @Test
    fun `the settled heading is the swivel's turn about gravity, not the seat's lean`() {
        assertEquals(40.0, MotionRowFeatures.settleHeading(List(5) { edgeRow(0.0) }, List(5) { edgeRow(40.0) }), 1e-6)
        assertEquals("either way", 40.0, MotionRowFeatures.settleHeading(List(5) { edgeRow(10.0) }, List(5) { edgeRow(-30.0) }), 1e-6)
        assertEquals("across north", 20.0, MotionRowFeatures.settleHeading(List(5) { edgeRow(170.0) }, List(5) { edgeRow(-170.0) }), 1e-6)
        assertEquals("a 3 deg lean", 0.0, MotionRowFeatures.settleHeading(List(5) { edgeRow(0.0) }, List(5) { edgeRow(0.0, leanDeg = 3.0) }), 0.5)
        assertTrue("no magnetometer: not measured", MotionRowFeatures.settleHeading(List(5) { edgeRow(0.0, magnetic = false) }, List(5) { edgeRow(40.0) }).isNaN())
        assertEquals("no rows on a side", 0.0, MotionRowFeatures.settleHeading(emptyList(), List(5) { edgeRow(40.0) }), 0.0)
    }

    @Test
    fun `each movement's rows carry its settled heading, quiet rows 0`() {
        val rows = List(10) { edgeRow(0.0) } + List(3) { edgeRow(15.0 * it) } + List(10) { edgeRow(45.0) }
        val raw = MotionRowFeatures.raw(rows.mapIndexed { i, s -> s.copy(timeMs = i * 100L, energy = if (i in 10..12) 5.0 else 0.01 * (i % 3)) })
        assertEquals(45.0, raw[11]!![MotionRowFeatures.SETTLE_HEADING], 1e-6)
        assertEquals(0.0, raw[3]!![MotionRowFeatures.SETTLE_HEADING], 0.0)
        assertEquals(0.0, raw[20]!![MotionRowFeatures.SETTLE_HEADING], 0.0)
    }

    @Test
    fun `each movement's rows carry its shape, quiet rows 0`() {
        val samples = MotionSynth(3).rest(30).move(MotionLabel.KNOCK).rest(30).move(MotionLabel.SIT).rest(30).samples
        val grid = MotionRowFeatures.grid(samples)
        val raw = MotionRowFeatures.raw(grid)
        val segments = MotionSegmenter.split(grid)
        assertTrue(segments.count { it.active } >= 2)
        segments.forEach { seg ->
            val c = (seg.startRow until seg.endRow).map { raw[it]!![MotionRowFeatures.CONCENTRATION] }.distinct()
            val p = (seg.startRow until seg.endRow).map { raw[it]!![MotionRowFeatures.TILT_PATH] }.distinct()
            assertEquals("one value per stretch", 1, c.size)
            assertEquals(1, p.size)
            if (!seg.active) { assertEquals(0.0, c[0], 0.0); assertEquals(0.0, p[0], 0.0) } else assertTrue(c[0] > 0.0)
        }
    }

    private fun tilted(deg: Double, aroundDeg: Double = 0.0): FeatureSample {
        val a = Math.toRadians(deg); val b = Math.toRadians(aroundDeg)
        return FeatureSample(0L, 0.0, 0.0, 0.0, 0.0, 0.0, deg, null, Direction.of(Math.sin(a) * Math.cos(b), Math.sin(a) * Math.sin(b), Math.cos(a)))
    }

    @Test
    fun `the settled lean is the seat's change along the axis, signed`() {
        val rows = List(5) { tilted(0.0) } + List(3) { tilted(1.0) } + List(5) { tilted(2.0) }
        val segments = listOf(MotionSegment(0, 5, false), MotionSegment(5, 8, true), MotionSegment(8, 13, false))
        assertEquals(2.0, MotionRowFeatures.settleLean(rows, segments, Direction(1.0, 0.0, 0.0))[6], 0.01)
        assertEquals(-2.0, MotionRowFeatures.settleLean(rows, segments, Direction(-1.0, 0.0, 0.0))[6], 0.01)
        assertEquals(0.0, MotionRowFeatures.settleLean(rows, segments, Direction(0.0, 1.0, 0.0))[6], 0.001)
        assertEquals(0.0, MotionRowFeatures.settleLean(rows, segments, Direction(1.0, 0.0, 0.0))[2], 0.0)
        assertTrue("no axis, no lean", MotionRowFeatures.settleLean(rows, segments, null).all { it == 0.0 })
    }

    @Test
    fun `the lean axis follows the sits and the reversed stand-ups, none without them`() {
        // A sit leans the seat 2 deg toward +x, the stand-up back.
        val grid = List(10) { tilted(0.0) } + List(3) { tilted(1.0) } + List(10) { tilted(2.0) } + List(3) { tilted(1.0) } + List(10) { tilted(0.0) }
        fun span(label: MotionLabel, from: Int, to: Int) = LabelSpan(label, from, to, 1.0)
        val spans = listOf(
            span(MotionLabel.EMPTY, 0, 10), span(MotionLabel.SIT, 10, 13), span(MotionLabel.STILL_SEATED, 13, 23),
            span(MotionLabel.STAND_UP, 23, 26), span(MotionLabel.EMPTY, 26, 36)
        )
        val axis = LeanAxis.learn(listOf(grid), listOf(spans))!!
        assertEquals(1.0, axis.x, 1e-3)
        val knocks = spans.map { if (it.label == MotionLabel.SIT || it.label == MotionLabel.STAND_UP) it.copy(label = MotionLabel.KNOCK) else it }
        assertNull(LeanAxis.learn(listOf(grid), listOf(knocks)))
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
        val samples = listOf(0L, 100L, 219L, 320L, 2320L, 2420L).mapIndexed { i, t ->
            val a = Math.toRadians(i.toDouble())
            base.copy(timeMs = t, tiltDegrees = i.toDouble(), down = Direction(Math.sin(a), 0.0, Math.cos(a)))
        }
        val grid = MotionRowFeatures.grid(samples)
        assertEquals(listOf<Long?>(0, 100, 219, 320) + List(19) { null } + listOf<Long?>(2320, 2420), grid.map { it?.timeMs })
        assertEquals(19, MotionRowFeatures.missingRows(samples))
        val raw = MotionRowFeatures.raw(grid)
        assertEquals(19, raw.count { it == null })
        assertEquals("The tilt step after the pause is from the last row before it", 1.0, raw[23]!![MotionRowFeatures.TILT_STEP], 1e-9)
        assertEquals(listOf(false), MotionSegmenter.split(grid).map { it.active })
    }

    private fun abs(x: Int) = kotlin.math.abs(x)
    private fun sin(x: Double) = kotlin.math.sin(x)
    private fun cos(x: Double) = kotlin.math.cos(x)
}
