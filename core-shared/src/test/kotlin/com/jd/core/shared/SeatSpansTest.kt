package com.jd.core.shared

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import kotlin.math.abs

/** ISSUE-DEC1.6-O188: the live decoder's spans as Sensor events the Monitor receives, kept with their rows. */
@OptIn(ExperimentalCoroutinesApi::class)
class SeatSpansTest {
    private val directory: File = Files.createTempDirectory("seat-spans").toFile()
    private val hardModel by lazy { SequenceTrainer.train(HardDryRunTakes.session1 + HardDryRunTakes.session2).model }

    @Test
    fun `a span event's kind names its label and nothing else is a span`() {
        MotionLabel.entries.forEach { label -> assertEquals(label, event(EventLevel.DETAIL, seatSpanKind(label)).seatSpanLabel()) }
        assertNull(event(EventLevel.INFO, null).seatSpanLabel())
        assertNull(event(EventLevel.INFO, SERVICE_STARTED_KIND).seatSpanLabel())
        assertNull(event(EventLevel.DETAIL, SEAT_SPAN_KIND_PREFIX + "DANCE").seatSpanLabel())
    }

    @Test
    fun `the Monitor gets the seat spans that are details, not the other details`() {
        val span = event(EventLevel.DETAIL, seatSpanKind(MotionLabel.KNOCK))
        val other = event(EventLevel.DETAIL, null)
        val sit = event(EventLevel.INFO, seatSpanKind(MotionLabel.SIT))
        assertEquals(listOf(span, sit), listOf(span, other, sit).forPeer())
    }

    @Test
    fun `what the seat holds is a main event, the rest details, and the text tells the seat`() {
        listOf(MotionLabel.SIT, MotionLabel.STAND_UP, MotionLabel.OBJECT_ON, MotionLabel.OBJECT_OFF)
            .forEach { assertEquals(it.name, EventLevel.INFO, SeatSpanEvent.level(it)) }
        listOf(MotionLabel.KNOCK, MotionLabel.SHIFT, MotionLabel.EMPTY, MotionLabel.STILL_SEATED, MotionLabel.PHONE_HANDLED, MotionLabel.SEATED_MOVE, MotionLabel.CHAIR_MOVED)
            .forEach { assertEquals(it.name, EventLevel.DETAIL, SeatSpanEvent.level(it)) }
        val span = LiveSpan(MotionLabel.STAND_UP, 1_000, 3_400, 2.345, false)
        assertEquals("Seat decoder: stand up, 2.4 s, score +2.3; seat empty", SeatSpanEvent.text(span).english())
    }

    @Test
    fun `a recorded event's id is returned`() {
        val log = EventLog(File(directory, "events.jsonl"), EventSource.SENSOR, clock = { 50_000L }, writer = UnconfinedTestDispatcher())
        val id = log.record(EventLevel.DETAIL, "x", kind = seatSpanKind(MotionLabel.KNOCK), atMs = 40_000L)
        val kept = log.events.value.single()
        assertEquals(id, kept.id)
        assertEquals(40_000L, kept.timestampMs)
    }

    /** Each reported span carries its own rows and 3 s on each side, the settled seat the model's features need. */
    @Test
    fun `a live span carries its rows and the settled seat around it`() {
        val take = HardDryRunTakes.session1.first()
        val tail = take.samples.takeLast(20)
        val fed = take.samples + (1..5).flatMap { round ->
            tail.mapIndexed { i, s -> s.copy(timeMs = take.samples.last().timeMs + (round - 1) * 2_000L + (i + 1) * 100L) }
        }
        val decoder = LiveSeatDecoder(hardModel, startOccupied = false)
        val reported = ArrayList<LiveSpan>()
        fed.forEachIndexed { i, s -> decoder.onRow(s); if (i % 10 == 9) reported += decoder.step() }
        val labelled = reported.filter { it.label != null }
        assertTrue(labelled.any { it.label == MotionLabel.SIT })
        val context = decoder.contextMs
        labelled.forEach { span ->
            // The window may cut the context before a span, never the span itself.
            assertTrue("${span.label}", span.rows.first().timeMs <= span.startMs)
            val expected = fed.filter { it.timeMs >= maxOf(span.startMs - context, span.rows.first().timeMs) && it.timeMs < span.endMs + context }
            assertEquals("${span.label}", expected.map { it.timeMs }, span.rows.map { it.timeMs })
            assertTrue("${span.label}", span.rows.count { it.timeMs >= span.endMs } >= (context / decoder.periodMs) - 2)
        }
    }

    @Test
    fun `a stored span is found by its event id with its rows`() {
        val store = SeatSpanStore(File(directory, "spans.jsonl"), clock = { 100_000L })
        val first = stored("S1", 90_000L, MotionLabel.SIT)
        val second = stored("S2", 95_000L, MotionLabel.KNOCK).copy(occupiedAfter = null)
        store.add(first)
        store.add(second)
        assertSame(first, store.find("S1")!!)
        assertSame(second, store.find("S2")!!)
        assertNull(store.find("S3"))
        assertEquals(listOf("S1", "S2"), SeatSpanStore(File(directory, "spans.jsonl")).all().map { it.eventId })
    }

    /** A crash cuts the last line; after the restart that line is skipped and the next span is not appended onto it. */
    @Test
    fun `a line cut short is skipped`() {
        val file = File(directory, "cut.jsonl")
        SeatSpanStore(file, clock = { 100_000L }).add(stored("S1", 90_000L, MotionLabel.SIT))
        file.appendText("{\"id\":\"S2\",\"wallSt")
        val store = SeatSpanStore(file, clock = { 100_000L })
        assertEquals(listOf("S1"), store.all().map { it.eventId })
        store.add(stored("S3", 95_000L, MotionLabel.STAND_UP))
        assertEquals(listOf("S1", "S3"), store.all().map { it.eventId })
    }

    /** Kept as long as the events, dropped a day after that at the latest, when the next span comes. */
    @Test
    fun `spans older than the events are pruned with a day's slack`() {
        var nowMs = 10 * DAY
        val store = SeatSpanStore(File(directory, "old.jsonl"), clock = { nowMs })
        store.add(stored("OLD", nowMs, MotionLabel.SIT))
        nowMs += EventLog.RETENTION_MS + DAY / 2
        store.add(stored("MID", nowMs, MotionLabel.KNOCK))
        assertEquals(listOf("OLD", "MID"), store.all().map { it.eventId })
        nowMs += DAY
        store.add(stored("NEW", nowMs, MotionLabel.STAND_UP))
        assertEquals(listOf("MID", "NEW"), store.all().map { it.eventId })
    }

    @Test
    fun `the oldest spans give way when the file is too large`() {
        val file = File(directory, "big.jsonl")
        val oneSpan = File(directory, "one.jsonl").also { SeatSpanStore(it, clock = { 0L }).add(stored("X00", 0L, MotionLabel.SIT)) }.length()
        val store = SeatSpanStore(file, clock = { 0L }, maxBytes = oneSpan * 5)
        (0 until 20).forEach { store.add(stored("X%02d".format(it), 0L, MotionLabel.SIT)) }
        assertTrue(file.length() <= oneSpan * 5 + oneSpan * 5 / 10)
        val kept = store.all().map { it.eventId }
        assertTrue(kept.size in 4..5)
        assertEquals("X19", kept.last())
        assertEquals((20 - kept.size until 20).map { "X%02d".format(it) }, kept)
    }

    /** A long quiet span keeps its last 10 s with the context before it, so a busy seat's week fits (O217). */
    @Test
    fun `a long quiet span is kept as its last stretch with context`() {
        val store = SeatSpanStore(File(directory, "quiet.jsonl"), clock = { 100_000L })
        val rows = rowsUntil(66_000L)
        store.add(StoredSeatSpan("Q1", 90_000L, MotionLabel.EMPTY, 3_000L, 63_000L, 0.8, false, rows))
        val kept = store.find("Q1")!!
        assertEquals(63_000L - SeatTeach.QUIET_MS, kept.startMs)
        assertEquals(63_000L, kept.endMs)
        val context = MotionRowFeatures.SETTLE_ROWS * MotionRowFeatures.PERIOD_MS
        assertEquals(rows.filter { it.timeMs >= kept.startMs - context }.map { it.timeMs }, kept.rows.map { it.timeMs })
        assertEquals(rows.last().timeMs, kept.rows.last().timeMs)
    }

    @Test
    fun `a movement span and a short quiet span are kept whole`() {
        val store = SeatSpanStore(File(directory, "whole.jsonl"), clock = { 100_000L })
        val long = rowsUntil(66_000L)
        store.add(StoredSeatSpan("M1", 90_000L, MotionLabel.CHAIR_MOVED, 3_000L, 63_000L, 0.8, true, long))
        val short = rowsUntil(14_000L)
        store.add(StoredSeatSpan("Q2", 91_000L, MotionLabel.STILL_SEATED, 3_000L, 11_000L, 0.8, true, short))
        assertEquals(3_000L, store.find("M1")!!.startMs)
        assertEquals(long.size, store.find("M1")!!.rows.size)
        assertEquals(3_000L, store.find("Q2")!!.startMs)
        assertEquals(short.size, store.find("Q2")!!.rows.size)
    }

    private fun rowsUntil(toMs: Long): List<FeatureSample> {
        val template = HardDryRunTakes.session1.first().samples.first()
        return (0L until toMs step MotionRowFeatures.PERIOD_MS).map { template.copy(timeMs = it) }
    }

    private fun event(level: EventLevel, kind: String?) = EventEntry("E-$kind-$level", 1L, EventSource.SENSOR, level, "m", kind = kind)

    private fun stored(id: String, wallMs: Long, label: MotionLabel) = StoredSeatSpan(
        id, wallMs, label, 5_000L, 7_000L, 1.25, true,
        HardDryRunTakes.session1.first().samples.take(50)
    )

    /** The rows are kept at the recordings' precision (4 decimals, 6 for the direction). */
    private fun assertSame(expected: StoredSeatSpan, actual: StoredSeatSpan) {
        assertEquals(expected.copy(rows = emptyList()), actual.copy(rows = emptyList()))
        assertEquals(expected.rows.size, actual.rows.size)
        expected.rows.zip(actual.rows).forEach { (e, a) ->
            assertEquals(e.timeMs, a.timeMs)
            assertTrue(abs(e.energy - a.energy) < 1e-4 && abs(e.tiltDegrees - a.tiltDegrees) < 1e-4 && abs(e.verticalPeak - a.verticalPeak) < 1e-4)
            assertEquals(e.down == null, a.down == null)
        }
    }

    private companion object {
        const val DAY = 24 * 3_600_000L
    }
}
