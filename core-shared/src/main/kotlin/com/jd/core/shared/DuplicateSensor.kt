package com.jd.core.shared

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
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

/**
 * The relay's word that [phones] phones are connected as the Sensor [sensorId] (ISSUE-DEC15.4-O243): sent to the room
 * when the count crosses one, and to each socket at its join, so one phone or none clears a shown warning.
 */
data class DuplicateSensorNotice(val sensorId: String, val phones: Int) {
    val isDuplicate: Boolean get() = phones > 1
}

/** What a relay count changes for a phone showing [DuplicateSensorChange] state (ISSUE-DEC15.4-O243). */
sealed interface DuplicateSensorChange {
    /** A new warning: the only change that sounds. */
    data class Raised(val notice: DuplicateSensorNotice) : DuplicateSensorChange
    /** The warning stays, with another phone count. */
    data class Changed(val notice: DuplicateSensorNotice) : DuplicateSensorChange
    /** The warning ends: one phone or none is left, or the phone follows or uses another ID now. */
    data class Cleared(val sensorId: String) : DuplicateSensorChange
    data object None : DuplicateSensorChange
}

/**
 * The change [notice] makes to the warning [shown] (null: none shown). A repeat of the shown warning, such as the count
 * sent again at a reconnect, is [DuplicateSensorChange.None], so the alarm sounds once per duplicate, not per rejoin.
 */
fun duplicateSensorChange(shown: DuplicateSensorNotice?, notice: DuplicateSensorNotice): DuplicateSensorChange = when {
    shown == null -> if (notice.isDuplicate) DuplicateSensorChange.Raised(notice) else DuplicateSensorChange.None
    shown.sensorId != notice.sensorId ->
        if (notice.isDuplicate) DuplicateSensorChange.Raised(notice) else DuplicateSensorChange.Cleared(shown.sensorId)
    !notice.isDuplicate -> DuplicateSensorChange.Cleared(shown.sensorId)
    notice.phones != shown.phones -> DuplicateSensorChange.Changed(notice)
    else -> DuplicateSensorChange.None
}

/** The warning shown after this change, from [shown] before it. */
fun DuplicateSensorChange.shownAfter(shown: DuplicateSensorNotice?): DuplicateSensorNotice? = when (this) {
    is DuplicateSensorChange.Raised -> notice
    is DuplicateSensorChange.Changed -> notice
    is DuplicateSensorChange.Cleared -> null
    DuplicateSensorChange.None -> shown
}

/**
 * The two-Sensors warning a phone shows (ISSUE-DEC15.4-O243): [shown] drives the app's banner, [apply] tells the caller
 * what to announce. Kept in each app's process-wide state, so a screen opened later still sees the banner.
 */
class DuplicateSensorState {
    private val _shown = MutableStateFlow<DuplicateSensorNotice?>(null)
    val shown: StateFlow<DuplicateSensorNotice?> = _shown

    @Synchronized
    fun apply(notice: DuplicateSensorNotice): DuplicateSensorChange {
        val change = duplicateSensorChange(_shown.value, notice)
        _shown.value = change.shownAfter(_shown.value)
        return change
    }

    /** Drops the warning without an announcement, as when the phone leaves the relay and can no longer follow it. */
    @Synchronized
    fun forget() {
        _shown.value = null
    }
}

/** The event both apps log when the warning ends (ISSUE-DEC15.4-O243). */
fun duplicateSensorClearedMessage(sensorId: String): String = "Only one phone is connected as the Sensor '$sensorId' again"

/** The warning both apps show and log for [notice] (ISSUE-DEC15.4-O243). */
fun duplicateSensorMessage(notice: DuplicateSensorNotice): String =
    "${notice.phones} phones are connected as the Sensor '${notice.sensorId}': their rows mix. " +
        "Give each Sensor phone its own ID (Sensor app: Setup, Settings, Manual Device ID Setup)."
