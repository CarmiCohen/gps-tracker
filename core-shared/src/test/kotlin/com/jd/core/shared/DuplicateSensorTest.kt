package com.jd.core.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** ISSUE-DEC15.4-O243: the install token that tells two Sensor phones under one ID apart, and their warning. */
class DuplicateSensorTest {

    @get:Rule val folder = TemporaryFolder()

    @Test
    fun tokenIsCreatedOnceAndKept() {
        val file = File(folder.root, "no_backup/${InstallToken.FILE_NAME}")
        val first = InstallToken.readOrCreate(file)
        assertTrue(first.isNotBlank())
        assertEquals("A reconnect or restart sends the same token", first, InstallToken.readOrCreate(file))
    }

    @Test
    fun anotherInstallGetsAnotherToken() {
        val a = InstallToken.readOrCreate(File(folder.newFolder("a"), InstallToken.FILE_NAME))
        val b = InstallToken.readOrCreate(File(folder.newFolder("b"), InstallToken.FILE_NAME))
        assertNotEquals(a, b)
    }

    @Test
    fun anEmptyFileGetsANewToken() {
        val file = folder.newFile(InstallToken.FILE_NAME)
        val token = InstallToken.readOrCreate(file)
        assertTrue(token.isNotBlank())
        assertEquals(token, file.readText())
    }

    @Test
    fun warningNamesTheIdAndTheCount() {
        val message = duplicateSensorMessage(DuplicateSensorNotice("T", 2))
        assertTrue(message, message.startsWith("2 phones are connected as the Sensor 'T'"))
        assertTrue(message, message.contains("Manual Device ID Setup"))
    }
}
