package com.jd.core.ui

import com.jd.core.shared.UserTextKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * ISSUE-DEC23.13-O280: the Alerts & Sensors row of the Sensor's silence names the Sensor, not a "peer", on the
 * screen and in the settings' Events line, in both languages.
 */
class SensorConnectionRowTest {

    private fun strings(folder: String) = File("src/main/res/$folder/strings.xml").readText(Charsets.UTF_8)

    private fun assertString(xml: String, name: String, text: String) =
        assertTrue("$name: $text", xml.contains("<string name=\"$name\">$text</string>"))

    @Test
    fun theRowNamesTheSensorInEnglish() {
        val english = strings("values")
        assertString(english, "alerts_peer_connection", "Sensor Connection Offline")
        assertString(english, "text_setting_server_connection", "Sensor Connection Offline")
        assertEquals("Sensor Connection Offline", UserTextKey.SETTING_SERVER_CONNECTION.english)
        assertFalse("no text calls the Sensor a peer", Regex(">[^<]*\\bPeer Connection\\b").containsMatchIn(english))
    }

    @Test
    fun theRowNamesTheSensorInHebrew() {
        val hebrew = strings("values-iw")
        assertString(hebrew, "alerts_peer_connection", "החיבור לחיישן מנותק")
        assertString(hebrew, "text_setting_server_connection", "החיבור לחיישן מנותק")
        assertFalse("no text calls the Sensor a peer", "לעמית" in hebrew)
    }
}
