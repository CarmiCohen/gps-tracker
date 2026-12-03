package com.jd.app.monitor

import org.junit.Assert.assertEquals
import org.junit.Test

/** ISSUE-DEC2.3-O191: a new alarm on a phone in use opens the alarm screen itself, if Android allows it to appear on top. */
class AlarmScreenStartTest {

    private val none = AlarmBook()
    private fun book(vararg alarms: Alarm) = AlarmBook(alarms.toList())
    private fun pending(type: AlarmType) = Alarm(type, raisedAtMs = 0L, isActive = true, isAcknowledged = false)
    private fun acknowledged(type: AlarmType) = Alarm(type, raisedAtMs = 0L, isActive = true, isAcknowledged = true)

    @Test
    fun aNewAlarmOnAPhoneInUseOpensTheScreen() {
        assertEquals(AlarmScreenStart.OPEN, alarmScreenStart(none, book(pending(AlarmType.POWER_DISCONNECTED)), isInUse = true, canAppearOnTop = true))
    }

    @Test
    fun withTheScreenOffTheFullScreenNotificationOpensIt() {
        assertEquals(AlarmScreenStart.NONE, alarmScreenStart(none, book(pending(AlarmType.POWER_DISCONNECTED)), isInUse = false, canAppearOnTop = true))
    }

    @Test
    fun withoutAppearOnTopTheMissedStartIsReported() {
        assertEquals(AlarmScreenStart.NO_ACCESS, alarmScreenStart(none, book(pending(AlarmType.TILT_ALERT)), isInUse = true, canAppearOnTop = false))
    }

    @Test
    fun anAlarmAlreadyPendingDoesNotReopenTheScreen() {
        val before = book(pending(AlarmType.TILT_ALERT))
        assertEquals(AlarmScreenStart.NONE, alarmScreenStart(before, before, isInUse = true, canAppearOnTop = true))
        assertEquals(AlarmScreenStart.NONE, alarmScreenStart(before, none, isInUse = true, canAppearOnTop = true))
    }

    @Test
    fun aSecondAlarmBesideAPendingOneOpensTheScreen() {
        val before = book(pending(AlarmType.TILT_ALERT))
        val after = book(pending(AlarmType.TILT_ALERT), pending(AlarmType.LIFT_ALERT))
        assertEquals(AlarmScreenStart.OPEN, alarmScreenStart(before, after, isInUse = true, canAppearOnTop = true))
    }

    @Test
    fun anAlarmRaisedAgainAfterItsAcknowledgementOpensTheScreen() {
        val before = book(acknowledged(AlarmType.GEOFENCE_BREACH))
        val after = book(pending(AlarmType.GEOFENCE_BREACH))
        assertEquals(AlarmScreenStart.OPEN, alarmScreenStart(before, after, isInUse = true, canAppearOnTop = true))
    }
}
