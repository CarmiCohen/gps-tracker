package com.jd.app.monitor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * ISSUE-DEC27.16-O354: the Monitor's session, its pushes, its boot start and the alarm screen are direct-boot aware, so
 * a reboot does not leave the Monitor dead until the first unlock; the settings it reads are in device-protected backup.
 */
class DirectBootManifestTest {

    private val ns = "http://schemas.android.com/apk/res/android"

    private fun xml(path: String) = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        .newDocumentBuilder().parse(File(path)).documentElement

    private fun components(root: Element): Map<String, Element> {
        val application = root.getElementsByTagName("application").item(0) as Element
        val children = application.childNodes
        return (0 until children.length).mapNotNull { children.item(it) as? Element }
            .associateBy { it.getAttributeNS(ns, "name") }
    }

    @Test
    fun theSessionPathRunsBeforeTheFirstUnlock() {
        val components = components(xml("src/main/AndroidManifest.xml"))
        for (name in listOf(".MonitorSessionService", ".MonitorMessagingService", ".MonitorBootReceiver", ".AlarmActionReceiver", ".AlarmOverlayActivity")) {
            assertEquals("$name direct-boot aware", "true", components.getValue(name).getAttributeNS(ns, "directBootAware"))
        }
    }

    @Test
    fun theBootReceiverHearsTheLockedBoot() {
        val receiver = components(xml("src/main/AndroidManifest.xml")).getValue(".MonitorBootReceiver")
        val actions = receiver.getElementsByTagName("action")
        val names = (0 until actions.length).map { (actions.item(it) as Element).getAttributeNS(ns, "name") }.toSet()
        assertEquals("The manifest and the receiver start on the same broadcasts", MonitorBootReceiver.START_ACTIONS, names)
        assertTrue("android.intent.action.LOCKED_BOOT_COMPLETED" in names)
    }

    @Test
    fun theSettingsAreBackedUpFromDeviceProtectedStorage() {
        for (path in listOf("src/main/res/xml/backup_rules.xml", "src/main/res/xml/data_extraction_rules.xml")) {
            val includes = xml(path).getElementsByTagName("include")
            val settings = (0 until includes.length).map { includes.item(it) as Element }
                .filter { it.getAttribute("path") == "datastore/$MONITOR_SETTINGS_FILE" }
            assertTrue("$path names the settings", settings.isNotEmpty())
            settings.forEach { assertEquals("$path: the settings' domain", "device_file", it.getAttribute("domain")) }
        }
    }
}
