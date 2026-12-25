package com.jd.app.monitor

import com.jd.core.shared.AlertSettings
import com.jd.core.shared.SensorFault
import com.jd.core.shared.SensorSetupItem
import com.jd.core.shared.SensorSetupReport
import com.jd.core.ui.StringsXmlTexts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Chapter 189 (ISSUE-NOV10.8-O83 part 2, ISSUE-NOV15.2-O97): the Monitor warns about what the Sensor phone lacks, as
 * the Sensor reports it, and shows whether the Sensor applies this Monitor's detection settings; the words from
 * strings.xml (ISSUE-NOV25.22-O152).
 */
class SensorSetupWarningsTest {

    private val settings = AlertSettings(sensorRevision = 10L)
    private val texts = StringsXmlTexts(listOf(R.string::class.java, com.jd.core.ui.R.string::class.java), listOf("app-monitor", "core-ui"))

    private fun warnings(report: SensorSetupReport?, settings: AlertSettings = this.settings) = sensorSetupWarnings(report, settings, texts)

    @Test
    fun `no report and a complete report give no warning`() {
        assertTrue(warnings(null).isEmpty())
        assertTrue(warnings(SensorSetupReport(trackerId = "T")).isEmpty())
    }

    @Test
    fun `each missing item and each fault is one line, items first`() {
        val report = SensorSetupReport(
            trackerId = "T",
            missing = listOf(SensorSetupItem.BACKGROUND_LOCATION, SensorSetupItem.BATTERY_UNRESTRICTED),
            faults = listOf(SensorFault.LOCATION_NEEDS_TAP)
        )
        assertEquals(
            listOf(
                "Location 'Allow all the time': missing",
                "Battery 'Unrestricted': missing",
                "Location is off since the Sensor phone restarted: tap its notification or open the Sensor app"
            ),
            warnings(report)
        )
    }

    /** ISSUE-NOV25.22-O152: a page name is quoted in the Sensor phone's system language, the sentence in the Monitor's. */
    @Test
    fun `an item's page name follows the Sensor phone's language`() {
        val report = SensorSetupReport(
            trackerId = "T", missing = listOf(SensorSetupItem.BACKGROUND_LOCATION, SensorSetupItem.SAMSUNG_NEVER_SLEEPING), language = "iw"
        )
        assertEquals(
            listOf("Location 'כן, כל הזמן': missing", "Samsung 'לעולם אין להפעיל אפליקציות שינה אוטומטית': missing"),
            warnings(report)
        )
    }

    @Test
    fun `a microphone problem is a warning only while noise detection is switched on`() {
        // Since ISSUE-NOV25.9-O140 the microphone's own choice, `Use microphone`, decides, not the noise alarm's switch.
        val report = SensorSetupReport(
            trackerId = "T",
            missing = listOf(SensorSetupItem.MICROPHONE, SensorSetupItem.NOTIFICATIONS),
            faults = listOf(SensorFault.MICROPHONE_SILENCED, SensorFault.LOCATION_NEEDS_TAP)
        )
        assertEquals(4, warnings(report).size)
        assertEquals(
            listOf("Notifications: missing", SensorFault.LOCATION_NEEDS_TAP.text),
            warnings(report, settings.copy(useMicrophone = false))
        )
        assertEquals("A silent noise alarm still listens", 4, warnings(report, settings.copy(acousticAlert = false)).size)
        SensorFault.entries.filter { it.isMicrophone }.forEach { fault ->
            assertTrue("$fault", warnings(SensorSetupReport(faults = listOf(fault)), settings.copy(useMicrophone = false)).isEmpty())
        }
    }

    /** Chapter 237 (ISSUE-NOV22.4-O130); the light alarm's switch decides only the red alert (ISSUE-DEC25.2-O316). */
    @Test
    fun `a missing light sensor is a warning whatever the light alarm's switch`() {
        val report = SensorSetupReport(trackerId = "T", faults = listOf(SensorFault.NO_LIGHT_SENSOR))
        assertEquals(listOf("The Sensor phone has no light sensor"), warnings(report))
        assertEquals(listOf("The Sensor phone has no light sensor"), warnings(report, settings.copy(lightAlert = false)))
        assertEquals("Noise off does not hide it", 1, warnings(report, settings.copy(useMicrophone = false)).size)
    }

    @Test
    fun `the warning line counts the items`() {
        assertEquals("SENSOR PHONE: 1 ITEM NEEDS ATTENTION", sensorSetupLineText(1, texts))
        assertEquals("SENSOR PHONE: 3 ITEMS NEED ATTENTION", sensorSetupLineText(3, texts))
    }

    @Test
    fun `the setup line of the info dialog`() {
        assertEquals("Sensor phone setup: not reported yet", sensorSetupStatusText(null, 0, texts))
        assertEquals("Sensor phone setup: complete", sensorSetupStatusText(SensorSetupReport(trackerId = "T"), 0, texts))
        assertEquals("Sensor phone setup: 2 to fix", sensorSetupStatusText(SensorSetupReport(trackerId = "T"), 2, texts))
    }

    @Test
    fun `the detection settings line tells whether the Sensor applies this Monitor's revision`() {
        assertEquals("Sensor detection settings: not reported yet", sensorBehaviourStatusText(null, 10L, texts))
        assertEquals("Sensor detection settings: applied", sensorBehaviourStatusText(SensorSetupReport(behaviourRevision = 10L), 10L, texts))
        assertEquals("Sensor detection settings: not applied yet", sensorBehaviourStatusText(SensorSetupReport(behaviourRevision = 9L), 10L, texts))
        assertEquals(
            "Sensor detection settings: newer ones from another Monitor are in use",
            sensorBehaviourStatusText(SensorSetupReport(behaviourRevision = 11L), 10L, texts)
        )
    }
}
