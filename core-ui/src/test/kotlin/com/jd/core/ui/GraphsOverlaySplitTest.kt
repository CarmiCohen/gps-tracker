package com.jd.core.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * GraphsOverlay split by feature (ISSUE-DEC27.16-O352 (19)): the screen's file holds its state and layout, each part in
 * its feature's file. Gradle does not track the scanned files as inputs of this test, so run it with --rerun.
 */
class GraphsOverlaySplitTest {

    private val sources = File("src/main/kotlin/com/jd/core/ui")

    private fun text(name: String) = File(sources, name).readText()

    @Test
    fun eachPartLivesInItsFeatureFile() {
        mapOf(
            "GraphsSummary.kt" to listOf("fun GraphSpanLabel(", "fun GraphCursorText(", "fun GraphNotes(", "fun ServiceStopList("),
            "GraphPanels.kt" to listOf("fun GraphList(", "fun GraphPanelView(", "fun ConnectionStripView(", "fun TickLabels("),
            "GraphSitting.kt" to listOf("fun SittingPanelView(", "fun sitColor(", "fun seatColor("),
            "GraphInput.kt" to listOf("class GraphFrame(", "fun Modifier.cursorInput(", "fun Modifier.timeWindowInput("),
            "GraphDrawing.kt" to listOf("fun DrawScope.drawPanel(", "fun DrawScope.drawGraphLine(", "fun DrawScope.drawHatch(", "fun toneColor(")
        ).forEach { (file, parts) ->
            val source = text(file)
            parts.forEach { assertTrue("$file declares $it", source.contains(it)) }
        }
    }

    @Test
    fun theOverlayFileHoldsNoPanelInputOrDrawingParts() {
        val overlay = text("GraphsOverlay.kt")
        listOf("fun GraphList(", "fun GraphPanelView(", "fun Modifier.timeWindowInput(", "fun DrawScope.", "fun ServiceStopList(")
            .forEach { assertFalse("GraphsOverlay.kt declares $it", overlay.contains(it)) }
        val lines = File(sources, "GraphsOverlay.kt").readLines().size
        assertTrue("GraphsOverlay.kt has $lines lines", lines <= MAX_OVERLAY_LINES)
    }

    @Test
    fun noGraphFileGrowsBackToTheOldSize() {
        listOf("GraphsOverlay.kt", "GraphsSummary.kt", "GraphPanels.kt", "GraphSitting.kt", "GraphInput.kt", "GraphDrawing.kt").forEach {
            val lines = File(sources, it).readLines().size
            assertTrue("$it has $lines lines", lines <= MAX_PART_LINES)
        }
    }

    private companion object {
        const val MAX_OVERLAY_LINES = 260
        const val MAX_PART_LINES = 500
    }
}
