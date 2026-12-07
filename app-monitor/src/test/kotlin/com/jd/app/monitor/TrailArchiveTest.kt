package com.jd.app.monitor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/** The daily trail archive's rules (ISSUE-NOV25.22-O145). */
class TrailArchiveTest {
    private val nov25 = LocalDate.of(2026, 11, 25)
    private val utc: ZoneId = ZoneOffset.UTC

    private fun row(ms: Long, seq: Long = ms, id: String = "T", lat: Double = 32.0) = TrailEntity(id, ms, seq, lat, 35.0, 5f, "VALID")

    @Test
    fun `file and folder names`() {
        assertEquals("T-Nov25.json", dayFileName("T", nov25))
        assertEquals("V3-Dec05.json", dayFileName("V3", LocalDate.of(2026, 12, 5)))
        assertEquals("2026-W48", weekFolderName(nov25))
        assertEquals("2026-W01", weekFolderName(LocalDate.of(2025, 12, 29)))
        assertEquals("2026-W53", weekFolderName(LocalDate.of(2027, 1, 1)))
    }

    @Test
    fun `a week folder name gives its monday`() {
        assertEquals(LocalDate.of(2026, 11, 23), weekFolderStart("2026-W48"))
        assertEquals(LocalDate.of(2025, 12, 29), weekFolderStart("2026-W01"))
        assertNull(weekFolderStart("Trails"))
        assertNull(weekFolderStart("2026-W48 (1)"))
    }

    @Test
    fun `fourteen weeks are kept, the current one included`() {
        val today = LocalDate.of(2026, 12, 7) // 2026-W50
        val names = listOf("2026-W50", "2026-W37", "2026-W36", "2026-W10", "notes")
        assertEquals(listOf("2026-W36", "2026-W10"), weekFoldersPastKeeping(names, today))
    }

    @Test
    fun `low space takes the oldest week but never the current one`() {
        val today = LocalDate.of(2026, 12, 7)
        assertEquals("2025-W52", oldestWeekFolder(listOf("2026-W50", "2026-W02", "2025-W52"), today))
        assertNull(oldestWeekFolder(listOf("2026-W50", "x"), today))
    }

    @Test
    fun `days to write run from the mark to yesterday, with the dirty days`() {
        val mark = ArchiveMark(nov25, setOf(LocalDate.of(2026, 11, 20)))
        assertEquals(
            listOf(LocalDate.of(2026, 11, 20), LocalDate.of(2026, 11, 26), LocalDate.of(2026, 11, 27)),
            daysToArchive(LocalDate.of(2026, 11, 1), mark, today = LocalDate.of(2026, 11, 28))
        )
    }

    @Test
    fun `a trail never written starts at its oldest row, today is never written`() {
        assertEquals(listOf(nov25, nov25.plusDays(1)), daysToArchive(nov25, ArchiveMark(), today = nov25.plusDays(2)))
        assertEquals(emptyList<LocalDate>(), daysToArchive(nov25, ArchiveMark(), today = nov25))
        assertEquals(emptyList<LocalDate>(), daysToArchive(null, ArchiveMark(), today = nov25))
    }

    @Test
    fun `the mark moves on and forgets the dirty days written`() {
        val mark = ArchiveMark(nov25, setOf(LocalDate.of(2026, 11, 20)))
        val after = mark.savedUpTo(LocalDate.of(2026, 11, 27))
        assertEquals(ArchiveMark(LocalDate.of(2026, 11, 27)), after)
        assertFalse(after.needs(nov25))
        assertTrue(after.needs(LocalDate.of(2026, 11, 28)))
    }

    @Test
    fun `late rows make only a written day dirty`() {
        val mark = ArchiveMark(nov25).withDirty(listOf(LocalDate.of(2026, 11, 24), LocalDate.of(2026, 11, 26)))
        assertEquals(setOf(LocalDate.of(2026, 11, 24)), mark.dirty)
        assertTrue(mark.needs(LocalDate.of(2026, 11, 24)))
        assertEquals(ArchiveMark(nov25), mark.saved(LocalDate.of(2026, 11, 24)))
        assertEquals("A trail never written has no dirty days", ArchiveMark(), ArchiveMark().withDirty(listOf(nov25)))
    }

    @Test
    fun `merging keeps one row per key, the newer copy, in time order`() {
        val merged = mergeDayRows(listOf(row(3), row(1)), listOf(row(2), row(3, lat = 33.0)))
        assertEquals(listOf(1L, 2L, 3L), merged.map { it.timestamp })
        assertEquals(33.0, merged.last().lat, 0.0)
    }

    @Test
    fun `marks survive storing`() {
        val marks = mapOf(
            "T" to ArchiveMark(nov25, setOf(LocalDate.of(2026, 11, 20), LocalDate.of(2026, 11, 21))),
            "V3" to ArchiveMark()
        )
        assertEquals(marks, decodeArchiveMarks(encodeArchiveMarks(marks)))
        assertEquals(emptyMap<String, ArchiveMark>(), decodeArchiveMarks(null))
        assertEquals(mapOf("T" to ArchiveMark(nov25)), decodeArchiveMarks("T=2026-11-25|;broken=xx|"))
    }

    @Test
    fun `a row belongs to its local day`() {
        val ms = LocalDate.of(2026, 11, 25).atStartOfDay(utc).toInstant().toEpochMilli()
        assertEquals(nov25, archiveDayOf(ms, utc))
        assertEquals(LocalDate.of(2026, 11, 24), archiveDayOf(ms - 1, utc))
    }

    @Test
    fun `the folder name as the user knows it`() {
        assertEquals(
            "Download/GPS-Tracker",
            archiveFolderName("content://com.android.externalstorage.documents/tree/primary%3ADownload%2FGPS-Tracker")
        )
    }
}
