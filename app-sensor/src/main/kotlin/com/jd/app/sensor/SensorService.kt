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
import android.location.GnssMeasurementsEvent
import android.location.LocationManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.os.UserManager
import android.telephony.SubscriptionManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.location.GnssStatusCompat
import androidx.core.location.LocationManagerCompat
import com.google.android.gms.location.*
import com.jd.core.network.SignalingClient
import com.jd.core.network.peerDeliveries
import com.jd.core.network.relayDeliveries
import com.jd.core.shared.*
import com.jd.core.ui.FIX_CURRENT_MS
import com.jd.core.ui.GnssBackgroundVerdict
import com.jd.core.ui.getAppVersionName
import com.jd.core.ui.readPhoneState
import com.jd.core.ui.registerSystemReceiver
import com.jd.core.ui.texts
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import javax.inject.Inject
import java.io.File
import kotlin.math.abs
import kotlin.math.max

/**
 * SensorService: the Sensor's foreground service: the sensing loop, its detectors and the relay link. Registrations that
 * need a permission wait until it is granted.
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
    private var checkedFixRestMark = RestMark(samples = 0, motions = 0) // Taken at the last fix the movement check judged.
    private val homeExitAtRest = HomeExitAtRest()
    private var isReportingNoFix = false // Sensing loop only; logs each change between a current fix and NO_FIX.

    // Raw IMU caches, written on the motion sensor thread.
    private var lastAccel = DoubleArray(3)
    // Tilt, lift (ISSUE-NOV5.2-O11 Group 5), and vibration (Group 7) of the resting tracker; its gravity estimate also
    // replaces the gravity sensor that phones like the A15 lack, whose vibration value was always 0 before Nov9.0.
    // Sit checks with a force but no sign go to logcat only, for tuning on the phone (ISSUE-NOV25.22-O150).
    // A sitting period's confirmation and end are INFO events, no alarm (ISSUE-NOV25.23-O155).
    private val motionSentinel = MotionSentinel(
        onNote = { SystemLogger.i("Motion", it) }, onSitPeriod = ::onSitPeriodEvent, onWindow = ::onStillnessWindow
    ).apply { isSitDecided = ::isSeatDecoderInCharge }
    private val seatedRows = SeatedRows() // The sitting period on the rows, its end with its length (ISSUE-NOV29.4-O173).
    // The phone's own ringing shakes it like a knock (ISSUE-NOV9.2-O62): vibration alerts pause while it rings.
    private var ownVibrationWatch: OwnVibrationWatch? = null
    private var motionThread: HandlerThread? = null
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
    // When the level conditions began, sent so the Monitor's alarm tells it (ISSUE-DEC27.12-O349); judged by the sensing loop.
    private val levelSpells = LevelSpells()
    @Volatile private var isPowerKnown = false // The first battery broadcast has been read.
    @Volatile private var powerLostAtMs: Long? = null // The newest unplug seen while running, wall time.
    // The Monitor user's Home Points, enforced here so the Monitor does no per-fix work (ISSUE-NOV8.13-O51).
    @Volatile private var geofence = GeofenceConfig() // Written by the geofence collector, read by the sensing loop.
    private var geofenceState = SentinelLogic.GeofenceState.UNKNOWN // Sensing loop only.
    @Volatile private var geofenceChanged = false
    private val homeBreach = HomeBreach() // Sensing loop only (ISSUE-DEC2.11-O194).
    // Chase mode (ISSUE-DEC22.7-O264): only the location runs; its step is null while off. Changed by the sensing loop alone.
    private val chaseMode = ChaseMode()
    private val chaseRows = ChaseRowBatch()
    @Volatile private var chaseStepMs: Long? = null
    // The Monitor's newest chase command not yet applied by the sensing loop (O264 stage 2).
    private val pendingChaseCommand = java.util.concurrent.atomic.AtomicReference<ChaseCommand?>(null)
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
    private val jammingAlerts = JammingAlerts()
    // The GPS-only jamming check (ISSUE-DEC24.6-O296): each satellite's band and side, and the chip's gain per band.
    @Volatile private var skyReport = GnssReport(0L, emptyList<SkySatellite>())
    @Volatile private var gainReport = GnssReport(0L, emptyMap<Int, Float>())
    private var isGnssMeasurementsRegistered = false // Main thread only.
    private var gainEventsWithout = 0 // Main thread only; -1 once the chip's gain support is logged.
    private var loggedGains = emptyMap<Int, Float>() // Main thread only.
    private val gnssStatusWatch = GnssStatusWatch() // Main thread only (ISSUE-DEC25.15-O325, ISSUE-DEC26.5-O335).
    private var savedWithheld: Boolean? = null // Main thread only: GnssBackgroundVerdict as last stored.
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
    // ISSUE-DEC26.0-O326: the lift panel's height and alerts, by the minute and by the second.
    private val liftExtremes = ExtremeTracker()
    private val liftSecondExtremes = ExtremeTracker()
    private val liftAlertsInMinute = java.util.concurrent.atomic.AtomicInteger()
    private val liftAlertsInSecond = java.util.concurrent.atomic.AtomicInteger()
    private val sitGraph = SitGraphTracker() // ISSUE-NOV30.1-O180: the Graphs' Sitting panel.
    private val homeDistances = HomeDistanceTracker() // ISSUE-NOV30.1-O180: the Graphs' Distance from home points.

    private val gnssCallback = object : GnssStatusCompat.Callback() {
        override fun onSatelliteStatusChanged(status: GnssStatusCompat) {
            if (gnssStatusWatch.onStatus(status.satelliteCount) == GnssStatusWatch.Action.STATUS_BACK) {
                SystemLogger.i("Location", "GNSS status back with ${status.satelliteCount} satellites after ${gnssStatusWatch.restarts} restart(s) of its callbacks")
                eventLog.record(EventLevel.INFO, userText(UserTextKey.GNSS_STATUS_BACK, status.satelliteCount))
            }
            saveBackgroundVerdict()
            satellites = (0 until status.satelliteCount).map { i ->
                SatelliteReading(status.getSvid(i), status.getConstellationType(i), status.getCn0DbHz(i), status.usedInFix(i))
            }
            skyReport = GnssReport(SystemClock.elapsedRealtime(), (0 until status.satelliteCount).map { i ->
                val type = status.getConstellationType(i)
                val carrierHz = if (status.hasCarrierFrequencyHz(i)) status.getCarrierFrequencyHz(i) else null
                SkySatellite(skySatelliteId(type, status.getSvid(i)), gnssBandMhz(type, carrierHz), status.getCn0DbHz(i), status.getAzimuthDegrees(i))
            })
            // The GPS LED means satellites (Nov19.5): the same count the rows carry as `sats`.
            if (com.jd.core.ui.isSatelliteFix(satellites.count { it.usedInFix })) fixStore.markSatelliteFix(System.currentTimeMillis())
        }

        override fun onStopped() {
            satellites = emptyList()
            skyReport = GnssReport(0L, emptyList())
        }
    }

    // The chip's gain control per band (ISSUE-DEC24.6-O296); the support is logged once, as chips differ.
    private val gnssMeasurementsCallback = object : GnssMeasurementsEvent.Callback() {
        override fun onGnssMeasurementsReceived(event: GnssMeasurementsEvent) {
            val measured = event.measurements.size
            when (val action = gnssStatusWatch.onMeasurements(measured, SystemClock.elapsedRealtime())) {
                GnssStatusWatch.Action.STATUS_LOST, GnssStatusWatch.Action.RESTART_GNSS -> {
                    SystemLogger.w("Location", "GNSS status silent while the measurements see $measured satellites: its callbacks registered anew (restart ${gnssStatusWatch.restarts})")
                    if (action == GnssStatusWatch.Action.STATUS_LOST) eventLog.record(EventLevel.WARNING, userText(UserTextKey.GNSS_STATUS_LOST, measured))
                    saveBackgroundVerdict()
                    restartGnssCallbacks()
                    return
                }
                GnssStatusWatch.Action.CHECK_BACKGROUND -> {
                    SystemLogger.i("Location", "GNSS status callbacks registered anew in the background: does the phone still withhold the status?")
                    restartGnssCallbacks()
                    return
                }
                GnssStatusWatch.Action.NONE, GnssStatusWatch.Action.STATUS_BACK -> Unit
            }
            val gains = gainByBand(gainReadings(event))
            if (gains.isNotEmpty()) gainReport = GnssReport(SystemClock.elapsedRealtime(), gains)
            // A change of 1 dB or more is logged, for the field checks: a real gain moves, a fixed one never does.
            if (gains.isNotEmpty() && gainEventsWithout < 0 && gains.any { (band, db) -> abs(db - (loggedGains[band] ?: db)) >= 1f }) {
                SystemLogger.i("Location", "GNSS gain control changed: " + gains.entries.joinToString { "${it.key} MHz ${"%.1f".format(it.value)} dB" })
                loggedGains = gains
            }
            if (gainEventsWithout < 0) return
            loggedGains = gains
            if (gains.isNotEmpty()) {
                SystemLogger.i("Location", "GNSS gain control reported: " + gains.entries.joinToString { "${it.key} MHz ${"%.1f".format(it.value)} dB" })
                gainEventsWithout = -1
            } else if (++gainEventsWithout >= 30) {
                SystemLogger.i("Location", "GNSS gain control not reported by this chip: the GPS-only jamming check judges the sky alone")
                gainEventsWithout = -1
            }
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
            if (isInitialStickyBroadcast) return // The SIM's state at registration, not a change.
            val cause = lastWordFor(intent, dataPath.cellularSlot, lastBatteryLevel, lastIsPluggedIn) ?: return
            eventLog.record(EventLevel.WARNING, userText(UserTextKey.GOING_SILENT, cause.wire))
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
            // Recordings and the seat's files are on external storage, closed until the first unlock (ISSUE-DEC24.20-O313).
            val seat = sensorSeat ?: run {
                resultData = "error: the phone was not unlocked since its start"
                return
            }
            val now = System.currentTimeMillis()
            val result = when (val command = intent.getStringExtra(DEMO_EXTRA_COMMAND)) {
                "start" -> { demoRecorder.start(now); "started" }
                "save" -> demoRecorder.save(intent.getStringExtra(DEMO_EXTRA_NAME).orEmpty(), now)
                    ?.let { "saved ${it.absolutePath}" } ?: "error: invalid name or nothing recorded"
                else -> seat.command(command, intent.getStringExtra(DEMO_EXTRA_SEAT)) ?: "error: unknown command"
            }
            SystemLogger.i("DemoRecorder", result)
            resultData = result
        }
    }

    // The seat (ISSUE-DEC1.6-O188): its live decoder, teach mode, retraining, verdicts and decoder-driven sit alarm,
    // in its own class so the wiring is tested (ISSUE-DEC9.6-O225). Its files are on external storage, so it is made
    // at the phone's first unlock since its start, null until then (ISSUE-DEC24.20-O313).
    @Volatile private var sensorSeat: SensorSeat? = null
    private val unlockGate = UnlockGate()
    private var isUnlockReceiverRegistered = false
    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = unlockGate.onUnlocked()
    }

    /** A Monitor's teach page and its verdicts on the seat's events go to the seat; before the first unlock, nowhere. */
    private fun setupSeatMessages() {
        signalingClient.seatTeachFlow.onEach { sensorSeat?.onTeachRequest(it) }.launchIn(serviceScope)
        signalingClient.seatVerdictFlow.onEach { sensorSeat?.onVerdictRequest(it) }.launchIn(serviceScope)
        signalingClient.chaseCommandFlow.onEach {
            pendingChaseCommand.set(it)
            orchestrator.preemptLoop("chase_command") // Applied by the next tick, not after a chase step's wait.
        }.launchIn(serviceScope)
    }

    private fun sayStopWord(cause: SilenceCause) {
        if (stopWord != null) return
        stopWord = cause
        signalingClient.sendLastWord(cause)
    }

    // The SIM carrying the data, kept past the network's loss: a pulled SIM's data ends before its broadcast (ISSUE-DEC25.9-O322).
    private val dataPath = DataPathWatch()

    // A network switch reconnects at once and is an Events line (ISSUE-DEC26.2-O327); each new default feeds the data path.
    private val networkWatch by lazy {
        com.jd.core.network.DefaultNetworkWatch(this, signalingClient, eventLog) { capabilities ->
            val isCellular = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
            dataPath.onDefaultNetwork(isCellular, if (isCellular) dataSimSlot() else NO_SLOT)
        }
    }

    private fun dataSimSlot(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            SubscriptionManager.getSlotIndex(SubscriptionManager.getDefaultDataSubscriptionId())
        } else NO_SLOT

    private fun parseBatteryIntent(intent: Intent) {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        lastBatteryLevel = if (level >= 0 && scale > 0) level * 100 / scale else null
        
        val power = batteryPower(
            status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1),
            plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        )
        lastIsCharging = power.isCharging
        if (isPowerKnown && lastIsPluggedIn && !power.isPluggedIn) powerLostAtMs = System.currentTimeMillis()
        lastIsPluggedIn = power.isPluggedIn
        isPowerKnown = true
                         
        val tempTenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
        lastTempCelsius = if (tempTenths != Int.MIN_VALUE) tempTenths / 10.0f else null
        
        refreshSamplingRate()
    }

    private val thermalListener = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        PowerManager.OnThermalStatusChangedListener { status ->
            eventLog.record(EventLevel.DETAIL, userText(UserTextKey.THERMAL_STATUS_CHANGED, status))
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
                serviceStatus.historyReader = forensicBuffer::readTraces // ISSUE-DEC27.6-O343
                homeBreach.restore(sensorDataStore.homeBreached.first()) // Before the first fix (ISSUE-DEC2.11-O194).
                chaseMode.restore(sensorDataStore.chaseCommand.first()) // ISSUE-DEC25.16-O264
                levelSpells.restore(sensorDataStore.levelSpells.first(), System.currentTimeMillis()) // ISSUE-DEC27.12-O349
                SystemLogger.i("SensorService", "ForensicBuffer initialized asynchronously. Next seq: ${sequenceIdCounter.get()}")
            } catch (e: Exception) {
                SystemLogger.e("SensorService", "Async ForensicBuffer initialization failed: ${e.message}")
            }
        }
        
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        lightMonitor = LightMonitor(sensorManager, CameraLightMeter(this)) { lux, referenceLux, saturated -> queueAlert(RowStatus.LIGHT_ALERT, lightAlertText(lux, referenceLux, saturated)) }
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
        setupGnssStatusWatch()
        setupSetupReporting()
        setupEventReporting()
        setupInfoAnswering()
        setupRelayTraffic()
        setupSeatMessages()
        setupGraphs()
        unlockGate.whenUnlocked(::startSeat)
        registerUnlockReceiver()
        registerSensors()
        startLocationUpdates()
        cellSignalWatch.start()
        connectSignaling()
        infoSource.register(::buildInfo)
        
        isInitialized = true
        val bootTimeMs = System.currentTimeMillis() - android.os.SystemClock.elapsedRealtime()
        eventLog.recordFrom { events -> unrecordedStopEvent(events, bootTimeMs, ::processExits) }
        eventLog.record(EventLevel.INFO, serviceStartedText(getAppVersionName(this)), kind = SERVICE_STARTED_KIND)
        val startMs = try { android.os.SystemClock.elapsedRealtime() } catch (_: Throwable) { System.currentTimeMillis() }
        serviceStatus.markRunning(startMs)
    }

    private fun connectSignaling() {
        serviceScope.launch {
            // The relay tells two phones under one ID apart by this token (ISSUE-DEC15.4-O243).
            val installToken = withContext(Dispatchers.IO) {
                // Device-protected, as it is read before the first unlock after a reboot (ISSUE-DEC24.20-O313).
                InstallToken.readOrCreate(java.io.File(createDeviceProtectedStorageContext().noBackupFilesDir, InstallToken.FILE_NAME))
            }
            // A new Sensor connects only once its user chose an ID on the first screen, so it never joins as another
            // Sensor's `T` (ISSUE-DEC13.5-O237).
            relayTargets(identityManager.selfId, sensorDataStore.relayUrl).collect { (selfId, url) ->
                this@SensorService.selfId = selfId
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
            .launchIn(serviceScope)
    }

    /** Device-protected, as it is read before the first unlock after a reboot; outside backup (ISSUE-DEC27.16-O352 (5)). */
    private fun monitorPushTokensFile() =
        java.io.File(createDeviceProtectedStorageContext().noBackupFilesDir, MonitorPushTokens.FILE_NAME)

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
        networkWatch.register()
        try {
            val filter = IntentFilter().apply { LAST_WORD_ACTIONS.forEach(::addAction) }
            // Protected system broadcasts: other apps cannot fake them; the SIM's comes from the phone process (ISSUE-DEC25.8-O320).
            registerSystemReceiver(this, lastWordReceiver, filter)
        } catch (e: Exception) {
            SystemLogger.e("SensorService", "Failed to register the last-word receiver: ${e.message}")
        }
    }

    /** The seat starts once external storage is open: at once, or at the first unlock after a reboot. */
    private fun startSeat() {
        SystemLogger.i("SensorService", "Phone unlocked since its start: the seat starts")
        sensorSeat = SensorSeat(
            modelsDir = { File(getExternalFilesDir(null) ?: filesDir, "models") },
            events = eventLog,
            motion = motionSentinel,
            seatedRows = seatedRows,
            scope = serviceScope,
            sendSitAlert = { queueAlert(RowStatus.SIT_ALERT, it) },
            elapsedMs = SystemClock::elapsedRealtime
        ).also { it.start() }
    }

    /** Opens [unlockGate] now, or at the first unlock when the service started before it (ISSUE-DEC24.20-O313). */
    private fun registerUnlockReceiver() {
        val userManager = getSystemService(UserManager::class.java)
        if (userManager.isUserUnlocked) return unlockGate.onUnlocked()
        SystemLogger.i("SensorService", "Started before the phone's first unlock: the seat waits for it")
        registerSystemReceiver(this, unlockReceiver, IntentFilter(Intent.ACTION_USER_UNLOCKED))
        isUnlockReceiverRegistered = true
        if (userManager.isUserUnlocked) unlockGate.onUnlocked() // Unlocked while registering.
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
                    userText(UserTextKey.HOME_POINTS_RECEIVED_EVENT, config.points.size, config.radiusMeters.toInt()),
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
            sayStopWord(SilenceCause.OWNER_STOP) // The Monitor raises the forced disconnection (ISSUE-DEC24.20-O314).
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
                startSensingLoop(restart = false)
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
        if (!start.hasLocation) eventLog.record(EventLevel.WARNING, UserText(UserTextKey.STARTED_WITHOUT_LOCATION))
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
            chaseMode.isOn -> {
                acousticMonitor.stop()
                serviceStatus.setMicrophone(MicrophoneState.CHASE_PAUSED)
            }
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
        val texts = texts()
        val title = restartNotificationTitle(refused, texts) ?: return manager.cancel(RESTART_NOTIFICATION_ID)
        val restore = PendingIntent.getForegroundService(
            this, RESTART_NOTIFICATION_ID,
            Intent(this, SensorService::class.java).setAction(ACTION_RESTORE_ACCESS),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = NotificationCompat.Builder(this, SensorApp.WARNING_CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(restartNotificationText(refused, texts))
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
        queueAlert(RowStatus.ACOUSTIC_ALERT, acousticAlertText(levelDbfs, referenceDbfs))
    }

    /** Every kind is sent, also one silent on the Monitor, which counts it as tamper evidence (ISSUE-NOV25.9-O140). */
    /** [detail]: what was measured, sent on the alarm row for the Monitor's alarm (ISSUE-DEC26.3-O332). */
    private fun queueAlert(status: RowStatus, logLine: UserText, detail: UserText? = null) {
        if (!alertCoolDown.tryPass(status, SystemClock.elapsedRealtime())) {
            heldBackAlerts.incrementAndGet()
            eventLog.record(EventLevel.DETAIL, userText(UserTextKey.ALERT_COOLED_DOWN, logLine, ALERT_COOL_DOWN_MS / 1000))
            return
        }
        pendingAlarms.add(PendingAlarms.Alarm(status, logLine, detail))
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
                    eventLog.record(EventLevel.INFO, userText(UserTextKey.SEQUENCE_CONTINUES, floor))
                }
            }
            .launchIn(serviceScope)
    }

    private fun setupSensorBehaviourListener() {
        signalingClient.sensorBehaviourFlow
            .onEach { behaviour ->
                val (stored, shareBack) = takeSensorBehaviour(behaviour, sensorDataStore::saveSensorBehaviour)
                SystemLogger.i("SensorBehaviour", "Received rev ${behaviour.revision} (stored: $stored)")
                // One shared set (ISSUE-DEC23.20-O287): a Monitor that sent an older set gets the one in use back.
                if (shareBack != null) {
                    val sent = signalingClient.shareSensorBehaviour(shareBack)
                    SystemLogger.i("SensorBehaviour", "Rev ${behaviour.revision} is older than rev ${shareBack.revision} in use: sent back to the Monitors: $sent")
                }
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
                    eventLog.record(
                        EventLevel.INFO,
                        userText(UserTextKey.DETECTION_SETTINGS_APPLIED, settingsSavedText(behaviour.revision), UserTextArg.clauses(sensorBehaviourTexts(behaviour)))
                    )
                }
                if (isFirstRead || behaviour.useMicrophone != previous.useMicrophone) withContext(Dispatchers.Main) { applyAccess() }
                // Light needs no permission: it always runs, from the first read of the stored behaviour (ISSUE-NOV25.9-O140).
                if (isFirstRead && !chaseMode.isOn) {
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
        // The system language with them: the Monitor quotes this phone's settings page names in it (ISSUE-NOV25.22-O152).
        val missingItems = flow {
            while (true) {
                emit(readSensorSetupStatus(this@SensorService).missingItems(items) to com.jd.core.ui.systemLanguage(this@SensorService))
                delay(SETUP_STATUS_CHECK_MS)
            }
        }
        combine(missingItems, serviceStatus.microphone, serviceStatus.refusedAccess, sensorDataStore.sensorBehaviour) { (missing, language), microphone, refused, behaviour ->
            sensorSetupReport(missing, microphone, refused, behaviour.revision, language, hasLightSensor = lightMonitor.hasSensor)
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
        signalingClient.linkStats.linkStateChanges().onEach { record(relayLinkEvent(it.isConnected, it.changedAtMs)) }.launchIn(serviceScope)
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

    private fun record(event: LoggedEvent) = eventLog.record(event.level, event.text, atMs = event.atMs)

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
        // Another phone joined under this Sensor's ID (ISSUE-DEC15.4-O243): the user at either phone sees it.
        signalingClient.duplicateSensorFlow
            .onEach { notice -> announceDuplicateSensorChange(this, eventLog, serviceStatus.duplicateSensor.apply(notice)) }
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
                        noiseLimitDbfs = acousticMonitor.limitDbfs,
                        lightLimitLux = lightMonitor.limitLux,
                        liftExtremeM = liftSecondExtremes.take(),
                        liftAlerts = liftAlertsInSecond.getAndSet(0)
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
                        seat = sensorSeat?.graphMinute(timeMs),
                        liftExtremeM = liftExtremes.take(),
                        liftAlerts = liftAlertsInMinute.getAndSet(0)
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
     * The sensors and rates of [MotionSensors] (ISSUE-DEC25.8-O321); the magnetometer, where there is one, feeds the
     * seat's rows a swivel's heading (ISSUE-DEC1.6-O188). Events arrive on their own thread, not the main one.
     */
    private fun registerSensors() {
        val handler = Handler(HandlerThread("MotionSensors").also { it.start(); motionThread = it }.looper)
        val found = MotionSensors.registrations.mapNotNull { r ->
            sensorManager.getDefaultSensor(r.type)?.also { sensorManager.registerListener(this, it, r.samplingPeriodUs, handler) }?.type
        }.toSet()
        val accel = Sensor.TYPE_ACCELEROMETER in found
        val magnetic = Sensor.TYPE_MAGNETIC_FIELD in found
        hasBarometer = Sensor.TYPE_PRESSURE in found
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
        serviceStatus.setMotion(MotionState(isRunning = accel, hasBarometer = hasBarometer))
        SystemLogger.i(
            "Motion",
            "Accelerometer: $accel, barometer: $hasBarometer, magnetometer: $magnetic. Tilt, lift and sit arm after ${MOTION_ARM_AFTER_STILL_MS / 1000} s of rest"
        )
    }

    /** A fix every 5 s, or as fast as one a second; in chase mode one per [chaseStepMs] (ISSUE-DEC22.7-O264). A new request replaces the last. */
    private fun startLocationUpdates() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return

        val step = chaseStepMs
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, step ?: 5000L)
            .setMinUpdateIntervalMillis(step ?: 1000L)
            .build()

        try {
            fusedLocationClient.requestLocationUpdates(request, locationCallback, Looper.getMainLooper())
        } catch (e: SecurityException) {
            SystemLogger.e("Location", "SecurityException during location updates: ${e.message}")
        }
        registerGnssStatus()
    }

    /**
     * The satellites for the Info screens and the rows (ISSUE-NOV10.8-O84 part 2) and the measurements' gain control for
     * the jamming check (ISSUE-DEC24.6-O296); once per service. Main thread.
     */
    private fun registerGnssStatus() {
        if (isGnssRegistered && isGnssMeasurementsRegistered) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return
        val locationManager = getSystemService(LocationManager::class.java) ?: return
        if (!isGnssRegistered) {
            try {
                isGnssRegistered = LocationManagerCompat.registerGnssStatusCallback(locationManager, ContextCompat.getMainExecutor(this), gnssCallback)
            } catch (e: SecurityException) {
                SystemLogger.e("Location", "GNSS status refused: ${e.message}")
            }
            if (isGnssRegistered) gnssStatusWatch.onRegistered(SystemClock.elapsedRealtime(), serviceStatus.isScreenInFront.value)
            else SystemLogger.w("Location", "No GNSS status: the Info shows no satellites")
        }
        if (isGnssMeasurementsRegistered) return
        try {
            isGnssMeasurementsRegistered = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                locationManager.registerGnssMeasurementsCallback(ContextCompat.getMainExecutor(this), gnssMeasurementsCallback)
            } else {
                @Suppress("DEPRECATION")
                locationManager.registerGnssMeasurementsCallback(gnssMeasurementsCallback, Handler(Looper.getMainLooper()))
            }
        } catch (e: SecurityException) {
            SystemLogger.e("Location", "GNSS measurements refused: ${e.message}")
        }
        if (!isGnssMeasurementsRegistered) SystemLogger.w("Location", "No GNSS measurements: no gain control for the jamming check")
    }

    /**
     * The satellite status a phone withholds in the background (ISSUE-DEC26.5-O335): a Sensor screen coming to the front
     * registers a lost status anew, a moment later as the phone lifts its rule then; the user's visit to the battery
     * setting asks for a new check in the background while the phone is known to withhold it.
     */
    private fun setupGnssStatusWatch() {
        savedWithheld = GnssBackgroundVerdict.isWithheld(this)
        serviceScope.launch {
            serviceStatus.isScreenInFront.collectLatest { inFront ->
                if (inFront) delay(SCREEN_FRONT_SETTLE_MS)
                withContext(Dispatchers.Main) {
                    if (gnssStatusWatch.onScreen(inFront, SystemClock.elapsedRealtime()) == GnssStatusWatch.Action.RESTART_GNSS) {
                        SystemLogger.i("Location", "GNSS status lost: its callbacks registered anew with a Sensor screen in front (restart ${gnssStatusWatch.restarts})")
                        restartGnssCallbacks()
                    }
                }
            }
        }
        serviceStatus.backgroundCheckRequests.drop(1)
            .onEach { withContext(Dispatchers.Main) { if (savedWithheld == true) gnssStatusWatch.requestBackgroundCheck() } }
            .launchIn(serviceScope)
    }

    /** Stores the watch's verdict on the background when it changes, for the Phone Setup's battery item. Main thread. */
    private fun saveBackgroundVerdict() {
        val withheld = gnssStatusWatch.withheldInBackground ?: return
        if (withheld == savedWithheld) return
        savedWithheld = withheld
        GnssBackgroundVerdict.setWithheld(this, withheld)
        if (withheld) SystemLogger.w("Location", "The phone withholds the satellite status from the Sensor in the background: Phone Setup's battery item is missing")
        else SystemLogger.i("Location", "The phone gives the Sensor the satellite status in the background")
    }

    /** Registers the status and measurements callbacks anew, for a status gone silent (ISSUE-DEC25.15-O325). Main thread. */
    private fun restartGnssCallbacks() {
        val locationManager = getSystemService(LocationManager::class.java) ?: return
        if (isGnssRegistered) LocationManagerCompat.unregisterGnssStatusCallback(locationManager, gnssCallback)
        if (isGnssMeasurementsRegistered) locationManager.unregisterGnssMeasurementsCallback(gnssMeasurementsCallback)
        isGnssRegistered = false
        isGnssMeasurementsRegistered = false
        registerGnssStatus()
    }

    /** The gain readings of [event]: the band list on Android 13+, else each measurement's own (ISSUE-DEC24.6-O296). */
    @Suppress("DEPRECATION")
    private fun gainReadings(event: GnssMeasurementsEvent): List<GainReading> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val bands = event.gnssAutomaticGainControls
            if (bands.isNotEmpty()) return bands.map { GainReading(it.constellationType, it.carrierFrequencyHz.toFloat(), it.levelDb.toFloat()) }
        }
        return event.measurements.filter { it.hasAutomaticGainControlLevelDb() }.map {
            GainReading(it.constellationType, if (it.hasCarrierFrequencyHz()) it.carrierFrequencyHz else null, it.automaticGainControlLevelDb.toFloat())
        }
    }

    /**
     * Sets the row clock. [preempt] starts the next tick now; the sensing loop itself passes false, since it reads the
     * new interval right after its tick anyway.
     */
    private fun refreshSamplingRate(preempt: Boolean = true) {
        val speed = fixStore.location?.takeIf { it.hasSpeed() }?.speed ?: 0f
        val isAlarmed = SensingEngine.isInAlarmWindow(lastAlarmElapsedMs, SystemClock.elapsedRealtime())
        val newInterval = chaseStepMs ?: SensingEngine.getOptimalIntervalMs(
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
                sensorSeat?.onAccelerometer(lastAccel[0], lastAccel[1], lastAccel[2], motionSentinel.gravity(), eventMs)
                sitGraph.onSeated(motionSentinel.isSeated)
                vibrationPeaks.offer(motionSentinel.vibration)
                motionSentinel.tiltDegrees?.let(tiltPeaks::offer)
                motionSentinel.liftHeightM?.let {
                    liftExtremes.offer(it)
                    liftSecondExtremes.offer(it)
                }
                if (motionSentinel.isArmed != publishedMotionArmed) {
                    publishedMotionArmed = motionSentinel.isArmed
                    publishMotion()
                    eventLog.record(EventLevel.DETAIL, UserText(if (motionSentinel.isArmed) UserTextKey.TILT_LIFT_SIT_ARMED else UserTextKey.TILT_LIFT_SIT_WAITING))
                }
                if (motionSentinel.isVibrationArmed != publishedVibrationArmed) {
                    publishedVibrationArmed = motionSentinel.isVibrationArmed
                    publishMotion()
                    eventLog.record(EventLevel.DETAIL, UserText(if (motionSentinel.isVibrationArmed) UserTextKey.VIBRATION_ARMED else UserTextKey.VIBRATION_WAITING))
                }
            }
            Sensor.TYPE_PRESSURE -> {
                featureBuffer.onPressure(event.values[0].toDouble())
                sensorSeat?.onPressure(event.values[0].toDouble())
                motionSentinel.onPressure(event.values[0].toDouble(), eventMs)?.let(::onMotionAlert)
            }
            Sensor.TYPE_MAGNETIC_FIELD -> {
                val (x, y, z) = Triple(event.values[0].toDouble(), event.values[1].toDouble(), event.values[2].toDouble())
                featureBuffer.onMagnetic(x, y, z)
                sensorSeat?.onMagnetic(x, y, z)
            }
        }
    }

    private fun publishMotion() {
        serviceStatus.setMotion(
            MotionState(
                isRunning = true, isArmed = motionSentinel.isArmed, hasBarometer = hasBarometer,
                isVibrationArmed = motionSentinel.isVibrationArmed, isChasePaused = chaseMode.isOn // A late event in chase mode.
            )
        )
    }

    private fun onMotionAlert(alert: MotionSentinel.Alert) {
        // A sit the decoder in charge decides (ISSUE-DEC1.6-O188): not an alert yet.
        alert.forDecoder?.let { check ->
            sensorSeat?.onFixedSit(check.startMs, check.endMs, alert.detail)
            return
        }
        // A teach page's demonstrations, made on purpose with the Monitor in hand (ISSUE-DEC1.6-O188).
        val isRoundOwn = alert.kind == MotionSentinel.Kind.SIT || alert.kind == MotionSentinel.Kind.VIBRATION
        val isHeld = isRoundOwn && sensorSeat?.isHoldingAlerts() == true
        if (alert.kind == MotionSentinel.Kind.SIT) seatedRows.onSitAlert(isHeld) // A held sit's period stays off the rows.
        if (isHeld) {
            eventLog.record(EventLevel.DETAIL, userText(UserTextKey.TEACH_ALERT_NOT_SENT, alert.kind.word, alert.detail))
            return
        }
        when (alert.kind) {
            MotionSentinel.Kind.TILT -> queueAlert(RowStatus.TILT_ALERT, userText(UserTextKey.TILT_ALERT, alert.detail), alert.detail.text)
            MotionSentinel.Kind.LIFT -> {
                liftAlertsInMinute.incrementAndGet()
                liftAlertsInSecond.incrementAndGet()
                queueAlert(RowStatus.LIFT_ALERT, userText(UserTextKey.LIFT_ALERT, alert.detail), alert.detail.text)
            }
            MotionSentinel.Kind.VIBRATION -> queueAlert(RowStatus.VIBRATION_ALERT, userText(UserTextKey.VIBRATION_ALERT, alert.detail), alert.detail.text)
            MotionSentinel.Kind.SIT -> queueAlert(RowStatus.SIT_ALERT, userText(UserTextKey.SIT_ALERT_CHECKING, alert.detail), alert.detail.text)
        }
    }

    /** The seat decoder knows the seat's state, so it decides the sit (ISSUE-DEC1.6-O188). */
    private fun isSeatDecoderInCharge(): Boolean = sensorSeat?.isDecoderInCharge == true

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
        if (event.kind == SitPeriodEvent.Kind.ENDED_QUIET) sensorSeat?.onQuietEnd()
        if (event.kind == SitPeriodEvent.Kind.CONFIRMED) sitGraph.onConfirmed()
        if (event.isEnd) orchestrator.preemptLoop("sensing_loop")
        val wallOffsetMs = System.currentTimeMillis() - SystemClock.elapsedRealtime()
        val format = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
        eventLog.record(EventLevel.INFO, event.text { format.format(java.util.Date(it + wallOffsetMs)) })
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    /** [restart] replaces a running loop (a stalled one, by the watchdog); otherwise only a stopped loop starts (ISSUE-DEC27.16-O352 (16)). */
    private fun startSensingLoop(restart: Boolean) {
        SystemLogger.i("SensorService", "Sensing loop initializing (restart=$restart)...")
        orchestrator.launchPeriodicLoop(
            name = "sensing_loop",
            scope = serviceScope,
            intervalProvider = { currentIntervalMs },
            replaceRunning = restart
        ) {
            initJob?.join()
            val update = LocationUpdate() // A fresh row each tick: no field left over from the previous one (ISSUE-DEC27.16-O352 (23)).
            try {
                val gravity = motionSentinel.gravity() ?: DoubleArray(3)
                val worldAccel = SensingEngine.rotateToWorldSpace(
                    lastAccel[0], lastAccel[1], lastAccel[2],
                    gravity[0], gravity[1], gravity[2]
                )
                
                update.vibrationG = worldAccel[0].toFloat()
                update.timestamp = System.currentTimeMillis()
                update.monotonicNanos = System.nanoTime()
                update.sequenceId = sequenceIdCounter.getAndIncrement()
                serviceStatus.setNextSequence(update.sequenceId + 1) // For the settings file (ISSUE-NOV10.8-O80).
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
                
                // A fix older than the store's window (chase mode: its step and a margin) is no longer the current position: send NO_FIX without one.
                val fixCurrentMs = fixStore.currentMs.value
                val currentFix = fixStore.currentLocation()
                if (currentFix == null) update.status = RowStatus.NO_FIX
                if ((currentFix == null) != isReportingNoFix) {
                    isReportingNoFix = currentFix == null
                    if (isReportingNoFix) {
                        eventLog.record(EventLevel.WARNING, userText(UserTextKey.NO_GPS_FIX, fixCurrentMs / 1000))
                    } else {
                        eventLog.record(EventLevel.INFO, UserText(UserTextKey.GPS_FIX_AGAIN))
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

                    // A fix off the trusted path is judged before the home area, which must not see it (ISSUE-DEC26.4-O334).
                    // A held position's step is judged by the motion felt since the previous fix (ISSUE-DEC27.6-O343, ISSUE-DEC25.6-O317).
                    val restMark = motionSentinel.restMark()
                    val verdict = movementCheck.check(
                        fixForMovementCheck(loc.latitude, loc.longitude, loc.accuracy, update.speed, loc.elapsedRealtimeNanos),
                        isPhoneAtRest = restMark.isRestSince(checkedFixRestMark)
                    )
                    if (verdict != null) checkedFixRestMark = restMark
                    if (movementCheck.isSuspect(loc.elapsedRealtimeNanos / 1_000_000L)) return@let verdict

                    if (geofenceChanged) {
                        geofenceChanged = false
                        geofenceState = SentinelLogic.GeofenceState.UNKNOWN
                    }
                    val measuredZone = SentinelLogic.evaluateHomeZone(loc.latitude, loc.longitude, loc.accuracy, geofence, geofenceState)
                    // No exit while the phone has been felt at rest since its last fix inside (ISSUE-DEC25.6-O317).
                    val judged = homeExitAtRest.judge(measuredZone, restMark)
                    if (judged.isHoldStart) {
                        eventLog.record(EventLevel.INFO, userText(UserTextKey.OUTSIDE_AT_REST, measuredZone.distanceToCenter.toInt(), loc.accuracy.toInt()))
                    }
                    val zone = judged.zone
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
                            if (geofence.isActive) userText(UserTextKey.HOME_AGAIN, zone.distanceToCenter.toInt())
                            else UserText(UserTextKey.BREACH_ENDED_NO_HOME)
                        )
                    }
                    if (zone.transition == SentinelLogic.GeofenceTransition.EXIT) {
                        breach = PendingAlarms.Alarm(
                            RowStatus.GEOFENCE_BREACH,
                            userText(UserTextKey.GEOFENCE_BREACH, zone.distanceToCenter.toInt(), geofence.radiusMeters.toInt(), loc.accuracy.toInt())
                        )
                    }
                    verdict
                }

                update.isHomeBreached = homeBreach.isBreached
                stampLevelSpells(update, hasFix = currentFix != null)
                if (applyChaseMode()) update.isCritical = true // The Monitor learns of the change at once.
                update.isChaseMode = chaseMode.isOn
                update.chaseCommand = chaseMode.command
                // A jump only filters the home area and marks the map, never an alarm (ISSUE-DEC26.5-O338).
                jumpMark(validation)?.let { jump ->
                    update.status = RowStatus.of(jump.status)
                    eventLog.record(EventLevel.INFO, userText(UserTextKey.QUIET_JUMP, jump.status, jump.reason))
                }

                // Still: rested by the motion sentinel and not moving by GPS (ISSUE-DEC1.2-O184); the sky (ISSUE-DEC24.6-O296).
                val radioAtMs = SystemClock.elapsedRealtime()
                val isStill = motionSentinel.isArmed && !fixStore.isMoving
                val pressureHpa = motionSentinel.pressureHpa?.toFloat()
                val radio = RadioSample(radioAtMs, update.gnssCn0DbHz, cell.dbm, cell.isNoService, isStill, pressureHpa)
                val sky = SkySample(radioAtMs, skyReport.freshAt(radioAtMs), gainReport.freshAt(radioAtMs).orEmpty(), isStill, pressureHpa)
                jammingAlerts.onSample(radio, sky)?.let { queueAlert(RowStatus.JAMMING_ALERT, userText(UserTextKey.JAMMING_SUSPECTED, it)) }

                // One alarm per row, the oldest waiting; the others follow on the next ticks, run at once (SIMP-NOV8.103-S1).
                pendingAlarms.takeForTick(breach)?.let { reportViolation(update, it) }
                if (pendingAlarms.isNotEmpty()) orchestrator.preemptLoop("sensing_loop")
                
                forensicBuffer.writeTrace(update)
                val nowElapsedMs = SystemClock.elapsedRealtime()
                val isMonitorInRoom = isMonitorOnline
                val isWatched = monitorViewers.isWatched(isMonitorInRoom, nowElapsedMs)
                if (isWatched != wasWatched) {
                    SystemLogger.i("SensorService", "Rows: ${if (isWatched) "every row, a Monitor is on screen" else "one per 10 s, no Monitor on screen"} (Monitor in room: $isMonitorInRoom)")
                    wasWatched = isWatched
                }
                if (chaseMode.isOn) {
                    chaseRows.offer(update, nowElapsedMs, currentIntervalMs).forEach { signalingClient.sendTelemetry(it) }
                } else if (rowPacing.shouldSend(update, isRelayConnected, isMonitorInRoom, isWatched, nowElapsedMs)) {
                    signalingClient.sendTelemetry(update)
                }
                refreshSamplingRate(preempt = false) // An alarm starts the window at once; its end is seen within a second.

                if (System.currentTimeMillis() % 10000 < currentIntervalMs) {
                    SystemLogger.i("SensorService", "Telemetry sent. Seq: ${update.sequenceId} | Interval: ${currentIntervalMs}ms")
                }
            } catch (e: CancellationException) {
                throw e // The service is stopping: no loop error (ISSUE-DEC24.20-O315).
            } catch (e: Exception) {
                SystemLogger.e("SensorService", "Loop error: ${e.message}")
            }
        }
    }

    /**
     * Judges the level conditions on [update]'s values and stamps their starts on it (ISSUE-DEC27.12-O349); a value not
     * yet known is not judged, so a spell kept from before a restart is not lost to the first tick. Sensing loop only.
     */
    private fun stampLevelSpells(update: LocationUpdate, hasFix: Boolean) {
        val nowMs = update.timestamp
        var isChanged = levelSpells.judge(LevelCondition.NO_GPS_FIX, !hasFix, nowMs)
        if (isPowerKnown) {
            isChanged = levelSpells.judge(LevelCondition.POWER_OFF, !lastIsPluggedIn, nowMs, powerLostAtMs) || isChanged
        }
        lastBatteryLevel?.let { level ->
            val isLow = isLowBattery(level, levelSpells.isOpen(LevelCondition.LOW_BATTERY))
            isChanged = levelSpells.judge(LevelCondition.LOW_BATTERY, isLow, nowMs) || isChanged
        }
        lastTempCelsius?.let { celsius ->
            val isHigh = isHighTemperature(celsius, levelSpells.isOpen(LevelCondition.HIGH_TEMPERATURE))
            isChanged = levelSpells.judge(LevelCondition.HIGH_TEMPERATURE, isHigh, nowMs) || isChanged
        }
        val spells = levelSpells.current()
        update.levelSince = spells
        if (isChanged) serviceScope.launch(Dispatchers.IO) { sensorDataStore.saveLevelSpells(spells) }
    }

    /**
     * Enters or leaves chase mode and follows its battery steps (ISSUE-DEC22.7-O264); true when it started or ended, so
     * the row goes at once. Entering closes every detector but the location's; leaving sends the rows still held and
     * opens them again. Sensing loop only.
     */
    private suspend fun applyChaseMode(): Boolean {
        val battery = lastBatteryLevel
        val commandBefore = chaseMode.command
        val change = chaseMode.update(
            homeBreach.isBreached, battery, hasPower = lastIsCharging || lastIsPluggedIn, newCommand = pendingChaseCommand.getAndSet(null)
        )
        recordChaseCommand(chaseMode.commandResult)
        val step = if (chaseMode.isOn) ChaseMode.chaseIntervalMs(battery) else null
        val isCommandChanged = chaseMode.command != commandBefore
        if (isCommandChanged) sensorDataStore.saveChaseCommand(chaseMode.command) // In order, rare (ISSUE-DEC25.16-O264).
        if (change == null && step == chaseStepMs) return isCommandChanged // A new command goes to the Monitor at once.
        chaseStepMs = step
        fixStore.setCurrentMs(step?.let(ChaseMode::chaseFixCurrentMs) ?: FIX_CURRENT_MS)
        when (change) {
            ChaseMode.Change.STARTED -> {
                withContext(Dispatchers.Main) { pauseDetection(); startLocationUpdates() }
                eventLog.record(EventLevel.INFO, userText(UserTextKey.CHASE_MODE_ON, battery ?: 0, step!! / 1000))
            }
            ChaseMode.Change.ENDED_HOME, ChaseMode.Change.ENDED_POWER, ChaseMode.Change.ENDED_BY_MONITOR -> {
                chaseRows.drain().forEach { signalingClient.sendTelemetry(it) }
                withContext(Dispatchers.Main) { resumeDetection(); startLocationUpdates() }
                eventLog.record(
                    EventLevel.INFO,
                    UserText(
                        when (change) {
                            ChaseMode.Change.ENDED_HOME -> UserTextKey.CHASE_MODE_OFF_HOME
                            ChaseMode.Change.ENDED_BY_MONITOR -> UserTextKey.CHASE_MODE_OFF_MONITOR
                            else -> UserTextKey.CHASE_MODE_OFF_POWER
                        }
                    )
                )
            }
            null -> {
                withContext(Dispatchers.Main) { startLocationUpdates() }
                eventLog.record(EventLevel.INFO, userText(UserTextKey.CHASE_MODE_STEP, battery ?: 0, step!! / 1000))
            }
        }
        SystemLogger.i("SensorService", "Chase mode: ${change ?: "step"}, battery ${battery ?: "unknown"}%, fix every ${step?.let { "${it / 1000} s" } ?: "5 s (normal)"}")
        refreshSamplingRate(preempt = false)
        return change != null || isCommandChanged
    }

    /**
     * The event of a Monitor's chase command: what it holds now, or that it was ignored at home (O264 stage 2); the one
     * held already, sent again until a row reports it, is logged only.
     */
    private fun recordChaseCommand(result: ChaseMode.CommandResult?) {
        val key = when (result ?: return) {
            ChaseMode.CommandResult.REPEATED -> {
                SystemLogger.i("SensorService", "Chase command: ${chaseMode.command} again")
                return
            }
            ChaseMode.CommandResult.AT_HOME -> UserTextKey.CHASE_COMMAND_AT_HOME
            ChaseMode.CommandResult.TAKEN -> when (chaseMode.command) {
                ChaseCommand.AUTO -> UserTextKey.CHASE_COMMAND_AUTO
                ChaseCommand.ON -> UserTextKey.CHASE_COMMAND_ON
                ChaseCommand.OFF -> UserTextKey.CHASE_COMMAND_OFF
            }
        }
        eventLog.record(EventLevel.INFO, UserText(key))
        SystemLogger.i("SensorService", "Chase command: ${chaseMode.command}, $result")
    }

    /** Chase mode: the motion sensors, light and microphone closed; location, GNSS status and cell signal stay. Main thread. */
    private fun pauseDetection() {
        sensorManager.unregisterListener(this)
        ownVibrationWatch?.stop()
        ownVibrationWatch = null
        motionThread?.quitSafely()
        motionThread = null
        lightMonitor.stop()
        updateMicrophone(sensorBehaviour.useMicrophone, hasMicrophoneType)
        serviceStatus.setMotion(serviceStatus.motion.value.copy(isChasePaused = true))
    }

    /** The end of chase mode: every detector opens as at the service's start. Main thread. */
    private fun resumeDetection() {
        registerSensors()
        lightMonitor.start()
        applyAccess()
    }

    /**
     * Marks [update] as [alarm]'s violation, with its measured detail. The critical row, sent at once and pushed by the relay, is the violation's
     * only path to the Monitor (SIMP-NOV8.13-S2: the separate violation event reached no listener).
     */
    private fun reportViolation(update: LocationUpdate, alarm: PendingAlarms.Alarm) {
        val status = alarm.status
        val logLine = alarm.logLine
        update.status = status
        update.isCritical = true
        update.alertDetail = alarm.detail
        lastAlarmElapsedMs = SystemClock.elapsedRealtime() // Every alarm restarts the alarm window (ISSUE-NOV22.8-O136).
        // The Monitor matches an alarm with its own (ISSUE-NOV23.4-O139); a silent kind is no alarm (ISSUE-NOV25.9-O140).
        if (sensorBehaviour.allows(status)) eventLog.record(EventLevel.ALARM, logLine, kind = status.code)
        else eventLog.record(EventLevel.INFO, userText(UserTextKey.INHIBITED_ON_MONITOR, logLine), kind = status.code)
    }

    private fun startWatchdog() {
        orchestrator.launchPeriodicLoop(
            name = "forensic_watchdog",
            scope = serviceScope,
            intervalProvider = { 5000L },
            replaceRunning = false
        ) {
            renewWakeLock()
            val elapsedNanos = orchestrator.getNanosecondsSinceLastTick("sensing_loop")
            if (elapsedNanos == -1L) return@launchPeriodicLoop
            
            val elapsedMs = elapsedNanos / 1_000_000
            val threshold = max(currentIntervalMs * 3, 10000L) 
            
            if (elapsedMs > threshold) {
                eventLog.record(EventLevel.WARNING, userText(UserTextKey.LOOP_STALLED, elapsedMs / 1000))
                startSensingLoop(restart = true)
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
            .setContentTitle(getString(R.string.sensor_service_notification_title))
            .setContentText(getString(R.string.sensor_service_notification_text))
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
        private const val RESTART_NOTIFICATION_ID = 2 // The foreground service notification is 1.
        private const val WAKE_LOCK_TIMEOUT_MS = 10 * 60 * 1000L
        private const val SETUP_STATUS_CHECK_MS = 30_000L
        /** MIUI lifts its background location rule about 0.3 s after a Sensor screen comes to the front (O335). */
        private const val SCREEN_FRONT_SETTLE_MS = 2_000L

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
            eventLog.record(EventLevel.WARNING, UserText(UserTextKey.SERVICE_STOPPED_EVENT), kind = SERVICE_STOPPED_KIND)
            sayStopWord(SilenceCause.SERVICE_STOPPED) // Without the owner's STOP or a shutdown first, a forced stop.
        } else {
            SystemLogger.i("SensorService", "onDestroy before initialization")
        }
        serviceStatus.historyReader = null
        infoSource.unregister()
        acousticMonitor.stop()
        lightMonitor.stop()
        getSystemService(NotificationManager::class.java).cancel(RESTART_NOTIFICATION_ID)
        serviceScope.cancel()
        orchestrator.cancelAll()
        fixStore.clear()
        serviceStatus.markStopped()
        // A stopped Sensor leaves the relay, or it would stay joined as its ID while the process lives (ISSUE-DEC15.4-O243).
        signalingClient.disconnectAfterLastWord()
        // Off the relay, this phone no longer hears whether the duplicate lasts; its next join tells it again.
        serviceStatus.duplicateSensor.forget()
        getSystemService(NotificationManager::class.java).cancel(DUPLICATE_SENSOR_NOTIFICATION_ID)
        if (isInitialized) {
            sensorManager.unregisterListener(this)
            ownVibrationWatch?.stop()
            motionThread?.quitSafely()
            fusedLocationClient.removeLocationUpdates(locationCallback)
            if (isGnssRegistered) getSystemService(LocationManager::class.java)?.let { LocationManagerCompat.unregisterGnssStatusCallback(it, gnssCallback) }
            if (isGnssMeasurementsRegistered) getSystemService(LocationManager::class.java)?.unregisterGnssMeasurementsCallback(gnssMeasurementsCallback)
            cellSignalWatch.stop()
            try { unregisterReceiver(batteryReceiver) } catch (e: Exception) {}
            try { unregisterReceiver(lastWordReceiver) } catch (e: Exception) {}
            networkWatch.unregister()
            try { unregisterReceiver(demoReceiver) } catch (e: Exception) {}
            if (isUnlockReceiverRegistered) try { unregisterReceiver(unlockReceiver) } catch (e: Exception) {}
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                thermalListener?.let { powerManager.removeThermalStatusListener(it) }
            }
        }
        wakeLock?.let { if (it.isHeld) it.release() }
        super.onDestroy()
    }
}

/**
 * The relay address and ID the Sensor joins under, once per real change: the data store re-emits on every write
 * to any of its keys, which joined and logged "Connecting to relay" again for nothing (ISSUE-DEC25.11-O324).
 */
internal fun relayTargets(selfIds: Flow<String>, rawUrls: Flow<String?>): Flow<Pair<String, String>> =
    combine(selfIds.filter(ForensicIdentity::isValid), rawUrls) { selfId, rawUrl -> selfId to RelayConfig.resolve(rawUrl) }
        .distinctUntilChanged()
