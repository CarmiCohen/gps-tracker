package com.jd.app.monitor

import com.jd.core.shared.EventEntry
import com.jd.core.shared.EventLevel
import com.jd.core.shared.EventSource
import com.jd.core.ui.StringsXmlTexts
import org.junit.Assert.assertEquals
import org.junit.Test

/** ISSUE-DEC1.2-O185: the map's state chips, their order, cap and expiry; words from strings.xml (ISSUE-NOV25.22-O152). */
class StateChipsTest {

    private val now = 10_000_000L
    private val texts = StringsXmlTexts(listOf(R.string::class.java), listOf("app-monitor"))

    private fun alarm(type: AlarmType, active: Boolean = true, acknowledged: Boolean = true, raisedAt: Long = now) =
        Alarm(type, raisedAt, active, acknowledged)

    private fun alarmEvent(type: AlarmType, at: Long, source: EventSource = EventSource.MONITOR) =
        EventEntry(id = "$type$at", timestampMs = at, source = source, level = EventLevel.ALARM, message = alarmMessage(type))

    @Test
    fun stateAlarmsComeFirstInPriorityOrderThenNewEventsThenSittingThenMoving() {
        val book = AlarmBook(listOf(
            alarm(AlarmType.GPS_SIGNAL_LOSS),
            alarm(AlarmType.TILT_ALERT, acknowledged = false),
            alarm(AlarmType.TRACKER_FORCED_OFFLINE),
        ))
        val chips = stateChips(book, emptyList(), isMoving = true, nowMs = now, texts = texts)
        assertEquals(
            listOf(
                StateChip("FORCED OFF", ChipStyle.ALARM),
                StateChip("NO GPS", ChipStyle.ALARM),
                StateChip("TILT", ChipStyle.NEW_EVENT),
                StateChip("MOVING", ChipStyle.MOVING) // All shown, no `+N` (ISSUE-DEC22.7-O264): the strip wraps.
            ),
            chips
        )
    }

    @Test
    fun anAcknowledgedSitThatHoldsShowsHowLongTheSitterSits() {
        val book = AlarmBook(listOf(alarm(AlarmType.SIT_ALERT, raisedAt = now - 12 * 60_000L - 5_000L)))
        val sitDown = alarmEvent(AlarmType.SIT_ALERT, now - 12 * 60_000L)
        assertEquals(
            listOf(StateChip("SITTING 12m", ChipStyle.SITTING), StateChip("MOVING", ChipStyle.MOVING)),
            stateChips(book, listOf(sitDown), isMoving = true, nowMs = now, texts = texts)
        )
    }

    @Test
    fun chaseModeShowsAfterTheAlarmsAndBeforeMoving() {
        // ISSUE-DEC22.7-O264.
        val book = AlarmBook(listOf(alarm(AlarmType.GEOFENCE_BREACH)))
        val chips = stateChips(book, emptyList(), isMoving = true, nowMs = now, texts = texts, isChaseMode = true)
        assertEquals(listOf(ChipStyle.ALARM, ChipStyle.CHASE, ChipStyle.MOVING), chips.map { it.style })
        assertEquals("CHASE", chips[1].label)
        assertEquals(listOf(ChipStyle.ALARM, ChipStyle.MOVING), stateChips(book, emptyList(), true, now, texts).map { it.style })
    }

    @Test
    fun duringABreachTheChaseChipTellsAutoOrForcedOffAndAtHomeThereIsNone() {
        // ISSUE-DEC22.7-O264 stage 2: the chip the chase command is opened from.
        fun chase(isOn: Boolean, breached: Boolean, command: com.jd.core.shared.ChaseCommand = com.jd.core.shared.ChaseCommand.AUTO) =
            stateChips(AlarmBook(), emptyList(), false, now, texts, isChaseMode = isOn, isHomeBreached = breached, chaseCommand = command)
        assertEquals(listOf(StateChip("AUTO CHASE", ChipStyle.CHASE_IDLE)), chase(isOn = false, breached = true))
        assertEquals(listOf(StateChip("CHASE OFF", ChipStyle.CHASE_IDLE)), chase(false, true, com.jd.core.shared.ChaseCommand.OFF))
        assertEquals(listOf(StateChip("CHASE", ChipStyle.CHASE)), chase(true, true, com.jd.core.shared.ChaseCommand.ON))
        assertEquals(emptyList<StateChip>(), chase(isOn = false, breached = false))
        assertEquals(listOf(true, true), listOf(ChipStyle.CHASE, ChipStyle.CHASE_IDLE).map { it.isChase })
        assertEquals(false, ChipStyle.MOVING.isChase)
    }

    @Test
    fun anUnacknowledgedSitIsANewEventNotSitting() {
        val book = AlarmBook(listOf(alarm(AlarmType.SIT_ALERT, acknowledged = false)))
        assertEquals(listOf(StateChip("SIT", ChipStyle.NEW_EVENT)), stateChips(book, emptyList(), false, now, texts))
    }

    @Test
    fun aRecentEventAlarmStaysDimForTwoMinutesNewestFirstOncePerType() {
        val events = listOf(
            alarmEvent(AlarmType.LIGHT_ALERT, now - 100_000L),
            alarmEvent(AlarmType.ACOUSTIC_ALERT, now - 30_000L),
            alarmEvent(AlarmType.LIGHT_ALERT, now - 10_000L),
            alarmEvent(AlarmType.LIFT_ALERT, now - RECENT_EVENT_MS - 1),
            alarmEvent(AlarmType.TILT_ALERT, now - 5_000L, source = EventSource.SENSOR),
            alarmEvent(AlarmType.LOW_BATTERY, now - 5_000L),
        )
        assertEquals(
            listOf(StateChip("LIGHT", ChipStyle.RECENT), StateChip("NOISE", ChipStyle.RECENT)),
            stateChips(AlarmBook(), events, isMoving = false, nowMs = now, texts = texts)
        )
    }

    @Test
    fun aRecentEventIsKnownByItsKindWhateverItsWording() {
        val reworded = alarmEvent(AlarmType.LIGHT_ALERT, now - 1_000L)
            .copy(message = "Alarm: An older wording", kind = AlarmType.LIGHT_ALERT.name)
        val stateKind = alarmEvent(AlarmType.LOW_BATTERY, now - 1_000L).copy(kind = AlarmType.LOW_BATTERY.name)
        assertEquals(listOf(StateChip("LIGHT", ChipStyle.RECENT)), stateChips(AlarmBook(), listOf(reworded, stateKind), false, now, texts))
    }

    /** ISSUE-DEC19.0-O255: a tap that opened Events hides the recent chips raised before it, not a later one or a sit. */
    @Test
    fun recentChipsSeenByATapAreHiddenALaterOneAndTheSitStay() {
        val book = AlarmBook(listOf(alarm(AlarmType.SIT_ALERT, raisedAt = now - 4 * 60_000L)))
        val events = listOf(
            alarmEvent(AlarmType.LIGHT_ALERT, now - 60_000L),
            alarmEvent(AlarmType.TILT_ALERT, now - 30_000L),
            alarmEvent(AlarmType.ACOUSTIC_ALERT, now - 5_000L),
        )
        assertEquals(
            listOf(StateChip("SITTING 4m", ChipStyle.SITTING), StateChip("NOISE", ChipStyle.RECENT)),
            stateChips(book, events, isMoving = false, nowMs = now, texts = texts, seenAtMs = now - 10_000L)
        )
    }

    @Test
    fun anEventStillWaitingIsNotRepeatedAsRecent() {
        val book = AlarmBook(listOf(alarm(AlarmType.LIGHT_ALERT, acknowledged = false)))
        val events = listOf(alarmEvent(AlarmType.LIGHT_ALERT, now - 1_000L))
        assertEquals(listOf(StateChip("LIGHT", ChipStyle.NEW_EVENT)), stateChips(book, events, false, now, texts))
    }

    @Test
    fun aClearedStateAlarmAndAStillSensorShowNothing() {
        val book = AlarmBook(listOf(alarm(AlarmType.LOW_BATTERY, active = false)))
        assertEquals(emptyList<StateChip>(), stateChips(book, emptyList(), isMoving = false, nowMs = now, texts = texts))
    }

    @Test
    fun exactlyThreeChipsNeedNoCount() {
        val book = AlarmBook(listOf(alarm(AlarmType.TRACKER_OFFLINE), alarm(AlarmType.LOW_BATTERY)))
        assertEquals(3, stateChips(book, emptyList(), isMoving = true, nowMs = now, texts = texts).size)
    }

    /** ISSUE-DEC17.7-O251: an alarm still waiting is acknowledged from the strip, in the app. */
    @Test
    fun aTapWithAnUnacknowledgedAlarmOpensTheAlarmScreen() {
        val book = AlarmBook(listOf(
            alarm(AlarmType.POWER_DISCONNECTED),
            alarm(AlarmType.TAMPER_SUSPECTED, acknowledged = false),
        ), isAlertScreenOn = false)
        assertEquals(StripTap.ALARM_SCREEN, stripTapTarget(book))
    }

    @Test
    fun aTapWithEverythingAcknowledgedOpensTheEvents() {
        val book = AlarmBook(listOf(alarm(AlarmType.POWER_DISCONNECTED), alarm(AlarmType.TILT_ALERT, active = false)))
        assertEquals(StripTap.EVENTS, stripTapTarget(book))
        assertEquals(StripTap.EVENTS, stripTapTarget(AlarmBook()))
    }
}
