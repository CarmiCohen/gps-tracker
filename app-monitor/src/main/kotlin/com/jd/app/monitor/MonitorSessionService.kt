package com.jd.app.monitor

import android.app.Service
import android.content.Intent
import android.os.IBinder
import com.google.firebase.messaging.FirebaseMessaging
import com.jd.core.network.ForensicIdentityManager
import com.jd.core.network.SignalingClient
import com.jd.core.network.StoreFilesBackupAgent
import com.jd.core.network.monitorViewReports
import com.jd.core.network.peerDeliveries
import com.jd.core.shared.EventLevel
import com.jd.core.shared.EventLog
import com.jd.core.shared.UserTextKey
import com.jd.core.shared.userText
import com.jd.core.shared.ForensicIdentity
import com.jd.core.shared.LinkStats
import com.jd.core.shared.PeerEventCatchUp
import com.jd.core.shared.graphSampleTimes
import com.jd.core.shared.linkUpPercent
import com.jd.core.shared.linkStateChanges
import com.jd.core.shared.RelayConfig
import com.jd.core.shared.SystemLogger
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/**
 * MonitorSessionService: active only while the user is tracking; holds the relay session of the paired Sensor.
 */
@AndroidEntryPoint
class MonitorSessionService : Service() {

    @Inject lateinit var signalingClient: SignalingClient
    @Inject lateinit var identityManager: ForensicIdentityManager
    @Inject lateinit var repository: MonitorRepository
    @Inject lateinit var dataStore: MonitorDataStore
    @Inject lateinit var alarmEngine: MonitorAlarmEngine
    @Inject lateinit var eventLog: EventLog
    @Inject lateinit var graphs: MonitorGraphs
    @Inject lateinit var setupReports: SensorSetupReports
    @Inject lateinit var driveQuestion: DriveQuestion
    @Inject lateinit var chaseCommandSender: ChaseCommandSender
    @Inject lateinit var ownTrail: OwnTrailRecorder
    @Inject lateinit var ownGnss: OwnGnss
    @Inject lateinit var locationSource: MonitorLocationSource
    @Inject lateinit var foreground: MonitorForeground
    @Inject lateinit var duplicateSensor: DuplicateSensorWarning

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var signalingJob: Job? = null
    private var networkWatch: com.jd.core.network.DefaultNetworkWatch? = null
    /** The service types this service runs with now, null before its first startForeground. */
    private var foregroundType: Int? = null

    override fun onCreate() {
        super.onCreate()
        // startForeground needs its channel even where MonitorApp did not start, such as under a test application.
        createMonitorNotificationChannels(this)
        // The settings and pairing go to a key-value backup, which never shuts the Monitor down (ISSUE-DEC30.0-O372).
        StoreFilesBackupAgent.requestOnChanges(this, serviceScope, dataStore.changes, identityManager.changes)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // A sticky restart (null intent) also comes from the background.
        startForegroundTyped(startedInBackground = intent == null || intent.getBooleanExtra(EXTRA_BACKGROUND_START, false))
        
        startSignaling()
        alarmEngine.watch(serviceScope)
        driveQuestion.watch(serviceScope) // ISSUE-NOV26.0-O163 part 1: the after-drive question
        chaseCommandSender.watch(serviceScope) // ISSUE-DEC25.16-O264: the chase command until confirmed
        ownTrail.watch(serviceScope) // ISSUE-NOV27.2-O170: the Monitor's own trail, also in the background
        ownGnss.watch(serviceScope) // ISSUE-DEC23.8-O277: the Monitor's own GNSS graphs
        
        return START_STICKY
    }

    /**
     * Starts or raises the foreground state (ISSUE-NOV27.2-O170): with the location type, so this phone's own fixes keep
     * coming in the background, when [takesLocation] allows it. An already foreground service keeps its type when a
     * later start cannot get location, and needs no new call.
     */
    private fun startForegroundTyped(startedInBackground: Boolean) {
        val notification = buildSessionNotification(this)
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q) {
            if (foregroundType == null) startForeground(1001, notification)
            foregroundType = 0
            return
        }
        val current = foregroundType
        if (current != null && (current and LOCATION_TYPE) != 0) return
        val sdkInt = android.os.Build.VERSION.SDK_INT
        val hasLocation = locationSource.hasPermission()
        val withLocation = takesLocation(sdkInt, hasLocation, locationSource.hasBackgroundPermission(), startedInBackground)
        if (hasLocation && !withLocation) {
            SystemLogger.i("MonitorService", "Started in the background without 'Allow all the time': the own trail waits for the app to be opened")
        }
        for (type in sessionForegroundTypes(sdkInt, withLocation, isForeground = current != null)) {
            try {
                startForeground(1001, notification, type)
                foregroundType = type
                SystemLogger.i("MonitorService", "Foreground, location type: ${(type and LOCATION_TYPE) != 0}")
                return
            } catch (e: Exception) {
                SystemLogger.w("MonitorService", "Foreground service type 0x${type.toString(16)} refused: ${e.message}")
            }
        }
    }

    /**
     * Runs once per service; a repeated start command must not add another relay collector (ISSUE-NOV8.5-O50). The relay
     * session follows the paired Sensor: another pairing ends the old one's and starts the new one's (ISSUE-DEC24.20-O312).
     */
    private fun startSignaling() {
        if (signalingJob?.isActive == true) return
        // A network switch reconnects at once, so a dead socket never reads as a silent Sensor (ISSUE-DEC26.2-O327).
        if (networkWatch == null) networkWatch = com.jd.core.network.DefaultNetworkWatch(this, signalingClient, eventLog).also { it.register() }
        signalingJob = serviceScope.launch {
            followPairedSensor(identityManager.targetId, onLeft = ::leaveSensor) { targetId -> followSensor(targetId) }
        }
    }

    /** Drops what belonged to the Sensor no longer followed, so the next one's starts clean. */
    private suspend fun leaveSensor(oldTargetId: String) {
        SystemLogger.i("MonitorService", "No longer following $oldTargetId")
        signalingClient.disconnect()
        graphs.clearSensor()
        setupReports.forget()
        duplicateSensor.state.forget()
        androidx.core.app.NotificationManagerCompat.from(this).cancel(DUPLICATE_SENSOR_NOTIFICATION_ID)
    }

    /** The relay session of one paired Sensor; it runs until the pairing changes or the service ends. */
    private suspend fun followSensor(targetId: String) = coroutineScope {
            identityManager.ensureIdentityGenerated(ForensicIdentity.PREFIX_MONITOR) // ISSUE-NOV8.101-O59

            // The relay also pushes the tracker's alarm rows to this phone (ISSUE-NOV10.8-O86); the token comes to
            // MonitorMessagingService.onRegistered (ISSUE-DEC29.3-O370).
            FirebaseMessaging.getInstance().register()
                .addOnFailureListener { SystemLogger.w("MonitorService", "No push token, so alarms arrive by the relay connection only: ${it.message}") }

            // The tracker enforces the user's geofence; the Monitor only delivers it (ISSUE-NOV8.13-O51).
            launch {
                peerDeliveries(dataStore.geofence, signalingClient.viewerStatusFlow).collect { config ->
                    val sent = signalingClient.sendGeofence(targetId, config)
                    SystemLogger.i("MonitorService", "Geofence rev ${config.revision} (${config.points.size} points, ${config.radiusMeters.toInt()} m) sent to $targetId: $sent")
                }
            }
            // One shared set (ISSUE-NOV22.7-O134): a newer set from the Sensor or another Monitor replaces this one.
            launch {
                signalingClient.geofenceFlow.collect { config ->
                    if (dataStore.adoptGeofence(config)) {
                        SystemLogger.i("MonitorService", "Shared geofence rev ${config.revision} taken (${config.points.size} points, ${config.radiusMeters.toInt()} m)")
                        eventLog.record(sharedHomePointsEvent(config))
                    }
                }
            }
            // One shared detection set (ISSUE-DEC23.20-O287): a newer set from the Sensor or another Monitor replaces this one's.
            launch {
                signalingClient.sensorBehaviourFlow.collect { behaviour ->
                    if (dataStore.adoptSensorBehaviour(behaviour)) {
                        SystemLogger.i("MonitorService", "Shared sensor behaviour rev ${behaviour.revision} taken")
                        eventLog.record(sharedSensorBehaviourEvent())
                    }
                }
            }
            // The Sensor's detection switches and limits are set here and sent the same way (ISSUE-NOV10.8-O83).
            launch {
                peerDeliveries(dataStore.alertSettings.map { it.sensorBehaviour() }, signalingClient.viewerStatusFlow).collect { behaviour ->
                    val sent = signalingClient.sendSensorBehaviour(targetId, behaviour)
                    SystemLogger.i("MonitorService", "Sensor behaviour rev ${behaviour.revision} sent to $targetId: $sent ($behaviour)")
                }
            }
            // The Sensor answers with what its phone setup lacks (ISSUE-NOV10.8-O83 part 2); the same report may also come
            // by push, so both roads meet in SensorSetupReports, which the screen reads (ISSUE-NOV10.8-O86).
            launch {
                signalingClient.sensorSetupFlow.filterNotNull().collect { setupReports.take(it, "relay") }
            }
            // The Sensor renamed itself: its trail and the pairing follow it, so its old ID's silence is no outage
            // (ISSUE-JAN1.2-O386). The new pairing ends this session and starts the new ID's.
            launch {
                signalingClient.sensorRenameFlow.filter { it.concerns(targetId) }.collect { rename ->
                    repository.moveSensorTrail(rename.fromId, rename.toId)
                    alarmEngine.followRename(rename)
                    if (identityManager.followRenamedTarget(rename.fromId, rename.toId)) {
                        SystemLogger.i("MonitorService", "Sensor ${rename.fromId} renamed to ${rename.toId}: following it")
                        eventLog.record(EventLevel.INFO, userText(UserTextKey.SENSOR_RENAMED_FOLLOWED, rename.fromId, rename.toId))
                    }
                }
            }
            // The relay saw two phones join as the followed Sensor (ISSUE-DEC15.4-O243).
            launch {
                signalingClient.duplicateSensorFlow.filter { isFollowedSensorNotice(it, targetId) }.collect { notice ->
                    duplicateSensor.take(this@MonitorSessionService, eventLog, notice)
                }
            }

            // The Monitor's events list also holds the paired Sensor's events (ISSUE-NOV10.8-O84); those it missed while
            // offline it asks for, however many (ISSUE-NOV15.4-O98 part 4).
            launch {
                var catchUp: PeerEventCatchUp? = null
                signalingClient.sensorEventsFlow.filter { it.trackerId == targetId }.collect { batch ->
                    // Read before the first batch merges, so its newest events do not hide the ones missed before them.
                    val sync = catchUp
                        ?: PeerEventCatchUp(PeerEventCatchUp.syncedFrom(eventLog.events.value, targetId), System::currentTimeMillis).also { catchUp = it }
                    eventLog.merge(batch.events)
                    sync.received(batch)?.let { afterMs ->
                        val sent = signalingClient.requestSensorEvents(targetId, afterMs)
                        SystemLogger.i("MonitorService", "Sensor events missed: asked for those after $afterMs: $sent")
                    }
                }
            }
            // The Sensor sends every row only while a Monitor is on screen (SIMP-NOV22.8-S2).
            launch {
                monitorViewReports(foreground.isForeground, signalingClient.isConnected).collect { isForeground ->
                    signalingClient.sendMonitorView(targetId, isForeground)
                }
            }
            launch {
                signalingClient.linkStats.linkStateChanges().collect { eventLog.record(relayLinkEvent(it.isConnected, it.changedAtMs)) }
            }

            // The paired Sensor's samples arrive while the Graphs screen asks for them; this phone samples its own link (ISSUE-NOV10.8-O84 part 3).
            launch {
                signalingClient.graphSamplesFlow.filter { it.trackerId == targetId }.collect { batch ->
                    if (batch.isSeconds) graphs.sensorSeconds.add(batch.samples) else graphs.sensor.add(batch.samples)
                }
            }
            launch {
                var previousLink: LinkStats? = null
                var previousMs = 0L
                graphSampleTimes().collect { timeMs ->
                    val link = signalingClient.linkStats.value
                    graphs.own.add(
                        monitorGraphSample(
                            timeMs,
                            linkUpPercent(previousLink, previousMs, link, timeMs),
                            link.latencyMs,
                            repository.takeRowCounts(),
                            com.jd.core.ui.readBattery(this@MonitorSessionService),
                            ownGnss.reading(timeMs)
                        )
                    )
                    previousLink = link
                    previousMs = timeMs
                }
            }

            // A new Monitor ID, set in the Setup dialog, rejoins the relay under it like a new relay (ISSUE-NOV22.7-O135).
            combine(identityManager.selfId, dataStore.relayUrl) { selfId, rawUrl -> selfId to RelayConfig.resolve(rawUrl) }
                .distinctUntilChanged()
                .collect { (selfId, url) ->
                    SystemLogger.i("MonitorService", "Connecting to relay $url as $selfId for target $targetId")
                    signalingClient.connect(
                        url = url,
                        deviceId = selfId,
                        secret = targetId // Monitor joins the target's forensic room
                    )
                }
    }

    override fun onDestroy() {
        super.onDestroy()
        alarmEngine.stop()
        networkWatch?.unregister()
        networkWatch = null
        signalingClient.disconnect()
        // Off the relay, the warning can no longer end here; the next session's join tells it again.
        duplicateSensor.state.forget()
        androidx.core.app.NotificationManagerCompat.from(this).cancel(DUPLICATE_SENSOR_NOTIFICATION_ID)
        serviceScope.cancel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val DATA_SYNC_TYPE = android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        private const val LOCATION_TYPE = android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        @android.annotation.SuppressLint("InlinedApi") // A compile-time int, inlined; used only on API 34+.
        private const val REMOTE_MESSAGING_TYPE = android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_REMOTE_MESSAGING
        private const val EXTRA_BACKGROUND_START = "com.jd.app.monitor.BACKGROUND_START"

        /** The start used by the boot receiver and the push, both from the background (ISSUE-NOV29.36-O176). */
        fun backgroundStartIntent(context: android.content.Context): Intent =
            Intent(context, MonitorSessionService::class.java).putExtra(EXTRA_BACKGROUND_START, true)

        /**
         * Whether a start may take the location type (ISSUE-NOV29.36-O176). From the background (boot, push, sticky
         * restart) Android 11+ gives a location service fixes only with `Allow all the time`, and Android 14+ refuses the
         * type outright; without it the service leaves location out, so the next start from the screen adds it.
         */
        internal fun takesLocation(sdkInt: Int, hasLocationPermission: Boolean, hasBackgroundLocation: Boolean, startedInBackground: Boolean): Boolean =
            hasLocationPermission && (!startedInBackground || hasBackgroundLocation || sdkInt < android.os.Build.VERSION_CODES.R)

        /**
         * The service types to try in order (ISSUE-NOV27.2-O170): with location first when [takesLocation] allows it,
         * then the base type alone, which an already foreground service does not need again. The base is
         * `remoteMessaging` on API 34+, as in the Sensor: Android 15 forbids a `dataSync` start from `BOOT_COMPLETED`
         * for `targetSdk` 35+ and limits it to 6 hours a day (ISSUE-NOV27.30-O172); below API 34 it is `dataSync`.
         */
        internal fun sessionForegroundTypes(sdkInt: Int, withLocation: Boolean, isForeground: Boolean): List<Int> = buildList {
            val base = if (sdkInt >= android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE) REMOTE_MESSAGING_TYPE else DATA_SYNC_TYPE
            if (withLocation) add(base or LOCATION_TYPE)
            if (!isForeground) add(base)
        }
    }
}
