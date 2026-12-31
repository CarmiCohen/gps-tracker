package com.jd.core.shared

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** ISSUE-DEC30.0-O372: the key-value backup copies whole store files and restores them where DataStore opens them. */
class StoreFilesBackupTest {

    private val filesDir: File = Files.createTempDirectory("store-backup").toFile()
    private val name = "settings.preferences_pb"

    @After
    fun cleanUp() {
        filesDir.deleteRecursively()
    }

    @Test
    fun aMissingStoreReadsAsNull() {
        assertNull(StoreFilesBackup.read(filesDir, name))
    }

    @Test
    fun aRestoredStoreIsWhereDataStoreOpensItAndReadsBack() {
        StoreFilesBackup.restore(filesDir, name, byteArrayOf(1, 2, 3))
        assertArrayEquals(byteArrayOf(1, 2, 3), BackupStoreFile.location(filesDir, name).readBytes())
        assertArrayEquals(byteArrayOf(1, 2, 3), StoreFilesBackup.read(filesDir, name))
    }

    @Test
    fun aRestoreReplacesTheStoreAndLeavesNoTemporaryFile() {
        StoreFilesBackup.restore(filesDir, name, byteArrayOf(1))
        StoreFilesBackup.restore(filesDir, name, byteArrayOf(9, 9))
        assertArrayEquals(byteArrayOf(9, 9), StoreFilesBackup.read(filesDir, name))
        assertEquals(listOf(name), File(filesDir, BackupStoreFile.DIRECTORY).list()!!.toList())
    }

    @Test
    fun theStateChangesOnlyWithTheContent() {
        val first = StoreFilesBackup.state(mapOf(name to byteArrayOf(1), "id" to null))
        assertEquals(first, StoreFilesBackup.state(mapOf("id" to null, name to byteArrayOf(1))))
        assertNotEquals(first, StoreFilesBackup.state(mapOf(name to byteArrayOf(2), "id" to null)))
        assertNotEquals(first, StoreFilesBackup.state(mapOf(name to byteArrayOf(1), "id" to byteArrayOf())))
    }

    @Test
    fun anEntityKeyNamingAPathIsRefused() {
        for (bad in listOf("../evil", "a/b", "a\\b", "..", ".", "")) {
            val refused = runCatching { StoreFilesBackup.restore(filesDir, bad, byteArrayOf(1)) }.isFailure
            assertEquals("'$bad' refused", true, refused)
        }
        assertFalse(File(filesDir.parentFile, "evil").exists())
    }
}
