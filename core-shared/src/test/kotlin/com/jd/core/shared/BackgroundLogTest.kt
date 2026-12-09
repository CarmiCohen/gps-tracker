package com.jd.core.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.ZoneOffset

/** ISSUE-DEC9.7-O227: the seat's calm per wall minute, its store and the PC's per-hour summary. */
class BackgroundLogTest {
    @get:Rule val temp = TemporaryFolder()

    private val utc = ZoneOffset.UTC
    private val hourMs = 3_600_000L

    private fun row(t: Long, energy: Double, vibration: Double? = energy / 2, down: Direction = Direction(0.0, 0.0, 1.0)) =
        FeatureSample(t, 0.0, 0.0, 0.0, 0.0, energy, 0.0, null, down, vibration)

    private fun minute(start: Long, vibration90: Double = 0.01, seat: String = "empty") = BackgroundMinute(
        start, ((start / hourMs) % 24).toInt(), 600, listOf(0.01, 0.02, 0.03), listOf(0.001, 0.002, vibration90), listOf(0.0, 0.01, 0.02), seat
    )

    @Test
    fun `a minute is summarized when the next one begins`() {
        val collector = BackgroundCollector(utc)
        val start = 5 * hourMs
        for (i in 0 until 600) assertNull(collector.onRow(row(i * 100L, i.toDouble()), start + i * 100L, "empty"))
        val m = collector.onRow(row(60_000, 0.5), start + 60_000, "occupied")!!
        assertEquals(start, m.wallStartMs)
        assertEquals(5, m.hour)
        assertEquals(600, m.rows)
        assertEquals(listOf(60.0, 300.0, 539.0), m.energy)
        assertEquals(listOf(30.0, 150.0, 269.5), m.vibration)
        assertEquals("empty", m.seat)
    }

    @Test
    fun `the tilt step is the turn between consecutive rows' directions`() {
        val collector = BackgroundCollector(utc)
        val flat = Direction(0.0, 0.0, 1.0)
        val turned = Direction.of(0.0, Math.sin(Math.toRadians(2.0)), Math.cos(Math.toRadians(2.0)))!!
        for (i in 0 until 10) collector.onRow(row(i * 100L, 0.1, down = if (i % 2 == 0) flat else turned), i * 100L, "none")
        val m = collector.onRow(row(60_000, 0.1), 60_000, "none")!!
        // The first row has no step (0, below the 10th percentile), the other nine turn 2 degrees each.
        assertEquals(2.0, m.tilt[0], 1e-6)
        assertEquals(2.0, m.tilt[1], 1e-6)
        assertEquals(2.0, m.tilt[2], 1e-6)
    }

    @Test
    fun `rows without vibration leave its percentiles empty, the seat is the one most rows held`() {
        val collector = BackgroundCollector(utc)
        for (i in 0 until 5) collector.onRow(row(i * 100L, 0.1, vibration = null), i * 100L, if (i < 3) "unknown" else "moved")
        val m = collector.onRow(row(60_000, 0.1), 60_000, "none")!!
        assertTrue(m.vibration.isEmpty())
        assertEquals("unknown", m.seat)
    }

    @Test
    fun `percentiles by nearest rank`() {
        assertEquals(listOf(1.0, 1.0, 1.0), BackgroundCollector.percentiles(listOf(1.0)))
        assertEquals(listOf(2.0, 6.0, 10.0), BackgroundCollector.percentiles((1..11).map { it.toDouble() }.shuffled()))
    }

    @Test
    fun `the log keeps a week and drops a line cut short`() {
        val file = File(temp.root, BackgroundLog.FILE_NAME)
        var now = 10 * 24 * hourMs
        val log = BackgroundLog(file) { now }
        file.writeText("{\"wallStartMs\":1,\"hour\n")
        log.add(minute(now - 2 * 24 * hourMs))
        log.add(minute(now))
        assertEquals(2, BackgroundLog(file) { now }.all().size)
        assertEquals(2, file.readLines().size)
        // A week later the first minute is 9 days old, past the week and its day of slack; the second, a week old, stays.
        now += 7 * 24 * hourMs
        log.add(minute(now))
        assertEquals(listOf(now - 7 * 24 * hourMs, now), log.all().map { it.wallStartMs })
    }

    @Test
    fun `pull_background checks the phone and the Sensor version, pulls the log's file and summarizes it`() {
        val script = File("../TESTS/pull_background.ps1").readText(Charsets.UTF_8)
        val pull = script.indexOf("adb -s \$Serial pull")
        assertTrue("phone checked before the pull", script.indexOf("get-state") in 0 until pull)
        assertTrue("Sensor version checked before the pull", script.indexOf("versionCode=") in 0 until pull)
        assertTrue("minimum keeps the log (Dec9.7, code 303)", Regex("minSensorCode = (\\d+)").find(script)!!.groupValues[1].toInt() >= 303)
        assertTrue("the log's file name", script.contains("files/models/${BackgroundLog.FILE_NAME}"))
        assertTrue("pull checked", script.indexOf("\$LASTEXITCODE", pull) > pull)
        assertTrue("summary task", script.contains(":core-shared:summarizeBackground"))
    }

    @Test
    fun `the summary gives each hour's calm and lists the strongest vibration minutes`() {
        val minutes = listOf(minute(3 * hourMs), minute(3 * hourMs + 60_000, vibration90 = 0.4, seat = "occupied"), minute(15 * hourMs))
        val text = BackgroundSummary.summarize(BackgroundLog.parse(minutes.joinToString("\n") {
            kotlinx.serialization.json.Json.encodeToString(BackgroundMinute.serializer(), it)
        }), utc)
        assertTrue(text, text.startsWith("3 minutes, 1970-01-01 03:00 to 1970-01-01 15:00"))
        assertTrue(text, text.contains("\n03          2  0.0100/0.0200/0.0300"))
        assertTrue(text, text.contains("\n15          1  "))
        val strongest = text.substringAfter("Strongest vibration minutes").lines()[1]
        assertTrue(strongest, strongest.startsWith("1970-01-01 03:01  vibration 0.4000") && strongest.endsWith("occupied"))
    }
}
