package com.jd.app.monitor

import com.jd.core.shared.AlertSettings
import com.jd.core.shared.LevelCondition
import com.jd.core.shared.LevelSince
import com.jd.core.shared.LocationUpdate
import com.jd.core.shared.UserTextKey
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * ISSUE-DEC27.12-O349: a level alarm tells since when its condition held on the Sensor, not since this Monitor raised
 * it, so a restarted or reinstalled Monitor still shows the unplug's time.
 */
class AlarmSinceTest {

    private val minute = 60_000L

    private fun unpluggedRow(sensorNowMs: Long, since: LevelSince, isReplay: Boolean = false) = LocationUpdate(
        deviceId = "T", timestamp = sensorNowMs, isPluggedIn = false, lat = 32.0, lng = 35.0, accuracy = 5f,
        isRelayReplay = isReplay, levelSince = mapOf(LevelCondition.POWER_OFF to since)
    )

    private fun hhmmss(ms: Long) = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(ms))

    @Test
    fun theStartIsTakenOnTheMonitorsClockByTheRowsAge() {
        // The Sensor's clock 10 s ahead: the unplug 30 min before the row is 30 min before its receipt.
        val reading = unpluggedRow(100 * minute + 10_000L, LevelSince(70 * minute + 10_000L)).toTrackerReading(100 * minute)
        assertEquals(AlarmSince(70 * minute), reading.levelSince[AlarmType.POWER_DISCONNECTED])
    }

    @Test
    fun theReplayKeepsTheSensorsTime() {
        val reading = unpluggedRow(50 * minute, LevelSince(20 * minute), isReplay = true).toTrackerReading(100 * minute)
        assertEquals(AlarmSince(20 * minute), reading.levelSince[AlarmType.POWER_DISCONNECTED])
    }

    @Test
    fun aMonitorStartedLateShowsTheUnplugsTime() = runBlocking {
        val nowMs = 100 * minute
        val book = alarmBooks(
            target = flowOf("T"),
            telemetry = flowOf(unpluggedRow(nowMs, LevelSince(nowMs - 30 * minute))),
            settings = flowOf(AlertSettings()),
            ticks = flowOf(),
            acknowledgements = flowOf(),
            clock = { nowMs }
        ).last()
        val alarm = book.alarms.single { it.type == AlarmType.POWER_DISCONNECTED }
        assertEquals("Raised now", nowMs, alarm.raisedAtMs)
        assertEquals("Held since the unplug", nowMs - 30 * minute, alarm.sinceMs)
        assertEquals(nowMs - 30 * minute, book.heldSinceMs(alarm))
        assertTrue(alarm.descriptionText("T").message().endsWith(hhmmss(nowMs - 30 * minute)))
    }

    @Test
    fun aHeldAlarmTakesTheNewestStartAndNeverOneAfterItsRaise() {
        val raised = AlarmBook().update(setOf(AlarmType.POWER_DISCONNECTED), AlertSettings(), 10 * minute)
        assertEquals("Not told: the raise", 10 * minute, raised.alarms.single().sinceMs)
        val told = raised.update(
            setOf(AlarmType.POWER_DISCONNECTED), AlertSettings(), 11 * minute,
            since = mapOf(AlarmType.POWER_DISCONNECTED to AlarmSince(4 * minute))
        )
        assertEquals(4 * minute, told.alarms.single().sinceMs)
        assertEquals("Kept on a row not telling it", 4 * minute, told.update(setOf(AlarmType.POWER_DISCONNECTED), AlertSettings(), 12 * minute).alarms.single().sinceMs)
        val late = raised.update(
            setOf(AlarmType.POWER_DISCONNECTED), AlertSettings(), 11 * minute,
            since = mapOf(AlarmType.POWER_DISCONNECTED to AlarmSince(15 * minute))
        )
        assertEquals(10 * minute, late.alarms.single().sinceMs)
    }

    @Test
    fun aStartUnknownBeforeTheSensorsRestartSaysSo() {
        val book = AlarmBook().update(
            setOf(AlarmType.POWER_DISCONNECTED), AlertSettings(), 10 * minute,
            since = mapOf(AlarmType.POWER_DISCONNECTED to AlarmSince(7 * minute, isFromSensorStart = true))
        )
        val text = book.alarms.single().descriptionText("T")
        assertEquals(UserTextKey.ALARM_SINCE_SENSOR_START.name, text.key)
        assertEquals("Sensor T power disconnected since the Sensor's restart at ${hhmmss(7 * minute)}", text.message())
    }
}
