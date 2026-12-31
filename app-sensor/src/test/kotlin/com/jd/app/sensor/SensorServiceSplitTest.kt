package com.jd.app.sensor

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * SensorService split by feature (ISSUE-DEC27.16-O352 (19)): the service keeps the sensing loop and its row, and each
 * feature's code lives in its own holder. Gradle does not track the scanned files as inputs of this test, so run it
 * with --rerun.
 */
class SensorServiceSplitTest {

    private val sources = File("src/main/kotlin/com/jd/app/sensor")

    private fun text(name: String) = File(sources, name).readText()

    @Test
    fun eachFeatureLivesInItsFile() {
        mapOf(
            "SensorAlarms.kt" to listOf("class SensorAlarms(", "fun queue(", "fun takeForTick(", "private fun recordViolation("),
            "SensorChase.kt" to listOf("class SensorChase(", "suspend fun apply(", "fun listen(", "private fun recordCommand("),
            "SensorMotion.kt" to listOf("class SensorMotion(", ": SensorEventListener", "override fun onSensorChanged(", "private fun onMotionAlert("),
            "SensorGraphFeed.kt" to listOf("class SensorGraphFeed(", "graphRequestFlow", "sensorGraphSample(", "sensorSecondSample("),
            "SensorRelayLink.kt" to listOf("class SensorRelayLink(", "fun connect(", "suspend fun sendRow(", "eventsRequestFlow"),
            "SensorSetupReports.kt" to listOf("class SensorSetupReports(", "suspend fun resend(", "sensorSetupReport("),
            "SensorInfoFeed.kt" to listOf("class SensorInfoFeed(", "fun build(): SensorInfo", "infoRequestFlow"),
            "SensorAccess.kt" to listOf("class SensorAccess(", "fun startForeground(", "fun updateMicrophone(", "fun foregroundTypeAttempts("),
            "SensorBroadcasts.kt" to listOf("class SensorBroadcasts(", "fun sayStopWord(", "fun whenUnlocked(", "DemoRecorder("),
            "SensorMonitorSettings.kt" to listOf("class SensorMonitorSettings(", "geofenceFlow", "sensorBehaviourFlow", "var isBehaviourRead")
        ).forEach { (file, parts) ->
            val source = text(file)
            parts.forEach { assertTrue("$file declares $it", source.contains(it)) }
        }
    }

    @Test
    fun theServiceHoldsNoFeatureCode() {
        val service = text("SensorService.kt")
        listOf(
            "SensorEventListener", "BroadcastReceiver", "fun buildInfo(", "fun setupGraphs(", "startForeground(1",
            "fun queueAlert(", "fun applyChaseMode(", "fun sendRow(", "fun onSensorChanged(", "geofenceFlow", "sensorBehaviourFlow"
        ).forEach { assertFalse("SensorService.kt contains $it", service.contains(it)) }
        val lines = File(sources, "SensorService.kt").readLines().size
        assertTrue("SensorService.kt has $lines lines", lines <= MAX_SERVICE_LINES)
    }

    @Test
    fun noFeatureFileIsLarge() {
        FEATURE_FILES.forEach { name ->
            val lines = File(sources, name).readLines().size
            assertTrue("$name has $lines lines", lines <= MAX_FEATURE_LINES)
        }
    }

    private companion object {
        const val MAX_SERVICE_LINES = 650
        const val MAX_FEATURE_LINES = 250
        val FEATURE_FILES = listOf(
            "SensorAlarms.kt", "SensorChase.kt", "SensorMotion.kt", "SensorGraphFeed.kt", "SensorRelayLink.kt",
            "SensorSetupReports.kt", "SensorInfoFeed.kt", "SensorAccess.kt", "SensorBroadcasts.kt", "SensorMonitorSettings.kt"
        )
    }
}
