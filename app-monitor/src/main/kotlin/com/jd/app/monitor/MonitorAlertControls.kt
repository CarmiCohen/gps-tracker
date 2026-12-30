package com.jd.app.monitor

import com.jd.core.network.ForensicIdentityManager
import com.jd.core.network.SignalingClient
import com.jd.core.shared.AlertSettings
import com.jd.core.shared.EventLog
import com.jd.core.shared.SensorSetupReport
import com.jd.core.shared.USER_ACTION_LEVEL
import com.jd.core.shared.UserTextKey
import com.jd.core.shared.asksAfterDrive
import com.jd.core.shared.userText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * The alarms and their settings (ISSUE-DEC27.16-O352 (19)): the alert settings, the siren, the alarm book, the Sensor's
 * setup report, the after-drive question and the seat pages' requests to the Sensor.
 */
class MonitorAlertControls(
    private val scope: CoroutineScope,
    private val identityManager: ForensicIdentityManager,
    private val signalingClient: SignalingClient,
    private val dataStore: MonitorDataStore,
    private val alarmEngine: MonitorAlarmEngine,
    private val eventLog: EventLog,
    setupReports: SensorSetupReports,
    private val driveQuestion: DriveQuestion
) {
    val alertSettings: StateFlow<AlertSettings> = dataStore.alertSettings
        .stateIn(scope, SharingStarted.WhileSubscribed(5000), AlertSettings())

    /**
     * The after-drive question of the paired Sensor (ISSUE-NOV26.0-O163 part 1); hidden once a car seat is in use,
     * chosen here or on the SEAT PLACEMENT screen.
     */
    val driveQuestionShown: StateFlow<DriveEnd?> =
        combine(driveQuestion.pending, dataStore.alertSettings, identityManager.targetId) { pending, settings, target ->
            pending?.takeIf { it.trackerId == target && settings.asksAfterDrive() }
        }.stateIn(scope, SharingStarted.WhileSubscribed(5000), null)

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
    }.stateIn(scope, SharingStarted.WhileSubscribed(5000), null)

    /**
     * Sends the teach page's [request] to the paired Sensor (ISSUE-DEC1.6-O188), a tap stamped with its sending time,
     * so the Sensor places it by the tap's age; [onResult] tells whether it went out (false unpaired or offline).
     */
    fun sendSeatTeach(request: com.jd.core.shared.SeatTeachRequest, onResult: (Boolean) -> Unit) {
        scope.launch {
            val target = identityManager.targetId.first()
            val sent = target != null && signalingClient.sendSeatTeach(target, request.copy(sentMs = System.currentTimeMillis()))
            onResult(sent)
        }
    }

    /** A verdict on a seat event or a removed example to the followed Sensor (ISSUE-DEC1.6-O188); [onResult] as above. */
    fun sendSeatVerdict(request: com.jd.core.shared.SeatVerdictRequest, onResult: (Boolean) -> Unit) {
        scope.launch {
            val target = identityManager.targetId.first()
            onResult(target != null && signalingClient.sendSeatVerdict(target, request))
        }
    }

    fun acknowledgeAlarms() {
        alarmEngine.acknowledge()
    }

    /** Saves [settings] and records what changed (ISSUE-DEC4.0-O201). */
    fun updateAlertSettings(settings: AlertSettings) {
        scope.launch {
            val before = dataStore.saveAlertSettings(settings)
            settingsChangeEvent(before, settings)?.let { eventLog.record(it) }
        }
    }

    fun updateAlarmVolume(volume: Float) {
        scope.launch {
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
}
