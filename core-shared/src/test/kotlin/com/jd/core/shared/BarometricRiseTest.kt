package com.jd.core.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** ISSUE-JAN1.0-O381: the barometric height against the level before it. */
class BarometricRiseTest {

    private val rise = BarometricRise()
    private var nowMs = 0L
    private var last: Double? = null
    private var peakM = 0.0 // The largest rise seen since the last reset, either way.

    /** One height a second for [durationMs], from [fromM] to [toM]. */
    private fun heights(fromM: Double, toM: Double, durationMs: Long, wobbleM: Double = 0.0) {
        var t = 0L
        while (t < durationMs) {
            val wobble = if ((nowMs / BARO_BIN_MS) % 2 == 0L) wobbleM else -wobbleM
            last = rise.onHeight(fromM + (toM - fromM) * t / durationMs + wobble, nowMs)
            last?.let { if (kotlin.math.abs(it) > kotlin.math.abs(peakM)) peakM = it }
            t += 1_000L
            nowMs += 1_000L
        }
    }

    @Test
    fun noLevelBeforeAWholeBaseline() {
        heights(0.0, 0.0, BARO_BASELINE_MS - BARO_BIN_MS)
        assertNull(last)
        heights(0.0, 0.0, 2 * BARO_BIN_MS)
        assertEquals(0.0, last!!, 0.01)
    }

    @Test
    fun aSlowClimbShowsWhole() {
        heights(0.0, 0.0, BARO_BASELINE_MS + BARO_BIN_MS)
        heights(0.0, 1.2, 10 * 60_000L) // A crank's 1.2 m in 10 minutes.
        assertEquals(1.2, last!!, 0.05)
        heights(1.2, 1.2, 60_000L)
        assertEquals(1.2, last!!, 0.05)
    }

    @Test
    fun aSteadyWeatherDriftIsTakenOut() {
        // 2 hPa an hour (a front): about 17 m an hour, 8 m over the 30 minutes.
        heights(0.0, 8.3, 30 * 60_000L)
        assertEquals(0.0, last!!, 0.05)
    }

    @Test
    fun aLiftDuringAWeatherDriftShowsAboveIt() {
        heights(0.0, 2.0, 12 * 60_000L) // About 10 m an hour.
        heights(2.0, 2.0 + 1.0 + 1.67, 10 * 60_000L) // The drift goes on, 1 m lifted on top of it.
        assertEquals(1.0, last!!, 0.1)
    }

    @Test
    fun aMovingBaselineIsNoLevel() {
        heights(0.0, 0.0, BARO_BASELINE_MS + 2 * BARO_BIN_MS, wobbleM = 0.5)
        assertNull(last)
    }

    @Test
    fun aRestartNeedsANewBaseline() {
        heights(0.0, 0.0, BARO_BASELINE_MS + BARO_BIN_MS)
        assertNotNull(last)
        rise.restart()
        heights(3.0, 3.0, BARO_BIN_MS)
        assertNull(last)
        heights(3.0, 3.0, BARO_BASELINE_MS)
        assertEquals(0.0, last!!, 0.01)
    }

    // ISSUE-JAN1.0-O384: the S21FE home from a drive, its barometer settling 0.155 hPa (1.3 m down) in 10 minutes, then flat.

    @Test
    fun aSettlingDriftThatStopsIsNoRise() {
        heights(0.0, -1.3, BARO_BASELINE_MS)
        peakM = 0.0
        heights(-1.3, -1.3, BARO_RISE_SPAN_MS + BARO_BASELINE_MS)
        assertEquals(0.0, peakM, 0.1)
    }

    @Test
    fun aLiftAfterASettlingDriftShowsBeyondTheStoppedDrift() {
        heights(0.0, -1.3, BARO_BASELINE_MS + BARO_BIN_MS)
        heights(-1.3, 0.2, 5 * 60_000L) // A 1.5 m lift right after; the carried line would say 2.2 m.
        assertEquals(1.5, last!!, 0.1)
    }

    @Test
    fun aLiftAgainstTheWeatherShowsLessTheDrift() {
        // 0.2 hPa an hour, about 1.7 m an hour down; a 1.2 m lift in 10 minutes shows 1.2 m less the drift's 0.28 m.
        heights(0.0, -0.28, BARO_BASELINE_MS + BARO_BIN_MS)
        heights(-0.28, -0.28 - 0.28 + 1.2, 10 * 60_000L)
        assertEquals(0.92, last!!, 0.05)
    }

    @Test
    fun theBaselineSlidesAfterTheSpan() {
        heights(0.0, 0.0, BARO_BASELINE_MS + BARO_BIN_MS)
        heights(0.0, 1.0, 60_000L)
        heights(1.0, 1.0, BARO_RISE_SPAN_MS + BARO_BASELINE_MS) // The new level becomes the level before.
        assertEquals(0.0, last!!, 0.02)
    }
}
