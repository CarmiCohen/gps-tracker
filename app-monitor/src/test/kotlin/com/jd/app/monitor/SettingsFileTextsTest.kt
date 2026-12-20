package com.jd.app.monitor

import com.jd.core.shared.SettingsFileException
import com.jd.core.shared.SettingsFileProblem
import com.jd.core.shared.UserTextArg
import com.jd.core.shared.UserTextKey
import com.jd.core.shared.userTextArg
import com.jd.core.ui.StringsXmlTexts
import com.jd.core.ui.display
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test

/**
 * The settings and trail files' events and toasts are texts by key from strings.xml, word for word the English they had
 * (ISSUE-NOV25.22-O152); a file that went straight to the GPS-Tracker folder gets a toast naming only the folder.
 */
class SettingsFileTextsTest {

    private val texts = StringsXmlTexts(listOf(com.jd.core.ui.R.string::class.java), listOf("core-ui"))

    @Test
    fun anExportNamesItsCountsAndWhereItWent() {
        val picked = settingsExported(2, 300, savedTo = null)
        assertEquals("Settings exported: 2 home points, 300 trail points", picked.event.display(texts))
        assertEquals(picked.event, picked.toast)

        val direct = settingsExported(2, 300, "Download/GPS-Tracker/Settings/M-Dec20-1200.json")
        assertEquals("Settings exported: 2 home points, 300 trail points to Download/GPS-Tracker/Settings/M-Dec20-1200.json", direct.event.display(texts))
        assertEquals("Settings saved in GPS-Tracker/Settings", direct.toast.display(texts))
    }

    @Test
    fun anImportNamesItsTrackerOrNone() {
        assertEquals("Settings imported: tracker A15, 1 home points, 9 trail points", settingsImported("A15", 1, 9).display(texts))
        assertEquals("Settings imported: tracker none, 0 home points, 0 trail points", settingsImported(null, 0, 0).display(texts))
    }

    @Test
    fun savedAndLoadedTrailsNameTheirPoints() {
        assertEquals("Trails saved: 5 points", trailsSaved(5, null).toast.display(texts))
        val direct = trailsSaved(5, "Download/GPS-Tracker/Trails-Dec20-1200.json")
        assertEquals("Trails saved: 5 points to Download/GPS-Tracker/Trails-Dec20-1200.json", direct.event.display(texts))
        assertEquals("5 trail points saved in GPS-Tracker", direct.toast.display(texts))
        assertEquals("Trails loaded: 7 points", trailsLoaded(7, null).display(texts))
        assertEquals("Trails loaded: 7 points, of tracker X, not shown on this map", trailsLoaded(7, "X").display(texts))
    }

    @Test
    fun aRefusedTrailFileNamesItsProblemAndTheExpectedFormat() {
        try {
            readMonitorTrails("""{"format":"GPS Sensor settings","formatVersion":1}""".byteInputStream())
            fail("A Sensor settings file was read as trails")
        } catch (e: SettingsFileException) {
            assertEquals(SettingsFileProblem.NOT_THIS_FORMAT, e.problem)
            assertEquals("Not a $MONITOR_TRAIL_FORMAT file", e.userText().display(texts))
        }
    }

    @Test
    fun theDayFilesToastListsEachProblemOrIsNotShown() {
        assertNull(dayFilesNotShownText(emptyList(), texts))
        val problems = listOf(
            UserTextArg.of(UserTextKey.DAY_FILE_WITHOUT_POINTS),
            SettingsFileException(SettingsFileProblem.NEWER_VERSION, MONITOR_TRAIL_FORMAT).userTextArg(),
            Exception("disk full").userTextArg()
        )
        assertEquals(
            "Not shown: a file without trail points, The file is from a newer app version; update the app first, disk full",
            dayFilesNotShownText(problems, texts)
        )
    }
}
