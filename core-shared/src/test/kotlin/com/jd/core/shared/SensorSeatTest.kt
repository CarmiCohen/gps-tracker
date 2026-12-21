package com.jd.core.shared

import com.jd.core.shared.MotionLabel.KNOCK
import com.jd.core.shared.MotionLabel.SIT
import com.jd.core.shared.MotionLabel.STAND_UP
import com.jd.core.shared.MotionLabel.STILL_SEATED
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Collections
import kotlin.random.Random

/**
 * ISSUE-DEC9.6-O225: the Sensor's seat wiring ([SensorSeat]) as the service drives it: the PC's commands, the pushed
 * model's decoder and its events, the decoder-driven sit alarm, teach mode, retraining, verdicts, the moved-phone watch,
 * the seated tilt and the background log. Rows go straight in as the motion thread's; the decoder's worker runs on
 * virtual time, one step a second.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SensorSeatTest {
    @get:Rule val folder = TemporaryFolder()

    private data class Event(val id: String, val level: EventLevel, val message: String, val kind: String?, val atMs: Long?, val text: UserText? = null)

    private class Events : EventRecorder {
        val all: MutableList<Event> = Collections.synchronizedList(ArrayList())

        override fun record(level: EventLevel, message: String, kind: String?, atMs: Long?): String =
            "e${all.size + 1}".also { all += Event(it, level, message, kind, atMs) }

        override fun record(level: EventLevel, text: UserText, kind: String?, atMs: Long?): String =
            "e${all.size + 1}".also { all += Event(it, level, text.english()!!, kind, atMs, text) }

        fun ofKind(kind: String) = all.filter { it.kind == kind }
    }

    /** The service's side: the clock (the rows' own), the alerts sent, the motion thread applying the decoder's period requests. */
    private inner class Harness(private val test: TestScope) {
        var nowMs = 0L
        val events = Events()
        val motion = MotionSentinel()
        val alerts: MutableList<String> = Collections.synchronizedList(ArrayList())
        private val worker = StandardTestDispatcher(test.testScheduler)
        val seat = SensorSeat(
            modelsDir = { folder.root }, events = events, motion = motion, seatedRows = SeatedRows(),
            scope = test.backgroundScope, sendSitAlert = { alerts += it.message() },
            elapsedMs = { nowMs }, wallMs = { WALL0 + nowMs }, io = worker, compute = worker
        )

        init {
            motion.isSitDecided = { seat.isDecoderInCharge }
        }

        /** One decoder step, then the motion thread's next sample. */
        fun step() {
            test.advanceTimeBy(SensorSeat.STEP_MS)
            test.runCurrent()
            motion.onAccelerometer(0.0, 0.0, 9.81, nowMs)
        }

        fun feed(rows: List<FeatureSample>) = rows.forEachIndexed { i, row ->
            nowMs = row.timeMs
            seat.onRow(row)
            if (i % 10 == 9) step()
        }

        /** [ms] without rows: the accelerometer paused, the clock going on. */
        fun idle(ms: Long) = repeat((ms / SensorSeat.STEP_MS).toInt()) {
            nowMs += SensorSeat.STEP_MS
            step()
        }

        fun seatNow(): String? = seat.command("seat", null)
    }

    private fun pushModel(position: SeatPosition? = null) =
        File(folder.root, SensorSeat.MODEL_FILE).writeText(SeatModelFile.encode(model, position = position))

    private fun file(name: String) = File(folder.root, name)

    @Test
    fun `the PC's commands load the pushed model and read or set the seat`() = runTest {
        val h = Harness(this)
        assertTrue(h.seat.command("model", "empty")!!.startsWith("error: no model at"))
        assertEquals("error: no model loaded", h.seatNow())
        pushModel()
        assertEquals(SensorSeat.SEAT_WORD_ERROR, h.seat.command("model", "sofa"))
        assertFalse(h.seat.isDecoderInCharge)
        val loaded = h.seat.command("model", "empty")!!
        assertTrue(loaded, loaded.startsWith("${SensorSeat.LOADED}: ") && loaded.endsWith("; seat empty; no recorded position, moves from here watched"))
        assertTrue(h.seat.isDecoderInCharge)
        assertEquals("seat empty", h.seatNow())
        assertEquals("seat unknown", h.seat.command("seat", "unknown"))
        assertFalse("the seat's state unknown: the fixed rules decide", h.seat.isDecoderInCharge)
        assertEquals("seat occupied", h.seat.command("seat", "OCCUPIED"))
        assertTrue(h.seat.isDecoderInCharge)
        assertEquals(SensorSeat.SEAT_WORD_ERROR, h.seat.command("seat", "sofa"))
        assertNull("not the seat's command", h.seat.command("start", null))
    }

    @Test
    fun `a restart loads the model left on the phone, the seat unknown, its position judging the seated tilt`() = runTest {
        pushModel(POSITION)
        val h = Harness(this)
        h.seat.start()
        runCurrent()
        assertEquals("seat unknown", h.seatNow())
        assertFalse(h.seat.isDecoderInCharge)
        assertEquals(POSITION, h.motion.seatedRest.position)
    }

    @Test
    fun `unload stops the decoder, deletes both models and lets a waiting fixed sit alarm`() = runTest {
        pushModel(POSITION)
        file(SeatRetraining.PREVIOUS_MODEL_FILE).writeText("the model before")
        val h = Harness(this)
        h.seat.command("model", "empty")
        runCurrent()
        assertEquals(POSITION, h.motion.seatedRest.position)
        h.seat.onFixedSit(1_000L, 2_000L, "jolt")
        assertTrue("the decoder decides it", h.alerts.isEmpty())
        assertEquals("model unloaded", h.seat.command("unload", null))
        assertEquals(listOf("Sit alert (checking): jolt; the seat decoder stopped judging the seat"), h.alerts)
        assertFalse(h.seat.isDecoderInCharge)
        assertFalse(file(SensorSeat.MODEL_FILE).exists())
        assertFalse(file(SeatRetraining.PREVIOUS_MODEL_FILE).exists())
        runCurrent()
        assertNull(h.motion.seatedRest.position)
        h.idle(3_000L)
        assertEquals("no decoder step after the unload", 1, h.alerts.size)
        assertEquals("error: no model loaded", h.seatNow())
    }

    @Test
    fun `a fixed sit the decoder does not settle alarms by the fixed rule after the wait and opens the sitting period`() = runTest {
        pushModel()
        val h = Harness(this)
        h.seat.command("model", "empty")
        h.nowMs = 10_000L
        h.seat.onFixedSit(9_000L, 10_000L, "jolt")
        h.idle(SEAT_ALARM_WAIT_MS - 1_000L)
        assertTrue(h.alerts.isEmpty())
        assertFalse(h.motion.isSeated)
        h.idle(2_000L)
        assertEquals(listOf("Sit alert (checking): jolt; the seat decoder did not settle it within ${SEAT_ALARM_WAIT_MS / 1000} s"), h.alerts)
        assertTrue(h.motion.isSeated)
    }

    @Test
    fun `an open teach page holds the sit alarm as a detail event, a closed one only for its tail`() = runTest {
        pushModel()
        val h = Harness(this)
        h.seat.command("model", "empty")
        h.nowMs = 10_000L
        h.seat.onTeachRequest(SeatTeachRequest(PLACEMENT))
        assertTrue(h.seat.isHoldingAlerts())
        h.seat.onFixedSit(9_000L, 10_000L, "jolt")
        h.idle(SEAT_ALARM_WAIT_MS + 1_000L)
        assertTrue(h.alerts.isEmpty())
        assertEquals(
            listOf("Seat teaching: sit alert not sent: jolt; the seat decoder did not settle it within ${SEAT_ALARM_WAIT_MS / 1000} s"),
            h.events.all.filter { it.level == EventLevel.DETAIL }.map { it.message }
        )
        h.seat.onTeachRequest(SeatTeachRequest(PLACEMENT, teaching = false))
        assertTrue(h.seat.isHoldingAlerts())
        h.nowMs += SeatTeach.CLOSE_TAIL_MS
        assertFalse(h.seat.isHoldingAlerts())
    }

    @Test
    fun `the decoder's sit alarms on a seat it knew empty, its spans become dated events a verdict turns into an example`() = runTest {
        pushModel()
        val h = Harness(this)
        h.seat.command("model", "empty")
        val take = DryRunTakes.session1.first()
        h.feed(padded(take.samples))

        val sit = h.events.ofKind(seatSpanKind(SIT)).single()
        val standUp = h.events.ofKind(seatSpanKind(STAND_UP)).single()
        assertTrue("dated at its start, on the wall clock", sit.atMs!! in WALL0 + take.samples.first().timeMs..WALL0 + take.samples.last().timeMs)
        assertTrue(sit.atMs < standUp.atMs!!)
        assertEquals(1, h.alerts.size)
        assertTrue(h.alerts.single(), h.alerts.single().startsWith("Sit alert (checking): seat decoder: sit "))
        assertFalse("the decoder's stand-up ended the sitting period", h.motion.isSeated)
        assertEquals("seat empty", h.seatNow())
        assertEquals(SIT, SeatSpanStore(file(SeatSpanStore.FILE_NAME)).find(sit.id)!!.label)
        val minute = h.seat.graphMinute(WALL0 + 2 * GRAPH_SAMPLE_INTERVAL_MS)!!
        assertEquals("the Graphs strip: the take's minute", 1 to 1, minute.sits to minute.standUps)

        val examples = SeatTeachStore(file(SeatTeachStore.FILE_NAME))
        h.seat.onVerdictRequest(SeatVerdictRequest.judge(sit.id, KNOCK))
        runCurrent()
        val verdict = h.events.all.last()
        assertEquals(SeatVerdict.kind(KNOCK, sit.id), verdict.kind)
        assertEquals(listOf(verdict.id), examples.all().map { it.first })
        h.seat.onVerdictRequest(SeatVerdictRequest.remove(verdict.id))
        runCurrent()
        assertEquals(SeatVerdict.removedKind(verdict.id), h.events.all.last().kind)
        assertTrue(examples.all().isEmpty())
    }

    @Test
    fun `a tapped movement settles into an example event dated at the tap and kept for the retrain`() = runTest {
        val h = Harness(this)
        val samples = padded(DryRunTakes.knockTake("K01", 601, listOf(1.5)).samples)
        val tapAt = samples.indexOfFirst { it.timeMs == 6_100L }
        h.feed(samples.take(tapAt + 1))
        h.seat.onTeachRequest(SeatTeachRequest.tap(PLACEMENT, KNOCK, tapMs = 1_000L, sentMs = 1_000L))
        assertTrue(h.events.ofKind(SeatTeach.kind(KNOCK)).isEmpty())
        h.feed(samples.drop(tapAt + 1))

        val taught = h.events.ofKind(SeatTeach.kind(KNOCK)).single()
        assertEquals(WALL0 + 6_100L, taught.atMs)
        assertTrue(taught.message, taught.message.startsWith("Taught: knock, movement "))
        assertEquals("O152: by key", UserTextKey.TAUGHT.name, taught.text?.key)
        val (id, wallMs, example) = SeatTeachStore(file(SeatTeachStore.FILE_NAME)).all().single()
        assertEquals(taught.id, id)
        assertEquals(WALL0 + 6_100L, wallMs)
        assertTrue(example.found)
    }

    @Test
    fun `a tapped state the decoder disagrees with sets its seat`() = runTest {
        pushModel()
        val h = Harness(this)
        h.seat.command("model", "empty")
        val samples = DryRunTakes.longEmptyTake("L01", 602).samples
        h.feed(samples.take(50))
        h.seat.onTeachRequest(SeatTeachRequest.tap(PLACEMENT, STILL_SEATED, tapMs = 1_000L, sentMs = 1_000L))
        h.nowMs = samples[50].timeMs
        h.seat.onRow(samples[50])
        runCurrent()
        val taught = h.events.ofKind(SeatTeach.kind(STILL_SEATED)).single()
        assertTrue(taught.message, taught.message.endsWith("; seat set occupied"))
        assertEquals("seat occupied", h.seatNow())
    }

    @Test
    fun `retrain, undo and clear from the teach page are answered as events, each model loaded with the seat kept`() = runTest {
        val takesDir = folder.newFolder(SeatRetraining.TAKES_DIR)
        DryRunTakes.session1.forEach { take ->
            takesDir.resolve("${take.name}.csv").writeText("# annotation=${take.annotation.joinToString(",")}\n" + FeatureBuffer.toCsv(take.samples, emptyMap()))
        }
        val store = SeatTeachStore(file(SeatTeachStore.FILE_NAME))
        (taught(DryRunTakes.knockTake("T01", 501, listOf(0.7, 1.8)), KNOCK) + taught(DryRunTakes.sitTake("T02", 502, 1.2, 0.9), SIT).take(1))
            .forEach { (id, example) -> store.add(id, WALL0, example) }
        pushModel(POSITION)
        val h = Harness(this)
        h.seat.command("model", "occupied")
        val before = file(SensorSeat.MODEL_FILE).readText()

        h.seat.onTeachRequest(SeatTeachRequest.command(PLACEMENT, SeatRetraining.RETRAIN))
        runCurrent()
        val retrained = h.events.ofKind(SeatRetraining.KIND).single().message
        assertTrue(retrained, retrained.startsWith("Retrained with 3 taught examples") && retrained.endsWith("; undo on the teach page"))
        assertEquals(before, file(SeatRetraining.PREVIOUS_MODEL_FILE).readText())
        assertEquals("seat occupied", h.seatNow())

        h.seat.onTeachRequest(SeatTeachRequest.command(PLACEMENT, SeatRetraining.UNDO))
        runCurrent()
        assertEquals(SeatModelCommands.UNDONE, h.events.ofKind(SeatRetraining.KIND).last().text)
        assertEquals(before, file(SensorSeat.MODEL_FILE).readText())
        assertEquals("seat occupied", h.seatNow())

        h.seat.onTeachRequest(SeatTeachRequest.command(PLACEMENT, SeatRetraining.CLEAR))
        runCurrent()
        assertEquals(SeatVerdict.clearedMessage(3), h.events.ofKind(SeatVerdict.CLEARED_KIND).single().text)
        assertTrue(store.all().isEmpty())
    }

    @Test
    fun `a phone moved off the recorded position pauses the decoder and tells the Monitors, a reload stays paused`() = runTest {
        pushModel(POSITION)
        val h = Harness(this)
        h.seat.command("model", "empty")
        h.feed(still(0L, 12, tilt = 0.5))
        assertTrue(h.seat.isDecoderInCharge)
        h.feed(still(12_000L, 12, tilt = 9.0))
        assertFalse(h.seat.isDecoderInCharge)
        assertTrue(h.seatNow()!!.endsWith("; phone moved, decoding paused: put it back or re-record the seat"))
        // ISSUE-DEC9.6-O223: a model reloaded at the same position keeps the watch, so no second report.
        h.seat.command("model", "empty")
        assertFalse(h.seat.isDecoderInCharge)
        h.feed(still(24_000L, 12, tilt = 0.5))
        assertEquals(
            listOf(SensorSeat.PHONE_MOVED_EVENT, SensorSeat.PHONE_BACK_EVENT),
            h.events.all.filter { it.message.startsWith("Sit learning: phone") }.map { it.text }
        )
        assertEquals(EventLevel.WARNING, h.events.all.first { it.text == SensorSeat.PHONE_MOVED_EVENT }.level)
    }

    @Test
    fun `the quiet end makes an occupied seat unknown and leaves an empty one`() = runTest {
        pushModel()
        val h = Harness(this)
        h.seat.command("model", "occupied")
        h.seat.onQuietEnd()
        assertEquals("seat unknown", h.seatNow())
        h.seat.command("seat", "empty")
        h.seat.onQuietEnd()
        assertEquals("seat empty", h.seatNow())
    }

    @Test
    fun `each wall minute of live rows is logged with the decoder's seat state`() = runTest {
        pushModel()
        val h = Harness(this)
        h.seat.command("model", "empty")
        h.feed(still(0L, 130, tilt = 0.5))
        val lines = file(BackgroundLog.FILE_NAME).readLines()
        assertEquals(2, lines.size)
        assertTrue(lines.first(), lines.first().contains("\"seat\":\"empty\""))
    }

    /** The take, then its last 2 s again five times: the decoder settles what lies [LiveSeatDecoder.lagMs] behind. */
    private fun padded(samples: List<FeatureSample>): List<FeatureSample> {
        val tail = samples.takeLast(20)
        return samples + (1..5).flatMap { round ->
            tail.mapIndexed { i, s -> s.copy(timeMs = samples.last().timeMs + (round - 1) * 2_000L + (i + 1) * 100L) }
        }
    }

    /** An empty seat's rows for [seconds] from [fromMs], the phone resting at [tilt] degrees from the recorded position. */
    private fun still(fromMs: Long, seconds: Int, tilt: Double): List<FeatureSample> {
        val random = Random(fromMs)
        return (0 until seconds * 10).map { i ->
            val e = 0.02 + 0.005 * random.nextDouble()
            FeatureSample(fromMs + i * 100L, 0.0, e, e, e, e, tilt + 0.05 * random.nextDouble(), null)
        }
    }

    /** Each movement in [take] taught as [label], as [SeatTeacher] keeps it (the same as SeatRetrainingTest's). */
    private fun taught(take: MotionRecording, label: MotionLabel): List<Pair<String, TaughtExample>> {
        val samples = take.samples
        val contextMs = MotionRowFeatures.SETTLE_ROWS * MotionRowFeatures.PERIOD_MS
        return MotionSegmenter.split(samples).filter { it.active }.mapIndexed { i, seg ->
            val startMs = samples[seg.startRow].timeMs
            val endMs = samples[seg.endRow - 1].timeMs + MotionRowFeatures.PERIOD_MS
            val rows = samples.filter { it.timeMs >= startMs - contextMs && it.timeMs < endMs + contextMs }
            "${take.name}-$i" to TaughtExample(PLACEMENT, label, startMs, startMs, endMs, true, null, rows)
        }
    }

    private companion object {
        const val PLACEMENT = 1L
        val POSITION = SeatPosition(doubleArrayOf(0.0, 0.0, 1.0), 4.0)
        /** A wall minute's start near now, so the background log keeps its lines. */
        val WALL0 = System.currentTimeMillis() / BackgroundCollector.MINUTE_MS * BackgroundCollector.MINUTE_MS
        val model: SeatModel by lazy { SequenceTrainer.train(DryRunTakes.session1).model }
    }
}
