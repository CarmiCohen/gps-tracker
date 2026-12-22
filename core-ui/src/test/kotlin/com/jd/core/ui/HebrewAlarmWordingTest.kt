package com.jd.core.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * ISSUE-DEC22.6-O262: the Hebrew alarm lines read "זוהה אור, בחיישן S-S21, ב-16:06:27 (האירוע הסתיים)": the Sensor
 * after a comma, an ended alarm at its time, and the sit alarm as a touch or sit on the seat.
 */
class HebrewAlarmWordingTest {

    private val hebrew = File("src/main/res/values-iw/strings.xml").readText(Charsets.UTF_8)

    private fun assertString(name: String, text: String) =
        assertTrue("$name: $text", hebrew.contains("<string name=\"$name\">$text</string>"))

    @Test
    fun anEndedAlarmTellsItsTimeAndThatTheEventEnded() {
        assertFalse("no Hebrew text may say נוקתה", "נוקתה" in hebrew)
        assertString("text_alarm_since", "%1\$s, מאז %2\$s")
        assertString("text_alarm_at_ended", "%1\$s, ב-%2\$s (האירוע הסתיים)")
    }

    @Test
    fun theSensorFollowsAComma() {
        assertString("text_named_light_alert", "זוהה אור, בחיישן %1\$s")
        assertString("text_named_acoustic_alert", "זוהה רעש, בחיישן %1\$s")
        assertString("text_named_vibration_alert", "זוהה רטט, בחיישן %1\$s")
        assertFalse("no named alarm without its comma", Regex("""text_named_\w+">[^<]*[^,] בחיישן %1\${'$'}s</string>""").containsMatchIn(hebrew))
    }

    @Test
    fun theSitAlarmIsATouchOrSitOnTheSeat() {
        assertString("text_alarm_sit_alert", "זוהתה נגיעה או ישיבה בחיישן")
        assertString("text_named_sit_alert", "זוהתה נגיעה או ישיבה ב%2\$s, בחיישן %1\$s")
    }
}
