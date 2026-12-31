package com.jd.app.sensor

import com.jd.core.network.SignalingClient
import com.jd.core.shared.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach

/**
 * The settings the Monitors send, stored and applied, also after a restart while offline: the Home Points and the
 * detection behaviour (ISSUE-NOV10.8-O83). One shared set each: a Monitor that sent an older set gets the one in force
 * back (ISSUE-NOV22.7-O134, ISSUE-DEC23.20-O287). Part of [SensorService] (ISSUE-DEC27.16-O352 (19)).
 */
internal class SensorMonitorSettings(
    private val signalingClient: SignalingClient,
    private val sensorDataStore: SensorDataStore,
    private val eventLog: EventLog,
    private val homeArea: HomeAreaWatch,
    private val setupReports: SensorSetupReports,
    private val relayLink: SensorRelayLink,
    /** Each stored behaviour read, with the one before and whether it is the first read since the start. */
    private val onBehaviour: suspend (behaviour: SensorBehaviour, previous: SensorBehaviour, isFirstRead: Boolean) -> Unit
) {
    // The Monitor's switches and limits: written by the behaviour collector, read on the sensor threads.
    @Volatile var behaviour = SensorBehaviour()
        private set
    // False until the stored behaviour is read, so a start does not open a microphone the Monitor does not use (ISSUE-NOV15.2-O97).
    @Volatile var isBehaviourRead = false
        private set

    fun start(scope: CoroutineScope) {
        listenGeofence(scope)
        listenBehaviour(scope)
    }

    private fun listenGeofence(scope: CoroutineScope) {
        signalingClient.geofenceFlow
            .onEach { config ->
                val kept = sensorDataStore.saveGeofence(config)
                val stored = kept === config
                SystemLogger.i("Geofence", "Received ${config.points.size} home points, radius ${config.radiusMeters} m, rev ${config.revision} (stored: $stored)")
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
            .launchIn(scope)
        sensorDataStore.geofence
            .onEach { config -> homeArea.setArea(config) }
            .launchIn(scope)
    }

    /** The sliders set the tilt angle, the vibration limit and the noise jump; only the microphone has a switch (ISSUE-NOV25.9-O140). */
    private fun listenBehaviour(scope: CoroutineScope) {
        signalingClient.sensorBehaviourFlow
            .onEach { received ->
                val (stored, shareBack) = takeSensorBehaviour(received, sensorDataStore::saveSensorBehaviour)
                SystemLogger.i("SensorBehaviour", "Received rev ${received.revision} (stored: $stored)")
                if (shareBack != null) {
                    val sent = signalingClient.shareSensorBehaviour(shareBack)
                    SystemLogger.i("SensorBehaviour", "Rev ${received.revision} is older than rev ${shareBack.revision} in use: sent back to the Monitors: $sent")
                }
                // A revision not stored comes from a Monitor that came online and sent what it holds: it gets the setup
                // report, also when another Monitor was already there. A stored one changes the report, which sends it.
                if (!stored) setupReports.resend()
                // Every Monitor sends its settings when it comes online; one that joins while another Monitor keeps the
                // room's online status unchanged would otherwise not get the events (ISSUE-NOV10.8-O84).
                relayLink.sendNewestEvents()
            }
            .launchIn(scope)
        sensorDataStore.sensorBehaviour
            .onEach { current ->
                val previous = behaviour
                val isFirstRead = !isBehaviourRead
                behaviour = current
                isBehaviourRead = true
                // Logged when the settings change, not on every start with the stored ones (ISSUE-NOV18.9-O121).
                if (!isFirstRead && current.revision != previous.revision) {
                    eventLog.record(
                        EventLevel.INFO,
                        userText(UserTextKey.DETECTION_SETTINGS_APPLIED, settingsSavedText(current.revision), UserTextArg.clauses(sensorBehaviourTexts(current)))
                    )
                }
                onBehaviour(current, previous, isFirstRead)
            }
            .launchIn(scope)
    }
}
