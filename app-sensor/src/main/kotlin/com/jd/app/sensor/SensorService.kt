package com.jd.app.sensor

import android.Manifest
import android.app.ActivityManager
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.SensorManager
import android.os.Build
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.google.android.gms.location.*
import com.jd.core.network.SignalingClient
import com.jd.core.network.StoreFilesBackupAgent
import com.jd.core.shared.*
import com.jd.core.ui.getAppVersionName
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import javax.inject.Inject
import java.io.File
import kotlin.math.max

/**
 * SensorService: the Sensor's foreground service: the sensing loop and its row, wired to the feature holders that do
 * the rest (ISSUE-DEC27.16-O352 (19)). Registrations that need a permission wait until it is granted.
 */
@AndroidEntryPoint
class SensorService : Service() {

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

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var wakeLock: PowerManager.WakeLock? = null
    private var isMuzzled = false
    private var isInitialized = false
    // The movement check and the Monitor user's Home Points, enforced here so the Monitor does no per-fix work (ISSUE-NOV8.13-O51).
    private val homeArea = HomeAreaWatch()
    private var isReportingNoFix = false // Sensing loop only; logs each change between a current fix and NO_FIX.

    @Volatile private var currentIntervalMs = 1000L // Set by refreshSamplingRate on any thread, read by the sensing loop.
    private val sequenceIdCounter = java.util.concurrent.atomic.AtomicLong(0L)
    private var initJob: Job? = null

    private val power = PowerWatch()
    // When the level conditions began, sent so the Monitor's alarm tells it (ISSUE-DEC27.12-O349); judged by the sensing loop.
    private val levelSpells = LevelSpells()
    private val acousticMonitor = AcousticMonitor(
        onAlert = { level, floor -> alarms.queue(RowStatus.ACOUSTIC_ALERT, acousticAlertText(level, floor)) },
        onState = { serviceStatus.setMicrophone(it) }
    )

    // The satellites for the Info and the rows, the sky and gain for the GPS-only jamming check.
    private val gnssWatch by lazy { SensorGnss(this, eventLog, fixStore, serviceStatus) }
    // The jamming check (ISSUE-DEC1.2-O184): the cellular level, and the watch fed on the sensing loop only.
    private val cellSignalWatch by lazy { CellSignalWatch(this) }
    // A sky fall the receiver's measurements do not share is logged, not alarmed (ISSUE-DEC31.2-O380).
    private val jammingAlerts = JammingAlerts(skyWatch = GpsOnlyJammingWatch { fall ->
        SystemLogger.i("Location", "GNSS status fell, the measurements did not (no jammer): ${fall.text}")
        gnssWatch.skyTrace.mark("no jammer: ${fall.text}", SystemClock.elapsedRealtime()) // ISSUE-JAN1.11-O388
    })
    // The light detection (ISSUE-NOV22.4-O130), created with the sensor manager; it runs while light detection is on.
    private lateinit var lightMonitor: LightMonitor

    // The feature holders, made in onCreate once Hilt has injected the fields.
    private lateinit var alarms: SensorAlarms
    private lateinit var motion: SensorMotion
    private lateinit var chase: SensorChase
    private lateinit var relayLink: SensorRelayLink
    private lateinit var setupReports: SensorSetupReports
    private lateinit var infoFeed: SensorInfoFeed
    private lateinit var graphFeed: SensorGraphFeed
    private lateinit var access: SensorAccess
    private lateinit var broadcasts: SensorBroadcasts
    private lateinit var settings: SensorMonitorSettings

    private val locationCallback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            result.lastLocation?.let { location ->
                fixStore.publish(location)
                refreshSamplingRate()
            }
        }
    }

    // The seat (ISSUE-DEC1.6-O188): its live decoder, teach mode, retraining, verdicts and decoder-driven sit alarm,
    // in its own class so the wiring is tested (ISSUE-DEC9.6-O225). Its files are on external storage, so it is made
    // at the phone's first unlock since its start, null until then (ISSUE-DEC24.20-O313).
    @Volatile private var sensorSeat: SensorSeat? = null

    /** A Monitor's teach page and its verdicts on the seat's events go to the seat; before the first unlock, nowhere. */
    private fun setupSeatMessages() {
        signalingClient.seatTeachFlow.onEach { sensorSeat?.onTeachRequest(it) }.launchIn(serviceScope)
        signalingClient.seatVerdictFlow.onEach { sensorSeat?.onVerdictRequest(it) }.launchIn(serviceScope)
    }

    override fun onCreate() {
        super.onCreate()
        SystemLogger.i("SensorService", "onCreate called. Version: ${getAppVersionName(this)}")

        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        lightMonitor = LightMonitor(sensorManager, CameraLightMeter(this)) { lux, referenceLux, saturated -> alarms.queue(RowStatus.LIGHT_ALERT, lightAlertText(lux, referenceLux, saturated)) }
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
        createParts()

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
                homeArea.restore(sensorDataStore.homeBreached.first()) // Before the first fix (ISSUE-DEC2.11-O194).
                chase.restore(sensorDataStore.chaseCommand.first()) // ISSUE-DEC25.16-O264
                levelSpells.restore(sensorDataStore.levelSpells.first(), System.currentTimeMillis()) // ISSUE-DEC27.12-O349
                SystemLogger.i("SensorService", "ForensicBuffer initialized asynchronously. Next seq: ${sequenceIdCounter.get()}")
            } catch (e: Exception) {
                SystemLogger.e("SensorService", "Async ForensicBuffer initialization failed: ${e.message}")
            }
        }

        // The settings and pairing go to a key-value backup, which never shuts this service down (ISSUE-DEC30.0-O372).
        StoreFilesBackupAgent.requestOnChanges(this, serviceScope, sensorDataStore.changes, identityManager.changes)
    }

    /** The feature holders, each given only what it uses; the service's state reaches them through lambdas. */
    private fun createParts() {
        val behaviour = { settings.behaviour }
        val seat = { sensorSeat }
        alarms = SensorAlarms(eventLog, behaviour) { orchestrator.preemptLoop("sensing_loop") }
        chase = SensorChase(
            signalingClient, sensorDataStore, fixStore, eventLog, power,
            isHomeBreached = { homeArea.isBreached },
            preemptLoop = { orchestrator.preemptLoop(it) },
            pauseDetection = ::pauseDetection,
            resumeDetection = ::resumeDetection,
            startLocationUpdates = ::startLocationUpdates,
            refreshSamplingRate = { refreshSamplingRate(preempt = false) }
        )
        motion = SensorMotion(this, sensorManager, serviceStatus, eventLog, alarms, seat, isChaseOn = { chase.isOn }) {
            orchestrator.preemptLoop("sensing_loop")
        }
        relayLink = SensorRelayLink(this, signalingClient, identityManager, sensorDataStore, serviceStatus, eventLog, behaviour)
        setupReports = SensorSetupReports(
            this, signalingClient, sensorDataStore, serviceStatus, eventLog,
            hasLightSensor = { lightMonitor.hasSensor }, isMonitorOnline = { relayLink.isMonitorOnline }
        )
        infoFeed = SensorInfoFeed(
            this, signalingClient, serviceStatus, fixStore, homeArea, gnssWatch, relayLink, motion.sentinel, acousticMonitor, lightMonitor, behaviour
        )
        graphFeed = SensorGraphFeed(
            signalingClient, graphHistory, secondHistory, eventLog, fixStore, power, gnssWatch, homeArea, motion, acousticMonitor, lightMonitor, seat
        )
        access = SensorAccess(
            this, serviceStatus, eventLog, acousticMonitor, lightMonitor,
            isChaseOn = { chase.isOn },
            useMicrophone = { if (settings.isBehaviourRead) settings.behaviour.useMicrophone else null },
            startLocationUpdates = ::startLocationUpdates
        )
        broadcasts = SensorBroadcasts(this, signalingClient, eventLog, power, motion.featureBuffer, seat, jammingAlerts::stop) { refreshSamplingRate() }
        settings = SensorMonitorSettings(signalingClient, sensorDataStore, eventLog, homeArea, setupReports, relayLink, ::applyBehaviour)
    }

    private fun initializeServiceComponents() {
        if (isInitialized) return

        SystemLogger.i("SensorService", "Initializing hardware components post-permission verification.")

        broadcasts.register()
        acquireWakeLock()
        setupBackfillListener()
        settings.start(serviceScope)
        setupSequenceFloor()
        gnssWatch.startWatch(serviceScope)
        setupReports.start(serviceScope)
        relayLink.start(serviceScope)
        infoFeed.answerRequests(serviceScope)
        setupSeatMessages()
        chase.listen(serviceScope)
        graphFeed.start(serviceScope)
        broadcasts.whenUnlocked(::startSeat)
        startMotion()
        startLocationUpdates()
        cellSignalWatch.start()
        relayLink.connect(serviceScope)
        infoSource.register(infoFeed::build)

        isInitialized = true
        val bootTimeMs = System.currentTimeMillis() - SystemClock.elapsedRealtime()
        eventLog.recordFrom { events -> unrecordedStopEvent(events, bootTimeMs, ::processExits) }
        eventLog.record(EventLevel.INFO, serviceStartedText(getAppVersionName(this)), kind = SERVICE_STARTED_KIND)
        val startMs = try { SystemClock.elapsedRealtime() } catch (_: Throwable) { System.currentTimeMillis() }
        serviceStatus.markRunning(startMs)
    }

    /** The seat starts once external storage is open: at once, or at the first unlock after a reboot. */
    private fun startSeat() {
        SystemLogger.i("SensorService", "Phone unlocked since its start: the seat starts")
        sensorSeat = SensorSeat(
            modelsDir = { File(getExternalFilesDir(null) ?: filesDir, "models") },
            events = eventLog,
            motion = motion.sentinel,
            seatedRows = motion.seatedRows,
            scope = serviceScope,
            sendSitAlert = { alarms.queue(RowStatus.SIT_ALERT, it) },
            elapsedMs = SystemClock::elapsedRealtime
        ).also { it.start() }
    }

    /** The motion sensors; while the phone rings, noise and light pause with vibration (ISSUE-NOV9.2-O62). Main thread. */
    private fun startMotion() {
        motion.start(serviceScope) { isOwn ->
            acousticMonitor.isOwnSoundActive = isOwn
            lightMonitor.isOwnLightActive = isOwn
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

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_SERVICE) {
            SystemLogger.i("SensorService", "Stop action received via intent. Stopping service...")
            broadcasts.sayStopWord(SilenceCause.OWNER_STOP) // The Monitor raises the forced disconnection (ISSUE-DEC24.20-O314).
            stopSelf()
            return START_NOT_STICKY
        }

        SystemLogger.i("SensorService", "onStartCommand received. Handling FGS activation...")
        if (intent?.action == ACTION_RESTORE_ACCESS) {
            // A notification tap lets a background-started service take location and microphone (ISSUE-NOV8.103-O60).
            SystemLogger.i("SensorService", "Restart notification tapped: taking location and microphone")
        }

        if (hasRequiredSensorPermissions(this)) {
            val start = access.startForeground()
            if (start == null) {
                SystemLogger.e("SensorService", "No foreground service type allowed. Self-stopping.")
                stopSelf()
                return START_NOT_STICKY
            }
            initializeServiceComponents()
            access.applyStart(start)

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

    /** The detection settings the Monitor set, applied to the detectors; each kind is detected (ISSUE-NOV25.9-O140). */
    private suspend fun applyBehaviour(behaviour: SensorBehaviour, previous: SensorBehaviour, isFirstRead: Boolean) {
        motion.sentinel.tiltThresholdDegrees = tiltThresholdForSensitivity(behaviour.tiltSensitivity)
        motion.sentinel.vibrationThreshold = vibrationThresholdForSensitivity(behaviour.vibrationSensitivity)
        acousticMonitor.jumpDb = noiseJumpForSensitivity(behaviour.noiseSensitivity)
        lightMonitor.riseRatio = lightRatioForSensitivity(behaviour.lightSensitivity)
        if (isFirstRead || behaviour.useMicrophone != previous.useMicrophone) withContext(Dispatchers.Main) { access.apply() }
        // Light needs no permission: it always runs, from the first read of the stored behaviour (ISSUE-NOV25.9-O140).
        if (isFirstRead && !chase.isOn) {
            lightMonitor.start()
            if (!lightMonitor.hasSensor) SystemLogger.w("Light", "No light sensor: light detection cannot run")
        }
    }

    /** A fix every 5 s, or as fast as one a second; in chase mode one per chase step (ISSUE-DEC22.7-O264). A new request replaces the last. */
    private fun startLocationUpdates() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return

        val step = chase.stepMs
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, step ?: 5000L)
            .setMinUpdateIntervalMillis(step ?: 1000L)
            .build()

        try {
            fusedLocationClient.requestLocationUpdates(request, locationCallback, Looper.getMainLooper())
        } catch (e: SecurityException) {
            SystemLogger.e("Location", "SecurityException during location updates: ${e.message}")
        }
        gnssWatch.register()
    }

    /**
     * Sets the row clock. [preempt] starts the next tick now; the sensing loop itself passes false, since it reads the
     * new interval right after its tick anyway.
     */
    private fun refreshSamplingRate(preempt: Boolean = true) {
        val speed = fixStore.location?.takeIf { it.hasSpeed() }?.speed ?: 0f
        val isAlarmed = SensingEngine.isInAlarmWindow(alarms.lastAlarmElapsedMs, SystemClock.elapsedRealtime())
        val reading = power.reading
        val newInterval = chase.stepMs ?: SensingEngine.getOptimalIntervalMs(
            currentTemp = reading.tempCelsius,
            batteryLevel = reading.batteryLevel,
            isMoving = fixStore.isMoving, // Debounced, not one fix's speed (ISSUE-NOV25.25-O162).
            isAlarmed = isAlarmed
        )

        if (newInterval != currentIntervalMs) {
            SystemLogger.i("SensorService", "Sampling Updated: ${newInterval}ms (Speed: ${speed}m/s, moving: ${fixStore.isMoving}, Bat: ${reading.batteryLevel?.let { "$it%" } ?: "unknown"}, Temp: ${reading.tempCelsius?.let { "${it}C" } ?: "unknown"}, Alarm window: $isAlarmed)")
            currentIntervalMs = newInterval
            if (preempt) orchestrator.preemptLoop("sensing_loop")
        }
    }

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
            try {
                val update = buildRow()
                forensicBuffer.writeTrace(update)
                relayLink.sendRow(update, chase, currentIntervalMs)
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
     * The tick's row, built once from what the tick read, so no field is left over from the previous row and none is
     * changed after (ISSUE-DEC28.16-O364). The tick's judgments run here: the fix, the home area, the level spells, chase
     * mode, the jamming check and the one alarm the row carries. Sensing loop only.
     */
    private suspend fun buildRow(): LocationUpdate {
        val sentinel = motion.sentinel
        val accel = motion.lastAccel
        val gravity = sentinel.gravity() ?: DoubleArray(3)
        val worldAccel = SensingEngine.rotateToWorldSpace(
            accel[0], accel[1], accel[2],
            gravity[0], gravity[1], gravity[2]
        )
        val timestamp = System.currentTimeMillis()
        val monotonicNanos = System.nanoTime()
        val sequenceId = sequenceIdCounter.getAndIncrement()
        serviceStatus.setNextSequence(sequenceId + 1) // For the settings file (ISSUE-NOV10.8-O80).
        val reading = power.reading
        // For the Monitor's Info now and the graphs later (ISSUE-NOV10.8-O84 part 2); unknown without GNSS status.
        val satellites = gnssWatch.satellites.takeIf { gnssWatch.isStatusRegistered }
        val gnss = satellites?.let(::gnssSummary)
        val gnssCn0DbHz = satellites?.let(::medianCn0DbHz)
        val cell = cellSignalWatch.level
        val heldBack = alarms.takeHeldBack() // ISSUE-NOV25.9-O140
        var isCritical = false
        val isSeated = sentinel.isSeated // Read before the stamp.
        val seated = motion.seatedRows.take(isSeated, SystemClock.elapsedRealtime()) // ISSUE-NOV29.4-O173
        if (seated.hasEnd) {
            isCritical = true
            SystemLogger.i("Motion", "Sitting period end sent on row $sequenceId: seated ${seated.sitForMs} ms, ended ${seated.sitAgoMs} ms ago")
        }

        // A fix older than the store's window (chase mode: its step and a margin) is no longer the current position: send NO_FIX without one.
        val fixCurrentMs = fixStore.currentMs.value
        val currentFix = fixStore.currentLocation()
        if ((currentFix == null) != isReportingNoFix) {
            isReportingNoFix = currentFix == null
            if (isReportingNoFix) {
                eventLog.record(EventLevel.WARNING, userText(UserTextKey.NO_GPS_FIX, fixCurrentMs / 1000))
            } else {
                eventLog.record(EventLevel.INFO, UserText(UserTextKey.GPS_FIX_AGAIN))
            }
        }
        val speed = currentFix?.takeIf { it.hasSpeed() }?.speed ?: -1f
        val home = currentFix?.let { judgeHomeArea(HomeFix(it.latitude, it.longitude, it.accuracy, speed, it.elapsedRealtimeNanos)) }
        if (home?.isBreachEnded == true) isCritical = true // The return is sent and pushed at once (ISSUE-DEC2.11-O194).
        val levelSince = judgeLevelSpells(timestamp, hasFix = currentFix != null)
        if (chase.apply()) isCritical = true // The Monitor learns of the change at once.
        // A jump only filters the home area and marks the map, never an alarm (ISSUE-DEC26.5-O338).
        val jump = jumpMark(home?.verdict)
        jump?.let { eventLog.record(EventLevel.INFO, userText(UserTextKey.QUIET_JUMP, it.status, it.reason)) }

        // Still: rested by the motion sentinel and not moving by GPS (ISSUE-DEC1.2-O184); the sky (ISSUE-DEC24.6-O296).
        val radioAtMs = SystemClock.elapsedRealtime()
        val isStill = sentinel.isArmed && !fixStore.isMoving
        val pressureHpa = sentinel.pressureHpa?.toFloat()
        val radio = RadioSample(radioAtMs, gnssCn0DbHz, cell.dbm, cell.isNoService, isStill, pressureHpa)
        val sky = SkySample(
            radioAtMs, gnssWatch.skyReport.freshAt(radioAtMs), gnssWatch.gainReport.freshAt(radioAtMs).orEmpty(), isStill, pressureHpa,
            gnssWatch.measuredReport.freshAt(radioAtMs)
        )
        jammingAlerts.onSample(radio, sky)?.let {
            gnssWatch.skyTrace.mark("jamming alarm: $it", radioAtMs) // ISSUE-JAN1.11-O388
            alarms.queue(RowStatus.JAMMING_ALERT, userText(UserTextKey.JAMMING_SUSPECTED, it))
        }

        val alarm = alarms.takeForTick(home?.breach)

        return LocationUpdate(
            lat = currentFix?.latitude ?: 0.0,
            lng = currentFix?.longitude ?: 0.0,
            accuracy = currentFix?.accuracy ?: 0f,
            speed = speed,
            bearing = currentFix?.bearing ?: 0f,
            altitude = currentFix?.altitude ?: 0.0,
            timestamp = timestamp,
            monotonicNanos = monotonicNanos,
            sequenceId = sequenceId,
            isCharging = reading.isCharging,
            isPluggedIn = reading.isPluggedIn,
            batteryLevel = reading.batteryLevel,
            cellDbm = cell.dbm,
            isCellNoService = cell.isNoService,
            gnssCn0DbHz = gnssCn0DbHz,
            tempCelsius = reading.tempCelsius,
            status = alarm?.status ?: jump?.let { RowStatus.of(it.status) } ?: if (currentFix == null) RowStatus.NO_FIX else RowStatus.VALID,
            isNoiseDetectionOff = serviceStatus.microphone.value.isNoiseDetectionOff, // ISSUE-NOV8.103-O60
            isCritical = isCritical || alarm != null,
            satsUsed = gnss?.used ?: -1,
            satsInView = gnss?.inView ?: -1,
            meanCn0DbHz = gnss?.meanCn0DbHz,
            noiseDbfs = acousticMonitor.levelDbfs?.toFloat(),
            lightLux = lightMonitor.lux?.toFloat(), // SIMP-NOV22.4-S1
            vibrationG = worldAccel[0].toFloat(),
            isSeated = seated.isSeated,
            isFeltAtRest = sentinel.isFeltAtRest(SystemClock.elapsedRealtime()), // Sensor time (ISSUE-JAN1.11-O389).
            sitForMs = seated.sitForMs,
            sitAgoMs = seated.sitAgoMs,
            heldBackAlerts = heldBack,
            isHomeBreached = homeArea.isBreached,
            isChaseMode = chase.isOn,
            chaseCommand = chase.command,
            alertDetail = alarm?.detail,
            levelSince = levelSince
        )
    }

    /** Judges a new fix's movement and home area; stores a changed breach and logs its events. Sensing loop only. */
    private fun judgeHomeArea(fix: HomeFix): HomeAreaWatch.Judgment {
        val judgment = homeArea.judge(fix, motion.sentinel.restMark())
        judgment.breachChangedTo?.let { isBreached -> serviceScope.launch(Dispatchers.IO) { sensorDataStore.saveHomeBreached(isBreached) } }
        judgment.events.forEach { eventLog.record(EventLevel.INFO, it) }
        return judgment
    }

    /** The open level spells for the row (ISSUE-DEC27.12-O349), stored when they changed. Sensing loop only. */
    private fun judgeLevelSpells(nowMs: Long, hasFix: Boolean): Map<LevelCondition, LevelSince> {
        val (spells, isChanged) = levelSpells.judgeRow(hasFix, power, nowMs)
        if (isChanged) serviceScope.launch(Dispatchers.IO) { sensorDataStore.saveLevelSpells(spells) }
        return spells
    }

    /** Chase mode: the motion sensors, light and microphone closed; location, GNSS status and cell signal stay. Main thread. */
    private fun pauseDetection() {
        motion.stop()
        lightMonitor.stop()
        access.updateMicrophone()
        serviceStatus.setMotion(serviceStatus.motion.value.copy(isChasePaused = true))
    }

    /** The end of chase mode: every detector opens as at the service's start. Main thread. */
    private fun resumeDetection() {
        startMotion()
        lightMonitor.start()
        access.apply()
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

    override fun onBind(intent: Intent?): IBinder? = null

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
        private const val WAKE_LOCK_TIMEOUT_MS = 10 * 60 * 1000L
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
            broadcasts.sayStopWord(SilenceCause.SERVICE_STOPPED) // Without the owner's STOP or a shutdown first, a forced stop.
        } else {
            SystemLogger.i("SensorService", "onDestroy before initialization")
        }
        serviceStatus.historyReader = null
        infoSource.unregister()
        acousticMonitor.stop()
        lightMonitor.stop()
        access.cancelRestartNotification()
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
            motion.stop()
            fusedLocationClient.removeLocationUpdates(locationCallback)
            gnssWatch.unregister()
            cellSignalWatch.stop()
            broadcasts.unregister()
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
