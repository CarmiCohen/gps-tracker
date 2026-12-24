package com.jd.core.ui

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * ISSUE-DEC25.16-O309: the Monitor's map button that centers on the Monitor phone itself says "אני" in Hebrew.
 */
class HebrewMapButtonWordingTest {

    private val hebrew = File("../app-monitor/src/main/res/values-iw/strings.xml").readText(Charsets.UTF_8)

    @Test
    fun theOwnPositionButtonSaysMe() {
        assertTrue(hebrew.contains("<string name=\"map_local\">אני</string>"))
    }
}
