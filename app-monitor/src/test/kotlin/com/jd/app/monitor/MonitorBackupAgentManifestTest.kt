package com.jd.app.monitor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * ISSUE-DEC30.0-O372: the Monitor backs up by its key-value agent, which Android runs without shutting the Monitor
 * down, never by Auto Backup; the agent copies the files the cloud rules name, which stay for old cloud copies.
 */
class MonitorBackupAgentManifestTest {

    private val ns = "http://schemas.android.com/apk/res/android"

    private fun xml(path: String) = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        .newDocumentBuilder().parse(File(path)).documentElement

    private val application by lazy { xml("src/main/AndroidManifest.xml").getElementsByTagName("application").item(0) as Element }

    private fun storeFiles(root: Element): Set<String> {
        val includes = root.getElementsByTagName("include")
        return (0 until includes.length).map { includes.item(it) as Element }
            .filter { it.getAttribute("path").startsWith("datastore/") }
            .map { it.getAttribute("path").removePrefix("datastore/") }.toSet()
    }

    @Test
    fun theKeyValueAgentBacksUpNotAutoBackup() {
        assertEquals(".MonitorBackupAgent", application.getAttributeNS(ns, "backupAgent"))
        assertEquals("true", application.getAttributeNS(ns, "allowBackup"))
        assertNotEquals("Auto Backup would shut the Monitor down", "true", application.getAttributeNS(ns, "fullBackupOnly"))
    }

    @Test
    fun theFileRulesStayForOldCloudCopiesAndTransfers() {
        assertEquals("@xml/backup_rules", application.getAttributeNS(ns, "fullBackupContent"))
        assertEquals("@xml/data_extraction_rules", application.getAttributeNS(ns, "dataExtractionRules"))
    }

    @Test
    fun theAgentCopiesTheFilesTheCloudRulesName() {
        val agent = MONITOR_BACKUP_FILES.toSet()
        assertEquals(setOf(MONITOR_SETTINGS_FILE, "forensic_identity.preferences_pb"), agent)
        assertEquals(agent, storeFiles(xml("src/main/res/xml/backup_rules.xml")))
        val cloud = xml("src/main/res/xml/data_extraction_rules.xml").getElementsByTagName("cloud-backup").item(0) as Element
        assertEquals(agent, storeFiles(cloud))
    }
}
