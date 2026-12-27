package com.jd.app.monitor

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jd.core.network.ForensicIdentityManager
import com.jd.core.network.SignalingClient
import com.jd.core.shared.AlertSettings
import com.jd.core.shared.EventEntry
import com.jd.core.shared.EventLevel
import com.jd.core.shared.FILE_SAVED_LEVEL
import com.jd.core.shared.SETTINGS_EVENT_LEVEL
import com.jd.core.shared.USER_ACTION_LEVEL
import com.jd.core.shared.relayUrlSetText
import com.jd.core.shared.EventLog
import com.jd.core.shared.ForensicIdentity
import com.jd.core.shared.ViewPeriod
import com.jd.core.shared.GRAPH_REQUEST_INTERVAL_MS
import com.jd.core.shared.GRAPH_SECONDS_REQUEST_INTERVAL_MS
import com.jd.core.shared.GraphScreenState
import com.jd.core.shared.GraphWindow
import kotlinx.coroutines.flow.update
import com.jd.core.shared.graphScreenClock
import com.jd.core.shared.monitorGraphScreen
import com.jd.core.shared.GeofenceConfig
import com.jd.core.shared.HomePoint
import com.jd.core.shared.InfoScreenState
import com.jd.core.shared.SENSOR_INFO_REQUEST_INTERVAL_MS
import com.jd.core.shared.LocationUpdate
import com.jd.core.shared.RelayConfig
import com.jd.core.shared.SensorSetupReport
import com.jd.core.shared.UserText
import com.jd.core.shared.UserTextArg
import com.jd.core.shared.UserTextKey
import com.jd.core.shared.userText
import com.jd.core.shared.userTextArg
import com.jd.core.shared.settingsFileName
import com.jd.core.shared.atUiRate
import com.jd.core.shared.hasPosition
import com.jd.core.ui.HudLed
import com.jd.core.ui.HudState
import com.jd.core.ui.gpsLed
import com.jd.core.ui.isSatelliteFix
import com.jd.core.ui.ownLeds
import com.jd.core.ui.peerLed
import com.jd.core.ui.relayLinkUp
import com.jd.core.ui.remoteGpsLed
import com.jd.core.ui.getAppVersionName
import com.jd.core.ui.texts
import com.jd.core.ui.metersPerSecondToKmh
import com.jd.core.ui.motionState
import com.jd.core.shared.MovementTracker
import com.jd.core.shared.asksAfterDrive
import com.jd.core.ui.isLocationProviderEnabled
import com.jd.core.ui.isNetworkAvailable
import com.jd.core.ui.readBattery
import com.jd.core.ui.readPhoneState
import com.jd.core.ui.withLocalReadings
import com.jd.core.ui.MONITOR_SPEED_VALID_MS
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Returns this update only if it came from [deviceId], so another device's data is never displayed. */
fun LocationUpdate?.ifFrom(deviceId: String?): LocationUpdate? = this?.takeIf { it.deviceId == deviceId }

@HiltViewModel
class MonitorViewModel @Inject constructor(
    private val repository: MonitorRepository,
    private val identityManager: ForensicIdentityManager,
    private val signalingClient: SignalingClient,
    private val dataStore: MonitorDataStore,
    private val locationSource: MonitorLocationSource,
    private val alarmEngine: MonitorAlarmEngine,
    private val eventLog: EventLog,
    private val graphs: MonitorGraphs,
    private val settingsTransfer: MonitorSettingsTransfer,
    private val trailTransfer: MonitorTrailTransfer,
    private val setupReports: SensorSetupReports,
    private val driveQuestion: DriveQuestion,
    private val chaseCommandSender: ChaseCommandSender,
    duplicateSensorWarning: DuplicateSensorWarning,
    @param:ApplicationContext private val context: Context
) : ViewModel() {

    /** Two phones connected as the followed Sensor, for the red banner (ISSUE-DEC15.4-O243). */
    val duplicateSensor: StateFlow<com.jd.core.shared.DuplicateSensorNotice?> = duplicateSensorWarning.state.shown

    private val _transferMessages = MutableSharedFlow<UserText>(extraBufferCapacity = 1)

    /**
     * The outcome of each settings or trail file action, shown once as a toast (ISSUE-NOV10.8-O80), in the screen's
     * language (ISSUE-NOV25.22-O152).
     */
    val transferMessages: SharedFlow<UserText> = _transferMessages.asSharedFlow()

    private val _dayFileProblems = MutableSharedFlow<List<UserTextArg>>(extraBufferCapacity = 1)

    /** The problem of each day file the map could not show, shown once as a toast ([dayFilesNotShownText]). */
    val dayFileProblems: SharedFlow<List<UserTextArg>> = _dayFileProblems.asSharedFlow()

    /** The name the file picker suggests for an export. */
    fun exportFileName(): String =
        settingsFileName(com.jd.core.shared.MONITOR_SETTINGS_LETTER + copyLetter, System.currentTimeMillis())

    /** Empty for the first Monitor, `B` for a second copy on this phone (ISSUE-DEC17.8-O253). */
    private val copyLetter = monitorCopyLetter(context.packageName)

    /**
     * [savedTo] is the shown path when the file went straight to the GPS-Tracker folder (Nov19.3). The event is a
     * DETAIL one, listed under All (ISSUE-NOV25.12-O142), like the trails saved.
     */
    fun exportSettings(uri: Uri, savedTo: String? = null) {
        viewModelScope.launch {
            val message = try {
                val file = settingsTransfer.export(uri)
                settingsExported(file.geofence.points.size, file.trails.size, savedTo)
                    .also { eventLog.record(FILE_SAVED_LEVEL, it.event) }.toast
            } catch (e: Exception) {
                failure(UserTextKey.EXPORT_FAILED, e)
            }
            _transferMessages.emit(message)
        }
    }

    fun importSettings(uri: Uri) {
        viewModelScope.launch {
            val pairedBefore = pairing.value?.trackerId
            val message = try {
                val file = settingsTransfer.import(uri)
                // Another Sensor's samples must not mix with the imported one's (ISSUE-NOV10.8-O84 part 3).
                if (file.trackerId != pairedBefore) graphs.clearSensor()
                settingsImported(file.trackerId, file.geofence.points.size, file.trails.size)
                    .also { eventLog.record(SETTINGS_EVENT_LEVEL, it) }
            } catch (e: Exception) {
                failure(UserTextKey.IMPORT_FAILED, e)
            }
            _transferMessages.emit(message)
        }
    }

    /** The name the file picker suggests for the map's SAVE (ISSUE-NOV17.7-O107). */
    fun suggestedTrailFileName(): String = trailFileName(System.currentTimeMillis(), copyLetter)

    fun saveTrails(uri: Uri, savedTo: String? = null) {
        viewModelScope.launch {
            val message = try {
                trailsSaved(trailTransfer.save(uri).trails.size, savedTo)
                    .also { eventLog.record(FILE_SAVED_LEVEL, it.event) }.toast // ISSUE-NOV25.12-O142
            } catch (e: Exception) {
                failure(UserTextKey.TRAIL_SAVE_FAILED, e)
            }
            _transferMessages.emit(message)
        }
    }

    fun loadTrails(uri: Uri) {
        viewModelScope.launch {
            val message = try {
                val file = trailTransfer.load(uri)
                val other = file.trackerId?.takeIf { it != pairing.value?.trackerId }
                trailsLoaded(file.trails.size, other).also { eventLog.record(USER_ACTION_LEVEL, it) }
            } catch (e: Exception) {
                failure(UserTextKey.TRAIL_LOAD_FAILED, e)
            }
            _transferMessages.emit(message)
        }
    }

    // The saved days opened on the map, whole; the map gets them thinned together (ISSUE-NOV25.22-O145).
    private val openedDays = MutableStateFlow<List<ViewedDay>>(emptyList())

    /** The saved days the map shows instead of the live trails, thinned to [VIEW_MAX_POINTS]; empty for the live map. */
    val viewedDays: StateFlow<List<ViewedDay>> = openedDays
        .map { thinViewedDays(it) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Adds the trail files at [uris] to the map's view of saved days; nothing is stored. */
    fun viewDayFiles(uris: List<Uri>) {
        viewModelScope.launch {
            val added = mutableListOf<ViewedDay>()
            val problems = mutableListOf<UserTextArg>()
            for (uri in uris) {
                try {
                    viewedDayOf(trailTransfer.read(uri).trails)?.let(added::add) ?: problems.add(UserTextArg.of(UserTextKey.DAY_FILE_WITHOUT_POINTS))
                } catch (e: Exception) {
                    problems.add(e.userTextArg())
                }
            }
            openedDays.update { withViewedDays(it, added) }
            if (added.isNotEmpty()) eventLog.record(USER_ACTION_LEVEL, userText(UserTextKey.DAY_FILES_SHOWN, added.size))
            if (problems.isNotEmpty()) _dayFileProblems.emit(problems)
        }
    }

    fun closeDayView() {
        if (openedDays.getAndUpdate { emptyList() }.isNotEmpty()) eventLog.record(USER_ACTION_LEVEL, userText(UserTextKey.DAY_VIEW_CLOSED))
    }

    /** The daily trail archive's folder (ISSUE-NOV25.22-O145), null until the user picks one. */
    val archiveFolder: StateFlow<String?> = dataStore.archiveFolder.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Keeps the access to the picked folder across restarts and gives up the one of the folder before. */
    fun setArchiveFolder(uri: Uri) {
        viewModelScope.launch {
            val flags = android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            val message = try {
                context.contentResolver.takePersistableUriPermission(uri, flags)
                archiveFolder.value?.let(Uri::parse)?.takeIf { it != uri }?.let { old ->
                    runCatching { context.contentResolver.releasePersistableUriPermission(old, flags) }
                }
                dataStore.saveArchiveFolder(uri.toString())
                userText(UserTextKey.ARCHIVE_FOLDER_SET, archiveFolderName(uri.toString())).also { eventLog.record(SETTINGS_EVENT_LEVEL, it) }
            } catch (e: Exception) {
                failure(UserTextKey.ARCHIVE_FOLDER_NOT_SET, e)
            }
            _transferMessages.emit(message)
        }
    }

    /** What the map CLEAR dialog's [choice] would delete (ISSUE-NOV27.1-O167). */
    suspend fun countTrailClear(choice: TrailClearChoice): TrailClearCount = repository.countTrailClear(choice)

    /**
     * The map's CLEAR: the stored rows of [choice] go, and the Sensor's older rows stay away (ISSUE-NOV17.7-O107,
     * ISSUE-NOV27.1-O167); Events names the kept span and the rows deleted.
     */
    fun clearTrails(choice: TrailClearChoice) {
        viewModelScope.launch {
            val deleted = repository.clearTrail(pairing.value?.trackerId, choice)
            eventLog.record(USER_ACTION_LEVEL, choice.eventText(deleted))
        }
    }

    /** A failed file action's text of [key], recorded as a WARNING. */
    private fun failure(key: UserTextKey, e: Exception): UserText =
        userText(key, e.userTextArg()).also { eventLog.record(EventLevel.WARNING, it) }

    /** This phone's events and the paired Sensor's, oldest first (ISSUE-NOV10.8-O84). */
    val events: StateFlow<List<EventEntry>> = eventLog.events

    /** Empties the log, which then holds only that it was cleared (ISSUE-DEC27.10-O345). */
    fun clearEvents() {
        eventLog.clear()
        eventLog.record(USER_ACTION_LEVEL, userText(UserTextKey.EVENTS_CLEARED))
    }

    /**
     * The stored pairing; null only until it has been read. The ViewModel outlives Activity recreation,
     * so a recreated screen sees the pairing at once instead of a placeholder (ISSUE-NOV8.5-O50).
     */
    val pairing: StateFlow<Pairing?> = identityManager.targetId
        .map { Pairing(it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val selfId = identityManager.selfId

    val relayUrl: StateFlow<String> = dataStore.relayUrl
        .map { RelayConfig.resolve(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), RelayConfig.DEFAULT_URL)

    val alertSettings: StateFlow<AlertSettings> = dataStore.alertSettings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AlertSettings())

    /**
     * The after-drive question of the paired Sensor (ISSUE-NOV26.0-O163 part 1); hidden once a car seat is in use,
     * chosen here or on the SEAT PLACEMENT screen.
     */
    val driveQuestionShown: StateFlow<DriveEnd?> =
        combine(driveQuestion.pending, dataStore.alertSettings, identityManager.targetId) { pending, settings, target ->
            pending?.takeIf { it.trackerId == target && settings.asksAfterDrive() }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    /** The question answered: kept, or switched by [updateAlertSettings]. */
    fun dismissDriveQuestion() {
        driveQuestion.dismiss()
    }

    /** True while the siren really plays, for an alarm or a test. */
    val isSirenPlaying: StateFlow<Boolean> = alarmEngine.isSirenOn

    val alarms: StateFlow<AlarmBook> = alarmEngine.alarms

    /**
     * The paired Sensor's newest setup report, or null while none has arrived; a report of another tracker is never
     * shown (ISSUE-NOV10.8-O83 part 2). It came by the relay connection or by push (ISSUE-NOV10.8-O86).
     */
    val sensorSetup: StateFlow<SensorSetupReport?> = combine(setupReports.latest, identityManager.targetId) { report, target ->
        report?.takeIf { it.trackerId == target }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    /**
     * Sends the teach page's [request] to the paired Sensor (ISSUE-DEC1.6-O188), a tap stamped with its sending time,
     * so the Sensor places it by the tap's age; [onResult] tells whether it went out (false unpaired or offline).
     */
    fun sendSeatTeach(request: com.jd.core.shared.SeatTeachRequest, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val target = identityManager.targetId.first()
            val sent = target != null && signalingClient.sendSeatTeach(target, request.copy(sentMs = System.currentTimeMillis()))
            onResult(sent)
        }
    }

    /**
     * The chase [command] to the followed Sensor, sent again until confirmed (ISSUE-DEC25.16-O264); [onResult] as above.
     * The pick is an event (ISSUE-DEC27.10-O345).
     */
    fun sendChaseCommand(command: com.jd.core.shared.ChaseCommand, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val sent = chaseCommandSender.send(command)
            eventLog.record(chaseCommandEvent(command, sent))
            onResult(sent)
        }
    }

    /** A tap on the map's state strip and where it led (ISSUE-DEC27.10-O345). */
    fun recordStripTap(chips: List<StateChip>, target: StripTap) {
        eventLog.record(stripTapEvent(chips, target))
    }

    /** A tap on the chase chip [label] (ISSUE-DEC27.10-O345). */
    fun recordChaseChipTap(label: String) {
        eventLog.record(chaseChipTapEvent(label))
    }

    /** A verdict on a seat event or a removed example to the followed Sensor (ISSUE-DEC1.6-O188); [onResult] as above. */
    fun sendSeatVerdict(request: com.jd.core.shared.SeatVerdictRequest, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val target = identityManager.targetId.first()
            onResult(target != null && signalingClient.sendSeatVerdict(target, request))
        }
    }

    fun acknowledgeAlarms() {
        alarmEngine.acknowledge()
    }

    /** Saves [settings] and records what changed (ISSUE-DEC4.0-O201). */
    fun updateAlertSettings(settings: AlertSettings) {
        viewModelScope.launch {
            val before = dataStore.saveAlertSettings(settings)
            settingsChangeEvent(before, settings)?.let { eventLog.record(it) }
        }
    }

    fun updateAlarmVolume(volume: Float) {
        viewModelScope.launch {
            val current = alertSettings.value
            dataStore.saveAlertSettings(current.copy(alarmVolume = volume, useCustomVolume = true))
        }
    }

    fun testSirenAudio() {
        val started = alarmEngine.toggleSirenTest()
        eventLog.record(USER_ACTION_LEVEL, userText(if (started) UserTextKey.SIREN_TEST_STARTED else UserTextKey.SIREN_TEST_STOPPED))
    }

    fun silenceSiren() {
        alarmEngine.silence()
    }

    fun updateRelayUrl(url: String) {
        viewModelScope.launch {
            val before = dataStore.relayUrl.first()
            dataStore.saveRelayUrl(url.trim())
            relayUrlSetText(before, url)?.let { eventLog.record(SETTINGS_EVENT_LEVEL, it) }
        }
    }

    /**
     * Sets this Monitor's own ID, set in its Setup dialog (ISSUE-NOV22.7-O135): the session rejoins the relay under it
     * and the Sensor shows it. The ID is set before the trail moves, so no new fix is left under the old one.
     */
    fun updateMonitorId(id: String) {
        val newId = id.trim()
        viewModelScope.launch {
            val oldId = identityManager.selfId.first()
            if (newId == oldId || ForensicIdentity.monitorIdProblem(newId, identityManager.targetId.first()) != null) return@launch
            identityManager.setSelfId(newId)
            repository.moveLocalTrail(oldId, newId)
            eventLog.record(SETTINGS_EVENT_LEVEL, userText(UserTextKey.MONITOR_ID_CHANGED, oldId, newId))
        }
    }

    /** The user's Home Points and radius, enforced by the tracker (ISSUE-NOV8.13-O51). */
    val geofence: StateFlow<GeofenceConfig> = dataStore.geofence
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), GeofenceConfig())

    fun addHomePoint(lat: Double, lng: Double) {
        viewModelScope.launch { dataStore.editGeofence { it.withPoint(HomePoint(lat, lng)) } }
        eventLog.record(USER_ACTION_LEVEL, userText(UserTextKey.HOME_POINT_ADDED)) // ISSUE-NOV23.4-O139
    }

    fun removeHomePoint(index: Int) {
        viewModelScope.launch { dataStore.editGeofence { it.withoutPoint(index) } }
        eventLog.record(USER_ACTION_LEVEL, userText(UserTextKey.HOME_POINT_REMOVED, index + 1))
    }

    fun setGeofenceRadius(meters: Double) {
        viewModelScope.launch {
            val (before, after) = dataStore.editGeofence { it.withRadius(meters) }
            radiusChangeEvent(before, after)?.let { eventLog.record(it) }
        }
    }

    /**
     * Removes every Home Point, which the tracker receives as an empty geofence (ISSUE-NOV7.1-O35, ISSUE-NOV8.13-O51).
     * Alarm settings stay as they are, so Home Points added later raise breach alarms again (user decision 2026-11-08).
     */
    fun clearHomePoints() {
        viewModelScope.launch { dataStore.editGeofence { it.cleared() } }
        eventLog.record(USER_ACTION_LEVEL, userText(UserTextKey.HOME_POINTS_ALL_REMOVED))
    }

    /** Resets operational statistics and clears stored trail history (ISSUE-NOV7.1-O35). */
    fun resetOperationalStatistics() {
        viewModelScope.launch {
            repository.clearTrail(pairing.value?.trackerId)
            _latestTelemetry.value = null
            alarmEngine.acknowledge()
        }
        eventLog.record(USER_ACTION_LEVEL, userText(UserTextKey.TRAIL_HISTORY_CLEARED))
    }

    /** Triggers full system re-initialization: unpairs target, resets settings & URL to defaults, clears trail (ISSUE-NOV7.1-O35). */
    fun triggerFullSystemReinitialization() {
        viewModelScope.launch {
            identityManager.clearTargetId()
            setupReports.forget()
            dataStore.saveAlertSettings(AlertSettings())
            dataStore.saveRelayUrl(RelayConfig.DEFAULT_URL)
            dataStore.editGeofence { GeofenceConfig() }
            repository.clearTrail(trackerId = null) // Unpaired: a new pairing gets the Sensor's whole history.
            _latestTelemetry.value = null
            alarmEngine.acknowledge()
        }
        graphs.clearSensor()
        graphs.own.clear()
        eventLog.record(EventLevel.WARNING, userText(UserTextKey.FULL_REINITIALIZATION, "${pairing.value?.trackerId}"))
    }


    /** The map's SPAN choice (ISSUE-DEC3.1-O197). */
    val mapSpan: StateFlow<MapSpanChoice> = dataStore.mapSpan.stateIn(viewModelScope, SharingStarted.Eagerly, MapSpanChoice())

    // The span the SPAN dialog opened with and its last choice, kept here across a rotation; the save may not be in yet.
    private var openedMapSpan: MapSpanChoice? = null
    private var pickedMapSpan: MapSpanChoice? = null

    fun setMapSpan(choice: MapSpanChoice) {
        pickedMapSpan = choice
        viewModelScope.launch { dataStore.saveMapSpan(choice) }
    }

    fun mapSpanDialogOpened() {
        openedMapSpan = mapSpan.value
        pickedMapSpan = null
    }

    /** The SPAN dialog closed: its outcome is an event (ISSUE-DEC27.10-O345). */
    fun mapSpanDialogClosed() {
        val opened = openedMapSpan
        val picked = pickedMapSpan
        if (opened != null && picked != null) mapSpanEvent(opened, picked)?.let { eventLog.record(it) }
        openedMapSpan = null
        pickedMapSpan = null
    }

    private val spanTicks = flow {
        while (true) {
            emit(Unit)
            delay(MAP_SPAN_TICK_MS)
        }
    }

    /** Only the rows within the map's span, for this phone's trail ([own]) or the Sensor's (ISSUE-DEC3.1-O197). */
    private fun Flow<List<TrailEntity>>.withinMapSpan(own: Boolean): Flow<List<TrailEntity>> =
        combine(this, mapSpan, spanTicks) { rows, choice, _ -> choice.drawn(rows, own, System.currentTimeMillis()) }

    /** The Sensor's stored trail, newest first, before the map's span. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val storedTrail: SharedFlow<List<TrailEntity>> = identityManager.targetId
        .filterNotNull()
        .flatMapLatest { id ->
            repository.getMapTrail(id)
        }
        .shareIn(viewModelScope, SharingStarted.WhileSubscribed(5000), replay = 1)

    /** The Sensor's marker: its newest known position whatever the span (ISSUE-DEC3.3-O198). */
    val sensorPosition: StateFlow<MapPosition?> = storedTrail
        .map { newestKnownPosition(it) }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val trail: StateFlow<List<TrailEntity>> = storedTrail
        .withinMapSpan(own = false)
        .atUiRate()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val localTrail: StateFlow<List<TrailEntity>> = selfId
        .filter(OwnTrailRecorder::isRealMonitorId)
        .flatMapLatest { id ->
            repository.getMapTrail(id)
        }
        .withinMapSpan(own = true)
        .atUiRate()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _hasLocationPermission = MutableStateFlow(locationSource.hasPermission())
    /** A new grant restarts the session with the location type, for the own trail (ISSUE-NOV27.2-O170). */
    val hasLocationPermission: StateFlow<Boolean> = _hasLocationPermission

    @OptIn(ExperimentalCoroutinesApi::class)
    private val localFix: StateFlow<LocalFix?> = hasLocationPermission
        .flatMapLatest { granted -> if (granted) locationSource.fixes() else emptyFlow() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val localPosition: StateFlow<MapPosition?> = localFix
        .map { it?.position }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    /** When this Monitor's GNSS chip last reported a satellite fix (`isSatelliteFix`), for its GPS LED (Nov19.5). */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val lastSatelliteFixMs: StateFlow<Long?> = hasLocationPermission
        .flatMapLatest { granted -> if (granted) locationSource.gnssStatus() else emptyFlow() }
        .filter { isSatelliteFix(it.used) }
        .map { System.currentTimeMillis() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun refreshLocationPermission() {
        _hasLocationPermission.value = locationSource.hasPermission()
    }

    private val _latestTelemetry = MutableStateFlow<LocationUpdate?>(null)
    private val pairedTelemetry = combine(_latestTelemetry, identityManager.targetId) { latest, target -> latest.ifFrom(target) }
    private val uiTelemetry = pairedTelemetry.atUiRate()

    /** The Sensor and time (its clock) of its newest row with a satellite fix, for the gray of its GPS LED (Nov19.5). */
    private val lastSensorFix = MutableStateFlow<Pair<String, Long>?>(null)

    init {
        signalingClient.telemetryFlow
            .onEach { update ->
                _latestTelemetry.value = update
                // The newest time only: a late backfilled row must not move it back.
                if (isSatelliteFix(update.satsUsed)) lastSensorFix.update { last ->
                    if (last == null || last.first != update.deviceId || update.timestamp > last.second) update.deviceId to update.timestamp else last
                }
            }
            .launchIn(viewModelScope)
        // This phone's own fixes are stored by OwnTrailRecorder in the session service (ISSUE-NOV27.2-O170).
    }

    private val _ticker = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(1000L)
        }
    }

    val localHudState: StateFlow<HudState> = combine(
        combine(selfId, identityManager.targetId) { self, target -> self to target },
        signalingClient.isConnected,
        uiTelemetry,
        combine(localFix, lastSatelliteFixMs) { fix, satelliteFixMs -> fix to satelliteFixMs },
        _ticker
    ) { (self, target), isConnected, latest, (fix, satelliteFixMs), now ->
        val lastTs = latest?.timestamp ?: 0L
        val isTrackerPresent = lastTs > 0 && (now - lastTs) < TRACKER_PRESENT_MS
        val satelliteFixAgeMs = satelliteFixMs?.let { (now - it).coerceAtLeast(0L) }
        val isInternet = isNetworkAvailable(context)
        val isLinkUp = relayLinkUp(isInternet, isConnected)

        HudState(
            selfId = self,
            isRelayConnected = isConnected,
            isPeerActive = isTrackerPresent,
            isSpeedDimmed = !isTrackerPresent, // this phone's own speed is gray while its Sensor is not heard (SIMP-NOV19.5-S1)
            // INT, SRV, GPS and TRK in green, red or gray (Nov19.5); DAT (INT and SRV again) and WDG are gone.
            leds = ownLeds(
                isInternet = isInternet,
                isRelayConnected = isLinkUp,
                gps = gpsLed(isLocationProviderEnabled(context), satelliteFixAgeMs),
                peerLabel = "TRK",
                peer = peerLed(isPaired = !target.isNullOrBlank(), isRelayConnected = isLinkUp, isPeerHeard = isTrackerPresent)
            )
        ).withLocalReadings(fix?.reading, readBattery(context), now, speedValidMs = MONITOR_SPEED_VALID_MS)
    }
        .atUiRate()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HudState(isSpeedDimmed = true))

    // The paired Sensor's debounced movement from its rows (ISSUE-NOV25.25-O162), started over for a new target.
    private var sensorMovement = MovementTracker()
    private var sensorMovementTarget: String? = null

    val remoteHudState: StateFlow<HudState> = combine(
        identityManager.targetId.filterNotNull(),
        signalingClient.isConnected,
        uiTelemetry,
        lastSensorFix,
        _ticker
    ) { target, isConnected, latest, lastFix, now ->
        val lastTs = latest?.timestamp ?: 0L
        val ageSec = if (lastTs > 0) (now - lastTs) / 1000 else -1L
        val isTrackerPresent = lastTs > 0 && (now - lastTs) < TRACKER_PRESENT_MS
        val isGpsActive = latest != null && latest.hasPosition()
        val speedMps = latest?.takeIf { isGpsActive && it.speed >= 0f }?.speed
        val speedKmh = speedMps?.let(::metersPerSecondToKmh)
        if (target != sensorMovementTarget) {
            sensorMovement = MovementTracker()
            sensorMovementTarget = target
        }
        // The same row fed again on the next tick is ignored by its time. A row repeating the Sensor's last fix counts as
        // a fix; the distance beyond the accuracy keeps a resting Sensor's repeated fast fix from making MOVING.
        val isMoving = latest?.takeIf { isGpsActive }
            ?.let { sensorMovement.onFix(it.timestamp, it.lat, it.lng, it.accuracy, speedMps) } ?: false
        val lastFixAgeMs = lastFix?.takeIf { it.first == target }?.let { (now - it.second).coerceAtLeast(0L) }

        HudState(
            selfId = target, // this HUD describes the paired Sensor (ISSUE-NOV17.7-O105)
            isRelayConnected = isConnected,
            isPeerActive = isTrackerPresent,
            // GPS alone (Nov19.5): the Monitor cannot see the Sensor's internet or relay link, and TRK already tells it is heard.
            leds = listOf(
                HudLed("GPS", remoteGpsLed(isTrackerPresent, latest?.satsUsed ?: -1, lastFixAgeMs))
            ),
            trackerState = motionState(speedKmh, isMoving),
            speedKmh = speedKmh,
            batteryLevel = latest?.batteryLevel,
            isCharging = latest?.isCharging ?: false,
            tempCelsius = latest?.tempCelsius,
            accuracyMeters = latest?.accuracy ?: 0f,
            telemetryAgeSec = ageSec,
            sequenceId = latest?.sequenceId ?: 0L,
            isChaseMode = isTrackerPresent && latest?.isChaseMode == true,
            isHomeBreached = isTrackerPresent && latest?.isHomeBreached == true,
            chaseCommand = latest?.takeIf { isTrackerPresent }?.chaseCommand ?: com.jd.core.shared.ChaseCommand.AUTO
        )
    }
        .atUiRate()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HudState())

    /** The Sensor's dot: last heard from its newest row, stored or just received, so it survives a Monitor restart (ISSUE-DEC13.1-O233). */
    val sensorMarkerLook: StateFlow<MarkerLook> = combine(
        storedTrail.map { rows -> rows.firstOrNull()?.timestamp },
        uiTelemetry,
        _ticker
    ) { storedTs, latest, now ->
        sensorMarkerLook(listOfNotNull(storedTs, latest?.timestamp).maxOrNull(), now, context.texts())
    }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), MarkerLook())

    /** This phone's dot, by the age of its last satellite fix, the GPS LED's rule (ISSUE-DEC13.1-O233). */
    val localMarkerLook: StateFlow<MarkerLook> = combine(lastSatelliteFixMs, _ticker) { fixMs, now ->
        monitorMarkerLook(fixMs?.let { (now - it).coerceAtLeast(0L) }, context.texts())
    }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), MarkerLook())

    val hudState: StateFlow<HudState> = remoteHudState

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

    /**
     * The Info screen (ISSUE-NOV10.8-O84 part 2), rebuilt every second while it is open; only then is the Sensor asked
     * for its Info, so a closed screen costs no data.
     */
    val infoScreen: StateFlow<InfoScreenState> = merge(
        sensorInfoRequests,
        combine(_ticker, pairedSensorInfo, pairedTelemetry, signalingClient.linkStats, localFix) { now, received, row, link, fix ->
            monitorInfoScreen(
                received = received,
                newestRow = row,
                link = link,
                localFix = fix,
                phone = readPhoneState(context),
                monitorId = selfId.first(),
                version = getAppVersionName(context),
                nowMs = now
            )
        }
    )
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(0), InfoScreenState())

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
    @OptIn(ExperimentalCoroutinesApi::class)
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
     * period and minute while it is open; only then is the Sensor asked for its samples, so a closed screen costs no data.
     * The paired Sensor's events in this phone's log give its service stops (ISSUE-NOV15.6-O100 parts 3 and 7).
     */
    @OptIn(ExperimentalCoroutinesApi::class)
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
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(0), GraphScreenState())

    fun setTargetId(id: String) {
        viewModelScope.launch {
            identityManager.setTargetId(id)
        }
        eventLog.record(EventLevel.INFO, userText(UserTextKey.PAIRED_WITH, id))
    }

    fun clearTargetId() {
        eventLog.record(EventLevel.WARNING, userText(UserTextKey.UNPAIRED_FROM, "${pairing.value?.trackerId}"))
        graphs.clearSensor() // The next Sensor's samples must not mix with this one's (ISSUE-NOV10.8-O84 part 3).
        viewModelScope.launch {
            identityManager.clearTargetId()
            setupReports.forget() // The Sensor phone warnings were about the unpaired tracker.
        }
    }
}

