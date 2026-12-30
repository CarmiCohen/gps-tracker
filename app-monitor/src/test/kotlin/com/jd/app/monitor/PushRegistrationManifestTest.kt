package com.jd.app.monitor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * ISSUE-DEC29.3-O370: the Monitor asks for its push token by FirebaseMessaging.register(), which refuses without the
 * installation-ID opt-in; losing the opt-in would leave the Monitor without pushes, its alarms by the relay only.
 */
class PushRegistrationManifestTest {

    private val ns = "http://schemas.android.com/apk/res/android"

    @Test
    fun theMonitorOptsInToTheInstallationIdRegistration() {
        val file = File("src/main/AndroidManifest.xml")
        assertTrue("The Monitor's manifest exists", file.isFile)
        val root = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder().parse(file).documentElement
        val application = root.getElementsByTagName("application").item(0) as Element
        val metaData = application.childElements("meta-data")
            .filter { it.getAttributeNS(ns, "name") == "firebase_messaging_installation_id_enabled" }
        assertEquals("One opt-in on the application", 1, metaData.size)
        assertEquals("The opt-in is on", "true", metaData.single().getAttributeNS(ns, "value"))
    }

    private fun Element.childElements(tag: String): List<Element> =
        (0 until childNodes.length).map { childNodes.item(it) }.filterIsInstance<Element>().filter { it.tagName == tag }
}
