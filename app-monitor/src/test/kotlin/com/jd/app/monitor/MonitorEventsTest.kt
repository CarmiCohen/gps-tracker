package com.jd.app.monitor

import com.jd.core.shared.AlertSettings
import com.jd.core.shared.EventEntry
import com.jd.core.shared.EventFilter
import com.jd.core.shared.EventLevel
import com.jd.core.shared.EventSource
import com.jd.core.shared.GeofenceConfig
import com.jd.core.shared.HomePoint
import com.jd.core.shared.LIFT_ALERT_STATUS
import com.jd.core.shared.SeatType
import com.jd.core.shared.TILT_ALERT_STATUS
import com.jd.core.shared.UserText
import com.jd.core.shared.UserTextKey
import com.jd.core.shared.shown
import com.jd.core.ui.shown
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Chapter 190 (ISSUE-NOV10.8-O84 Nov15.4): the Monitor records each alarm raised, ended, and acknowledged; chapter 251
 * (ISSUE-NOV23.4-O139): the end and the acknowledgement as details, and the Sensor alarms it answered listed only with
 * Details.
 */
class MonitorEventsTest {

    private val settings = AlertSettings()

    // The events compare as their English messages ([PlainEvent]); their texts by key are checked in their own tests.
    private fun Map<String, UserText>.english() = mapValues { it.value.english() }

    @Test
    fun `a raised alarm is recorded once, as its title alone`() {
        val empty = AlarmBook()
        val raised = empty.update(setOf(AlarmType.TILT_ALERT), settings, nowMs = 1_000L)
        assertEquals(listOf(PlainEvent(EventLevel.ALARM, "Sensor tilted", kind = AlarmType.TILT_ALERT.name)), alarmEvents(empty, raised, 1_000L).plain())

        val again = raised.update(setOf(AlarmType.TILT_ALERT), settings, nowMs = 2_000L)
        assertEquals("A condition that still holds records nothing", emptyList<LoggedEvent>(), alarmEvents(raised, again, 2_000L))
    }

    /**
     * ISSUE-DEC4.0-O200: an alarm raised with the Siren box unchecked is recorded and marked silent; a type with its On
     * box cleared is no alarm (ISSUE-DEC23.12-O269): an info line, no repeat, no end line.
     */
    @Test
    fun `a silent alarm is recorded as silent, a switched-off type as an info detection, and the Siren box ends no alarm`() {
        val silent = settings.copy(globalMute = true)
        val raised = AlarmBook().update(setOf(AlarmType.GEOFENCE_BREACH), silent, nowMs = 1_000L)
        assertEquals(
            listOf(PlainEvent(EventLevel.ALARM, "Geofence boundary breach (silent)", kind = AlarmType.GEOFENCE_BREACH.name)),
            alarmEvents(AlarmBook(), raised, 1_000L).plain()
        )
        val switchedOff = AlarmBook().update(setOf(AlarmType.TILT_ALERT), settings.copy(tiltAlert = false), nowMs = 1_000L)
        val off = settings.copy(tiltAlert = false)
        assertEquals(
            listOf(PlainEvent(EventLevel.INFO, "Sensor tilted (alarm off)", kind = AlarmType.TILT_ALERT.name)),
            alarmEvents(AlarmBook(), switchedOff, 1_000L).plain()
        )
        val cleared = switchedOff.update(emptySet(), off, nowMs = 61_000L)
        assertEquals("A switched-off type's end is no event", emptyList<LoggedEvent>(), alarmEvents(switchedOff, cleared, 61_000L))
        val lightOff = settings.copy(lightAlert = false, acousticAlert = false)
        val detected = AlarmBook().update(setOf(AlarmType.LIGHT_ALERT, AlarmType.ACOUSTIC_ALERT), lightOff, nowMs = 1_000L)
        assertEquals(
            "Light and noise switched off log no alarm", emptyList<LoggedEvent>(),
            alarmEvents(AlarmBook(), detected, 1_000L).filter { it.level == EventLevel.ALARM }
        )

        val sounding = AlarmBook().update(setOf(AlarmType.GEOFENCE_BREACH), settings, nowMs = 1_000L)
        val silenced = sounding.update(setOf(AlarmType.GEOFENCE_BREACH), silent, nowMs = 2_000L)
        assertEquals("Silent turned on ends nothing", emptyList<LoggedEvent>(), alarmEvents(sounding, silenced, 2_000L))

        val repeat = silenced.acknowledge(nowMs = 2_000L).update(setOf(AlarmType.GEOFENCE_BREACH), silent, nowMs = 2_000L + BREACH_REPEAT_MS)
        assertEquals(
            "Geofence boundary breach (silent), again: still outside the home area",
            alarmEvents(silenced.acknowledge(nowMs = 2_000L), repeat, 2_000L + BREACH_REPEAT_MS).single().message
        )
    }

    /** ISSUE-DEC4.0-O201: each settings save records what changed, in one line. */
    @Test
    fun `a settings change is recorded in one line`() {
        val changed = settings.copy(globalMute = true, tiltAlert = false, tiltSensitivity = 1.0f)
        val event = settingsChangeEvent(settings, changed)!!
        assertEquals("A settings activity is a detail (O282)", EventLevel.DETAIL, event.level)
        assertEquals("Settings: Siren off, Tilt Angle Detection Sensor off, Tilt limit ${com.jd.core.shared.tiltLimitLabel(1.0f)}", event.message)
        assertEquals("Settings: Siren on", settingsChangeEvent(changed, changed.copy(globalMute = false))!!.message)
        // ISSUE-DEC6.1-O204.
        assertEquals("Settings: Red alert screen off", settingsChangeEvent(settings, settings.copy(alertScreen = false))!!.message)
        assertNull("Nothing listed changed", settingsChangeEvent(settings, settings.copy(alarmVolume = 0.3f, sensorRevision = 9L)))
        // ISSUE-DEC23.9-O278: each alarm's own siren and vibration.
        val quietTilt = settings.withStyle(com.jd.core.shared.AlertKind.TILT, com.jd.core.shared.AlarmStyle(sound = false, vibrate = false))
        assertEquals(
            "Settings: Tilt Angle Detection Sensor siren off, Tilt Angle Detection Sensor vibration off",
            settingsChangeEvent(settings, quietTilt)!!.message
        )
        assertNull("A stored default is no change", settingsChangeEvent(settings, settings.withStyle(com.jd.core.shared.AlertKind.TILT, com.jd.core.shared.AlarmStyle())))
    }

    /** ISSUE-DEC4.0-O201: a new home radius is recorded; the same one is not. */
    @Test
    fun `a radius change is recorded`() {
        val zero = GeofenceConfig(radiusMeters = 0.0)
        assertEquals("Settings: Home radius 150 m", radiusChangeEvent(zero, zero.copy(radiusMeters = 150.0))!!.message)
        assertEquals(EventLevel.DETAIL, radiusChangeEvent(zero, zero.copy(radiusMeters = 150.0))!!.level)
        assertNull(radiusChangeEvent(zero, zero))
    }

    /** ISSUE-DEC27.10-O345: a tap on the state strip names its chips and where it led, as a detail. */
    @Test
    fun `a strip tap is recorded with its chips and target`() {
        val chips = listOf(StateChip("FENCE", ChipStyle.NEW_EVENT), StateChip("MOVING", ChipStyle.MOVING))
        val toAlarm = stripTapEvent(chips, StripTap.ALARM_SCREEN)
        assertEquals("Chips tapped (FENCE, MOVING): alarm screen opened", toAlarm.message)
        assertEquals(EventLevel.DETAIL, toAlarm.level)
        assertEquals("Chips tapped (FENCE, MOVING): Events opened", stripTapEvent(chips, StripTap.EVENTS).message)
        assertEquals("Chase chip tapped (AUTO CHASE)", chaseChipTapEvent("AUTO CHASE").message)
        assertEquals(EventLevel.DETAIL, chaseChipTapEvent("CHASE").level)
    }

    /** ISSUE-DEC27.10-O345: the chase command picked is recorded with whether it went out. */
    @Test
    fun `a chase command picked is recorded`() {
        assertEquals("Chase command sent: on", chaseCommandEvent(com.jd.core.shared.ChaseCommand.ON, sent = true).message)
        assertEquals("Chase command sent: automatic", chaseCommandEvent(com.jd.core.shared.ChaseCommand.AUTO, sent = true).message)
        val notSent = chaseCommandEvent(com.jd.core.shared.ChaseCommand.OFF, sent = false)
        assertEquals("Chase command not sent: off", notSent.message)
        assertEquals(EventLevel.DETAIL, notSent.level)
    }

    /** ISSUE-DEC27.10-O345: the SPAN dialog's outcome is one event, none when it closes unchanged. */
    @Test
    fun `a map span set is recorded once, by its outcome`() {
        val all = MapSpanChoice()
        assertNull(mapSpanEvent(all, all))
        val sixHours = mapSpanEvent(all, MapSpanChoice(spanHours = 6, showOwn = false))!!
        assertEquals("Map span: last 6 h, Sensor trail on, this phone's trail off", sixHours.message)
        assertEquals(EventLevel.DETAIL, sixHours.level)
        assertEquals("Map span: all, Sensor trail on, this phone's trail on", mapSpanEvent(MapSpanChoice(spanHours = 6), all)!!.message)
    }

    @Test
    fun `an ended condition is recorded, and a new raise after acknowledgement too`() {
        val raised = AlarmBook().update(setOf(AlarmType.TILT_ALERT), settings, nowMs = 1_000L)
        val cleared = raised.update(emptySet(), settings, nowMs = 2_000L)
        assertEquals(listOf(PlainEvent(EventLevel.DETAIL, "Ended: ${AlarmType.TILT_ALERT.title}", kind = AlarmType.TILT_ALERT.name)), alarmEvents(raised, cleared, 2_000L).plain())

        val acknowledged = cleared.acknowledge()
        assertEquals("Acknowledging is recorded where the user gives it", emptyList<LoggedEvent>(), alarmEvents(cleared, acknowledged, 2_500L))

        val raisedAgain = acknowledged.update(setOf(AlarmType.TILT_ALERT), settings, nowMs = 3_000L)
        assertEquals(EventLevel.ALARM, alarmEvents(acknowledged, raisedAgain, 3_000L).single().level)
    }

    @Test
    fun `an acknowledged alarm whose condition then clears records Ended`() {
        val acknowledged = AlarmBook().update(setOf(AlarmType.TILT_ALERT), settings, nowMs = 1_000L).acknowledge()
        val cleared = acknowledged.update(emptySet(), settings, nowMs = 2_000L)
        assertEquals(listOf(PlainEvent(EventLevel.DETAIL, "Ended: ${AlarmType.TILT_ALERT.title}", kind = AlarmType.TILT_ALERT.name)), alarmEvents(acknowledged, cleared, 2_000L).plain())
    }

    /** ISSUE-NOV25.22-O147: a state alarm's end says how long its condition held, also when acknowledged meanwhile. */
    @Test
    fun `a state alarm's end reports how long its condition held`() {
        val raised = AlarmBook().update(setOf(AlarmType.POWER_DISCONNECTED, AlarmType.TILT_ALERT), settings, nowMs = 1_000L)
        val acknowledged = raised.acknowledge()
        val held = acknowledged.update(setOf(AlarmType.POWER_DISCONNECTED), settings, nowMs = 60_000L)
        assertEquals(
            "An event alarm's condition holds for one row: no length",
            listOf(PlainEvent(EventLevel.DETAIL, "Ended: ${AlarmType.TILT_ALERT.title}", kind = AlarmType.TILT_ALERT.name)),
            alarmEvents(acknowledged, held, 60_000L).plain()
        )
        val cleared = held.update(emptySet(), settings, nowMs = 185_000L)
        assertEquals(
            listOf(PlainEvent(EventLevel.DETAIL, "Ended: ${AlarmType.POWER_DISCONNECTED.title}, for 3 min 4 s", kind = AlarmType.POWER_DISCONNECTED.name)),
            alarmEvents(held, cleared, 185_000L).plain()
        )
    }

    /** ISSUE-NOV17.10-O110: a state alarm that ends unacknowledged still records its start and its end. */
    @Test
    fun `an unacknowledged state alarm that clears records Alarm then Ended`() {
        val empty = AlarmBook()
        val raised = empty.update(setOf(AlarmType.POWER_DISCONNECTED), settings, nowMs = 1_000L)
        val cleared = raised.update(emptySet(), settings, nowMs = 2_000L)

        assertEquals(listOf(PlainEvent(EventLevel.ALARM, AlarmType.POWER_DISCONNECTED.title, kind = AlarmType.POWER_DISCONNECTED.name)), alarmEvents(empty, raised, 1_000L).plain())
        assertEquals(listOf(PlainEvent(EventLevel.DETAIL, "Ended: ${AlarmType.POWER_DISCONNECTED.title}, for 1 s", kind = AlarmType.POWER_DISCONNECTED.name)), alarmEvents(raised, cleared, 2_000L).plain())
        assertNull("Nothing is left to acknowledge", acknowledgementEvent(cleared))
    }

    /** ISSUE-NOV15.4-O98 part 2. */
    @Test
    fun `the tracker going offline and returning is recorded, not before it is first heard`() {
        val unheard = AlarmBook()
        val online = AlarmBook(isTrackerOnline = true)
        val offline = AlarmBook(isTrackerOnline = false)
        assertEquals(listOf(PlainEvent(EventLevel.INFO, "Sensor online")), alarmEvents(unheard, online, 0L).plain())
        assertEquals(EventLevel.WARNING, alarmEvents(online, offline, 0L).single().level)
        assertEquals(listOf(PlainEvent(EventLevel.INFO, "Sensor online")), alarmEvents(offline, online, 0L).plain())
        assertEquals("No change", emptyList<LoggedEvent>(), alarmEvents(online, online, 0L))
        assertEquals("A new pairing starts over", emptyList<LoggedEvent>(), alarmEvents(online, unheard, 0L))
        assertEquals("Kept by update and acknowledge", true, online.update(setOf(AlarmType.TILT_ALERT), settings, 1_000L).acknowledge().isTrackerOnline)
    }

    @Test
    fun `an acknowledgement names the alarms that waited for it`() {
        val raised = AlarmBook().update(setOf(AlarmType.TILT_ALERT, AlarmType.LIFT_ALERT), settings, nowMs = 1_000L)
        assertEquals(
            PlainEvent(EventLevel.DETAIL, "Acknowledged: ${AlarmType.TILT_ALERT.title}, ${AlarmType.LIFT_ALERT.title}"),
            acknowledgementEvent(raised).plain()
        )
        assertNull("Nothing waited", acknowledgementEvent(raised.acknowledge()))
    }

    /** Chapter 251 (ISSUE-NOV23.4-O139). */
    @Test
    fun `a Sensor alarm the Monitor answered with the same alarm is a detail, any other stays listed`() {
        val t = 1_800_000_000_000L
        fun sensor(id: String, atMs: Long, kind: String?) =
            EventEntry(id, atMs, EventSource.SENSOR, EventLevel.ALARM, "Sensor alarm $id", trackerId = "T", kind = kind)
        fun monitor(id: String, atMs: Long, type: AlarmType) = EventEntry(id, atMs, EventSource.MONITOR, EventLevel.ALARM, alarmMessage(type))
        val events = listOf(
            sensor("lift", t, LIFT_ALERT_STATUS), monitor("m-lift", t + 2_000, AlarmType.LIFT_ALERT),
            sensor("tilt", t + 1_000, TILT_ALERT_STATUS), // No tilt alarm answered it; the lift alarm does not count.
            sensor("old", t + 3_000, null), // A Sensor before Nov23.4 names no kind.
            sensor("long-before", t + 2_000 - ECHO_AFTER_MS - 1, LIFT_ALERT_STATUS),
            sensor("clock-ahead", t + 2_000 + ECHO_BEFORE_MS, LIFT_ALERT_STATUS),
            sensor("too-far-ahead", t + 2_001 + ECHO_BEFORE_MS, LIFT_ALERT_STATUS),
            sensor("jump", t + 10_000, "JUMP"), monitor("m-jump", t + 9_000, AlarmType.GPS_JUMP)
        )
        assertEquals(setOf("lift", "clock-ahead", "jump"), echoedSensorAlarms(events))
        assertEquals("No Monitor alarm, nothing hidden", emptySet<String>(), echoedSensorAlarms(events.filter { it.source == EventSource.SENSOR }))
    }

    /** ISSUE-DEC23.18-O283. */
    @Test
    fun `every Sensor event is listed only under All`() {
        val t = 1_800_000_000_000L
        val events = listOf(
            EventEntry("s-alarm", t, EventSource.SENSOR, EventLevel.ALARM, "Sensor alarm", trackerId = "T", kind = LIFT_ALERT_STATUS),
            EventEntry("s-info", t + 1_000, EventSource.SENSOR, EventLevel.INFO, "Sensor info", trackerId = "T"),
            EventEntry("s-warning", t + 2_000, EventSource.SENSOR, EventLevel.WARNING, "Sensor warning", trackerId = "T"),
            EventEntry("m-alarm", t + 3_000, EventSource.MONITOR, EventLevel.ALARM, alarmMessage(AlarmType.LIFT_ALERT)),
            EventEntry("m-info", t + 4_000, EventSource.MONITOR, EventLevel.INFO, "Monitor info")
        )
        val details = sensorEventIds(events)
        assertEquals(setOf("s-alarm", "s-info", "s-warning"), details)
        assertEquals(listOf("m-alarm"), events.shown(EventFilter.ALARMS, details).map { it.id })
        assertEquals(listOf("m-info", "m-alarm"), events.shown(EventFilter.MAIN, details).map { it.id })
        assertEquals(5, events.shown(EventFilter.ALL, details).size)
    }

    /**
     * SIMP-NOV25.0-S1, ISSUE-DEC23.19-O284: one row per lasting alarm that ended, acknowledged or not; an event alarm
     * has no length, so only its acknowledgement joins it.
     */
    @Test
    fun `an ended or acknowledged alarm gets one summary line, any other keeps its own`() {
        fun event(id: String, atMs: Long, level: EventLevel, message: String, source: EventSource = EventSource.MONITOR) =
            EventEntry(id, atMs, source, level, message)
        val lift = AlarmType.LIFT_ALERT.title
        val tilt = AlarmType.TILT_ALERT.title
        val power = AlarmType.POWER_DISCONNECTED.title
        val events = listOf(
            event("lift-1", 1, EventLevel.ALARM, alarmMessage(AlarmType.LIFT_ALERT)),
            event("tilt-1", 2, EventLevel.ALARM, alarmMessage(AlarmType.TILT_ALERT)),
            event("sensor-ended", 3, EventLevel.DETAIL, "Ended: $lift", EventSource.SENSOR), // Not the Monitor's.
            event("ack-1", 4, EventLevel.DETAIL, "Acknowledged: $lift, $tilt"),
            event("lift-ended", 5, EventLevel.DETAIL, "Ended: $lift"),
            event("power", 6, EventLevel.ALARM, alarmMessage(AlarmType.POWER_DISCONNECTED)),
            event("power-ended", 7, EventLevel.DETAIL, "Ended: $power, for 1 s"), // Ended, never acknowledged.
            event("lift-2", 8, EventLevel.ALARM, alarmMessage(AlarmType.LIFT_ALERT)),
            event("tilt-ended", 9, EventLevel.DETAIL, "Ended: $tilt"), // After a later alarm of another type: still tilt-1's.
            event("ack-2", 10, EventLevel.DETAIL, "Acknowledged: $lift") // lift-2 acknowledged, not ended.
        )
        assertEquals(
            mapOf(
                "lift-1" to "$lift, acknowledged t4",
                "tilt-1" to "$tilt, acknowledged t4",
                "power" to "$power, for 1 s",
                "lift-2" to "$lift, acknowledged t10"
            ),
            finishedAlarmTexts(events, activeTypes = setOf(AlarmType.LIFT_ALERT)) { "t$it" }.english()
        )
    }

    /** ISSUE-NOV25.22-O147: a state alarm's summary gives its length; the newest one still holding is `still active`. */
    @Test
    fun `a state alarm's summary gives its length, or still active while it holds`() {
        fun event(id: String, atMs: Long, level: EventLevel, message: String) =
            EventEntry(id, atMs, EventSource.MONITOR, level, message)
        val power = AlarmType.POWER_DISCONNECTED.title
        val battery = AlarmType.LOW_BATTERY.title
        val events = listOf(
            event("power-1", 1_000, EventLevel.ALARM, alarmMessage(AlarmType.POWER_DISCONNECTED)),
            event("ack-1", 2_000, EventLevel.DETAIL, "Acknowledged: $power"),
            event("power-1-ended", 185_000, EventLevel.DETAIL, "Ended: $power, for 3 min 4 s"),
            event("battery", 186_000, EventLevel.ALARM, alarmMessage(AlarmType.LOW_BATTERY)),
            event("battery-ended", 196_000, EventLevel.DETAIL, "Ended: $battery"), // Recorded before O147.
            event("ack-2", 197_000, EventLevel.DETAIL, "Acknowledged: $battery"),
            event("power-2", 200_000, EventLevel.ALARM, alarmMessage(AlarmType.POWER_DISCONNECTED)),
            event("ack-3", 201_000, EventLevel.DETAIL, "Acknowledged: $power")
        )
        assertEquals(
            mapOf(
                "power-1" to "$power, for 3 min 4 s, acknowledged t2000",
                "battery" to "$battery, until t196000, acknowledged t197000", // No length recorded.
                "power-2" to "$power, still active, acknowledged t201000"
            ),
            finishedAlarmTexts(events, setOf(AlarmType.POWER_DISCONNECTED)) { "t$it" }.english()
        )
        assertEquals(
            "Not active: the newest gives only its acknowledgement",
            "$power, acknowledged t201000",
            finishedAlarmTexts(events) { "t$it" }.english()["power-2"]
        )
    }

    /** ISSUE-DEC23.19-O284: an alarm of 15 min or more reads `until` its end's time, acknowledged or not. */
    @Test
    fun `a long alarm reads until its end's time`() {
        val power = AlarmType.POWER_DISCONNECTED.title
        val events = listOf(
            EventEntry("power", 0L, EventSource.MONITOR, EventLevel.ALARM, alarmMessage(AlarmType.POWER_DISCONNECTED)),
            EventEntry("ended", 900_000L, EventSource.MONITOR, EventLevel.DETAIL, "Ended: $power, for 15 min 0 s")
        )
        assertEquals(mapOf("power" to "$power, until t900000"), finishedAlarmTexts(events) { "t$it" }.english())
    }

    /** ISSUE-NOV29.4-O173: the sit's end gives the Sensor's length and is dated to the stand-up, found minutes later. */
    @Test
    fun `a sit's end gives the Sensor's length at its own time`() {
        val sit = AlarmType.SIT_ALERT.title
        val seated = AlarmBook().update(setOf(AlarmType.SIT_ALERT), settings, nowMs = 100_000L).acknowledge()
        val stoodUp = seated.update(emptySet(), settings, nowMs = 940_000L).copy(sitEnd = SitEnd(lengthMs = 725_000L, atMs = 820_000L))
        assertEquals(
            listOf(PlainEvent(EventLevel.DETAIL, "Ended: $sit, for 12 min 5 s", atMs = 820_000L, kind = AlarmType.SIT_ALERT.name)),
            alarmEvents(seated, stoodUp, 940_000L).plain()
        )
        val early = stoodUp.copy(sitEnd = SitEnd(lengthMs = 725_000L, atMs = 50_000L))
        assertEquals("Never before its alarm", 100_000L, alarmEvents(seated, early, 940_000L).single().atMs)

        val lost = seated.update(emptySet(), settings, nowMs = 940_000L)
        assertEquals(
            "No end reported (a restart, an older Sensor): no length, now",
            listOf(PlainEvent(EventLevel.DETAIL, "Ended: $sit", kind = AlarmType.SIT_ALERT.name)),
            alarmEvents(seated, lost, 940_000L).plain()
        )
        val tilted = AlarmBook().update(setOf(AlarmType.TILT_ALERT), settings, nowMs = 100_000L)
        assertEquals(
            "Only the sit takes the reported end",
            listOf(PlainEvent(EventLevel.DETAIL, "Ended: ${AlarmType.TILT_ALERT.title}", kind = AlarmType.TILT_ALERT.name)),
            alarmEvents(tilted, stoodUp, 940_000L).plain()
        )
    }

    /** ISSUE-NOV29.4-O173: the sit's summary gives its recorded length, or `still active` while the person sits. */
    @Test
    fun `a sit's summary gives its length, or still active while seated`() {
        fun event(id: String, atMs: Long, level: EventLevel, message: String) =
            EventEntry(id, atMs, EventSource.MONITOR, level, message)
        val sit = AlarmType.SIT_ALERT.title
        val events = listOf(
            event("sit-1", 1_000, EventLevel.ALARM, alarmMessage(AlarmType.SIT_ALERT)),
            event("ack-1", 60_000, EventLevel.DETAIL, "Acknowledged: $sit"),
            event("sit-1-ended", 721_000, EventLevel.DETAIL, "Ended: $sit, for 12 min 5 s"),
            event("sit-2", 900_000, EventLevel.ALARM, alarmMessage(AlarmType.SIT_ALERT)),
            event("sit-2-ended", 910_000, EventLevel.DETAIL, "Ended: $sit"), // No end reported: no length.
            event("ack-2", 920_000, EventLevel.DETAIL, "Acknowledged: $sit"),
            event("sit-3", 1_000_000, EventLevel.ALARM, alarmMessage(AlarmType.SIT_ALERT)),
            event("ack-3", 1_010_000, EventLevel.DETAIL, "Acknowledged: $sit")
        )
        assertEquals(
            mapOf(
                "sit-1" to "$sit, for 12 min 5 s, acknowledged t60000",
                "sit-2" to "$sit, until t910000, acknowledged t920000",
                "sit-3" to "$sit, still active, acknowledged t1010000"
            ),
            finishedAlarmTexts(events, setOf(AlarmType.SIT_ALERT)) { "t$it" }.english()
        )
        assertTrue(AlarmType.SIT_ALERT.lasts)
        assertFalse("Other event alarms hold for one row", AlarmType.TILT_ALERT.lasts)
        assertTrue(AlarmType.POWER_DISCONNECTED.lasts)
    }

    /** ISSUE-DEC1.2-O185: an alarm's raise and end are read by their kind, so a reworded title still pairs them. */
    @Test
    fun `alarm events are read by their kind, older ones without a kind by their text`() {
        val t = 1_800_000_000_000L
        fun event(id: String, atMs: Long, level: EventLevel, message: String, kind: String? = null) =
            EventEntry(id, atMs, EventSource.MONITOR, level, message, kind = kind)
        val lift = AlarmType.LIFT_ALERT.title
        val events = listOf(
            event("lift-1", t, EventLevel.ALARM, "Alarm: An older wording", AlarmType.LIFT_ALERT.name),
            event("ack-1", t + 1, EventLevel.DETAIL, "Acknowledged: $lift"),
            event("lift-1-ended", t + 2, EventLevel.DETAIL, "Ended: An older wording", AlarmType.LIFT_ALERT.name),
            event("tilt-old", t + 3, EventLevel.ALARM, alarmMessage(AlarmType.TILT_ALERT)), // Before the kind.
            event("other", t + 4, EventLevel.INFO, "Sensor online")
        )
        assertEquals(AlarmType.LIFT_ALERT, events[0].alarmType())
        assertEquals(AlarmType.LIFT_ALERT, events[2].alarmType())
        assertEquals(AlarmType.TILT_ALERT, events[3].alarmType())
        assertNull(events[4].alarmType())
        assertNull("A Sensor event is not the Monitor's alarm", events[0].copy(source = EventSource.SENSOR).alarmType())
        assertEquals(
            mapOf("lift-1" to "Alarm: An older wording, acknowledged t${t + 1}"),
            finishedAlarmTexts(events) { "t$it" }.english()
        )
        val sensorLift = EventEntry("s-lift", t, EventSource.SENSOR, EventLevel.ALARM, "Sensor lift", trackerId = "T", kind = LIFT_ALERT_STATUS)
        assertEquals(setOf("s-lift"), echoedSensorAlarms(events + sensorLift))
    }

    /** Chapter 253 (ISSUE-NOV22.7-O134): a Monitor that takes the shared set says so in its list, not only under All. */
    @Test
    fun `taking the shared Home Points is listed`() {
        val shared = GeofenceConfig(listOf(HomePoint(32.1, 34.8), HomePoint(32.2, 34.9)), radiusMeters = 150.0, revision = 9L)
        assertEquals(
            PlainEvent(EventLevel.INFO, "Home points updated to the shared set: 2, radius 150 m"),
            sharedHomePointsEvent(shared).plain()
        )
    }

    /**
     * ISSUE-NOV25.22-O152: the alarm events carry their text by key, shown from strings.xml; the summary is read from
     * the keys, so a recorded English that no longer matches still pairs the end and the acknowledgement.
     */
    @Test
    fun `alarm events carry their text by key and the summary is read from the keys`() {
        val power = AlarmType.POWER_DISCONNECTED
        val raised = AlarmBook().update(setOf(power, AlarmType.TILT_ALERT), settings.copy(tiltAlert = false), nowMs = 1_000L)
        val raisedEvents = alarmEvents(AlarmBook(), raised, 1_000L)
        assertEquals(
            listOf(UserTextKey.ALARM_RAISED.name, UserTextKey.DETECTED_ALARM_OFF.name),
            raisedEvents.map { it.text!!.key }
        )
        raisedEvents.forEach { assertEquals(it.message, it.text!!.shown(texts)) }
        val acknowledgement = acknowledgementEvent(raised)!!
        assertEquals("Acknowledged: ${power.title}", acknowledgement.text!!.shown(texts))
        val ended = alarmEvents(raised.acknowledge(), raised.acknowledge().update(emptySet(), settings, nowMs = 61_000L), 61_000L)
            .single { it.kind == power.name }
        assertEquals("Ended: ${power.title}, for 1 min 0 s", ended.text!!.shown(texts))

        fun entry(id: String, atMs: Long, event: LoggedEvent) =
            EventEntry(id, atMs, EventSource.MONITOR, event.level, "A reworded line", kind = event.kind, text = event.text)
        val events = listOf(
            entry("power", 1_000L, raisedEvents.first { it.kind == power.name }),
            entry("ack", 2_000L, acknowledgement),
            entry("power-ended", 61_000L, ended)
        )
        val summary = finishedAlarmTexts(events) { "t$it" }.getValue("power")
        assertEquals("${power.title}, for 1 min 0 s, acknowledged t2000", summary.shown(texts))
        assertEquals(summary.english(), summary.shown(texts))

        val outside = AlarmBook().update(setOf(AlarmType.GEOFENCE_BREACH), settings, nowMs = 0L).acknowledge(nowMs = 0L)
        val again = alarmEvents(outside, outside.update(setOf(AlarmType.GEOFENCE_BREACH), settings, nowMs = BREACH_REPEAT_MS), BREACH_REPEAT_MS).single()
        assertEquals("Geofence boundary breach, again: still outside the home area", again.text!!.shown(texts))
        assertTrue(EventEntry("b", 1L, EventSource.MONITOR, again.level, "A reworded line", text = again.text).isRepeat())
        assertEquals("Relay connection lost", relayLinkEvent(false).text!!.shown(texts))
        assertEquals("Settings: Home radius 150 m", radiusChangeEvent(GeofenceConfig(radiusMeters = 0.0), GeofenceConfig(radiusMeters = 150.0))!!.text!!.shown(texts))
    }

    /** ISSUE-NOV25.22-O152: the settings-change event's labels and values are keys, its English unchanged. */
    @Test
    fun `a settings change carries its labels and values by key`() {
        val office = com.jd.core.shared.SeatPlacement(7L, "Office", com.jd.core.shared.SeatType.CAR_SEAT)
        val changed = settings.copy(
            globalMute = !settings.globalMute, useCustomVolume = !settings.useCustomVolume, sirenType = "Chimes",
            tamperSensitivity = 0.1f, seatPlacements = settings.seatPlacements + office, activePlacementId = office.id
        )
        val event = settingsChangeEvent(settings, changed)!!
        assertEquals(UserTextKey.SETTINGS_CHANGED.name, event.text!!.key)
        assertEquals(event.message, event.text.shown(texts))
        assertTrue(event.message, "Placement Office (car seat)" in event.message)
        assertTrue(event.message, "Siren wave Chimes" in event.message)
        assertTrue(event.message, "Tamper score limit 2 points" in event.message)
        assertEquals(
            "An unknown wave as it is", "Settings: Siren wave Bell",
            settingsChangeEvent(settings, settings.copy(sirenType = "Bell"))!!.text!!.shown(texts)
        )
        for (placement in listOf(office, com.jd.core.shared.DEFAULT_SEAT_PLACEMENT, office.copy(name = "car SEAT"))) {
            assertEquals(placement.label, placement.labelArg.english())
        }
        for (sensitivity in listOf(0.0f, 0.1f, 0.5f, 1.0f)) {
            assertEquals(com.jd.core.shared.tamperLimitLabel(sensitivity), com.jd.core.shared.tamperLimitText(sensitivity).shown(texts))
        }
    }

    /**
     * ISSUE-NOV25.22-O152: the alarm screen's line by key, the tracker's ID in its own title pattern. An ended alarm
     * tells its time, not "since" (ISSUE-DEC22.6-O262).
     */
    @Test
    fun `the alarm screen line names the tracker by key`() {
        val time = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date(0L))
        for (type in AlarmType.entries.filter { it != AlarmType.SIT_ALERT }) {
            for (isActive in listOf(true, false)) {
                val alarm = Alarm(type, raisedAtMs = 0L, isActive = isActive, isAcknowledged = false)
                val whenText = if (isActive) "since $time" else "at $time (event ended)"
                assertEquals("${type.title.replaceFirst("Sensor", "Sensor T1")} $whenText", alarm.description("T1", texts))
                assertEquals("${type.title} $whenText", alarm.description(null, texts))
            }
        }
    }

    /** ISSUE-DEC22.6-O262: the sit alarm says touch or sit, on the kind of seat the Sensor is placed on. */
    @Test
    fun `the sit alarm line names the seat`() {
        val time = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date(0L))
        val sit = Alarm(AlarmType.SIT_ALERT, raisedAtMs = 0L, isActive = false, isAcknowledged = false)
        assertEquals("Sensor T1 touch or sit on the chair at $time (event ended)", sit.description("T1", texts))
        assertEquals("Sensor T1 touch or sit on the car seat at $time (event ended)", sit.description("T1", texts, SeatType.CAR_SEAT))
        assertEquals("Sensor touch or sit at $time (event ended)", sit.description(null, texts))
    }

    private val texts = com.jd.core.ui.StringsXmlTexts(listOf(com.jd.core.ui.R.string::class.java), listOf("core-ui"))
}
