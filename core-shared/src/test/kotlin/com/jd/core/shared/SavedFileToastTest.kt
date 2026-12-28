package com.jd.core.shared

import org.junit.Assert.assertEquals
import org.junit.Test

/** ISSUE-NOV25.11-O141: a save toast names the folder only, short enough for Android's two-line toast. */
class SavedFileToastTest {

    @Test
    fun aSettingsFileNamesTheSettingsFolder() {
        assertEquals("GPS-Tracker/Settings", savedFolder("Download/GPS-Tracker/Settings/M-Dec16-1826.json"))
    }

    @Test
    fun aTrailFileNamesTheGpsTrackerFolder() {
        assertEquals("GPS-Tracker", savedFolder("Download/GPS-Tracker/Trails-Dec16-1826.json"))
    }
}
