package com.jd.core.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** ISSUE-DEC27.16-O352 (29): neither app may open a cleartext connection; the relay is reached by https and wss only. */
class CleartextManifestTest {

    private val ns = "http://schemas.android.com/apk/res/android"

    private fun application(path: String): Element {
        val file = File("../$path")
        assertTrue("$path exists", file.isFile)
        val root = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder().parse(file).documentElement
        return root.getElementsByTagName("application").item(0) as Element
    }

    @Test
    fun bothAppsForbidCleartextTraffic() {
        for (app in listOf("app-sensor", "app-monitor")) {
            val application = application("$app/src/main/AndroidManifest.xml")
            assertEquals("$app: usesCleartextTraffic", "false", application.getAttributeNS(ns, "usesCleartextTraffic"))
            assertEquals("$app: no network security config to reopen cleartext", "", application.getAttributeNS(ns, "networkSecurityConfig"))
        }
    }
}
