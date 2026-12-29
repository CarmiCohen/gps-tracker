package com.jd.app.monitor

import com.jd.core.shared.RowStatus
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** ISSUE-DEC3.1-O196: the map draws the stored trail by time, not only its newest 1000 rows. */
class MapTrailTest {

    private val now = 1_764_000_000_000L
    private val second = 1_000L
    private val minute = 60 * second
    private val hour = 60 * minute

    /** One row a second; [north] in meters (about 1.1 m per 1e-5 degree). */
    private fun row(ts: Long, north: Double = 0.0, status: RowStatus = RowStatus.VALID) =
        TrailEntity("T", ts, ts / second, 32.0 + north * 1e-5 / 1.11, 35.0, 5f, status.code)

    private fun newestFirst(rows: List<TrailEntity>) = rows.sortedByDescending { it.timestamp }.take(MAX_TRAIL_POINTS)

    /** A 30-minute walk at 1.4 m/s ending [stillAfter] before now, then at home a row a second up to now. */
    private fun walkThenHome(stillAfter: Long): Pair<List<TrailEntity>, LongRange> {
        val walkEnd = now - stillAfter
        val walkStart = walkEnd - 30 * minute
        val walk = (walkStart until walkEnd step second).map { row(it, north = (it - walkStart) / second * 1.4) }
        val home = (walkEnd..now step second).map { row(it, north = 30 * 60 * 1.4) }
        return walk + home to (walkStart until walkEnd)
    }

    private fun assembler(rows: () -> List<TrailEntity>, reads: IntArray = IntArray(1)) =
        MapTrailAssembler { reads[0]++; rows() }

    @Test
    fun aWalkStaysDrawnAfterHoursAtHome() = runBlocking {
        val (rows, walkTimes) = walkThenHome(stillAfter = 3 * hour)
        val drawn = assembler({ rows }).assemble(newestFirst(rows), edit = 0, nowMs = now)
        // 2.5 km walked: a point about every 10 m.
        val walkPoints = drawn.count { it.timestamp in walkTimes }
        assertTrue("walk points $walkPoints", walkPoints in 200..300)
        assertTrue("bounded: ${drawn.size}", drawn.size < MAX_TRAIL_POINTS + 400)
        assertEquals("newest first", drawn.sortedByDescending { it.timestamp }, drawn)
        assertEquals("the newest rows are all drawn", newestFirst(rows), drawn.take(MAX_TRAIL_POINTS))
    }

    @Test
    fun aStillDayDrawsAPointInTwoMinutes() {
        val rows = (now - 24 * hour..now step second).map { row(it) }
        val drawn = thinForMap(rows, now)
        assertTrue("drawn ${drawn.size}", drawn.size in 720..725)
    }

    @Test
    fun alarmAndJumpRowsOfTheOlderTrailStay() {
        val rows = (now - 5 * hour..now step second).map {
            when (it) {
                now - 4 * hour -> row(it, status = RowStatus.GEOFENCE_BREACH)
                now - 3 * hour -> row(it, status = RowStatus.JUMP)
                else -> row(it)
            }
        }
        val statuses = thinForMap(rows, now).map { it.rowStatus }
        assertTrue(RowStatus.GEOFENCE_BREACH in statuses)
        assertTrue(RowStatus.JUMP in statuses)
    }

    @Test
    fun theOlderTrailIsReadAgainOnlyWhenNeeded() = runBlocking {
        var stored = walkThenHome(stillAfter = hour).first
        val reads = IntArray(1)
        val assembler = assembler({ stored }, reads)
        assembler.assemble(newestFirst(stored), edit = 0, nowMs = now)
        assertEquals(1, reads[0])

        // A new row a minute later: the older trail still reaches the newest rows.
        stored = stored + row(now + minute)
        assembler.assemble(newestFirst(stored), edit = 0, nowMs = now + minute)
        assertEquals(1, reads[0])

        // A clear: read again at once, the deleted walk is gone.
        stored = stored.filter { it.timestamp > now - 30 * minute }
        val cleared = assembler.assemble(newestFirst(stored), edit = 1, nowMs = now + minute)
        assertEquals(2, reads[0])
        assertTrue(cleared.all { it.timestamp > now - 30 * minute })

        // Five minutes on: read again.
        assembler.assemble(newestFirst(stored), edit = 1, nowMs = now + 6 * minute)
        assertEquals(3, reads[0])
    }

    /** ISSUE-DEC3.1-O197, O198: the span draws the last hours of the trails shown; a trail not shown is not drawn. */
    @Test
    fun theSpanDrawsOnlyTheRecentRowsOfTheTrailsShown() {
        val rows = (now - 5 * hour..now step hour).map { row(it) }.asReversed()
        val sensorHour = MapSpanChoice(1, showSensor = true, showOwn = false)
        assertEquals(rows.take(2), sensorHour.drawn(rows, own = false, nowMs = now))
        assertTrue("the own trail is hidden", sensorHour.drawn(rows, own = true, nowMs = now).isEmpty())
        val ownAll = MapSpanChoice(null, showSensor = false, showOwn = true)
        assertEquals("All of the own trail", rows, ownAll.drawn(rows, own = true, nowMs = now))
        assertTrue("the Sensor's trail is hidden", ownAll.drawn(rows, own = false, nowMs = now).isEmpty())
        assertEquals(now - 2 * 24 * hour, MapSpanChoice(48).sinceMs(now))
        assertEquals("All draws everything", rows, MapSpanChoice().drawn(rows, own = false, nowMs = now))
    }

    @Test
    fun breachAndJumpMarkersFollowTheSpan() {
        val rows = (now - 5 * hour..now step minute).map {
            when (it) {
                now - 4 * hour -> row(it, status = RowStatus.GEOFENCE_BREACH)
                now - 30 * minute -> row(it, status = RowStatus.JUMP)
                else -> row(it)
            }
        }.asReversed()
        val drawn = MapSpanChoice(1).drawn(rows, own = false, nowMs = now)
        assertTrue(drawn.all { it.timestamp >= now - hour })
        assertEquals(61, drawn.size)
        assertTrue("the older breach is not drawn", drawn.none { it.rowStatus == RowStatus.GEOFENCE_BREACH })
        assertTrue(RowStatus.JUMP in drawn.map { it.rowStatus })
        assertEquals("newest first kept", rows.take(61), drawn)
        assertEquals("nothing dropped without a span", rows, rows.drawnSince(null))
    }

    /** ISSUE-DEC3.3-O198: a span with no rows (Sensor silent longer than the span) still keeps the Sensor's marker. */
    @Test
    fun theSensorMarkerComesFromTheWholeTrailNotTheSpan() {
        val rows = listOf(row(now - 3 * hour, north = 2.0, status = RowStatus.NO_FIX).copy(lat = 0.0, lng = 0.0),
            row(now - 4 * hour, north = 1.0), row(now - 5 * hour))
        val drawn = MapSpanChoice(1).drawn(rows, own = false, nowMs = now)
        assertTrue("nothing within the span", drawn.isEmpty())
        assertEquals("the newest row with a fix, skipping the one without", MapPosition(rows[1].lat, rows[1].lng),
            newestKnownPosition(rows))
        assertEquals(null, newestKnownPosition(drawn))
    }

    @Test
    fun theSpanButtonNamesAShortenedMap() {
        val texts = com.jd.core.ui.StringsXmlTexts(listOf(R.string::class.java), listOf("app-monitor"))
        assertEquals("SPAN", MapSpanChoice().buttonLabel(texts))
        assertEquals("6 h", MapSpanChoice(6).buttonLabel(texts))
        assertEquals("3 d", MapSpanChoice(72).buttonLabel(texts))
        assertEquals("4 d 7 h", MapSpanChoice(103).buttonLabel(texts))
        val sensorOnly = MapSpanChoice(null, showSensor = true, showOwn = false)
        assertTrue("a hidden trail fills the button", sensorOnly.isActive)
        assertEquals("All", sensorOnly.buttonLabel(texts))
    }

    /** ISSUE-DEC6.0-O202: the span is typed as hours or days; anything not a whole 1 to 999 is not applied. */
    @Test
    fun theTypedSpanIsHoursOrDays() {
        assertEquals(3, spanHoursOf("3", days = false))
        assertEquals(96, spanHoursOf(" 4 ", days = true))
        assertEquals(999 * 24, spanHoursOf("999", days = true))
        listOf("", "0", "1000", "-2", "2.5", "x").forEach { assertEquals(it, null, spanHoursOf(it, days = false)) }
    }

    /** ISSUE-DEC13.6-O238: an emptied field draws All, as its placeholder says; an invalid entry keeps the span. */
    @Test
    fun anEmptiedSpanFieldDrawsAll() {
        val typed = MapSpanChoice(1, showOwn = false)
        assertEquals(MapSpanChoice(null, showOwn = false), typed.withEntry("", days = false))
        assertEquals(MapSpanChoice(null, showOwn = false), typed.withEntry(" ", days = true))
        assertEquals(MapSpanChoice(103, showOwn = false), typed.withEntry("103", days = false))
        assertEquals(MapSpanChoice(96, showOwn = false), typed.withEntry("4", days = true))
        listOf("0", "1000", "x").forEach { assertEquals(it, null, typed.withEntry(it, days = false)) }
    }

    /** ISSUE-DEC6.0-O202: the choice survives a restart, with no trail too; the names stored before still load. */
    @Test
    fun theSpanChoiceIsStoredAndOldNamesStillLoad() {
        listOf(MapSpanChoice(), MapSpanChoice(103, showSensor = false), MapSpanChoice(5, showOwn = false),
            MapSpanChoice(null, showSensor = false, showOwn = false)).forEach {
            assertEquals(it, MapSpanChoice.fromStored(it.storedSpan, it.storedScope))
        }
        assertEquals(MapSpanChoice(168, showSensor = true, showOwn = false), MapSpanChoice.fromStored("DAYS_7", "SENSOR"))
        assertEquals(MapSpanChoice(), MapSpanChoice.fromStored("junk", null))
        assertEquals(MapSpanChoice(), MapSpanChoice.fromStored(null, "junk"))
    }

    @Test
    fun newestRowsBeyondTheLastReadForceANewRead() = runBlocking {
        val first = (now - 10 * minute..now step second).map { row(it) }
        val reads = IntArray(1)
        var stored = first
        val assembler = assembler({ stored }, reads)
        assembler.assemble(newestFirst(stored), edit = 0, nowMs = now)
        // A burst of more than 1000 rows within a minute pushes the newest rows past the last read: no hole is drawn.
        stored = first + (1..1200L).map { row(now + it * 10) }
        val drawn = assembler.assemble(newestFirst(stored), edit = 0, nowMs = now + 30 * second)
        assertEquals(2, reads[0])
        assertTrue(drawn.any { it.timestamp < now - 5 * minute })
    }
}
