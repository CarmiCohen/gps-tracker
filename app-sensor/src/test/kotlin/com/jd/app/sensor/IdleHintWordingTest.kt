package com.jd.app.sensor

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** ISSUE-DEC27.12-O347: the locked screen hints a tap in both languages, without naming the Sensor. */
class IdleHintWordingTest {

    private fun strings(folder: String) = File("src/main/res/$folder/strings.xml").readText(Charsets.UTF_8)

    private fun hint(folder: String) =
        Regex("<string name=\"sensor_idle_hint\">(.*?)</string>").find(strings(folder))?.groupValues?.get(1)

    @Test
    fun theHintSaysTapToContinue() {
        assertTrue(hint("values") == "Tap to continue")
        assertTrue(hint("values-iw") == "הקש להמשך")
    }

    @Test
    fun theHintNamesNoSensor() {
        listOf("values", "values-iw").forEach { folder ->
            val text = requireNotNull(hint(folder)) { "No hint in $folder" }
            listOf("sensor", "סנסור", "חיישן").forEach { word ->
                assertFalse("$folder: $text", text.contains(word, ignoreCase = true))
            }
        }
    }
}
