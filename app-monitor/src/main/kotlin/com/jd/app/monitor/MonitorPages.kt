package com.jd.app.monitor

import android.content.Context
import com.jd.core.network.ForensicIdentityManager
import com.jd.core.network.SignalingClient
import com.jd.core.shared.EventLog
import com.jd.core.shared.GRAPH_REQUEST_INTERVAL_MS
import com.jd.core.shared.GRAPH_SECONDS_REQUEST_INTERVAL_MS
import com.jd.core.shared.GraphScreenState
import com.jd.core.shared.GraphWindow
import com.jd.core.shared.InfoScreenState
import com.jd.core.shared.SENSOR_INFO_REQUEST_INTERVAL_MS
import com.jd.core.shared.ViewPeriod
import com.jd.core.shared.graphScreenClock
import com.jd.core.shared.monitorGraphScreen
import com.jd.core.ui.getAppVersionName
import com.jd.core.ui.readPhoneState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

/**
 * The Info and Graphs pages (ISSUE-DEC27.16-O352 (19)); each asks the paired Sensor for its data only while it is
 * open, so a closed page costs no data.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MonitorPages(
    scope: CoroutineScope,
    context: Context,
    identityManager: ForensicIdentityManager,
    signalingClient: SignalingClient,
    graphs: MonitorGraphs,
    eventLog: EventLog,
    telemetry: MonitorTelemetry,
    fixes: MonitorLocalFixes
) {
    /** The paired Sensor's newest Info; another tracker's is never shown (ISSUE-NOV10.8-O84 part 2). */
    private val pairedSensorInfo = combine(signalingClient.sensorInfoFlow, identityManager.targetId) { received, target ->
        received?.takeIf { it.info.sensorId == target }
    }

    private val satelliteListOpen = MutableStateFlow(false)

    /** The Info screen's satellite list opened or closed: only an open list asks for it (ISSUE-NOV15.5-O99 part 1). */
    fun setSatelliteListOpen(open: Boolean) {
        satelliteListOpen.value = open
    }

    /**
     * Asks the paired Sensor for its Info every [SENSOR_INFO_REQUEST_INTERVAL_MS] while collected, with the satellite
     * list while it is open; opening the list asks at once. Emits nothing.
     */
    private val sensorInfoRequests = flow<InfoScreenState> {
        satelliteListOpen.collectLatest { withSatellites ->
            while (true) {
                identityManager.targetId.first()?.let { signalingClient.requestSensorInfo(it, withSatellites) }
                delay(SENSOR_INFO_REQUEST_INTERVAL_MS)
            }
        }
    }

    /** The Info screen (ISSUE-NOV10.8-O84 part 2), rebuilt every second while it is open. */
    val infoScreen: StateFlow<InfoScreenState> = merge(
        sensorInfoRequests,
        combine(telemetry.ticker, pairedSensorInfo, telemetry.paired, signalingClient.linkStats, fixes.fix) { now, received, row, link, fix ->
            monitorInfoScreen(
                received = received,
                newestRow = row,
                link = link,
                localFix = fix,
                shownFix = fixes.shownReading(fix),
                phone = readPhoneState(context),
                monitorId = identityManager.selfId.first(),
                version = getAppVersionName(context),
                nowMs = now
            )
        }
    )
        .flowOn(Dispatchers.Default)
        .stateIn(scope, SharingStarted.WhileSubscribed(0), InfoScreenState())

    /** The window the Graphs screen shows; kept here so it survives a rotation (ISSUE-NOV10.8-O84 part 3, ISSUE-DEC24.2-O292). */
    private val graphWindow = MutableStateFlow(GraphWindow())

    fun setGraphPeriod(period: ViewPeriod) {
        graphWindow.update { it.withPeriod(period, System.currentTimeMillis()) }
    }

    /** A pinch or a drag on the Graphs (ISSUE-DEC24.2-O292), applied to the window as it is now. */
    fun changeGraphWindow(change: (GraphWindow) -> GraphWindow) {
        graphWindow.update(change)
    }

    private val graphFocus = MutableStateFlow<Long?>(null)

    /**
     * Opens the Graphs around an event's [timeMs], over the hour around it, or with null over the window's span ending
     * now (ISSUE-NOV15.6-O100 part 4).
     */
    fun showGraphsAt(timeMs: Long?) {
        graphFocus.value = timeMs
        graphWindow.update {
            if (timeMs == null) GraphWindow(it.spanMs) else GraphWindow.around(ViewPeriod.HOUR, timeMs, System.currentTimeMillis())
        }
    }

    /**
     * Asks the paired Sensor for the samples newer than the newest held, at once and every [GRAPH_REQUEST_INTERVAL_MS]
     * while collected; while a short period is shown also for its per-second samples, every
     * [GRAPH_SECONDS_REQUEST_INTERVAL_MS] (ISSUE-NOV30.1-O180). Emits nothing.
     */
    private val graphRequests: Flow<GraphScreenState> = graphWindow.map { it.isShort }.distinctUntilChanged().flatMapLatest { isShort ->
        flow {
            while (true) {
                identityManager.targetId.first()?.let { target ->
                    val secondsAfterMs = if (isShort) graphs.sensorSeconds.newestTimeMs else null
                    signalingClient.requestGraphSamples(target, graphs.sensor.newestTimeMs, secondsAfterMs)
                }
                delay(if (isShort) GRAPH_SECONDS_REQUEST_INTERVAL_MS else GRAPH_REQUEST_INTERVAL_MS)
            }
        }
    }

    /**
     * The Graphs screen (ISSUE-NOV10.8-O84 part 3): the Sensor's samples and this phone's own, rebuilt at each new sample,
     * period and minute while it is open. The paired Sensor's events in this phone's log give its service stops
     * (ISSUE-NOV15.6-O100 parts 3 and 7).
     */
    val graphScreen: StateFlow<GraphScreenState> = merge(
        graphRequests,
        combine(
            combine(graphs.sensor.samples, graphs.sensorSeconds.samples, ::Pair),
            graphs.own.samples,
            combine(eventLog.events, identityManager.targetId, ::Pair),
            combine(graphWindow, graphFocus, ::Pair),
            graphWindow.map { it.isShort }.distinctUntilChanged().flatMapLatest { graphScreenClock(it) }
        ) { (sensorSamples, sensorSeconds), ownSamples, (events, trackerId), (window, focus), now ->
            monitorGraphScreen(sensorSamples, ownSamples, window, now, events, focus, trackerId, sensorSeconds)
        }
    )
        .flowOn(Dispatchers.Default)
        .stateIn(scope, SharingStarted.WhileSubscribed(0), GraphScreenState())
}
