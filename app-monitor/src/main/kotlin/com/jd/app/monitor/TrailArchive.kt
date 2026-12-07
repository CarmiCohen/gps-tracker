package com.jd.app.monitor

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.IsoFields
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/**
 * The daily trail archive (ISSUE-NOV25.22-O145): every stored row is written to its day's file in a folder the user
 * picked once, `2026-W48/T-Nov25.json`, before thinning or the storage cap deletes it. Pure rules here; the folder
 * work is in [TrailArchiver].
 */

/** Week folders kept, the current one included. */
const val ARCHIVE_KEEP_WEEKS = 14

/** Below this free space on the folder's storage the oldest week folders go first. */
const val ARCHIVE_MIN_FREE_BYTES = 500L * 1024 * 1024

private val DAY_NAME = DateTimeFormatter.ofPattern("MMMdd", Locale.US)
private val WEEK_FOLDER = Regex("""(\d{4})-W(\d{2})""")

fun archiveDayOf(timestampMs: Long, zone: ZoneId = ZoneId.systemDefault()): LocalDate =
    Instant.ofEpochMilli(timestampMs).atZone(zone).toLocalDate()

/** The ISO week folder of [day], such as `2026-W48`. */
fun weekFolderName(day: LocalDate): String =
    "%d-W%02d".format(Locale.US, day.get(IsoFields.WEEK_BASED_YEAR), day.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR))

/** The day's label, such as `Nov25`. */
fun dayLabel(day: LocalDate): String = DAY_NAME.format(day)

/** One trail's day file, such as `T-Nov25.json`: the Sensor's ID, or this Monitor's for its own trail. */
fun dayFileName(trackerId: String, day: LocalDate): String = "$trackerId-${dayLabel(day)}.json"

/** The Monday of a week folder's week, or null for a name that is no week folder. */
fun weekFolderStart(name: String): LocalDate? {
    val match = WEEK_FOLDER.matchEntire(name) ?: return null
    val (year, week) = match.destructured
    return runCatching {
        LocalDate.of(year.toInt(), 6, 1)
            .with(IsoFields.WEEK_BASED_YEAR, year.toLong())
            .with(IsoFields.WEEK_OF_WEEK_BASED_YEAR, week.toLong())
            .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    }.getOrNull()
}

/** The week folders older than the [keepWeeks] newest weeks up to [today]'s. */
fun weekFoldersPastKeeping(names: List<String>, today: LocalDate, keepWeeks: Int = ARCHIVE_KEEP_WEEKS): List<String> {
    val oldestKept = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks((keepWeeks - 1).toLong())
    return names.filter { name -> weekFolderStart(name)?.let { it < oldestKept } == true }
}

/** The oldest week folder that may go for free space: never [today]'s week. */
fun oldestWeekFolder(names: List<String>, today: LocalDate): String? {
    val current = weekFolderName(today)
    return names.filter { it != current }.mapNotNull { name -> weekFolderStart(name)?.let { name to it } }.minByOrNull { it.second }?.first
}

/**
 * What one trail still has to have written: every day after [savedThrough], and the [dirty] days, rows stored for a
 * day already written (a late backfill).
 */
data class ArchiveMark(val savedThrough: LocalDate? = null, val dirty: Set<LocalDate> = emptySet()) {
    fun needs(day: LocalDate): Boolean = savedThrough == null || day > savedThrough || day in dirty

    /** After the complete days up to [through] were written. */
    fun savedUpTo(through: LocalDate): ArchiveMark =
        ArchiveMark(maxOf(savedThrough ?: through, through), dirty.filterTo(mutableSetOf()) { it > through })

    /** After [day] alone was written. */
    fun saved(day: LocalDate): ArchiveMark = copy(dirty = dirty - day)

    fun withDirty(days: Collection<LocalDate>): ArchiveMark {
        val late = days.filter { day -> savedThrough != null && day <= savedThrough }
        return if (late.isEmpty()) this else copy(dirty = dirty + late)
    }
}

/**
 * The complete days (before [today]) still to be written, oldest first: the days after the mark, from the trail's
 * [oldestDay] on for a trail never written, and the dirty ones. A day without rows writes no file.
 */
fun daysToArchive(oldestDay: LocalDate?, mark: ArchiveMark, today: LocalDate): List<LocalDate> {
    val first = mark.savedThrough?.plusDays(1) ?: oldestDay
    val days = sortedSetOf<LocalDate>()
    if (first != null) generateSequence(first) { it.plusDays(1) }.takeWhile { it < today }.forEach { days.add(it) }
    mark.dirty.filterTo(days) { it < today }
    return days.toList()
}

/** A day file's rows joined with newer ones: one row per key, the newer copy winning, oldest first. */
fun mergeDayRows(existing: List<TrailEntity>, added: List<TrailEntity>): List<TrailEntity> {
    val byKey = LinkedHashMap<Triple<String, Long, Long>, TrailEntity>()
    (existing + added).forEach { byKey[Triple(it.trackerId, it.timestamp, it.sequenceId)] = it }
    return byKey.values.sortedBy { it.timestamp }
}

/** The picked folder as the user knows it: `Download/GPS-Tracker` for `content://...externalstorage.../tree/primary%3ADownload%2FGPS-Tracker`. */
fun archiveFolderName(treeUri: String): String {
    val id = java.net.URLDecoder.decode(treeUri.substringAfterLast("/tree/"), "UTF-8")
    return id.substringAfter(":").ifEmpty { id }
}

/** The archive marks of every trail as stored: `T=2026-11-25|2026-11-20,2026-11-21;V3=...`. */
fun encodeArchiveMarks(marks: Map<String, ArchiveMark>): String = marks.entries.joinToString(";") { (id, mark) ->
    "$id=${mark.savedThrough ?: ""}|${mark.dirty.sorted().joinToString(",")}"
}

fun decodeArchiveMarks(text: String?): Map<String, ArchiveMark> {
    if (text.isNullOrBlank()) return emptyMap()
    return text.split(";").mapNotNull { entry ->
        val id = entry.substringBefore("=", "").takeIf { it.isNotEmpty() } ?: return@mapNotNull null
        val (through, dirty) = entry.substringAfter("=").split("|").let { it[0] to it.getOrElse(1) { "" } }
        runCatching {
            id to ArchiveMark(
                through.takeIf { it.isNotEmpty() }?.let(LocalDate::parse),
                dirty.split(",").filter { it.isNotEmpty() }.mapTo(mutableSetOf(), LocalDate::parse)
            )
        }.getOrNull()
    }.toMap()
}
