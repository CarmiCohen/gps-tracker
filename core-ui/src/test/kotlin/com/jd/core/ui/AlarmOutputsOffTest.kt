package com.jd.core.ui

import com.jd.core.shared.AlertSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * ISSUE-DEC27.12-O348: the Siren and Red alert screen boxes moved to the ALARM page; the Alerts page shows a line
 * naming those that are off.
 */
class AlarmOutputsOffTest {

    @Test
    fun bothOnShowsNoLine() {
        assertTrue(alarmOutputsOff(AlertSettings(globalMute = false, alertScreen = true)).isEmpty())
    }

    @Test
    fun eachOffIsNamed() {
        assertEquals(listOf(R.string.alerts_siren), alarmOutputsOff(AlertSettings(globalMute = true, alertScreen = true)))
        assertEquals(listOf(R.string.alerts_red_alert_screen), alarmOutputsOff(AlertSettings(globalMute = false, alertScreen = false)))
        assertEquals(
            listOf(R.string.alerts_siren, R.string.alerts_red_alert_screen),
            alarmOutputsOff(AlertSettings(globalMute = true, alertScreen = false))
        )
    }

    @Test
    fun theBoxesAreOnTheAlarmPageOnly() {
        val code = File("src/main/kotlin/com/jd/core/ui/AlertSettingsComponents.kt").readText()
        val alerts = code.substringAfter("fun AlertManagementOverlay(").substringBefore("fun alarmOutputsOff(")
        val alarm = code.substringAfter("fun AlarmSoundOverlay(")
        listOf("R.string.alerts_siren)", "R.string.alerts_red_alert_screen)").forEach { label ->
            assertTrue("$label not on Alerts", label !in alerts)
            assertTrue("$label on the ALARM page", label in alarm)
        }
    }

    @Test
    fun thePageIsCalledAlarm() {
        val english = File("../app-monitor/src/main/res/values/strings.xml").readText(Charsets.UTF_8)
        val hebrew = File("../app-monitor/src/main/res/values-iw/strings.xml").readText(Charsets.UTF_8)
        assertTrue(english.contains("<string name=\"setup_siren\">ALARM</string>"))
        assertTrue(hebrew.contains("<string name=\"setup_siren\">אזעקה</string>"))
    }
}
