package com.jd.app.monitor

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jd.core.network.ForensicIdentityManager
import com.jd.core.network.SignalingClient
import com.jd.core.shared.DuplicateSensorNotice
import com.jd.core.shared.EventLog
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/**
 * The Monitor screen's ViewModel: it holds one plain class per feature, all on its scope, so each outlives an Activity
 * recreation (ISSUE-DEC27.16-O352 (19)).
 */
@HiltViewModel
class MonitorViewModel @Inject constructor(
    repository: MonitorRepository,
    identityManager: ForensicIdentityManager,
    signalingClient: SignalingClient,
    dataStore: MonitorDataStore,
    locationSource: MonitorLocationSource,
    alarmEngine: MonitorAlarmEngine,
    eventLog: EventLog,
    graphs: MonitorGraphs,
    settingsTransfer: MonitorSettingsTransfer,
    trailTransfer: MonitorTrailTransfer,
    setupReports: SensorSetupReports,
    driveQuestion: DriveQuestion,
    chaseCommandSender: ChaseCommandSender,
    duplicateSensorWarning: DuplicateSensorWarning,
    ownGnss: OwnGnss,
    @ApplicationContext context: Context
) : ViewModel() {

    /** Two phones connected as the followed Sensor, for the red banner (ISSUE-DEC15.4-O243). */
    val duplicateSensor: StateFlow<DuplicateSensorNotice?> = duplicateSensorWarning.state.shown

    /**
     * The stored pairing; null only until it has been read. The ViewModel outlives Activity recreation, so a recreated
     * screen sees the pairing at once instead of a placeholder (ISSUE-NOV8.5-O50).
     */
    val pairing: StateFlow<Pairing?> = identityManager.targetId
        .map { Pairing(it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val selfId = identityManager.selfId

    private val telemetry = MonitorTelemetry(viewModelScope, signalingClient, identityManager)

    val fixes = MonitorLocalFixes(viewModelScope, locationSource, ownGnss)

    val hud = MonitorHud(viewModelScope, context, identityManager, signalingClient, telemetry, fixes)

    val map = MonitorMapFeed(viewModelScope, context, repository, identityManager, dataStore, eventLog, pairing, telemetry, fixes)

    val files = MonitorFileActions(viewModelScope, context, dataStore, eventLog, settingsTransfer, trailTransfer, graphs, pairing)

    val alerts = MonitorAlertControls(viewModelScope, identityManager, signalingClient, dataStore, alarmEngine, eventLog, setupReports, driveQuestion)

    val events = MonitorEventFeed(viewModelScope, eventLog, chaseCommandSender)

    val setup = MonitorSetupControls(
        viewModelScope, identityManager, dataStore, repository, setupReports, alarmEngine, graphs, eventLog, telemetry, pairing
    )

    val pages = MonitorPages(viewModelScope, context, identityManager, signalingClient, graphs, eventLog, telemetry, fixes)
}
