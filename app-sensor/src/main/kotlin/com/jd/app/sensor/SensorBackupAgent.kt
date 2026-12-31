package com.jd.app.sensor

import com.jd.core.network.ForensicIdentityManager
import com.jd.core.network.StoreFilesBackupAgent

/** The Sensor's settings and pairing in a key-value backup, so no backup shuts the guarding Sensor down (ISSUE-DEC30.0-O372). */
class SensorBackupAgent : StoreFilesBackupAgent() {
    override val storeFiles = SENSOR_BACKUP_FILES
}

/** The store files the Sensor backs up; the same as its backup rules (`res/xml`). */
val SENSOR_BACKUP_FILES = listOf(SensorDataStore.FILE_NAME, ForensicIdentityManager.FILE_NAME)
