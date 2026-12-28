package com.jd.app.monitor

import com.jd.core.shared.AlertSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** ISSUE-DEC27.16-O358: a pending alarm, event or state, rings again every [ALARM_REPEAT_MS] until acknowledged. */
class AlarmReminderTest {
    private val settings = AlertSettings()
    private val lift = setOf(AlarmType.LIFT_ALERT)

    /** A lift whose row has passed: the condition is gone, the alarm waits. */
    private fun waitingLift(): AlarmBook = AlarmBook().update(lift, settings, nowMs = 0L).update(emptySet(), settings, nowMs = 1_000L)

    @Test
    fun `one repeat time for every alarm, 5 minutes`() {
        assertEquals(5 * 60_000L, ALARM_REPEAT_MS)
    }

    @Test
    fun `an unacknowledged event alarm rings again 5 minutes after its raise`() {
        val waiting = waitingLift()
        assertFalse("Still pending, its condition gone", waiting.alarms.single().isActive)
        val before = waiting.update(emptySet(), settings, ALARM_REPEAT_MS - 1)
        assertEquals("Quiet just before", emptySet<AlarmType>(), before.newlySoundingTypes(waiting))
        val again = before.update(emptySet(), settings, ALARM_REPEAT_MS)
        assertEquals(setOf(AlarmType.LIFT_ALERT), again.newlySoundingTypes(before))
        assertEquals("A fresh siren episode", SirenEpisodeChange.START, sirenEpisodeChange(before, again))
        assertTrue("Posted anew for the alarm screen", notificationPostedAnew(before, again))
        assertEquals("The same alarm, its raise kept", 0L, again.alarms.single().raisedAtMs)
        assertEquals(
            listOf(PlainEvent(com.jd.core.shared.EventLevel.ALARM, alarmMessage(AlarmType.LIFT_ALERT) + REPEAT_INFIX + "not acknowledged", kind = "LIFT_ALERT")),
            alarmEvents(before, again, ALARM_REPEAT_MS).plain()
        )
    }

    @Test
    fun `the next reminder counts from the last ring`() {
        val first = waitingLift().update(emptySet(), settings, ALARM_REPEAT_MS)
        val later = first.update(emptySet(), settings, 2 * ALARM_REPEAT_MS - 1)
        assertEquals(emptySet<AlarmType>(), later.newlySoundingTypes(first))
        val second = later.update(emptySet(), settings, 2 * ALARM_REPEAT_MS)
        assertEquals(setOf(AlarmType.LIFT_ALERT), second.newlySoundingTypes(later))
    }

    @Test
    fun `an unacknowledged state alarm is reminded too`() {
        val power = setOf(AlarmType.POWER_DISCONNECTED)
        val raised = AlarmBook().update(power, settings, nowMs = 0L)
        val again = raised.update(power, settings, ALARM_REPEAT_MS)
        assertEquals(setOf(AlarmType.POWER_DISCONNECTED), again.newlySoundingTypes(raised))
        assertEquals(
            listOf(alarmMessage(AlarmType.POWER_DISCONNECTED) + REPEAT_INFIX + "not acknowledged"),
            alarmEvents(raised, again, ALARM_REPEAT_MS).map { it.message }
        )
    }

    @Test
    fun `an acknowledged alarm is not reminded`() {
        val acknowledged = AlarmBook().update(lift, settings, nowMs = 0L).acknowledge(nowMs = 1_000L)
        val later = acknowledged.update(emptySet(), settings, 10 * ALARM_REPEAT_MS)
        assertTrue(later.pending.isEmpty())
        val power = setOf(AlarmType.POWER_DISCONNECTED)
        val held = AlarmBook().update(power, settings, 0L).acknowledge(0L)
        assertFalse("No repeat after the acknowledgement of a state alarm without one", held.update(power, settings, 10 * ALARM_REPEAT_MS).needsSiren)
    }

    @Test
    fun `a switched-off alarm is never reminded`() {
        val off = settings.copy(liftAlert = false)
        val inhibited = AlarmBook().update(lift, off, nowMs = 0L)
        assertEquals(emptySet<AlarmType>(), inhibited.update(lift, off, ALARM_REPEAT_MS).newlyPendingTypes(inhibited))
    }
}
