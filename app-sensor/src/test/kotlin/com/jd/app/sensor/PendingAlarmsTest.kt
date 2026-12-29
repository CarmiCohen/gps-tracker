package com.jd.app.sensor

import com.jd.core.shared.RowStatus
import com.jd.core.shared.UserTextKey
import com.jd.core.shared.userText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** SIMP-NOV8.103-S1: a sensing tick sends one alarm, the oldest waiting; no alarm found on the same tick is lost. */
class PendingAlarmsTest {

    private val breach = PendingAlarms.Alarm(RowStatus.GEOFENCE_BREACH, userText(UserTextKey.GEOFENCE_BREACH, 300, 150, 10))
    // A second alarm found on the same tick; a GPS jump is no alarm (ISSUE-DEC26.5-O338).
    private val light = PendingAlarms.Alarm(RowStatus.LIGHT_ALERT, userText(UserTextKey.LIGHT_ALERT, 900, 10))
    private val noise = PendingAlarms.Alarm(RowStatus.ACOUSTIC_ALERT, userText(UserTextKey.ACOUSTIC_ALERT, -40, -70, 30))

    @Test
    fun aTickWithNothingFoundAndNothingWaitingSendsNoAlarm() {
        val alarms = PendingAlarms()
        assertNull(alarms.takeForTick(null, null))
        assertFalse(alarms.isNotEmpty())
    }

    @Test
    fun twoAlarmsFoundOnOneTickAreBothSent() {
        val alarms = PendingAlarms()
        assertEquals(breach, alarms.takeForTick(breach, light))
        assertTrue("The second alarm waits for the next tick", alarms.isNotEmpty())
        assertEquals(light, alarms.takeForTick(null, null))
        assertNull(alarms.takeForTick(null, null))
    }

    @Test
    fun aSensorAlertQueuedBeforeTheTickGoesFirst() {
        val alarms = PendingAlarms()
        alarms.add(noise)
        assertEquals(noise, alarms.takeForTick(breach, null))
        assertEquals(breach, alarms.takeForTick(null, null))
        assertFalse(alarms.isNotEmpty())
    }

    /** ISSUE-DEC26.3-O332: a lift's measured height waits with its alarm and goes out on its tick. */
    @Test
    fun aMotionAlertKeepsItsDetailUntilSent() {
        val detail = userText(UserTextKey.LIFT_DETAIL_ACCELEROMETER, 34, 1.0)
        val lift = PendingAlarms.Alarm(RowStatus.LIFT_ALERT, userText(UserTextKey.LIFT_ALERT, detail), detail)
        val alarms = PendingAlarms()
        alarms.add(lift)
        assertEquals(detail, alarms.takeForTick(breach, null)?.detail)
        assertNull("A breach tells no detail", alarms.takeForTick(null, null)?.detail)
    }

    @Test
    fun anAlarmFoundAloneIsSentOnItsOwnTick() {
        val alarms = PendingAlarms()
        assertEquals(light, alarms.takeForTick(null, light))
        assertFalse(alarms.isNotEmpty())
    }
}
