package com.jd.core.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ISSUE-DEC1.0-O182: a light sensor that reports 0 lx when a torch saturates it (the A15's TCS3701, readings recorded
 * 2026-12-01: room 224 lx, torch 471 and 472 lx, then 0 lx for 29 s) still alerts on the torch, keeps the room's
 * background and does not alert when the torch is taken away; its short glitch zeros in a steady room are ignored; a
 * lamp switched off is darkness after the glitch time. With Samsung's `light_cct` second reading (unclamped: 119,589 to
 * 194,722 lx under the torch, 211 lx in a glitch, 0 to 8 lx covered) a 0 is replaced by it.
 *
 * ISSUE-DEC1.3-O187: a 0 while the second reading measures nothing (blank frames or none) is a sensor not measuring and
 * holds the last light. Recorded on the A15 2026-12-01: 33 lx, then 0 lx with blank frames from 19:02:33 for 7 min (a
 * false alert at 19:15 when the light came back); 223 lx, the office light raised, 0 lx from 20:09:21 with blank frames,
 * then none; the light switched off read 8 lx, a hand over the sensor 0 lx with the second reading 2 lx.
 */
class LightSaturationTest {

    /** The light path of the Sensor's `LightMonitor`: readings, the held one fed again every tick. */
    private class LightPath(hasSecond: Boolean = false) {
        val detector = LightDetector()
        val saturation = LightSaturation(hasSecondReading = hasSecond)
        val alerts = mutableListOf<Long>()
        var shown = 0.0
        private var held = 0.0

        fun reading(lux: Double, nowMs: Long) {
            saturation.onReading(lux, detector.floorLux, detector.riseRatio, nowMs)
            held = lux
            offer(nowMs)
        }

        /** Ticks from [fromMs] to [untilMs]; with [second], a second reading of that lux arrives just before each. */
        fun ticks(fromMs: Long, untilMs: Long, second: Double? = null) {
            for (t in fromMs until untilMs step LIGHT_TICK_MS) {
                second?.let { saturation.onSecondLux(it, t) }
                offer(t)
            }
        }

        private fun offer(nowMs: Long) {
            shown = saturation.shownLux(held, nowMs)
            if (detector.onLux(saturation.fedLux(held, nowMs), nowMs)) alerts += nowMs
        }
    }

    private fun room(lux: Double, hasSecond: Boolean = false): LightPath = LightPath(hasSecond).apply {
        reading(lux, 0)
        ticks(LIGHT_TICK_MS, 20_000)
    }

    @Test
    fun theA15TorchAlertsWhileTheSensorReadsZero() {
        val path = room(224.0)
        path.reading(226.0, 20_000)
        path.reading(471.0, 20_204)
        path.reading(472.0, 20_463)
        path.reading(0.0, 21_227)
        path.ticks(21_227 + LIGHT_TICK_MS, 50_000)
        assertEquals("One alert, about 2 s into the saturation", 1, path.alerts.size)
        assertTrue(path.alerts.single() in 21_227 + LIGHT_CONFIRM_MS..21_227 + LIGHT_CONFIRM_MS + LIGHT_TICK_MS)
        assertEquals("The Info shows the last measured light", 472.0, path.shown, 0.0)
        assertTrue("The background did not learn darkness", path.detector.floorLux!! > 200.0)

        path.reading(225.0, 50_000) // The torch taken away: the room again.
        path.ticks(50_000 + LIGHT_TICK_MS, 70_000)
        assertEquals("No alert when the torch is taken away", 1, path.alerts.size)
        assertEquals(225.0, path.shown, 0.0)
    }

    @Test
    fun theA15GlitchZerosInASteadyRoomAreIgnored() {
        val path = room(212.0)
        path.reading(0.0, 20_000) // Recorded 2026-12-01 12:28:50.454, no torch.
        path.ticks(20_000 + LIGHT_TICK_MS, 21_224)
        assertFalse("A glitch, no saturation", path.saturation.isSaturated(21_000))
        assertEquals("The room's light is still shown", 212.0, path.shown, 0.0)
        path.reading(212.0, 21_224)
        path.reading(216.0, 21_641)
        path.reading(212.0, 21_744)
        path.ticks(21_744 + LIGHT_TICK_MS, 24_440)
        path.reading(0.0, 24_440) // 12:28:54.894.
        path.ticks(24_440 + LIGHT_TICK_MS, 26_000)
        path.reading(212.0, 26_000)
        path.ticks(26_000 + LIGHT_TICK_MS, 40_000)
        assertTrue("No alert from the room's own light", path.alerts.isEmpty())
        assertTrue("The background did not learn darkness", path.detector.floorLux!! > 200.0)
    }

    @Test
    fun aLampSwitchedOffIsDarknessAfterTheGlitchTime() {
        val path = room(224.0)
        path.reading(0.0, 20_000)
        path.ticks(20_000 + LIGHT_TICK_MS, 20_000 + LIGHT_ZERO_GLITCH_MS)
        assertEquals("Held as a glitch first", 224.0, path.shown, 0.0)
        path.ticks(20_000 + LIGHT_ZERO_GLITCH_MS, 35_000)
        assertFalse(path.saturation.isHeld(35_000))
        assertEquals(0.0, path.shown, 0.0)
        assertTrue("The background follows the dark", path.detector.floorLux!! < 5.0)
        assertTrue(path.alerts.isEmpty())
    }

    @Test
    fun aDimLightBeforeZeroIsDarkness() {
        val path = room(20.0)
        path.reading(90.0, 20_000) // Over 1.5 times the background but under 100 lx.
        path.reading(0.0, 20_300)
        assertFalse("Neither saturation nor glitch", path.saturation.isHeld(20_300))
    }

    @Test
    fun aTorchTakenAwayInTheDarkEndsAfterTheLongestSaturation() {
        val path = room(2.0)
        path.reading(300.0, 20_000)
        path.reading(0.0, 20_500) // Saturated; the torch is later taken away, and the 0 stays without a new event.
        path.ticks(20_500 + LIGHT_TICK_MS, 20_500 + LIGHT_SATURATION_MAX_MS + 10_000)
        assertEquals("The torch alerted once", 1, path.alerts.size)
        assertFalse(path.saturation.isSaturated(20_500 + LIGHT_SATURATION_MAX_MS))
        assertEquals(0.0, path.shown, 0.0)
        assertTrue("Darkness learned again", path.detector.floorLux!! < 5.0)

        val lampAt = 20_500 + LIGHT_SATURATION_MAX_MS + 10_000
        path.reading(300.0, lampAt)
        path.ticks(lampAt + LIGHT_TICK_MS, lampAt + 4_000)
        assertEquals("A lamp switched on later alerts", 2, path.alerts.size)
    }

    @Test
    fun withTheSecondReadingATorchThatSaturatesAtOnceAlerts() {
        val path = room(212.0)
        path.ticks(20_000 - 2_000, 20_000, second = 212.0)
        path.reading(0.0, 20_000) // Straight from the room to 0, as on the A15 at 12:34:34.
        path.ticks(20_000 + LIGHT_TICK_MS, 25_000, second = 194_722.0)
        assertEquals("The torch alerts while on", 1, path.alerts.size)
        assertEquals("The unclamped light is shown", 194_722.0, path.shown, 0.0)
        assertFalse("Measured, not guessed", path.saturation.isGuessedSaturation(0.0, 25_000))

        path.ticks(25_000, 30_000, second = 212.0) // Taken away: the 0 stands, the second reading is the room again.
        path.reading(211.0, 30_000)
        path.ticks(30_000 + LIGHT_TICK_MS, 40_000, second = 211.0)
        assertEquals("No alert when it is taken away", 1, path.alerts.size)
    }

    @Test
    fun withTheSecondReadingAGlitchShowsTheRoom() {
        val path = room(212.0)
        path.ticks(20_000 - 2_000, 20_000, second = 212.0)
        path.reading(0.0, 20_000)
        path.ticks(20_000 + LIGHT_TICK_MS, 30_000, second = 211.0)
        assertEquals(211.0, path.shown, 0.0)
        assertTrue(path.alerts.isEmpty())
        assertTrue(path.detector.floorLux!! > 200.0)
    }

    @Test
    fun withTheSecondReadingDarknessIsDarkness() {
        val path = room(212.0)
        path.ticks(20_000 - 2_000, 20_000, second = 212.0)
        path.reading(0.0, 20_000) // A hand over the sensor.
        path.ticks(20_000 + LIGHT_TICK_MS, 25_000, second = 2.0)
        assertEquals(2.0, path.shown, 0.0)
        assertTrue("Darkness learned within seconds", path.detector.floorLux!! < 10.0)
        assertTrue(path.alerts.isEmpty())
    }

    @Test
    fun allZeroSecondReadingsAreNoMeasurement() {
        val path = room(212.0)
        path.ticks(20_000 - 2_000, 20_000, second = 212.0)
        path.ticks(20_000, 21_100, second = 0.0) // Only all-zero frames, so the 212 goes stale.
        path.reading(0.0, 21_100)
        path.ticks(21_100 + LIGHT_TICK_MS, 40_000, second = 0.0)
        assertTrue("Both at 0: the sensor is not measuring", path.saturation.isUnmeasured(0.0, 40_000))
        assertEquals("The last light is held, not darkness", 212.0, path.shown, 0.0)
        assertTrue(path.detector.floorLux!! > 200.0)
        assertTrue(path.alerts.isEmpty())
    }

    @Test
    fun theA15SensorStuckAtZeroForMinutesLearnsNoDarkness() {
        val path = room(33.0)
        path.ticks(20_000 - 2_000, 20_000, second = 33.0)
        path.reading(0.0, 20_000) // 19:02:33: under 100 lx, so neither saturation nor glitch by the older rule.
        path.ticks(20_000 + LIGHT_TICK_MS, 20_000 + 7 * 60_000, second = 0.0)
        assertEquals("Seven minutes later the last light is still held", 33.0, path.shown, 0.0)
        assertTrue("The background did not learn darkness", path.detector.floorLux!! > 25.0)

        val backAt = 20_000L + 7 * 60_000
        path.reading(216.0, backAt) // The room measured again after the light was changed.
        path.ticks(backAt + LIGHT_TICK_MS, backAt + 20_000, second = 216.0)
        assertFalse(path.saturation.isUnmeasured(216.0, backAt + 20_000))
        assertEquals(216.0, path.shown, 0.0)
    }

    @Test
    fun aStuckZeroWithNoSecondFramesAtAllIsHeldToo() {
        val path = room(223.0, hasSecond = true) // 20:09:27 on: the second sensor sent nothing.
        path.reading(0.0, 20_000)
        path.ticks(20_000 + LIGHT_TICK_MS, 20_000 + 3 * 60_000)
        assertEquals(223.0, path.shown, 0.0)
        assertTrue(path.detector.floorLux!! > 200.0)
        assertTrue(path.alerts.isEmpty())
    }

    @Test
    fun aTorchThatBlanksTheSecondReadingStillAlertsAndLearnsNoDarkness() {
        val path = room(224.0)
        path.ticks(20_000 - 2_000, 20_000, second = 224.0)
        path.reading(471.0, 20_000)
        path.reading(0.0, 20_300) // A rise of over 1.5 times the background, then blank frames.
        path.ticks(20_300 + LIGHT_TICK_MS, 20_300 + LIGHT_SATURATION_MAX_MS + 60_000, second = 0.0)
        assertEquals("The torch alerts once", 1, path.alerts.size)
        assertTrue("After the longest saturation still no darkness", path.detector.floorLux!! > 200.0)
        assertEquals(471.0, path.shown, 0.0)
    }

    /** The office light switched off at 20_000 (the A15 2026-12-01 20:51:48: 0 lx and blank frames) and the camera asked. */
    private fun lightOffAndCameraSays(verdict: CameraLightVerdict): LightPath {
        val path = room(223.0, hasSecond = true)
        path.ticks(20_000 - 2_000, 20_000, second = 223.0)
        path.reading(0.0, 20_000)
        path.ticks(20_000 + LIGHT_TICK_MS, 25_000, second = 0.0)
        assertTrue(path.saturation.isUnclear(0.0, 25_000))
        val estimate = if (verdict == CameraLightVerdict.DARK) 0.0 else 223.0
        assertTrue(path.saturation.onCameraVerdict(verdict, path.saturation.measuredCount, estimate))
        return path
    }

    @Test
    fun aLightSwitchedOffIsLearnedWhenTheCameraSeesDarkness() {
        // ISSUE-DEC1.3-O187: before the camera, the 0 was held as 59 lx and the dark room never learned.
        val path = lightOffAndCameraSays(CameraLightVerdict.DARK)
        path.ticks(25_000, 25_000 + 10 * 60_000, second = 0.0)
        assertEquals(0.0, path.shown, 0.0)
        assertFalse(path.saturation.isUnmeasured(0.0, 25_000 + 10 * 60_000))
        assertTrue("The background learned the dark", path.detector.floorLux!! < 20.0)
        assertTrue(path.alerts.isEmpty())
    }

    @Test
    fun aLightSwitchedOnInTheDarkAlertsWhenTheCameraSeesLight() {
        val path = lightOffAndCameraSays(CameraLightVerdict.DARK)
        val darkUntil = 25_000L + 10 * 60_000
        path.ticks(25_000, darkUntil, second = 0.0)
        // The light comes back so strong that the sensor stays at 0 with blank frames: only the camera sees it.
        // The camera's estimate below the light held before the darkness: the held light stays.
        assertTrue(path.saturation.onCameraVerdict(CameraLightVerdict.LIGHT, path.saturation.measuredCount, 150.0))
        path.ticks(darkUntil, darkUntil + 20_000, second = 0.0)
        assertEquals(223.0, path.shown, 0.0)
        assertEquals("The light alerts once", 1, path.alerts.size)
    }

    @Test
    fun aCameraThatSeesLightKeepsTheLightHeld() {
        val path = lightOffAndCameraSays(CameraLightVerdict.LIGHT)
        path.ticks(25_000, 25_000 + 3 * 60_000, second = 0.0)
        assertEquals(223.0, path.shown, 0.0)
        assertTrue(path.detector.floorLux!! > 200.0)
        assertTrue(path.alerts.isEmpty())
    }

    @Test
    fun aVerdictAskedBeforeTheSensorMeasuredAgainIsIgnored() {
        val path = room(223.0, hasSecond = true)
        path.reading(0.0, 20_000)
        val askedAt = path.saturation.measuredCount
        path.reading(210.0, 21_000) // The sensor measures before the camera answers.
        path.reading(0.0, 22_000)
        assertFalse(path.saturation.onCameraVerdict(CameraLightVerdict.DARK, askedAt, 0.0))
        path.ticks(22_000 + LIGHT_TICK_MS, 40_000, second = 0.0)
        assertEquals(210.0, path.shown, 0.0)
    }

    /**
     * A dim room going dark, as on the A15 2026-12-10 13:35: 1 lx, then 0 lx with blank frames; the camera saw 0.0 lx
     * (luma 3 of 255) under a cover, 4 lx in the dim room.
     */
    private fun dimRoomDarkThenCameraSeesLight(cameraLux: Double): LightPath {
        val path = room(1.0, hasSecond = true)
        path.ticks(20_000 - 2_000, 20_000, second = 1.0)
        path.reading(0.0, 20_000)
        path.ticks(20_000 + LIGHT_TICK_MS, 25_000, second = 0.0)
        assertTrue(path.saturation.onCameraVerdict(CameraLightVerdict.DARK, path.saturation.measuredCount, 0.0))
        val darkUntil = 25_000L + 10 * 60_000
        path.ticks(25_000, darkUntil, second = 0.0)
        assertTrue(path.saturation.onCameraVerdict(CameraLightVerdict.LIGHT, path.saturation.measuredCount, cameraLux))
        path.ticks(darkUntil, darkUntil + 20_000, second = 0.0)
        return path
    }

    @Test
    fun aLightSwitchedOnAfterADimRoomWentDarkAlertsByTheCameraEstimate() {
        // ISSUE-DEC1.3-O187: the light held before the darkness was 1 lx, too little to alert; the camera's 300 lx alerts.
        val path = dimRoomDarkThenCameraSeesLight(300.0)
        assertEquals(300.0, path.shown, 0.0)
        assertEquals("The light alerts once", 1, path.alerts.size)
    }

    @Test
    fun aDimLightSeenByTheCameraAfterDarknessRaisesNothing() {
        val path = dimRoomDarkThenCameraSeesLight(4.0) // The dim room's own light, as the camera estimates it.
        assertEquals(4.0, path.shown, 0.0)
        assertTrue(path.alerts.isEmpty())
    }

    @Test
    fun aMeasurementEndsTheCameraEstimate() {
        val path = dimRoomDarkThenCameraSeesLight(300.0)
        path.reading(150.0, 700_000)
        path.reading(0.0, 701_000) // A new unclear 0: the last measured light is held, not the old estimate.
        path.ticks(701_000 + LIGHT_TICK_MS, 705_000, second = 0.0)
        assertEquals(150.0, path.saturation.heldLightLux, 0.0)
    }

    @Test
    fun aCameraEstimateWithoutDarknessBeforeItChangesNoHeldLight() {
        val path = lightOffAndCameraSays(CameraLightVerdict.LIGHT)
        assertTrue(path.saturation.onCameraVerdict(CameraLightVerdict.LIGHT, path.saturation.measuredCount, 900.0))
        assertEquals(223.0, path.saturation.heldLightLux, 0.0)
    }

    @Test
    fun aMeasurementEndsTheDarkVerdict() {
        val path = lightOffAndCameraSays(CameraLightVerdict.DARK)
        path.reading(150.0, 30_000)
        path.reading(0.0, 31_000) // A new unclear 0: held again until the camera answers anew.
        path.ticks(31_000 + LIGHT_TICK_MS, 40_000, second = 0.0)
        assertTrue(path.saturation.isUnmeasured(0.0, 40_000))
        assertEquals(150.0, path.shown, 0.0)
    }

    @Test
    fun aSensorStartingInTheDarkLearnsTheDark() {
        val path = LightPath(hasSecond = true)
        path.reading(0.0, 0) // No light measured yet: nothing to hold.
        path.ticks(LIGHT_TICK_MS, 20_000, second = 0.0)
        assertFalse(path.saturation.isUnmeasured(0.0, 20_000))
        assertEquals(0.0, path.shown, 0.0)
    }

    @Test
    fun anyLightEndsTheSaturation() {
        val saturation = LightSaturation()
        saturation.onReading(500.0, 100.0, LIGHT_RISE_RATIO, 0)
        assertTrue(saturation.onReading(0.0, 100.0, LIGHT_RISE_RATIO, 500))
        assertTrue(saturation.isSaturated(1_000))
        assertEquals(500.0, saturation.brightLux, 0.0)
        assertEquals("Twice the brighter of the reading and the alert limit", 1_000.0, saturation.feedLux, 0.0)
        assertFalse(saturation.onReading(3.0, 100.0, LIGHT_RISE_RATIO, 1_000))
        assertFalse(saturation.isSaturated(1_000))
    }

    @Test
    fun noSaturationBeforeTheBackgroundIsKnown() {
        val saturation = LightSaturation()
        saturation.onReading(500.0, null, LIGHT_RISE_RATIO, 0)
        assertFalse(saturation.onReading(0.0, null, LIGHT_RISE_RATIO, 500))
    }

    @Test
    fun theAlertLineOfASaturatedSensor() {
        assertEquals(
            "Light alert: over 472 lx (sensor saturated), background 224 lx",
            lightAlertText(472.0, 224.0, saturated = true).message()
        )
    }
}
