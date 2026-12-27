package com.jd.app.monitor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** ISSUE-DEC27.6-O344: the alarm notification's Silence and Acknowledge buttons. */
class AlarmNotificationActionTest {

    private fun pending(type: AlarmType) = Alarm(type, raisedAtMs = 0L, isActive = true, isAcknowledged = false)
    private fun acknowledged(type: AlarmType) = Alarm(type, raisedAtMs = 0L, isActive = true, isAcknowledged = true)
    private val tilt = AlarmBook(listOf(pending(AlarmType.TILT_ALERT)))

    @Test
    fun whileTheSirenSoundsBothButtonsShow() {
        assertEquals(
            listOf(AlarmNotificationAction.SILENCE, AlarmNotificationAction.ACKNOWLEDGE),
            alarmNotificationActions(tilt, isSirenEpisodeOn = true)
        )
    }

    @Test
    fun afterTheSirenEpisodeOnlyAcknowledgeShows() {
        assertEquals(listOf(AlarmNotificationAction.ACKNOWLEDGE), alarmNotificationActions(tilt, isSirenEpisodeOn = false))
    }

    @Test
    fun aSilentAlarmShowsOnlyAcknowledge() {
        val silent = AlarmBook(listOf(Alarm(AlarmType.TILT_ALERT, raisedAtMs = 0L, isActive = true, isAcknowledged = false, isSilent = true)))
        assertEquals(listOf(AlarmNotificationAction.ACKNOWLEDGE), alarmNotificationActions(silent, isSirenEpisodeOn = true))
    }

    @Test
    fun noPendingAlarmShowsNoButton() {
        assertEquals(emptyList<AlarmNotificationAction>(), alarmNotificationActions(AlarmBook(), isSirenEpisodeOn = true))
        val done = AlarmBook(listOf(acknowledged(AlarmType.TILT_ALERT)))
        assertEquals(emptyList<AlarmNotificationAction>(), alarmNotificationActions(done, isSirenEpisodeOn = true))
    }

    @Test
    fun eachButtonRunsItsOwnEngineCall() {
        val calls = mutableListOf<String>()
        val run = { action: String? ->
            runAlarmNotificationAction(AlarmNotificationAction.of(action), silence = { calls += "silence" }, acknowledge = { calls += "acknowledge" })
        }
        run(AlarmNotificationAction.SILENCE.intentAction)
        run(AlarmNotificationAction.ACKNOWLEDGE.intentAction)
        run("com.jd.app.monitor.action.UNKNOWN")
        run(null)
        assertEquals(listOf("silence", "acknowledge"), calls)
    }

    @Test
    fun anUnknownActionMapsToNothing() {
        assertNull(AlarmNotificationAction.of("other"))
    }
}
