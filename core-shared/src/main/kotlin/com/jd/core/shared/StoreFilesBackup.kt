package com.jd.core.shared

import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/**
 * ISSUE-DEC30.0-O372: what the apps' key-value backup copies: whole store files under `files/datastore/`
 * ([BackupStoreFile]), one entity per file, keyed by the file's name. A key-value backup runs in the app's live
 * process; Auto Backup shut the guarding app down for each full backup.
 */
object StoreFilesBackup {

    /** [fileName]'s store under [filesDir], or null while it has none. */
    fun read(filesDir: File, fileName: String): ByteArray? =
        BackupStoreFile.location(filesDir, checkedName(fileName)).takeIf { it.isFile }?.readBytes()

    /** One line per file: its name and the SHA-256 of its content (`-` when absent); an unchanged state needs no backup. */
    fun state(contents: Map<String, ByteArray?>): String =
        contents.entries.sortedBy { it.key }.joinToString("\n") { (name, bytes) -> "$name ${bytes?.let(::sha256) ?: "-"}" }

    /** Writes [bytes] as [fileName]'s store through a temporary file and a rename, so a reader never sees half a file. */
    fun restore(filesDir: File, fileName: String, bytes: ByteArray) {
        val target = BackupStoreFile.location(filesDir, checkedName(fileName))
        val folder = target.parentFile!!
        folder.mkdirs()
        val temp = File(folder, "${target.name}.restoring")
        temp.writeBytes(bytes)
        try {
            Files.move(temp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    /** A backup entity's key names a store file only, never a path elsewhere. */
    private fun checkedName(name: String): String {
        require(name.isNotEmpty() && '/' !in name && '\\' !in name && name != "." && name != "..") { "Not a store file name: $name" }
        return name
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
