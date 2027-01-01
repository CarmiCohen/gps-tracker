package com.jd.core.network

import com.jd.core.shared.BackfillRequest
import com.jd.core.shared.BackfillResponse
import com.jd.core.shared.EventEntry
import com.jd.core.shared.GraphRequest
import com.jd.core.shared.GraphSample
import com.jd.core.shared.SensorGraphBatch
import com.jd.core.shared.SensorEventBatch
import com.jd.core.shared.GeofenceConfig
import com.jd.core.shared.LinkStats
import com.jd.core.shared.LocationUpdate
import com.jd.core.shared.ReceivedSensorInfo
import com.jd.core.shared.SensorInfo
import com.jd.core.shared.SensorBehaviour
import com.jd.core.shared.SensorSetupReport
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * SignalingClient: Unified communication interface.
 * Corrected: Supports Historical Backfill and Data Usage Tracking (Points 77 & 80).
 * Updated Nov1.2: Added telemetry batching for overhead optimization (ISSUE-REVOL33.0-F1).
 */
interface SignalingClient {
    
    val isConnected: Flow<Boolean>
    val viewerStatusFlow: Flow<Boolean>
    val telemetryFlow: Flow<LocationUpdate>
    
    /**
     * Flow of incoming backfill requests (used by Sensor).
     */
    val backfillRequestFlow: Flow<BackfillRequest>

    /**
     * Flow of incoming backfill responses (used by Monitor).
     */
    val backfillResponseFlow: Flow<BackfillResponse>

    /**
     * Joins the relay as [deviceId] in the room [secret]; rows missed meanwhile are asked for by backfill requests.
     * @param installToken Sensor only: this installation's token, by which the relay tells two phones under one ID
     * from one phone reconnecting (ISSUE-DEC15.4-O243).
     * @param monitorPushTokens Sensor only: its Monitors' push tokens kept from [monitorPushTokensFlow], named in each
     * join of a new session, so a restarted relay can push to a Monitor whose session is dead (ISSUE-DEC27.16-O352 (5)).
     */
    suspend fun connect(
        url: String,
        deviceId: String,
        secret: String,
        installToken: String? = null,
        monitorPushTokens: List<String> = emptyList()
    )

    /**
     * Sensor: each list of its Monitors' push tokens the relay sends, at the join and at each change, for the Sensor to
     * keep for its next session (ISSUE-DEC27.16-O352 (5)). The client names the newest in its rejoins by itself.
     */
    val monitorPushTokensFlow: Flow<SensorPushTokens> get() = kotlinx.coroutines.flow.emptyFlow()

    fun disconnect()

    /**
     * The phone's default network changed or was lost (ISSUE-DEC26.2-O327): a socket on the old network is dead though it
     * may still look connected until its ping times out, so the session drops it now and reconnects on the new one.
     */
    fun renewTransport() {}

    /** The data payload bytes this client has sent since it was made (ISSUE-DEC24.20-O315). */
    fun dataBytesSent(): Long

    suspend fun sendTelemetry(update: LocationUpdate): Boolean

    /**
     * Optimized batch transmission for telemetry updates (R-ID 80).
     */
    suspend fun sendTelemetryBatch(updates: List<LocationUpdate>): Boolean

    /**
     * Sensor: tells the relay why it is about to go silent, after the rows already taken (ISSUE-NOV22.10-O137).
     * Sent on the client's own scope, so it outlives a stopping service. Best effort: nothing is sent while
     * disconnected, and a word sent while the network drops may be lost.
     */
    fun sendLastWord(cause: com.jd.core.shared.SilenceCause)

    /**
     * Sensor: leaves the relay once a last word asked for before has gone (ISSUE-DEC15.4-O243). A stopped Sensor whose
     * process lives on would otherwise stay joined as its Sensor ID. A connection made again meanwhile is kept.
     */
    fun disconnectAfterLastWord() = disconnect()

    /**
     * Monitor: Requests missing data range (R-ID 768).
     */
    suspend fun requestBackfill(request: BackfillRequest): Boolean

    /**
     * Sensor: answers the backfill request [requestId] with [updates] (R-ID 768), in chunks of 50 rows; only the last
     * carries the completion flag. Stops at the first chunk that cannot be sent, so the Monitor asks again
     * (ISSUE-NOV6.4-O33, SIMP-NOV7.15-S1). Returns true if every chunk was sent.
     */
    suspend fun sendBackfill(requestId: String, updates: List<LocationUpdate>): Boolean

    /**
     * Every geofence sent in the room (ISSUE-NOV8.13-O51): the Sensor reads the Monitors' sets; a Monitor reads the
     * set the Sensor sends back and another Monitor's edits (ISSUE-NOV22.7-O134). Each phone keeps only a newer one.
     */
    val geofenceFlow: Flow<GeofenceConfig>

    /**
     * Monitor: sends the user's geofence to the tracker [targetId], which enforces it (ISSUE-NOV8.13-O51).
     * Returns false when not connected; the caller sends again once the tracker is reachable.
     */
    suspend fun sendGeofence(targetId: String, config: GeofenceConfig): Boolean

    /**
     * Sensor: sends the geofence it enforces to the Monitors of its room, when a Monitor sent an older one, so every
     * Monitor shows and edits the one shared set (ISSUE-NOV22.7-O134). Returns false when not connected.
     */
    suspend fun shareGeofence(config: GeofenceConfig): Boolean

    /**
     * Every detection set sent in the room: the Sensor reads the Monitors' sets (ISSUE-NOV10.8-O83); a Monitor reads
     * the set the Sensor sends back and another Monitor's edits (ISSUE-DEC23.20-O287). Each phone keeps only a newer one.
     */
    val sensorBehaviourFlow: Flow<SensorBehaviour>

    /**
     * Sensor: sends the detection set it uses to the Monitors of its room, when a Monitor sent an older one, so every
     * Monitor shows and alarms by the one shared set (ISSUE-DEC23.20-O287). Returns false when not connected.
     */
    suspend fun shareSensorBehaviour(behaviour: SensorBehaviour): Boolean

    /**
     * Monitor: sends the Sensor's detection settings to the tracker [targetId] (ISSUE-NOV10.8-O83). Returns false when
     * not connected; the caller sends again once the tracker is reachable.
     */
    suspend fun sendSensorBehaviour(targetId: String, behaviour: SensorBehaviour): Boolean

    /**
     * Monitor: the newest setup report received from a Sensor, or null when none arrived since [connect]
     * (ISSUE-NOV10.8-O83 part 2). It is kept here, not in a screen, so a report that arrives while the Monitor's screen
     * is closed is shown when it opens. [disconnect] forgets it.
     */
    val sensorSetupFlow: StateFlow<SensorSetupReport?>

    /**
     * Sensor: tells the Monitors of its room what its phone setup lacks (ISSUE-NOV10.8-O83 part 2). Returns false when
     * not connected; the caller sends again once a Monitor is reachable.
     */
    suspend fun sendSensorSetup(report: SensorSetupReport): Boolean

    /**
     * Monitor: the Sensor's newest events, each time a Sensor sends them (ISSUE-NOV10.8-O84). They repeat events sent
     * before, which the event log skips.
     */
    val sensorEventsFlow: Flow<SensorEventBatch>

    /**
     * Sensor: sends [events] to the Monitors of its room (ISSUE-NOV10.8-O84); [completeAfterMs], when set, says they are
     * all its peer events newer than it (ISSUE-NOV15.4-O98 part 4). Returns false when not connected; the caller sends
     * again once a Monitor is reachable.
     */
    suspend fun sendSensorEvents(events: List<EventEntry>, completeAfterMs: Long? = null): Boolean

    /** Sensor: each time a Monitor asks for the peer events newer than the given time on the Sensor's clock (ISSUE-NOV15.4-O98 part 4). */
    val eventsRequestFlow: Flow<Long>

    /**
     * Monitor: asks the tracker [targetId] for its peer events newer than [afterMs], the time up to which this Monitor
     * has them all (ISSUE-NOV15.4-O98 part 4). Returns false when not connected.
     */
    suspend fun requestSensorEvents(targetId: String, afterMs: Long): Boolean

    /**
     * Monitor: gives the relay this phone's push [token], now and after every reconnection, so the paired tracker's
     * alarm rows also arrive as high-priority pushes (ISSUE-NOV10.8-O86). [disconnect] takes the token back.
     */
    fun registerPushToken(token: String)

    /**
     * The relay link since the app started, with the latency to the relay, for the Info screens (ISSUE-NOV10.8-O84
     * part 2).
     */
    val linkStats: StateFlow<LinkStats>

    /**
     * When the relay last answered this phone (its connect or its own ping's echo), this phone's clock; 0 before the
     * first. The Monitor blames a silence on the Sensor only once the relay answered after it (ISSUE-DEC29.3-O369).
     */
    val relayAnsweredAtMs: StateFlow<Long>

    /**
     * Both roles: the relay's run as last heard on this session's link, null before the relay told it (a relay before
     * v6.062 never does) and after [disconnect]; a reconnect's Events line tells by it whether the relay restarted
     * (ISSUE-JAN1.7-O387).
     */
    val relayRun: StateFlow<com.jd.core.shared.RelayRun?> get() = kotlinx.coroutines.flow.MutableStateFlow(null)

    /** Sensor: the rows held while offline, waiting to be sent, for its Info (ISSUE-NOV10.8-O84 part 2). */
    fun queuedRowCount(): Int

    /**
     * Sensor: each time a Monitor's Info screen asks for the Sensor's Info (ISSUE-NOV10.8-O84 part 2); true when it
     * also asks for the satellite list (ISSUE-NOV15.5-O99 part 1).
     */
    val infoRequestFlow: Flow<Boolean>

    /**
     * Monitor: asks the tracker [targetId] for its Info while the Info screen is open (ISSUE-NOV10.8-O84 part 2), with
     * the satellite list only [withSatellites] (ISSUE-NOV15.5-O99 part 1). Returns false when not connected.
     */
    suspend fun requestSensorInfo(targetId: String, withSatellites: Boolean): Boolean

    /**
     * Monitor: the newest Info received from a Sensor, or null when none arrived since [connect] (ISSUE-NOV10.8-O84
     * part 2). [disconnect] forgets it.
     */
    val sensorInfoFlow: StateFlow<ReceivedSensorInfo?>

    /** Sensor: sends its [info] to the Monitors of its room (ISSUE-NOV10.8-O84 part 2). Returns false when not connected. */
    suspend fun sendSensorInfo(info: SensorInfo): Boolean

    /**
     * Sensor: each time a Monitor's Graphs screen asks for the samples newer than the given time on the Sensor's clock
     * (ISSUE-NOV10.8-O84 part 3), and whether it reads the compressed answer (ISSUE-NOV15.6-O100 part 1).
     */
    val graphRequestFlow: Flow<GraphRequest>

    /**
     * Monitor: asks the tracker [targetId] for its samples newer than [afterMs], the newest the Monitor holds, while the
     * Graphs screen is open (ISSUE-NOV10.8-O84 part 3); with [secondsAfterMs] also its per-second samples newer than
     * it, while a short period is shown (ISSUE-NOV30.1-O180). Returns false when not connected.
     */
    suspend fun requestGraphSamples(targetId: String, afterMs: Long, secondsAfterMs: Long? = null): Boolean

    /** Monitor: each batch of samples a Sensor sends (ISSUE-NOV10.8-O84 part 3). */
    val graphSamplesFlow: Flow<SensorGraphBatch>

    /**
     * Sensor: the ID of the Monitor heard last, from the `from` of its messages, or null while none was heard since the
     * app started (ISSUE-NOV22.7-O135). Kept across reconnections; this phone's own echoes do not count.
     */
    val monitorIdFlow: StateFlow<String?>

    /**
     * Sensor: sends [samples] to the Monitors of its room, at most [com.jd.core.shared.GRAPH_SAMPLES_PER_MESSAGE] a call
     * (ISSUE-NOV10.8-O84 part 3), [compressed] when the asking Monitor reads that form (ISSUE-NOV15.6-O100 part 1).
     * Returns false when not connected. [isSeconds] for the per-second samples (ISSUE-NOV30.1-O180).
     */
    suspend fun sendGraphSamples(samples: List<GraphSample>, compressed: Boolean, isSeconds: Boolean = false): Boolean

    /** Sensor: each word of a Monitor's teach page (ISSUE-DEC1.6-O188). */
    val seatTeachFlow: Flow<com.jd.core.shared.SeatTeachRequest>

    /** Monitor: sends its teach page's [request] to the tracker [targetId] (ISSUE-DEC1.6-O188). Returns false when not connected. */
    suspend fun sendSeatTeach(targetId: String, request: com.jd.core.shared.SeatTeachRequest): Boolean

    /** Sensor: each verdict on a seat event, or removed example, a Monitor sends (ISSUE-DEC1.6-O188). */
    val seatVerdictFlow: Flow<com.jd.core.shared.SeatVerdictRequest>

    /** Monitor: sends a verdict on a seat event, or a removal, to the tracker [targetId] (ISSUE-DEC1.6-O188). Returns false when not connected. */
    suspend fun sendSeatVerdict(targetId: String, request: com.jd.core.shared.SeatVerdictRequest): Boolean

    /** Sensor: each view a Monitor of its room sends (SIMP-NOV22.8-S2). */
    val monitorViewFlow: Flow<MonitorView>

    /**
     * Monitor: tells the tracker [targetId] whether this app is on the phone's screen (SIMP-NOV22.8-S2). Returns false
     * when not connected.
     */
    suspend fun sendMonitorView(targetId: String, isForeground: Boolean): Boolean

    /** Sensor: each chase command a Monitor sends (ISSUE-DEC22.7-O264 stage 2). */
    val chaseCommandFlow: Flow<com.jd.core.shared.ChaseCommand> get() = kotlinx.coroutines.flow.emptyFlow()

    /** Monitor: sends a chase [command] to the tracker [targetId] (ISSUE-DEC22.7-O264 stage 2). Returns false when not connected. */
    suspend fun sendChaseCommand(targetId: String, command: com.jd.core.shared.ChaseCommand): Boolean = false

    /** Sensor: each traffic report of the relay (ISSUE-NOV27.1-O166). */
    val relayTrafficFlow: Flow<com.jd.core.shared.RelayTrafficReport> get() = kotlinx.coroutines.flow.emptyFlow()

    /** Both roles: each relay notice that two phones joined as one Sensor (ISSUE-DEC15.4-O243). */
    val duplicateSensorFlow: Flow<com.jd.core.shared.DuplicateSensorNotice> get() = kotlinx.coroutines.flow.emptyFlow()

    /** Monitor: the relay's silence notice at its join, while the Sensor stays silent (ISSUE-DEC24.0-O288). */
    val sensorSilenceFlow: Flow<SensorSilence> get() = kotlinx.coroutines.flow.emptyFlow()

    /**
     * Sensor: tells the Monitors of the room it is joined to, its old ID's, that it is now [rename]'s new ID, before it
     * joins under that (ISSUE-JAN1.2-O386). False when not connected as the old ID.
     */
    fun sendSensorRename(rename: com.jd.core.shared.SensorRename): Boolean = false

    /** Monitor: each rename of the Sensor of its room (ISSUE-JAN1.2-O386). */
    val sensorRenameFlow: Flow<com.jd.core.shared.SensorRename> get() = kotlinx.coroutines.flow.emptyFlow()
}
