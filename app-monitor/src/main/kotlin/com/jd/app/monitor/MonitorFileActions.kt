package com.jd.app.monitor

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.jd.core.shared.EventLevel
import com.jd.core.shared.EventLog
import com.jd.core.shared.FILE_SAVED_LEVEL
import com.jd.core.shared.SETTINGS_EVENT_LEVEL
import com.jd.core.shared.USER_ACTION_LEVEL
import com.jd.core.shared.UserText
import com.jd.core.shared.UserTextArg
import com.jd.core.shared.UserTextKey
import com.jd.core.shared.settingsFileName
import com.jd.core.shared.userText
import com.jd.core.shared.userTextArg
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The Monitor's files (ISSUE-DEC27.16-O352 (19)): the settings file, the map's trail file, the saved days viewed on the
 * map and the daily archive's folder; each outcome shown once as a toast.
 */
class MonitorFileActions(
    private val scope: CoroutineScope,
    private val context: Context,
    private val dataStore: MonitorDataStore,
    private val eventLog: EventLog,
    private val settingsTransfer: MonitorSettingsTransfer,
    private val trailTransfer: MonitorTrailTransfer,
    private val graphs: MonitorGraphs,
    private val pairing: StateFlow<Pairing?>
) {
    private val _transferMessages = MutableSharedFlow<UserText>(extraBufferCapacity = 1)

    /** The outcome of each settings or trail file action (ISSUE-NOV10.8-O80), in the screen's language (ISSUE-NOV25.22-O152). */
    val transferMessages: SharedFlow<UserText> = _transferMessages.asSharedFlow()

    private val _dayFileProblems = MutableSharedFlow<List<UserTextArg>>(extraBufferCapacity = 1)

    /** The problem of each day file the map could not show, shown once as a toast ([dayFilesNotShownText]). */
    val dayFileProblems: SharedFlow<List<UserTextArg>> = _dayFileProblems.asSharedFlow()

    /** Empty for the first Monitor, `B` for a second copy on this phone (ISSUE-DEC17.8-O253). */
    private val copyLetter = monitorCopyLetter(context.packageName)

    /** The name the file picker suggests for an export. */
    fun exportFileName(): String =
        settingsFileName(com.jd.core.shared.MONITOR_SETTINGS_LETTER + copyLetter, System.currentTimeMillis())

    /**
     * [savedTo] is the shown path when the file went straight to the GPS-Tracker folder. The event is a DETAIL one,
     * listed under All (ISSUE-NOV25.12-O142), like the trails saved.
     */
    fun exportSettings(uri: Uri, savedTo: String? = null) {
        scope.launch {
            val message = try {
                val file = settingsTransfer.export(uri)
                settingsExported(file.geofence.points.size, file.trails.size, savedTo)
                    .also { eventLog.record(FILE_SAVED_LEVEL, it.event) }.toast
            } catch (e: Exception) {
                failure(UserTextKey.EXPORT_FAILED, e)
            }
            _transferMessages.emit(message)
        }
    }

    fun importSettings(uri: Uri) {
        scope.launch {
            val pairedBefore = pairing.value?.trackerId
            val message = try {
                val file = settingsTransfer.import(uri)
                // Another Sensor's samples must not mix with the imported one's (ISSUE-NOV10.8-O84 part 3).
                if (file.trackerId != pairedBefore) graphs.clearSensor()
                settingsImported(file.trackerId, file.geofence.points.size, file.trails.size)
                    .also { eventLog.record(SETTINGS_EVENT_LEVEL, it) }
            } catch (e: Exception) {
                failure(UserTextKey.IMPORT_FAILED, e)
            }
            _transferMessages.emit(message)
        }
    }

    /** The name the file picker suggests for the map's SAVE (ISSUE-NOV17.7-O107). */
    fun suggestedTrailFileName(): String = trailFileName(System.currentTimeMillis(), copyLetter)

    fun saveTrails(uri: Uri, savedTo: String? = null) {
        scope.launch {
            val message = try {
                trailsSaved(trailTransfer.save(uri).trails.size, savedTo)
                    .also { eventLog.record(FILE_SAVED_LEVEL, it.event) }.toast // ISSUE-NOV25.12-O142
            } catch (e: Exception) {
                failure(UserTextKey.TRAIL_SAVE_FAILED, e)
            }
            _transferMessages.emit(message)
        }
    }

    fun loadTrails(uri: Uri) {
        scope.launch {
            val message = try {
                val file = trailTransfer.load(uri)
                val other = file.trackerId?.takeIf { it != pairing.value?.trackerId }
                trailsLoaded(file.trails.size, other).also { eventLog.record(USER_ACTION_LEVEL, it) }
            } catch (e: Exception) {
                failure(UserTextKey.TRAIL_LOAD_FAILED, e)
            }
            _transferMessages.emit(message)
        }
    }

    // The saved days opened on the map, whole; the map gets them thinned together (ISSUE-NOV25.22-O145).
    private val openedDays = MutableStateFlow<List<ViewedDay>>(emptyList())

    /** The saved days the map shows instead of the live trails, thinned to [VIEW_MAX_POINTS]; empty for the live map. */
    val viewedDays: StateFlow<List<ViewedDay>> = openedDays
        .map { thinViewedDays(it) }
        .flowOn(Dispatchers.Default)
        .stateIn(scope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Adds the trail files at [uris] to the map's view of saved days; nothing is stored. */
    fun viewDayFiles(uris: List<Uri>) {
        scope.launch {
            val added = mutableListOf<ViewedDay>()
            val problems = mutableListOf<UserTextArg>()
            for (uri in uris) {
                try {
                    viewedDayOf(trailTransfer.read(uri).trails)?.let(added::add) ?: problems.add(UserTextArg.of(UserTextKey.DAY_FILE_WITHOUT_POINTS))
                } catch (e: Exception) {
                    problems.add(e.userTextArg())
                }
            }
            openedDays.update { withViewedDays(it, added) }
            if (added.isNotEmpty()) eventLog.record(USER_ACTION_LEVEL, userText(UserTextKey.DAY_FILES_SHOWN, added.size))
            if (problems.isNotEmpty()) _dayFileProblems.emit(problems)
        }
    }

    fun closeDayView() {
        if (openedDays.getAndUpdate { emptyList() }.isNotEmpty()) eventLog.record(USER_ACTION_LEVEL, userText(UserTextKey.DAY_VIEW_CLOSED))
    }

    /** The daily trail archive's folder (ISSUE-NOV25.22-O145), null until the user picks one. */
    val archiveFolder: StateFlow<String?> = dataStore.archiveFolder.stateIn(scope, SharingStarted.Eagerly, null)

    /** Keeps the access to the picked folder across restarts and gives up the one of the folder before. */
    fun setArchiveFolder(uri: Uri) {
        scope.launch {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            val message = try {
                context.contentResolver.takePersistableUriPermission(uri, flags)
                archiveFolder.value?.let(Uri::parse)?.takeIf { it != uri }?.let { old ->
                    runCatching { context.contentResolver.releasePersistableUriPermission(old, flags) }
                }
                dataStore.saveArchiveFolder(uri.toString())
                userText(UserTextKey.ARCHIVE_FOLDER_SET, archiveFolderName(uri.toString())).also { eventLog.record(SETTINGS_EVENT_LEVEL, it) }
            } catch (e: Exception) {
                failure(UserTextKey.ARCHIVE_FOLDER_NOT_SET, e)
            }
            _transferMessages.emit(message)
        }
    }

    /** A failed file action's text of [key], recorded as a WARNING. */
    private fun failure(key: UserTextKey, e: Exception): UserText =
        userText(key, e.userTextArg()).also { eventLog.record(EventLevel.WARNING, it) }
}
