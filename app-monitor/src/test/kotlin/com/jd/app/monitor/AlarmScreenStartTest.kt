package com.jd.app.monitor

import com.jd.core.shared.AlertSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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

    /** ISSUE-DEC6.1-O204: with the Red alert screen box unchecked no alarm pops up; the notification still lists it. */
    @Test
    fun withTheRedAlertScreenOffNoScreenOpens() {
        val noScreen = AlertSettings(alertScreen = false)
        val raised = AlarmBook().update(setOf(AlarmType.POWER_DISCONNECTED), noScreen, nowMs = 0L)
        assertFalse(raised.isAlertScreenOn)
        assertEquals(listOf(AlarmType.POWER_DISCONNECTED), raised.pending.map { it.type })
        assertTrue("The siren is apart", raised.needsSiren)
        assertEquals(AlarmScreenStart.NONE, alarmScreenStart(none, raised, isInUse = true, canAppearOnTop = true))
        val screenOn = AlarmBook().update(setOf(AlarmType.POWER_DISCONNECTED), AlertSettings(), nowMs = 0L)
        assertEquals(AlarmScreenStart.OPEN, alarmScreenStart(none, screenOn, isInUse = true, canAppearOnTop = true))
    }

    /**
     * ISSUE-DEC6.1-O205, the user's case: Siren unchecked, Red alert screen checked, Ambient Light Sensor off. A light
     * row raises no red alert (no pending alarm, no screen, no siren); it is only recorded, as an info detection (O269).
     */
    @Test
    fun anInhibitedLightRaisesNoRedAlertWithTheSirenOffAndTheScreenOn() {
        val settings = AlertSettings(globalMute = true, alertScreen = true, lightAlert = false)
        val light = TrackerReading(1_000L, 1_000L, 80, true, 30f, 32.0, 34.0, 5f, com.jd.core.shared.RowStatus.LIGHT_ALERT)
        val holding = alarmConditions(light, watchingSinceMs = 0L, nowMs = 1_000L, active = emptySet())
        assertEquals(setOf(AlarmType.LIGHT_ALERT), holding)

        val book = AlarmBook().update(holding, settings, nowMs = 1_000L)
        assertTrue(book.isAlertScreenOn)
        assertEquals("No red alert", emptyList<Alarm>(), book.pending)
        assertFalse(book.needsSiren)
        assertEquals(AlarmScreenStart.NONE, alarmScreenStart(none, book, isInUse = true, canAppearOnTop = true))
        assertEquals("Sensor light (alarm off)", alarmEvents(none, book, 1_000L).single().message)

        val passed = book.update(emptySet(), settings, nowMs = 2_000L)
        assertEquals("Gone once its row has passed", emptyList<Alarm>(), passed.alarms)

        // The same light with its switch on: a red alert, silent.
        val shown = AlarmBook().update(holding, settings.copy(lightAlert = true), nowMs = 1_000L)
        assertEquals(listOf(AlarmType.LIGHT_ALERT), shown.pending.map { it.type })
        assertFalse(shown.needsSiren)
        assertEquals(AlarmScreenStart.OPEN, alarmScreenStart(none, shown, isInUse = true, canAppearOnTop = true))
    }

    /** ISSUE-DEC6.1-O205: every alarm type with its switch off raises no red alert. */
    @Test
    fun everyInhibitedTypeRaisesNoRedAlert() {
        val allOff = AlertSettings(
            localInternet = false, serverConnection = false, relayConnection = false, jammerDetection = false,
            signalLoss = false, distance = false, power = false, lowBattery = false, highTemperature = false,
            tamperAlert = false, tiltAlert = false, acousticAlert = false, liftAlert = false, lightAlert = false,
            sitAlert = false, tamperSuspicion = false
        )
        val book = AlarmBook().update(AlarmType.entries.toSet(), allOff, nowMs = 0L)
        assertEquals(AlarmType.entries.size, book.alarms.size)
        assertTrue(book.alarms.all { it.isInhibited })
        assertEquals(emptyList<Alarm>(), book.pending)
        assertEquals(AlarmScreenStart.NONE, alarmScreenStart(none, book, isInUse = true, canAppearOnTop = true))
    }

    @Test
    fun anAlarmRaisedAgainAfterItsAcknowledgementOpensTheScreen() {
        val before = book(acknowledged(AlarmType.GEOFENCE_BREACH))
        val after = book(pending(AlarmType.GEOFENCE_BREACH))
        assertEquals(AlarmScreenStart.OPEN, alarmScreenStart(before, after, isInUse = true, canAppearOnTop = true))
    }

    /**
     * ISSUE-DEC22.4-O260: on a locked phone only a notification posted, not an update, opens the alarm screen, so a type
     * joining pending alarms posts the notification anew; a change of the same pending types updates it in place.
     */
    @Test
    fun aTypeJoiningPendingAlarmsPostsTheNotificationAnew() {
        val tilt = book(pending(AlarmType.TILT_ALERT))
        assertTrue(notificationPostedAnew(none, tilt))
        assertTrue(notificationPostedAnew(tilt, book(pending(AlarmType.TILT_ALERT), pending(AlarmType.POWER_DISCONNECTED))))
        assertTrue(notificationPostedAnew(book(acknowledged(AlarmType.TILT_ALERT)), tilt))
    }

    @Test
    fun aChangeOfTheSamePendingAlarmsUpdatesTheNotificationInPlace() {
        val tilt = book(pending(AlarmType.TILT_ALERT))
        assertFalse(notificationPostedAnew(tilt, tilt))
        assertFalse(notificationPostedAnew(tilt, none))
        assertFalse(notificationPostedAnew(book(pending(AlarmType.TILT_ALERT), pending(AlarmType.LIFT_ALERT)), tilt))
    }

    /** ISSUE-JAN2.5-O394: an alarm raised during a call does not cover the call's screen; its heads-up tells it. */
    @Test
    fun aNewAlarmDuringACallWaitsForItsEnd() {
        val raised = book(pending(AlarmType.POWER_DISCONNECTED))
        assertEquals(AlarmScreenStart.NONE, alarmScreenStart(none, raised, isInUse = true, canAppearOnTop = true, isInCall = true))
        assertTrue("Posted anew all the same", notificationPostedAnew(none, raised))
    }

    /** ISSUE-JAN2.5-O394, the user's case: the call answered and ended, the siren sounding, the screen brought back. */
    @Test
    fun theCallsEndBringsBackThePendingAlarmsScreen() {
        val raised = AlarmBook().update(setOf(AlarmType.POWER_DISCONNECTED), AlertSettings(), nowMs = 0L)
        assertTrue(raised.needsSiren)
        assertEquals(AlarmScreenStart.OPEN, alarmScreenAfterCall(raised, isInUse = true, canAppearOnTop = true, isScreenShown = false))
        assertEquals(
            "An alarm already pending before the call too",
            AlarmScreenStart.OPEN, alarmScreenAfterCall(book(pending(AlarmType.TILT_ALERT)), isInUse = true, canAppearOnTop = true, isScreenShown = false)
        )
    }

    @Test
    fun afterACallAPhoneNotInUseGetsTheFullScreenNotificationAnew() {
        assertEquals(
            AlarmScreenStart.FULL_SCREEN,
            alarmScreenAfterCall(book(pending(AlarmType.TILT_ALERT)), isInUse = false, canAppearOnTop = true, isScreenShown = false)
        )
    }

    @Test
    fun afterACallNothingOpensWithoutAReason() {
        val tilt = book(pending(AlarmType.TILT_ALERT))
        assertEquals("Already in front", AlarmScreenStart.NONE, alarmScreenAfterCall(tilt, isInUse = true, canAppearOnTop = true, isScreenShown = true))
        assertEquals("Nothing pending", AlarmScreenStart.NONE, alarmScreenAfterCall(none, isInUse = true, canAppearOnTop = true, isScreenShown = false))
        assertEquals(
            "Only acknowledged", AlarmScreenStart.NONE,
            alarmScreenAfterCall(book(acknowledged(AlarmType.TILT_ALERT)), isInUse = true, canAppearOnTop = true, isScreenShown = false)
        )
        val noScreen = AlarmBook().update(setOf(AlarmType.TILT_ALERT), AlertSettings(alertScreen = false), nowMs = 0L)
        assertEquals("Red alert screen off", AlarmScreenStart.NONE, alarmScreenAfterCall(noScreen, isInUse = true, canAppearOnTop = true, isScreenShown = false))
    }

    @Test
    fun afterACallWithoutAppearOnTopTheMissedStartIsReported() {
        assertEquals(
            AlarmScreenStart.NO_ACCESS,
            alarmScreenAfterCall(book(pending(AlarmType.TILT_ALERT)), isInUse = true, canAppearOnTop = false, isScreenShown = false)
        )
    }

    /** ISSUE-JAN2.5-O394: a ringing phone, a phone call and a VoIP call all count; the normal mode does not. */
    @Test
    fun everyCallModeCountsAsACall() {
        assertFalse(isCallMode(android.media.AudioManager.MODE_NORMAL))
        assertFalse(isCallMode(android.media.AudioManager.MODE_CURRENT))
        assertFalse(isCallMode(android.media.AudioManager.MODE_INVALID))
        assertTrue(isCallMode(android.media.AudioManager.MODE_RINGTONE))
        assertTrue(isCallMode(android.media.AudioManager.MODE_IN_CALL))
        assertTrue(isCallMode(android.media.AudioManager.MODE_IN_COMMUNICATION))
        assertTrue(isCallMode(android.media.AudioManager.MODE_CALL_SCREENING))
    }

    /** ISSUE-DEC30.0-O373: a quiet Sensor's rows cancel nothing; the notification is cancelled once, when its alarms end. */
    @Test
    fun theNotificationIsCancelledOnlyWhenOneMayBeShown() {
        assertTrue("The alarms ended", alarmNotificationCancelled(none, isShown = true))
        assertFalse("A quiet row", alarmNotificationCancelled(none, isShown = false))
        assertFalse("Only acknowledged alarms are no reason either", alarmNotificationCancelled(book(acknowledged(AlarmType.TILT_ALERT)), isShown = false))
        assertFalse("A pending alarm keeps it", alarmNotificationCancelled(book(pending(AlarmType.TILT_ALERT)), isShown = true))
    }
}
