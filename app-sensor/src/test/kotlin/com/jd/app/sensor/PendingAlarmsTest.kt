package com.jd.app.sensor

import com.jd.core.shared.UserTextKey
import com.jd.core.shared.userText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** SIMP-NOV8.103-S1: a sensing tick sends one alarm, the oldest waiting; no alarm found on the same tick is lost. */
class PendingAlarmsTest {

    private val breach = PendingAlarms.Alarm("GEOFENCE_BREACH", userText(UserTextKey.GEOFENCE_BREACH, 300, 150, 10))
    private val movement = PendingAlarms.Alarm("JUMP", userText(UserTextKey.VIOLATION_DETECTED, "JUMP", "far"))
    private val noise = PendingAlarms.Alarm("ACOUSTIC_ALERT", userText(UserTextKey.ACOUSTIC_ALERT, -40, -70, 30))

    @Test
    fun aTickWithNothingFoundAndNothingWaitingSendsNoAlarm() {
        val alarms = PendingAlarms()
        assertNull(alarms.takeForTick(null, null))
        assertFalse(alarms.isNotEmpty())
    }

    @Test
    fun aBreachAndAMovementVerdictOnOneTickAreBothSent() {
        val alarms = PendingAlarms()
        assertEquals(breach, alarms.takeForTick(breach, movement))
        assertTrue("The movement verdict waits for the next tick", alarms.isNotEmpty())
        assertEquals(movement, alarms.takeForTick(null, null))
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

    @Test
    fun aMovementVerdictAloneIsSentOnItsOwnTick() {
        val alarms = PendingAlarms()
        assertEquals(movement, alarms.takeForTick(null, movement))
        assertFalse(alarms.isNotEmpty())
    }
}
