package com.jd.core.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** ISSUE-DEC30.0-O374: the gain reaches the log when it leaves its range and in a summary, not with each wobble. */
class GnssGainLogTest {

    private val beidou = 1561

    /** The S21FE's BeiDou gain, 42 to 48 dB each second, over 10 min: a few lines while its range is learnt, then the summary. */
    @Test
    fun aWanderingGainLogsItsRangeNotEachStep() {
        val log = GnssGainLog()
        val lines = (0 until 600).mapNotNull { s -> log.onGains(mapOf(beidou to 42f + (s * 7 % 13) / 2f), s * 1_000L) }
        assertTrue("Learning the range: ${lines.size} lines", lines.size <= 6)

        val next = (600 until 1_200).mapNotNull { s -> log.onGains(mapOf(beidou to 42f + (s * 7 % 13) / 2f), s * 1_000L) }
        assertEquals(1, next.size)
        assertTrue(next.single(), next.single().startsWith("GNSS gain control over 10 min: 1561 MHz 42.0 to 48.0 dB"))
    }

    @Test
    fun aDropOutOfTheRangeIsLoggedAtOnceAndItsEndToo() {
        val log = GnssGainLog()
        (0..600).forEach { s -> log.onGains(mapOf(beidou to if (s % 2 == 0) 45f else 46f), s * 1_000L) }
        assertEquals("GNSS gain control changed: 1561 MHz 30.0 dB", log.onGains(mapOf(beidou to 30f), 601_000L))
        assertNull("Held at the new level", log.onGains(mapOf(beidou to 30.5f), 602_000L))
        val held = (603..1_200).mapNotNull { s -> log.onGains(mapOf(beidou to 30f), s * 1_000L) }
        assertEquals("Only the summary while jammed", 1, held.size)
        (1_201..1_800).forEach { s -> log.onGains(mapOf(beidou to 30f), s * 1_000L) }
        assertEquals("The jam's end", "GNSS gain control changed: 1561 MHz 45.0 dB", log.onGains(mapOf(beidou to 45f), 1_801_000L))
    }

    @Test
    fun noGainsNoLine() {
        assertNull(GnssGainLog().onGains(emptyMap(), 0L))
    }
}
