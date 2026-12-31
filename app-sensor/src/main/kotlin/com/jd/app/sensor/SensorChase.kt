package com.jd.app.sensor

import com.jd.core.network.SignalingClient
import com.jd.core.shared.*
import com.jd.core.ui.FIX_CURRENT_MS
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicReference

/**
 * Chase mode (ISSUE-DEC22.7-O264): only the location runs, its fix step follows the battery. The mode is changed by the
 * sensing loop alone; the Monitor's command waits for the next tick. Part of [SensorService] (ISSUE-DEC27.16-O352 (19)).
 */
internal class SensorChase(
    private val signalingClient: SignalingClient,
    private val sensorDataStore: SensorDataStore,
    private val fixStore: SensorFixStore,
    private val eventLog: EventLog,
    private val power: PowerWatch,
    private val isHomeBreached: () -> Boolean,
    private val preemptLoop: (String) -> Unit,
    /** Main thread: every detector but the location's closes, or opens again. */
    private val pauseDetection: () -> Unit,
    private val resumeDetection: () -> Unit,
    /** Main thread: the location request at the new step. */
    private val startLocationUpdates: () -> Unit,
    private val refreshSamplingRate: () -> Unit
) {
    private val mode = ChaseMode()
    private val rows = ChaseRowBatch()
    // The Monitor's newest chase command not yet applied by the sensing loop (O264 stage 2).
    private val pendingCommand = AtomicReference<ChaseCommand?>(null)

    /** The fix step while chase mode is on, null while off. */
    @Volatile var stepMs: Long? = null
        private set

    val isOn: Boolean get() = mode.isOn
    val command: ChaseCommand get() = mode.command

    /** At the start, before the first tick (ISSUE-DEC25.16-O264). */
    fun restore(command: ChaseCommand) = mode.restore(command)

    /** Each Monitor command is applied by the next tick, not after a chase step's wait. */
    fun listen(scope: CoroutineScope) {
        signalingClient.chaseCommandFlow.onEach {
            pendingCommand.set(it)
            preemptLoop("chase_command")
        }.launchIn(scope)
    }

    /** The rows to send now: chase mode sends them in batches. Sensing loop only. */
    fun rowsToSend(update: LocationUpdate, nowElapsedMs: Long, intervalMs: Long): List<LocationUpdate> =
        rows.offer(update, nowElapsedMs, intervalMs)

    /**
     * Enters or leaves chase mode and follows its battery steps; true when it started or ended, or the command changed,
     * so the row goes at once. Leaving sends the rows still held. Sensing loop only.
     */
    suspend fun apply(): Boolean {
        val reading = power.reading
        val battery = reading.batteryLevel
        val commandBefore = mode.command
        val change = mode.update(
            isHomeBreached(), battery, hasPower = reading.hasPower, newCommand = pendingCommand.getAndSet(null)
        )
        recordCommand(mode.commandResult)
        val step = if (mode.isOn) ChaseMode.chaseIntervalMs(battery) else null
        val isCommandChanged = mode.command != commandBefore
        if (isCommandChanged) sensorDataStore.saveChaseCommand(mode.command) // In order, rare (ISSUE-DEC25.16-O264).
        if (change == null && step == stepMs) return isCommandChanged // A new command goes to the Monitor at once.
        stepMs = step
        fixStore.setCurrentMs(step?.let(ChaseMode::chaseFixCurrentMs) ?: FIX_CURRENT_MS)
        when (change) {
            ChaseMode.Change.STARTED -> {
                withContext(Dispatchers.Main) { pauseDetection(); startLocationUpdates() }
                eventLog.record(EventLevel.INFO, userText(UserTextKey.CHASE_MODE_ON, battery ?: 0, step!! / 1000))
            }
            ChaseMode.Change.ENDED_HOME, ChaseMode.Change.ENDED_POWER, ChaseMode.Change.ENDED_BY_MONITOR -> {
                rows.drain().forEach { signalingClient.sendTelemetry(it) }
                withContext(Dispatchers.Main) { resumeDetection(); startLocationUpdates() }
                eventLog.record(
                    EventLevel.INFO,
                    UserText(
                        when (change) {
                            ChaseMode.Change.ENDED_HOME -> UserTextKey.CHASE_MODE_OFF_HOME
                            ChaseMode.Change.ENDED_BY_MONITOR -> UserTextKey.CHASE_MODE_OFF_MONITOR
                            else -> UserTextKey.CHASE_MODE_OFF_POWER
                        }
                    )
                )
            }
            null -> {
                withContext(Dispatchers.Main) { startLocationUpdates() }
                eventLog.record(EventLevel.INFO, userText(UserTextKey.CHASE_MODE_STEP, battery ?: 0, step!! / 1000))
            }
        }
        SystemLogger.i("SensorService", "Chase mode: ${change ?: "step"}, battery ${battery ?: "unknown"}%, fix every ${step?.let { "${it / 1000} s" } ?: "5 s (normal)"}")
        refreshSamplingRate()
        return change != null || isCommandChanged
    }

    /**
     * The event of a Monitor's chase command: what it holds now, or that it was ignored at home (O264 stage 2); the one
     * held already, sent again until a row reports it, is logged only.
     */
    private fun recordCommand(result: ChaseMode.CommandResult?) {
        val key = when (result ?: return) {
            ChaseMode.CommandResult.REPEATED -> {
                SystemLogger.i("SensorService", "Chase command: ${mode.command} again")
                return
            }
            ChaseMode.CommandResult.AT_HOME -> UserTextKey.CHASE_COMMAND_AT_HOME
            ChaseMode.CommandResult.TAKEN -> when (mode.command) {
                ChaseCommand.AUTO -> UserTextKey.CHASE_COMMAND_AUTO
                ChaseCommand.ON -> UserTextKey.CHASE_COMMAND_ON
                ChaseCommand.OFF -> UserTextKey.CHASE_COMMAND_OFF
            }
        }
        eventLog.record(EventLevel.INFO, UserText(key))
        SystemLogger.i("SensorService", "Chase command: ${mode.command}, $result")
    }
}
