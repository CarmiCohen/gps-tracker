package com.jd.app.monitor

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.system.Os
import com.jd.core.network.ForensicIdentityManager
import com.jd.core.shared.EventLevel
import com.jd.core.shared.EventLog
import com.jd.core.shared.SystemLogger
import com.jd.core.shared.UserText
import com.jd.core.shared.UserTextKey
import com.jd.core.shared.userText
import com.jd.core.shared.userTextArg
import com.jd.core.ui.getAppVersionName
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Writes the daily trail archive (ISSUE-NOV25.22-O145) into the folder the user picked: each complete day once, and
 * before thinning or the storage cap deletes rows not written yet; then drops week folders past
 * [ARCHIVE_KEEP_WEEKS] and, while free space is below [ARCHIVE_MIN_FREE_BYTES], the oldest week. Without a folder it
 * does nothing.
 */
@Singleton
class TrailArchiver @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val dataStore: MonitorDataStore,
    private val database: MonitorDatabase,
    private val identityManager: ForensicIdentityManager,
    private val eventLog: EventLog
) {
    private val zone: ZoneId get() = ZoneId.systemDefault()

    @Volatile private var lastProblem: UserText? = null

    /** Writes every complete day still to be written, then applies the keeping rules; returns the files written. */
    suspend fun archiveCompleteDays(nowMs: Long = System.currentTimeMillis()): Int = withFolder(0) { tree ->
        val today = archiveDayOf(nowMs, zone)
        val dao = database.trailDao()
        var written = 0
        for (trackerId in dao.getTrackerIds()) {
            val mark = dataStore.archiveMarks.first()[trackerId] ?: ArchiveMark()
            val days = daysToArchive(dao.getOldestTime(trackerId)?.let { archiveDayOf(it, zone) }, mark, today)
            for (day in days) {
                val rows = dao.getRowsBetween(trackerId, day.startMs(), day.plusDays(1).startMs())
                if (rows.isNotEmpty()) {
                    writeDay(tree, trackerId, day, rows, nowMs)
                    written++
                }
            }
            if (days.isNotEmpty()) {
                val through = today.minusDays(1)
                dataStore.updateArchiveMarks { it + (trackerId to (it[trackerId] ?: ArchiveMark()).savedUpTo(through)) }
            }
        }
        applyKeeping(tree, today)
        written
    }

    /** Writes the [rows] the storage cap is about to delete whose day is not written yet, joined to its file. */
    suspend fun archiveBeforePrune(rows: List<TrailEntity>, nowMs: Long = System.currentTimeMillis()) = withFolder(Unit) { tree ->
        val today = archiveDayOf(nowMs, zone)
        val marks = dataStore.archiveMarks.first()
        rows.groupBy { it.trackerId to archiveDayOf(it.timestamp, zone) }
            .filter { (key, _) -> (marks[key.first] ?: ArchiveMark()).needs(key.second) }
            .forEach { (key, dayRows) ->
                val (trackerId, day) = key
                writeDay(tree, trackerId, day, dayRows, nowMs)
                // A complete day is written whole here only if its rows all go now; else the daily run writes it.
                if (day < today && dayRows.size == database.trailDao().getRowsBetween(trackerId, day.startMs(), day.plusDays(1).startMs()).size) {
                    dataStore.updateArchiveMarks { it + (trackerId to (it[trackerId] ?: ArchiveMark()).saved(day)) }
                }
            }
    }

    private suspend fun <T> withFolder(none: T, block: suspend (Uri) -> T): T {
        val tree = dataStore.archiveFolder.first()?.let(Uri::parse) ?: return none
        return withContext(Dispatchers.IO) {
            try {
                block(tree).also { lastProblem = null }
            } catch (e: Exception) {
                val problem = userText(UserTextKey.TRAIL_ARCHIVE_FAILED, e.userTextArg())
                SystemLogger.e("Archive", problem.message())
                // Once per new problem: the worker runs every 15 minutes.
                if (problem != lastProblem) eventLog.record(EventLevel.WARNING, problem)
                lastProblem = problem
                none
            }
        }
    }

    private fun LocalDate.startMs(): Long = atStartOfDay(zone).toInstant().toEpochMilli()

    private suspend fun writeDay(tree: Uri, trackerId: String, day: LocalDate, rows: List<TrailEntity>, nowMs: Long) {
        val weekDir = findChild(tree, rootId(tree), weekFolderName(day))?.id
            ?: createDocument(tree, rootId(tree), DocumentsContract.Document.MIME_TYPE_DIR, weekFolderName(day))
        val name = dayFileName(trackerId, day)
        val existing = findChild(tree, weekDir, name)
        val earlier = existing?.let { readFile(tree, it.id) }.orEmpty()
        val fileId = existing?.id ?: createDocument(tree, weekDir, SETTINGS_FILE_MIME_TYPE, name)
        val file = MonitorTrailFile(
            exportedAtMs = nowMs,
            appVersion = getAppVersionName(context),
            monitorId = identityManager.selfId.first(),
            trackerId = identityManager.targetId.first(),
            trails = mergeDayRows(earlier, rows)
        )
        val uri = DocumentsContract.buildDocumentUriUsingTree(tree, fileId)
        val output = context.contentResolver.openOutputStream(uri, "wt") ?: error("$name could not be opened")
        output.use { writeMonitorTrails(file, it) }
    }

    private fun readFile(tree: Uri, docId: String): List<TrailEntity> = runCatching {
        context.contentResolver.openInputStream(DocumentsContract.buildDocumentUriUsingTree(tree, docId))
            ?.use { readMonitorTrails(it).trails }
    }.getOrNull().orEmpty() // A damaged file is written again from the stored rows.

    private fun applyKeeping(tree: Uri, today: LocalDate) {
        val root = rootId(tree)
        val weeks = children(tree, root).filter { it.isDir }
        weeks.filter { it.name in weekFoldersPastKeeping(weeks.map { w -> w.name }, today) }.forEach { delete(tree, it.id) }
        var left = children(tree, root).filter { it.isDir }
        while (freeBytes(tree, left) in 0 until ARCHIVE_MIN_FREE_BYTES) {
            val oldest = oldestWeekFolder(left.map { it.name }, today) ?: break
            delete(tree, left.first { it.name == oldest }.id)
            SystemLogger.i("Archive", "Low storage: week $oldest deleted")
            left = left.filterNot { it.name == oldest }
        }
    }

    /** The free space of the folder's storage, read through one of its files; -1 when unknown. */
    private fun freeBytes(tree: Uri, weeks: List<Child>): Long {
        val file = weeks.firstNotNullOfOrNull { week -> children(tree, week.id).firstOrNull { !it.isDir } } ?: return -1
        return runCatching {
            context.contentResolver.openFileDescriptor(DocumentsContract.buildDocumentUriUsingTree(tree, file.id), "r")?.use {
                val stat = Os.fstatvfs(it.fileDescriptor)
                stat.f_bavail * stat.f_frsize
            }
        }.getOrNull() ?: -1
    }

    private data class Child(val id: String, val name: String, val isDir: Boolean)

    private fun rootId(tree: Uri): String = DocumentsContract.getTreeDocumentId(tree)

    private fun children(tree: Uri, parentId: String): List<Child> {
        val columns = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentId)
        return context.contentResolver.query(uri, columns, null, null, null)?.use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(Child(cursor.getString(0), cursor.getString(1), cursor.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR))
                }
            }
        } ?: error("The archive folder cannot be read")
    }

    private fun findChild(tree: Uri, parentId: String, name: String): Child? = children(tree, parentId).firstOrNull { it.name == name }

    private fun createDocument(tree: Uri, parentId: String, mimeType: String, name: String): String {
        val parent = DocumentsContract.buildDocumentUriUsingTree(tree, parentId)
        val created = DocumentsContract.createDocument(context.contentResolver, parent, mimeType, name) ?: error("$name could not be created")
        return DocumentsContract.getDocumentId(created)
    }

    private fun delete(tree: Uri, docId: String) {
        DocumentsContract.deleteDocument(context.contentResolver, DocumentsContract.buildDocumentUriUsingTree(tree, docId))
    }
}
