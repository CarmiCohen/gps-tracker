package com.jd.app.monitor

import com.jd.core.shared.GraphField
import com.jd.core.shared.GraphHistory
import com.jd.core.shared.GraphSample
import com.jd.core.shared.SecondHistory
import com.jd.core.ui.BatteryReading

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
 * The Monitor's own sample of one minute (ISSUE-NOV10.8-O84 part 3): its connection, and its battery and temperature,
 * drawn beside the Sensor's in the combined graphs (ISSUE-DEC22.7-O266).
 */
fun monitorGraphSample(
    timeMs: Long,
    linkUpPercent: Float,
    latencyMs: Long?,
    rows: RowCounts,
    battery: BatteryReading = BatteryReading()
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
        GraphField.TEMPERATURE_C to battery.tempCelsius
    )
)
