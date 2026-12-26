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
        // A growing tamper score keeps its alarm; only its finding changes.
        val tamper = book(pending(AlarmType.TAMPER_SUSPECTED))
        val grown = tamper.copy(tamperFinding = com.jd.core.shared.TamperFinding(5_000L, listOf(com.jd.core.shared.TamperEvidence.NOISE)))
        assertEquals(SirenEpisodeChange.NONE, sirenEpisodeChange(tamper, grown))
        // ISSUE-DEC26.2-O329: a new incident is a new alarm, raised anew.
        val newIncident = book(pending(AlarmType.TILT_ALERT).copy(raisedAtMs = 5_000L))
        assertEquals(SirenEpisodeChange.START, sirenEpisodeChange(tilt, newIncident))
    }

    @Test
    fun oneOfSeveralEndingStartsNoEpisode() {
        val both = book(pending(AlarmType.TILT_ALERT), pending(AlarmType.POWER_DISCONNECTED))
        assertEquals(SirenEpisodeChange.NONE, sirenEpisodeChange(both, book(pending(AlarmType.TILT_ALERT))))
    }

    /** ISSUE-DEC4.0-O200: a silent alarm is shown and recorded, but starts no siren. */
    @Test
    fun aSilentAlarmStartsNoEpisode() {
        assertEquals(SirenEpisodeChange.NONE, sirenEpisodeChange(none, book(pending(AlarmType.TILT_ALERT).copy(isSilent = true))))
        val tilt = book(pending(AlarmType.TILT_ALERT))
        val withSilentPower = book(pending(AlarmType.TILT_ALERT), pending(AlarmType.POWER_DISCONNECTED).copy(isSilent = true))
        assertEquals("An older sounding alarm is not sounded again", SirenEpisodeChange.NONE, sirenEpisodeChange(tilt, withSilentPower))
    }

    /** ISSUE-DEC4.0-O200: Silent turned on ends the episode; turned off again, it starts none for the waiting alarms. */
    @Test
    fun silentOnEndsTheEpisodeAndSilentOffStartsNone() {
        val tilt = book(pending(AlarmType.TILT_ALERT))
        val silenced = book(pending(AlarmType.TILT_ALERT).copy(isSilent = true))
        assertEquals(SirenEpisodeChange.END, sirenEpisodeChange(tilt, silenced))
        assertEquals(SirenEpisodeChange.NONE, sirenEpisodeChange(silenced, tilt))
    }

    @Test
    fun theEpisodeEndsWhenNothingIsPending() {
        val tilt = book(pending(AlarmType.TILT_ALERT))
        assertEquals(SirenEpisodeChange.END, sirenEpisodeChange(tilt, book(acknowledged(AlarmType.TILT_ALERT))))
        assertEquals(SirenEpisodeChange.END, sirenEpisodeChange(tilt, none))
        assertEquals(SirenEpisodeChange.NONE, sirenEpisodeChange(none, none))
    }
}
