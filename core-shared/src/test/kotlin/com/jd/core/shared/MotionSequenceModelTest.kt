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
        listOf(listOf(SIT, SHIFT, STAND_UP), listOf(SHIFT, SIT, STAND_UP)).forEachIndexed { i, labels ->
            val spans = model.decode(MotionSynth.demo(900L + i, labels).samples)
            assertEquals(labels, spans.mapNotNull { it.label })
        }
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
