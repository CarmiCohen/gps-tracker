package com.jd.core.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** ISSUE-DEC27.16-O352 (5): the Sensor keeps its Monitors' push tokens for the relay's next start. */
class MonitorPushTokensTest {
    @get:Rule val folder = TemporaryFolder()

    private fun file() = File(folder.root, "noBackup/${MonitorPushTokens.FILE_NAME}")

    @Test
    fun theTokensKeptAreReadBackForTheSameSensor() {
        MonitorPushTokens.write(file(), "X", listOf("token-a", "token-b:c_d-e"))
        assertEquals(listOf("token-a", "token-b:c_d-e"), MonitorPushTokens.read(file(), "X"))
        assertFalse("no temporary file is left", File(file().path + ".new").exists())
    }

    @Test
    fun aNewListReplacesTheOldOneWhole() {
        MonitorPushTokens.write(file(), "X", listOf("token-a", "token-b"))
        MonitorPushTokens.write(file(), "X", listOf("token-b"))
        assertEquals(listOf("token-b"), MonitorPushTokens.read(file(), "X"))
        MonitorPushTokens.write(file(), "X", emptyList())
        assertEquals(emptyList<String>(), MonitorPushTokens.read(file(), "X"))
    }

    @Test
    fun tokensKeptForAnotherSensorIdAreNotNamed() {
        MonitorPushTokens.write(file(), "X", listOf("token-a"))
        assertEquals("the user chose another ID: its Monitors are others", emptyList<String>(), MonitorPushTokens.read(file(), "T"))
    }

    @Test
    fun aMissingOrDamagedFileGivesNoTokens() {
        assertEquals(emptyList<String>(), MonitorPushTokens.read(file(), "X"))
        file().parentFile!!.mkdirs()
        file().writeText("X\n\n  token-a  \nnot a token\ntoken-a\n")
        assertEquals("blank, spaced and repeated lines are skipped", listOf("token-a"), MonitorPushTokens.read(file(), "X"))
        MonitorPushTokens.write(file(), "X", listOf("token-b", "two words", "", "token-b"))
        assertEquals(listOf("token-b"), MonitorPushTokens.read(file(), "X"))
    }
}
