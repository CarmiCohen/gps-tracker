package com.jd.app.sensor

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jd.core.network.ForensicIdentityManager
import com.jd.core.network.SignalingClient
import com.jd.core.shared.EventEntry
import com.jd.core.shared.EventLevel
import com.jd.core.shared.FILE_SAVED_LEVEL
import com.jd.core.shared.SETTINGS_EVENT_LEVEL
import com.jd.core.shared.USER_ACTION_LEVEL
import com.jd.core.shared.relayUrlSetText
import com.jd.core.shared.UserTextKey
import com.jd.core.shared.userText
import com.jd.core.shared.userTextArg
import com.jd.core.shared.settingsFileName
import com.jd.core.shared.savedFolder
import com.jd.core.shared.UserText
import com.jd.core.shared.EventLog
import com.jd.core.shared.ViewPeriod
import com.jd.core.shared.GraphHistory
import com.jd.core.shared.SecondHistory
import com.jd.core.shared.GraphScreenState
import com.jd.core.shared.graphScreenClock
import com.jd.core.shared.sensorGraphScreen
import com.jd.core.shared.InfoScreenState
import com.jd.core.shared.SensorBehaviour
import com.jd.core.shared.RelayConfig
import com.jd.core.shared.atUiRate
import com.jd.core.ui.HudState
import com.jd.core.ui.gpsLed
import com.jd.core.ui.ownLeds
import com.jd.core.ui.peerLed
import com.jd.core.ui.relayLinkUp
import com.jd.core.ui.isLocationProviderEnabled
import com.jd.core.ui.isNetworkAvailable
import com.jd.core.ui.readBattery
import com.jd.core.ui.withLocalReadings
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SensorViewModel @Inject constructor(
    private val identityManager: ForensicIdentityManager,
    private val signalingClient: SignalingClient,
    private val sensorDataStore: SensorDataStore,
    private val fixStore: SensorFixStore,
    private val serviceStatus: SensorServiceStatus,
    private val eventLog: EventLog,
    private val infoSource: SensorInfoSource,
    private val graphHistory: GraphHistory,
    private val secondHistory: SecondHistory,
    private val settingsTransfer: SensorSettingsTransfer,
    @param:ApplicationContext private val context: Context
) : ViewModel() {

    val selfId = identityManager.selfId

    /** The ID of the Monitor heard last, null while none was (ISSUE-NOV22.7-O135). */
    val lastMonitorId: StateFlow<String?> = signalingClient.monitorIdFlow

    private val _transferMessages = MutableSharedFlow<UserText>(extraBufferCapacity = 1)

    /** The outcome of each settings file export or import, shown once (ISSUE-NOV10.8-O80), by key (ISSUE-DEC23.2-O272). */
    val transferMessages: SharedFlow<UserText> = _transferMessages.asSharedFlow()

    /** The name the file picker suggests for an export. */
    fun exportFileName(): String = settingsFileName(com.jd.core.shared.SENSOR_SETTINGS_LETTER, System.currentTimeMillis())

    /**
     * [savedTo] is the shown path when the file went straight to the GPS-Tracker folder (Nov19.3). The event is a
     * DETAIL one, listed under All and kept on this phone (ISSUE-NOV25.12-O142).
     */
    fun exportSettings(uri: Uri, savedTo: String? = null) {
        viewModelScope.launch {
            val message = try {
                val file = settingsTransfer.export(uri)
                val next = file.nextSequenceId ?: UserTextKey.UNKNOWN
                val id = file.sensorId.toString()
                val event = (savedTo?.let { userText(UserTextKey.SENSOR_SETTINGS_EXPORTED_TO, id, next, it) }
                    ?: userText(UserTextKey.SENSOR_SETTINGS_EXPORTED, id, next))
                    .also { eventLog.record(FILE_SAVED_LEVEL, it) }
                if (savedTo == null) event else userText(UserTextKey.SETTINGS_SAVED_IN, savedFolder(savedTo))
            } catch (e: Exception) {
                failed(UserTextKey.EXPORT_FAILED, e)
            }
            _transferMessages.emit(message)
        }
    }

    fun importSettings(uri: Uri) {
        viewModelScope.launch {
            val message = try {
                val file = settingsTransfer.import(uri)
                userText(UserTextKey.SENSOR_SETTINGS_IMPORTED, file.sensorId.toString(), file.geofence.points.size)
                    .also { eventLog.record(SETTINGS_EVENT_LEVEL, it) }
            } catch (e: Exception) {
                failed(UserTextKey.IMPORT_FAILED, e)
            }
            _transferMessages.emit(message)
        }
    }

    /** Records a failed file action by key, also the toast's text. */
    private fun failed(key: UserTextKey, e: Exception): UserText =
        userText(key, e.userTextArg()).also { eventLog.record(EventLevel.WARNING, it) }

    /** This phone's events, oldest first (ISSUE-NOV10.8-O84). */
    val events: StateFlow<List<EventEntry>> = eventLog.events

    /** Empties the log, which then holds only that it was cleared (ISSUE-DEC27.10-O345). */
    fun clearEvents() {
        eventLog.clear()
        eventLog.record(USER_ACTION_LEVEL, userText(UserTextKey.EVENTS_CLEARED))
    }

    /**
     * The Info screen, built from the running service every second while the screen is open (ISSUE-NOV10.8-O84 part 2).
     */
    val infoScreen: StateFlow<InfoScreenState> = flow {
        while (true) {
            emit(sensorInfoScreen(infoSource.current()))
            delay(INFO_REFRESH_MS)
        }
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(0), InfoScreenState())

    /** The window the Graphs screen shows; kept here so it survives a rotation (ISSUE-NOV10.8-O84 part 3, ISSUE-DEC24.2-O292). */
    private val graphWindow = MutableStateFlow(com.jd.core.shared.GraphWindow())

    fun setGraphPeriod(period: ViewPeriod) {
        graphWindow.update { it.withPeriod(period, System.currentTimeMillis()) }
    }

    /** A pinch or a drag on the Graphs (ISSUE-DEC24.2-O292), applied to the window as it is now. */
    fun changeGraphWindow(change: (com.jd.core.shared.GraphWindow) -> com.jd.core.shared.GraphWindow) {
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
            if (timeMs == null) com.jd.core.shared.GraphWindow(it.spanMs)
            else com.jd.core.shared.GraphWindow.around(ViewPeriod.HOUR, timeMs, System.currentTimeMillis())
        }
    }

    /**
     * The Graphs screen, rebuilt at each new sample, event, window and minute while it is open (ISSUE-NOV10.8-O84 part 3);
     * the events give the service's stops (ISSUE-NOV15.6-O100 part 3); a short window each second, with noise and light
     * from the per-second samples (ISSUE-NOV30.1-O180).
     */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val graphScreen: StateFlow<GraphScreenState> = combine(
        combine(graphHistory.samples, secondHistory.samples, ::Pair),
        eventLog.events,
        graphWindow,
        graphFocus,
        graphWindow.map { it.isShort }.distinctUntilChanged().flatMapLatest { graphScreenClock(it) }
    ) { (samples, seconds), events, window, focus, now ->
        sensorGraphScreen(samples, window, now, events, focus, seconds)
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(0), GraphScreenState())

    /** Reported by [SensorService] itself; drives the console's service card (ISSUE-NOV6.4-O34). */
    val isServiceRunning: StateFlow<Boolean> = serviceStatus.isRunning

    val serviceStartTimeMillis: StateFlow<Long> = serviceStatus.startTimeMillis

    /** What a background start was refused; opening the app restores it (ISSUE-NOV8.103-O60). */
    val refusedAccess: StateFlow<RefusedAccess> = serviceStatus.refusedAccess

    /** Another phone connected under this Sensor's ID, for the red banner (ISSUE-DEC15.4-O243). */
    val duplicateSensor: StateFlow<com.jd.core.shared.DuplicateSensorNotice?> = serviceStatus.duplicateSensor.shown

    // The microphone and motion states are shown on the Info screen only (SIMP-NOV15.5-S1), from SensorService.buildInfo.

    private val _ticker = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(1000L)
        }
    }

    val serviceUptimeText: StateFlow<String> = combine(
        isServiceRunning,
        serviceStartTimeMillis,
        _ticker
    ) { running, startMs, _ ->
        if (running && startMs > 0L) {
            val nowMs = SensorServiceStatus.currentElapsedRealtime()
            formatUptime(startMs, nowMs)
        } else {
            "Stopped"
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "Stopped")

    val relayUrl: StateFlow<String> = sensorDataStore.relayUrl
        .map { RelayConfig.resolve(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), RelayConfig.DEFAULT_URL)

    /** Set on the Monitor and shown here read-only (ISSUE-NOV10.8-O83). */
    val sensorBehaviour: StateFlow<SensorBehaviour> = sensorDataStore.sensorBehaviour
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SensorBehaviour())

    fun updateRelayUrl(url: String) {
        viewModelScope.launch {
            val before = sensorDataStore.relayUrl.first()
            val formattedUrl = url.trim()
            sensorDataStore.saveRelayUrl(formattedUrl)
            relayUrlSetText(before, formattedUrl)?.let { eventLog.record(SETTINGS_EVENT_LEVEL, it) }
        }
    }

    /** Resets operational statistics and service uptime timer on Sensor (ISSUE-NOV7.1-O35). */
    fun resetOperationalStatistics() {
        serviceStatus.resetUptime()
        eventLog.record(USER_ACTION_LEVEL, userText(UserTextKey.STATISTICS_RESET))
    }

    /**
     * Triggers full system re-initialization: resets the relay URL to its default and the uptime timer (ISSUE-NOV7.1-O35).
     * The detection settings and the geofence belong to the Monitor and are kept (ISSUE-NOV10.8-O83).
     */
    fun triggerFullSystemReinitialization() {
        viewModelScope.launch {
            sensorDataStore.saveRelayUrl(RelayConfig.DEFAULT_URL)
            serviceStatus.resetUptime()
        }
        eventLog.record(EventLevel.WARNING, userText(UserTextKey.SENSOR_REINITIALIZATION)) // As the Monitor's own.
    }

    private val uiFix = fixStore.fix.atUiRate()

    val hudState: StateFlow<HudState> = combine(
        selfId,
        signalingClient.isConnected,
        signalingClient.viewerStatusFlow,
        combine(uiFix, fixStore.satelliteFixTimeMs, fixStore.currentMs, ::Triple),
        _ticker
    ) { id, isConnected, isViewerConnected, (fix, satelliteFixMs, fixCurrentMs), now ->
        val satelliteFixAgeMs = satelliteFixMs?.let { (now - it).coerceAtLeast(0L) }
        val isInternet = isNetworkAvailable(context)
        val isLinkUp = relayLinkUp(isInternet, isConnected)

        HudState(
            selfId = id,
            isRelayConnected = isConnected,
            isPeerActive = isViewerConnected,
            // INT, SRV, GPS and VWR in green, red or gray (Nov19.5); DAT (a copy of INT) and WDG are gone.
            leds = ownLeds(
                isInternet = isInternet,
                isRelayConnected = isLinkUp,
                gps = gpsLed(isLocationProviderEnabled(context), satelliteFixAgeMs),
                peerLabel = "VWR",
                peer = peerLed(isPaired = true, isRelayConnected = isLinkUp, isPeerHeard = isViewerConnected)
            )
        ).withLocalReadings(fix, readBattery(context), now, speedValidMs = fixCurrentMs) // As the telemetry, also in chase mode (O264).
    }
        .atUiRate()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HudState())
}
