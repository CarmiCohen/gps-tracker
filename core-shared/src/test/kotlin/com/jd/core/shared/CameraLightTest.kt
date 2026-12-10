package com.jd.core.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** ISSUE-DEC1.3-O187: the camera's exposure as a second light meter, its verdict and when it is asked. */
class CameraLightTest {

    @Test
    fun exposureAtTheTargetGivesTheMeterEquation() {
        // 1/60 s, ISO 100, f/2: E = 250 * 4 / (1/60 * 100) = 600 lx.
        assertEquals(600.0, cameraLux(CameraExposure(16_666_667, 100, 2.0, CAMERA_TARGET_LUMA))!!, 0.1)
    }

    @Test
    fun aDarkFrameAtTheLongestExposureLowersTheEstimate() {
        // 100 ms, ISO 3200, f/2 metered 3.1 lx, but the frame stayed at luma 10: far darker.
        val lux = cameraLux(CameraExposure(100_000_000, 3200, 2.0, 10.0))!!
        assertEquals(0.0137, lux, 0.001)
    }

    @Test
    fun aBrighterOrShorterExposureMeansMoreLight() {
        val office = cameraLux(CameraExposure(16_666_667, 100, 2.0, CAMERA_TARGET_LUMA))!!
        val torch = cameraLux(CameraExposure(1_000_000, 50, 2.0, 200.0))!!
        assertTrue(torch > 10 * office)
    }

    @Test
    fun missingValuesGiveNoEstimate() {
        assertNull(cameraLux(CameraExposure(0, 100, 2.0, 100.0)))
        assertNull(cameraLux(CameraExposure(1_000_000, 0, 2.0, 100.0)))
        assertNull(cameraLux(CameraExposure(1_000_000, 100, 0.0, 100.0)))
    }

    @Test
    fun theVerdictNeedsAWideMargin() {
        assertEquals(CameraLightVerdict.DARK, cameraLightVerdict(0.5, 210.0))
        assertEquals(CameraLightVerdict.DARK, cameraLightVerdict(20.9, 210.0))
        assertEquals(CameraLightVerdict.LIGHT, cameraLightVerdict(21.0, 210.0))
        // The camera's scale may differ from the sensor's: a half or a double is still a light.
        assertEquals(CameraLightVerdict.LIGHT, cameraLightVerdict(105.0, 210.0))
        assertEquals(CameraLightVerdict.LIGHT, cameraLightVerdict(420.0, 210.0))
    }

    @Test
    fun scheduleAsksAtOnceThenEveryIntervalWhileNotMeasuring() {
        val schedule = CameraCheckSchedule(intervalMs = 60_000)
        assertFalse(schedule.isDue(unmeasured = false, nowMs = 0))
        assertTrue(schedule.isDue(unmeasured = true, nowMs = 1_000))
        assertFalse(schedule.isDue(unmeasured = true, nowMs = 2_000))
        assertFalse(schedule.isDue(unmeasured = true, nowMs = 60_999))
        assertTrue(schedule.isDue(unmeasured = true, nowMs = 61_000))
    }

    @Test
    fun scheduleWaitsTheIntervalAfterAFlicker() {
        // ISSUE-DEC1.3-O187: the A15 in a dim room, 2026-12-10 13:35 to 13:36: 0 lx, 1 lx, 0 lx again within 20 s.
        val schedule = CameraCheckSchedule(intervalMs = 60_000)
        assertTrue(schedule.isDue(unmeasured = true, nowMs = 0))
        assertFalse(schedule.isDue(unmeasured = false, nowMs = 5_000))
        assertFalse(schedule.isDue(unmeasured = true, nowMs = 10_000))
        assertFalse(schedule.isDue(unmeasured = true, nowMs = 59_999))
        assertTrue(schedule.isDue(unmeasured = true, nowMs = 60_000))
    }

    @Test
    fun scheduleAsksAtOnceWhenTheSensorStopsAgainAfterTheInterval() {
        val schedule = CameraCheckSchedule(intervalMs = 60_000)
        assertTrue(schedule.isDue(unmeasured = true, nowMs = 0))
        assertFalse(schedule.isDue(unmeasured = false, nowMs = 5_000))
        assertTrue(schedule.isDue(unmeasured = true, nowMs = 300_000))
    }
}
