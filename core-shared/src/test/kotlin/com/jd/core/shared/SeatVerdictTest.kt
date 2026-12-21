package com.jd.core.shared

import com.jd.core.shared.MotionLabel.EMPTY
import com.jd.core.shared.MotionLabel.KNOCK
import com.jd.core.shared.MotionLabel.OBJECT_ON
import com.jd.core.shared.MotionLabel.SHIFT
import com.jd.core.shared.MotionLabel.SIT
import com.jd.core.shared.MotionLabel.STAND_UP
import com.jd.core.shared.MotionLabel.STILL_SEATED
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * ISSUE-DEC1.6-O188, Dec9.3: a span event corrected or confirmed on the Monitor becomes an example for the next
 * retrain, the newest correction puts the live seat state right, and a wrong example (taught or judged) is removed.
 */
class SeatVerdictTest {
    private val directory: File = Files.createTempDirectory("seat-verdict").toFile()
    private val rows = HardDryRunTakes.session1.first().samples.take(50)
    private val hardModel by lazy { SequenceTrainer.train(HardDryRunTakes.session1 + HardDryRunTakes.session2).model }

    private val spans = SeatSpanStore(File(directory, SeatSpanStore.FILE_NAME), clock = { 100_000L })
    private val examples = SeatTeachStore(File(directory, SeatTeachStore.FILE_NAME))
    private val answers = ArrayList<Pair<String, String>>()
    private val handler = SeatVerdictHandler(spans, examples, record = { text, kind ->
        answers += text.english()!! to kind
        "A${answers.size}"
    }, clockText = { "t$it" })

    @Test
    fun `a verdict names its span and label, a removal its example, and both read back`() {
        assertEquals(SeatVerdictRequest("S1", "KNOCK"), SeatVerdictRequest.judge("S1", KNOCK))
        assertEquals(SeatVerdictRequest("A1", remove = true), SeatVerdictRequest.remove("A1"))
        assertNull("a newer Monitor's label", SeatVerdictRequest("S1", "WAVE").motionLabel())

        val used = answer(SeatVerdict.kind(KNOCK, "Sabc-12"))
        assertEquals(SeatVerdictAnswer("Sabc-12", KNOCK), used.seatVerdictAnswer())
        assertTrue(used.isSeatExample())
        val unused = answer(SeatVerdict.kind(null, "Sabc-12"))
        assertEquals(SeatVerdictAnswer("Sabc-12", null), unused.seatVerdictAnswer())
        assertFalse(unused.isSeatExample())
        assertEquals("A7", answer(SeatVerdict.removedKind("A7")).removedSeatExampleId())
        assertTrue(answer(SeatTeach.kind(SIT)).isSeatExample())

        listOf(null, "SEAT_VERDICT:", "SEAT_VERDICT:KNOCK", "SEAT_VERDICT:KNOCK:", "SEAT_VERDICT::S1", seatSpanKind(SIT)).forEach {
            assertNull(it, answer(it).seatVerdictAnswer())
        }
        assertNull(answer("SEAT_REMOVED:").removedSeatExampleId())
        assertFalse(answer(seatSpanKind(SIT)).isSeatExample())
    }

    @Test
    fun `the right label's state, else the state before the span`() {
        assertEquals("a sit that was a knock leaves the seat empty", false, SeatVerdict.stateAfter(span("S", SIT, true), KNOCK))
        assertEquals("a confirmed sit", true, SeatVerdict.stateAfter(span("S", SIT, true), SIT))
        assertEquals("a knock that was a sit", true, SeatVerdict.stateAfter(span("S", KNOCK, false), SIT))
        assertEquals("a stand-up that was a shift", true, SeatVerdict.stateAfter(span("S", STAND_UP, false), SHIFT))
        assertEquals("an empty seat that was someone still", true, SeatVerdict.stateAfter(span("S", EMPTY, false), STILL_SEATED))
        assertEquals("a knock that was a bag, the seat unknown", null, SeatVerdict.stateAfter(span("S", KNOCK, null), OBJECT_ON))
    }

    @Test
    fun `only a later sit, stand-up or taught state makes a correction too old for the live state`() {
        val judged = span("S2", SIT, true, wallMs = 50_000L)
        val earlier = span("S1", STAND_UP, false, wallMs = 40_000L)
        assertTrue(SeatVerdict.isNewestSeatChange(judged, listOf(earlier, judged, span("S3", KNOCK, true, wallMs = 60_000L)), emptyList()))
        assertFalse(SeatVerdict.isNewestSeatChange(judged, listOf(judged, span("S3", STAND_UP, false, wallMs = 60_000L)), emptyList()))
        assertTrue(SeatVerdict.isNewestSeatChange(judged, listOf(judged), listOf(60_000L to taught(KNOCK), 40_000L to taught(EMPTY))))
        assertFalse(SeatVerdict.isNewestSeatChange(judged, listOf(judged), listOf(60_000L to taught(STILL_SEATED))))
    }

    @Test
    fun `a corrected span is kept as an example of the right label with its rows`() {
        spans.add(span("S1", SIT, true, wallMs = 90_000L))
        val message = handler.answer(SeatVerdictRequest.judge("S1", KNOCK), decoder = null)
        assertEquals("Corrected: sit at t90000 to knock; an example for the next retrain", message)
        assertEquals(listOf(message to SeatVerdict.kind(KNOCK, "S1")), answers)
        val (id, wallMs, example) = examples.all().single()
        assertEquals("A1", id)
        assertEquals(90_000L, wallMs)
        assertEquals(KNOCK, example.label)
        assertEquals(SIT, example.decoderLabel)
        assertEquals(SeatVerdict.NO_PLACEMENT, example.placementId)
        assertEquals(5_000L to 7_000L, example.startMs to example.endMs)
        assertEquals(rows.map { it.timeMs }, example.rows.map { it.timeMs })
        assertNotNull("a retrain takes it", SeatRetraining.asTake(id, example))
    }

    @Test
    fun `a confirmed span is an example of its own label`() {
        spans.add(span("S1", STAND_UP, false, wallMs = 90_000L))
        assertEquals("Confirmed: stand up at t90000; an example for the next retrain", handler.answer(SeatVerdictRequest.judge("S1", STAND_UP), null))
        assertEquals(STAND_UP, examples.all().single().third.label)
    }

    @Test
    fun `a second verdict on the same span replaces the first example`() {
        spans.add(span("S1", SIT, true))
        spans.add(span("S2", KNOCK, false))
        handler.answer(SeatVerdictRequest.judge("S1", KNOCK), null)
        handler.answer(SeatVerdictRequest.judge("S2", KNOCK), null)
        handler.answer(SeatVerdictRequest.judge("S1", OBJECT_ON), null)
        assertEquals(listOf("A2" to KNOCK, "A3" to OBJECT_ON), examples.all().map { it.first to it.third.label })
        assertEquals(listOf("A2", "A3"), SeatTeachStore(File(directory, SeatTeachStore.FILE_NAME)).all().map { it.first })
    }

    @Test
    fun `a span no longer kept or an unknown label is answered as not used and keeps nothing`() {
        assertEquals(SeatVerdict.NOT_KEPT.english(), handler.answer(SeatVerdictRequest.judge("S9", KNOCK), null))
        spans.add(span("S1", SIT, true))
        assertTrue(handler.answer(SeatVerdictRequest("S1", "WAVE"), null).startsWith("Verdict not used"))
        assertEquals(listOf(SeatVerdict.kind(null, "S9"), SeatVerdict.kind(null, "S1")), answers.map { it.second })
        assertTrue(examples.all().isEmpty())
    }

    @Test
    fun `a taught or judged example is removed once`() {
        examples.add("T1", 80_000L, taught(SIT))
        spans.add(span("S1", SIT, true))
        handler.answer(SeatVerdictRequest.judge("S1", KNOCK), null)
        assertEquals("Example removed: sit at t80000; the next retrain leaves it out", handler.answer(SeatVerdictRequest.remove("T1"), null))
        assertEquals(listOf("A1"), examples.all().map { it.first })
        assertEquals(SeatVerdict.NOTHING_REMOVED.english(), handler.answer(SeatVerdictRequest.remove("T1"), null))
        handler.answer(SeatVerdictRequest.remove("A1"), null)
        assertTrue(examples.all().isEmpty())
        assertEquals(listOf("SEAT_REMOVED:T1", "SEAT_REMOVED:T1", "SEAT_REMOVED:A1"), answers.drop(1).map { it.second })
    }

    /** A false sit leaves the decoder sure the seat is occupied, so a real sit cannot be found until it is corrected. */
    @Test
    fun `the newest correction puts the live seat state right`() {
        val decoder = LiveSeatDecoder(hardModel, startOccupied = true)
        spans.add(span("S1", SIT, true, wallMs = 90_000L, run = decoder.run))
        val message = handler.answer(SeatVerdictRequest.judge("S1", KNOCK), decoder)
        assertTrue(message, message.endsWith("; seat set empty"))
        assertEquals(false, decoder.occupied)
        // Confirming it again changes nothing more.
        assertFalse(handler.answer(SeatVerdictRequest.judge("S1", KNOCK), decoder).contains("seat set"))
    }

    @Test
    fun `an older correction or a span of an earlier decoder run leaves the live state alone`() {
        val decoder = LiveSeatDecoder(hardModel, startOccupied = true)
        spans.add(span("S1", SIT, true, wallMs = 80_000L, run = decoder.run))
        spans.add(span("S2", STAND_UP, false, wallMs = 85_000L, run = decoder.run))
        spans.add(span("S3", SIT, true, wallMs = 90_000L, run = decoder.run))
        assertFalse(handler.answer(SeatVerdictRequest.judge("S1", KNOCK), decoder).contains("seat set"))
        assertEquals(true, decoder.occupied)
        // A Sensor restart (a new decoder, its state unknown): the span is not this run's, the seat may have changed since.
        val restarted = LiveSeatDecoder(hardModel, startOccupied = null)
        assertFalse(handler.answer(SeatVerdictRequest.judge("S3", KNOCK), restarted).contains("seat set"))
        assertNull(restarted.occupied)
    }

    /** ISSUE-DEC1.6-O188, Dec9.6 bug 4: the state unknown since before the span, as a fresh decoder's, is corrected. */
    @Test
    fun `an unknown state held since before the span is corrected`() {
        val unknown = LiveSeatDecoder(hardModel, startOccupied = null)
        spans.add(span("S1", KNOCK, null, wallMs = 90_000L, run = unknown.run))
        assertTrue(handler.answer(SeatVerdictRequest.judge("S1", SIT), unknown).endsWith("; seat set occupied"))
        assertEquals(true, unknown.occupied)
    }

    /** ISSUE-DEC1.6-O188, Dec9.6 bug 4: a pause (phone moved and back) or a PC-set state after the span ends its run. */
    @Test
    fun `a pause or a state set after the span leaves the live state alone`() {
        val resumed = LiveSeatDecoder(hardModel, startOccupied = true)
        val run = resumed.run
        resumed.pause(); resumed.resume()
        assertNull(resumed.correct(false, run, 7_000L))
        val set = LiveSeatDecoder(hardModel, startOccupied = true)
        val before = set.run
        set.setOccupied(true)
        assertNull(set.correct(false, before, 7_000L))
        assertEquals(true, set.occupied)
    }

    /** ISSUE-DEC1.6-O188, Dec9.6 bug 4: what the decoder learned after the span (a sit, a stand-up, a quiet span that told it) wins. */
    @Test
    fun `a state the decoder learned after the span is not overridden`() {
        val decoder = LiveSeatDecoder(hardModel, startOccupied = null)
        val reported = stream(decoder, HardDryRunTakes.session1.first().samples).filter { it.label != null }
        val first = reported.first()
        val lastChange = reported.last { it.label == SIT || it.label == STAND_UP }
        assertTrue("spans after the first", reported.size > 1)
        val state = decoder.occupied!!
        assertNull("newer evidence", decoder.correct(!state, first.decoderRun, first.endMs))
        assertEquals(state, decoder.occupied)
        assertEquals("the newest seat change itself", !state, decoder.correct(!state, lastChange.decoderRun, lastChange.endMs))
        // A taught label after it, even one agreeing with the decoder, is newer still.
        decoder.teach(if (state) STILL_SEATED else EMPTY, lastChange.endMs + 1_000L)
        assertNull(decoder.correct(state, lastChange.decoderRun, lastChange.endMs))
    }

    @Test
    fun `a correction holds in the decoder from the last settled span and decoding goes on from it`() {
        val decoder = LiveSeatDecoder(hardModel, startOccupied = true)
        assertNull("agrees", decoder.correct(true, decoder.run, 0L))
        assertEquals(false, decoder.correct(false, decoder.run, 0L))
        assertEquals(false, decoder.occupied)
        val reported = stream(decoder, HardDryRunTakes.session1.first().samples)
        assertEquals(listOf(SIT, STAND_UP), RecordingEvaluation.seatChanges(reported.mapNotNull { it.label }))

        val paused = LiveSeatDecoder(hardModel, startOccupied = true).apply { pause() }
        assertNull(paused.correct(false, paused.run, 0L))
        assertNull("another run's span", LiveSeatDecoder(hardModel, startOccupied = null).correct(false, 0L, 0L))
    }

    @Test
    fun `the Monitor reads each span's newest verdict and which examples are still kept`() {
        val taughtSit = answer(SeatTeach.kind(SIT), id = "T1", atMs = 1L)
        val first = answer(SeatVerdict.kind(KNOCK, "S1"), id = "A1", atMs = 2L)
        val second = answer(SeatVerdict.kind(OBJECT_ON, "S1"), id = "A2", atMs = 3L)
        val notUsed = answer(SeatVerdict.kind(null, "S1"), id = "A3", atMs = 4L)
        val other = answer(SeatVerdict.kind(SIT, "S2"), id = "A4", atMs = 5L)
        val removal = answer(SeatVerdict.removedKind("A4"), id = "A5", atMs = 6L)
        val feedback = SeatFeedback(listOf(notUsed, second, first, taughtSit, other, removal))

        assertEquals(notUsed, feedback.verdictOn("S1"))
        assertEquals(other, feedback.verdictOn("S2"))
        assertNull(feedback.verdictOn("S3"))
        assertTrue(feedback.isKept(taughtSit))
        assertFalse("replaced by the later verdict", feedback.isKept(first))
        assertTrue("a verdict not used replaces nothing", feedback.isKept(second))
        assertFalse(feedback.isKept(notUsed))
        assertFalse("removed", feedback.isKept(other))
        assertTrue(feedback.isRemoved("A4"))
        assertFalse(feedback.isRemoved("T1"))
    }

    @Test
    fun `a clearing ends every example answered before it, not those after (O221)`() {
        val before = answer(SeatTeach.kind(SIT), id = "T1", atMs = 1L)
        val verdict = answer(SeatVerdict.kind(KNOCK, "S1"), id = "A1", atMs = 2L)
        val cleared = answer(SeatVerdict.CLEARED_KIND, id = "C1", atMs = 3L)
        val after = answer(SeatTeach.kind(SIT), id = "T2", atMs = 4L)
        val feedback = SeatFeedback(listOf(after, cleared, verdict, before))
        assertTrue(cleared.isSeatExamplesCleared())
        assertTrue(feedback.isCleared(before))
        assertFalse(feedback.isKept(before))
        assertFalse(feedback.isKept(verdict))
        assertFalse(feedback.isCleared(after))
        assertTrue(feedback.isKept(after))
        assertFalse("the clearing itself keeps no example", feedback.isCleared(cleared))
    }

    /** O220: an example the full store drops is answered as removed, so the Monitor no longer shows it kept. */
    @Test
    fun `an example dropped by the full store is answered as removed`() {
        val oneLine = File(directory, "one.jsonl").also { SeatTeachStore(it).add("T0", 1L, taught(SIT)) }.length()
        val small = SeatTeachStore(File(directory, "small.jsonl"), maxBytes = oneLine * 5 / 2)
        val smallHandler = SeatVerdictHandler(spans, small, record = { text, kind ->
            answers += text.english()!! to kind
            "A${answers.size}"
        }, clockText = { "t$it" })
        assertTrue(small.add("T1", 80_000L, taught(SIT)).isEmpty())
        spans.add(span("S1", SIT, true))
        spans.add(span("S2", KNOCK, false))
        smallHandler.answer(SeatVerdictRequest.judge("S1", KNOCK), null)
        smallHandler.answer(SeatVerdictRequest.judge("S2", KNOCK), null)
        assertEquals(listOf("A1", "A2"), small.all().map { it.first })
        assertEquals("Example dropped: sit at t80000; the oldest go when the store is full" to SeatVerdict.removedKind("T1"), answers.last())
        val taughtAnswer = answer(SeatTeach.kind(SIT), id = "T1")
        val feedback = SeatFeedback(listOf(taughtAnswer, answer(answers.last().second, id = "A3", atMs = 2L)))
        assertFalse(feedback.isKept(taughtAnswer))
    }

    @Test
    fun `a teach store line from before Dec9_3 still reads`() {
        val file = File(directory, "old.jsonl")
        file.writeText(
            "{\"id\":\"T1\",\"wallMs\":80000,\"placementId\":7,\"label\":\"SIT\",\"tapMs\":5000,\"startMs\":5000,\"endMs\":7000," +
                "\"found\":true,\"rows\":${kotlinx.serialization.json.JsonPrimitive(FeatureBuffer.toCsv(rows, emptyMap()))}}\n"
        )
        assertEquals(listOf("T1" to SIT), SeatTeachStore(file).all().map { it.first to it.third.label })
        SeatTeachStore(file).add("T2", 90_000L, taught(KNOCK), spanEventId = "S1")
        assertEquals(listOf("T1", "T2"), SeatTeachStore(file).all().map { it.first })
    }

    private fun span(id: String, label: MotionLabel, occupiedAfter: Boolean?, wallMs: Long = 90_000L, run: Long = 0L) =
        StoredSeatSpan(id, wallMs, label, 5_000L, 7_000L, 1.25, occupiedAfter, rows, run)

    private fun taught(label: MotionLabel) = TaughtExample(7L, label, 5_000L, 5_000L, 7_000L, true, null, rows)

    private fun answer(kind: String?, id: String = "E", atMs: Long = 1L) =
        EventEntry(id, atMs, EventSource.SENSOR, EventLevel.INFO, "m", kind = kind)

    /** The handler's answer in English. */
    private fun SeatVerdictHandler.answer(request: SeatVerdictRequest, decoder: LiveSeatDecoder?): String =
        handle(request, decoder).english()!!

    /** Rows fed one by one with a step each second, then 10 s of the take's calm so its end settles. */
    private fun stream(decoder: LiveSeatDecoder, samples: List<FeatureSample>): List<LiveSpan> {
        val tail = samples.takeLast(20)
        val padded = samples + (1..5).flatMap { round ->
            tail.mapIndexed { i, s -> s.copy(timeMs = samples.last().timeMs + (round - 1) * 2_000L + (i + 1) * 100L) }
        }
        val reported = ArrayList<LiveSpan>()
        padded.forEachIndexed { i, s ->
            decoder.onRow(s)
            if (i % 10 == 9) reported += decoder.step()
        }
        return reported
    }
}
