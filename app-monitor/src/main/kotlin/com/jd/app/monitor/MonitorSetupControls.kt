package com.jd.app.monitor

import com.jd.core.network.ForensicIdentityManager
import com.jd.core.shared.AlertSettings
import com.jd.core.shared.EventLevel
import com.jd.core.shared.EventLog
import com.jd.core.shared.ForensicIdentity
import com.jd.core.shared.GeofenceConfig
import com.jd.core.shared.RelayConfig
import com.jd.core.shared.SETTINGS_EVENT_LEVEL
import com.jd.core.shared.USER_ACTION_LEVEL
import com.jd.core.shared.UserTextKey
import com.jd.core.shared.relayUrlSetText
import com.jd.core.shared.userText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * The Setup dialog's and the pairing screen's actions (ISSUE-DEC27.16-O352 (19)): the relay address, this Monitor's ID,
 * pairing and unpairing, and the two resets.
 */
class MonitorSetupControls(
    private val scope: CoroutineScope,
    private val identityManager: ForensicIdentityManager,
    private val dataStore: MonitorDataStore,
    private val repository: MonitorRepository,
    private val setupReports: SensorSetupReports,
    private val alarmEngine: MonitorAlarmEngine,
    private val graphs: MonitorGraphs,
    private val eventLog: EventLog,
    private val telemetry: MonitorTelemetry,
    private val pairing: StateFlow<Pairing?>
) {
    val relayUrl: StateFlow<String> = dataStore.relayUrl
        .map { RelayConfig.resolve(it) }
        .stateIn(scope, SharingStarted.WhileSubscribed(5000), RelayConfig.DEFAULT_URL)

    fun updateRelayUrl(url: String) {
        scope.launch {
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
        scope.launch {
            val oldId = identityManager.selfId.first()
            if (newId == oldId || ForensicIdentity.monitorIdProblem(newId, identityManager.targetId.first()) != null) return@launch
            identityManager.setSelfId(newId)
            repository.moveLocalTrail(oldId, newId)
            eventLog.record(SETTINGS_EVENT_LEVEL, userText(UserTextKey.MONITOR_ID_CHANGED, oldId, newId))
        }
    }

    fun setTargetId(id: String) {
        scope.launch {
            identityManager.setTargetId(id)
        }
        eventLog.record(EventLevel.INFO, userText(UserTextKey.PAIRED_WITH, id))
    }

    fun clearTargetId() {
        eventLog.record(EventLevel.WARNING, userText(UserTextKey.UNPAIRED_FROM, "${pairing.value?.trackerId}"))
        graphs.clearSensor() // The next Sensor's samples must not mix with this one's (ISSUE-NOV10.8-O84 part 3).
        scope.launch {
            identityManager.clearTargetId()
            setupReports.forget() // The Sensor phone warnings were about the unpaired tracker.
        }
    }

    /** Resets operational statistics and clears stored trail history (ISSUE-NOV7.1-O35). */
    fun resetOperationalStatistics() {
        scope.launch {
            repository.clearTrail(pairing.value?.trackerId)
            telemetry.forgetLatest()
            alarmEngine.acknowledge()
        }
        eventLog.record(USER_ACTION_LEVEL, userText(UserTextKey.TRAIL_HISTORY_CLEARED))
    }

    /** Full re-initialization: unpairs, resets settings and URL to defaults, clears the trail (ISSUE-NOV7.1-O35). */
    fun triggerFullSystemReinitialization() {
        scope.launch {
            identityManager.clearTargetId()
            setupReports.forget()
            dataStore.saveAlertSettings(AlertSettings())
            dataStore.saveRelayUrl(RelayConfig.DEFAULT_URL)
            dataStore.editGeofence { GeofenceConfig() }
            repository.clearTrail(trackerId = null) // Unpaired: a new pairing gets the Sensor's whole history.
            telemetry.forgetLatest()
            alarmEngine.acknowledge()
        }
        graphs.clearSensor()
        graphs.own.clear()
        eventLog.record(EventLevel.WARNING, userText(UserTextKey.FULL_REINITIALIZATION, "${pairing.value?.trackerId}"))
    }
}
