package com.jd.app.sensor

import android.content.Context
import com.jd.core.network.SignalingClient
import com.jd.core.network.relayDeliveries
import com.jd.core.shared.*
import com.jd.core.ui.systemLanguage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach

/**
 * Tells the Monitor what this phone's setup lacks and which detection settings are applied (ISSUE-NOV10.8-O83
 * part 2, ISSUE-NOV15.2-O97): the report is sent each time a Monitor comes online, and each time it changes while
 * this phone is connected to the relay, also with no Monitor online: the relay pushes a changed report to a Monitor
 * frozen in the background (ISSUE-NOV10.8-O86). Android announces no change of a permission or an exemption, so the
 * setup is read again every [SETUP_STATUS_CHECK_MS]. Part of [SensorService] (ISSUE-DEC27.16-O352 (19)).
 */
internal class SensorSetupReports(
    private val context: Context,
    private val signalingClient: SignalingClient,
    private val sensorDataStore: SensorDataStore,
    private val serviceStatus: SensorServiceStatus,
    private val eventLog: EventLog,
    private val hasLightSensor: () -> Boolean,
    private val isMonitorOnline: () -> Boolean
) {
    // Null until first read.
    private val report = MutableStateFlow<SensorSetupReport?>(null)

    fun start(scope: CoroutineScope) {
        val items = sensorSetupItems()
        // The system language with them: the Monitor quotes this phone's settings page names in it (ISSUE-NOV25.22-O152).
        val missingItems = flow {
            while (true) {
                emit(readSensorSetupStatus(context).missingItems(items) to systemLanguage(context))
                delay(SETUP_STATUS_CHECK_MS)
            }
        }
        combine(missingItems, serviceStatus.microphone, serviceStatus.refusedAccess, sensorDataStore.sensorBehaviour) { (missing, language), microphone, refused, behaviour ->
            sensorSetupReport(missing, microphone, refused, behaviour.revision, language, hasLightSensor = hasLightSensor())
        }
            .distinctUntilChanged()
            .onEach { report.value = it }
            .launchIn(scope)
        relayDeliveries(report.filterNotNull(), signalingClient.isConnected, signalingClient.viewerStatusFlow)
            .onEach(::send)
            .launchIn(scope)
        var previousReport: SensorSetupReport? = null
        report.filterNotNull()
            .onEach { current ->
                setupChangeEvent(previousReport, current)?.let { eventLog.record(it.level, it.text, atMs = it.atMs) }
                previousReport = current
            }
            .launchIn(scope)
    }

    /** The report again, for a Monitor that came online and sent the settings it holds. */
    suspend fun resend() {
        report.value?.let { send(it) }
    }

    private suspend fun send(report: SensorSetupReport) {
        val sent = signalingClient.sendSensorSetup(report)
        SystemLogger.i(
            "SensorSetup",
            "Report sent: $sent (Monitor online: ${isMonitorOnline()}, missing ${report.missing}, faults ${report.faults}, behaviour rev ${report.behaviourRevision})"
        )
    }

    private companion object {
        const val SETUP_STATUS_CHECK_MS = 30_000L
    }
}
