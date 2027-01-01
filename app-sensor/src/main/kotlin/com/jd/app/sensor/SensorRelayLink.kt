package com.jd.app.sensor

import android.content.Context
import android.os.SystemClock
import com.jd.core.network.ForensicIdentityManager
import com.jd.core.network.SignalingClient
import com.jd.core.network.peerDeliveries
import com.jd.core.shared.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The Sensor's link to the relay and its Monitors: the join, the link events, the events sent to the Monitors, the
 * relay traffic and the rows' pacing. Part of [SensorService] (ISSUE-DEC27.16-O352 (19)).
 */
internal class SensorRelayLink(
    private val context: Context,
    private val signalingClient: SignalingClient,
    private val identityManager: ForensicIdentityManager,
    private val sensorDataStore: SensorDataStore,
    private val serviceStatus: SensorServiceStatus,
    private val eventLog: EventLog,
    private val behaviour: () -> SensorBehaviour
) {
    @Volatile var selfId = ""
        private set
    @Volatile var isMonitorOnline = false
        private set
    @Volatile var relayTraffic = RelayTrafficMonth() // ISSUE-NOV27.1-O166
        private set
    @Volatile private var isRelayConnected = false
    private val rowPacing = UnwatchedRowPacing() // SIMP-NOV22.8-S1
    private val monitorViewers = MonitorViewers() // SIMP-NOV22.8-S2
    private var wasWatched: Boolean? = null // Sensing loop only.

    fun start(scope: CoroutineScope) {
        reportEvents(scope)
        countRelayTraffic(scope)
    }

    /** Joins the relay under this phone's ID once its user chose one (ISSUE-DEC13.5-O237), again at each real change. */
    fun connect(scope: CoroutineScope) {
        scope.launch {
            // The relay tells two phones under one ID apart by this token (ISSUE-DEC15.4-O243).
            val installToken = withContext(Dispatchers.IO) {
                // Device-protected, as it is read before the first unlock after a reboot (ISSUE-DEC24.20-O313).
                InstallToken.readOrCreate(File(context.createDeviceProtectedStorageContext().noBackupFilesDir, InstallToken.FILE_NAME))
            }
            relayTargets(identityManager.selfId, sensorDataStore.relayUrl).collect { (selfId, url) ->
                // The old room's Monitors are told the new ID before this phone leaves it (ISSUE-JAN1.2-O386).
                SensorRename.between(this@SensorRelayLink.selfId.ifEmpty { null }, selfId, System.currentTimeMillis())?.let { rename ->
                    val sent = signalingClient.sendSensorRename(rename)
                    SystemLogger.i("SensorService", "Rename ${rename.fromId} -> ${rename.toId} told to the old room: $sent")
                    eventLog.record(SETTINGS_EVENT_LEVEL, userText(UserTextKey.SENSOR_ID_CHANGED, rename.fromId, rename.toId))
                }
                this@SensorRelayLink.selfId = selfId
                val pushTokens = withContext(Dispatchers.IO) { MonitorPushTokens.read(monitorPushTokensFile(), selfId) }
                SystemLogger.i("SensorService", "Connecting to relay $url as $selfId (${pushTokens.size} Monitor push tokens kept)")
                signalingClient.connect(
                    url = url,
                    deviceId = selfId,
                    secret = selfId,
                    installToken = installToken,
                    monitorPushTokens = pushTokens
                )
            }
        }
        // The relay's list of the Monitors' push tokens, kept for its next start (ISSUE-DEC27.16-O352 (5)).
        signalingClient.monitorPushTokensFlow
            .onEach { list ->
                withContext(Dispatchers.IO) { MonitorPushTokens.write(monitorPushTokensFile(), list.sensorId, list.tokens) }
                SystemLogger.i("SensorService", "${list.tokens.size} Monitor push tokens kept for ${list.sensorId}")
            }
            .launchIn(scope)
    }

    /** Device-protected, as it is read before the first unlock after a reboot; outside backup (ISSUE-DEC27.16-O352 (5)). */
    private fun monitorPushTokensFile() =
        File(context.createDeviceProtectedStorageContext().noBackupFilesDir, MonitorPushTokens.FILE_NAME)

    /**
     * Records the links to the relay and to the Monitors, and sends the newest events to the Monitors each time one comes
     * online and at each new event while one is (ISSUE-NOV10.8-O84).
     */
    private fun reportEvents(scope: CoroutineScope) {
        signalingClient.linkStats.linkStateChanges().onEach { record(relayLinkEvent(it.isConnected, it.changedAtMs)) }.launchIn(scope)
        signalingClient.viewerStatusFlow.linkChanges().onEach { record(monitorLinkEvent(it)) }.launchIn(scope)
        signalingClient.viewerStatusFlow.onEach {
            if (!it) monitorViewers.onRoomEmpty()
            isMonitorOnline = it
        }.launchIn(scope)
        signalingClient.monitorViewFlow.onEach { monitorViewers.onView(it.monitorId, it.isForeground, SystemClock.elapsedRealtime()) }.launchIn(scope)
        signalingClient.isConnected.onEach { isRelayConnected = it }.launchIn(scope)
        // Each Monitor once per run: two Monitors with open screens take turns as the one heard last (ISSUE-NOV22.7-O135).
        val heardMonitors = mutableSetOf<String>()
        signalingClient.monitorIdFlow.filterNotNull()
            .onEach { if (heardMonitors.add(it)) record(monitorHeardEvent(it)) }
            .launchIn(scope)
        peerDeliveries(eventLog.events.map { it.newestForPeer() }.filter { it.events.isNotEmpty() }, signalingClient.viewerStatusFlow)
            .onEach(::sendEvents)
            .launchIn(scope)
        // A Monitor that finds it missed events asks for all after the newest it has them up to (ISSUE-NOV15.4-O98 part 4).
        signalingClient.eventsRequestFlow
            .onEach { afterMs ->
                val chunks = eventLog.events.value.peerEventsAfter(afterMs)
                for (chunk in chunks) {
                    if (!signalingClient.sendSensorEvents(chunk.events, chunk.afterMs)) break
                }
                SystemLogger.i("SensorEvents", "Events request after $afterMs: ${chunks.sumOf { it.events.size }} events in ${chunks.size} messages")
            }
            .launchIn(scope)
    }

    /** The newest events, also to a Monitor that joins a room whose online status stays unchanged (ISSUE-NOV10.8-O84). */
    suspend fun sendNewestEvents() = sendEvents(eventLog.events.value.newestForPeer())

    private suspend fun sendEvents(newest: PeerEvents) {
        if (newest.events.isEmpty()) return
        val sent = signalingClient.sendSensorEvents(newest.events, newest.afterMs)
        SystemLogger.i("SensorEvents", "${newest.events.size} newest events sent: $sent")
    }

    private fun record(event: LoggedEvent) = eventLog.record(event.level, event.text, atMs = event.atMs)

    /**
     * Counts each relay traffic report into the stored month and records the 70% and 90% crossings once a month as a
     * WARNING and an ALARM event (ISSUE-NOV27.1-O166); another phone joined under this ID (ISSUE-DEC15.4-O243).
     */
    private fun countRelayTraffic(scope: CoroutineScope) {
        sensorDataStore.relayTraffic.onEach { relayTraffic = it }.launchIn(scope)
        signalingClient.relayTrafficFlow
            .onEach { report ->
                val step = sensorDataStore.countRelayTraffic(report, behaviour().trafficPlan, System.currentTimeMillis())
                step.crossed?.let { eventLog.record(it, step.month.summary()) }
            }
            .launchIn(scope)
        signalingClient.duplicateSensorFlow
            .onEach { notice -> announceDuplicateSensorChange(context, eventLog, serviceStatus.duplicateSensor.apply(notice)) }
            .launchIn(scope)
    }

    /** Sends [update] as chase mode and the row pacing allow (SIMP-NOV22.8-S1, S2). Sensing loop only. */
    suspend fun sendRow(update: LocationUpdate, chase: SensorChase, intervalMs: Long) {
        val nowElapsedMs = SystemClock.elapsedRealtime()
        val isMonitorInRoom = isMonitorOnline
        val isWatched = monitorViewers.isWatched(isMonitorInRoom, nowElapsedMs)
        if (isWatched != wasWatched) {
            SystemLogger.i("SensorService", "Rows: ${if (isWatched) "every row, a Monitor is on screen" else "one per 10 s, no Monitor on screen"} (Monitor in room: $isMonitorInRoom)")
            wasWatched = isWatched
        }
        if (chase.isOn) {
            chase.rowsToSend(update, nowElapsedMs, intervalMs).forEach { signalingClient.sendTelemetry(it) }
        } else {
            rowPacing.rowToSend(update, isRelayConnected, isMonitorInRoom, isWatched, nowElapsedMs)?.let { signalingClient.sendTelemetry(it) }
        }
    }
}
