package com.jd.core.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ISSUE-DEC1.2-O184: the jamming signature is the satellites and the cellular network falling together within
 * seconds while the phone lies still; motion, a pressure change, a slow fade, one signal alone, or an unknown cellular
 * level is none.
 */
class JammingWatchTest {

    private fun sample(atS: Int, cn0: Float?, cell: Int?, noService: Boolean = false, still: Boolean = true, hPa: Float? = 1013f) =
        RadioSample(atS * 1_000L, cn0, cell, noService, still, hPa)

    /** One sample a second: [clearS] seconds of clear signals, then the jammed ones; the alerts, by second. */
    private fun run(
        watch: JammingWatch = JammingWatch(),
        clearS: Int = 60,
        jammedS: Int = 30,
        jammed: (Int) -> RadioSample = { sample(it, 3f, null, noService = true) },
        clear: (Int) -> RadioSample = { sample(it, 32f, -85) }
    ): Map<Int, RadioDrop> = buildMap {
        for (s in 0 until clearS) watch.onSample(clear(s))?.let { put(s, it) }
        for (s in clearS until clearS + jammedS) watch.onSample(jammed(s))?.let { put(s, it) }
    }

    @Test
    fun bothSignalsFallingWhileStillAlertOnceWithTheLevels() {
        val alerts = run()
        assertEquals(listOf(60), alerts.keys.toList())
        val drop = alerts.getValue(60)
        assertEquals(RadioDrop(32f, 3f, -85, null), drop)
        assertEquals("satellites 32 -> 3 dB-Hz, cellular -85 -> no service", drop.text)
    }

    @Test
    fun aCellularLevelTwentyDbLowerCountsAsFallen() {
        assertEquals(listOf(60), run(jammed = { sample(it, 0f, -110) }).keys.toList())
        assertTrue(run(jammed = { sample(it, 0f, -100) }).isEmpty()) // 15 dB only.
    }

    @Test
    fun aSecondSignalFallingSecondsLaterStillMatches() {
        val alerts = run(jammed = { s -> if (s < 70) sample(s, 2f, -85) else sample(s, 2f, null, noService = true) })
        assertEquals(listOf(70), alerts.keys.toList())
    }

    @Test
    fun motionOrAPressureChangeIsATunnelOrALiftNotAJammer() {
        assertTrue(run(clear = { sample(it, 32f, -85, still = it < 40) }).isEmpty())
        assertTrue(run(jammed = { sample(it, 3f, null, noService = true, hPa = 1012.5f) }).isEmpty())
    }

    @Test
    fun aSlowFadeIndoorsIsNoJammer() {
        // Both fade over five minutes to the same jammed levels.
        val watch = JammingWatch()
        val alerts = (0 until 360).mapNotNull { s ->
            val f = (s / 300f).coerceAtMost(1f)
            watch.onSample(sample(s, 32f - 29f * f, if (f < 1f) (-85 - 30 * f).toInt() else null, noService = f >= 1f))
        }
        assertTrue(alerts.isEmpty())
    }

    @Test
    fun oneSignalAloneOrAnUnknownCellularLevelIsNoJammer() {
        assertTrue(run(jammed = { sample(it, 3f, -85) }).isEmpty()) // Satellites only: a roof, a garage.
        assertTrue(run(jammed = { sample(it, 32f, null, noService = true) }).isEmpty()) // Cellular only.
        // No SIM: never in service, so no level before.
        assertTrue(run(clear = { sample(it, 32f, null) }, jammed = { sample(it, 3f, null) }).isEmpty())
        assertTrue(run(clear = { sample(it, 32f, null, noService = true) }).isEmpty())
    }

    @Test
    fun theWatchReArmsOnlyOnceASignalHasRecovered() {
        val watch = JammingWatch()
        assertEquals(listOf(60), run(watch).keys.toList())
        // Still jammed: no second alert.
        assertTrue(run(watch, clearS = 0, jammedS = 30, jammed = { sample(90 + it, 3f, null, noService = true) }).isEmpty())
        // Back for a minute, then jammed again: a new alert.
        val again = run(
            watch, clearS = 60, jammedS = 5,
            clear = { sample(120 + it, 31f, -86) }, jammed = { sample(120 + it, 1f, null, noService = true) }
        )
        assertEquals(listOf(60), again.keys.toList())
    }

    @Test
    fun withoutSamplesBeforeTheDropNothingIsJudged() {
        assertNull(JammingJudge.bothFell(emptyList()))
        assertNull(JammingJudge.bothFell(listOf(sample(0, 32f, -85), sample(5, 3f, null, noService = true))))
        assertNotNull(JammingJudge.bothFell(listOf(sample(0, 32f, -85), sample(25, 3f, null, noService = true))))
    }

    @Test
    fun theMedianSignalOfTheSatellitesInViewIsZeroWithNone() {
        fun sat(cn0: Float) = SatelliteReading(1, 1, cn0, false)
        assertEquals(0f, medianCn0DbHz(emptyList()), 0f)
        assertEquals(30f, medianCn0DbHz(listOf(sat(40f), sat(10f), sat(30f))), 0f)
        assertEquals(25f, medianCn0DbHz(listOf(sat(40f), sat(10f), sat(30f), sat(20f))), 0f)
    }
}
