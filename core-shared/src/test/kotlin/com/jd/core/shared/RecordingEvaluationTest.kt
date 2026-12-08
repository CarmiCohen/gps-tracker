package com.jd.core.shared

import com.jd.core.shared.MotionLabel.SHIFT
import com.jd.core.shared.MotionLabel.SIT
import com.jd.core.shared.MotionLabel.STAND_UP
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** ISSUE-DEC1.6-O188: the PC evaluation of RECORDINGS/ and the label list typed in record_demo.ps1. */
class RecordingEvaluationTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun `annotated recordings in a folder are loaded and evaluated`() {
        val dir = temp.newFolder("RECORDINGS")
        val labels = listOf(listOf(SIT, SHIFT, STAND_UP), listOf(SIT, STAND_UP))
        (1..6).forEach { i ->
            val rec = MotionSynth.demo(200L + i, labels[i % 2])
            File(dir, "r$i.csv").writeText("# annotation=${rec.annotation.joinToString(",")}\n" + FeatureBuffer.toCsv(rec.samples, emptyMap()))
        }
        File(dir, "unlabelled.csv").writeText(FeatureBuffer.toCsv(MotionSynth(1).rest(20).samples, emptyMap()))
        val recordings = RecordingEvaluation.load(dir)
        assertEquals((1..6).map { "r$it" }, recordings.map { it.name })
        val report = RecordingEvaluation.evaluate(recordings)
        assertTrue(report.summary, report.summary.startsWith("6 recordings, poor fits 0; leave one out: exact 6/6"))
        assertEquals("", report.poorFits)
    }

    @Test
    fun `labels found in order`() {
        assertEquals(2, RecordingEvaluation.commonInOrder(listOf(SIT, SHIFT, STAND_UP), listOf(SHIFT, SIT, STAND_UP)))
        assertEquals(0, RecordingEvaluation.commonInOrder(listOf(SIT), emptyList()))
    }

    @Test
    fun `record_demo offers exactly the label list`() {
        val script = File("../TESTS/record_demo.ps1").readText(Charsets.UTF_8)
        val line = script.lines().single { it.trimStart().startsWith("\$labels = @(") }
        val offered = Regex("'([A-Z_]+)'").findAll(line).map { it.groupValues[1] }.toList()
        assertEquals(MotionLabel.entries.map { it.name }, offered)
    }
}
