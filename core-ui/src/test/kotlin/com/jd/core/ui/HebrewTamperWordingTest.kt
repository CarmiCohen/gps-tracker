package com.jd.core.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** ISSUE-NOV25.22-O152: the Hebrew screens call a tamper suspicion "חשד לנגיעה", not "חבלה" (sabotage). */
class HebrewTamperWordingTest {

    private val hebrew = File("src/main/res/values-iw/strings.xml").readText(Charsets.UTF_8)

    @Test
    fun theTamperSuspicionIsATouchSuspicion() {
        assertFalse("no Hebrew text may say חבלה", "חבלה" in hebrew)
        assertTrue(hebrew.contains("<string name=\"text_alarm_tamper_suspected\">חשד לנגיעה</string>"))
    }
}
