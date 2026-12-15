package com.jd.core.shared

import com.jd.core.shared.MotionLabel.SIT
import com.jd.core.shared.MotionLabel.STAND_UP
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** ISSUE-DEC1.6-O188: the seat's models as a file, and the live decoder on rows arriving one by one. */
class LiveSeatDecoderTest {
    private val hardTakes = HardDryRunTakes.session1 + HardDryRunTakes.session2
    private val hardModel by lazy { SequenceTrainer.train(hardTakes).model }

    @Test
    fun `a model read back from its file decodes the same`() {
        val model = SequenceTrainer.train(DryRunTakes.session1).model
        val back = SeatModelFile.decode(SeatModelFile.encode(model))
        assertEquals(model.labels.keys, back.labels.keys)
        DryRunTakes.session1.forEach { take ->
            val start = SeatOccupancy.before(take.annotation.first())
            assertEquals(take.name, model.decode(take.samples, start), back.decode(take.samples, start))
        }
    }

    /** The lean is off by default; when learned, its axis travels in the file and the model decodes the same. */
    @Test
    fun `a learned lean axis travels in the file`() {
        assertNull(SequenceTrainer.train(DryRunTakes.session1).model.leanAxis)
        val model = SequenceTrainer.train(DryRunTakes.session1, learnLean = true).model
        val axis = model.leanAxis!!
        val back = SeatModelFile.decode(SeatModelFile.encode(model))
        assertEquals(axis.x, back.leanAxis!!.x, 1e-12)
        assertEquals(axis.z, back.leanAxis.z, 1e-12)
        DryRunTakes.session1.forEach { take ->
            val start = SeatOccupancy.before(take.annotation.first())
            assertEquals(take.name, model.decode(take.samples, start), back.decode(take.samples, start))
        }
    }

    @Test
    fun `a model file of another version, label or size is refused`() {
        val text = SeatModelFile.encode(SequenceTrainer.train(DryRunTakes.session1).model)
        for (version in listOf(SeatModelFile.OLDEST_VERSION - 1, SeatModelFile.VERSION + 1)) {
            assertThrows(IllegalArgumentException::class.java) { SeatModelFile.decode(text.replace("\"version\": ${SeatModelFile.VERSION}", "\"version\": $version")) }
        }
        assertThrows(IllegalArgumentException::class.java) { SeatModelFile.decode(text.replaceFirst("\"floorSpread\": [", "\"floorSpread\": [ 1.0,")) }
        assertThrows(IllegalArgumentException::class.java) { SeatModelFile.decode(text.replace("\"SIT\"", "\"SITS\"")) }
        assertThrows(IllegalArgumentException::class.java) { SeatModelFile.decode(text.replaceFirst("\"median\": [", "\"median\": [ 1.0,")) }
        assertThrows(IllegalArgumentException::class.java) { SeatModelFile.decode("{}") }
    }

    /** ISSUE-DEC9.7-O227: the file carries the takes' calm; a model without one still loads and decodes live. */
    @Test
    fun `the takes' calm travels in the file and a model without one still loads`() {
        val model = SequenceTrainer.train(DryRunTakes.session1).model
        val calm = model.calm!!
        val back = SeatModelFile.decode(SeatModelFile.encode(model)).calm!!
        assertEquals(calm.calm.level.toList(), back.calm.level.toList())
        assertEquals(calm.floor.spread.toList(), back.floor.spread.toList())
        val noCalm = SeatModelFile.encode(SeatModel(model.scale, model.background, model.labels))
        assertFalse(noCalm.contains("calm"))
        val old = SeatModelFile.decode(noCalm)
        assertNull(old.calm)
        val decoder = LiveSeatDecoder(old, startOccupied = null)
        assertNull("the window's own calm until a quiet span", decoder.calm.reference())
        val take = DryRunTakes.session1.first()
        assertEquals(RecordingEvaluation.seatChanges(take.annotation), RecordingEvaluation.seatChanges(stream(decoder, take.samples).mapNotNull { it.label }))
    }

    /** ISSUE-DEC9.7-O227: the decoder's empty and still-seated spans move the seat's calm from the takes'. */
    @Test
    fun `the live calm learns from the quiet spans`() {
        val decoder = LiveSeatDecoder(hardModel, startOccupied = false)
        val start = hardModel.calm!!.calm
        assertEquals(start, decoder.calm.reference())
        stream(decoder, HardDryRunTakes.session1.first().samples)
        val now = decoder.calm.reference()!!
        assertTrue(now !== start)
        val floor = hardModel.calm!!.floor
        for (i in 0 until SeatCalm.SIZE) assertTrue(now.spread[i] >= floor.spread[i] && now.level[i] >= floor.level[i])
    }

    /**
     * All the hard takes one after the other, over 14 minutes, the long seated take last: the 1 min window slides
     * and the seat's state is carried across it. Every sit and stand-up is reported once, in order, none extra.
     */
    @Test
    fun `live rows of the hard takes keep every seat change, each once`() {
        val ordered = hardTakes.filter { it.name != "HL01" } + hardTakes.single { it.name == "HL01" }
        val decoder = LiveSeatDecoder(hardModel, startOccupied = false)
        val reported = stream(decoder, join(ordered))
        val expected = ordered.flatMap { RecordingEvaluation.seatChanges(it.annotation) }
        assertEquals(expected, reported.mapNotNull { it.label }.filter { it == SIT || it == STAND_UP })
        assertEquals(true, decoder.occupied)
        assertStateFollowsLabels("hard takes", reported)
        reported.zipWithNext().forEach { (a, b) -> assertTrue("$a then $b", b.startMs >= a.startMs && b.endMs > a.endMs) }
    }

    @Test
    fun `an unknown start state is learned from the labels`() {
        val take = HardDryRunTakes.session1.first()
        val decoder = LiveSeatDecoder(hardModel, startOccupied = null)
        assertNull(decoder.occupied)
        val reported = stream(decoder, take.samples)
        assertEquals(listOf(SIT, STAND_UP), RecordingEvaluation.seatChanges(reported.mapNotNull { it.label }))
        assertEquals(false, decoder.occupied)
        assertEquals(true, reported.single { it.label == SIT }.occupiedAfter)
    }

    @Test
    fun `a state set from outside drops the rows before it`() {
        val take = HardDryRunTakes.session1.first()
        val decoder = LiveSeatDecoder(hardModel, startOccupied = false)
        take.samples.take(200).forEach(decoder::onRow)
        decoder.setOccupied(true)
        assertNull(decoder.newestRowMs)
        assertEquals(emptyList<LiveSpan>(), decoder.step())
        assertEquals(true, decoder.occupied)
    }

    @Test
    fun `a taught state is taken only when the decoder disagrees`() {
        val decoder = LiveSeatDecoder(hardModel, startOccupied = false)
        assertEquals(true, decoder.teach(SIT, 1_000L))
        assertEquals(true, decoder.occupied)
        assertNull("agrees", decoder.teach(SIT, 2_000L))
        assertNull("a knock implies no state", decoder.teach(MotionLabel.KNOCK, 2_000L))
        assertEquals(false, decoder.teach(MotionLabel.EMPTY, 3_000L))
        assertEquals(false, decoder.occupied)
        assertTrue(decoder.pause())
        assertNull("paused", decoder.teach(SIT, 4_000L))
    }

    /** A sit the decoder has not reported yet is taught: decoding restarts after it, so only the stand-up is reported. */
    @Test
    fun `after a taught sit nothing before it is reported and the stand-up still is`() {
        val take = HardDryRunTakes.session1.first()
        val sit = hardModel.align(take.samples, take.annotation)!!.first { it.label == SIT }
        val sitEndMs = take.samples[sit.endRow].timeMs
        val decoder = LiveSeatDecoder(hardModel, startOccupied = false)
        val (before, after) = take.samples.partition { it.timeMs < sitEndMs }
        before.forEach(decoder::onRow)
        assertEquals(true, decoder.teach(SIT, sitEndMs))
        val reported = decoder.step() + stream(decoder, after)
        assertTrue(reported.all { it.endMs > sitEndMs })
        assertEquals(listOf(STAND_UP), RecordingEvaluation.seatChanges(reported.mapNotNull { it.label }))
        assertEquals(false, decoder.occupied)
    }

    @Test
    fun `a paused decoder forgets the state and ignores rows`() {
        val take = HardDryRunTakes.session1.first()
        val decoder = LiveSeatDecoder(hardModel, startOccupied = true)
        take.samples.take(200).forEach(decoder::onRow)
        assertTrue(decoder.pause())
        assertFalse(decoder.pause())
        assertTrue(decoder.paused)
        assertNull(decoder.occupied)
        assertNull(decoder.newestRowMs)
        assertEquals(emptyList<LiveSpan>(), stream(decoder, take.samples))
        assertNull(decoder.newestRowMs)
        assertNull(decoder.occupied)
    }

    @Test
    fun `a resumed decoder starts unknown and learns the state from the labels`() {
        val take = HardDryRunTakes.session1.first()
        val decoder = LiveSeatDecoder(hardModel, startOccupied = true)
        decoder.pause()
        assertTrue(decoder.resume())
        assertFalse(decoder.resume())
        assertFalse(decoder.paused)
        assertNull(decoder.occupied)
        val reported = stream(decoder, take.samples)
        assertEquals(listOf(SIT, STAND_UP), RecordingEvaluation.seatChanges(reported.mapNotNull { it.label }))
        assertEquals(false, decoder.occupied)
    }

    @Test
    fun `a state set while paused holds from the resume`() {
        val decoder = LiveSeatDecoder(hardModel, startOccupied = null)
        decoder.pause()
        decoder.setOccupied(false)
        assertTrue(decoder.paused)
        assertNull(decoder.occupied)
        decoder.resume()
        assertEquals(false, decoder.occupied)
    }

    @Test
    fun `nothing is reported within the lag`() {
        val decoder = LiveSeatDecoder(hardModel, startOccupied = false, lagMs = 5_000)
        HardDryRunTakes.session1.first().samples.take(45).forEach(decoder::onRow)
        assertEquals(emptyList<LiveSpan>(), decoder.step())
    }

    @Test
    fun `the feature buffer hands each new row on`() {
        val got = ArrayList<FeatureSample>()
        val buffer = FeatureBuffer(capacity = 1, periodMs = 100) { got += it }
        var t = 0L
        while (t < 1_010) { buffer.onAccelerometer(0.0, 0.0, 9.8, doubleArrayOf(0.0, 0.0, 9.8), t); t += 10 }
        assertEquals((0L..900L step 100).toList(), got.map { it.timeMs })
        assertFalse(got.any { abs(it.energy) > 1e-9 })
    }

    /** ISSUE-DEC1.6-O188: the sit alarm's early confirmation and its judge read these. */
    @Test
    fun `the unsettled spans show a sit before it settles, and each span carries the state before it`() {
        val decoder = LiveSeatDecoder(hardModel, startOccupied = false)
        var firstSeenMs: Long? = null
        var settledAtMs: Long? = null
        val reported = stream(decoder, HardDryRunTakes.session1.first().samples) { nowMs, spans ->
            if (firstSeenMs == null && decoder.provisional.any { it.label == SIT }) firstSeenMs = nowMs
            if (settledAtMs == null && spans.any { it.label == SIT }) settledAtMs = nowMs
        }
        val seen = firstSeenMs
        val settled = settledAtMs
        assertTrue("seen $seen, settled $settled", seen != null && settled != null && seen < settled)
        assertEquals(false, reported.first { it.label == SIT }.carriedBefore)
        assertEquals(true, reported.first { it.label == STAND_UP }.carriedBefore)
        assertTrue(decoder.provisional.isNotEmpty())
        decoder.pause()
        assertEquals(emptyList<ProvisionalSpan>(), decoder.provisional)
    }

    /**
     * The A15's chair takes in RECORDINGS/ one after the other through the live decoder, from each start state: the
     * seat's state changes only by a reported sit or stand-up (never by a quiet label of the other state, from a
     * re-decoding of rows already reported), and no label fitting its rows worse than the background is reported.
     */
    @Test
    fun `on the real chair takes the state changes only by a reported sit or stand-up`() {
        val takes = RecordingEvaluation.load(java.io.File("../RECORDINGS")).filter { it.header["model"] == "SM-A155F" }
        org.junit.Assume.assumeTrue("no A15 takes in RECORDINGS/", takes.size >= 2)
        val model = SequenceTrainer.train(takes).model
        val rows = join(takes + takes)
        for (start in listOf(false, true, null)) {
            val decoder = LiveSeatDecoder(model, startOccupied = start)
            val reported = stream(decoder, rows) { _, _ ->
                decoder.provisional.forEach { assertTrue("$it", it.label == null || it.label in model.labels) }
            }
            assertTrue(reported.any { it.label == SIT })
            assertStateFollowsLabels("start $start", reported)
        }
    }

    /**
     * The A15's live rows of 2026-12-14 (21 min of free sitting, fidgeting, standing and knocking on the chair, kept by
     * the Sensor's span store) with a model of the takes it ran (A01 to A07, C01 to C05), trained with the present
     * features: weak, untrained movements make the sliding window's decodings disagree about rows already reported.
     * The state still changes only by a reported sit or stand-up.
     */
    @Test
    fun `on the live chair rows the state changes only by a reported sit or stand-up`() {
        val dir = java.io.File("../RECORDINGS/live")
        val spans = java.io.File(dir, "chair_2026-12-14_spans.jsonl")
        org.junit.Assume.assumeTrue("no live rows in RECORDINGS/live", spans.isFile)
        val names = (1..7).map { "A0$it" } + (1..5).map { "C0$it" }
        val takes = RecordingEvaluation.load(java.io.File("../RECORDINGS")).filter { it.name in names }
        assertEquals(names.size, takes.size)
        val model = SequenceTrainer.train(takes).model
        val rows = SeatSpanStore(spans, { 0L }, Long.MAX_VALUE).all().flatMap { it.rows }.distinctBy { it.timeMs }.sortedBy { it.timeMs }
        assertTrue(rows.size > 10_000)
        for (start in listOf(false, true, null)) {
            val reported = stream(LiveSeatDecoder(model, startOccupied = start), rows)
            assertTrue(reported.any { it.label == SIT } && reported.any { it.label == STAND_UP })
            assertStateFollowsLabels("start $start", reported)
        }
    }

    /** Each span's label agrees with the state it was carried into, and a reported label fits better than the background. */
    private fun assertStateFollowsLabels(what: String, reported: List<LiveSpan>) {
        reported.forEach { s ->
            val label = s.label ?: return@forEach
            assertTrue("$what: ${s.describe(s.endMs)}", s.meanLogRatio > 0)
            val carried = s.carriedBefore ?: return@forEach
            SeatOccupancy.before(label)?.let { assertEquals("$what: ${s.describe(s.endMs)}", it, carried) }
        }
    }

    /** Rows fed one by one with a step each second, then 10 s of the last take's calm so its end settles. */
    private fun stream(
        decoder: LiveSeatDecoder, samples: List<FeatureSample>, onStep: (Long, List<LiveSpan>) -> Unit = { _, _ -> }
    ): List<LiveSpan> {
        val tail = samples.takeLast(20)
        val padded = samples + (1..5).flatMap { round ->
            tail.mapIndexed { i, s -> s.copy(timeMs = samples.last().timeMs + (round - 1) * 2_000L + (i + 1) * 100L) }
        }
        val reported = ArrayList<LiveSpan>()
        padded.forEachIndexed { i, s ->
            decoder.onRow(s)
            if (i % 10 == 9) decoder.step().also { reported += it; onStep(s.timeMs, it) }
        }
        return reported
    }

    /** Takes end to end in time, each one's tilt continuing from the one before (no jump where they meet). */
    private fun join(takes: List<MotionRecording>): List<FeatureSample> {
        val result = ArrayList<FeatureSample>()
        takes.forEach { take ->
            val timeShift = (result.lastOrNull()?.timeMs ?: -100L) + 100L - take.samples.first().timeMs
            val tiltShift = (result.lastOrNull()?.tiltDegrees ?: 0.0) - take.samples.first().tiltDegrees
            take.samples.forEach { result += it.copy(timeMs = it.timeMs + timeShift, tiltDegrees = it.tiltDegrees + tiltShift) }
        }
        return result
    }
}
