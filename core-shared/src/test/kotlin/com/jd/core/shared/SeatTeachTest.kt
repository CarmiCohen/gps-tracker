package com.jd.core.shared

import com.jd.core.shared.MotionLabel.EMPTY
import com.jd.core.shared.MotionLabel.KNOCK
import com.jd.core.shared.MotionLabel.SIT
import com.jd.core.shared.MotionLabel.STILL_SEATED
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.math.abs
import kotlin.random.Random

/** ISSUE-DEC1.6-O188, teach mode: taps snapped to the Sensor's rows, the alert hold, the answer and the kept examples. */
class SeatTeachTest {
    @get:Rule val folder = TemporaryFolder()

    private val down = Direction(0.0, 0.0, 1.0)

    /** Rows every 100 ms from 0 to [totalMs], moving within [moves] (start to end, ms), a little noise elsewhere. */
    private fun rows(totalMs: Long, vararg moves: LongRange): List<FeatureSample> {
        val random = Random(7)
        return (0 until totalMs step 100L).map { t ->
            if (moves.any { t in it }) FeatureSample(t, 0.5, 1.5, 0.8, 2.0, 2.0, 0.0, null, down)
            else FeatureSample(t, 0.0, random.nextDouble(-0.01, 0.01), 0.01, 0.02, 0.02 + random.nextDouble(0.0, 0.01), 0.0, null, down)
        }
    }

    /**
     * Streams [samples] through [teacher]; [requests] arrive when the rows reach their time (the request's arrival on the
     * rows' clock). Returns each settled example with the row time that settled it.
     */
    private fun stream(teacher: SeatTeacher, samples: List<FeatureSample>, requests: Map<Long, SeatTeachRequest>): List<Pair<Long, TaughtExample>> {
        val settled = ArrayList<Pair<Long, TaughtExample>>()
        samples.forEach { row ->
            requests[row.timeMs]?.let { teacher.onRequest(it, row.timeMs) }
            teacher.onRow(row).forEach { settled += row.timeMs to it }
        }
        return settled
    }

    /** A tap of [label] made [ageMs] before the request arrives. */
    private fun tap(label: MotionLabel, ageMs: Long = 0L) = SeatTeachRequest.tap(1L, label, tapMs = 1_000L, sentMs = 1_000L + ageMs)

    private fun near(expectedMs: Long, actualMs: Long, toleranceMs: Long = 300L) =
        assertTrue("$actualMs not near $expectedMs", abs(expectedMs - actualMs) <= toleranceMs)

    @Test
    fun `a tap snaps to the movement around it once the rows after it are in`() {
        val teacher = SeatTeacher()
        teacher.onSpan(KNOCK, 19_900L, 21_600L)
        // Tapped at 21.0 s, during the movement, arriving 0.3 s later.
        val settled = stream(teacher, rows(40_000L, 20_000L until 21_500L), mapOf(21_300L to tap(SIT, ageMs = 300L)))
        val (atMs, example) = settled.single()
        assertTrue("waits for the snap and the context after the tap", atMs >= 21_000L + SeatTeach.SNAP_MS + teacher.contextMs)
        assertTrue(example.found)
        assertEquals(SIT, example.label)
        assertEquals(1L, example.placementId)
        assertEquals(21_000L, example.tapMs)
        near(20_000L, example.startMs)
        near(21_500L, example.endMs)
        assertEquals(KNOCK, example.decoderLabel)
        near(example.startMs - teacher.contextMs, example.rows.first().timeMs, 100L)
        near(example.endMs + teacher.contextMs, example.rows.last().timeMs, 100L)
        assertEquals(0, teacher.pendingTaps())
    }

    @Test
    fun `the nearest of two movements is taken`() {
        val samples = rows(30_000L, 10_000L until 11_000L, 14_000L until 15_000L)
        val example = stream(SeatTeacher(), samples, mapOf(13_500L to tap(SIT))).single().second
        assertTrue(example.found)
        near(14_000L, example.startMs)
        assertNull("no decoder span", example.decoderLabel)
    }

    @Test
    fun `a tap with no movement within the snap is kept as not found`() {
        val example = stream(SeatTeacher(), rows(30_000L, 10_000L until 11_000L), mapOf(17_000L to tap(SIT))).single().second
        assertFalse(example.found)
        assertEquals(17_000L, example.startMs)
        assertEquals(17_000L, example.endMs)
        assertTrue(example.rows.all { it.timeMs in 12_000L until 22_000L })
    }

    @Test
    fun `a movement still going on is waited for`() {
        val settled = stream(SeatTeacher(), rows(50_000L, 20_000L until 35_000L), mapOf(20_500L to tap(SIT)))
        val (atMs, example) = settled.single()
        assertTrue(atMs >= 35_000L)
        near(35_000L, example.endMs)
    }

    @Test
    fun `a quiet label takes the calm before the tap`() {
        val samples = rows(40_000L, 10_000L until 11_000L)
        val settled = stream(SeatTeacher(), samples, mapOf(14_000L to tap(EMPTY), 30_000L to tap(STILL_SEATED), 10_500L to tap(EMPTY)))
            .map { it.second }.sortedBy { it.tapMs }
        val (during, afterMove, long) = settled
        assertFalse("tapped during a movement", during.found)
        assertTrue(afterMove.found)
        near(11_000L, afterMove.startMs)
        assertEquals(14_000L, afterMove.endMs)
        assertTrue(long.found)
        assertEquals(30_000L - SeatTeach.QUIET_MS, long.startMs)
        assertTrue(long.rows.all { it.timeMs in long.startMs until long.endMs })
    }

    @Test
    fun `two quick taps of one label on one movement give one example (O229)`() {
        val samples = rows(40_000L, 20_000L until 22_000L)
        val settled = stream(SeatTeacher(), samples, mapOf(21_000L to tap(SIT), 21_900L to tap(SIT))).map { it.second }
        val example = settled.single()
        near(20_000L, example.startMs)
        near(22_000L, example.endMs)
    }

    @Test
    fun `one label on two movements, or two labels on one, stay separate examples (O229)`() {
        val samples = rows(40_000L, 20_000L until 20_500L, 23_000L until 23_500L)
        val knocks = stream(SeatTeacher(), samples, mapOf(20_200L to tap(KNOCK), 23_200L to tap(KNOCK))).map { it.second }
        assertEquals(2, knocks.size)
        assertTrue(knocks.all { it.found })
        val relabelled = stream(SeatTeacher(), samples, mapOf(20_200L to tap(KNOCK), 20_600L to tap(SIT))).map { it.second.label }
        assertEquals(setOf(KNOCK, SIT), relabelled.toSet())
    }

    @Test
    fun `the tap's age places it back, within the limit`() {
        val samples = rows(80_000L)
        val old = stream(SeatTeacher(), samples, mapOf(70_000L to tap(SIT, ageMs = 200_000L))).single().second
        assertEquals(70_000L - SeatTeach.MAX_DELAY_MS, old.tapMs)
        val skewed = stream(SeatTeacher(), samples, mapOf(70_000L to SeatTeachRequest.tap(1L, SIT, tapMs = 5_000L, sentMs = 1_000L))).single().second
        assertEquals("sent before tapped: the arrival", 70_000L, skewed.tapMs)
    }

    @Test
    fun `an unknown label is skipped but the page still holds the alerts`() {
        val teacher = SeatTeacher()
        assertNull(teacher.onRequest(SeatTeachRequest(1L, label = "WAVE", tapMs = 0L, sentMs = 0L), 1_000L))
        assertNull("phone handled is not taught", teacher.onRequest(SeatTeachRequest.tap(1L, MotionLabel.PHONE_HANDLED, 0L, 0L), 1_000L))
        assertEquals(0, teacher.pendingTaps())
        assertTrue(teacher.isHoldingAlerts(1_000L))
    }

    @Test
    fun `the open page holds the alerts until its words stop or it closes`() {
        val teacher = SeatTeacher()
        assertFalse(teacher.isHoldingAlerts(0L))
        teacher.onRequest(SeatTeachRequest(1L, teaching = false), 0L)
        assertFalse("a close alone holds nothing", teacher.isHoldingAlerts(1L))
        teacher.onRequest(SeatTeachRequest(1L), 0L)
        assertTrue(teacher.isHoldingAlerts(SeatTeach.HOLD_MS - 1))
        assertFalse(teacher.isHoldingAlerts(SeatTeach.HOLD_MS))
        teacher.onRequest(SeatTeachRequest(1L), SeatTeach.HEARTBEAT_MS)
        assertTrue(teacher.isHoldingAlerts(SeatTeach.HEARTBEAT_MS + SeatTeach.HOLD_MS - 1))
        teacher.onRequest(SeatTeachRequest(1L, teaching = false), 100_000L)
        assertTrue(teacher.isHoldingAlerts(100_000L + SeatTeach.CLOSE_TAIL_MS - 1))
        assertFalse(teacher.isHoldingAlerts(100_000L + SeatTeach.CLOSE_TAIL_MS))
    }

    /** Dec9.6 bug 1: a page that keeps telling holds the alerts at most [SeatTeach.MAX_HOLD_MS], told once; reopening holds again. */
    @Test
    fun `a hold ends after its longest time even while the page keeps telling`() {
        val teacher = SeatTeacher()
        var now = 0L
        while (now < SeatTeach.MAX_HOLD_MS) {
            teacher.onRequest(SeatTeachRequest(1L), now)
            assertFalse(teacher.takeHoldCapped(now))
            now += SeatTeach.HEARTBEAT_MS
        }
        assertTrue(teacher.isHoldingAlerts(SeatTeach.MAX_HOLD_MS - 1))
        teacher.onRequest(SeatTeachRequest(1L), now)
        assertFalse("capped", teacher.isHoldingAlerts(now))
        assertTrue("told once", teacher.takeHoldCapped(now))
        assertFalse(teacher.takeHoldCapped(now + SeatTeach.HEARTBEAT_MS))
        // A tap still counts as a word, not a new hold.
        teacher.onRequest(SeatTeachRequest.tap(1L, SIT, now, now), now + 1)
        assertFalse(teacher.isHoldingAlerts(now + 2))
        teacher.onRequest(SeatTeachRequest(1L, teaching = false), now + 10)
        teacher.onRequest(SeatTeachRequest(1L), now + 20)
        assertTrue("reopened", teacher.isHoldingAlerts(now + 21))
        // Words lost for longer than the hold also start a new one.
        val later = now + 20 + SeatTeach.HOLD_MS
        teacher.onRequest(SeatTeachRequest(1L), later)
        assertTrue(teacher.isHoldingAlerts(later + 1))
        assertFalse(teacher.takeHoldCapped(later + 1))
    }

    /** Dec9.6 bug 1: the page tells `open` only while seen, `closed` when it goes out of sight or closes. */
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `the heartbeat runs only while the page is seen`() = kotlinx.coroutines.test.runTest {
        val visible = kotlinx.coroutines.flow.MutableStateFlow(true)
        val sent = ArrayList<Pair<Long, Boolean>>()
        val job = launch { runSeatTeachHeartbeat(visible, { sent += testScheduler.currentTime to it }, periodMs = 1_000L) }
        testScheduler.advanceTimeBy(2_500L)
        assertEquals(listOf(0L to true, 1_000L to true, 2_000L to true), sent)
        visible.value = false
        testScheduler.advanceTimeBy(5_000L)
        assertEquals("closed once, then quiet", 2_500L to false, sent.last())
        assertEquals(4, sent.size)
        visible.value = true
        testScheduler.advanceTimeBy(500L)
        assertEquals(7_500L to true, sent.last())
        job.cancel()
        testScheduler.advanceUntilIdle()
        assertEquals("closed with the page", 8_000L to false, sent.last())
        assertEquals(6, sent.size)

        val hidden = ArrayList<Boolean>()
        val never = launch { runSeatTeachHeartbeat(kotlinx.coroutines.flow.MutableStateFlow(false), { hidden += it }) }
        testScheduler.advanceTimeBy(1_000L)
        never.cancel()
        testScheduler.advanceUntilIdle()
        assertTrue("never seen: nothing said", hidden.isEmpty())
    }

    @Test
    fun `a taught label implies the seat's state after it, or none`() {
        fun after(label: MotionLabel) = TaughtExample(1L, label, 0L, 0L, 0L, true, null, emptyList()).occupiedAfter
        assertEquals(true, after(SIT))
        assertEquals(false, after(MotionLabel.STAND_UP))
        assertEquals(false, after(EMPTY))
        assertEquals(true, after(STILL_SEATED))
        assertEquals(true, after(MotionLabel.SHIFT))
        assertNull(after(KNOCK))
        assertNull(after(MotionLabel.OBJECT_ON))
    }

    @Test
    fun `the answer says what was found`() {
        val found = TaughtExample(1L, SIT, 10_000L, 9_600L, 11_700L, true, KNOCK, emptyList())
        assertEquals("Taught: sit, movement 2.1 s, starting 0.4 s before the tap; decoder: knock; seat set occupied", SeatTeachEvent.text(found, true).english())
        assertEquals("Taught: sit, movement 2.1 s, starting 0.4 s before the tap; decoder: nothing", SeatTeachEvent.text(found.copy(decoderLabel = null), null).english())
        val missed = TaughtExample(1L, MotionLabel.STAND_UP, 10_000L, 10_000L, 10_000L, false, null, emptyList())
        assertEquals("Taught: stand up, no movement within 5 s of the tap; seat set empty", SeatTeachEvent.text(missed, false).english())
        val quiet = TaughtExample(1L, EMPTY, 10_000L, 2_000L, 10_000L, true, null, emptyList())
        assertEquals("Taught: empty, 8.0 s quiet before the tap; decoder: nothing", SeatTeachEvent.text(quiet, null).english())
        assertEquals("Taught: empty, not quiet before the tap", SeatTeachEvent.text(quiet.copy(found = false), null).english())
    }

    @Test
    fun `an answer event reads back its label`() {
        fun event(kind: String?) = EventEntry("e1", 0L, EventSource.SENSOR, EventLevel.INFO, "Taught: sit", kind = kind)
        assertEquals(SIT, event(SeatTeach.kind(SIT)).seatTeachLabel())
        assertNull(event(seatSpanKind(SIT)).seatTeachLabel())
        assertNull(event("SEAT_TEACH:WAVE").seatTeachLabel())
        assertNull(event(null).seatTeachLabel())
        assertTrue("sent to the Monitors", listOf(event(SeatTeach.kind(SIT))).forPeer().isNotEmpty())
    }

    @Test
    fun `taught examples are kept, a broken line skipped and the oldest pruned`() {
        val file = folder.root.resolve("models").resolve(SeatTeachStore.FILE_NAME)
        val example = TaughtExample(3L, SIT, 21_000L, 20_000L, 21_500L, true, KNOCK, rows(2_000L, 500L until 1_000L))
        val store = SeatTeachStore(file)
        store.add("e1", 1_000L, example)
        file.appendText("{\"id\":\"cut")
        val back = SeatTeachStore(file).all()
        assertEquals(listOf("e1"), back.map { it.first })
        assertEquals(1_000L, back.single().second)
        val read = back.single().third
        assertEquals(example.copy(rows = emptyList()), read.copy(rows = emptyList()))
        assertEquals(example.rows.size, read.rows.size)
        near(example.rows.last().energy.times(1000).toLong(), read.rows.last().energy.times(1000).toLong(), 1L)

        val small = SeatTeachStore(folder.root.resolve("small.jsonl"), maxBytes = 3_000L)
        val pruned = (1..10).flatMap { small.add("e$it", it.toLong(), example) }
        val kept = small.all().map { it.first }
        assertTrue(kept.isNotEmpty() && kept.size < 10)
        assertEquals("the newest kept", "e10", kept.last())
        assertEquals("each dropped one reported once (O220)", (1..10).map { "e$it" } - kept.toSet(), pruned.map { it.eventId })
        assertEquals(PrunedExample("e1", 1L, SIT), pruned.first())
    }

    @Test
    fun `clearing deletes every example and counts them (O221)`() {
        val store = SeatTeachStore(folder.root.resolve("clear.jsonl"))
        assertEquals("nothing kept yet", 0, store.clear())
        val example = TaughtExample(3L, SIT, 21_000L, 20_000L, 21_500L, true, null, rows(2_000L, 500L until 1_000L))
        store.add("e1", 1L, example)
        store.add("e2", 2L, example)
        assertEquals(2, store.clear())
        assertTrue(store.all().isEmpty())
        store.add("e3", 3L, example)
        assertEquals(listOf("e3"), store.all().map { it.first })
    }
}
