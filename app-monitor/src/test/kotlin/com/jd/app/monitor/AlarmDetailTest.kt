package com.jd.app.monitor

import com.jd.core.shared.AlertSettings
import com.jd.core.shared.RowStatus
import com.jd.core.shared.LocationUpdate
import com.jd.core.shared.UserTextKey
import com.jd.core.shared.userText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ISSUE-DEC26.3-O332: what the Sensor measured for an alarm, such as a lift's height, rides on its alarm row; the
 * Monitor's alarm keeps it, and its Events line and alarm screen tell it after a colon.
 */
class AlarmDetailTest {

    private val liftDetail = userText(UserTextKey.LIFT_DETAIL_ACCELEROMETER, 34, 1.0)

    private fun liftReading(detail: com.jd.core.shared.UserText? = liftDetail) =
        LocationUpdate(deviceId = "T", status = RowStatus.LIFT_ALERT, timestamp = 1_000L, alertDetail = detail)
            .toTrackerReading(1_000L)

    private fun raise(detail: com.jd.core.shared.UserText? = liftDetail): AlarmBook =
        AlarmBook().update(setOf(AlarmType.LIFT_ALERT), AlertSettings(), 1_000L, sensorAlarmDetails(liftReading(detail)))

    @Test
    fun theAlarmRowsDetailIsKeptByTheRaisedAlarm() {
        assertEquals(mapOf(AlarmType.LIFT_ALERT to liftDetail), sensorAlarmDetails(liftReading()))
        assertEquals(liftDetail, raise().alarms.single().detail)
    }

    @Test
    fun aRowWithoutAnAlarmOrADetailTellsNone() {
        assertEquals(emptyMap<AlarmType, Any>(), sensorAlarmDetails(liftReading(detail = null)))
        val valid = LocationUpdate(deviceId = "T", status = RowStatus.VALID, alertDetail = liftDetail).toTrackerReading(1_000L)
        assertEquals(emptyMap<AlarmType, Any>(), sensorAlarmDetails(valid))
        assertNull(raise(detail = null).alarms.single().detail)
    }

    @Test
    fun theDetailStaysWhileTheAlarmWaits() {
        val later = raise().update(emptySet(), AlertSettings(), 2_000L)
        assertEquals(liftDetail, later.alarms.single().detail)
    }

    @Test
    fun theEventsLineTellsTheHeight() {
        val line = alarmEvents(AlarmBook(), raise(), 1_000L).single()
        assertTrue(line.message, line.message.contains("cm up"))
        assertTrue(line.message, line.message.contains("34"))
        assertEquals(AlarmType.LIFT_ALERT.name, line.kind)
    }

    @Test
    fun aLineWithoutADetailIsTheTitleAlone() {
        val line = alarmEvents(AlarmBook(), raise(detail = null), 1_000L).single()
        assertEquals(AlarmType.LIFT_ALERT.title, line.message.removeSuffix(" (silent)"))
    }

    @Test
    fun theAlarmScreenTellsTheHeight() {
        val text = raise().alarms.single().descriptionText("S-A15")
        assertEquals(UserTextKey.ALARM_WITH_DETAIL.name, text.key)
        val shown = text.message()
        assertTrue(shown, shown.contains("S-A15"))
        assertTrue(shown, shown.endsWith(liftDetail.message()))
    }
}
