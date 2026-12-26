package com.jd.app.monitor

import com.jd.core.shared.ACOUSTIC_ALERT_STATUS
import com.jd.core.shared.AlertSettings
import com.jd.core.shared.EventLevel
import com.jd.core.shared.LIGHT_ALERT_STATUS
import com.jd.core.shared.LocationUpdate
import com.jd.core.shared.SIT_ALERT_STATUS
import com.jd.core.shared.TILT_ALERT_STATUS
import com.jd.core.shared.TamperEvidence
import com.jd.core.shared.TamperFinding
import com.jd.core.shared.VIBRATION_ALERT_STATUS
import com.jd.core.ui.shown
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ISSUE-NOV25.9-O140: the Monitor sums the Sensor's evidence of the last 3 min, also from silent alarms, and sounds one
 * `Tamper suspected` alarm when it exceeds the limit; again only when the evidence grows, also from inhibited alarms
 * (ISSUE-DEC6.1-O205). The Siren box silences it; its own switch inhibits it.
 */
class TamperAlarmTest {

    private class Watch(scope: CoroutineScope) {
        val telemetry = MutableSharedFlow<LocationUpdate>(extraBufferCapacity = 16)
        val settings = MutableSharedFlow<AlertSettings>(replay = 1)
        val ticks = MutableSharedFlow<Unit>(extraBufferCapacity = 16)
        val acks = MutableSharedFlow<Unit>(extraBufferCapacity = 16)
        val latest = MutableStateFlow<AlarmBook?>(null)
        @Volatile var nowMs = START_MS
        private var rows = 0
        val job = scope.launch {
            alarmBooks(MutableStateFlow("T"), telemetry, settings, ticks, acks, MutableStateFlow(true), MutableStateFlow(true)) { nowMs }
                .collect { latest.value = it }
        }

        suspend fun ready() = withTimeout(5.seconds) {
            listOf(telemetry, ticks, acks).forEach { flow -> flow.subscriptionCount.first { it > 0 } }
        }

        /** A new row with [status]; [sameAsLast] repeats the previous row's time, as a copy by relay and push. */
        suspend fun row(status: String = "VALID", held: Int = 0, sameAsLast: Boolean = false) {
            if (!sameAsLast) rows++
            telemetry.emit(
                LocationUpdate(
                    deviceId = "T", lat = 32.0, lng = 34.0, accuracy = 5f, batteryLevel = 80, isCharging = true,
                    tempCelsius = 30f, status = status, timestamp = 1_000L * rows, heldBackAlerts = held
                )
            )
            settle()
            tick()
        }

        /** One evaluation at [nowMs]. */
        suspend fun tick() {
            ticks.emit(Unit)
            settle()
        }

        /** The book may stay unchanged, so there is nothing to wait for: the scan runs while this test is suspended. */
        private suspend fun settle() {
            kotlinx.coroutines.delay(50.milliseconds)
        }

        fun pending(): List<AlarmType> = latest.value?.pending?.map { it.type }.orEmpty()
    }

    private fun watching(settings: AlertSettings = AlertSettings(), test: suspend Watch.() -> Unit) = runBlocking {
        val watch = Watch(this)
        watch.settings.emit(settings)
        watch.ready()
        watch.tick()
        watch.test()
        watch.job.cancel()
    }

    @Test
    fun `one detection alone is no tamper suspicion`() = watching {
        row(VIBRATION_ALERT_STATUS)
        tick()
        assertFalse(AlarmType.TAMPER_SUSPECTED in pending())
    }

    @Test
    fun `a sit with a vibration raises it, also with both alarms silent`() =
        watching(AlertSettings(sitAlert = false, tamperAlert = false)) {
            row(SIT_ALERT_STATUS)
            row(VIBRATION_ALERT_STATUS)
            tick()
            // The inhibited alarms are recorded, not pending; only the suspicion shows and sounds (ISSUE-DEC6.1-O205).
            assertEquals(listOf(AlarmType.TAMPER_SUSPECTED), pending())
            assertEquals(listOf(AlarmType.TAMPER_SUSPECTED), latest.value!!.sounding.map { it.type })
            assertEquals(listOf(TamperEvidence.SIT, TamperEvidence.VIBRATION), latest.value!!.tamperFinding!!.evidence)
        }

    @Test
    fun `a noise with a light change raises it`() = watching {
        row(ACOUSTIC_ALERT_STATUS)
        row(LIGHT_ALERT_STATUS)
        assertTrue(AlarmType.TAMPER_SUSPECTED in pending())
    }

    /** ISSUE-DEC26.2-O328: alerts the cool-down held back repeat the kind already counted, so they add nothing. */
    @Test
    fun `the same kind held back by the cool-down does not raise it`() = watching(AlertSettings(tamperAlert = false)) {
        row(ACOUSTIC_ALERT_STATUS)
        row(held = 1)
        row(held = 1)
        row(held = 3)
        assertFalse("One noise repeating is one kind", AlarmType.TAMPER_SUSPECTED in pending())
        row(LIGHT_ALERT_STATUS)
        assertTrue("A second kind raises it", AlarmType.TAMPER_SUSPECTED in pending())
        assertEquals(listOf(TamperEvidence.NOISE, TamperEvidence.LIGHT), latest.value!!.tamperFinding!!.evidence)
    }

    @Test
    fun `the Sensor going offline right after a detection raises it`() = watching(AlertSettings(tiltAlert = false)) {
        row(TILT_ALERT_STATUS)
        nowMs += TRACKER_PRESENT_MS + 1_000L
        tick()
        assertTrue(AlarmType.TRACKER_FORCED_OFFLINE in pending())
        assertTrue(AlarmType.TAMPER_SUSPECTED in pending())
        assertEquals(listOf(TamperEvidence.TILT, TamperEvidence.OFFLINE), latest.value!!.tamperFinding!!.evidence)
    }

    @Test
    fun `an acknowledged suspicion returns only when the evidence grows`() = watching {
        row(SIT_ALERT_STATUS)
        row(VIBRATION_ALERT_STATUS)
        assertTrue(AlarmType.TAMPER_SUSPECTED in pending())
        acks.emit(Unit)
        tick()
        nowMs += 10_000L
        row(VIBRATION_ALERT_STATUS)
        tick()
        assertFalse("The same evidence again: no new siren", AlarmType.TAMPER_SUSPECTED in pending())
        row(TILT_ALERT_STATUS)
        assertTrue("A third kind: raised again", AlarmType.TAMPER_SUSPECTED in pending())
    }

    @Test
    fun `evidence older than the window no longer counts`() = watching {
        row(SIT_ALERT_STATUS)
        nowMs += com.jd.core.shared.TAMPER_WINDOW_MS
        row(VIBRATION_ALERT_STATUS)
        tick()
        assertFalse(AlarmType.TAMPER_SUSPECTED in pending())
    }

    /** ISSUE-DEC6.1-O205: its own switch inhibits it; the Siren box (ISSUE-DEC4.0-O200) only silences it. */
    @Test
    fun `its own switch inhibits it and the Siren box silences it`() {
        watching(AlertSettings(tamperSuspicion = false)) {
            row(SIT_ALERT_STATUS)
            row(VIBRATION_ALERT_STATUS)
            assertFalse(AlarmType.TAMPER_SUSPECTED in pending())
            val alarms = latest.value!!.alarms
            // Found and recorded, but inhibited: it holds one evaluation, so its alarm has passed by now.
            assertTrue("Found", latest.value!!.tamperFinding != null)
            assertTrue(alarms.none { it.type == AlarmType.TAMPER_SUSPECTED && !it.isInhibited })
            assertFalse("Its own switch only", alarms.single { it.type == AlarmType.VIBRATION_ALERT }.isSilent)
        }
        watching(AlertSettings(globalMute = true)) {
            row(SIT_ALERT_STATUS)
            row(VIBRATION_ALERT_STATUS)
            assertTrue(AlarmType.TAMPER_SUSPECTED in pending())
            assertTrue(latest.value!!.alarms.all { it.isSilent })
            assertFalse(latest.value!!.needsSiren)
        }
    }

    @Test
    fun `a less sensitive limit needs more evidence`() = watching(AlertSettings(tamperSensitivity = 0.1f)) {
        row(SIT_ALERT_STATUS)
        row(VIBRATION_ALERT_STATUS)
        assertFalse(AlarmType.TAMPER_SUSPECTED in pending())
        row(LIGHT_ALERT_STATUS)
        assertTrue(AlarmType.TAMPER_SUSPECTED in pending())
    }

    @Test
    fun `the Events list the suspicion and its evidence`() {
        val finding = TamperFinding(START_MS, listOf(TamperEvidence.SIT, TamperEvidence.VIBRATION))
        val raised = AlarmBook().update(setOf(AlarmType.TAMPER_SUSPECTED), AlertSettings(), START_MS).copy(tamperFinding = finding)
        val events = alarmEvents(AlarmBook(), raised, START_MS)
        assertEquals(listOf("Tamper suspected", "Tamper evidence within 3 min: sit, vibration"), events.map { it.message })
        assertEquals(EventLevel.INFO, events[1].level)
        // ISSUE-NOV25.22-O152: the evidence line by key, shown from strings.xml.
        val texts = com.jd.core.ui.StringsXmlTexts(listOf(com.jd.core.ui.R.string::class.java), listOf("core-ui"))
        assertEquals(events[1].message, events[1].text!!.shown(texts))
        assertNull("Switched off: no evidence line", alarmEvents(AlarmBook(), AlarmBook().copy(tamperFinding = finding), START_MS).firstOrNull())
    }

    private companion object {
        const val START_MS = 1_000_000L
    }
}
