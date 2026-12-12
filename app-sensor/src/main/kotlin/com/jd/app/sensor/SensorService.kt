package com.jd.app.sensor

import android.Manifest
import android.app.ActivityManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.location.GnssStatusCompat
import androidx.core.location.LocationManagerCompat
import com.google.android.gms.location.*
import com.jd.core.network.SignalingClient
import com.jd.core.network.peerDeliveries
import com.jd.core.network.relayDeliveries
import com.jd.core.shared.*
import java.util.Locale
import com.jd.core.ui.FIX_CURRENT_MS
import com.jd.core.ui.getAppVersionName
import com.jd.core.ui.readPhoneState
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import javax.inject.Inject
import java.io.File
import kotlin.math.max

/**
 * SensorService: Ultimate Hardened Version.
 * Refactored for Revol30.1: Robust API 34 compliance and periodic trace confirmation.
 * Updated Nov1.7: Fixed API 34 Permission Regression and suppressed StackLog leaks (R-ID 10/86).
 * Remediation: Deferred sensitive registrations to post-permission verification.
 * Iteration 4: Removed redundant Network Callback registration to achieve absolute StackLog silence.
 */
@AndroidEntryPoint
class SensorService : Service(), SensorEventListener {

    @Inject lateinit var orchestrator: TickOrchestrator
    @Inject lateinit var signalingClient: SignalingClient
    @Inject lateinit var identityManager: com.jd.core.network.ForensicIdentityManager
    @Inject lateinit var sensorDataStore: SensorDataStore
    @Inject lateinit var fixStore: SensorFixStore
    @Inject lateinit var serviceStatus: SensorServiceStatus
    @Inject lateinit var eventLog: EventLog
    @Inject lateinit var infoSource: SensorInfoSource
    @Inject lateinit var graphHistory: GraphHistory
    @Inject lateinit var secondHistory: SecondHistory
    private lateinit var forensicBuffer: ForensicBuffer
    private lateinit var sensorManager: SensorManager
    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private lateinit var powerManager: PowerManager
    
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var wakeLock: PowerManager.WakeLock? = null
    private var isMuzzled = false
    private var isInitialized = false
    private val movementCheck = MovementCheck()
    private var isReportingNoFix = false // Sensing loop only; logs each change between a current fix and NO_FIX.

    // Raw IMU caches, written on the motion sensor thread.
    private var lastAccel = DoubleArray(3)
    private var lastGravity = DoubleArray(3)
    // Tilt, lift (ISSUE-NOV5.2-O11 Group 5), and vibration (Group 7) of the resting tracker; its gravity estimate also
    // replaces the gravity sensor that phones like the A15 lack, whose vibration value was always 0 before Nov9.0.
    // Sit checks with a force but no sign go to logcat only, for tuning on the phone (ISSUE-NOV25.22-O150).
    // A sitting period's confirmation and end are INFO events, no alarm (ISSUE-NOV25.23-O155).
    private val motionSentinel = MotionSentinel(
        onNote = { SystemLogger.i("Motion", it) }, onSitPeriod = ::onSitPeriodEvent, onWindow = ::onStillnessWindow
    ).apply { isSitDecided = ::isSeatDecoderInCharge }
    // The sit alarm: the seat decoder's while it knows the seat, the fixed rules' otherwise (ISSUE-DEC1.6-O188).
    private val seatAlarm = SeatAlarmJudge()
    private val seatedRows = SeatedRows() // The sitting period on the rows, its end with its length (ISSUE-NOV29.4-O173).
    // The phone's own ringing shakes it like a knock (ISSUE-NOV9.2-O62): vibration alerts pause while it rings.
    private var ownVibrationWatch: OwnVibrationWatch? = null
    private var motionThread: HandlerThread? = null
    private var hasGravitySensor = false
    @Volatile private var hasBarometer = false // Written on the main thread, read with the sit examples.
    private var publishedMotionArmed: Boolean? = null // Motion sensor thread only.
    private var publishedVibrationArmed: Boolean? = null // Motion sensor thread only.
    
    // Adaptive Sampling & Throttling State
    private var currentIntervalMs = 1000L
    @Volatile private var lastAlarmElapsedMs: Long? = null // Monotonic; starts the alarm window (ISSUE-NOV22.8-O136).
    private val sequenceIdCounter = java.util.concurrent.atomic.AtomicLong(0L)
    private var initJob: Job? = null
    
    private var lastBatteryLevel: Int? = null // Null when not known, as in the rows (SIMP-NOV17.7-S1).
    private var lastIsCharging = false
    private var lastIsPluggedIn = false // A charger is connected, even if the battery is held (ISSUE-NOV17.15-O114).
    private var lastTempCelsius: Float? = null
    // The Monitor user's Home Points, enforced here so the Monitor does no per-fix work (ISSUE-NOV8.13-O51).
    @Volatile private var geofence = GeofenceConfig() // Written by the geofence collector, read by the sensing loop.
    private var geofenceState = SentinelLogic.GeofenceState.UNKNOWN // Sensing loop only.
    @Volatile private var geofenceChanged = false
    private val homeBreach = HomeBreach() // Sensing loop only (ISSUE-DEC2.11-O194).
    // Noise, light, tilt, lift and vibration found on their own threads, and the loop's geofence and movement findings,
    // each sent by a sensing tick with the current position, one per tick (SIMP-NOV8.103-S1).
    private val pendingAlarms = PendingAlarms()
    // One alert per kind a minute, after each detector's own debouncing (ISSUE-NOV17.10-O111).
    private val alertCoolDown = AlertCoolDown()
    // Alerts the cool-down held back since the last row, sent as tamper evidence (ISSUE-NOV25.9-O140).
    private val heldBackAlerts = java.util.concurrent.atomic.AtomicInteger(0)
    // The Monitor's switches and limits (ISSUE-NOV10.8-O83): written by the behaviour collector, read on the sensor threads.
    @Volatile private var sensorBehaviour = SensorBehaviour()
    // False until the stored behaviour is read, so a start does not open a microphone the Monitor does not use (ISSUE-NOV15.2-O97).
    @Volatile private var isBehaviourRead = false
    // What the Monitor is told about this phone's setup (ISSUE-NOV10.8-O83 part 2); null until first read.
    private val setupReport = MutableStateFlow<SensorSetupReport?>(null)
    // Main thread only: what the last start command obtained; the noise switch can change after it.
    private var hasForegroundStart = false
    private var isLocationRefused = false
    private var hasMicrophoneType = false
    private var hasCameraType = false
    private val acousticMonitor = AcousticMonitor(
        onAlert = { level, floor -> onAcousticAlert(level, floor) },
        onState = { serviceStatus.setMicrophone(it) }
    )

    // For the Info screens and the rows (ISSUE-NOV10.8-O84 part 2); written on their own threads, read anywhere.
    @Volatile private var satellites: List<SatelliteReading> = emptyList()
    private var isGnssRegistered = false // Main thread only.
    // The jamming check (ISSUE-DEC1.2-O184): the cellular level, and the watch fed on the sensing loop only.
    private val cellSignalWatch by lazy { CellSignalWatch(this) }
    private val jammingWatch = JammingWatch()
    // The light detection (ISSUE-NOV22.4-O130), created with the sensor manager; it runs while light detection is on.
    private lateinit var lightMonitor: LightMonitor
    @Volatile private var selfId = ""
    @Volatile private var isMonitorOnline = false
    @Volatile private var relayTraffic = com.jd.core.shared.RelayTrafficMonth() // ISSUE-NOV27.1-O166
    @Volatile private var isRelayConnected = false
    private val rowPacing = UnwatchedRowPacing() // SIMP-NOV22.8-S1
    private val monitorViewers = MonitorViewers() // SIMP-NOV22.8-S2
    private var wasWatched: Boolean? = null // Sensing loop only.

    // The minute's peaks for the Graphs (ISSUE-NOV10.8-O84 part 3): offered on the motion sensor thread, taken each minute.
    private val vibrationPeaks = PeakTracker()
    private val tiltPeaks = PeakTracker()
    private val sitGraph = SitGraphTracker() // ISSUE-NOV30.1-O180: the Graphs' Sitting panel.
    private val homeDistances = HomeDistanceTracker() // ISSUE-NOV30.1-O180: the Graphs' Distance from home points.
    private val seatGraph = SeatGraphTracker() // ISSUE-DEC1.6-O188: the seat decoder's strip in the Sitting panel.

    private val gnssCallback = object : GnssStatusCompat.Callback() {
        override fun onSatelliteStatusChanged(status: GnssStatusCompat) {
            satellites = (0 until status.satelliteCount).map { i ->
                SatelliteReading(status.getSvid(i), status.getConstellationType(i), status.getCn0DbHz(i), status.usedInFix(i))
            }
            // The GPS LED means satellites (Nov19.5): the same count the rows carry as `sats`.
            if (com.jd.core.ui.isSatelliteFix(satellites.count { it.usedInFix })) fixStore.markSatelliteFix(System.currentTimeMillis())
        }

        override fun onStopped() {
            satellites = emptyList()
        }
    }

    private val locationCallback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            result.lastLocation?.let { location ->
                fixStore.publish(location)
                refreshSamplingRate()
            }
        }
    }

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            parseBatteryIntent(intent)
        }
    }

    // The stop's last word, sent once: a shutdown's word is not followed by onDestroy's (ISSUE-NOV22.10-O137).
    @Volatile private var stopWord: SilenceCause? = null

    private val lastWordReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val cause = lastWordFor(intent, isOnMobileData(), lastBatteryLevel, lastIsPluggedIn) ?: return
            eventLog.record(EventLevel.WARNING, "Going silent: ${cause.wire}")
            if (intent.action == Intent.ACTION_SHUTDOWN) sayStopWord(cause) else signalingClient.sendLastWord(cause)
        }
    }

    // Demonstration recording from the PC over adb (ISSUE-DEC1.6-O188); only the shell holds DUMP.
    private val featureBuffer = FeatureBuffer()
    private val demoRecorder by lazy {
        DemoRecorder(
            featureBuffer,
            File(getExternalFilesDir(null) ?: filesDir, "recordings"),
            mapOf("model" to Build.MODEL, "version" to getAppVersionName(this))
        )
    }

    private val demoReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val now = System.currentTimeMillis()
            val seat = intent.getStringExtra(DEMO_EXTRA_SEAT)
            val result = when (intent.getStringExtra(DEMO_EXTRA_COMMAND)) {
                "start" -> { demoRecorder.start(now); "started" }
                "save" -> demoRecorder.save(intent.getStringExtra(DEMO_EXTRA_NAME).orEmpty(), now)
                    ?.let { "saved ${it.absolutePath}" } ?: "error: invalid name or nothing recorded"
                "model" -> parseSeat(seat)?.let { loadSeatModel(it.state) } ?: "error: seat must be empty, occupied or unknown"
                "seat" -> setLiveSeat(seat)
                "unload" -> unloadSeatModel()
                SeatRetraining.RETRAIN -> { retrainSeatModel(); "retraining; the answer comes as a Retrain event (logcat -s REV_SeatRetrain)" }
                SeatRetraining.UNDO -> seatModelCommands.undo()
                SeatRetraining.CLEAR -> clearSeatExamples()
                else -> "error: unknown command"
            }
            SystemLogger.i("DemoRecorder", result)
            resultData = result
        }
    }

    // The seat's live decoder (ISSUE-DEC1.6-O188): runs while a model pushed from the PC is loaded. Its own feature
    // rows, so a demonstration's start (which empties the recording buffer) does not disturb it.
    @Volatile private var liveSeat: LiveSeatDecoder? = null
    private var liveSeatJob: Job? = null // Under liveSeatLock.
    private val liveSeatLock = Any()
    private val liveSeatFeatures = FeatureBuffer(capacity = 1) { row ->
        positionWatch?.let { watch -> watch.onRow(row)?.let { onPositionChange(it, watch.limitDegrees) } }
        liveSeat?.onRow(row)
        seatTeacher.onRow(row).forEach(::onTaught)
        backgroundCollector.onRow(row, System.currentTimeMillis(), seatBackgroundState())?.let { minute ->
            serviceScope.launch(Dispatchers.IO) { backgroundLog.add(minute) }
        }
    }
    // The seat's calm per minute, with or without a model (ISSUE-DEC9.7-O227): evidence for a calm reference by hour.
    private val backgroundCollector = BackgroundCollector()
    private val backgroundLog by lazy { BackgroundLog(File(File(getExternalFilesDir(null) ?: filesDir, "models"), BackgroundLog.FILE_NAME)) }

    private fun seatBackgroundState(): String =
        liveSeat?.let { decoder -> if (decoder.paused) "moved" else LiveSpan.seatText(decoder.occupied) } ?: "none"
    // Teach mode (ISSUE-DEC1.6-O188): the Monitor's taps snapped to these rows, with or without a model; movements
    // judged against the decoder's tracked calm when a model runs (ISSUE-DEC9.7-O227).
    private val seatTeacher = SeatTeacher(calm = { liveSeat?.calm?.reference() })
    private val seatTeachStore by lazy { SeatTeachStore(File(File(getExternalFilesDir(null) ?: filesDir, "models"), SeatTeachStore.FILE_NAME)) }
    // The loaded model's recorded position, for the seated tilt (ISSUE-DEC10.2-O228).
    @Volatile private var seatPosition: SeatPosition? = null
    private val seatedRestLock = Any()
    // Whether the phone still lies where the seat's examples were recorded; the live rows' tilt is measured from there.
    @Volatile private var positionWatch: PositionWatch? = null
    private val seatModelFile by lazy { File(File(getExternalFilesDir(null) ?: filesDir, "models"), SEAT_MODEL_FILE) }
    // Retraining (ISSUE-DEC1.6-O188): the takes pushed from the PC check a model trained with the taught examples.
    private val seatModelHistory by lazy { SeatModelHistory(seatModelFile, File(seatModelFile.parentFile, SeatRetraining.PREVIOUS_MODEL_FILE)) }
    private val seatTakesDir by lazy { File(seatModelFile.parentFile, SeatRetraining.TAKES_DIR) }
    private val seatModelCommands by lazy {
        SeatModelCommands(
            seatModelHistory, liveSeatLock,
            load = { loadSeatModel(liveSeat?.occupied).takeUnless { it.startsWith("model loaded") } },
            answer = { message ->
                SystemLogger.i("SeatRetrain", message)
                eventLog.record(EventLevel.INFO, message, SeatRetraining.KIND)
            }
        )
    }
    // The reported spans' rows, under their events' ids, for a correction from the Monitor; next to the model, so adb pulls it.
    private val seatSpans by lazy { SeatSpanStore(File(File(getExternalFilesDir(null) ?: filesDir, "models"), SeatSpanStore.FILE_NAME)) }
    // A Monitor's verdict on a span event becomes an example; a removal deletes a taught or judged one.
    private val seatVerdicts by lazy {
        SeatVerdictHandler(seatSpans, seatTeachStore, record = { message, kind -> eventLog.record(EventLevel.INFO, message, kind) })
    }

    private class SeatArgument(val state: Boolean?)

    /** null for a wrong word; an absent extra is an unknown state. */
    private fun parseSeat(text: String?): SeatArgument? = when (text?.lowercase()) {
        null, "", "unknown" -> SeatArgument(null)
        "empty" -> SeatArgument(false)
        "occupied" -> SeatArgument(true)
        else -> null
    }

    private fun loadSeatModel(state: Boolean?): String = synchronized(liveSeatLock) {
        val file = seatModelFile
        val model: SeatModel
        val position: SeatPosition?
        try {
            if (!file.isFile) return "error: no model at ${file.absolutePath}"
            val text = file.readText(Charsets.UTF_8)
            model = SeatModelFile.decode(text)
            position = SeatModelFile.decodePosition(text)
        } catch (e: Exception) {
            return "error: ${e.message}"
        }
        val decoder = LiveSeatDecoder(model, state)
        liveSeatJob?.cancel()
        // Without a recorded position the tilt is measured from the next row: a move from where the phone lies now.
        liveSeatFeatures.clear()
        position?.let { liveSeatFeatures.setReference(it.gravity) }
        val watch = PositionWatch.forModel(position, seatPosition, positionWatch)
        // A phone already moved stays paused under the new model, without a second report (ISSUE-DEC9.6-O223).
        if (watch.moved) decoder.pause()
        positionWatch = watch
        liveSeat = decoder
        seatPosition = position
        serviceScope.launch(Dispatchers.IO) { refreshSeatedRest() }
        liveSeatJob = serviceScope.launch(Dispatchers.IO) {
            while (isActive) {
                delay(LIVE_SEAT_STEP_MS)
                seatGraph.observe(SeatGraphState.of(decoder.paused, decoder.occupied), System.currentTimeMillis() - decoder.lagMs)
                try {
                    val spans = decoder.step()
                    spans.forEach { span ->
                        SystemLogger.i("SeatLive", span.describe(decoder.newestRowMs ?: span.endMs))
                        reportSeatSpan(span)
                    }
                    val nowMs = decoder.newestRowMs ?: SystemClock.elapsedRealtime()
                    val inCharge = !decoder.paused && decoder.occupied != null
                    applySeatAlarm(seatAlarm.onStep(spans, decoder.provisional, nowMs, inCharge, motionSentinel.isSeated))
                } catch (e: Exception) {
                    SystemLogger.e("SeatLive", "decoding failed: ${e.message}")
                }
            }
        }
        val where = position?.let { String.format(Locale.US, "position recorded, limit %.1f deg", it.limitDegrees) }
            ?: "no recorded position, moves from here watched"
        "model loaded: ${model.labels.keys.joinToString(",")}; seat ${LiveSpan.seatText(state)}; $where".also { SystemLogger.i("SeatLive", it) }
    }

    /**
     * A labelled span becomes a Sensor event the Monitors receive, dated when it started, and its rows are kept under
     * the event's id; an unknown span is only logged. Sensor times are on the elapsed-realtime clock.
     */
    private fun reportSeatSpan(span: LiveSpan) {
        val label = span.label ?: return
        val wallStartMs = span.startMs + System.currentTimeMillis() - SystemClock.elapsedRealtime()
        val id = eventLog.record(SeatSpanEvent.level(label), SeatSpanEvent.message(span), seatSpanKind(label), atMs = wallStartMs)
        seatSpans.add(StoredSeatSpan(id, wallStartMs, label, span.startMs, span.endMs, span.meanLogRatio, span.occupiedAfter, span.rows, span.decoderRun))
        seatTeacher.onSpan(label, span.startMs, span.endMs)
        seatGraph.onSpan(label, wallStartMs)
    }

    /** Each word of a Monitor's teach page: a tap waits in the teacher for the rows after it; open or closed holds the alerts. */
    private fun setupSeatTeaching() {
        signalingClient.seatTeachFlow
            .onEach { request ->
                val nowMs = SystemClock.elapsedRealtime()
                val label = seatTeacher.onRequest(request, nowMs)
                if (seatTeacher.takeHoldCapped(nowMs)) eventLog.record(EventLevel.WARNING, SeatTeach.HOLD_CAPPED_EVENT)
                when (request.command) {
                    SeatRetraining.RETRAIN -> retrainSeatModel()
                    SeatRetraining.UNDO -> serviceScope.launch(Dispatchers.IO) { seatModelCommands.undo() }
                    SeatRetraining.CLEAR -> serviceScope.launch(Dispatchers.IO) { clearSeatExamples() }
                }
                SystemLogger.i("SeatTeach", when {
                    request.command != null -> "command ${request.command}, placement ${request.placementId}"
                    label != null -> "tap ${label.name} ${request.sentMs - request.tapMs} ms before sending, placement ${request.placementId}"
                    request.label != null -> "tap of an unknown label ${request.label} skipped"
                    else -> if (request.teaching) "teach page open" else "teach page closed"
                })
            }
            .launchIn(serviceScope)
    }

    /** Each verdict or removal from a Monitor's Events list or teach page, answered as an event. */
    private fun setupSeatVerdicts() {
        signalingClient.seatVerdictFlow
            .onEach { request ->
                serviceScope.launch(Dispatchers.IO) {
                    try {
                        SystemLogger.i("SeatVerdict", seatVerdicts.handle(request, liveSeat))
                        refreshSeatedRest()
                    } catch (e: Exception) {
                        SystemLogger.e("SeatVerdict", "verdict on ${request.eventId} failed: ${e.message}")
                    }
                }
            }
            .launchIn(serviceScope)
    }

    /**
     * A settled tap (sensor thread): the decoder takes the state it implies, the answer goes to the Monitors as an
     * event dated at the tap, and the example is kept under the event's id.
     */
    private fun onTaught(example: TaughtExample) {
        serviceScope.launch(Dispatchers.IO) {
            val seatSet = liveSeat?.teach(example.label, example.endMs)
            val wallMs = example.tapMs + System.currentTimeMillis() - SystemClock.elapsedRealtime()
            val message = SeatTeachEvent.message(example, seatSet)
            SystemLogger.i("SeatTeach", message)
            val id = eventLog.record(EventLevel.INFO, message, SeatTeach.kind(example.label), atMs = wallMs)
            seatTeachStore.add(id, wallMs, example)
            refreshSeatedRest()
        }
    }

    /**
     * The seat's examples fit only the position they were recorded in: a phone moved away pauses the decoder (its
     * state unknown) and tells the Monitors through the event log; back in place, it decodes again.
     */
    private fun onPositionChange(change: PositionWatch.Change, limitDegrees: Double) {
        SystemLogger.w("SeatLive", change.describe(limitDegrees))
        if (liveSeat?.follow(change) != true) return
        if (change.moved) eventLog.record(EventLevel.WARNING, "$PHONE_MOVED_EVENT; put it back or record the seat again")
        else eventLog.record(EventLevel.INFO, PHONE_BACK_EVENT)
    }

    private fun setLiveSeat(text: String?): String {
        val decoder = liveSeat ?: return "error: no model loaded"
        if (text == null) return "seat ${LiveSpan.seatText(decoder.occupied)}${if (decoder.paused) "; phone moved, decoding paused: put it back or re-record the seat" else ""}"
        val seat = parseSeat(text) ?: return "error: seat must be empty, occupied or unknown"
        decoder.setOccupied(seat.state)
        return "seat ${LiveSpan.seatText(seat.state)}".also { SystemLogger.i("SeatLive", "set by the PC: $it") }
    }

    /**
     * Trains on the pushed takes plus the taught examples in the background; the new model replaces the one in use
     * (kept for undo) only if it finds the takes' seat changes at least as well. The answer is an event to the Monitors.
     */
    private fun retrainSeatModel() {
        serviceScope.launch(Dispatchers.Default) {
            seatModelCommands.retrain {
                val examples = seatTeachStore.all().map { (id, _, example) -> id to example }
                SeatRetraining.retrain(SeatRetraining.loadTakes(seatTakesDir), examples, seatModelHistory.currentText())
            }
        }
    }

    /** Stops the decoder and deletes the model and the one before it, so neither a restart nor an undo brings one back. */
    private fun unloadSeatModel(): String = synchronized(liveSeatLock) {
        liveSeatJob?.cancel()
        liveSeatJob = null
        liveSeat = null
        applySeatAlarm(seatAlarm.release())
        positionWatch = null
        seatPosition = null
        seatModelHistory.deleteAll()
        serviceScope.launch(Dispatchers.IO) { refreshSeatedRest() }
        "model unloaded".also { SystemLogger.i("SeatLive", it) }
    }

    /**
     * Deletes every taught and judged example (ISSUE-DEC9.6-O221), answered as an event the Monitors read as the end of
     * each earlier example. Reads and writes files: not on the main thread.
     */
    private fun clearSeatExamples(): String {
        val message = SeatVerdict.clearedMessage(seatTeachStore.clear())
        eventLog.record(EventLevel.INFO, message, SeatVerdict.CLEARED_KIND)
        SystemLogger.i("SeatTeach", message)
        refreshSeatedRest()
        return message
    }

    /** A model left on the phone runs again after a restart, the seat's state unknown until a label tells it. */
    private fun setupLiveSeat() {
        serviceScope.launch(Dispatchers.IO) {
            if (seatModelFile.isFile) loadSeatModel(null) else refreshSeatedRest()
        }
    }

    /**
     * The seated tilt judged by the seat (ISSUE-DEC10.2-O228): its model's position and its taught or judged examples.
     * Reads the examples' file: not on the main thread. Each change of either calls it again.
     */
    private fun refreshSeatedRest() = synchronized(seatedRestLock) {
        val examples = try {
            seatTeachStore.all().map { it.third }
        } catch (e: Exception) {
            SystemLogger.e("SeatTeach", "seated tilt: examples not read: ${e.message}")
            emptyList()
        }
        val rest = SeatedRest.of(seatPosition, examples)
        motionSentinel.seatedRest = rest
        SystemLogger.i("SeatTeach", "seated tilt: ${rest.describe()}")
    }

    private fun sayStopWord(cause: SilenceCause) {
        if (stopWord != null) return
        stopWord = cause
        signalingClient.sendLastWord(cause)
    }

    private fun isOnMobileData(): Boolean {
        val connectivity = getSystemService(ConnectivityManager::class.java) ?: return false
        return connectivity.getNetworkCapabilities(connectivity.activeNetwork)
            ?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
    }

    private fun parseBatteryIntent(intent: Intent) {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        lastBatteryLevel = if (level >= 0 && scale > 0) level * 100 / scale else null
        
        val power = batteryPower(
            status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1),
            plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        )
        lastIsCharging = power.isCharging
        lastIsPluggedIn = power.isPluggedIn
                         
        val tempTenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
        lastTempCelsius = if (tempTenths != Int.MIN_VALUE) tempTenths / 10.0f else null
        
        refreshSamplingRate()
    }

    private val thermalListener = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        PowerManager.OnThermalStatusChangedListener { status ->
            eventLog.record(EventLevel.DETAIL, "Thermal status changed: $status")
            refreshSamplingRate()
        }
    } else null

    override fun onCreate() {
        super.onCreate()
        SystemLogger.i("SensorService", "onCreate called. Version: ${getAppVersionName(this)}")
        
        val protectedContext = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            createDeviceProtectedStorageContext()
        } else this
        
        forensicBuffer = ForensicBuffer(protectedContext.filesDir) // 10 000 rows (SIMP-NOV25.19-S1)
        
        initJob = serviceScope.launch(Dispatchers.IO) {
            try {
                forensicBuffer.initialize()
                // A reinstalled Sensor starts above its old numbers (ISSUE-NOV5.2-O16, ISSUE-NOV10.8-O80).
                sequenceIdCounter.set(
                    startSequence(forensicBuffer.nextSequenceId(), sensorDataStore.sequenceFloor.first(), System.currentTimeMillis())
                )
                serviceStatus.setNextSequence(sequenceIdCounter.get())
                homeBreach.restore(sensorDataStore.homeBreached.first()) // Before the first fix (ISSUE-DEC2.11-O194).
                SystemLogger.i("SensorService", "ForensicBuffer initialized asynchronously. Next seq: ${sequenceIdCounter.get()}")
            } catch (e: Exception) {
                SystemLogger.e("SensorService", "Async ForensicBuffer initialization failed: ${e.message}")
            }
        }
        
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        lightMonitor = LightMonitor(sensorManager, CameraLightMeter(this)) { lux, referenceLux, saturated -> queueAlert(LIGHT_ALERT_STATUS, lightAlertText(lux, referenceLux, saturated)) }
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
        powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
    }

    private fun initializeServiceComponents() {
        if (isInitialized) return
        
        SystemLogger.i("SensorService", "Initializing hardware components post-permission verification.")
        
        registerBatteryReceiver()
        registerLastWordReceiver()
        registerDemoReceiver()
        registerThermalListener()
        acquireWakeLock()
        setupBackfillListener()
        setupGeofenceListener()
        setupSensorBehaviourListener()
        setupSequenceFloor()
        setupSetupReporting()
        setupEventReporting()
        setupInfoAnswering()
        setupRelayTraffic()
        setupSeatTeaching()
        setupSeatVerdicts()
        setupGraphs()
        setupLiveSeat()
        registerSensors()
        startLocationUpdates()
        cellSignalWatch.start()
        connectSignaling()
        infoSource.register(::buildInfo)
        
        isInitialized = true
        val bootTimeMs = System.currentTimeMillis() - android.os.SystemClock.elapsedRealtime()
        eventLog.recordFrom { events -> unrecordedStopEvent(events, bootTimeMs, ::processExits) }
        eventLog.record(EventLevel.INFO, serviceStartedMessage(getAppVersionName(this)), kind = SERVICE_STARTED_KIND)
        val startMs = try { android.os.SystemClock.elapsedRealtime() } catch (_: Throwable) { System.currentTimeMillis() }
        serviceStatus.markRunning(startMs)
    }

    private fun connectSignaling() {
        serviceScope.launch {
            // A Sensor started at boot, before its first screen, still connects as `T` (ISSUE-NOV8.101-O59).
            identityManager.ensureIdentityGenerated(ForensicIdentity.PREFIX_SENSOR)
            combine(identityManager.selfId, sensorDataStore.relayUrl) { selfId, rawUrl ->
                val url = RelayConfig.resolve(rawUrl)
                selfId to url
            }.collect { (selfId, url) ->
                this@SensorService.selfId = selfId
                SystemLogger.i("SensorService", "Connecting to relay $url as $selfId")
                signalingClient.connect(
                    url = url,
                    deviceId = selfId,
                    secret = selfId
                )
            }
        }
    }

    private fun registerBatteryReceiver() {
        try {
            val sticky = registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            if (sticky != null) {
                parseBatteryIntent(sticky)
            }
        } catch (e: Exception) {
            SystemLogger.e("SensorService", "Failed to register battery receiver: ${e.message}")
        }
    }

    private fun registerLastWordReceiver() {
        try {
            val filter = IntentFilter().apply { LAST_WORD_ACTIONS.forEach(::addAction) }
            // System broadcasts reach an unexported receiver too; other apps cannot fake them.
            ContextCompat.registerReceiver(this, lastWordReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        } catch (e: Exception) {
            SystemLogger.e("SensorService", "Failed to register the last-word receiver: ${e.message}")
        }
    }

    private fun registerDemoReceiver() {
        try {
            ContextCompat.registerReceiver(
                this, demoReceiver, IntentFilter(DEMO_ACTION), Manifest.permission.DUMP, null, ContextCompat.RECEIVER_EXPORTED
            )
        } catch (e: Exception) {
            SystemLogger.e("SensorService", "Failed to register the demo receiver: ${e.message}")
        }
    }

    private fun registerThermalListener() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            thermalListener?.let { powerManager.addThermalStatusListener(it) }
        }
    }

    private fun setupBackfillListener() {
        signalingClient.backfillRequestFlow
            .onEach { request ->
                initJob?.join()
                SystemLogger.i("Backfill", "Received request for range ${request.startSequenceId} to ${request.endSequenceId}")
                val updates = forensicBuffer.readRange(request.startSequenceId, request.endSequenceId)
                val sent = signalingClient.sendBackfill(request.requestId, updates)
                if (!sent) {
                    SystemLogger.w("Backfill", "Send failed for ${request.requestId}. Remaining chunks dropped; the Monitor will ask again.")
                }
            }
            .launchIn(serviceScope)
    }

    /** Stores each geofence the Monitor sends, and enforces the stored one, also after a restart while offline. */
    private fun setupGeofenceListener() {
        signalingClient.geofenceFlow
            .onEach { config ->
                val kept = sensorDataStore.saveGeofence(config)
                val stored = kept === config
                SystemLogger.i("Geofence", "Received ${config.points.size} home points, radius ${config.radiusMeters} m, rev ${config.revision} (stored: $stored)")
                // One shared set (ISSUE-NOV22.7-O134): a Monitor that sent an older set gets the one in force back.
                if (kept.supersedes(config)) {
                    val sent = signalingClient.shareGeofence(kept)
                    SystemLogger.i("Geofence", "Rev ${config.revision} is older than rev ${kept.revision} in force: sent back to the Monitors: $sent")
                }
                // A detail, still sent to the Monitors (ISSUE-NOV23.4-O139).
                if (stored) eventLog.record(
                    EventLevel.DETAIL,
                    "$HOME_POINTS_RECEIVED: ${config.points.size}, radius ${config.radiusMeters.toInt()} m",
                    kind = HOME_POINTS_RECEIVED_KIND
                )
            }
            .launchIn(serviceScope)
        sensorDataStore.geofence
            .onEach { config ->
                geofence = config
                geofenceChanged = true // The sensing loop restarts the state from the next fix, without a transition.
            }
            .launchIn(serviceScope)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_SERVICE) {
            SystemLogger.i("SensorService", "Stop action received via intent. Stopping service...")
            sayStopWord(SilenceCause.OWNER_STOP) // The owner's STOP raises no alarm on the Monitor (ISSUE-NOV22.10-O137).
            stopSelf()
            return START_NOT_STICKY
        }

        SystemLogger.i("SensorService", "onStartCommand received. Handling FGS activation...")
        if (intent?.action == ACTION_RESTORE_ACCESS) {
            // A notification tap lets a background-started service take location and microphone (ISSUE-NOV8.103-O60).
            SystemLogger.i("SensorService", "Restart notification tapped: taking location and microphone")
        }
        
        if (hasRequiredSensorPermissions(this)) {
            val start = startForegroundServiceInternal()
            if (start == null) {
                SystemLogger.e("SensorService", "No foreground service type allowed. Self-stopping.")
                stopSelf()
                return START_NOT_STICKY
            }
            initializeServiceComponents()
            applyForegroundStart(start)
            
            if (!isMuzzled) {
                startSensingLoop()
                startWatchdog()
            }
        } else {
            SystemLogger.e("SensorService", "Critical permissions missing for FGS. Self-stopping.")
            stopSelf()
        }
        
        return START_STICKY
    }

    /**
     * Applies what this start command obtained. Every start command re-checks, so opening the app or tapping the
     * restart notification restores what a background start was refused; a start command that is still refused posts the
     * notification again, so a tap that did not help leaves it in place (ISSUE-NOV8.103-O60).
     */
    private fun applyForegroundStart(start: ForegroundStart) {
        // Requested again once location is regained, so the updates resume at once.
        if (start.hasLocation && serviceStatus.refusedAccess.value.location) startLocationUpdates()
        if (!start.hasLocation) eventLog.record(EventLevel.WARNING, "Started in the background without location: tracking resumes after a notification tap or opening the Sensor app")
        hasForegroundStart = true
        isLocationRefused = !start.hasLocation
        hasMicrophoneType = start.hasMicrophone
        hasCameraType = start.hasCamera
        lightMonitor.canUseCamera = start.hasCamera
        applyAccess()
    }

    /**
     * Main thread, after each start command and each change of the Monitor's `Use microphone` (ISSUE-NOV25.9-O140): the
     * microphone is refused only while it is used, so an unused microphone posts no tap-to-enable notification.
     */
    private fun applyAccess() {
        if (!hasForegroundStart || !isBehaviourRead) return // The first read of the stored behaviour applies it.
        val isNoiseOn = sensorBehaviour.useMicrophone
        val refused = RefusedAccess(
            location = isLocationRefused,
            microphone = isNoiseOn && !hasMicrophoneType && hasMicrophonePermission(),
            camera = lightMonitor.usesCameraCheck && !hasCameraType && hasCameraPermission()
        )
        serviceStatus.setRefusedAccess(refused)
        updateMicrophone(isNoiseOn, hasMicrophoneType)
        updateRestartNotification(refused)
    }

    /** Listens while the microphone is used and the foreground service holds the microphone type. */
    private fun updateMicrophone(isNoiseOn: Boolean, canUseMicrophone: Boolean) {
        when {
            !isNoiseOn -> {
                acousticMonitor.stop()
                serviceStatus.setMicrophone(MicrophoneState.TURNED_OFF)
            }
            canUseMicrophone -> acousticMonitor.start(this)
            !hasMicrophonePermission() -> {
                acousticMonitor.stop()
                serviceStatus.setMicrophone(MicrophoneState.NO_PERMISSION)
            }
            else -> {
                acousticMonitor.stop()
                serviceStatus.setMicrophone(MicrophoneState.NEEDS_APP_OPEN)
                SystemLogger.w("Acoustic", "Started in the background: Android allows the microphone only after a notification tap or opening the Sensor app")
            }
        }
    }

    /** "Tracking off" or "Noise detection off - tap to enable": the tap starts this service from a notification, which may take both. */
    private fun updateRestartNotification(refused: RefusedAccess) {
        val manager = getSystemService(NotificationManager::class.java)
        val title = restartNotificationTitle(refused) ?: return manager.cancel(RESTART_NOTIFICATION_ID)
        val restore = PendingIntent.getForegroundService(
            this, RESTART_NOTIFICATION_ID,
            Intent(this, SensorService::class.java).setAction(ACTION_RESTORE_ACCESS),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = NotificationCompat.Builder(this, SensorApp.WARNING_CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(
                when {
                    refused.location -> "Location and noise detection stopped when the phone restarted"
                    refused.microphone -> "The microphone stopped when the phone restarted"
                    else -> "The camera's light check stopped when the phone restarted"
                }
            )
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentIntent(restore)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        try {
            manager.notify(RESTART_NOTIFICATION_ID, notification)
        } catch (e: Exception) {
            SystemLogger.e("SensorService", "Restart notification failed: ${e.message}")
        }
    }

    private fun hasMicrophonePermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun hasCameraPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, OPTIONAL_CAMERA_PERMISSION) == PackageManager.PERMISSION_GRANTED

    private fun onAcousticAlert(levelDbfs: Double, referenceDbfs: Double) {
        queueAlert(ACOUSTIC_ALERT_STATUS, acousticAlertText(levelDbfs, referenceDbfs))
    }

    /** Every kind is sent, also one silent on the Monitor, which counts it as tamper evidence (ISSUE-NOV25.9-O140). */
    private fun queueAlert(status: String, logLine: String) {
        if (!alertCoolDown.tryPass(status, SystemClock.elapsedRealtime())) {
            heldBackAlerts.incrementAndGet()
            eventLog.record(EventLevel.DETAIL, "$logLine: not sent, the same kind alerted less than ${ALERT_COOL_DOWN_MS / 1000} s ago")
            return
        }
        pendingAlarms.add(PendingAlarms.Alarm(status, logLine))
        orchestrator.preemptLoop("sensing_loop") // Sent now, not after up to 10 s of a slow sampling interval.
    }

    /**
     * Stores each detection setting the Monitor sends, and applies the stored one, also after a restart while offline
     * (ISSUE-NOV10.8-O83): the Monitor's sliders set the tilt angle, the vibration limit and the noise jump; every kind
     * is detected, and only the microphone has a switch of its own (ISSUE-NOV25.9-O140).
     */
    /**
     * A settings file imported while the service runs raises the sequence numbering at once (ISSUE-NOV10.8-O80,
     * ISSUE-NOV5.2-O16). Before the buffer's first number is read the start-up sets the counter, also from the floor.
     */
    private fun setupSequenceFloor() {
        sensorDataStore.sequenceFloor
            .distinctUntilChanged()
            .onEach { floor ->
                initJob?.join()
                if (floor > sequenceIdCounter.get()) {
                    sequenceIdCounter.accumulateAndGet(floor, ::maxOf)
                    serviceStatus.setNextSequence(sequenceIdCounter.get())
                    eventLog.record(EventLevel.INFO, "Sequence numbering continues at $floor (imported settings)")
                }
            }
            .launchIn(serviceScope)
    }

    private fun setupSensorBehaviourListener() {
        signalingClient.sensorBehaviourFlow
            .onEach { behaviour ->
                val stored = sensorDataStore.saveSensorBehaviour(behaviour)
                SystemLogger.i("SensorBehaviour", "Received rev ${behaviour.revision} (stored: $stored)")
                // A revision not stored comes from a Monitor that came online and sent what it holds: it gets the setup
                // report, also when another Monitor was already there. A stored one changes the report, which sends it.
                if (!stored) setupReport.value?.let { sendSetupReport(it) }
                // Every Monitor sends its settings when it comes online; one that joins while another Monitor keeps the
                // room's online status unchanged would otherwise not get the events (ISSUE-NOV10.8-O84).
                sendEvents(eventLog.events.value.newestForPeer())
            }
            .launchIn(serviceScope)
        sensorDataStore.sensorBehaviour
            .onEach { behaviour ->
                val previous = sensorBehaviour
                val isFirstRead = !isBehaviourRead
                sensorBehaviour = behaviour
                isBehaviourRead = true
                motionSentinel.tiltThresholdDegrees = tiltThresholdForSensitivity(behaviour.tiltSensitivity)
                motionSentinel.vibrationThreshold = vibrationThresholdForSensitivity(behaviour.vibrationSensitivity)
                acousticMonitor.jumpDb = noiseJumpForSensitivity(behaviour.noiseSensitivity)
                lightMonitor.riseRatio = lightRatioForSensitivity(behaviour.lightSensitivity)
                // Logged when the settings change, not on every start with the stored ones (ISSUE-NOV18.9-O121).
                if (!isFirstRead && behaviour.revision != previous.revision) {
                    eventLog.record(EventLevel.INFO, "Detection settings applied (rev ${behaviour.revision}): ${sensorBehaviourLines(behaviour).joinToString("; ")}")
                }
                if (isFirstRead || behaviour.useMicrophone != previous.useMicrophone) withContext(Dispatchers.Main) { applyAccess() }
                // Light needs no permission: it always runs, from the first read of the stored behaviour (ISSUE-NOV25.9-O140).
                if (isFirstRead) {
                    lightMonitor.start()
                    if (!lightMonitor.hasSensor) SystemLogger.w("Light", "No light sensor: light detection cannot run")
                }
            }
            .launchIn(serviceScope)
    }

    /**
     * Tells the Monitor what this phone's setup lacks and which detection settings are applied (ISSUE-NOV10.8-O83
     * part 2, ISSUE-NOV15.2-O97): the report is sent each time a Monitor comes online, and each time it changes while
     * this phone is connected to the relay, also with no Monitor online: the relay pushes a changed report to a Monitor
     * frozen in the background (ISSUE-NOV10.8-O86). Android announces no change of a permission or an exemption, so the
     * setup is read again every [SETUP_STATUS_CHECK_MS].
     */
    private fun setupSetupReporting() {
        val items = sensorSetupItems()
        val missingItems = flow {
            while (true) {
                emit(readSensorSetupStatus(this@SensorService).missingItems(items))
                delay(SETUP_STATUS_CHECK_MS)
            }
        }
        combine(missingItems, serviceStatus.microphone, serviceStatus.refusedAccess, sensorDataStore.sensorBehaviour) { missing, microphone, refused, behaviour ->
            sensorSetupReport(missing, microphone, refused, behaviour.revision, hasLightSensor = lightMonitor.hasSensor)
        }
            .distinctUntilChanged()
            .onEach { setupReport.value = it }
            .launchIn(serviceScope)
        relayDeliveries(setupReport.filterNotNull(), signalingClient.isConnected, signalingClient.viewerStatusFlow)
            .onEach(::sendSetupReport)
            .launchIn(serviceScope)
        var previousReport: SensorSetupReport? = null
        setupReport.filterNotNull()
            .onEach { report ->
                setupChangeEvent(previousReport, report)?.let(::record)
                previousReport = report
            }
            .launchIn(serviceScope)
    }

    /**
     * Records the links to the relay and to the Monitors, and sends the newest events to the Monitors each time one comes
     * online and at each new event while one is (ISSUE-NOV10.8-O84).
     */
    private fun setupEventReporting() {
        signalingClient.isConnected.linkChanges().onEach { record(relayLinkEvent(it)) }.launchIn(serviceScope)
        signalingClient.viewerStatusFlow.linkChanges().onEach { record(monitorLinkEvent(it)) }.launchIn(serviceScope)
        signalingClient.viewerStatusFlow.onEach {
            if (!it) monitorViewers.onRoomEmpty()
            isMonitorOnline = it
        }.launchIn(serviceScope)
        signalingClient.monitorViewFlow.onEach { monitorViewers.onView(it.monitorId, it.isForeground, SystemClock.elapsedRealtime()) }.launchIn(serviceScope)
        signalingClient.isConnected.onEach { isRelayConnected = it }.launchIn(serviceScope)
        // Each Monitor once per run: two Monitors with open screens take turns as the one heard last (ISSUE-NOV22.7-O135).
        val heardMonitors = mutableSetOf<String>()
        signalingClient.monitorIdFlow.filterNotNull()
            .onEach { if (heardMonitors.add(it)) record(monitorHeardEvent(it)) }
            .launchIn(serviceScope)
        peerDeliveries(eventLog.events.map { it.newestForPeer() }.filter { it.events.isNotEmpty() }, signalingClient.viewerStatusFlow)
            .onEach(::sendEvents)
            .launchIn(serviceScope)
        // A Monitor that finds it missed events asks for all after the newest it has them up to (ISSUE-NOV15.4-O98 part 4).
        signalingClient.eventsRequestFlow
            .onEach { afterMs ->
                val chunks = eventLog.events.value.peerEventsAfter(afterMs)
                for (chunk in chunks) {
                    if (!signalingClient.sendSensorEvents(chunk.events, chunk.afterMs)) break
                }
                SystemLogger.i("SensorEvents", "Events request after $afterMs: ${chunks.sumOf { it.events.size }} events in ${chunks.size} messages")
            }
            .launchIn(serviceScope)
    }

    private suspend fun sendEvents(newest: PeerEvents) {
        if (newest.events.isEmpty()) return
        val sent = signalingClient.sendSensorEvents(newest.events, newest.afterMs)
        SystemLogger.i("SensorEvents", "${newest.events.size} newest events sent: $sent")
    }

    private fun record(event: LoggedEvent) = eventLog.record(event.level, event.message)

    /**
     * Sends this phone's Info to the Monitors every [SENSOR_INFO_SEND_INTERVAL_MS] for [SENSOR_INFO_ANSWER_WINDOW_MS] after
     * each request; an open Monitor Info screen asks again before the window ends (ISSUE-NOV10.8-O84 part 2). The
     * satellite list, most of the Info's size, goes with it only for [SENSOR_INFO_SATELLITE_WINDOW_MS] after a request
     * that asks for it, so one Monitor's open list is not ended by another Monitor's request (ISSUE-NOV15.5-O99 part 1).
     */
    private fun setupInfoAnswering() {
        serviceScope.launch {
            var satellitesUntilMs = 0L
            signalingClient.infoRequestFlow.collectLatest { wantsSatellites ->
                val requestedAtMs = SystemClock.elapsedRealtime()
                if (wantsSatellites) satellitesUntilMs = requestedAtMs + SENSOR_INFO_SATELLITE_WINDOW_MS
                val untilMs = requestedAtMs + SENSOR_INFO_ANSWER_WINDOW_MS
                while (SystemClock.elapsedRealtime() < untilMs) {
                    val info = buildInfo()
                    signalingClient.sendSensorInfo(if (SystemClock.elapsedRealtime() < satellitesUntilMs) info else info.withoutSatelliteList())
                    delay(SENSOR_INFO_SEND_INTERVAL_MS)
                }
            }
        }
    }

    /**
     * Counts each relay traffic report into the stored month and records the 70% and 90% crossings once a month as a
     * WARNING and an ALARM event (ISSUE-NOV27.1-O166).
     */
    private fun setupRelayTraffic() {
        sensorDataStore.relayTraffic.onEach { relayTraffic = it }.launchIn(serviceScope)
        signalingClient.relayTrafficFlow
            .onEach { report ->
                val step = sensorDataStore.countRelayTraffic(report, sensorBehaviour.trafficPlan, System.currentTimeMillis())
                step.crossed?.let { eventLog.record(it, step.month.summary()) }
            }
            .launchIn(serviceScope)
    }

    /** This phone's Info now, for its own Info screen and the Monitors' (ISSUE-NOV10.8-O84 part 2). Any thread. */
    private fun buildInfo(): SensorInfo {
        val nowMs = System.currentTimeMillis()
        val nowElapsedMs = SystemClock.elapsedRealtime()
        val startedElapsedMs = serviceStatus.startTimeMillis.value
        val motion = serviceStatus.motion.value
        val microphone = serviceStatus.microphone.value
        val fix = fixStore.location
        val home = geofence
        val hasAccelerometer = motion.isRunning
        val inView = satellites // one read, so the list and its summary agree
        val gnss = gnssSummary(inView)
        return SensorInfo(
            capturedAtMs = nowMs,
            sensorId = selfId,
            version = getAppVersionName(this),
            serviceStartedAtMs = if (startedElapsedMs > 0L) nowMs - (nowElapsedMs - startedElapsedMs) else 0L,
            motion = motionStatusText(motion, sensorBehaviour),
            isMotionArmed = motion.isArmed && motion.isVibrationArmed,
            microphone = microphoneStatusText(microphone),
            isMicrophoneFaulty = microphone.isNoiseDetectionOff,
            behaviourRevision = sensorBehaviour.revision,
            link = signalingClient.linkStats.value,
            isMonitorOnline = isMonitorOnline,
            lastMonitorId = signalingClient.monitorIdFlow.value,
            queuedRows = signalingClient.queuedRowCount(),
            // The fix's age from the monotonic clock, as the GPS time may differ from the phone's clock.
            fixTimeMs = fix?.let { nowMs - (SystemClock.elapsedRealtimeNanos() - it.elapsedRealtimeNanos) / 1_000_000L } ?: 0L,
            lat = fix?.latitude ?: 0.0,
            lng = fix?.longitude ?: 0.0,
            accuracyM = fix?.accuracy ?: 0f,
            speedMps = fix?.takeIf { it.hasSpeed() }?.speed,
            homeDistanceM = fix?.takeIf { home.isActive }?.let { loc ->
                home.points.minOf { SpatialMath.calculateDistance(loc.latitude, loc.longitude, it.lat, it.lng) }
            },
            homeRadiusM = home.takeIf { it.isActive }?.radiusMeters,
            satellites = inView,
            satellitesUsed = gnss.used,
            satellitesInView = gnss.inView,
            meanCn0DbHz = gnss.meanCn0DbHz,
            vibrationG = if (hasAccelerometer) (motionSentinel.vibration / STANDARD_GRAVITY).toFloat() else null,
            vibrationPeakG = if (hasAccelerometer) (motionSentinel.vibrationPeak / STANDARD_GRAVITY).toFloat() else null,
            vibrationLimitG = (motionSentinel.vibrationThreshold / STANDARD_GRAVITY).toFloat(),
            tiltDeg = motionSentinel.tiltDegrees?.toFloat(),
            tiltLimitDeg = motionSentinel.tiltThresholdDegrees.toFloat(),
            pressureHpa = motionSentinel.pressureHpa?.toFloat(),
            noiseDbfs = acousticMonitor.levelDbfs?.toFloat(),
            noiseFloorDbfs = acousticMonitor.floorDbfs?.toFloat(),
            lux = lightMonitor.lux?.toFloat(),
            lightFloorLux = lightMonitor.floorLux?.toFloat(),
            isLightSensorMissing = !lightMonitor.hasSensor,
            phone = readPhoneState(this),
            relayTraffic = relayTraffic.takeIf { it.updatedAtMs > 0L }
        )
    }

    /**
     * Takes one sample a minute for the Graphs, and answers each request of a Monitor's Graphs screen with the samples
     * newer than the newest it holds, oldest first, so a request cut short still leaves the Monitor without holes
     * (ISSUE-NOV10.8-O84 part 3). Noise and light are also sampled each second for the short periods, and sent when a
     * request asks for them (ISSUE-NOV30.1-O180).
     */
    private fun setupGraphs() {
        var previousLink: LinkStats? = null
        var previousMs = 0L
        graphSampleTimes(intervalMs = GRAPH_SECOND_INTERVAL_MS)
            .onEach { timeMs ->
                secondHistory.add(
                    sensorSecondSample(
                        timeMs = timeMs,
                        noisePeakDbfs = acousticMonitor.levelSecondPeaks.take(),
                        // The light sensor reports changes only: a steady light keeps its last reading.
                        lightPeakLux = lightMonitor.luxSecondPeaks.take() ?: lightMonitor.lux,
                        behaviour = sensorBehaviour,
                        noiseLimitDbfs = acousticMonitor.limitDbfs,
                        lightLimitLux = lightMonitor.limitLux
                    )
                )
            }
            .launchIn(serviceScope)
        graphSampleTimes()
            .onEach { timeMs ->
                val link = signalingClient.linkStats.value
                graphHistory.add(
                    sensorGraphSample(
                        timeMs = timeMs,
                        vibrationPeakMps2 = vibrationPeaks.take(),
                        tiltPeakDeg = tiltPeaks.take(),
                        noisePeakDbfs = acousticMonitor.levelPeaks.take(),
                        lightPeakLux = lightMonitor.luxPeaks.take(),
                        behaviour = sensorBehaviour,
                        vibrationLimitMps2 = motionSentinel.vibrationThreshold,
                        tiltLimitDeg = motionSentinel.tiltThresholdDegrees,
                        noiseLimitDbfs = acousticMonitor.limitDbfs,
                        lightLimitLux = lightMonitor.limitLux,
                        fixAccuracyM = fixStore.currentLocation()?.accuracy,
                        gnss = if (isGnssRegistered) gnssSummary(satellites) else null,
                        linkUpPercent = linkUpPercent(previousLink, previousMs, link, timeMs),
                        latencyMs = link.latencyMs,
                        queuedRows = signalingClient.queuedRowCount(),
                        batteryPercent = lastBatteryLevel,
                        isCharging = lastIsCharging,
                        temperatureC = lastTempCelsius,
                        sit = sitGraph.take().takeIf { motionSentinel.isSitEnabled },
                        homeDistance = homeDistances.take(),
                        seat = seatGraph.take(timeMs)
                    )
                )
                previousLink = link
                previousMs = timeMs
            }
            .launchIn(serviceScope)
        signalingClient.graphRequestFlow
            .onEach { request ->
                val newer = graphHistory.samples.value.filter { it.timeMs > request.afterMs }
                for (chunk in newer.chunked(GRAPH_SAMPLES_PER_MESSAGE)) {
                    if (!signalingClient.sendGraphSamples(chunk, request.compressed)) break
                }
                // The starts and stops among these samples, also those older than the newest events a Monitor has
                // (ISSUE-NOV15.6-O100 part 7); usually none, as the run that began before the request goes on.
                val lifecycle = eventLog.events.value.serviceLifecycleSince(request.afterMs)
                for (chunk in lifecycle.chunked(EventLog.PEER_EVENTS_SENT)) {
                    if (!signalingClient.sendSensorEvents(chunk)) break
                }
                val seconds = request.secondsAfterMs?.let { after -> secondHistory.samples.value.filter { it.timeMs > after } }.orEmpty()
                if (seconds.isNotEmpty()) signalingClient.sendGraphSamples(seconds, request.compressed, isSeconds = true)
                // A short period asks every 5 s: logged only when minute samples went too.
                if (request.secondsAfterMs == null || newer.isNotEmpty()) {
                    val form = if (request.compressed) "compressed" else "plain"
                    SystemLogger.i("SensorGraphs", "Graph request after ${request.afterMs}: ${newer.size} samples sent ($form), ${lifecycle.size} start and stop events")
                }
            }
            .launchIn(serviceScope)
    }

    private suspend fun sendSetupReport(report: SensorSetupReport) {
        val sent = signalingClient.sendSensorSetup(report)
        SystemLogger.i(
            "SensorSetup",
            "Report sent: $sent (Monitor online: $isMonitorOnline, missing ${report.missing}, faults ${report.faults}, behaviour rev ${report.behaviourRevision})"
        )
    }

    /**
     * The accelerometer runs at about 50 Hz (`SENSOR_DELAY_GAME`), which the lift integration needs; the barometer, where
     * there is one, at the normal rate. Events arrive on their own thread, not the main one.
     */
    private fun registerSensors() {
        val accel = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val gravity = sensorManager.getDefaultSensor(Sensor.TYPE_GRAVITY)
        val pressure = sensorManager.getDefaultSensor(Sensor.TYPE_PRESSURE)
        hasGravitySensor = gravity != null
        hasBarometer = pressure != null
        val handler = Handler(HandlerThread("MotionSensors").also { it.start(); motionThread = it }.looper)

        accel?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME, handler) }
        gravity?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME, handler) }
        pressure?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL, handler) }
        ownVibrationWatch = OwnVibrationWatch(this) { isOwn ->
            motionSentinel.isOwnVibrationActive = isOwn
            acousticMonitor.isOwnSoundActive = isOwn
            lightMonitor.isOwnLightActive = isOwn
            SystemLogger.i("Motion", if (isOwn) "Phone ringing or notifying: vibration, noise and light ignored" else "Phone quiet: vibration, noise and light detected again")
        }.also { it.start(serviceScope, handler) }
        SystemLogger.i(
            "Motion",
            if (SilentNotificationListener.isGranted(this)) "Notification access granted: silent notifications are the phone's own vibration"
            else "Notification access not granted: a silent notification's vibration can count as a knock at the highest settings"
        )
        serviceStatus.setMotion(MotionState(isRunning = accel != null, hasBarometer = hasBarometer))
        SystemLogger.i(
            "Motion",
            "Accelerometer: ${accel != null}, gravity sensor: $hasGravitySensor, barometer: $hasBarometer. Tilt, lift and sit arm after ${MOTION_ARM_AFTER_STILL_MS / 1000} s of rest"
        )
    }

    private fun startLocationUpdates() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return

        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 5000L)
            .setMinUpdateIntervalMillis(1000L)
            .build()

        try {
            fusedLocationClient.requestLocationUpdates(request, locationCallback, Looper.getMainLooper())
        } catch (e: SecurityException) {
            SystemLogger.e("Location", "SecurityException during location updates: ${e.message}")
        }
        registerGnssStatus()
    }

    /** The satellites for the Info screens and the rows (ISSUE-NOV10.8-O84 part 2); once per service. Main thread. */
    private fun registerGnssStatus() {
        if (isGnssRegistered) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return
        val locationManager = getSystemService(LocationManager::class.java) ?: return
        try {
            isGnssRegistered = LocationManagerCompat.registerGnssStatusCallback(locationManager, ContextCompat.getMainExecutor(this), gnssCallback)
        } catch (e: SecurityException) {
            SystemLogger.e("Location", "GNSS status refused: ${e.message}")
        }
        if (!isGnssRegistered) SystemLogger.w("Location", "No GNSS status: the Info shows no satellites")
    }

    /**
     * Sets the row clock. [preempt] starts the next tick now; the sensing loop itself passes false, since it reads the
     * new interval right after its tick anyway.
     */
    private fun refreshSamplingRate(preempt: Boolean = true) {
        val speed = fixStore.location?.takeIf { it.hasSpeed() }?.speed ?: 0f
        val isAlarmed = SensingEngine.isInAlarmWindow(lastAlarmElapsedMs, SystemClock.elapsedRealtime())
        val newInterval = SensingEngine.getOptimalIntervalMs(
            currentTemp = lastTempCelsius,
            batteryLevel = lastBatteryLevel,
            isMoving = fixStore.isMoving, // Debounced, not one fix's speed (ISSUE-NOV25.25-O162).
            isAlarmed = isAlarmed
        )
        
        if (newInterval != currentIntervalMs) {
            SystemLogger.i("SensorService", "Sampling Updated: ${newInterval}ms (Speed: ${speed}m/s, moving: ${fixStore.isMoving}, Bat: ${lastBatteryLevel?.let { "$it%" } ?: "unknown"}, Temp: ${lastTempCelsius?.let { "${it}C" } ?: "unknown"}, Alarm window: $isAlarmed)")
            currentIntervalMs = newInterval
            if (preempt) orchestrator.preemptLoop("sensing_loop")
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        val eventMs = event.timestamp / 1_000_000L // Monotonic sensor time.
        when (event.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> {
                lastAccel[0] = event.values[0].toDouble()
                lastAccel[1] = event.values[1].toDouble()
                lastAccel[2] = event.values[2].toDouble()
                motionSentinel.onAccelerometer(lastAccel[0], lastAccel[1], lastAccel[2], eventMs).forEach(::onMotionAlert)
                featureBuffer.onAccelerometer(lastAccel[0], lastAccel[1], lastAccel[2], motionSentinel.gravity(), eventMs)
                liveSeatFeatures.onAccelerometer(lastAccel[0], lastAccel[1], lastAccel[2], motionSentinel.gravity(), eventMs)
                sitGraph.onSeated(motionSentinel.isSeated)
                vibrationPeaks.offer(motionSentinel.vibration)
                motionSentinel.tiltDegrees?.let(tiltPeaks::offer)
                if (motionSentinel.isArmed != publishedMotionArmed) {
                    publishedMotionArmed = motionSentinel.isArmed
                    publishMotion()
                    eventLog.record(EventLevel.DETAIL, if (motionSentinel.isArmed) "Tilt, lift and sit armed" else "Tilt, lift and sit waiting for the phone to rest")
                }
                if (motionSentinel.isVibrationArmed != publishedVibrationArmed) {
                    publishedVibrationArmed = motionSentinel.isVibrationArmed
                    publishMotion()
                    eventLog.record(EventLevel.DETAIL, if (motionSentinel.isVibrationArmed) "Vibration armed" else "Vibration waiting for the phone to rest")
                }
            }
            Sensor.TYPE_GRAVITY -> {
                lastGravity[0] = event.values[0].toDouble()
                lastGravity[1] = event.values[1].toDouble()
                lastGravity[2] = event.values[2].toDouble()
            }
            Sensor.TYPE_PRESSURE -> {
                featureBuffer.onPressure(event.values[0].toDouble())
                liveSeatFeatures.onPressure(event.values[0].toDouble())
                motionSentinel.onPressure(event.values[0].toDouble(), eventMs)?.let(::onMotionAlert)
            }
        }
    }

    private fun publishMotion() {
        serviceStatus.setMotion(
            MotionState(isRunning = true, isArmed = motionSentinel.isArmed, hasBarometer = hasBarometer, isVibrationArmed = motionSentinel.isVibrationArmed)
        )
    }

    private fun onMotionAlert(alert: MotionSentinel.Alert) {
        // A sit the decoder in charge decides (ISSUE-DEC1.6-O188): not an alert yet.
        alert.forDecoder?.let { check ->
            applySeatAlarm(seatAlarm.onFixedSit(check.startMs, check.endMs, alert.detail))
            return
        }
        // A teach page's demonstrations, made on purpose with the Monitor in hand (ISSUE-DEC1.6-O188).
        val isRoundOwn = alert.kind == MotionSentinel.Kind.SIT || alert.kind == MotionSentinel.Kind.VIBRATION
        val isHeld = isRoundOwn && seatTeacher.isHoldingAlerts(SystemClock.elapsedRealtime())
        if (alert.kind == MotionSentinel.Kind.SIT) seatedRows.onSitAlert(isHeld) // A held sit's period stays off the rows.
        if (isHeld) {
            eventLog.record(EventLevel.DETAIL, "Seat teaching: ${alert.kind.name.lowercase()} alert not sent: ${alert.detail}")
            return
        }
        when (alert.kind) {
            MotionSentinel.Kind.TILT -> queueAlert(TILT_ALERT_STATUS, "Tilt alert: ${alert.detail}")
            MotionSentinel.Kind.LIFT -> queueAlert(LIFT_ALERT_STATUS, "Lift alert: ${alert.detail}")
            MotionSentinel.Kind.VIBRATION -> queueAlert(VIBRATION_ALERT_STATUS, "Vibration alert: ${alert.detail}")
            MotionSentinel.Kind.SIT -> queueAlert(SIT_ALERT_STATUS, "Sit alert (checking): ${alert.detail}")
        }
    }

    /** The seat decoder knows the seat's state, so it decides the sit (ISSUE-DEC1.6-O188). */
    private fun isSeatDecoderInCharge(): Boolean = liveSeat?.let { !it.paused && it.occupied != null } == true

    /**
     * What [seatAlarm] decided: a sit alert goes out as the fixed rules' does (held by an open teach page, its period
     * then off the rows), its period opened at the sit; a stand-up ends the period. Any thread.
     */
    private fun applySeatAlarm(actions: List<SeatAlarmJudge.Action>) {
        for (action in actions) when (action) {
            is SeatAlarmJudge.Action.Alarm -> {
                val isHeld = seatTeacher.isHoldingAlerts(SystemClock.elapsedRealtime())
                seatedRows.onSitAlert(isHeld)
                motionSentinel.openSitPeriod(action.atMs)
                SystemLogger.i("SeatAlarm", "sit alert${if (isHeld) " held (teaching)" else ""}: ${action.detail}")
                if (isHeld) eventLog.record(EventLevel.DETAIL, "Seat teaching: sit alert not sent: ${action.detail}")
                else queueAlert(SIT_ALERT_STATUS, "Sit alert (checking): ${action.detail}")
            }
            is SeatAlarmJudge.Action.EndPeriod -> {
                SystemLogger.i("SeatAlarm", "stand-up: the sitting period ends")
                motionSentinel.endSitPeriod(action.standUpMs)
            }
            is SeatAlarmJudge.Action.Note -> {
                SystemLogger.i("SeatAlarm", action.text)
                if (action.isEvent) eventLog.record(EventLevel.DETAIL, action.text)
            }
        }
    }

    /** Each stillness window feeds the Graphs' Sitting panel. Motion sensor thread. */
    private fun onStillnessWindow(window: StillnessMeter.Window) {
        // ISSUE-NOV26.0-O163: every window, to compare an occupied seat with an empty one without a sit or stand-up.
        SystemLogger.i("Stillness", window.describe())
        sitGraph.onWindow(window)
    }

    /**
     * Records a sitting period's confirmation or end (ISSUE-NOV25.23-O155) and sends the end to the Monitor at once
     * (ISSUE-NOV29.4-O173); sensor times are on the elapsed-realtime clock. Motion sensor thread.
     */
    private fun onSitPeriodEvent(event: SitPeriodEvent) {
        seatedRows.onSitPeriod(event)
        // The quiet end guards against a stand-up the decoder missed: its state is unknown until a label tells it.
        if (event.kind == SitPeriodEvent.Kind.ENDED_QUIET) liveSeat?.let { if (!it.paused && it.occupied == true) it.setOccupied(null) }
        if (event.kind == SitPeriodEvent.Kind.CONFIRMED) sitGraph.onConfirmed()
        if (event.isEnd) orchestrator.preemptLoop("sensing_loop")
        val wallOffsetMs = System.currentTimeMillis() - SystemClock.elapsedRealtime()
        val format = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
        eventLog.record(EventLevel.INFO, event.message { format.format(java.util.Date(it + wallOffsetMs)) })
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    private fun startSensingLoop() {
        SystemLogger.i("SensorService", "Sensing loop initializing...")
        orchestrator.launchPeriodicLoop(
            name = "sensing_loop",
            scope = serviceScope,
            intervalProvider = { currentIntervalMs }
        ) {
            initJob?.join()
            val update = PoolRegistry.locationUpdatePool.acquire()
            try {
                val gravity = if (hasGravitySensor) lastGravity else motionSentinel.gravity() ?: lastGravity
                val worldAccel = SensingEngine.rotateToWorldSpace(
                    lastAccel[0], lastAccel[1], lastAccel[2],
                    gravity[0], gravity[1], gravity[2]
                )
                
                update.vibrationG = worldAccel[0].toFloat()
                update.timestamp = System.currentTimeMillis()
                update.monotonicNanos = System.nanoTime()
                update.sequenceId = sequenceIdCounter.getAndIncrement()
                serviceStatus.setNextSequence(update.sequenceId + 1) // For the settings file (ISSUE-NOV10.8-O80).
                update.status = "VALID"
                update.batteryLevel = lastBatteryLevel
                update.isCharging = lastIsCharging
                update.isPluggedIn = lastIsPluggedIn
                update.tempCelsius = lastTempCelsius
                update.isNoiseDetectionOff = serviceStatus.microphone.value.isNoiseDetectionOff // ISSUE-NOV8.103-O60
                // For the Monitor's Info now and the graphs later (ISSUE-NOV10.8-O84 part 2); unknown without GNSS status.
                if (isGnssRegistered) {
                    val gnss = gnssSummary(satellites)
                    update.satsUsed = gnss.used
                    update.satsInView = gnss.inView
                    update.meanCn0DbHz = gnss.meanCn0DbHz
                    update.gnssCn0DbHz = medianCn0DbHz(satellites)
                }
                val cell = cellSignalWatch.level
                update.cellDbm = cell.dbm
                update.isCellNoService = cell.isNoService
                update.noiseDbfs = acousticMonitor.levelDbfs?.toFloat()
                update.lightLux = lightMonitor.lux?.toFloat() // SIMP-NOV22.4-S1
                update.heldBackAlerts = heldBackAlerts.getAndSet(0) // ISSUE-NOV25.9-O140
                val isSeated = motionSentinel.isSeated // Read before the stamp.
                if (seatedRows.stamp(update, isSeated, SystemClock.elapsedRealtime())) { // ISSUE-NOV29.4-O173
                    update.isCritical = true
                    SystemLogger.i("Motion", "Sitting period end sent on row ${update.sequenceId}: seated ${update.sitForMs} ms, ended ${update.sitAgoMs} ms ago")
                }
                
                // A fix older than FIX_CURRENT_MS is no longer the current position: send NO_FIX without one.
                val currentFix = fixStore.currentLocation()
                if (currentFix == null) update.status = NO_FIX_STATUS
                if ((currentFix == null) != isReportingNoFix) {
                    isReportingNoFix = currentFix == null
                    if (isReportingNoFix) {
                        eventLog.record(EventLevel.WARNING, "No current GPS fix (none, or older than ${FIX_CURRENT_MS / 1000} s)")
                    } else {
                        eventLog.record(EventLevel.INFO, "GPS fix current again")
                    }
                }
                // Only the tick that carries a new fix is checked; repeated ticks of the same fix stay VALID.
                var breach: PendingAlarms.Alarm? = null
                val validation = currentFix?.let { loc ->
                    update.lat = loc.latitude
                    update.lng = loc.longitude
                    update.accuracy = loc.accuracy
                    update.speed = if (loc.hasSpeed()) loc.speed else -1f
                    update.bearing = loc.bearing
                    update.altitude = loc.altitude

                    if (geofenceChanged) {
                        geofenceChanged = false
                        geofenceState = SentinelLogic.GeofenceState.UNKNOWN
                    }
                    val zone = SentinelLogic.evaluateHomeZone(loc.latitude, loc.longitude, loc.accuracy, geofence, geofenceState)
                    geofenceState = zone.currentState
                    if (geofence.isActive) {
                        homeDistances.offer(HomeDistance(zone.distanceToCenter, SentinelLogic.homeBoundaryMeters(geofence.radiusMeters, loc.accuracy)))
                    }
                    val wasBreached = homeBreach.isBreached
                    val isBreachEnded = homeBreach.onZone(zone, geofence.isActive)
                    if (homeBreach.isBreached != wasBreached) {
                        val isBreached = homeBreach.isBreached
                        serviceScope.launch(Dispatchers.IO) { sensorDataStore.saveHomeBreached(isBreached) }
                    }
                    if (isBreachEnded) {
                        update.isCritical = true // The return is sent and pushed at once (ISSUE-DEC2.11-O194).
                        eventLog.record(
                            EventLevel.INFO,
                            if (geofence.isActive) "Home again: ${zone.distanceToCenter.toInt()} m from the nearest home point"
                            else "Geofence breach ended: no home area set"
                        )
                    }
                    if (zone.transition == SentinelLogic.GeofenceTransition.EXIT) {
                        breach = PendingAlarms.Alarm(
                            GEOFENCE_BREACH_STATUS,
                            "Geofence breach: ${zone.distanceToCenter.toInt()} m from the nearest home point (radius ${geofence.radiusMeters.toInt()} m, accuracy ${loc.accuracy.toInt()} m)"
                        )
                    }

                    movementCheck.check(
                        fixForMovementCheck(loc.latitude, loc.longitude, loc.accuracy, update.speed, loc.elapsedRealtimeNanos)
                    )
                }

                update.isHomeBreached = homeBreach.isBreached
                val movement = validation?.takeIf { it.status != SentinelLogic.SentinelStatus.VALID }?.let {
                    PendingAlarms.Alarm(it.status.name, "Violation detected: ${it.status} - ${it.reason}")
                }

                // Still: rested by the motion sentinel and not moving by GPS (ISSUE-DEC1.2-O184).
                val radio = RadioSample(
                    SystemClock.elapsedRealtime(), update.gnssCn0DbHz, cell.dbm, cell.isNoService,
                    isStill = motionSentinel.isArmed && !fixStore.isMoving,
                    pressureHpa = motionSentinel.pressureHpa?.toFloat()
                )
                jammingWatch.onSample(radio)?.let { queueAlert(JAMMING_ALERT_STATUS, "Jamming suspected: ${it.text}") }

                // One alarm per row, the oldest waiting; the others follow on the next ticks, run at once (SIMP-NOV8.103-S1).
                pendingAlarms.takeForTick(breach, movement)?.let { reportViolation(update, it.status, it.logLine) }
                if (pendingAlarms.isNotEmpty()) orchestrator.preemptLoop("sensing_loop")
                
                forensicBuffer.writeTrace(update)
                val nowElapsedMs = SystemClock.elapsedRealtime()
                val isMonitorInRoom = isMonitorOnline
                val isWatched = monitorViewers.isWatched(isMonitorInRoom, nowElapsedMs)
                if (isWatched != wasWatched) {
                    SystemLogger.i("SensorService", "Rows: ${if (isWatched) "every row, a Monitor is on screen" else "one per 10 s, no Monitor on screen"} (Monitor in room: $isMonitorInRoom)")
                    wasWatched = isWatched
                }
                if (rowPacing.shouldSend(update, isRelayConnected, isMonitorInRoom, isWatched, nowElapsedMs)) {
                    signalingClient.sendTelemetry(update)
                }
                refreshSamplingRate(preempt = false) // An alarm starts the window at once; its end is seen within a second.

                if (System.currentTimeMillis() % 10000 < currentIntervalMs) {
                    SystemLogger.i("SensorService", "Telemetry sent. Seq: ${update.sequenceId} | Interval: ${currentIntervalMs}ms")
                }
            } catch (e: Exception) {
                SystemLogger.e("SensorService", "Loop error: ${e.message}")
            } finally {
                PoolRegistry.locationUpdatePool.release(update)
            }
        }
    }

    /**
     * Marks [update] as violation [status]. The critical row, sent at once and pushed by the relay, is the violation's
     * only path to the Monitor (SIMP-NOV8.13-S2: the separate violation event reached no listener).
     */
    private fun reportViolation(update: LocationUpdate, status: String, logLine: String) {
        update.status = status
        update.isCritical = true
        lastAlarmElapsedMs = SystemClock.elapsedRealtime() // Every alarm restarts the alarm window (ISSUE-NOV22.8-O136).
        // The Monitor matches an alarm with its own (ISSUE-NOV23.4-O139); a silent kind is no alarm (ISSUE-NOV25.9-O140).
        if (sensorBehaviour.allows(status)) eventLog.record(EventLevel.ALARM, logLine, kind = status)
        else eventLog.record(EventLevel.INFO, "$logLine$SILENT_ON_MONITOR", kind = status)
    }

    private fun startWatchdog() {
        orchestrator.launchPeriodicLoop(
            name = "forensic_watchdog",
            scope = serviceScope,
            intervalProvider = { 5000L }
        ) {
            renewWakeLock()
            val elapsedNanos = orchestrator.getNanosecondsSinceLastTick("sensing_loop")
            if (elapsedNanos == -1L) return@launchPeriodicLoop
            
            val elapsedMs = elapsedNanos / 1_000_000
            val threshold = max(currentIntervalMs * 3, 10000L) 
            
            if (elapsedMs > threshold) {
                eventLog.record(EventLevel.WARNING, "Sensing loop stalled for ${elapsedMs / 1000} s: restarted")
                startSensingLoop()
            }
        }
    }

    private fun acquireWakeLock() {
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Sensor:SensingLock").apply {
            setReferenceCounted(false)
        }
        renewWakeLock()
    }

    /** The timed lock expires if the watchdog stops, so a dead service cannot hold the CPU awake. */
    private fun renewWakeLock() {
        try {
            wakeLock?.acquire(WAKE_LOCK_TIMEOUT_MS)
        } catch (e: Exception) {
            SystemLogger.e("Power", "Failed to acquire WakeLock: ${e.message}")
        }
    }

    /**
     * Starts the foreground service and returns which while-in-use types it holds, or null if Android allowed none.
     * Android 11+ gives a background service the microphone only through its type, and Android 14+ refuses the location
     * and microphone types to a service started in the background (after a reboot) unless the app may use location all
     * the time (location only). The service then runs on with the types it was allowed, connected to the relay, until
     * a notification tap or opening the Sensor app restores the rest (ISSUE-NOV8.103-O60).
     */
    private fun startForegroundServiceInternal(): ForegroundStart? {
        val pendingIntent = PendingIntent.getActivity(this, 0, Intent(this, AdminActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(this, SensorApp.CHANNEL_ID)
            .setContentTitle("System Maintenance")
            .setContentText("Integrity Monitoring Active")
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentIntent(pendingIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .build()
            
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return try {
                startForeground(1, notification)
                ForegroundStart(hasLocation = true, hasMicrophone = hasMicrophonePermission(), hasCamera = hasCameraPermission())
            } catch (e: Exception) {
                SystemLogger.e("SensorService", "Foreground service start failed: ${e.message}")
                null
            }
        }
        val location = ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        val withMicrophone = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && hasMicrophonePermission()
        val microphone = if (withMicrophone) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0
        // The camera as a second light meter (ISSUE-DEC1.3-O187), only where the light sensor needs it.
        val withCamera = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && lightMonitor.usesCameraCheck && hasCameraPermission()
        val camera = if (withCamera) ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA else 0
        for (type in foregroundTypeAttempts(Build.VERSION.SDK_INT, withMicrophone, withCamera)) {
            try {
                startForeground(1, notification, type)
                return ForegroundStart(
                    hasLocation = type and location != 0,
                    // Before Android 11 the microphone needs no service type.
                    hasMicrophone = if (microphone != 0) type and microphone != 0 else Build.VERSION.SDK_INT < Build.VERSION_CODES.R && hasMicrophonePermission(),
                    hasCamera = if (camera != 0) type and camera != 0 else Build.VERSION.SDK_INT < Build.VERSION_CODES.R && hasCameraPermission()
                )
            } catch (e: Exception) {
                SystemLogger.w("SensorService", "Foreground service type 0x${type.toString(16)} refused: ${e.message}")
            }
        }
        return null
    }

    override fun onBind(intent: Intent?): IBinder? = null

    /** The while-in-use service types a start command obtained (ISSUE-NOV8.103-O60). */
    private class ForegroundStart(val hasLocation: Boolean, val hasMicrophone: Boolean, val hasCamera: Boolean)

    companion object {
        const val ACTION_STOP_SERVICE = "com.jd.app.sensor.ACTION_STOP_SERVICE"
        /** Sent by a tap on the restart notification (ISSUE-NOV8.103-O60). */
        const val ACTION_RESTORE_ACCESS = "com.jd.app.sensor.ACTION_RESTORE_ACCESS"
        /**
         * Demonstration recording and the live seat decoder from the PC (ISSUE-DEC1.6-O188): extras `cmd` = start or
         * save (`name`), model (load the pushed model; `seat`), seat (set the seat's state; without `seat`: read it),
         * unload (stop and delete the model); `seat` = empty, occupied or unknown.
         */
        const val DEMO_ACTION = "com.jd.app.sensor.DEMO_RECORD"
        const val DEMO_EXTRA_COMMAND = "cmd"
        const val DEMO_EXTRA_NAME = "name"
        const val DEMO_EXTRA_SEAT = "seat"
        /** Pushed by TESTS/push_seat_model.ps1 into the app's external files, `models/`. */
        const val SEAT_MODEL_FILE = "seat_model.json"
        private const val LIVE_SEAT_STEP_MS = 1_000L
        /** Events on the Monitors' list when the phone leaves, or returns to, the position the seat was recorded in. */
        const val PHONE_MOVED_EVENT = "Sit learning: phone moved from where the seat was recorded, seat decoding paused"
        const val PHONE_BACK_EVENT = "Sit learning: phone back where the seat was recorded, seat decoding resumed"
        private const val RESTART_NOTIFICATION_ID = 2 // The foreground service notification is 1.
        private const val WAKE_LOCK_TIMEOUT_MS = 10 * 60 * 1000L
        private const val SETUP_STATUS_CHECK_MS = 30_000L

        /**
         * The foreground service types to try on API 29+, most first: the full set, then without the microphone, then
         * without location; each refusal throws before anything changes. The base type, which Android never refuses,
         * keeps the service and its relay connection running. On API 34+ it is `remoteMessaging` alone: Android 15
         * forbids starting a `dataSync` service from `BOOT_COMPLETED` once `targetSdk` is 35+, and limits `dataSync` to
         * 6 hours a day (ISSUE-NOV9.1-O61). Below API 34 `remoteMessaging` does not exist, so `dataSync` stays the base.
         * The camera (ISSUE-DEC1.3-O187) is dropped first, as it only checks the light sensor.
         * The type constants are compile-time ints, inlined, so reading them below their API level is safe.
         */
        @android.annotation.SuppressLint("InlinedApi")
        internal fun foregroundTypeAttempts(sdkInt: Int, withMicrophone: Boolean, withCamera: Boolean = false): List<Int> {
            val base = if (sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) ServiceInfo.FOREGROUND_SERVICE_TYPE_REMOTE_MESSAGING
                else ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            val location = ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            val microphone = if (withMicrophone) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0
            val camera = if (withCamera) ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA else 0
            return listOf(base or location or microphone or camera, base or location or microphone, base or location, base).distinct()
        }
    }

    /** The Sensor process's recent ends as Android recorded them (API 30+), for [unrecordedStopEvent] (ISSUE-NOV15.4-O98). */
    private fun processExits(): List<ProcessExit> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return emptyList()
        return getSystemService(ActivityManager::class.java)
            ?.getHistoricalProcessExitReasons(packageName, 0, 16).orEmpty()
            .filter { it.processName == packageName }
            .map { ProcessExit(it.timestamp, it.reason) }
    }

    override fun onDestroy() {
        if (isInitialized) {
            eventLog.record(EventLevel.WARNING, SERVICE_STOPPED, kind = SERVICE_STOPPED_KIND)
            sayStopWord(SilenceCause.SERVICE_STOPPED) // Without the owner's STOP or a shutdown first, a forced stop.
        } else {
            SystemLogger.i("SensorService", "onDestroy before initialization")
        }
        infoSource.unregister()
        acousticMonitor.stop()
        lightMonitor.stop()
        getSystemService(NotificationManager::class.java).cancel(RESTART_NOTIFICATION_ID)
        serviceScope.cancel()
        orchestrator.cancelAll()
        fixStore.clear()
        serviceStatus.markStopped()
        if (isInitialized) {
            sensorManager.unregisterListener(this)
            ownVibrationWatch?.stop()
            motionThread?.quitSafely()
            fusedLocationClient.removeLocationUpdates(locationCallback)
            if (isGnssRegistered) getSystemService(LocationManager::class.java)?.let { LocationManagerCompat.unregisterGnssStatusCallback(it, gnssCallback) }
            cellSignalWatch.stop()
            try { unregisterReceiver(batteryReceiver) } catch (e: Exception) {}
            try { unregisterReceiver(lastWordReceiver) } catch (e: Exception) {}
            try { unregisterReceiver(demoReceiver) } catch (e: Exception) {}
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                thermalListener?.let { powerManager.removeThermalStatusListener(it) }
            }
        }
        wakeLock?.let { if (it.isHeld) it.release() }
        super.onDestroy()
    }
}
