package com.jd.app.sensor

import com.jd.core.shared.GnssSummary
import com.jd.core.shared.GraphField
import com.jd.core.shared.HomeDistance
import com.jd.core.shared.SIT_MOVEMENT_BREATH_ACROSS_MG
import com.jd.core.shared.STANDARD_GRAVITY
import com.jd.core.shared.SitGraphState
import com.jd.core.shared.SitMinute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Chapter 192 (ISSUE-NOV10.8-O84 part 3): what the Sensor's minute sample holds. */
class SensorGraphsTest {

    private fun sample(
        vibrationPeak: Double? = 0.5 * STANDARD_GRAVITY,
        gnss: GnssSummary? = GnssSummary(26, 55, 23.94f),
        battery: Int? = 87,
        temperature: Float? = 31.5f,
        lightPeak: Double? = 312.4,
        noiseLimit: Double? = -42.04,
        lightLimit: Double? = 1_248.6
    ) = sensorGraphSample(
        timeMs = 1_800_000_000_000L,
        vibrationPeakMps2 = vibrationPeak,
        tiltPeakDeg = 4.0,
        noisePeakDbfs = -61.0,
        lightPeakLux = lightPeak,
        vibrationLimitMps2 = 0.8 * STANDARD_GRAVITY,
        tiltLimitDeg = 15.0,
        noiseLimitDbfs = noiseLimit,
        lightLimitLux = lightLimit,
        fixAccuracyM = 14f,
        gnss = gnss,
        linkUpPercent = 75f,
        latencyMs = 361L,
        queuedRows = 0,
        batteryPercent = battery,
        isCharging = true,
        temperatureC = temperature
    )

    @Test
    fun `the minute's readings land in their fields, vibration in g`() {
        val sample = sample()
        assertEquals(0.5f, sample[GraphField.VIBRATION_G])
        assertEquals(0.8f, sample[GraphField.VIBRATION_LIMIT_G])
        assertEquals(4f, sample[GraphField.TILT_DEG])
        assertEquals(15f, sample[GraphField.TILT_LIMIT_DEG])
        assertEquals(-61f, sample[GraphField.NOISE_DBFS])
        assertEquals(14f, sample[GraphField.ACCURACY_M])
        assertEquals(26f, sample[GraphField.SATS_USED])
        assertEquals(55f, sample[GraphField.SATS_IN_VIEW])
        assertEquals(23.9f, sample[GraphField.SIGNAL_DBHZ])
        assertEquals(75f, sample[GraphField.LINK_UP_PERCENT])
        assertEquals(361f, sample[GraphField.LATENCY_MS])
        assertEquals(0f, sample[GraphField.QUEUED_ROWS])
        assertEquals(87f, sample[GraphField.BATTERY_PERCENT])
        assertEquals(1f, sample[GraphField.CHARGING])
        assertEquals(31.5f, sample[GraphField.TEMPERATURE_C])
        assertEquals("Light in whole lux (ISSUE-NOV22.4-O130)", 312f, sample[GraphField.LIGHT_LUX])
        assertEquals("ISSUE-NOV25.22-O144", -42f, sample[GraphField.NOISE_LIMIT_DBFS])
        assertEquals("ISSUE-NOV25.22-O144", 1_249f, sample[GraphField.LIGHT_LIMIT_LUX])
        assertNull("The Monitor's own fields", sample[GraphField.ROWS_LIVE])
    }

    @Test
    fun `an unknown reading stays unknown, the limits stay`() {
        val sample = sample(
            vibrationPeak = null,
            gnss = null,
            battery = null,
            temperature = null,
            lightPeak = null
        )
        assertEquals(0.8f, sample[GraphField.VIBRATION_LIMIT_G])
        assertNull(sample[GraphField.VIBRATION_G])
        assertNull(sample[GraphField.SATS_USED])
        assertNull(sample[GraphField.SIGNAL_DBHZ])
        assertNull(sample[GraphField.BATTERY_PERCENT])
        assertNull(sample[GraphField.CHARGING])
        assertNull(sample[GraphField.TEMPERATURE_C])
        assertNull("Light detection off or no light sensor", sample[GraphField.LIGHT_LUX])
    }

    /**
     * A kind switched off on the Monitor keeps its limit line (ISSUE-DEC25.2-O316): its detections are still logged as
     * events, so the line shows where one is made. The sample has no switch to read.
     */
    @Test
    fun `the limits do not depend on the kinds' alarm switches`() {
        val sample = sample()
        assertEquals(0.8f, sample[GraphField.VIBRATION_LIMIT_G])
        assertEquals(15f, sample[GraphField.TILT_LIMIT_DEG])
        assertEquals(-42f, sample[GraphField.NOISE_LIMIT_DBFS])
        assertEquals(1_249f, sample[GraphField.LIGHT_LIMIT_LUX])
        val second = sensorSecondSample(1_800_000_001_000L, -33.0, 12.0, -42.0, 30.0)
        assertEquals(-42f, second[GraphField.NOISE_LIMIT_DBFS])
        assertEquals(30f, second[GraphField.LIGHT_LIMIT_LUX])
    }

    @Test
    fun `no limit is stored while the microphone or the light sensor does not measure`() {
        val sample = sample(noiseLimit = null, lightLimit = null)
        assertNull(sample[GraphField.NOISE_LIMIT_DBFS])
        assertNull(sample[GraphField.LIGHT_LIMIT_LUX])
    }

    // ISSUE-NOV30.1-O180: the Sitting and Distance from home points panels, and the per-second noise and light.

    @Test
    fun `the seat and the distance from home land in their fields, unknown when not given`() {
        val sample = sensorGraphSample(
            timeMs = 1_800_000_000_000L, vibrationPeakMps2 = null, tiltPeakDeg = null, noisePeakDbfs = null, lightPeakLux = null,
            vibrationLimitMps2 = 1.0, tiltLimitDeg = 15.0, noiseLimitDbfs = null, lightLimitLux = null,
            fixAccuracyM = null, gnss = null, linkUpPercent = 100f, latencyMs = null, queuedRows = 0, batteryPercent = null,
            isCharging = false, temperatureC = null,
            sit = SitMinute(SitGraphState.CONFIRMED, starts = 1, ends = 0, breathAcrossPeakMg = 1.734),
            homeDistance = HomeDistance(158.4, 146.0)
        )
        assertEquals(2f, sample[GraphField.SIT_STATE])
        assertEquals(1f, sample[GraphField.SIT_STARTS])
        assertEquals(0f, sample[GraphField.SIT_ENDS])
        assertEquals(1.73f, sample[GraphField.BREATH_ACROSS_MG])
        assertEquals(SIT_MOVEMENT_BREATH_ACROSS_MG.toFloat(), sample[GraphField.BREATH_ACROSS_LIMIT_MG])
        assertEquals(158f, sample[GraphField.HOME_DISTANCE_M])
        assertEquals(146f, sample[GraphField.HOME_LIMIT_M])

        val off = sample()
        assertNull("Sit detection off", off[GraphField.SIT_STATE])
        assertNull(off[GraphField.BREATH_ACROSS_LIMIT_MG])
        assertNull("No home points or no fix", off[GraphField.HOME_DISTANCE_M])
    }

    @Test
    fun `a second's sample holds only noise, light and lift and their limits`() {
        val second = sensorSecondSample(1_800_000_001_000L, -33.0, 12.0, -42.0, 30.0, liftExtremeM = -0.074, liftAlerts = 1)
        assertEquals(-33f, second[GraphField.NOISE_DBFS])
        assertEquals(12f, second[GraphField.LIGHT_LUX])
        assertEquals("ISSUE-DEC26.0-O326: in cm, down below 0", -7f, second[GraphField.LIFT_HEIGHT_CM])
        assertEquals(1f, second[GraphField.LIFT_ALERTS])
        val liftFields = setOf(GraphField.LIFT_LIMIT_CM, GraphField.LIFT_ALERTS)
        assertEquals(
            setOf(GraphField.NOISE_DBFS, GraphField.LIGHT_LUX, GraphField.NOISE_LIMIT_DBFS, GraphField.LIGHT_LIMIT_LUX, GraphField.LIFT_HEIGHT_CM) + liftFields,
            GraphField.entries.filter { second[it] != null }.toSet()
        )
        val silent = sensorSecondSample(1_800_000_001_000L, null, null, null, null)
        assertTrue("Not measuring; the lift's limit and alert count stay", GraphField.entries.filter { it !in liftFields }.all { silent[it] == null })
        assertEquals(0f, silent[GraphField.LIFT_ALERTS])
    }

    /** ISSUE-DEC26.0-O326: the lift panel's minute. */
    @Test
    fun `the lift's height is stored in cm with its limit and alerts, unknown while not armed`() {
        val lifted = sensorGraphSample(
            timeMs = 1_800_000_000_000L, vibrationPeakMps2 = null, tiltPeakDeg = null, noisePeakDbfs = null, lightPeakLux = null,
            vibrationLimitMps2 = 1.0, tiltLimitDeg = 15.0, noiseLimitDbfs = null, lightLimitLux = null,
            fixAccuracyM = null, gnss = null, linkUpPercent = 100f, latencyMs = null, queuedRows = 0, batteryPercent = null,
            isCharging = false, temperatureC = null, liftExtremeM = 0.374, liftAlerts = 1
        )
        assertEquals(37f, lifted[GraphField.LIFT_HEIGHT_CM])
        assertEquals(20f, lifted[GraphField.LIFT_LIMIT_CM])
        assertEquals(1f, lifted[GraphField.LIFT_ALERTS])
        val notArmed = sample()
        assertNull(notArmed[GraphField.LIFT_HEIGHT_CM])
        assertEquals("The limit stays, as tilt's", 20f, notArmed[GraphField.LIFT_LIMIT_CM])
        assertEquals(0f, notArmed[GraphField.LIFT_ALERTS])
    }

    /** ISSUE-JAN1.0-O381: the barometer panel's minute, unknown without a barometer. */
    @Test
    fun `the barometer's pressure, rise and limit are stored only with a barometer`() {
        val withBarometer = sensorGraphSample(
            timeMs = 1_800_000_000_000L, vibrationPeakMps2 = null, tiltPeakDeg = null, noisePeakDbfs = null, lightPeakLux = null,
            vibrationLimitMps2 = 1.0, tiltLimitDeg = 15.0, noiseLimitDbfs = null, lightLimitLux = null,
            fixAccuracyM = null, gnss = null, linkUpPercent = 100f, latencyMs = null, queuedRows = 0, batteryPercent = null,
            isCharging = false, temperatureC = null, pressureHpa = 1008.337, baroRiseExtremeM = -0.913
        )
        assertEquals(1008.3f, withBarometer[GraphField.PRESSURE_HPA]!!, 0.001f)
        assertEquals(-0.91f, withBarometer[GraphField.BARO_RISE_M]!!, 0.001f)
        assertEquals(0.8f, withBarometer[GraphField.BARO_LIMIT_M])
        val without = sample()
        assertNull(without[GraphField.PRESSURE_HPA])
        assertNull(without[GraphField.BARO_RISE_M])
        assertNull(without[GraphField.BARO_LIMIT_M])
    }
}
