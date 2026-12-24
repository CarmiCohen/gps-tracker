package com.jd.core.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * ISSUE-NOV25.22-O152, ISSUE-DEC24.11-O304: the Hebrew screens of every module call a tamper suspicion "נגיעה",
 * never "חבלה" (sabotage).
 */
class HebrewTamperWordingTest {

    private fun hebrew(module: String) = File("../$module/src/main/res/values-iw/strings.xml").readText(Charsets.UTF_8)

    @Test
    fun theTamperSuspicionIsATouchSuspicion() {
        assertTrue(hebrew("core-ui").contains("<string name=\"text_alarm_tamper_suspected\">חשד לנגיעה</string>"))
    }

    @Test
    fun noModuleSaysSabotage() {
        listOf("core-ui", "app-monitor", "app-sensor").forEach { module ->
            assertFalse("no Hebrew text of $module may say חבלה", "חבלה" in hebrew(module))
        }
    }

    @Test
    fun theMonitorsTamperChipSaysTouch() {
        assertTrue(hebrew("app-monitor").contains("<string name=\"chip_tamper\">נגיעה</string>"))
    }
}
