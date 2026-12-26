package com.jd.core.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * ISSUE-DEC22.6-O262: the Hebrew alarm lines read "אור בחיישן S-S21, ב-16:06:27 (האירוע הסתיים)": the Sensor
 * named without a comma (ISSUE-DEC26.3-O331), an ended alarm at its time, and the sit alarm as a touch or sit on the seat. ISSUE-DEC24.10-O301: no
 * alarm line starts with "Alarm:" or says "detected", in either language.
 */
class HebrewAlarmWordingTest {

    private val hebrew = File("src/main/res/values-iw/strings.xml").readText(Charsets.UTF_8)

    private val english = File("src/main/res/values/strings.xml").readText(Charsets.UTF_8)

    private fun assertString(name: String, text: String) =
        assertTrue("$name: $text", hebrew.contains("<string name=\"$name\">$text</string>"))

    /** The alarm lines' strings: titles, named titles, raised, silent, switched-off and violation lines. */
    private fun alarmLines(xml: String): List<String> =
        Regex("""<string name="text_(alarm_\w+|named_\w+|detected_alarm_off|violation_detected)">([^<]*)</string>""")
            .findAll(xml).map { it.groupValues[2] }.toList()

    @Test
    fun noAlarmLineSaysAlarmOrDetected() {
        assertTrue(alarmLines(english).size > 30)
        alarmLines(english).forEach { line ->
            assertFalse(line, line.startsWith("Alarm:"))
            assertFalse(line, Regex("""\bdetected\b""", RegexOption.IGNORE_CASE).containsMatchIn(line))
        }
        alarmLines(hebrew).forEach { line ->
            assertFalse(line, line.startsWith("אזעקה:"))
            assertFalse(line, Regex("""(^|\s)זוהת?ה""").containsMatchIn(line))
        }
    }

    @Test
    fun anEndedAlarmTellsItsTimeAndThatTheEventEnded() {
        assertFalse("no Hebrew text may say נוקתה", "נוקתה" in hebrew)
        assertString("text_alarm_since", "%1\$s, מאז %2\$s")
        assertString("text_alarm_at_ended", "%1\$s, ב-%2\$s (האירוע הסתיים)")
    }

    @Test
    fun theSensorFollowsWithoutAComma() {
        assertString("text_named_light_alert", "אור בחיישן %1\$s")
        assertString("text_named_acoustic_alert", "רעש בחיישן %1\$s")
        assertString("text_named_vibration_alert", "רטט בחיישן %1\$s")
        assertFalse("no named alarm with a comma before the Sensor", Regex("""text_named_\w+">[^<]*, בחיישן %1\${'$'}s</string>""").containsMatchIn(hebrew))
    }

    @Test
    fun theSitAlarmIsATouchOrSitOnTheSeat() {
        assertString("text_alarm_sit_alert", "נגיעה או ישיבה בחיישן")
        assertString("text_named_sit_alert", "נגיעה או ישיבה ב%2\$s בחיישן %1\$s")
    }
}
