package com.jd.core.shared

import java.io.File

/**
 * The push tokens of the Monitors following this Sensor, as the relay last sent them (ISSUE-DEC27.16-O352 (5)). The
 * Sensor names them in each join, so a restarted relay can push to a Monitor whose session is dead. The file must be
 * in the device-protected `noBackupFilesDir`: read before the first unlock after a reboot, never carried to another
 * phone. Its first line is the Sensor ID the tokens belong to, then one token a line.
 */
object MonitorPushTokens {
    const val FILE_NAME = "monitor_push_tokens"

    /** The tokens kept for [sensorId]; none when the file is missing, unreadable or kept for another Sensor ID. */
    @Synchronized
    fun read(file: File, sensorId: String): List<String> {
        val lines = runCatching { file.readLines() }.getOrNull() ?: return emptyList()
        if (lines.firstOrNull()?.trim() != sensorId) return emptyList()
        return lines.drop(1).map { it.trim() }.filter(::isToken).distinct()
    }

    /** Keeps [tokens] for [sensorId], replacing the file whole, so a write cut short leaves the old list. */
    @Synchronized
    fun write(file: File, sensorId: String, tokens: List<String>) {
        file.parentFile?.mkdirs()
        val next = File(file.path + ".new")
        next.writeText((listOf(sensorId) + tokens.filter(::isToken).distinct()).joinToString("\n", postfix = "\n"))
        if (!next.renameTo(file)) {
            file.delete()
            next.renameTo(file)
        }
    }

    /** A token is one line without spaces: an FCM token is letters, digits and `-_:`. */
    private fun isToken(token: String): Boolean = token.isNotEmpty() && token.length <= 4096 && token.none { it.isWhitespace() }
}
