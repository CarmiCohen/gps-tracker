package com.jd.app.monitor

import com.jd.core.shared.AlertSettings
import com.jd.core.shared.JammingJudge
import com.jd.core.shared.LocationUpdate
import com.jd.core.shared.RadioSample
import com.jd.core.shared.RowStatus
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ISSUE-DEC1.2-O184: the Sensor's jamming alert raises `Sensor jamming suspected` (chip `JAMMED?`), switched by
 * `Jammer / GPS Jump Detection`; and with both signals just fallen in the newest rows, offline and GPS loss read `JAMMED?`.
 */
class JammingAlarmTest {

    private val texts = com.jd.core.ui.StringsXmlTexts(listOf(R.string::class.java), listOf("app-monitor"))

    private fun reading(status: RowStatus = RowStatus.VALID, atMs: Long = 1_000L, cn0: Float? = null, cell: Int? = null, noService: Boolean = false) =
        TrackerReading(atMs, atMs, 80, true, 30f, 32.0, 34.0, 5f, status, gnssCn0DbHz = cn0, cellDbm = cell, isCellNoService = noService)

    @Test
    fun aJammingRowRaisesTheJammingAlarmSwitchedByJammerDetection() {
        val holding = alarmConditions(reading(RowStatus.JAMMING_ALERT), watchingSinceMs = 0L, nowMs = 1_000L, active = emptySet())
        assertEquals(setOf(AlarmType.JAMMING_SUSPECTED), holding)
        assertEquals(AlarmType.JAMMING_SUSPECTED, violationAlarm(RowStatus.JAMMING_ALERT))
        assertTrue(AlarmType.JAMMING_SUSPECTED.isEvent)
        assertEquals("JAMMED?", texts.get(AlarmType.JAMMING_SUSPECTED.chipLabel))
        assertTrue(AlertSettings().allows(AlarmType.JAMMING_SUSPECTED))
        assertFalse(AlertSettings(jammerDetection = false).allows(AlarmType.JAMMING_SUSPECTED))
    }

    @Test
    fun rowsKeepTheLastMinuteOfSignalsAndSkipRowsWithout() {
        var radio = emptyList<RadioSample>()
        for (s in 0..70 step 5) radio = radio.withRow(reading(atMs = s * 1_000L, cn0 = 32f, cell = -85))
        radio = radio.withRow(reading(atMs = 71_000L)) // Backfill: no signals.
        assertEquals(10_000L, radio.first().atMs)
        assertEquals(70_000L, radio.last().atMs)

        val fallen = radio.withRow(reading(atMs = 75_000L, cn0 = 0f, noService = true))
        assertNotNull(JammingJudge.bothFell(fallen))
        assertEquals(null, JammingJudge.bothFell(radio))
    }

    @Test
    fun offlineAndGpsLossReadJammedOnceWhileBothSignalsJustFell() {
        val book = AlarmBook(
            listOf(
                Alarm(AlarmType.TRACKER_OFFLINE, 0L, isActive = true, isAcknowledged = false),
                Alarm(AlarmType.GPS_SIGNAL_LOSS, 0L, isActive = true, isAcknowledged = false),
                Alarm(AlarmType.POWER_DISCONNECTED, 0L, isActive = true, isAcknowledged = false)
            ),
            isJammingSuspected = true
        )
        assertEquals(
            listOf(StateChip("JAMMED?", ChipStyle.ALARM), StateChip("POWER OFF", ChipStyle.ALARM)),
            stateChips(book, emptyList(), isMoving = false, nowMs = 1_000L, texts = texts)
        )
        assertEquals(
            listOf("OFFLINE", "POWER OFF", "NO GPS"),
            stateChips(book.copy(isJammingSuspected = false), emptyList(), false, 1_000L, texts).map { it.label }
        )
        // Beside the Sensor's own jamming alarm, one JAMMED? only.
        val withAlarm = book.copy(alarms = book.alarms + Alarm(AlarmType.JAMMING_SUSPECTED, 0L, isActive = true, isAcknowledged = false))
        assertEquals(
            listOf("POWER OFF", "JAMMED?"),
            stateChips(withAlarm, emptyList(), isMoving = false, nowMs = 1_000L, texts = texts).map { it.label }
        )
    }

    @Test
    fun theAlarmBookTellsWhenTheNewestRowsShowBothSignalsFallen() = runBlocking {
        fun row(s: Int, cn0: Float, cell: Int?) = LocationUpdate(
            deviceId = "T", timestamp = s * 1_000L, lat = 32.0, lng = 34.0, accuracy = 5f, isPluggedIn = true,
            gnssCn0DbHz = cn0, cellDbm = cell, isCellNoService = cell == null
        )
        suspend fun lastBook(rows: List<LocationUpdate>): AlarmBook {
            var now = 0L
            // The Monitor's clock follows the rows' time as they are read.
            return alarmBooks(
                target = flowOf("T"),
                telemetry = rows.asFlow().onEach { now = it.timestamp },
                settings = flowOf(AlertSettings()),
                ticks = flowOf(),
                acknowledgements = flowOf(),
                clock = { now }
            ).toList().last()
        }
        val clear = (0..40 step 5).map { row(it, 32f, -85) }
        assertFalse(lastBook(clear).isJammingSuspected)
        assertTrue(lastBook(clear + row(45, 1f, null)).isJammingSuspected)
        // Signals back on a newer row: no longer.
        assertFalse(lastBook(clear + row(45, 1f, null) + row(50, 32f, -85)).isJammingSuspected)
    }
}
