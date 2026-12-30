package com.jd.app.monitor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * MonitorActivity split by feature (ISSUE-DEC27.16-O352 (19)): the screen takes its inputs grouped in feature holders,
 * and the Activity's file holds the Activity, not the screen's parts. Gradle does not track the scanned files as
 * inputs of this test, so run it with --rerun.
 */
class MonitorScreenSplitTest {

    private val sources = File("src/main/kotlin/com/jd/app/monitor")

    /** The parameter lines of `fun [name](...)`: one parameter a line, as the project writes signatures. */
    private fun parameterNames(file: File, name: String): List<String> {
        val lines = file.readLines()
        val start = lines.indexOfFirst { it.startsWith("fun $name(") }
        assertTrue("fun $name in ${file.name}", start >= 0)
        val end = (start + 1 until lines.size).first { lines[it].startsWith(") {") }
        return lines.subList(start + 1, end)
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("/**") && !it.startsWith("*") && !it.startsWith("//") }
            .map { it.substringBefore(':') }
    }

    @Test
    fun theSignatureParserReadsMonitorScreen() {
        val names = parameterNames(File(sources, "MonitorScreen.kt"), "MonitorScreen")
        assertEquals("setup", names.first())
        assertTrue(names.containsAll(listOf("map", "mapActions", "alerts", "alertActions", "events", "eventActions")))
    }

    @Test
    fun monitorScreenTakesFeatureHoldersNotLooseValues() {
        val names = parameterNames(File(sources, "MonitorScreen.kt"), "MonitorScreen")
        assertTrue("MonitorScreen has ${names.size} parameters: $names", names.size <= MAX_SCREEN_PARAMETERS)
    }

    @Test
    fun theActivityFileHoldsNoScreenParts() {
        val activity = File(sources, "MonitorActivity.kt").readText()
        listOf("fun MonitorScreen(", "fun PairingWizard(", "fun MonitorSetupDialog(", "fun MapToolButton(", "fun HomePointEditor(")
            .forEach { assertFalse("MonitorActivity.kt declares $it", activity.contains(it)) }
        val lines = File(sources, "MonitorActivity.kt").readLines().size
        assertTrue("MonitorActivity.kt has $lines lines", lines <= MAX_ACTIVITY_LINES)
    }

    @Test
    fun theMapStateTakesTheSensorMarkerFromTheTrailByDefault() {
        assertNull(MonitorMapState().sensorPosition)
        val trail = listOf(TrailEntity("T", 1L, 1L, 32.0, 35.0, 5f, "VALID"), TrailEntity("T", 2L, 2L, 32.5, 35.5, 5f, "VALID"))
        assertEquals(newestKnownPosition(trail), MonitorMapState(trail = trail).sensorPosition)
        val events = MonitorEventsState()
        assertEquals(events.alarmBook.conditions, events.activeAlarms)
    }

    private companion object {
        const val MAX_SCREEN_PARAMETERS = 12
        const val MAX_ACTIVITY_LINES = 300
    }
}
