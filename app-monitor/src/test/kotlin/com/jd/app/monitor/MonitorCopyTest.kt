package com.jd.app.monitor

import com.jd.core.shared.MONITOR_SETTINGS_LETTER
import com.jd.core.shared.settingsFileName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * ISSUE-DEC17.8-O253: a second Monitor (copy B) beside the first on one phone: its own application ID and label, a
 * Firebase client for its pushes, and saved files the first Monitor's never overwrite.
 */
class MonitorCopyTest {

    @Test
    fun theFirstMonitorHasNoLetterAndCopyBHasB() {
        assertEquals("", monitorCopyLetter("com.jd.app.monitor"))
        assertEquals("B", monitorCopyLetter("com.jd.app.monitor.b"))
    }

    @Test
    fun copyBsFilesAreNamedApartFromTheFirstMonitors() {
        val now = 0L
        assertTrue(settingsFileName(MONITOR_SETTINGS_LETTER + "B", now).startsWith("MB-"))
        assertTrue(trailFileName(now, "B").startsWith("GPS-MonitorB-trails-"))
        assertTrue(trailFileName(now).startsWith("GPS-Monitor-trails-"))
    }

    @Test
    fun theReleaseBBuildIsCopyBWithItsOwnLabel() {
        val script = File("build.gradle.kts").readText()
        val releaseB = script.substringAfter("create(\"releaseB\")").substringBefore("\n        }")
        assertTrue(releaseB, releaseB.contains("initWith(getByName(\"release\"))"))
        assertTrue(releaseB, releaseB.contains("applicationIdSuffix = \".b\""))
        assertTrue(releaseB, releaseB.contains("manifestPlaceholders[\"appLabel\"] = \"GPS Monitor B\""))
        assertTrue(File("src/main/AndroidManifest.xml").readText().contains("android:label=\"\${appLabel}\""))
    }

    @Test
    fun firebaseKnowsBothMonitorsSoCopyBGetsPushes() {
        val config = File("google-services.json").readText()
        assertTrue(config.contains("\"package_name\": \"com.jd.app.monitor\""))
        assertTrue(config.contains("\"package_name\": \"com.jd.app.monitor.b\""))
    }
}
