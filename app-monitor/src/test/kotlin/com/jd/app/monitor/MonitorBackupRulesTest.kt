package com.jd.app.monitor

import org.junit.Assert.assertEquals
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * ISSUE-DEC28.13-O363: the cloud backup holds the settings and the pairing only, never the trails database; a direct
 * transfer to a new phone still carries the trails.
 */
class MonitorBackupRulesTest {

    private val settingsOnly = setOf(
        "datastore/$MONITOR_SETTINGS_FILE",
        "datastore/forensic_identity.preferences_pb"
    )
    private val database = setOf("monitor_db", "monitor_db-wal", "monitor_db-shm")

    private fun root(path: String) = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File(path)).documentElement

    private fun includedPaths(section: Element): Set<String> {
        val includes = section.getElementsByTagName("include")
        return (0 until includes.length).map { (includes.item(it) as Element).getAttribute("path") }.toSet()
    }

    private fun section(root: Element, tag: String) = root.getElementsByTagName(tag).item(0) as Element

    @Test
    fun theCloudBackupHoldsNoTrails() {
        assertEquals(settingsOnly, includedPaths(section(root("src/main/res/xml/data_extraction_rules.xml"), "cloud-backup")))
    }

    @Test
    fun theLegacyBackupHoldsNoTrails() {
        assertEquals(settingsOnly, includedPaths(root("src/main/res/xml/backup_rules.xml")))
    }

    @Test
    fun aDeviceTransferCarriesTheTrails() {
        assertEquals(settingsOnly + database, includedPaths(section(root("src/main/res/xml/data_extraction_rules.xml"), "device-transfer")))
    }
}
