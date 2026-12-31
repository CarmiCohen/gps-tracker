package com.jd.app.sensor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * ISSUE-DEC30.0-O372: the Sensor backs up by its key-value agent, which Android runs without shutting the Sensor down,
 * never by Auto Backup; the agent copies the files the backup rules name, which stay for old cloud copies and transfers.
 */
class SensorBackupAgentManifestTest {

    private val ns = "http://schemas.android.com/apk/res/android"

    private fun xml(path: String) = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        .newDocumentBuilder().parse(File(path)).documentElement

    private val application by lazy { xml("src/main/AndroidManifest.xml").getElementsByTagName("application").item(0) as Element }

    private fun storeFiles(root: Element): Set<String> {
        val includes = root.getElementsByTagName("include")
        return (0 until includes.length).map { (includes.item(it) as Element).getAttribute("path").removePrefix("datastore/") }.toSet()
    }

    @Test
    fun theKeyValueAgentBacksUpNotAutoBackup() {
        assertEquals(".SensorBackupAgent", application.getAttributeNS(ns, "backupAgent"))
        assertEquals("true", application.getAttributeNS(ns, "allowBackup"))
        assertNotEquals("Auto Backup would shut the Sensor down", "true", application.getAttributeNS(ns, "fullBackupOnly"))
    }

    @Test
    fun theFileRulesStayForOldCloudCopiesAndTransfers() {
        assertEquals("@xml/backup_rules", application.getAttributeNS(ns, "fullBackupContent"))
        assertEquals("@xml/data_extraction_rules", application.getAttributeNS(ns, "dataExtractionRules"))
    }

    @Test
    fun theAgentCopiesTheFilesTheRulesName() {
        val agent = SENSOR_BACKUP_FILES.toSet()
        assertEquals(setOf(SensorDataStore.FILE_NAME, "forensic_identity.preferences_pb"), agent)
        assertEquals(agent, storeFiles(xml("src/main/res/xml/backup_rules.xml")))
        val cloud = xml("src/main/res/xml/data_extraction_rules.xml").getElementsByTagName("cloud-backup").item(0) as Element
        assertEquals(agent, storeFiles(cloud))
    }
}
