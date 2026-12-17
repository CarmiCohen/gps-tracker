package com.jd.core.shared

import org.junit.Assert.assertEquals
import org.junit.Test

/** ISSUE-NOV25.11-O141: a save toast names what was saved and its folder, short enough for Android's two-line toast. */
class SavedFileToastTest {

    @Test
    fun aSettingsFileNamesTheSettingsFolder() {
        assertEquals(
            "Settings saved in GPS-Tracker/Settings",
            savedFileToast("Settings", "Download/GPS-Tracker/Settings/M-Dec16-1826.json")
        )
    }

    @Test
    fun aTrailFileNamesTheGpsTrackerFolder() {
        assertEquals(
            "1234 trail points saved in GPS-Tracker",
            savedFileToast("1234 trail points", "Download/GPS-Tracker/Trails-Dec16-1826.json")
        )
    }

    @Test
    fun theToastFitsTwoLinesOfANarrowToast() {
        val toast = savedFileToast("99999 trail points", "Download/GPS-Tracker/Settings/S-Dec31-2359.json")
        assert(toast.length <= 60) { "too long for a two-line toast: $toast" }
    }
}
