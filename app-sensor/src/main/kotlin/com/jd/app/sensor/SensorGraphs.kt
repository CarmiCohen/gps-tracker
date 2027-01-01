package com.jd.app.sensor

import com.jd.core.shared.GnssSummary
import com.jd.core.shared.GraphField
import com.jd.core.shared.GraphSample
import com.jd.core.shared.HomeDistance
import com.jd.core.shared.LIFT_BARO_MIN_M
import com.jd.core.shared.LIFT_MIN_HEIGHT_M
import com.jd.core.shared.SIT_MOVEMENT_BREATH_ACROSS_MG
import com.jd.core.shared.SeatMinute
import com.jd.core.shared.SitMinute
import com.jd.core.shared.STANDARD_GRAVITY

/**
 * The Sensor's sample of one minute for the Graphs (ISSUE-NOV10.8-O84 part 3). The peaks are those of the minute, the
 * rest is read at its end. A limit is kept also while its kind is switched off on the Monitor, since its detections are
 * still logged as events (ISSUE-DEC25.2-O316); the service's "unknown" readings (battery -1, temperature -1, no fix, no GNSS status) stay unknown.
 */
fun sensorGraphSample(
    timeMs: Long,
    vibrationPeakMps2: Double?,
    tiltPeakDeg: Double?,
    noisePeakDbfs: Double?,
    lightPeakLux: Double?,
    vibrationLimitMps2: Double,
    tiltLimitDeg: Double,
    /** The level that alerts at the minute's end; null while not listening (ISSUE-NOV25.22-O144). */
    noiseLimitDbfs: Double?,
    /** The light that alerts at the minute's end; null while not measuring (ISSUE-NOV25.22-O144). */
    lightLimitLux: Double?,
    fixAccuracyM: Float?,
    gnss: GnssSummary?,
    linkUpPercent: Float,
    latencyMs: Long?,
    queuedRows: Int,
    batteryPercent: Int?,
    isCharging: Boolean,
    temperatureC: Float?,
    /** The minute's seat; null while sit detection is off (ISSUE-NOV30.1-O180). */
    sit: SitMinute? = null,
    /** The minute's farthest fix from home; null without home points or a fix (ISSUE-NOV30.1-O180). */
    homeDistance: HomeDistance? = null,
    /** The seat decoder's minute; null while no model runs (ISSUE-DEC1.6-O188). */
    seat: SeatMinute? = null,
    /** The lift integration's height farthest from rest, in m; null while not armed (ISSUE-DEC26.0-O326). */
    liftExtremeM: Double? = null,
    liftAlerts: Int = 0,
    /** The smoothed air pressure; null without a barometer (ISSUE-JAN1.0-O381). */
    pressureHpa: Double? = null,
    /** The height above the level before farthest from 0 in the minute, in m; null without a quiet level before. */
    baroRiseExtremeM: Double? = null
): GraphSample = GraphSample.of(
    timeMs,
    mapOf(
        GraphField.VIBRATION_G to vibrationPeakMps2?.let { it / STANDARD_GRAVITY },
        GraphField.VIBRATION_LIMIT_G to vibrationLimitMps2 / STANDARD_GRAVITY,
        GraphField.TILT_DEG to tiltPeakDeg,
        GraphField.TILT_LIMIT_DEG to tiltLimitDeg,
        GraphField.NOISE_DBFS to noisePeakDbfs,
        GraphField.ACCURACY_M to fixAccuracyM,
        GraphField.SATS_USED to gnss?.used,
        GraphField.SATS_IN_VIEW to gnss?.inView,
        GraphField.SIGNAL_DBHZ to gnss?.meanCn0DbHz,
        GraphField.LINK_UP_PERCENT to linkUpPercent,
        GraphField.LATENCY_MS to latencyMs,
        GraphField.QUEUED_ROWS to queuedRows,
        GraphField.BATTERY_PERCENT to batteryPercent, // Null when not known, as in the rows (SIMP-NOV17.7-S1).
        GraphField.CHARGING to batteryPercent?.let { if (isCharging) 1 else 0 },
        GraphField.TEMPERATURE_C to temperatureC,
        GraphField.LIGHT_LUX to lightPeakLux,
        GraphField.NOISE_LIMIT_DBFS to noiseLimitDbfs,
        GraphField.LIGHT_LIMIT_LUX to lightLimitLux,
        GraphField.SIT_STATE to sit?.state?.code,
        GraphField.SIT_STARTS to sit?.starts,
        GraphField.SIT_ENDS to sit?.ends,
        GraphField.BREATH_ACROSS_MG to sit?.breathAcrossPeakMg,
        GraphField.BREATH_ACROSS_LIMIT_MG to sit?.let { SIT_MOVEMENT_BREATH_ACROSS_MG },
        GraphField.HOME_DISTANCE_M to homeDistance?.distanceM,
        GraphField.HOME_LIMIT_M to homeDistance?.limitM,
        GraphField.SEAT_DECODER_STATE to seat?.state?.code,
        GraphField.SEAT_DECODER_SITS to seat?.sits,
        GraphField.SEAT_DECODER_STAND_UPS to seat?.standUps,
        *liftFields(liftExtremeM, liftAlerts),
        GraphField.PRESSURE_HPA to pressureHpa,
        GraphField.BARO_RISE_M to baroRiseExtremeM,
        GraphField.BARO_LIMIT_M to pressureHpa?.let { LIFT_BARO_MIN_M }
    )
)

/** The lift panel's fields (ISSUE-DEC26.0-O326); the limit is kept while not armed, as tilt's. */
private fun liftFields(liftExtremeM: Double?, liftAlerts: Int): Array<Pair<GraphField, Number?>> = arrayOf(
    GraphField.LIFT_HEIGHT_CM to liftExtremeM?.let { it * 100 },
    GraphField.LIFT_LIMIT_CM to LIFT_MIN_HEIGHT_M * 100,
    GraphField.LIFT_ALERTS to liftAlerts
)

/**
 * The Sensor's noise, light and lift (ISSUE-DEC26.0-O326) of one second, for the Graphs' short periods (ISSUE-NOV30.1-O180); the limits as in
 * [sensorGraphSample].
 */
fun sensorSecondSample(
    timeMs: Long,
    noisePeakDbfs: Double?,
    lightPeakLux: Double?,
    noiseLimitDbfs: Double?,
    lightLimitLux: Double?,
    liftExtremeM: Double? = null,
    liftAlerts: Int = 0
): GraphSample = GraphSample.of(
    timeMs,
    mapOf(
        GraphField.NOISE_DBFS to noisePeakDbfs,
        GraphField.NOISE_LIMIT_DBFS to noiseLimitDbfs,
        GraphField.LIGHT_LUX to lightPeakLux,
        GraphField.LIGHT_LIMIT_LUX to lightLimitLux,
        *liftFields(liftExtremeM, liftAlerts)
    )
)
