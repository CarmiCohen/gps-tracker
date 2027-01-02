package com.jd.core.network

import com.jd.core.shared.BackfillRequest
import com.jd.core.shared.BackfillResponse
import com.jd.core.shared.DEFAULT_LIGHT_SENSITIVITY
import com.jd.core.shared.DEFAULT_SEAT_PLACEMENT
import com.jd.core.shared.EventEntry
import com.jd.core.shared.GraphRequest
import com.jd.core.shared.GraphSample
import com.jd.core.shared.SensorGraphBatch
import com.jd.core.shared.SensorEventBatch
import com.jd.core.shared.GeofenceConfig
import com.jd.core.shared.HomePoint
import com.jd.core.shared.LATENCY_PING_INTERVAL_MS
import com.jd.core.shared.LINK_STALL_MS
import com.jd.core.shared.LinkStats
import com.jd.core.shared.LocationUpdate
import com.jd.core.shared.ReceivedSensorInfo
import com.jd.core.shared.RowStatus
import com.jd.core.shared.SensorInfo
import com.jd.core.shared.SeatPlacement
import com.jd.core.shared.SeatType
import com.jd.core.shared.SensorBehaviour
import com.jd.core.shared.SensorSetupReport
import com.jd.core.shared.SystemLogger
import com.jd.core.shared.TrafficPlan
import com.jd.core.shared.UserText
import com.jd.core.shared.RelayTrafficReport
import io.socket.client.IO
import io.socket.client.Socket
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * SocketioSignalingClient: the relay link of both apps over Socket.IO: one room joined per session, rows sent in
 * half-second batches, rows held offline in a queue of up to 5000 and flushed on reconnection, backfill on request.
 */
@Singleton
class SocketioSignalingClient @Inject constructor(
    private val socketFactory: SocketFactory,
    @param:com.jd.core.network.IoDispatcher private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : SignalingClient {

    /**
     * One relay session's identity and socket, swapped as a whole (ISSUE-DEC27.16-O352 (6)): the socket's callbacks,
     * the service's calls and the timers read it from different threads; its [scope] owns the session's timers, so
     * ending the session cancels them and a late connect callback cannot start them again.
     */
    private inner class Session(val socket: Socket, val deviceId: String, val room: String, val url: String) {
        val scope = CoroutineScope(SupervisorJob(clientScope.coroutineContext[Job]) + ioDispatcher)
        @Volatile var batchFlushJob: Job? = null
        @Volatile var pingJob: Job? = null
    }

    @Volatile private var session: Session? = null
    private val sessionLock = Any() // Serializes connect and disconnect, the only writers of [session].
    private val clientScope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val queue = SignalingQueue(maxCapacity = BURST_CAPACITY)

    private val _isConnected = MutableStateFlow(false)
    override val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    private val _viewerStatusFlow = MutableStateFlow(false)
    override val viewerStatusFlow: StateFlow<Boolean> = _viewerStatusFlow.asStateFlow()

    private val _telemetryFlow = MutableSharedFlow<LocationUpdate>(extraBufferCapacity = BURST_CAPACITY)
    override val telemetryFlow: SharedFlow<LocationUpdate> = _telemetryFlow.asSharedFlow()

    private val _backfillRequestFlow = MutableSharedFlow<BackfillRequest>(extraBufferCapacity = BURST_CAPACITY)
    override val backfillRequestFlow: SharedFlow<BackfillRequest> = _backfillRequestFlow.asSharedFlow()

    private val _backfillResponseFlow = MutableSharedFlow<BackfillResponse>(extraBufferCapacity = BURST_CAPACITY)
    override val backfillResponseFlow: SharedFlow<BackfillResponse> = _backfillResponseFlow.asSharedFlow()

    private val _geofenceFlow = MutableSharedFlow<GeofenceConfig>(extraBufferCapacity = 16)
    override val geofenceFlow: SharedFlow<GeofenceConfig> = _geofenceFlow.asSharedFlow()

    private val _sensorBehaviourFlow = MutableSharedFlow<SensorBehaviour>(extraBufferCapacity = 16)
    override val sensorBehaviourFlow: SharedFlow<SensorBehaviour> = _sensorBehaviourFlow.asSharedFlow()

    private val _sensorSetupFlow = MutableStateFlow<SensorSetupReport?>(null)
    override val sensorSetupFlow: StateFlow<SensorSetupReport?> = _sensorSetupFlow.asStateFlow()

    private val _sensorEventsFlow = MutableSharedFlow<SensorEventBatch>(extraBufferCapacity = 16)
    override val sensorEventsFlow: SharedFlow<SensorEventBatch> = _sensorEventsFlow.asSharedFlow()

    private val _linkStats = MutableStateFlow(LinkStats(countingSinceMs = System.currentTimeMillis())) // ISSUE-NOV15.5-O99 part 3
    override val linkStats: StateFlow<LinkStats> = _linkStats.asStateFlow()
    private val _relayAnsweredAtMs = MutableStateFlow(0L)
    override val relayAnsweredAtMs: StateFlow<Long> = _relayAnsweredAtMs.asStateFlow()
    private val _relayRun = MutableStateFlow<com.jd.core.shared.RelayRun?>(null) // ISSUE-JAN1.7-O387
    override val relayRun: StateFlow<com.jd.core.shared.RelayRun?> = _relayRun.asStateFlow()

    /** The oldest of this device's pings not yet echoed, by its wall-clock send time; any own echo answers it (ISSUE-DEC29.2-O368). */
    private class UnansweredPing(val sentAtMs: Long)
    @Volatile private var unansweredPing: UnansweredPing? = null

    private val _infoRequestFlow = MutableSharedFlow<Boolean>(extraBufferCapacity = 4)
    override val infoRequestFlow: SharedFlow<Boolean> = _infoRequestFlow.asSharedFlow()

    private val _sensorInfoFlow = MutableStateFlow<ReceivedSensorInfo?>(null)
    override val sensorInfoFlow: StateFlow<ReceivedSensorInfo?> = _sensorInfoFlow.asStateFlow()

    private val _graphRequestFlow = MutableSharedFlow<GraphRequest>(extraBufferCapacity = 4)
    override val graphRequestFlow: SharedFlow<GraphRequest> = _graphRequestFlow.asSharedFlow()

    private val _eventsRequestFlow = MutableSharedFlow<Long>(extraBufferCapacity = 4)
    override val eventsRequestFlow: SharedFlow<Long> = _eventsRequestFlow.asSharedFlow()

    // A week's first sync arrives as 14 messages at once; tryEmit drops what does not fit, which the next request asks for again.
    private val _graphSamplesFlow = MutableSharedFlow<SensorGraphBatch>(extraBufferCapacity = 32)
    override val graphSamplesFlow: SharedFlow<SensorGraphBatch> = _graphSamplesFlow.asSharedFlow()

    private val _seatTeachFlow = MutableSharedFlow<com.jd.core.shared.SeatTeachRequest>(extraBufferCapacity = 16) // ISSUE-DEC1.6-O188
    override val seatTeachFlow: SharedFlow<com.jd.core.shared.SeatTeachRequest> = _seatTeachFlow.asSharedFlow()

    private val _seatVerdictFlow = MutableSharedFlow<com.jd.core.shared.SeatVerdictRequest>(extraBufferCapacity = 16) // ISSUE-DEC1.6-O188
    override val seatVerdictFlow: SharedFlow<com.jd.core.shared.SeatVerdictRequest> = _seatVerdictFlow.asSharedFlow()

    private val _monitorViewFlow = MutableSharedFlow<MonitorView>(extraBufferCapacity = 16) // SIMP-NOV22.8-S2
    override val monitorViewFlow: SharedFlow<MonitorView> = _monitorViewFlow.asSharedFlow()

    private val _chaseCommandFlow = MutableSharedFlow<com.jd.core.shared.ChaseCommand>(extraBufferCapacity = 4) // ISSUE-DEC22.7-O264
    override val chaseCommandFlow: SharedFlow<com.jd.core.shared.ChaseCommand> = _chaseCommandFlow.asSharedFlow()

    private val _relayTrafficFlow = MutableSharedFlow<RelayTrafficReport>(extraBufferCapacity = 4) // ISSUE-NOV27.1-O166
    override val relayTrafficFlow: SharedFlow<RelayTrafficReport> = _relayTrafficFlow.asSharedFlow()

    private val _duplicateSensorFlow = MutableSharedFlow<com.jd.core.shared.DuplicateSensorNotice>(extraBufferCapacity = 4) // ISSUE-DEC15.4-O243
    override val duplicateSensorFlow: SharedFlow<com.jd.core.shared.DuplicateSensorNotice> = _duplicateSensorFlow.asSharedFlow()
    private val _sensorSilenceFlow = MutableSharedFlow<SensorSilence>(extraBufferCapacity = 4) // ISSUE-DEC24.0-O288
    override val sensorSilenceFlow: SharedFlow<SensorSilence> = _sensorSilenceFlow.asSharedFlow()
    private val _sensorRenameFlow = MutableSharedFlow<com.jd.core.shared.SensorRename>(extraBufferCapacity = 4) // ISSUE-JAN1.2-O386
    override val sensorRenameFlow: SharedFlow<com.jd.core.shared.SensorRename> = _sensorRenameFlow.asSharedFlow()

    private val _monitorIdFlow = MutableStateFlow<String?>(null) // ISSUE-NOV22.7-O135; disconnect keeps it.
    override val monitorIdFlow: StateFlow<String?> = _monitorIdFlow.asStateFlow()

    @Volatile private var lastWordJob: Job? = null

    private val bytesSent = java.util.concurrent.atomic.AtomicLong() // Sent from several threads (ISSUE-DEC24.20-O315).
    private val lastSentSequence = java.util.concurrent.atomic.AtomicLong() // For the last word (ISSUE-DEC27.16-O357).
    private val arrivalLag = ArrivalLagMeter() // Used only on the socket's event thread (ISSUE-NOV10.7-O73).
    @Volatile private var pushToken: String? = null // Monitor only; kept across reconnections (ISSUE-NOV10.8-O86).
    @Volatile private var monitorPushTokens: List<String> = emptyList() // Sensor only (ISSUE-DEC27.16-O352 (5)).
    private val _monitorPushTokensFlow = MutableSharedFlow<SensorPushTokens>(extraBufferCapacity = 4)
    override val monitorPushTokensFlow: SharedFlow<SensorPushTokens> = _monitorPushTokensFlow.asSharedFlow()

    // Batching logic (ISSUE-REVOL33.0-F1)
    private val pendingBatch = mutableListOf<LocationUpdate>()
    private val batchMutex = Mutex()
    private val BATCH_TIME_MS = 500L
    private val BATCH_SIZE_LIMIT = 10

    override suspend fun connect(url: String, deviceId: String, secret: String, installToken: String?, monitorPushTokens: List<String>) {
        synchronized(sessionLock) { openSession(url, deviceId, secret, installToken, monitorPushTokens) }
    }

    /** Under [sessionLock]. */
    private fun openSession(url: String, deviceId: String, secret: String, installToken: String?, keptPushTokens: List<String>) {
        val old = session
        if (old != null && old.deviceId == deviceId && old.url == url && old.room == secret) return

        // A changed relay, identity or room (another Sensor, ISSUE-DEC24.20-O312) replaces the session; a kept socket would retry forever.
        disconnect()
        monitorPushTokens = if (secret == deviceId) keptPushTokens else emptyList()
        val opts = IO.Options.builder()
            .setTransports(arrayOf("websocket"))
            .setReconnection(true)
            .setReconnectionAttempts(Int.MAX_VALUE)
            .setReconnectionDelay(1000)
            .setTimeout(20000)
            .build()

        val s = Session(socketFactory.createSocket(url, opts), deviceId, secret, url)
        // Events of a replaced session's socket may still be queued on socket.io's thread: they are dropped.
        fun on(event: String, body: (Array<Any?>) -> Unit) {
            s.socket.on(event) { args -> if (session === s) body(args) }
        }
        s.socket.apply {
            on(Socket.EVENT_CONNECT) {
                _isConnected.value = true
                SystemLogger.i("Signaling", "Connected to relay as $deviceId")
                emit("join", JSONObject().apply {
                    put("id", deviceId)
                    put("secret", secret)
                    installToken?.let { put("token", it) } // ISSUE-DEC15.4-O243
                    // The newest list the relay sent, so a restarted relay can push at once (ISSUE-DEC27.16-O352 (5)).
                    monitorPushTokens.takeIf { it.isNotEmpty() }?.let { put(PushTokensWire.JOIN_KEY, JSONArray(it)) }
                })
                pushToken?.let { emit("push_token", pushTokenPayload(it)) } // After join: the relay files it under the joined room.
                unansweredPing = null
                val nowMs = System.currentTimeMillis()
                _linkStats.update { it.afterLink(true, nowMs) }
                _relayAnsweredAtMs.value = nowMs

                s.scope.launch {
                    flushQueue()
                }
                startBatchTimer(s)
                startPinging(s)
            }

            on(Socket.EVENT_DISCONNECT) { args ->
                _isConnected.value = false
                _viewerStatusFlow.value = false
                // socket.io's reason tells which side broke the link (ISSUE-DEC31.0-O378).
                SystemLogger.w("Signaling", disconnectLogLine(args.getOrNull(0)))
                unansweredPing = null
                _linkStats.update { it.afterLink(false, System.currentTimeMillis()) }
                stopTimers(s)
                clientScope.launch { movePendingToQueue() }
            }

            on(Socket.EVENT_CONNECT_ERROR) { args ->
                SystemLogger.e("Signaling", "Connection error: ${args.getOrNull(0)}")
            }

            on("location_relay") { args ->
                val data = args[0] ?: return@on
                try {
                    when (data) {
                        is JSONObject -> receiveRow(LocationRowWire.decode(data))
                        is JSONArray -> {
                            for (i in 0 until data.length()) receiveRow(LocationRowWire.decode(data.getJSONObject(i)))
                        }
                    }
                } catch (e: Exception) {
                    Timber.e(e, "Failed to parse location_relay")
                }
            }

            on("viewer_status_relay") { args ->
                val data = args.getOrNull(0) as? JSONObject ?: return@on
                _viewerStatusFlow.value = data.optBoolean("active", false)
            }

            on("backfill_request") { args ->
                val data = args[0] as? JSONObject ?: return@on
                try {
                    val request = BackfillRequest(
                        deviceId = data.getString("id"),
                        startSequenceId = data.getLong("start"),
                        endSequenceId = data.getLong("end"),
                        requestId = data.getString("reqId")
                    )
                    _backfillRequestFlow.tryEmit(request)
                } catch (e: Exception) {
                    Timber.e(e, "Failed to parse backfill_request")
                }
            }

            on("backfill_response") { args ->
                val data = args[0] as? JSONObject ?: return@on
                try {
                    val updatesArr = data.getJSONArray("updates")
                    val updates = mutableListOf<LocationUpdate>()
                    for (i in 0 until updatesArr.length()) {
                        updates.add(LocationRowWire.decode(updatesArr.getJSONObject(i)))
                    }
                    val response = BackfillResponse(
                        requestId = data.getString("reqId"),
                        updates = updates,
                        isComplete = data.getBoolean("done")
                    )
                    _backfillResponseFlow.tryEmit(response)
                } catch (e: Exception) {
                    Timber.e(e, "Failed to parse backfill_response")
                }
            }

            // The relay forwards settings_update to the room as settings_relay; the sender's echo is harmless.
            on("settings_relay") { args ->
                val data = args.getOrNull(0) as? JSONObject ?: return@on
                // One decoder reads the type once (SIMP-NOV15.3-S1).
                val message = SettingsWire.decode(data)
                val monitorId = SettingsWire.monitorIdOf(data, message)
                monitorId?.takeIf { it != s.deviceId }?.let { _monitorIdFlow.value = it }
                when (message) {
                    is SettingsMessage.Geofence -> _geofenceFlow.tryEmit(message.config)
                    is SettingsMessage.Behaviour -> _sensorBehaviourFlow.tryEmit(message.behaviour)
                    is SettingsMessage.Setup -> _sensorSetupFlow.value = message.report
                    is SettingsMessage.Events -> _sensorEventsFlow.tryEmit(message.batch)
                    is SettingsMessage.EventsRequest -> _eventsRequestFlow.tryEmit(message.afterMs)
                    is SettingsMessage.Info -> _sensorInfoFlow.value = ReceivedSensorInfo(message.info, System.currentTimeMillis())
                    is SettingsMessage.InfoRequest -> _infoRequestFlow.tryEmit(message.withSatellites)
                    is SettingsMessage.GraphRequest -> _graphRequestFlow.tryEmit(message.request)
                    is SettingsMessage.GraphSamples -> _graphSamplesFlow.tryEmit(message.batch)
                    is SettingsMessage.SeatTeach -> _seatTeachFlow.tryEmit(message.request)
                    is SettingsMessage.SeatVerdict -> _seatVerdictFlow.tryEmit(message.request)
                    is SettingsMessage.View -> _monitorViewFlow.tryEmit(MonitorView(monitorId.orEmpty(), message.isForeground))
                    is SettingsMessage.Chase -> _chaseCommandFlow.tryEmit(message.command)
                    is SettingsMessage.RelayTraffic -> _relayTrafficFlow.tryEmit(message.report)
                    is SettingsMessage.DuplicateSensor -> _duplicateSensorFlow.tryEmit(message.notice)
                    is SettingsMessage.Silence -> _sensorSilenceFlow.tryEmit(message.silence)
                    // A Monitor's only: the Sensor's own echo is not a rename to follow.
                    is SettingsMessage.Renamed -> if (s.room != s.deviceId) _sensorRenameFlow.tryEmit(message.rename)
                    is SettingsMessage.RelayStart -> _relayRun.value = com.jd.core.shared.RelayRun(message.startedAtMs, System.currentTimeMillis())
                    is SettingsMessage.PushTokens -> if (s.room == s.deviceId && message.tokens.sensorId == s.deviceId) {
                        monitorPushTokens = message.tokens.tokens
                        _monitorPushTokensFlow.tryEmit(message.tokens)
                    }
                    null -> Unit
                }
            }

            // Every ping of the room comes here; only this device's own echo is its latency (ISSUE-NOV10.8-O84 part 2).
            on("ping_relay") { args ->
                val data = args.getOrNull(0) as? JSONObject ?: return@on
                LatencyPingWire.roundTripMs(data, s.deviceId, monotonicMs())?.let(::onOwnEcho)
            }

        }
        session = s
        s.socket.connect()
    }

    /** Hands a relayed row on; an alarm row is logged by its sequence on arrival and if it is lost (ISSUE-DEC26.3-O333). */
    private fun receiveRow(update: LocationUpdate) {
        measureArrival(update)
        val isHandedOn = _telemetryFlow.tryEmit(update)
        if (update.isCritical) SystemLogger.i("Signaling", alarmRowLine(update, if (isHandedOn) "arrived by relay" else "arrived by relay, DROPPED: buffer full"))
        else if (!isHandedOn) SystemLogger.w("Signaling", "Row seq ${update.sequenceId} dropped: buffer full")
    }

    private fun measureArrival(update: LocationUpdate) {
        arrivalLag.record(update.status, update.sequenceId, update.timestamp, System.currentTimeMillis())
            ?.let { SystemLogger.i("Signaling", it) }
    }

    private suspend fun flushQueue() {
        while (_isConnected.value) {
            val batch = queue.pollBatch(50) 
            if (batch.isEmpty()) break
            if (!sendTelemetryBatch(batch)) {
                // If send failed (disconnected), put them back at the front in original order
                requeue(batch)
                break
            }
            yield()
        }
    }

    /** Puts unsent rows back at the queue's front; a full queue's dropped rows are logged (ISSUE-DEC27.16-O352). */
    private fun requeue(rows: List<LocationUpdate>) {
        val dropped = queue.pushFront(rows)
        if (dropped > 0) SystemLogger.w("Signaling", "Queue full: $dropped unsent rows dropped")
    }

    private fun startBatchTimer(s: Session) {
        s.batchFlushJob?.cancel()
        s.batchFlushJob = s.scope.launch {
            while (isActive) {
                delay(BATCH_TIME_MS)
                flushPendingBatch()
            }
        }
    }

    /**
     * Measures the latency to the relay at once and then every [LATENCY_PING_INTERVAL_MS] while connected. A ping still
     * unanswered [LINK_STALL_MS] later means the open socket carries nothing in real time: the link counts as down from
     * that ping's sending until an echo comes (ISSUE-DEC29.2-O368), in the graphs, Info and Events alike.
     */
    private fun startPinging(s: Session) {
        s.pingJob?.cancel()
        s.pingJob = s.scope.launch {
            while (isActive) {
                val ping = if (_isConnected.value) {
                    (unansweredPing ?: UnansweredPing(System.currentTimeMillis()).also { unansweredPing = it })
                        .also { emitCounted("ping_cmd", LatencyPingWire.encode(s.room, s.deviceId, monotonicMs())) }
                } else null
                delay(LINK_STALL_MS)
                if (ping != null && unansweredPing === ping) onStall(ping)
                delay(LATENCY_PING_INTERVAL_MS - LINK_STALL_MS)
            }
        }
    }

    private fun onStall(ping: UnansweredPing) {
        if (!_isConnected.value) return
        val before = _linkStats.getAndUpdate { it.afterLink(false, ping.sentAtMs) }
        if (before.isConnected) SystemLogger.w("Signaling", "Relay link stalled: no ping answer for ${LINK_STALL_MS / 1000} s")
    }

    /** This device's own ping came back after [rttMs]: the latency, and a stalled link working again. */
    private fun onOwnEcho(rttMs: Long) {
        unansweredPing = null
        _relayAnsweredAtMs.value = System.currentTimeMillis()
        val before = _linkStats.getAndUpdate {
            (if (!it.isConnected && _isConnected.value) it.afterLink(true, System.currentTimeMillis()) else it).copy(latencyMs = rttMs)
        }
        if (!before.isConnected && _isConnected.value) {
            SystemLogger.i("Signaling", "Relay link working again: ping answered after $rttMs ms")
            // The same socket answered, so the relay kept its run (ISSUE-JAN1.7-O387).
            _relayRun.update { it?.copy(heardAtMs = System.currentTimeMillis()) }
        }
    }

    private fun stopTimers(s: Session) {
        s.batchFlushJob?.cancel()
        s.pingJob?.cancel()
    }

    private fun monotonicMs(): Long = System.nanoTime() / 1_000_000L

    private suspend fun flushPendingBatch() {
        val toSend = batchMutex.withLock {
            if (pendingBatch.isEmpty()) return@withLock emptyList<LocationUpdate>()
            val items = ArrayList(pendingBatch)
            pendingBatch.clear()
            items
        }
        if (toSend.isNotEmpty()) {
            if (!sendTelemetryBatch(toSend)) {
                // A failed send means offline: these rows are older than any moved or queued since they were taken.
                batchMutex.withLock {
                    requeue(toSend)
                }
            }
        }
    }

    private suspend fun movePendingToQueue() {
        batchMutex.withLock { movePendingToQueueLocked() }
    }

    /** Under [batchMutex]: the pending rows join the offline queue ahead of any row queued after them. */
    private fun movePendingToQueueLocked() {
        if (pendingBatch.isNotEmpty()) {
            pendingBatch.forEach { queue.offer(it) }
            pendingBatch.clear()
        }
    }

    override fun registerPushToken(token: String) {
        pushToken = token
        if (_isConnected.value) session?.socket?.emit("push_token", pushTokenPayload(token))
    }

    private fun pushTokenPayload(token: String) = JSONObject().put("token", token)

    override fun disconnect() = synchronized(sessionLock) {
        val s = session
        // Leaving on purpose ends the pushes to this phone; a lost connection keeps them (ISSUE-NOV10.8-O86).
        pushToken?.let { if (_isConnected.value) s?.socket?.emit("push_token_remove", pushTokenPayload(it)) }
        // Cleared first: the socket's own disconnect event is then a replaced session's and changes nothing.
        session = null
        s?.scope?.cancel()
        s?.socket?.disconnect()
        if (s != null) clientScope.launch { movePendingToQueue() }
        _isConnected.value = false
        _viewerStatusFlow.value = false
        unansweredPing = null
        _relayRun.value = null // The next session may use another relay (ISSUE-JAN1.7-O387).
        _linkStats.update { it.afterLink(false, System.currentTimeMillis()) }
        _sensorSetupFlow.value = null // The next session may watch another Sensor.
        _sensorInfoFlow.value = null
    }

    /** Drops the session's socket, which reports the disconnection, and opens it again (ISSUE-DEC26.2-O327). */
    override fun renewTransport() {
        val current = session?.socket ?: return
        SystemLogger.i("Signaling", "Default network changed: reconnecting to the relay")
        current.disconnect()
        current.connect()
    }

    /** The rows held while offline; the half-second batch in transit is no backlog (ISSUE-NOV10.8-O84 part 2). */
    override fun queuedRowCount(): Int = queue.size()

    override fun dataBytesSent(): Long = bytesSent.get()

    override suspend fun sendTelemetry(update: LocationUpdate): Boolean {
        if (session == null) {
            if (update.isCritical) SystemLogger.w("Signaling", alarmRowLine(update, "NOT SENT: no relay session"))
            return false
        }

        if (!_isConnected.value) {
            queueOffline(update)
            return false
        }

        // Critical updates (violations, geofence transitions) bypass batching; an ordinary status such as NO_FIX does not.
        // This row is a violation's only path to the Monitor (SIMP-NOV8.13-S2).
        if (update.isCritical) {
            flushPendingBatch() // Flush pending first to maintain order
            val isSent = sendTelemetryBatch(listOf(update))
            // ISSUE-DEC27.16-O356: the link dropped since the check above: the row waits in the queue like any offline row.
            if (isSent) SystemLogger.i("Signaling", alarmRowLine(update, "sent")) else queueOffline(update)
            return isSent
        }

        batchMutex.withLock {
            pendingBatch.add(update)
            if (pendingBatch.size >= BATCH_SIZE_LIMIT) {
                clientScope.launch { flushPendingBatch() }
            }
        }
        
        return true
    }

    /** Holds [update] for the next connection; a session left on purpose takes no rows. */
    private suspend fun queueOffline(update: LocationUpdate) {
        if (session == null) {
            if (update.isCritical) SystemLogger.w("Signaling", alarmRowLine(update, "NOT SENT: no relay session"))
            return
        }
        // The disconnect's own move of the pending rows may not have run yet; they are older (ISSUE-DEC24.20-O315).
        batchMutex.withLock {
            movePendingToQueueLocked()
            queue.offer(update)
        }
        if (update.isCritical) SystemLogger.i("Signaling", alarmRowLine(update, "queued: relay offline"))
    }

    override suspend fun sendTelemetryBatch(updates: List<LocationUpdate>): Boolean {
        if (updates.isEmpty()) return true
        val s = session ?: return false
        val deviceId = s.deviceId
        if (!_isConnected.value) return false

        val batchArray = JSONArray()
        val sentAtMs = System.currentTimeMillis()
        updates.forEach { update ->
            batchArray.put(LocationRowWire.encode(update, deviceId, live = true, sentAtMs = sentAtMs))
        }

        emitCounted("location_batch", batchArray, s)
        updates.maxOf { it.sequenceId }.let { seq -> lastSentSequence.accumulateAndGet(seq, ::maxOf) }
        return true
    }

    override fun sendLastWord(cause: com.jd.core.shared.SilenceCause) {
        val sentAtMs = System.currentTimeMillis()
        lastWordJob = clientScope.launch {
            val deviceId = session?.deviceId
            if (deviceId == null || !_isConnected.value) {
                SystemLogger.w("Signaling", "Last word ${cause.wire} not sent: not connected")
                return@launch
            }
            flushPendingBatch() // The rows taken before the word reach the relay before it.
            emitCounted(LastWordWire.EVENT, LastWordWire.encode(deviceId, cause, sentAtMs, lastSentSequence.get()))
            SystemLogger.i("Signaling", "Last word sent: ${cause.wire}")
        }
    }

    override fun disconnectAfterLastWord() {
        val leaving = session ?: return
        val pending = lastWordJob
        clientScope.launch {
            pending?.join()
            if (session === leaving) {
                disconnect()
                SystemLogger.i("Signaling", "Left the relay: the Sensor stopped")
            }
        }
    }

    override suspend fun requestBackfill(request: BackfillRequest): Boolean {
        if (!_isConnected.value) return false
        val payload = JSONObject().apply {
            put("id", request.deviceId)
            put("start", request.startSequenceId)
            put("end", request.endSequenceId)
            put("reqId", request.requestId)
        }
        emitCounted("backfill_request", payload)
        return true
    }

    override suspend fun sendBackfill(requestId: String, updates: List<LocationUpdate>): Boolean =
        sendBackfillChunks(requestId, updates, ::emitBackfillChunk)

    private fun emitBackfillChunk(response: BackfillResponse): Boolean {
        val deviceId = session?.deviceId ?: return false
        if (!_isConnected.value) return false
        val payload = JSONObject().apply {
            put("id", deviceId)
            put("reqId", response.requestId)
            put("done", response.isComplete)
            val updatesArr = JSONArray()
            response.updates.forEach { update ->
                updatesArr.put(LocationRowWire.encode(update, deviceId, live = false))
            }
            put("updates", updatesArr)
        }
        emitCounted("backfill_response", payload)
        return true
    }

    override suspend fun sendGeofence(targetId: String, config: GeofenceConfig): Boolean =
        emitFromMonitor { GeofenceWire.encode(targetId, config) }

    override suspend fun shareGeofence(config: GeofenceConfig): Boolean =
        emitFromSensor { deviceId -> GeofenceWire.encode(deviceId, config) }

    override suspend fun sendSensorBehaviour(targetId: String, behaviour: SensorBehaviour): Boolean =
        emitFromMonitor { SensorBehaviourWire.encode(targetId, behaviour) }

    override suspend fun shareSensorBehaviour(behaviour: SensorBehaviour): Boolean =
        emitFromSensor { deviceId -> SensorBehaviourWire.encode(deviceId, behaviour) }

    override suspend fun sendSensorSetup(report: SensorSetupReport): Boolean =
        emitFromSensor { deviceId ->
            SensorSetupWire.encode(report.trackerId.ifEmpty { deviceId }, report, sentAtMs = System.currentTimeMillis())
        }

    override suspend fun sendSensorEvents(events: List<EventEntry>, completeAfterMs: Long?): Boolean =
        emitFromSensor { deviceId -> SensorEventsWire.encode(deviceId, events, completeAfterMs) }

    override suspend fun requestSensorEvents(targetId: String, afterMs: Long): Boolean =
        emitFromMonitor { EventsRequestWire.encode(targetId, afterMs) }

    override suspend fun requestSensorInfo(targetId: String, withSatellites: Boolean): Boolean =
        emitFromMonitor { InfoRequestWire.encode(targetId, withSatellites) }

    override suspend fun sendSensorInfo(info: SensorInfo): Boolean =
        emitFromSensor { deviceId -> SensorInfoWire.encode(info.sensorId.ifEmpty { deviceId }, info) }

    override suspend fun requestGraphSamples(targetId: String, afterMs: Long, secondsAfterMs: Long?): Boolean =
        emitFromMonitor { GraphRequestWire.encode(targetId, afterMs, secondsAfterMs) }

    override suspend fun sendGraphSamples(samples: List<GraphSample>, compressed: Boolean, isSeconds: Boolean): Boolean =
        emitFromSensor { deviceId -> GraphSamplesWire.encode(deviceId, samples, compressed, isSeconds) }

    override suspend fun sendSeatTeach(targetId: String, request: com.jd.core.shared.SeatTeachRequest): Boolean =
        emitFromMonitor { SeatTeachWire.encode(targetId, request) }

    override suspend fun sendSeatVerdict(targetId: String, request: com.jd.core.shared.SeatVerdictRequest): Boolean =
        emitFromMonitor { SeatVerdictWire.encode(targetId, request) }

    override suspend fun sendMonitorView(targetId: String, isForeground: Boolean): Boolean =
        emitFromMonitor { MonitorViewWire.encode(targetId, isForeground) }

    override suspend fun sendChaseCommand(targetId: String, command: com.jd.core.shared.ChaseCommand): Boolean =
        emitFromMonitor { ChaseCommandWire.encode(targetId, command) }

    /** Only on the old ID's own session, so the word reaches its room; emitted before the session is replaced. */
    override fun sendSensorRename(rename: com.jd.core.shared.SensorRename): Boolean = synchronized(sessionLock) {
        val s = session
        if (s == null || s.deviceId != rename.fromId || s.room != rename.fromId) return false
        emitSettings { SensorRenameWire.encode(rename) }
    }

    /**
     * The one sender of every data event (SIMP-NOV22.9-S1): the payload leaves and its size counts towards
     * [bytesSent] in UTF-8 bytes, as on the wire (ISSUE-DEC27.16-O352 (8)), so no event can be sent uncounted. Only
     * the push-token control messages bypass it.
     */
    private fun emitCounted(event: String, payload: Any, s: Session? = session) {
        s?.socket?.emit(event, payload)
        bytesSent.addAndGet(utf8Length(payload.toString()))
    }

    /**
     * The one sender of the relay's settings_update event (SIMP-NOV22.3-S1): nothing is encoded or sent while
     * disconnected; a sent payload is counted by [emitCounted].
     */
    private inline fun emitSettings(encode: () -> JSONObject): Boolean {
        if (!_isConnected.value) return false
        emitCounted("settings_update", encode())
        return true
    }

    /** A Monitor -> Sensor message, stamped with this Monitor's ID by [SettingsWire.fromMonitor]. */
    private inline fun emitFromMonitor(body: () -> JSONObject): Boolean =
        emitSettings { SettingsWire.fromMonitor(body(), session?.deviceId) }

    /** A Sensor -> Monitor message, which needs this Sensor's own ID; false before [connect]. */
    private inline fun emitFromSensor(encode: (deviceId: String) -> JSONObject): Boolean {
        val deviceId = session?.deviceId ?: return false
        return emitSettings { encode(deviceId) }
    }

    private companion object {
        /**
         * The most a peer can flush at once. Socket callbacks use tryEmit, which drops
         * silently when a flow buffer is full (ISSUE-NOV6.3-O32).
         */
        const val BURST_CAPACITY = 5000
    }
}

/** The trace line of an alarm row at one hop, by its sequence, so a lost alarm shows where it was lost (ISSUE-DEC26.3-O333). */
internal fun alarmRowLine(row: LocationUpdate, what: String): String =
    "Alarm row ${row.status} seq ${row.sequenceId} $what"

/**
 * The log line of a lost relay link with socket.io's reason ("transport close", "transport error", "ping timeout",
 * "io server disconnect", "io client disconnect"), so a log tells which side broke it (ISSUE-DEC31.0-O378).
 */
internal fun disconnectLogLine(reason: Any?): String =
    "Disconnected from relay: ${reason?.toString()?.takeIf { it.isNotBlank() } ?: "no reason given"}"

/** The wire form of a telemetry row as the receiver reads it, from the relay socket or from an alarm push (ISSUE-NOV10.8-O86). */
object LocationRowWire {

    /**
     * One row as the Sensor sends it, live or as backfill. [live] adds what the forensic buffer does not keep:
     * `noiseOff`, the sitting period's `seated`, `sitFor` and `sitAgo` (ISSUE-NOV29.4-O173), the cool-down's `held`
     * (ISSUE-NOV25.9-O140), the pacing's `pf` (SIMP-NOV22.8-S2), the chase command `chaseCmd`, the jamming signals, and
     * `crit`, which tells the relay to push the row to the Monitors as well (ISSUE-NOV10.8-O86): a backfilled row is
     * history, never pushed. Outside power `plg`, the breach `breach` and `chase` travel on both (ISSUE-DEC24.20-O315).
     * Satellites, signal and noise travel on both since Nov17.3 (ISSUE-NOV15.5-O99 part 2); a value not known is left out.
     * Backfilled battery, charging and temperature are real since Nov17.7 (ISSUE-NOV17.3-O102); since Nov23.1 battery and
     * temperature are left out while not known, so every number sent is a reading (SIMP-NOV17.7-S1).
     * The light level travels on both since Nov22.11 as `lux` (SIMP-NOV22.4-S1), left out while not known.
     * A live row the Sensor held while the relay was away carries `age`, the time from its taking to [sentAtMs]
     * (ISSUE-DEC27.16-O353), so the Monitor judges it at its own time, not as news.
     */
    fun encode(update: LocationUpdate, deviceId: String, live: Boolean, sentAtMs: Long? = null): JSONObject = JSONObject().apply {
        put("id", update.deviceId.ifEmpty { deviceId })
        put("lat", update.lat)
        put("lng", update.lng)
        put("ts", update.timestamp)
        put("seq", update.sequenceId)
        put("status", update.status.code)
        put("vib", update.vibrationG)
        put("acc", update.accuracy)
        put("spd", update.speed)
        update.batteryLevel?.let { put("batt", it) }
        put("chg", update.isCharging)
        update.isPluggedIn?.let { put("plg", it) } // ISSUE-NOV17.15-O114; left out while not known.
        update.tempCelsius?.let { put("temp", it.toDouble()) }
        if (update.satsUsed >= 0) put("sats", update.satsUsed)
        if (update.satsInView >= 0) put("satsView", update.satsInView)
        update.meanCn0DbHz?.let { put("snr", it.toDouble()) }
        update.noiseDbfs?.let { put("noise", it.toDouble()) }
        update.lightLux?.let { put("lux", it.toDouble()) }
        // The buffer keeps these since Dec25.0, so backfilled rows carry them too (ISSUE-DEC24.20-O315).
        update.isHomeBreached?.let { put("breach", it) } // ISSUE-DEC2.11-O194
        if (update.isChaseMode) put("chase", true) // ISSUE-DEC22.7-O264
        if (live) {
            if (update.isBuffered && sentAtMs != null) put("age", (sentAtMs - update.timestamp).coerceAtLeast(0L))
            put("noiseOff", update.isNoiseDetectionOff)
            if (update.isCritical) put("crit", true)
            if (update.isSeated) put("seated", true) // ISSUE-NOV29.4-O173
            if (update.isFeltAtRest) put("rest", true) // ISSUE-JAN1.11-O389
            update.sitForMs?.let { put("sitFor", it) }
            update.sitAgoMs?.let { put("sitAgo", it) }
            if (update.heldBackAlerts > 0) put("held", update.heldBackAlerts) // ISSUE-NOV25.9-O140
            update.pacedFromSeq?.let { put("pf", it) } // SIMP-NOV22.8-S2
            if (update.chaseCommand != com.jd.core.shared.ChaseCommand.AUTO) put("chaseCmd", update.chaseCommand.name) // O264 stage 2
            // The jamming check's signals (ISSUE-DEC1.2-O184); left out while not known.
            update.gnssCn0DbHz?.let { put("gnssCn0", it.toDouble()) }
            update.cellDbm?.let { put("cellDbm", it) }
            if (update.isCellNoService) put("cellNone", true)
            // The alarm's measured detail, by key (ISSUE-DEC26.3-O332).
            update.alertDetail?.let { put("det", JSONObject(rowTextJson.encodeToString(UserText.serializer(), it))) }
            // When each level condition began, and those counted from the Sensor's start (ISSUE-DEC27.12-O349).
            if (update.levelSince.isNotEmpty()) {
                put("since", JSONObject().apply { update.levelSince.forEach { (condition, since) -> put(condition.wire, since.atMs) } })
                val fromStart = update.levelSince.filterValues { it.isFromStart }.keys
                if (fromStart.isNotEmpty()) put("sinceStart", org.json.JSONArray(fromStart.map { it.wire }))
            }
        }
    }

    fun decode(data: JSONObject): LocationUpdate {
        return LocationUpdate(
            deviceId = data.optString("id", ""),
            lat = data.optDouble("lat"),
            lng = data.optDouble("lng"),
            timestamp = data.optLong("ts"),
            sequenceId = data.optLong("seq"),
            status = RowStatus.fromWire(data.optString("status")),
            accuracy = data.optDouble("acc", 0.0).toFloat(),
            speed = data.optDouble("spd", 0.0).toFloat(),
            // Absent while not known (SIMP-NOV17.7-S1); a Sensor before Nov23.1 sent -1 then, never a real level.
            batteryLevel = data.optInt("batt", -1).takeIf { it >= 0 },
            isCharging = data.optBoolean("chg", false),
            // Absent while not known: the Monitor then reads `chg` (ISSUE-NOV17.15-O114).
            isPluggedIn = if (data.has("plg")) data.optBoolean("plg") else null,
            tempCelsius = if (data.has("temp")) data.optDouble("temp").toFloat() else null, // SIMP-NOV17.7-S1
            isNoiseDetectionOff = data.optBoolean("noiseOff", false), // Absent from Sensors before Nov9.1: no warning.
            // Absent from Sensors before Nov15.5, from backfill before Nov17.3, and while not known (O84 part 2, O99 part 2).
            satsUsed = data.optInt("sats", -1),
            satsInView = data.optInt("satsView", -1),
            meanCn0DbHz = if (data.has("snr")) data.optDouble("snr").toFloat() else null,
            noiseDbfs = if (data.has("noise")) data.optDouble("noise").toFloat() else null,
            // Absent from Sensors before Nov22.11 and while not known (SIMP-NOV22.4-S1).
            lightLux = if (data.has("lux")) data.optDouble("lux").toFloat() else null,
            vibrationG = data.optDouble("vib", 0.0).toFloat(),
            // Absent from Sensors before Nov29.6 and from backfill (ISSUE-NOV29.4-O173).
            isSeated = data.optBoolean("seated", false),
            isFeltAtRest = data.optBoolean("rest", false), // Absent before Jan2.1 and from backfill (ISSUE-JAN1.11-O389).
            sitForMs = if (data.has("sitFor")) data.optLong("sitFor") else null,
            sitAgoMs = if (data.has("sitAgo")) data.optLong("sitAgo") else null,
            heldBackAlerts = data.optInt("held", 0), // Absent before Nov29.32 and from backfill (ISSUE-NOV25.9-O140).
            // Absent while not known (ISSUE-DEC2.11-O194).
            isHomeBreached = if (data.has("breach")) data.optBoolean("breach") else null,
            pacedFromSeq = if (data.has("pf")) data.optLong("pf") else null, // Absent before Nov29.33 and from backfill.
            // Absent before Dec7.0, from backfill, and while not known (ISSUE-DEC1.2-O184).
            gnssCn0DbHz = if (data.has("gnssCn0")) data.optDouble("gnssCn0").toFloat() else null,
            cellDbm = if (data.has("cellDbm")) data.optInt("cellDbm") else null,
            isCellNoService = data.optBoolean("cellNone", false),
            isChaseMode = data.optBoolean("chase", false), // ISSUE-DEC22.7-O264
            isRelayReplay = data.optBoolean("replay", false), // The relay's join replay (ISSUE-DEC23.20-O285).
            ageMs = data.optLong("age", 0L).coerceAtLeast(0L), // A row held while the relay was away (ISSUE-DEC27.16-O353).
            isCritical = data.optBoolean("crit", false), // An alarm row, for its trace (ISSUE-DEC26.3-O333).
            chaseCommand = ChaseCommandWire.parse(data.optString("chaseCmd")) ?: com.jd.core.shared.ChaseCommand.AUTO,
            // One that does not parse is left out (ISSUE-DEC26.3-O332).
            alertDetail = data.optJSONObject("det")?.let { json ->
                runCatching { rowTextJson.decodeFromString(UserText.serializer(), json.toString()) }.getOrNull()
            },
            levelSince = decodeLevelSince(data) // ISSUE-DEC27.12-O349
        )
    }

    private fun decodeLevelSince(data: JSONObject): Map<com.jd.core.shared.LevelCondition, com.jd.core.shared.LevelSince> {
        val since = data.optJSONObject("since") ?: return emptyMap()
        val fromStart = data.optJSONArray("sinceStart")?.let { array -> (0 until array.length()).map { array.optString(it) }.toSet() }.orEmpty()
        return since.keys().asSequence().mapNotNull { wire ->
            val condition = com.jd.core.shared.LevelCondition.ofWire(wire) ?: return@mapNotNull null
            condition to com.jd.core.shared.LevelSince(since.optLong(wire), isFromStart = wire in fromStart)
        }.toMap()
    }

    private val rowTextJson = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }

    /** Reads a row that the relay pushed as JSON text; null when the text is not a JSON object. */
    fun decodeText(text: String): LocationUpdate? = try {
        decode(JSONObject(text))
    } catch (e: org.json.JSONException) {
        null
    }
}

/**
 * Wire form of [GeofenceConfig] inside the relay's generic settings_update / settings_relay event
 * (ISSUE-NOV8.13-O51); `type` keeps other settings kinds possible on the same event.
 */
internal object GeofenceWire {
    const val TYPE = "geofence"

    fun encode(targetId: String, config: GeofenceConfig): JSONObject = JSONObject().apply {
        put("id", targetId)
        put("type", TYPE)
        put("rev", config.revision)
        put("radius", config.radiusMeters)
        put("points", JSONArray().apply {
            config.points.forEach { p -> put(JSONObject().apply { put("lat", p.lat); put("lng", p.lng) }) }
        })
    }

    /** Returns null for another settings type or a malformed payload. */
    fun decode(data: JSONObject): GeofenceConfig? {
        if (data.optString("type") != TYPE) return null
        return try {
            val arr = data.getJSONArray("points")
            GeofenceConfig(
                points = (0 until arr.length()).map { i ->
                    val p = arr.getJSONObject(i)
                    HomePoint(p.getDouble("lat"), p.getDouble("lng"))
                },
                radiusMeters = data.getDouble("radius"),
                revision = data.getLong("rev")
            )
        } catch (e: Exception) {
            Timber.e(e, "Failed to parse geofence settings_relay")
            null
        }
    }
}

/** Wire form of [SensorBehaviour] inside the relay's generic settings_update / settings_relay event (ISSUE-NOV10.8-O83). */
internal object SensorBehaviourWire {
    const val TYPE = "sensor_behaviour"

    fun encode(targetId: String, behaviour: SensorBehaviour): JSONObject = JSONObject().apply {
        put("id", targetId)
        put("type", TYPE)
        put("rev", behaviour.revision)
        put("tilt", behaviour.tiltAlert)
        put("vib", behaviour.vibrationAlert)
        put("noise", behaviour.noiseAlert)
        put("lift", behaviour.liftAlert)
        put("tiltSens", behaviour.tiltSensitivity.toDouble())
        put("vibSens", behaviour.vibrationSensitivity.toDouble())
        put("noiseSens", behaviour.noiseSensitivity.toDouble())
        put("light", behaviour.lightAlert)
        put("lightSens", behaviour.lightSensitivity.toDouble())
        put("sit", behaviour.sitAlert)
        put("mic", behaviour.useMicrophone) // ISSUE-NOV25.9-O140
        // The active seat placement (ISSUE-NOV26.0-O163).
        put("placeId", behaviour.placement.id)
        put("placeName", behaviour.placement.name)
        put("placeType", behaviour.placement.type.name)
        // The relay traffic meter's plan (ISSUE-NOV27.1-O166).
        put("trafLimitMb", behaviour.trafficPlan.limitMb)
        put("trafResetDay", behaviour.trafficPlan.resetDay)
        put("trafWarn", behaviour.trafficPlan.warnPercent)
        put("trafAlarm", behaviour.trafficPlan.alarmPercent)
    }

    /** Returns null for another settings type or a malformed payload. */
    fun decode(data: JSONObject): SensorBehaviour? {
        if (data.optString("type") != TYPE) return null
        return try {
            SensorBehaviour(
                tiltAlert = data.getBoolean("tilt"),
                vibrationAlert = data.getBoolean("vib"),
                noiseAlert = data.getBoolean("noise"),
                liftAlert = data.getBoolean("lift"),
                tiltSensitivity = data.getDouble("tiltSens").toFloat(),
                vibrationSensitivity = data.getDouble("vibSens").toFloat(),
                noiseSensitivity = data.getDouble("noiseSens").toFloat(),
                // Absent from Monitors before Nov22.4 (ISSUE-NOV22.4-O130): light detection on, at the default limit.
                lightAlert = data.optBoolean("light", true),
                lightSensitivity = data.optDouble("lightSens", DEFAULT_LIGHT_SENSITIVITY.toDouble()).toFloat(),
                // Absent from Monitors before Nov25.23 (ISSUE-NOV25.22-O150): sit detection on.
                sitAlert = data.optBoolean("sit", true),
                // Absent from Monitors before Nov29.32 (ISSUE-NOV25.9-O140): the microphone is used.
                useMicrophone = data.optBoolean("mic", true),
                placement = decodePlacement(data),
                // Absent from Monitors before O166: the default plan.
                trafficPlan = TrafficPlan().let { d ->
                    TrafficPlan(
                        limitMb = data.optInt("trafLimitMb", d.limitMb),
                        resetDay = data.optInt("trafResetDay", d.resetDay),
                        warnPercent = data.optInt("trafWarn", d.warnPercent),
                        alarmPercent = data.optInt("trafAlarm", d.alarmPercent)
                    )
                },
                revision = data.getLong("rev")
            )
        } catch (e: Exception) {
            Timber.e(e, "Failed to parse sensor_behaviour settings_relay")
            null
        }
    }

    /** Absent from Monitors before Nov26.4 (ISSUE-NOV26.0-O163), or a type this Sensor does not know: the default chair. */
    private fun decodePlacement(data: JSONObject): SeatPlacement {
        if (!data.has("placeId")) return DEFAULT_SEAT_PLACEMENT
        val type = SeatType.entries.firstOrNull { it.name == data.optString("placeType") } ?: return DEFAULT_SEAT_PLACEMENT
        val name = data.optString("placeName").takeIf { it.isNotBlank() } ?: type.label
        return SeatPlacement(id = data.getLong("placeId"), name = name, type = type)
    }
}
