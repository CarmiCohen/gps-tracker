package com.jd.core.shared

import com.jd.core.shared.MotionLabel.EMPTY
import com.jd.core.shared.MotionLabel.KNOCK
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
        // The models trained on all of them, for the Sensor's live decoder.
        assertEquals(setOf(SIT, SHIFT, STAND_UP), SeatModelFile.decode(report.model).labels.keys)
    }

    @Test
    fun `push_seat_model checks the phone and the Sensor version before it pushes the evaluation's model`() {
        val script = File("../TESTS/push_seat_model.ps1").readText(Charsets.UTF_8)
        val push = script.indexOf("adb -s \$Serial push")
        assertTrue("model file named as the evaluation writes it", script.contains("RECORDINGS\\${RecordingEvaluation.MODEL_FILE}"))
        assertTrue("phone checked before the push", script.indexOf("get-state") in 0 until push)
        assertTrue("Sensor version checked before the push", script.indexOf("versionCode=") in 0 until push)
        // The minimum is a Sensor with the live decoder (Dec8.9, version code 290) or later.
        val min = Regex("minSensorCode = (\\d+)").find(script)!!.groupValues[1].toInt()
        assertTrue("minimum at least Dec8.9", min >= 290)
        // Seat model version 5 (Dec13.7, code 321): an older Sensor refuses the evaluation's model.
        assertEquals(5, SeatModelFile.VERSION)
        assertTrue("minimum reads model version 5", min >= 321)
        assertTrue("push checked", script.indexOf("\$LASTEXITCODE", push) > push)
    }

    @Test
    fun `labels found in order`() {
        assertEquals(2, RecordingEvaluation.commonInOrder(listOf(SIT, SHIFT, STAND_UP), listOf(SHIFT, SIT, STAND_UP)))
        assertEquals(0, RecordingEvaluation.commonInOrder(listOf(SIT), emptyList()))
    }

    @Test
    fun `seat changes are the sits and stand-ups only`() {
        assertEquals(listOf(SIT, STAND_UP), RecordingEvaluation.seatChanges(listOf(EMPTY, SIT, SHIFT, STAND_UP, KNOCK, EMPTY)))
        assertEquals(emptyList<MotionLabel>(), RecordingEvaluation.seatChanges(listOf(EMPTY, KNOCK, EMPTY)))
    }

    @Test
    fun `a quiet state split by an unknown stretch is found once, two knocks stay two`() {
        fun span(label: MotionLabel?) = LabelSpan(label, 0, 1, 0.0)
        val spans = listOf(span(EMPTY), span(null), span(EMPTY), span(KNOCK), span(null), span(KNOCK), span(EMPTY))
        assertEquals(listOf(EMPTY, KNOCK, KNOCK, EMPTY), RecordingEvaluation.foundLabels(spans))
    }

    @Test
    fun `record_demo removes an old take, checks the pull and warns of a lost start`() {
        val script = File("../TESTS/record_demo.ps1").readText(Charsets.UTF_8)
        val remove = script.indexOf("Remove-Item -LiteralPath \$file")
        val pull = script.indexOf("adb -s \$Serial pull")
        assertTrue("old take removed before the pull", remove in 0 until pull)
        assertTrue("pull checked", script.indexOf("\$LASTEXITCODE", pull) > pull)
        assertTrue("lost start read from the header", script.contains("# ${DemoRecorder.DROPPED_ROWS}="))
    }

    @Test
    fun `record_demo checks the phone and the Sensor version before it starts`() {
        val script = File("../TESTS/record_demo.ps1").readText(Charsets.UTF_8)
        val start = script.indexOf("Send-Demo @('--es', 'cmd', 'start')")
        val state = script.indexOf("get-state")
        val version = script.indexOf("versionCode=")
        assertTrue("phone checked before the start", state in 0 until start)
        assertTrue("Sensor version checked before the start", version in 0 until start)
        // The minimum is a Sensor with the recording fixes (Dec8.3, version code 284) or later.
        val min = Regex("minSensorCode = (\\d+)").find(script)!!.groupValues[1].toInt()
        assertTrue("minimum at least Dec8.3", min >= 284)
    }

    @Test
    fun `record_demo offers exactly the label list`() {
        val script = File("../TESTS/record_demo.ps1").readText(Charsets.UTF_8)
        val line = script.lines().single { it.trimStart().startsWith("\$labels = @(") }
        val offered = Regex("'([A-Z_]+)'").findAll(line).map { it.groupValues[1] }.toList()
        assertEquals(MotionLabel.entries.map { it.name }, offered)
    }

    @Test
    fun `the session take list plans only known labels and unique names`() {
        val takes = File("../TESTS/record_session1.txt").readLines(Charsets.UTF_8).filter { it.startsWith(".\\TESTS\\record_demo.ps1") }
        val parsed = takes.map { line ->
            val take = Regex("-Name (\\S+) -Expect \"([^\"]+)\"").find(line) ?: throw AssertionError("no -Name/-Expect: $line")
            take.groupValues[1] to FeatureCsv.parseAnnotation(take.groupValues[2])
        }
        assertEquals(5, parsed.size)
        assertEquals(parsed.size, parsed.map { it.first }.toSet().size)
        assertTrue(parsed.all { it.second.size >= 3 })
    }
}
