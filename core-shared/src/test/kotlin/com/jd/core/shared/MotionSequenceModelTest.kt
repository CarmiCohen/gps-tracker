package com.jd.core.shared

import com.jd.core.shared.MotionLabel.OBJECT_OFF
import com.jd.core.shared.MotionLabel.OBJECT_ON
import com.jd.core.shared.MotionLabel.SHIFT
import com.jd.core.shared.MotionLabel.SIT
import com.jd.core.shared.MotionLabel.STAND_UP
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** ISSUE-DEC1.6-O188: label models learned from the order of what happened only, forced alignment and decoding. */
class MotionSequenceModelTest {

    private val sequences = listOf(listOf(SIT, SHIFT, STAND_UP), listOf(SIT, STAND_UP), listOf(SIT, SHIFT, SHIFT, STAND_UP))
    private fun training(scale: Double = 1.0) = (1..9).map { MotionSynth.demo(100L + it, sequences[it % sequences.size], scale) }

    /** A label shown once in one direction does not reject the other; many movements of one sign make the sign count. */
    @Test
    fun `a movement state's sign counts only with many movements of that sign`() {
        val d = MotionRowFeatures.STRONGEST_VERTICAL
        val prior = DoubleArray(MotionRowFeatures.SIZE).apply { this[d] = 16.0 }
        val seen = RowGaussian(DoubleArray(MotionRowFeatures.SIZE).apply { this[d] = 4.0; this[0] = 1.0 }, DoubleArray(MotionRowFeatures.SIZE) { 0.01 })
        val once = SequenceTrainer.withSignPrior(seen, movements = 1, prior = prior)
        assertEquals(2.0, once.mean[d], 1e-9)
        assertEquals(12.0 + 0.005, once.variance[d], 1e-9)
        assertEquals("unsigned columns untouched", 1.0, once.mean[0], 0.0)
        assertEquals(0.01, once.variance[0], 0.0)
        val many = SequenceTrainer.withSignPrior(seen, movements = 100, prior = prior)
        assertEquals(4.0 * 100 / 101, many.mean[d], 1e-9)
        assertTrue("many movements of one sign: narrow, ${many.variance[d]}", many.variance[d] < 0.5)
        // The opposite sign: hardly less likely after one movement, far less after many.
        fun drop(g: RowGaussian) = g.logDensity(DoubleArray(MotionRowFeatures.SIZE).apply { this[d] = 4.0; this[0] = 1.0 }) -
            g.logDensity(DoubleArray(MotionRowFeatures.SIZE).apply { this[d] = -4.0; this[0] = 1.0 })
        assertTrue(drop(once) < 2.0)
        assertTrue(drop(many) > 50.0)
    }

    /**
     * A column a take does not have (NaN: no magnetometer on that phone or version) is left out, not learned as 0: the
     * states fit it from the rows that have it, a state none of whose rows has it takes the prior's, and a row without it
     * is judged on its other columns by every state alike.
     */
    @Test
    fun `a column a row does not have is left out of fitting and judging`() {
        val nan = Double.NaN
        val g = RowGaussian.fit(listOf(doubleArrayOf(1.0, 10.0), doubleArrayOf(3.0, nan), doubleArrayOf(2.0, 20.0)))!!
        assertEquals(2.0, g.mean[0], 1e-12)
        assertEquals("only the rows that have it", 15.0, g.mean[1], 1e-12)
        assertEquals(25.0, g.variance[1], 1e-12)
        val prior = RowGaussian(doubleArrayOf(0.0, 7.0), doubleArrayOf(1.0, 4.0))
        val unseen = RowGaussian.fit(listOf(doubleArrayOf(1.0, nan), doubleArrayOf(3.0, nan)), prior)!!
        assertEquals(7.0, unseen.mean[1], 0.0)
        assertEquals(4.0, unseen.variance[1], 0.0)
        val one = RowGaussian(doubleArrayOf(0.0, 0.0), doubleArrayOf(1.0, 1.0))
        assertEquals("judged on the column it has", RowGaussian(doubleArrayOf(0.0), doubleArrayOf(1.0)).logDensity(doubleArrayOf(0.5)),
            one.logDensity(doubleArrayOf(0.5, nan)), 1e-12)
        val scale = SeatScale.fit(listOf(doubleArrayOf(1.0, nan), doubleArrayOf(3.0, 4.0), doubleArrayOf(2.0, 6.0)))
        assertEquals("the scale from the values measured", 5.0, scale.median[1], 1e-12)
        assertTrue(scale.apply(listOf(doubleArrayOf(2.0, nan)))[0]!![1].isNaN())
    }

    @Test
    fun `a pause in sensor delivery keeps the timeline and joins nothing`() {
        val take = DryRunTakes.sitTake("A01", 301, 1.0, 1.0)
        val paused = take.samples.filterIndexed { i, _ -> i !in 120 until 150 }
        assertEquals(30, MotionRowFeatures.missingRows(paused))
        val spans = SequenceTrainer.train(DryRunTakes.session1.drop(1)).model.decode(paused, startOccupied = false)
        assertEquals(take.annotation, RecordingEvaluation.foundLabels(spans))
        val standUp = spans.first { it.label == STAND_UP }
        assertTrue("stand-up at row ${standUp.startRow}, 195 in time", abs(standUp.startRow - 195) <= 3)
        assertEquals(take.samples.size, spans.last().endRow)
    }

    @Test
    fun `training finds each annotated movement without being told when`() {
        val result = SequenceTrainer.train(training())
        assertTrue("iterations ${result.iterations}", result.iterations < SequenceTrainer.MAX_ITERATIONS)
        result.recordings.forEach { aligned ->
            assertFalse(aligned.recording.name, aligned.poorFit)
            val labelled = aligned.spans!!.filter { it.label != null }
            assertEquals(aligned.recording.annotation, labelled.map { it.label })
            val truth = truthOf(aligned.recording)
            truth.zip(labelled).forEach { (t, s) ->
                assertTrue("${aligned.recording.name} ${t.label} start ${s.startRow} vs ${t.startRow}", abs(s.startRow - t.startRow) <= 3)
                assertTrue("${aligned.recording.name} ${t.label} end ${s.endRow} vs ${t.endRow}", abs(s.endRow - t.endRow) <= 3)
            }
        }
    }

    @Test
    fun `a new recording is decoded into its movements`() {
        val model = SequenceTrainer.train(training()).model
        listOf(listOf(SIT, SHIFT, STAND_UP), listOf(SIT, STAND_UP, SIT, SHIFT, STAND_UP)).forEachIndexed { i, labels ->
            val spans = model.decode(MotionSynth.demo(900L + i, labels).samples, startOccupied = false)
            assertEquals(labels, spans.mapNotNull { it.label })
        }
    }

    @Test
    fun `the seat's state follows sits and stand-ups, the quiet labels only in their own state`() {
        assertTrue(SeatOccupancy.allowed(MotionLabel.EMPTY, occupied = false))
        assertFalse(SeatOccupancy.allowed(MotionLabel.EMPTY, occupied = true))
        assertFalse(SeatOccupancy.allowed(MotionLabel.STILL_SEATED, occupied = false))
        assertFalse(SeatOccupancy.allowed(SHIFT, occupied = false))
        assertTrue(SeatOccupancy.allowed(MotionLabel.KNOCK, occupied = true) && SeatOccupancy.allowed(MotionLabel.KNOCK, occupied = false))
        assertTrue(SeatOccupancy.after(SIT, occupied = false))
        assertFalse(SeatOccupancy.after(STAND_UP, occupied = true))
        assertTrue(SeatOccupancy.after(MotionLabel.KNOCK, occupied = true))
        assertEquals(false, SeatOccupancy.before(SIT))
        assertEquals(true, SeatOccupancy.before(STAND_UP))
        assertNull(SeatOccupancy.before(MotionLabel.KNOCK))
        assertEquals(true, SeatOccupancy.before(MotionLabel.SEATED_MOVE))
        assertEquals(false, SeatOccupancy.before(MotionLabel.CHAIR_MOVED))
        assertTrue(SeatOccupancy.after(MotionLabel.SEATED_MOVE, occupied = true))
        assertFalse(SeatOccupancy.after(MotionLabel.CHAIR_MOVED, occupied = false))
    }

    @Test
    fun `in decoding a movement is followed by a rest, never directly by another movement`() {
        val g = RowGaussian(DoubleArray(2), DoubleArray(2) { 1.0 })
        val labels = listOf(SIT, STAND_UP, SHIFT, MotionLabel.KNOCK, MotionLabel.EMPTY, MotionLabel.STILL_SEATED)
        val models = labels.map { l -> SequenceTrainer.stateCount(l).let { k -> LabelModel(l, List(k) { g }, DoubleArray(k) { 0.5 }) } }
        val graph = SequenceGraph.free(models, g)
        var movementExits = 0
        graph.nodes.indices.forEach { to ->
            graph.incoming[to].forEach { arc ->
                val from = graph.nodes[arc.from]; val next = graph.nodes[to]
                if (from.label != null && from.label !in SequenceTrainer.QUIET_LABELS && graph.startsNewSpan(arc.from, to)) {
                    movementExits++
                    assertTrue("${from.label} -> ${next.label}", next.label == null || next.label in SequenceTrainer.QUIET_LABELS)
                }
            }
        }
        assertTrue(movementExits > 0)
        // The forced alignment of an annotation keeps direct joins: a demonstration may go on without a pause.
        val forced = SequenceGraph.forced(listOf(models[0], models[2]), g)
        assertTrue(forced.nodes.indices.any { to -> forced.incoming[to].any { forced.nodes[it.from].label == SIT && forced.nodes[to].label == SHIFT } })
    }

    @Test
    fun `in decoding a sit or stand-up is followed by the new state's quiet label, not the background`() {
        val g = RowGaussian(DoubleArray(2), DoubleArray(2) { 1.0 })
        val labels = listOf(SIT, STAND_UP, SHIFT, MotionLabel.KNOCK, MotionLabel.EMPTY, MotionLabel.STILL_SEATED)
        val models = labels.map { l -> SequenceTrainer.stateCount(l).let { k -> LabelModel(l, List(k) { g }, DoubleArray(k) { 0.5 }) } }
        val graph = SequenceGraph.free(models, g)
        val exits = HashMap<MotionLabel, MutableSet<MotionLabel?>>()
        graph.nodes.indices.forEach { to ->
            graph.incoming[to].forEach { arc ->
                val from = graph.nodes[arc.from]
                if (from.label != null && graph.startsNewSpan(arc.from, to)) exits.getOrPut(from.label) { HashSet() } += graph.nodes[to].label
            }
        }
        assertEquals(setOf<MotionLabel?>(MotionLabel.STILL_SEATED), exits[SIT])
        assertEquals(setOf<MotionLabel?>(MotionLabel.EMPTY), exits[STAND_UP])
        // A movement that keeps the seat's state may still rest in the background.
        assertTrue(null in exits.getValue(SHIFT) && null in exits.getValue(MotionLabel.KNOCK))
    }

    @Test
    fun `a stronger movement of the same shape changes only the gain`() {
        val row = doubleArrayOf(2.0, 1.0, 3.0, 0.5, 1.5, 0.7, 0.0)
        val stronger = DoubleArray(row.size) { if (it < MotionRowFeatures.ACCELERATIONS) row[it] + 0.8 else row[it] }
        val (a, b) = MotionRowFeatures.splitGain(listOf(row, stronger)).map { it!! }
        assertEquals(1.6 + 0.8, b[0], 1e-9)
        assertEquals(1.6, a[0], 1e-9)
        (1 until row.size).forEach { assertEquals(a[it], b[it], 1e-9) }
    }

    @Test
    fun `a movement never demonstrated stays unknown`() {
        val model = SequenceTrainer.train(training()).model
        val violent = listOf(MotionSynth.Phase(30, 8.0, 9.0, 12.0, tiltStep = 40.0))
        val synth = MotionSynth(950).rest(60).move(MotionLabel.PHONE_HANDLED, violent).rest(100)
        val handled = synth.placed.single()
        val spans = model.decode(synth.samples)
        val overlapping = spans.filter { it.label != null && it.endRow > handled.startRow && it.startRow < handled.endRow }
        assertTrue("labelled as $overlapping", overlapping.isEmpty())
    }

    @Test
    fun `a bag put on and taken off is learned apart from a sit and a stand-up`() {
        assertEquals(SequenceTrainer.MOVEMENT_STATES, SequenceTrainer.stateCount(OBJECT_ON))
        assertEquals(SequenceTrainer.MOVEMENT_STATES, SequenceTrainer.stateCount(OBJECT_OFF))
        val withBag = listOf(listOf(SIT, STAND_UP, OBJECT_ON, OBJECT_OFF), listOf(OBJECT_ON, OBJECT_OFF, SIT, STAND_UP), listOf(SIT, SHIFT, STAND_UP))
        val model = SequenceTrainer.train((1..9).map { MotionSynth.demo(300L + it, withBag[it % withBag.size]) }).model
        val labels = listOf(OBJECT_ON, OBJECT_OFF, SIT, SHIFT, STAND_UP)
        assertEquals(labels, model.decode(MotionSynth.demo(990, labels).samples).mapNotNull { it.label })
    }

    @Test
    fun `a seat with twice the values learns the same alignments`() {
        val a = SequenceTrainer.train(training())
        val b = SequenceTrainer.train(training(scale = 2.0))
        assertEquals(a.recordings.map { it.spans?.map { s -> Triple(s.label, s.startRow, s.endRow) } },
            b.recordings.map { it.spans?.map { s -> Triple(s.label, s.startRow, s.endRow) } })
    }

    @Test
    fun `a wrong annotation is a poor fit`() {
        val model = SequenceTrainer.train(training()).model
        val calm = MotionSynth(960).rest(300).recording("calm", listOf(SIT, SHIFT, STAND_UP))
        assertTrue(AlignedRecording(calm, model.align(calm.samples, calm.annotation)).poorFit)
        assertNull(model.align(MotionSynth(961).rest(4).samples, listOf(SIT, STAND_UP)))
    }

    @Test
    fun `timeline lines show seconds, label and fit`() {
        val text = MotionTimeline.format(listOf(LabelSpan(SIT, 41, 60, 3.24), LabelSpan(null, 60, 600, 0.0)), 100)
        assertEquals("  4.1-  6.0 s  SIT           +3.2\n  6.0- 60.0 s  unknown       +0.0", text)
    }

    private fun truthOf(rec: MotionRecording) = MotionSynth.demoSynth(rec.name.removePrefix("demo").toLong(), rec.annotation).placed
}
