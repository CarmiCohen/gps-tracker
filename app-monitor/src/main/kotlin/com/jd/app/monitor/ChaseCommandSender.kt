package com.jd.app.monitor

import com.jd.core.network.ForensicIdentityManager
import com.jd.core.network.SignalingClient
import com.jd.core.shared.ChaseCommand
import com.jd.core.shared.ChaseCommandDelivery
import com.jd.core.shared.SystemLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Sends the chase command to the followed Sensor and again until one of its rows reports it (ISSUE-DEC25.16-O264): fed
 * the live rows by [MonitorSessionService], so a Sensor offline at the tap gets it once it is back, the app in the
 * background too. A new pairing drops a command not yet confirmed.
 */
@Singleton
class ChaseCommandSender @Inject constructor(
    private val signalingClient: SignalingClient,
    private val identityManager: ForensicIdentityManager
) {
    private val delivery = ChaseCommandDelivery()
    private var target: String? = null
    private var watchJob: Job? = null

    /** Starts watching in [scope]; a second call while watching does nothing. */
    @Synchronized
    fun watch(scope: CoroutineScope) {
        if (watchJob?.isActive == true) return
        watchJob = scope.launch {
            signalingClient.telemetryFlow.collect { row ->
                val paired = identityManager.targetId.first()
                val again = synchronized(this@ChaseCommandSender) {
                    if (paired != target) delivery.clear()
                    if (row.deviceId != paired) null else delivery.onRow(row, System.currentTimeMillis())
                } ?: return@collect
                val sent = signalingClient.sendChaseCommand(row.deviceId, again)
                SystemLogger.i("ChaseCommand", "$again sent again to ${row.deviceId}: ${if (sent) "out" else "not out"}")
            }
        }
    }

    /** Sends [command] to the paired Sensor; false unpaired or offline, then nothing is sent again. */
    suspend fun send(command: ChaseCommand): Boolean {
        val paired = identityManager.targetId.first() ?: return false
        val sent = signalingClient.sendChaseCommand(paired, command)
        if (sent) synchronized(this) {
            target = paired
            delivery.chose(command, System.currentTimeMillis())
        }
        return sent
    }
}
