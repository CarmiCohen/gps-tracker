package com.jd.core.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

/** ISSUE-NOV25.23-O155: the stillness measures of a resting phone and of a slowly rocked one, 50 Hz. */
class StillnessMeterTest {

    private val g = 9.81

    private fun windows(durationMs: Long, sample: (tMs: Long) -> Pair<DoubleArray, Double>): List<StillnessMeter.Window> {
        val meter = StillnessMeter()
        val out = mutableListOf<StillnessMeter.Window>()
        var t = 0L
        while (t <= durationMs) {
            val (a, deviation) = sample(t)
            meter.onSample(a[0], a[1], a[2], deviation, t)?.let(out::add)
            t += 20L
        }
        return out
    }

    @Test
    fun `a resting phone gives one window per 10 s with only its noise`() {
        var flip = false
        val result = windows(20_000L) { flip = !flip; doubleArrayOf(0.0, 0.0, g + if (flip) 0.05 else -0.05) to 0.05 }
        assertEquals(2, result.size)
        val w = result.first()
        assertEquals(500, w.samples)
        assertEquals(5.1, w.rmsMg, 0.1) // 0.05 m/s² is 5.1 mg.
        assertEquals(0, w.over10Mg)
        assertTrue("The noise averages out of the 1 s means", w.slowSdMg < 0.01)
        assertTrue(w.slowTiltDeg < 0.001)
    }

    @Test
    fun `a slow rocking shows in the slow measures, not in the deviation`() {
        // 0.2 degrees at 0.25 Hz, like breathing: the 1 s means turn, the samples stay close to the slow gravity.
        val result = windows(10_000L) { t ->
            val r = Math.toRadians(0.2 * sin(2 * Math.PI * t / 4_000.0))
            doubleArrayOf(g * sin(r), 0.0, g * cos(r)) to 0.0
        }
        val w = result.single()
        assertEquals(0.0, w.rmsMg, 1e-9)
        assertTrue("Tilt ${w.slowTiltDeg}", w.slowTiltDeg > 0.15)
    }

    @Test
    fun `breathing shows in the breathing band, a slow drift and the sample noise do not`() {
        // ISSUE-NOV26.0-O163: 2 mg up and down at 0.25 Hz, on a gravity drifting 5 mg over the window, with 5 mg noise.
        var flip = false
        val breathing = windows(10_000L) { t ->
            flip = !flip
            val noise = if (flip) 0.05 else -0.05
            val z = g + 0.002 * g * sin(2 * Math.PI * t / 4_000.0) + 0.005 * g * t / 10_000.0 + noise
            doubleArrayOf(0.0, 0.0, z) to 0.0
        }.single()
        assertEquals("Along ${breathing.breathAlongMg}", 1.3, breathing.breathAlongMg, 0.3) // 2 mg peak is 1.4 mg rms.
        assertTrue("Across ${breathing.breathAcrossMg}", breathing.breathAcrossMg < 0.05)

        flip = false
        val drifting = windows(10_000L) { t ->
            flip = !flip
            doubleArrayOf(0.0, 0.0, g + 0.005 * g * t / 10_000.0 + if (flip) 0.05 else -0.05) to 0.0
        }.single()
        assertTrue("Drift and noise ${drifting.breathAlongMg}", drifting.breathAlongMg < 0.3) // 25 samples per 0.5 s: 0.2 mg of noise is left.
    }

    @Test
    fun `a sideways rocking shows across the gravity`() {
        val w = windows(10_000L) { t ->
            val r = Math.toRadians(0.2 * sin(2 * Math.PI * t / 4_000.0))
            doubleArrayOf(g * sin(r), 0.0, g * cos(r)) to 0.0
        }.single()
        assertTrue("Across ${w.breathAcrossMg}", w.breathAcrossMg > 1.5) // 0.2 deg is 3.5 mg sideways at its peak.
        assertTrue("Along ${w.breathAlongMg}", w.breathAlongMg < 0.1)
        assertTrue(w.describe().endsWith("breath along/across ${"%.2f".format(java.util.Locale.US, w.breathAlongMg)}/${"%.2f".format(java.util.Locale.US, w.breathAcrossMg)} mg"))
    }

    @Test
    fun `a breathing band across of 1_4 mg is a sitter's movement`() {
        // ISSUE-NOV26.0-O163, A15 on the office chair: empty at most 1.29 mg, moving a little 1.47 mg and more.
        fun window(across: Double) = StillnessMeter.Window(500, 7.0, 50, 0, 15.0, 0.5, 0.1, 0.7, across)
        assertTrue(window(1.47).isMovement)
        assertTrue(!window(1.29).isMovement)
        assertTrue("Windows stored before the band", !StillnessMeter.Window(500, 7.0, 50, 0, 15.0, 0.5, 0.1).isMovement)
    }

    @Test
    fun `a reset starts a new window`() {
        val meter = StillnessMeter()
        for (t in 0L..8_000L step 20L) assertNull(meter.onSample(0.0, 0.0, g, 0.0, t))
        meter.reset()
        for (t in 20_000L..29_980L step 20L) assertNull(meter.onSample(0.0, 0.0, g, 0.0, t))
        assertNotNull(meter.onSample(0.0, 0.0, g, 0.0, 30_000L))
    }
}
