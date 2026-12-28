package com.jd.app.monitor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** ISSUE-DEC27.16-O354: an installed Monitor keeps its settings when they move to device-protected storage. */
class MonitorSettingsMoveTest {

    @get:Rule val folder = TemporaryFolder()

    private val credential by lazy { folder.newFolder("ce") }
    private val protected by lazy { folder.newFolder("de") }

    @Test
    fun theInstalledSettingsAreMovedOnce() {
        val old = File(credential, "datastore/monitor_settings.preferences_pb").apply { parentFile?.mkdirs(); writeText("settings") }

        val file = monitorSettingsFile(credential, protected)

        assertEquals(File(protected, "datastore/monitor_settings.preferences_pb"), file)
        assertEquals("settings", file.readText())
        assertFalse("The old file is gone", old.exists())
    }

    @Test
    fun theMovedSettingsWinOverALaterOldFile() {
        File(protected, "datastore/monitor_settings.preferences_pb").apply { parentFile?.mkdirs(); writeText("current") }
        File(credential, "datastore/monitor_settings.preferences_pb").apply { parentFile?.mkdirs(); writeText("old") }

        assertEquals("current", monitorSettingsFile(credential, protected).readText())
    }

    @Test
    fun aNewInstallStartsInDeviceProtectedStorage() {
        assertEquals(File(protected, "datastore/monitor_settings.preferences_pb"), monitorSettingsFile(credential, protected))
    }
}
