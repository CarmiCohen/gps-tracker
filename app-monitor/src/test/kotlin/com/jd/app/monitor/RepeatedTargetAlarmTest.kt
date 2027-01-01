package com.jd.app.monitor

import com.jd.core.shared.AlertSettings
import com.jd.core.shared.LocationUpdate
import com.jd.core.shared.RowStatus
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration.Companion.seconds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ISSUE-JAN1.0-O382: the identity store re-emits the followed Sensor on every edit (a Monitor ID change), and a
 * relay reconnect follows; an acknowledged ongoing power loss must stay acknowledged, while a new pairing starts anew.
 */
class RepeatedTargetAlarmTest {

    private val settings = AlertSettings(localInternet = true, relayConnection = true)

    private fun unplugged(device: String, time: Long) = LocationUpdate(
        deviceId = device,
        isCharging = false,
        batteryLevel = 80,
        timestamp = time,
        lat = 37.7749,
        lng = -122.4194,
        accuracy = 10f,
        status = RowStatus.VALID
    )

    @Test
    fun anAcknowledgedPowerLossStaysAcknowledgedWhenTheSameTargetIsToldAgainAndTheRelayReconnects() = runBlocking {
        // A shared flow, as a DataStore map: it re-emits an equal value, unlike a StateFlow.
        val target = MutableSharedFlow<String?>(replay = 1).apply { tryEmit("T") }
        val telemetry = MutableSharedFlow<LocationUpdate>(extraBufferCapacity = 16)
        val settingsFlow = MutableSharedFlow<AlertSettings>(replay = 1).apply { tryEmit(settings) }
        val ticks = MutableSharedFlow<Unit>(extraBufferCapacity = 16)
        val acks = MutableSharedFlow<Unit>(extraBufferCapacity = 16)
        val isRelayConnected = MutableStateFlow(true)
        var now = 1_000_000L
        val latest = MutableStateFlow<AlarmBook?>(null)
        val job = launch {
            alarmBooks(target, telemetry, settingsFlow, ticks, acks, isRelayConnected) { now }.collect { latest.value = it }
        }
        suspend fun awaitBook(predicate: (AlarmBook) -> Boolean) = withTimeout(5.seconds) { latest.filterNotNull().first(predicate) }
        withTimeout(5.seconds) { listOf(telemetry, ticks, acks).forEach { f -> f.subscriptionCount.first { it > 0 } } }

        telemetry.emit(unplugged("T", time = 1))
        awaitBook { book -> book.pending.any { it.type == AlarmType.POWER_DISCONNECTED } }
        acks.emit(Unit)
        val acknowledged = awaitBook { book -> book.pending.isEmpty() && AlarmType.POWER_DISCONNECTED in book.conditions }

        target.emit("T") // The Monitor ID edited: the store tells the same target again.
        delay(100)
        isRelayConnected.value = false
        delay(100)
        now += 1_000
        isRelayConnected.value = true
        delay(100)
        now += 10_000
        telemetry.emit(unplugged("T", time = 2)) // The first row after the reconnect: still without power.
        delay(200)

        val book = latest.value!!
        assertTrue("Still acknowledged: ${book.pending.map { it.type }}", book.pending.isEmpty())
        assertEquals(acknowledged.alarms.single { it.type == AlarmType.POWER_DISCONNECTED }.raisedAtMs,
            book.alarms.single { it.type == AlarmType.POWER_DISCONNECTED }.raisedAtMs)

        // A new pairing still starts an empty book, so the other Sensor's power loss is raised.
        target.emit("U")
        delay(100)
        telemetry.emit(unplugged("U", time = 3))
        awaitBook { b -> b.pending.any { it.type == AlarmType.POWER_DISCONNECTED } }
        job.cancel()
    }
}
