package com.jd.core.network

import android.app.backup.BackupAgent
import android.app.backup.BackupDataInput
import android.app.backup.BackupDataOutput
import android.app.backup.BackupManager
import android.content.Context
import android.os.ParcelFileDescriptor
import com.jd.core.shared.StoreFilesBackup
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * ISSUE-DEC30.0-O372: a key-value backup of an app's settings and pairing stores. Android shuts an app down for each
 * Auto Backup, even a guarding one in its foreground service; a key-value backup runs in the live process.
 * The default full-backup methods stay, with the manifest's file rules, for a direct transfer to a new phone and for a
 * cloud copy made by Auto Backup before this agent.
 */
abstract class StoreFilesBackupAgent : BackupAgent() {

    /** The store files under device-protected `files/datastore/`, as the backup rules name them. */
    protected abstract val storeFiles: List<String>

    private val storeDir get() = createDeviceProtectedStorageContext().filesDir

    override fun onBackup(oldState: ParcelFileDescriptor?, data: BackupDataOutput, newState: ParcelFileDescriptor) {
        val dir = storeDir
        val contents = storeFiles.associateWith { StoreFilesBackup.read(dir, it) }
        val state = StoreFilesBackup.state(contents)
        if (oldState == null || readState(oldState) != state) {
            for ((name, bytes) in contents) {
                if (bytes == null) {
                    data.writeEntityHeader(name, -1) // a store no longer there leaves the backup too
                } else {
                    data.writeEntityHeader(name, bytes.size)
                    data.writeEntityData(bytes, bytes.size)
                }
            }
        }
        writeState(newState, state)
    }

    /** Runs when the app is installed, before any of its stores is open, so DataStore reads the restored files. */
    override fun onRestore(data: BackupDataInput, appVersionCode: Int, newState: ParcelFileDescriptor) {
        val dir = storeDir
        while (data.readNextHeader()) {
            val name = data.key
            if (name in storeFiles && data.dataSize >= 0) {
                val bytes = ByteArray(data.dataSize)
                data.readEntityData(bytes, 0, bytes.size)
                StoreFilesBackup.restore(dir, name, bytes)
            } else {
                data.skipEntityData()
            }
        }
        writeState(newState, StoreFilesBackup.state(storeFiles.associateWith { StoreFilesBackup.read(dir, it) }))
    }

    // The descriptors belong to the Backup Manager: read and written, never closed here.
    private fun readState(fd: ParcelFileDescriptor): String =
        FileInputStream(fd.fileDescriptor).readBytes().toString(Charsets.UTF_8)

    private fun writeState(fd: ParcelFileDescriptor, state: String) =
        FileOutputStream(fd.fileDescriptor).write(state.toByteArray(Charsets.UTF_8))

    companion object {
        /** Asks Android for a key-value backup at once and on every change of [stores], while [scope] lives. */
        fun requestOnChanges(context: Context, scope: CoroutineScope, vararg stores: Flow<Unit>): Job {
            val manager = BackupManager(context.applicationContext)
            return merge(*stores).onEach { manager.dataChanged() }.launchIn(scope)
        }
    }
}
