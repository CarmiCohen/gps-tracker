package com.jd.core.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** ISSUE-DEC1.6-O188: the one-minute feature buffer and the PC-driven demonstration recorder. */
class FeatureBufferTest {
    @get:Rule val temp = TemporaryFolder()

    private val g = doubleArrayOf(0.0, 0.0, 9.8)

    private fun feed(buffer: FeatureBuffer, fromMs: Long, toMs: Long, x: Double = 0.0, y: Double = 0.0, z: Double = 9.8, gravity: DoubleArray = g) {
        var t = fromMs
        while (t < toMs) { buffer.onAccelerometer(x, y, z, gravity, t); t += 10 }
    }

    @Test
    fun `one row per period, oldest dropped at capacity`() {
        val buffer = FeatureBuffer(capacity = 5, periodMs = 100)
        feed(buffer, 0, 1_010)
        val rows = buffer.snapshot()
        assertEquals(5, rows.size)
        assertEquals(500L, rows.first().timeMs)
        assertEquals(900L, rows.last().timeMs)
    }

    @Test
    fun `vertical and horizontal parts in the gravity frame`() {
        val buffer = FeatureBuffer(periodMs = 100)
        feed(buffer, 0, 100, x = 3.0, z = 9.8 + 4.0)
        feed(buffer, 100, 110)
        val row = buffer.snapshot().single()
        assertEquals(4.0, row.verticalMean, 1e-9)
        assertEquals(4.0, row.verticalPeak, 1e-9)
        assertEquals(3.0, row.horizontalMean, 1e-9)
        assertEquals(5.0, row.energy, 1e-9)
    }

    @Test
    fun `a downward push keeps its sign`() {
        val buffer = FeatureBuffer(periodMs = 100)
        feed(buffer, 0, 100, z = 9.8 - 2.0)
        feed(buffer, 100, 110)
        assertEquals(-2.0, buffer.snapshot().single().verticalPeak, 1e-9)
    }

    @Test
    fun `tilt is measured from the first row after clear`() {
        val buffer = FeatureBuffer(periodMs = 100)
        feed(buffer, 0, 100)
        val tilted = doubleArrayOf(9.8, 0.0, 0.0)
        feed(buffer, 100, 200, x = 9.8, z = 0.0, gravity = tilted)
        feed(buffer, 200, 210)
        val rows = buffer.snapshot()
        assertEquals(0.0, rows[0].tiltDegrees, 1e-6)
        assertEquals(90.0, rows[1].tiltDegrees, 1e-6)
    }

    @Test
    fun `samples without gravity are ignored and pressure is carried`() {
        val buffer = FeatureBuffer(periodMs = 100)
        buffer.onAccelerometer(0.0, 0.0, 9.8, null, 0)
        assertTrue(buffer.snapshot().isEmpty())
        buffer.onPressure(1013.25)
        feed(buffer, 0, 110)
        assertEquals(1013.25, buffer.snapshot().single().pressureHPa!!, 1e-9)
    }

    @Test
    fun `csv has header, columns and one line per row`() {
        val sample = FeatureSample(100, 1.0, 2.0, 0.5, 0.75, 2.5, 10.0, null)
        val csv = FeatureBuffer.toCsv(listOf(sample), mapOf("phone" to "A15"))
        val lines = csv.trimEnd().lines()
        assertEquals("# phone=A15", lines[0])
        assertEquals(FeatureBuffer.CSV_COLUMNS, lines[1])
        assertEquals("100,1.0000,2.0000,0.5000,0.7500,2.5000,10.0000,,,,,,,,", lines[2])
        val withDown = FeatureBuffer.toCsv(listOf(sample.copy(down = Direction(0.0, 0.6, 0.8), vibration = 0.25)), emptyMap()).trimEnd().lines()
        assertEquals("100,1.0000,2.0000,0.5000,0.7500,2.5000,10.0000,,0.000000,0.600000,0.800000,0.2500,,,", withDown[1])
    }

    /** ISSUE-DEC1.6-O188: each row carries the last magnetometer reading, written and read back; absent in older takes. */
    @Test
    fun `the magnetic field is carried into the rows and read back from the csv`() {
        val buffer = FeatureBuffer(periodMs = 100)
        feed(buffer, 0, 110)
        buffer.onMagnetic(12.5, -30.25, 18.0)
        feed(buffer, 110, 210)
        val rows = buffer.snapshot()
        assertNull("no reading yet", rows[0].magnetic)
        assertEquals(FieldVector(12.5, -30.25, 18.0), rows[1].magnetic)
        val read = FeatureCsv.parse("t", FeatureBuffer.toCsv(rows, emptyMap())).samples
        assertNull(read[0].magnetic)
        assertEquals(FieldVector(12.5, -30.25, 18.0), read[1].magnetic)
        val older = FeatureBuffer.CSV_COLUMNS_NO_MAGNETIC + "\n100,1.0,2.0,0.5,0.75,2.5,10.0,,0.0,0.6,0.8,0.25\n"
        val old = FeatureCsv.parse("old", older).samples.single()
        assertNull(old.magnetic)
        assertEquals(0.25, old.vibration!!, 1e-9)
    }

    // ISSUE-DEC9.7-O227: the row's vibration band, the spread inside the row around its own mean.
    private fun feedAlternating(buffer: FeatureBuffer, fromMs: Long, toMs: Long, offsetX: Double, swingY: Double) {
        var t = fromMs; var sign = 1.0
        while (t < toMs) { buffer.onAccelerometer(offsetX, sign * swingY, 9.8, g, t); t += 10; sign = -sign }
    }

    @Test
    fun `a steady push has no vibration, a fast swing is all vibration`() {
        val steady = FeatureBuffer(periodMs = 100)
        feed(steady, 0, 100, x = 3.0)
        feed(steady, 100, 110)
        assertEquals(0.0, steady.snapshot().single().vibration!!, 1e-9)
        val swing = FeatureBuffer(periodMs = 100)
        feedAlternating(swing, 0, 100, offsetX = 0.0, swingY = 2.0)
        feed(swing, 100, 110)
        val row = swing.snapshot().single()
        assertEquals(2.0, row.vibration!!, 1e-9)
        assertEquals(2.0, row.energy, 1e-9)
    }

    @Test
    fun `energy splits into the row's mean and its vibration`() {
        val buffer = FeatureBuffer(periodMs = 100)
        feedAlternating(buffer, 0, 100, offsetX = 3.0, swingY = 4.0)
        feed(buffer, 100, 110)
        val row = buffer.snapshot().single()
        assertEquals(4.0, row.vibration!!, 1e-9)
        assertEquals(5.0, row.energy, 1e-9)
    }

    @Test
    fun `vibration is read back from the csv, absent in older takes`() {
        val sample = FeatureSample(100, 1.0, 2.0, 0.5, 0.75, 2.5, 10.0, null, Direction(0.0, 0.6, 0.8), vibration = 0.25)
        assertEquals(0.25, FeatureCsv.parse("t", FeatureBuffer.toCsv(listOf(sample), emptyMap())).samples.single().vibration!!, 1e-9)
        val older = FeatureBuffer.CSV_COLUMNS_NO_VIBRATION + "\n100,1.0,2.0,0.5,0.75,2.5,10.0,,0.0,0.6,0.8\n"
        val read = FeatureCsv.parse("old", older).samples.single()
        assertNull(read.vibration)
        assertEquals(Direction(0.0, 0.6, 0.8), read.down)
    }

    @Test
    fun `each row carries gravity's direction in the phone's frame`() {
        val buffer = FeatureBuffer(periodMs = 100)
        feed(buffer, 0, 100, x = 0.0, z = 9.8, gravity = doubleArrayOf(0.0, 3.0, 4.0))
        feed(buffer, 100, 110)
        assertEquals(Direction(0.0, 0.6, 0.8), buffer.snapshot().first().down)
    }

    @Test
    fun `recorder start clears, save writes the file`() {
        val buffer = FeatureBuffer(periodMs = 100)
        feed(buffer, 0, 310)
        val recorder = DemoRecorder(buffer, temp.root, mapOf("phone" to "A15"))
        recorder.start(wallMs = 1_000)
        assertTrue(buffer.snapshot().isEmpty())
        assertNull(recorder.save("empty", 2_000))
        feed(buffer, 1_000, 1_210)
        val file = recorder.save("sit_01", 3_000)!!
        val text = file.readText()
        assertTrue(text.contains("# name=sit_01"))
        assertTrue(text.contains("# started_wall_ms=1000"))
        assertTrue(text.contains("# rows=2"))
        assertTrue(text.contains("SIT|STAND_UP"))
    }

    @Test
    fun `a take longer than the buffer records how many rows it lost`() {
        val buffer = FeatureBuffer(capacity = 5, periodMs = 100)
        val recorder = DemoRecorder(buffer, temp.root)
        recorder.start(wallMs = 0)
        feed(buffer, 0, 410)
        assertTrue(recorder.save("short", 1)!!.readText().contains("# ${DemoRecorder.DROPPED_ROWS}=0"))
        feed(buffer, 410, 810)
        assertEquals(3, buffer.droppedRows())
        assertTrue(recorder.save("long", 2)!!.readText().contains("# ${DemoRecorder.DROPPED_ROWS}=3"))
        recorder.start(wallMs = 3)
        assertEquals(0, buffer.droppedRows())
    }

    @Test
    fun `recorder rejects names that could leave the folder`() {
        val buffer = FeatureBuffer(periodMs = 100)
        feed(buffer, 0, 210)
        val recorder = DemoRecorder(buffer, temp.root)
        assertNull(recorder.save("../evil", 1))
        assertNull(recorder.save("", 1))
        assertNull(recorder.save("a/b", 1))
    }
}
