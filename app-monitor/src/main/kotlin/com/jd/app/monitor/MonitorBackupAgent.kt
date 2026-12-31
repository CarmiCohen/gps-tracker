package com.jd.app.monitor

import com.jd.core.network.ForensicIdentityManager
import com.jd.core.network.StoreFilesBackupAgent

/** The Monitor's settings and pairing in a key-value backup, so no backup shuts the Monitor down (ISSUE-DEC30.0-O372). */
class MonitorBackupAgent : StoreFilesBackupAgent() {
    override val storeFiles = MONITOR_BACKUP_FILES
}

/** The store files the Monitor backs up to the cloud; the same as its cloud backup rules (`res/xml`). */
val MONITOR_BACKUP_FILES = listOf(MONITOR_SETTINGS_FILE, ForensicIdentityManager.FILE_NAME)
