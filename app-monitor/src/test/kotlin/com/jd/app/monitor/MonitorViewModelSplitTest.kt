package com.jd.app.monitor

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * MonitorViewModel split by feature (ISSUE-DEC27.16-O352 (19)): the ViewModel only builds its feature holders, and each
 * feature's code lives in its own file. Gradle does not track the scanned files as inputs of this test, so run it with
 * --rerun.
 */
class MonitorViewModelSplitTest {

    private val sources = File("src/main/kotlin/com/jd/app/monitor")

    private fun text(name: String) = File(sources, name).readText()

    @Test
    fun eachFeatureLivesInItsFile() {
        mapOf(
            "MonitorTelemetry.kt" to listOf("class MonitorTelemetry(", "fun LocationUpdate?.ifFrom("),
            "MonitorLocalFixes.kt" to listOf("class MonitorLocalFixes(", "val lastSatelliteFixMs"),
            "MonitorHud.kt" to listOf("class MonitorHud(", "val local:", "val remote:"),
            "MonitorMapFeed.kt" to listOf("class MonitorMapFeed(", "fun mapSpanDialogClosed(", "fun clearTrails(", "fun addHomePoint("),
            "MonitorFileActions.kt" to listOf("class MonitorFileActions(", "fun exportSettings(", "fun viewDayFiles(", "fun setArchiveFolder("),
            "MonitorAlertControls.kt" to listOf("class MonitorAlertControls(", "fun updateAlertSettings(", "fun sendSeatTeach("),
            "MonitorEventFeed.kt" to listOf("class MonitorEventFeed(", "fun clearEvents(", "fun sendChaseCommand("),
            "MonitorSetupControls.kt" to listOf("class MonitorSetupControls(", "fun updateMonitorId(", "fun triggerFullSystemReinitialization("),
            "MonitorPages.kt" to listOf("class MonitorPages(", "val infoScreen:", "val graphScreen:")
        ).forEach { (file, parts) ->
            val source = text(file)
            parts.forEach { assertTrue("$file declares $it", source.contains(it)) }
        }
    }

    @Test
    fun theViewModelHoldsNoFeatureCode() {
        val viewModel = text("MonitorViewModel.kt")
        listOf("fun ", "combine(", "flatMapLatest", "launch {")
            .forEach { assertFalse("MonitorViewModel.kt contains $it", viewModel.contains(it)) }
        val lines = File(sources, "MonitorViewModel.kt").readLines().size
        assertTrue("MonitorViewModel.kt has $lines lines", lines <= MAX_VIEW_MODEL_LINES)
    }

    @Test
    fun noFeatureFileIsLarge() {
        FEATURE_FILES.forEach { name ->
            val lines = File(sources, name).readLines().size
            assertTrue("$name has $lines lines", lines <= MAX_FEATURE_LINES)
        }
    }

    private companion object {
        const val MAX_VIEW_MODEL_LINES = 100
        const val MAX_FEATURE_LINES = 250
        val FEATURE_FILES = listOf(
            "MonitorTelemetry.kt", "MonitorLocalFixes.kt", "MonitorHud.kt", "MonitorMapFeed.kt", "MonitorFileActions.kt",
            "MonitorAlertControls.kt", "MonitorEventFeed.kt", "MonitorSetupControls.kt", "MonitorPages.kt"
        )
    }
}
