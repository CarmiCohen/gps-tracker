package com.jd.app.monitor

import org.junit.Assert.assertEquals
import org.junit.Test

/** ISSUE-DEC3.6-O199: a newly raised alarm starts a fresh siren episode, also beside older unacknowledged ones. */
class SirenEpisodeTest {

    private val none = AlarmBook()
    private fun book(vararg alarms: Alarm) = AlarmBook(alarms.toList())
    private fun pending(type: AlarmType) = Alarm(type, raisedAtMs = 0L, isActive = true, isAcknowledged = false)
    private fun acknowledged(type: AlarmType) = Alarm(type, raisedAtMs = 0L, isActive = true, isAcknowledged = true)

    @Test
    fun theFirstAlarmStartsAnEpisode() {
        assertEquals(SirenEpisodeChange.START, sirenEpisodeChange(none, book(pending(AlarmType.TILT_ALERT))))
    }

    @Test
    fun aNewAlarmBesideAnUnacknowledgedOneStartsAFreshEpisode() {
        val tilt = book(pending(AlarmType.TILT_ALERT))
        val withPower = book(pending(AlarmType.TILT_ALERT), pending(AlarmType.POWER_DISCONNECTED))
        assertEquals(SirenEpisodeChange.START, sirenEpisodeChange(tilt, withPower))
    }

    @Test
    fun anAlarmRaisedAgainAfterItsAcknowledgementStartsAnEpisode() {
        val before = book(acknowledged(AlarmType.GEOFENCE_BREACH), pending(AlarmType.TILT_ALERT))
        val after = book(pending(AlarmType.GEOFENCE_BREACH), pending(AlarmType.TILT_ALERT))
        assertEquals(SirenEpisodeChange.START, sirenEpisodeChange(before, after))
    }

    @Test
    fun theSamePendingAlarmsStartNoEpisode() {
        val tilt = book(pending(AlarmType.TILT_ALERT))
        assertEquals(SirenEpisodeChange.NONE, sirenEpisodeChange(tilt, tilt))
        val grown = book(pending(AlarmType.TILT_ALERT).copy(raisedAtMs = 5_000L))
        assertEquals(SirenEpisodeChange.NONE, sirenEpisodeChange(tilt, grown))
    }

    @Test
    fun oneOfSeveralEndingStartsNoEpisode() {
        val both = book(pending(AlarmType.TILT_ALERT), pending(AlarmType.POWER_DISCONNECTED))
        assertEquals(SirenEpisodeChange.NONE, sirenEpisodeChange(both, book(pending(AlarmType.TILT_ALERT))))
    }

    @Test
    fun theEpisodeEndsWhenNothingIsPending() {
        val tilt = book(pending(AlarmType.TILT_ALERT))
        assertEquals(SirenEpisodeChange.END, sirenEpisodeChange(tilt, book(acknowledged(AlarmType.TILT_ALERT))))
        assertEquals(SirenEpisodeChange.END, sirenEpisodeChange(tilt, none))
        assertEquals(SirenEpisodeChange.NONE, sirenEpisodeChange(none, none))
    }
}
