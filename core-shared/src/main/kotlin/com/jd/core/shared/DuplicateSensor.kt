package com.jd.core.shared

import java.io.File
import java.util.UUID

/**
 * This installation's token, sent by the Sensor with its join so the relay can tell two phones under one ID from one
 * phone reconnecting over a half-open old socket (ISSUE-DEC15.4-O243). It lives in [file], which must be outside Auto
 * Backup and settings export (the app's `noBackupFilesDir`), so a restored or imported second phone gets its own.
 */
object InstallToken {
    const val FILE_NAME = "install_token"

    /** The token kept in [file], created on the first call. */
    @Synchronized
    fun readOrCreate(file: File): String {
        val kept = runCatching { file.readText().trim() }.getOrNull()
        if (!kept.isNullOrEmpty()) return kept
        val token = UUID.randomUUID().toString()
        file.parentFile?.mkdirs()
        file.writeText(token)
        return token
    }
}

/** The relay's word that [phones] phones are connected as the Sensor [sensorId] (ISSUE-DEC15.4-O243). */
data class DuplicateSensorNotice(val sensorId: String, val phones: Int)

/** The warning both apps show and log for [notice] (ISSUE-DEC15.4-O243). */
fun duplicateSensorMessage(notice: DuplicateSensorNotice): String =
    "${notice.phones} phones are connected as the Sensor '${notice.sensorId}': their rows mix. " +
        "Give each Sensor phone its own ID (Sensor app: Setup, Settings, Manual Device ID Setup)."
