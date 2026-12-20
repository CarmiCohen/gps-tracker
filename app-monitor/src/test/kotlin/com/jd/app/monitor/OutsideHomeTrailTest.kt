package com.jd.app.monitor

import com.jd.core.shared.EventEntry
import com.jd.core.shared.EventLevel
import com.jd.core.shared.EventSource
import org.junit.Assert.assertEquals
import org.junit.Test

/** ISSUE-DEC6.4-O209: the Sensor's trail is red while out of the home area, and the breach reminders are on it. */
class OutsideHomeTrailTest {

    // One row every 10 s, about 11 m north each (0.0001 degrees of latitude): a walk.
    private fun row(step: Long, outside: Boolean?, status: String = "VALID") =
        TrailEntity("T", step * 10_000L, step, 32.0 + step * 0.0001, 34.78, 5f, status, isOutsideHome = outside)

    private fun position(step: Long) = MapPosition(32.0 + step * 0.0001, 34.78)

    @Test
    fun theTrailOutsideHomeIsItsOwnPieceJoinedToTheRest() {
        val trail = listOf(row(0, false), row(1, false), row(2, true, "GEOFENCE_BREACH"), row(3, true), row(4, false), row(5, false))

        assertEquals(
            listOf(
                TrailPiece(listOf(position(0), position(1)), isOutsideHome = false),
                TrailPiece(listOf(position(1), position(2), position(3)), isOutsideHome = true),
                TrailPiece(listOf(position(3), position(4), position(5)), isOutsideHome = false)
            ),
            sensorTrailPieces(trail)
        )
    }

    @Test
    fun aBackfilledRowTakesTheLastVerdictBeforeIt() {
        // Rows 1 and 3 came by backfill without the verdict; the map's trail is newest first.
        val trail = listOf(row(4, true), row(3, null), row(2, true), row(1, null), row(0, false))

        assertEquals(
            listOf(
                TrailPiece(listOf(position(0), position(1)), isOutsideHome = false),
                TrailPiece(listOf(position(1), position(2), position(3), position(4)), isOutsideHome = true)
            ),
            sensorTrailPieces(trail)
        )
    }

    @Test
    fun rowsWithoutAnyVerdictAreAtHome() {
        // Rows stored before Dec6.4: no verdict, also on a breach row.
        val trail = listOf(row(0, null), row(1, null, "GEOFENCE_BREACH"), row(2, null))

        assertEquals(listOf(TrailPiece(listOf(position(0), position(1), position(2)), isOutsideHome = false)), sensorTrailPieces(trail))
    }

    @Test
    fun aJumpOffTheLineStillPassesItsVerdictOn() {
        val trail = listOf(row(0, false), row(1, true, "JUMP"), row(2, null))

        assertEquals(
            listOf(
                TrailPiece(listOf(position(0)), isOutsideHome = false),
                TrailPiece(listOf(position(0), position(2)), isOutsideHome = true)
            ),
            sensorTrailPieces(trail)
        )
    }

    private fun event(atMs: Long, message: String, source: EventSource = EventSource.MONITOR, kind: String? = AlarmType.GEOFENCE_BREACH.name) =
        EventEntry("e$atMs", atMs, source, EventLevel.ALARM, message, kind = kind)

    @Test
    fun eachReminderIsPlacedAtTheNearestRowInTime() {
        val trail = (0L..60L).map { row(it, true) } // 10 minutes
        val again = alarmMessage(AlarmType.GEOFENCE_BREACH) + REPEAT_INFIX + AlarmType.GEOFENCE_BREACH.repeatCause.english
        // ISSUE-NOV25.22-O152: a reminder recorded by key is found by its key, whatever its English.
        val byKey = com.jd.core.shared.userText(
            com.jd.core.shared.UserTextKey.ALARM_REPEATED, alarmMessage(AlarmType.GEOFENCE_BREACH), AlarmType.GEOFENCE_BREACH.repeatCause
        )
        val events = listOf(
            event(5_000L, alarmMessage(AlarmType.GEOFENCE_BREACH)), // the breach itself: an OUT marker, not a reminder
            event(304_000L, again),
            event(596_000L, "A reworded reminder").copy(text = byKey),
            event(200_000L, again).copy(text = com.jd.core.shared.userText(com.jd.core.shared.UserTextKey.ALARM_RAISED, "x")),
            event(400_000L, again, source = EventSource.SENSOR),
            event(450_000L, "Alarm: Tracker Moved, again: still moving", kind = "MOTION")
        )

        assertEquals(
            listOf(304_000L to 30L, 596_000L to 60L),
            breachReminders(events, trail).map { it.atMs to it.row.sequenceId }
        )
    }

    @Test
    fun aReminderWithoutARowNearItIsLeftOut() {
        val trail = listOf(row(0, true), row(100, true)) // 0 s and 1000 s
        val again = alarmMessage(AlarmType.GEOFENCE_BREACH) + REPEAT_INFIX + AlarmType.GEOFENCE_BREACH.repeatCause.english

        assertEquals(emptyList<BreachReminder>(), breachReminders(listOf(event(500_000L, again)), trail))
    }
}
