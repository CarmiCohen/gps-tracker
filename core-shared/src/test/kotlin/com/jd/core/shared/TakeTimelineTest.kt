package com.jd.core.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** ISSUE-DEC1.6-O188: the evaluation's page of take timelines. */
class TakeTimelineTest {
    private fun sample(timeMs: Long, pressure: Double? = null) = FeatureSample(timeMs, 0.1, 0.2, 0.1, 0.3, 0.05, 1.0, pressure)

    @Test
    fun `every take gets its traces, typed and found labels`() {
        val report = RecordingEvaluation.evaluate(DryRunTakes.session1)
        val html = report.html
        DryRunTakes.session1.forEach { assertTrue(it.name, html.contains("<h3>${it.name}: ")) }
        assertEquals(DryRunTakes.session1.size, Regex("<svg ").findAll(html).count())
        listOf("energy", "vertical", "horizontal", "tilt", ">settled<", ">typed<", ">found<", "<polyline").forEach { assertTrue(it, html.contains(it)) }
        assertTrue(html.contains("<title>SIT "))
        assertTrue("no wrong take in the dry run", !html.contains("SEAT WRONG"))
    }

    @Test
    fun `a sensor pause is shaded and splits the traces`() {
        val samples = listOf(sample(0), sample(100), sample(200), sample(700), sample(800))
        val grid = MotionRowFeatures.grid(samples)
        assertEquals(listOf(3 to 7), TakeTimeline.pauses(grid))
        val take = TakeTimeline.Take(MotionRecording("p", emptyMap(), samples, listOf(MotionLabel.EMPTY)), null, null, "")
        val svg = TakeTimeline.svg(take)
        assertTrue(svg.contains("<title>sensor paused 0.3-0.7 s</title>"))
        assertEquals("two runs of six traces (with the height)", 2 * 6, Regex("<polyline").findAll(svg).count())
        assertTrue(svg.contains(">height cm<"))
        assertTrue(svg.contains("too short for these labels"))
        assertTrue(svg.contains("not decoded"))
    }

    @Test
    fun `pressure is drawn only where the phone has it`() {
        fun svg(pressure: Double?) = TakeTimeline.svg(
            TakeTimeline.Take(MotionRecording("p", emptyMap(), listOf(sample(0, pressure), sample(100, pressure)), listOf(MotionLabel.EMPTY)), null, null, "")
        )
        assertTrue(svg(1013.0).contains(">pressure<"))
        assertTrue(svg(1013.0).contains(">pressure settled<"))
        assertTrue(!svg(null).contains(">pressure<"))
        assertTrue(!svg(null).contains(">pressure settled<"))
    }

    @Test
    fun `labels and unknown stretches appear in the bands with their times`() {
        val samples = (0 until 50).map { sample(it * 100L) }
        val spans = listOf(LabelSpan(MotionLabel.EMPTY, 0, 20, 1.5), LabelSpan(null, 20, 30, 0.0), LabelSpan(MotionLabel.KNOCK, 30, 50, 2.25))
        val svg = TakeTimeline.svg(TakeTimeline.Take(MotionRecording("<a&b>", emptyMap(), samples, listOf(MotionLabel.EMPTY)), spans, spans, ""))
        assertTrue(svg.contains("<title>EMPTY 0.0-2.0 s +1.5</title>"))
        assertTrue(svg.contains("<title>unknown 2.0-3.0 s +0.0</title>"))
        assertTrue(svg.contains("stroke-dasharray"))
        assertTrue(svg.contains("<title>KNOCK 3.0-5.0 s +2.3</title>") || svg.contains("<title>KNOCK 3.0-5.0 s +2.2</title>"))
        val page = TakeTimeline.html(listOf(TakeTimeline.Take(MotionRecording("<a&b>", emptyMap(), samples, listOf(MotionLabel.EMPTY)), spans, spans, "")))
        assertTrue(page.contains("<h3>&lt;a&amp;b&gt;: "))
    }
}
