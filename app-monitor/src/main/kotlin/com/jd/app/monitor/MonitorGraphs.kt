package com.jd.app.monitor

import android.content.Context
import android.os.SystemClock
import com.jd.core.shared.EventLog
import com.jd.core.shared.GRAPH_SAMPLE_INTERVAL_MS
import com.jd.core.ui.GnssBackgroundVerdict
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import com.jd.core.shared.GnssSummary
import com.jd.core.shared.GraphField
import com.jd.core.shared.GraphHistory
import com.jd.core.shared.GraphSample
import com.jd.core.shared.SecondHistory
import com.jd.core.shared.SystemLogger
import com.jd.core.ui.BatteryReading
import com.jd.core.ui.FixReading
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The Monitor's two sample stores for the Graphs (ISSUE-NOV10.8-O84 part 3): [sensor] holds the paired Sensor's samples
 * as received, [own] this phone's own connection, [sensorSeconds] the Sensor's per-second samples of the short periods,
 * in memory (ISSUE-NOV30.1-O180). Unpairing clears the Sensor's, so another Sensor's samples never mix in.
 */
class MonitorGraphs(val sensor: GraphHistory, val own: GraphHistory, val sensorSeconds: SecondHistory = SecondHistory()) {
    fun clearSensor() {
        sensor.clear()
        sensorSeconds.clear()
    }
}

/** The paired Sensor's rows as this Monitor received them in one minute, and how many are known to be missing. */
data class RowCounts(val live: Int, val backfilled: Int, val missing: Long)

/**
 * The Monitor's own sample of one minute (ISSUE-NOV10.8-O84 part 3): its connection, its battery and temperature
 * (ISSUE-DEC22.7-O266) and its GNSS (ISSUE-DEC23.8-O277), drawn beside the Sensor's in the combined graphs.
 */
fun monitorGraphSample(
    timeMs: Long,
    linkUpPercent: Float,
    latencyMs: Long?,
    rows: RowCounts,
    battery: BatteryReading = BatteryReading(),
    gnss: OwnGnssReading = OwnGnssReading()
): GraphSample = GraphSample.of(
    timeMs,
    mapOf(
        GraphField.LINK_UP_PERCENT to linkUpPercent,
        GraphField.LATENCY_MS to latencyMs,
        GraphField.ROWS_LIVE to rows.live,
        GraphField.ROWS_BACKFILLED to rows.backfilled,
        GraphField.ROWS_MISSING to rows.missing,
        GraphField.BATTERY_PERCENT to battery.level,
        GraphField.CHARGING to battery.level?.let { if (battery.isCharging) 1 else 0 },
        GraphField.TEMPERATURE_C to battery.tempCelsius,
        GraphField.ACCURACY_M to gnss.fixAccuracyM,
        GraphField.SATS_USED to gnss.status?.used,
        GraphField.SATS_IN_VIEW to gnss.status?.inView,
        GraphField.SIGNAL_DBHZ to gnss.status?.meanCn0DbHz
    )
)

/** This Monitor's GNSS for a minute sample; null where unknown (no fine location, no fix in the minute). */
data class OwnGnssReading(val status: GnssSummary? = null, val fixAccuracyM: Float? = null)

/**
 * The accuracy of the GNSS chip's [fix] if it came in the minute before [timeMs]: an older fix's accuracy says nothing
 * of now (the chip lost its fix, e.g. indoors).
 */
fun ownFixAccuracy(fix: FixReading?, timeMs: Long): Float? =
    fix?.takeIf { it.accuracyMeters > 0f && it.timeMs > timeMs - GRAPH_SAMPLE_INTERVAL_MS }?.accuracyMeters

/**
 * Follows this Monitor's own GNSS chip and fixes for its minute samples (ISSUE-DEC23.8-O277). Started by
 * [MonitorSessionService] beside the own trail, so it runs whenever that service takes location.
 */
@Singleton
class OwnGnss @Inject constructor(
    private val locationSource: MonitorLocationSource,
    private val foreground: MonitorForeground,
    eventLog: EventLog,
    @ApplicationContext context: Context
) {
    @Volatile private var status: GnssSummary? = null
    @Volatile private var fix: FixReading? = null
    private var watchJob: Job? = null

    // ISSUE-DEC26.5-O341: a status the phone withholds in the background is registered anew, as on the Sensor.
    private val keeper = GnssStatusKeeper(
        statuses = locationSource::gnssStatus,
        measurementCounts = locationSource::gnssMeasurementCounts,
        events = eventLog,
        loadWithheld = { GnssBackgroundVerdict.isWithheld(context) },
        saveWithheld = { GnssBackgroundVerdict.setWithheld(context, it) },
        nowMs = SystemClock::elapsedRealtime
    )

    /** The Phone Setup's battery button tapped: check again whether the phone withholds the status in the background. */
    fun requestBackgroundCheck() = keeper.requestBackgroundCheck()

    /** Starts following in [scope]; a second call while following, or a call without location permission, does nothing. */
    @Synchronized
    fun watch(scope: CoroutineScope) {
        if (watchJob?.isActive == true || !locationSource.hasPermission()) return
        watchJob = scope.launch {
            launch {
                try {
                    keeper.run(foreground.isForeground) { status = it }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    SystemLogger.w("OwnGnss", "The Monitor's GNSS status stopped: ${e.message}")
                }
            }
            locationSource.gnssFixes()
                .catch { e -> SystemLogger.w("OwnGnss", "The Monitor's GNSS fixes stopped: ${e.message}") }
                .collect { fix = it }
        }
    }

    fun reading(timeMs: Long): OwnGnssReading = OwnGnssReading(status, ownFixAccuracy(fix, timeMs))

    /** The chip's newest fix, also at rest, for the Info screen's own GPS line (ISSUE-DEC31.0-O379); null while not following. */
    fun latestFix(): FixReading? = fix
}
