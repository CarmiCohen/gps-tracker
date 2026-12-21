package com.jd.core.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

/** ISSUE-NOV27.1-O166: the Sensor adds up the relay's runs into the month and alerts once at each level. */
class RelayTrafficTest {
    private val zone = ZoneId.of("Asia/Jerusalem")
    private fun at(year: Int, month: Int, day: Int, hour: Int = 12) =
        LocalDateTime.of(year, month, day, hour, 0).atZone(zone).toInstant().toEpochMilli()

    private val plan = TrafficPlan(limitMb = 100, resetDay = 1)
    private val mb = BYTES_PER_MB

    private fun report(start: Long, inMb: Long, outMb: Long, kinds: Map<String, Long> = emptyMap()) =
        RelayTrafficReport(start, inMb * mb, outMb * mb, kinds)

    @Test
    fun `a run's reports count only what is new, and a new run counts whole`() {
        val now = at(2026, 12, 3)
        var month = RelayTrafficMonth()
        month = month.after(report(1L, 5, 5), plan, now, zone).month
        month = month.after(report(1L, 8, 12), plan, now + 1000, zone).month
        assertEquals(20 * mb, month.bytes)
        month = month.after(report(2L, 1, 2), plan, now + 2000, zone).month // The relay restarted.
        assertEquals(23 * mb, month.bytes)
        assertEquals(23, month.percent)
        assertEquals(100 * mb, month.limitBytes)
    }

    @Test
    fun `totals that fell under the same start count as a new run`() {
        val now = at(2026, 12, 3)
        val month = RelayTrafficMonth().after(report(1L, 10, 10), plan, now, zone).month
            .after(report(1L, 1, 1), plan, now, zone).month
        assertEquals(22 * mb, month.bytes)
    }

    @Test
    fun `kinds add up across runs`() {
        val now = at(2026, 12, 3)
        val month = RelayTrafficMonth()
            .after(RelayTrafficReport(1L, 0, 300, mapOf("location_relay" to 200L, "join" to 100L)), plan, now, zone).month
            .after(RelayTrafficReport(1L, 0, 500, mapOf("location_relay" to 350L, "join" to 150L)), plan, now, zone).month
            .after(RelayTrafficReport(2L, 0, 40, mapOf("location_relay" to 40L)), plan, now, zone).month
        assertEquals(mapOf("location_relay" to 390L, "join" to 150L), month.kinds)
        assertEquals(listOf("location_relay" to 390L, "join" to 150L), month.heaviestKinds())
    }

    @Test
    fun `the warning and the alarm come once each`() {
        val now = at(2026, 12, 3)
        val first = RelayTrafficMonth().after(report(1L, 0, 69), plan, now, zone)
        assertNull(first.crossed)
        val warn = first.month.after(report(1L, 0, 70), plan, now, zone)
        assertEquals(EventLevel.WARNING, warn.crossed)
        assertNull(warn.month.after(report(1L, 0, 80), plan, now, zone).crossed)
        val alarm = warn.month.after(report(1L, 0, 95), plan, now, zone)
        assertEquals(EventLevel.ALARM, alarm.crossed)
        assertNull(alarm.month.after(report(1L, 0, 99), plan, now, zone).crossed)
        assertEquals("Relay traffic this month: 95 MB of 100 MB (95%)", alarm.month.summary().message())
    }

    @Test
    fun `a jump past both levels raises the alarm only`() {
        val step = RelayTrafficMonth().after(report(1L, 0, 92), plan, at(2026, 12, 3), zone)
        assertEquals(EventLevel.ALARM, step.crossed)
        assertTrue(step.month.warned)
    }

    @Test
    fun `a new month starts at the reset day from the run's totals, with the alerts again`() {
        val alarmed = RelayTrafficMonth().after(report(1L, 0, 95), plan, at(2026, 11, 30), zone).month
        val next = alarmed.after(report(1L, 0, 97), plan, at(2026, 12, 1, 1), zone)
        assertEquals(2 * mb, next.month.bytes)
        assertFalse(next.month.alarmed)
        assertEquals(at(2026, 12, 1, 0), next.month.periodStartMs)
    }

    @Test
    fun `the period starts on the reset day, kept within short months`() {
        assertEquals(at(2026, 11, 15, 0), trafficPeriodStart(at(2026, 12, 3), 15, zone))
        assertEquals(at(2026, 12, 3, 0), trafficPeriodStart(at(2026, 12, 3), 3, zone))
        assertEquals(at(2027, 2, 28, 0), trafficPeriodStart(at(2027, 3, 5), 31, zone))
        assertEquals(at(2027, 3, 31, 0), trafficPeriodStart(at(2027, 3, 31, 8), 31, zone))
    }

    @Test
    fun `a plan is valid only with a limit, a day and the warning below the alarm`() {
        assertTrue(TrafficPlan().isValid)
        assertFalse(TrafficPlan(limitMb = 0).isValid)
        assertFalse(TrafficPlan(resetDay = 32).isValid)
        assertFalse(TrafficPlan(warnPercent = 90, alarmPercent = 90).isValid)
        assertFalse(TrafficPlan(alarmPercent = 101).isValid)
    }

    @Test
    fun `bytes are shown in KB, MB or GB`() {
        assertEquals("850 KB", formatTrafficBytes(850 * 1024))
        assertEquals("46 MB", formatTrafficBytes(46 * mb))
        assertEquals("5.0 GB", formatTrafficBytes(5 * 1024 * mb))
    }

    @Test
    fun `the Info shows the month and its heaviest kinds, warning from 70 percent`() {
        val month = RelayTrafficMonth(bytes = 3600 * mb, limitBytes = 5 * 1024 * mb, kinds = mapOf("location_relay" to 3000 * mb, "join" to mb))
        val lines = relayTrafficLines(month)
        assertEquals("Relay traffic this month", lines[0].label)
        assertEquals("3.5 GB of 5.0 GB (70%)", lines[0].value)
        assertEquals(InfoTone.WARN, lines[0].tone)
        assertEquals("location_relay 2.9 GB, join 1 MB", lines[1].value)
        assertTrue(relayTrafficLines(null).isEmpty())
    }
}
