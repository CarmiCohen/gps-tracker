package com.jd.core.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ISSUE-DEC24.6-O296: a GPS-only jammer fades nearly all of a band's satellites at once, evenly and from every side,
 * and lowers the band's gain, while the phone lies still; one side blocked, an uneven fall without a gain fall, too
 * few satellites, motion, a pressure change, a slow fade or a stopped engine is none. ISSUE-DEC26.4-O336: a band that
 * only vanished, all at once, is the engine pausing unless a measured fall began the episode. ISSUE-DEC31.2-O380: a fall
 * the receiver's own measurements do not share is the satellite report's, no jammer; without measurements the sky judges.
 */
class GpsOnlyJammingTest {

    /** Eight L1 satellites, two in each quarter of the sky, 30 to 44 dB-Hz (median 37). */
    private val l1 = listOf(10f, 60f, 100f, 150f, 200f, 250f, 290f, 340f)
        .mapIndexed { i, azimuth -> SkySatellite(skySatelliteId(1, i + 1), 1575, 30f + 2 * i, azimuth) }
    /** GLONASS's own band, which an L1 jammer leaves alone. */
    private val glonass = (1..4).map { SkySatellite(skySatelliteId(3, it), 1602, 35f, it * 90f - 45f) }

    private fun sky(
        atS: Int, satellites: List<SkySatellite>?, gain: Float? = null, still: Boolean = true, hPa: Float? = 1013f,
        measured: Map<SkySignal, Float>? = null
    ) = SkySample(atS * 1_000L, satellites, gain?.let { mapOf(1575 to it) }.orEmpty(), still, hPa, measured)

    /** The receiver's measurements of [satellites], at their levels. */
    private fun measuredOf(satellites: List<SkySatellite>) = satellites.associate { SkySignal(it.id, it.bandMhz) to it.cn0DbHz }

    private fun lose(db: Float, satellites: List<SkySatellite> = l1) =
        satellites.map { it.copy(cn0DbHz = it.cn0DbHz - db) }.filter { it.cn0DbHz > 0f } + glonass

    /** One sample a second: [clearS] seconds of a clear sky, then the jammed one; the alerts, by second. */
    private fun run(
        watch: GpsOnlyJammingWatch = GpsOnlyJammingWatch(),
        clearS: Int = 60,
        jammedS: Int = 30,
        jammed: (Int) -> SkySample = { sky(it, lose(15f)) },
        clear: (Int) -> SkySample = { sky(it, l1 + glonass) }
    ): Map<Int, SkyFall> = buildMap {
        for (s in 0 until clearS) watch.onSample(clear(s))?.let { put(s, it) }
        for (s in clearS until clearS + jammedS) watch.onSample(jammed(s))?.let { put(s, it) }
    }

    @Test
    fun anEvenFallOfAWholeBandFromAllSidesAlertsOnceWithTheLevels() {
        val alerts = run()
        assertEquals(listOf(65), alerts.keys.toList())
        val fall = alerts.getValue(65)
        assertEquals(1575, fall.bandMhz)
        assertEquals(8 to 8, fall.fallen to fall.clear)
        assertEquals(37f, fall.beforeDbHz, 0f)
        assertEquals(22f, fall.nowDbHz, 0f)
        assertNull(fall.gainDropDb)
        assertEquals("satellites only, 1575 MHz: 8 of 8 fell, 37 -> 22 dB-Hz", fall.text)
    }

    @Test
    fun aBandLostWholeAfterAnEvenFallAlertsAndAnotherBandUntouchedDoesNotHide() {
        // A jammer coming closer: the band fades evenly for two seconds, then is lost.
        val alerts = run(jammed = { sky(it, if (it < 62) lose(15f) else glonass) })
        assertEquals(listOf(65), alerts.keys.toList())
        assertEquals(0f, alerts.getValue(65).nowDbHz, 0f)
    }

    @Test
    fun aBandOrSkyVanishingAtOnceIsTheEnginePausingNotAJammer() {
        // The A15 at home: a band's satellites to 0 together, one left tracked, the gain fixed.
        val one = listOf(l1.last().copy(cn0DbHz = 40f))
        assertTrue(run(clear = { sky(it, l1 + glonass, gain = 6f) }, jammed = { sky(it, l1.map { s -> s.copy(cn0DbHz = 0f) }.dropLast(1) + one + glonass, gain = 6f) }).isEmpty())
        assertTrue(run(jammed = { sky(it, glonass) }).isEmpty())
        // The satellite count to 0.
        assertTrue(run(jammed = { sky(it, emptyList()) }).isEmpty())
        val judged = GpsOnlyJammingJudge.judge((0..60).map { sky(it, if (it < 60) l1 + glonass else glonass) })!!
        assertTrue(!judged.isNoiseFloorSeen)
    }

    @Test
    fun oneSideBlockedIsAWallOrATruckNotAJammer() {
        // The eastern half lost: half the band.
        assertTrue(run(jammed = { sky(it, l1.filter { s -> s.azimuthDeg >= 180f } + glonass) }).isEmpty())
        // Only the eastern half was seen (a barn's open door), all of it lost: two quarters only.
        val east = l1.filter { it.azimuthDeg < 180f }
        assertTrue(run(clear = { sky(it, east + glonass) }, jammed = { sky(it, glonass) }).isEmpty())
    }

    @Test
    fun theGainFallingConfirmsAFallTheSkyShapeCannot() {
        val east = l1.filter { it.azimuthDeg < 180f }
        val alerts = run(clear = { sky(it, east + glonass, gain = 0f) }, jammed = { sky(it, glonass, gain = -12f) })
        assertEquals(listOf(65), alerts.keys.toList())
        assertEquals(12f, alerts.getValue(65).gainDropDb!!, 0f)
        assertEquals("satellites only, 1575 MHz: 4 of 4 fell, 33 -> 0 dB-Hz, receiver gain down 12 dB", alerts.getValue(65).text)
        // A gain fall under half the satellites' fall confirms nothing.
        assertTrue(run(clear = { sky(it, east + glonass, gain = 0f) }, jammed = { sky(it, glonass, gain = -4f) }).isEmpty())
    }

    @Test
    fun anUnevenFallIsABlockingUnlessTheGainFell() {
        val losses = listOf(10f, 11f, 12f, 14f, 20f, 24f, 28f, 30f)
        val uneven = l1.zip(losses) { s, loss -> s.copy(cn0DbHz = s.cn0DbHz - loss) } + glonass
        assertTrue(run(jammed = { sky(it, uneven) }).isEmpty())
        assertEquals(listOf(65), run(clear = { sky(it, l1 + glonass, gain = 1f) }, jammed = { sky(it, uneven, gain = -9f) }).keys.toList())
    }

    @Test
    fun aSteadyGainDoesNotVetoAnEvenFallFromAllSides() {
        // Some chips report a gain that never moves: the gain only confirms.
        assertEquals(listOf(65), run(clear = { sky(it, l1 + glonass, gain = 1f) }, jammed = { sky(it, lose(15f), gain = 1f) }).keys.toList())
    }

    @Test
    fun fewSatellitesOrASmallFallIsNoJammer() {
        val three = l1.take(3)
        assertTrue(run(clear = { sky(it, three + glonass) }, jammed = { sky(it, glonass) }).isEmpty())
        assertTrue(run(jammed = { sky(it, lose(8f)) }).isEmpty())
    }

    @Test
    fun motionOrAPressureChangeIsNoJammer() {
        assertTrue(run(clear = { sky(it, l1 + glonass, still = it < 40) }).isEmpty())
        assertTrue(run(jammed = { sky(it, lose(15f), hPa = 1012.5f) }).isEmpty())
    }

    @Test
    fun aSlowFadeIsNoJammer() {
        val watch = GpsOnlyJammingWatch()
        val alerts = (0 until 360).mapNotNull { s -> watch.onSample(sky(s, lose(30f * (s / 300f).coerceAtMost(1f)))) }
        assertTrue(alerts.isEmpty())
    }

    @Test
    fun aFallUnderFiveSecondsIsAHiccupNotAJammer() {
        val watch = GpsOnlyJammingWatch()
        assertTrue(run(watch, jammedS = 5).isEmpty())
        // The clock starts again at the next fall.
        assertTrue(run(watch, clearS = 60, jammedS = 5, clear = { sky(65 + it, l1 + glonass) }, jammed = { sky(65 + it, lose(15f)) }).isEmpty())
    }

    @Test
    fun aStoppedEngineIsNoFall() {
        // The engine stopped and started again within the minute: its empty moment is no lost sky.
        assertTrue(run(clear = { sky(it, if (it == 30) null else l1 + glonass) }).isEmpty())
        assertTrue(run(jammed = { sky(it, null) }).isEmpty())
    }

    @Test
    fun theWatchReArmsOnlyOnceTheBandHasRecovered() {
        val watch = GpsOnlyJammingWatch()
        assertEquals(listOf(65), run(watch).keys.toList())
        assertTrue(watch.isAlerted)
        assertTrue(run(watch, clearS = 0, jammedS = 30, jammed = { sky(90 + it, lose(15f)) }).isEmpty())
        val again = run(watch, clearS = 60, jammedS = 10, clear = { sky(120 + it, l1 + glonass) }, jammed = { sky(120 + it, lose(15f)) })
        assertEquals(listOf(65), again.keys.toList())
    }

    @Test
    fun aFallTheReceiverStillMeasuresIsTheSatelliteReportsNotAJammer() {
        // The Redmi at 13:48: the status lost the band, the receiver kept measuring the same satellites at their levels.
        val told = mutableListOf<SkyFall>()
        val clearMeasured = measuredOf(l1 + glonass)
        val alerts = run(
            GpsOnlyJammingWatch { told += it },
            clear = { sky(it, l1 + glonass, measured = clearMeasured) },
            jammed = { sky(it, lose(15f), measured = clearMeasured) }
        )
        assertTrue(alerts.isEmpty())
        assertEquals(1, told.size)
        assertTrue(told.single().isReceiverSteady)
        assertEquals("satellites only, 1575 MHz: 8 of 8 fell, 37 -> 22 dB-Hz", told.single().text)
    }

    @Test
    fun aFallTheReceiverMeasuresTooOrLosesAlerts() {
        val told = mutableListOf<SkyFall>()
        val clear = { s: Int -> sky(s, l1 + glonass, measured = measuredOf(l1 + glonass)) }
        assertEquals(listOf(65), run(GpsOnlyJammingWatch { told += it }, clear = clear, jammed = { sky(it, lose(15f), measured = measuredOf(lose(15f))) }).keys.toList())
        // A jammer coming closer: the receiver loses the band's signals while the status still lists them, faded.
        assertEquals(listOf(65), run(clear = clear, jammed = { sky(it, lose(15f), measured = measuredOf(glonass)) }).keys.toList())
        assertTrue(told.isEmpty())
    }

    @Test
    fun withoutTheReceiversMeasurementsTheSkyAloneJudges() {
        val clear = { s: Int -> sky(s, l1 + glonass, measured = measuredOf(l1 + glonass)) }
        // The measurements stopped with the fall.
        assertEquals(listOf(65), run(clear = clear, jammed = { sky(it, lose(15f), measured = null) }).keys.toList())
        // Measurements through less than half of the minute before.
        assertEquals(listOf(65), run(clear = { sky(it, l1 + glonass, measured = measuredOf(l1 + glonass).takeIf { _ -> it >= 30 }) }, jammed = { sky(it, lose(15f), measured = measuredOf(l1 + glonass)) }).keys.toList())
        // The receiver measured only three of the fallen satellites before.
        val three = measuredOf(l1.take(3) + glonass)
        assertEquals(listOf(65), run(clear = { sky(it, l1 + glonass, measured = three) }, jammed = { sky(it, lose(15f), measured = three) }).keys.toList())
    }

    @Test
    fun aBandTheReceiverConfirmsIsJudgedBeforeOneItDoesNot() {
        val glonassClear = (1..4).map { SkySatellite(skySatelliteId(3, it), 1602, 35f, it * 90f - 45f) }
        val glonassLost = glonassClear.map { it.copy(cn0DbHz = 20f) }
        // L1 fell in the status only; GLONASS fell in both.
        val samples = (0..60).map { s ->
            if (s < 60) sky(s, l1 + glonassClear, measured = measuredOf(l1 + glonassClear))
            else sky(s, lose(15f).filter { it.bandMhz == 1575 } + glonassLost, measured = measuredOf(l1 + glonassLost))
        }
        val fall = GpsOnlyJammingJudge.judge(samples)!!
        assertEquals(1602, fall.bandMhz)
        assertTrue(!fall.isReceiverSteady)
    }

    @Test
    fun theMeasuredShareCountsTheStatusClearSatellitesTheReceiverMeasures() {
        val faint = SkySatellite(skySatelliteId(1, 30), 1575, 5f, 0f)
        assertEquals(3 to 8, measuredOfSky(l1 + faint, measuredOf(l1.take(3) + faint)))
        // Another band's signal of the same satellite is not this one.
        assertEquals(0 to 1, measuredOfSky(l1.take(1), mapOf(SkySignal(l1[0].id, 1176) to 40f)))
    }

    @Test
    fun aSideOfTheSkyIsAQuarterByAzimuth() {
        fun at(vararg azimuths: Float) = azimuths.map { SkySatellite(0, 1575, 30f, it) }
        assertTrue(GpsOnlyJammingJudge.isFromAllSides(at(10f, 100f, 200f)))
        assertTrue(GpsOnlyJammingJudge.isFromAllSides(at(-10f, 360f, 100f))) // 350, 0 and 100 degrees.
        assertTrue(!GpsOnlyJammingJudge.isFromAllSides(at(10f, 80f, 100f, 170f)))
    }

    @Test
    fun aSignalsBandIsTheNearestCentreOrItsConstellationsFirst() {
        assertEquals(1575, gnssBandMhz(1, 1.57542e9f))
        assertEquals(1575, gnssBandMhz(5, 1.57542e9f)) // BeiDou B1C shares L1.
        assertEquals(1561, gnssBandMhz(5, 1.561098e9f))
        assertEquals(1602, gnssBandMhz(3, 1.5985e9f))
        assertEquals(1176, gnssBandMhz(6, 1.17645e9f))
        assertEquals(1575, gnssBandMhz(6, null))
        assertEquals(1602, gnssBandMhz(3, null))
        assertEquals(1561, gnssBandMhz(5, 0f))
    }

    @Test
    fun theGainOfABandIsItsReadingsMedian() {
        val readings = listOf(
            GainReading(1, 1.57542e9f, -3f), GainReading(6, 1.57542e9f, -5f), GainReading(6, null, -4f), GainReading(3, 1.602e9f, 2f)
        )
        assertEquals(mapOf(1575 to -4f, 1602 to 2f), gainByBand(readings))
        assertEquals(emptyMap<Int, Float>(), gainByBand(emptyList()))
    }

    @Test
    fun aReportOlderThanFiveSecondsIsNone() {
        val report = GnssReport(1_000L, "sky")
        assertEquals("sky", report.freshAt(6_000L))
        assertNull(report.freshAt(6_001L))
    }

    @Test
    fun bothChecksGiveOneAlertPerEpisode() {
        val alerts = JammingAlerts()
        fun radio(s: Int, cn0: Float, cell: Int?) = RadioSample(s * 1_000L, cn0, cell, isCellNoService = cell == null)
        fun tick(s: Int, jammedSky: Boolean, cell: Int?) =
            alerts.onSample(radio(s, if (jammedSky) 3f else 32f, cell), sky(s, if (jammedSky) lose(15f) else l1 + glonass))
        val texts = buildMap {
            for (s in 0 until 60) tick(s, false, -85)?.let { put(s, it) }
            // The satellites go first, the cellular network five seconds after the alert: still one jammer.
            for (s in 60 until 90) tick(s, true, if (s < 70) -85 else null)?.let { put(s, it) }
            // Both back for a minute, then both fall at once: a new episode, the O184 text.
            for (s in 90 until 150) tick(s, false, -85)?.let { put(s, it) }
            for (s in 150 until 160) tick(s, true, null)?.let { put(s, it) }
        }
        assertEquals(listOf(65, 150), texts.keys.toList())
        assertTrue(texts.getValue(65).startsWith("satellites only, 1575 MHz"))
        assertEquals("satellites 32 -> 3 dB-Hz, cellular -85 -> no service", texts.getValue(150))
    }

    @Test
    fun aPhoneShuttingDownRaisesNoJammingAlarmWhenItsRadiosGoOff() {
        // The A15 on 2027-01-02 15:31: the shutdown broadcast, then the satellites and the network gone 9 s later.
        val alerts = JammingAlerts()
        fun radio(s: Int, cn0: Float, cell: Int?) = RadioSample(s * 1_000L, cn0, cell, isCellNoService = cell == null)
        for (s in 0 until 60) assertNull(alerts.onSample(radio(s, 32f, -110), sky(s, l1 + glonass)))
        alerts.stop()
        assertTrue(alerts.isStopped)
        for (s in 60 until 90) assertNull(alerts.onSample(radio(s, 0f, null), sky(s, lose(15f))))
    }

    @Test
    fun onlyTrackedMeasurementsCountTheirLevels() {
        val signals = listOf(
            MeasuredSignal(1, 1, 1.57542e9f, 35f, 0x1 or 0x8), // GPS L1, code and time of week.
            MeasuredSignal(6, 2, 1.57542e9f, 30f, 0x400), // Galileo E1 code lock only.
            MeasuredSignal(5, 3, 1.561098e9f, 12f, 0x0), // BeiDou searched for: STATE_UNKNOWN.
            MeasuredSignal(1, 1, 1.57542e9f, 38f, 0x10000), // The same GPS satellite's second L1 code, stronger.
            MeasuredSignal(3, 5, null, 26f, 0x80c0) // The S21FE's GLONASS: tracked without CODE_LOCK.
        )
        assertEquals(
            mapOf(
                SkySignal(skySatelliteId(1, 1), 1575) to 38f,
                SkySignal(skySatelliteId(6, 2), 1575) to 30f,
                SkySignal(skySatelliteId(3, 5), 1602) to 26f
            ),
            trackedLevels(signals)
        )
        assertTrue(!isTracked(0) && isTracked(0x80c0) && isTracked(0x1))
    }

    @Test
    fun eachMeasurementStateIsLoggedOnceWithItsSignalsAndLevel() {
        val log = MeasurementStateLog()
        fun signal(state: Int, cn0: Float) = MeasuredSignal(1, 1, null, cn0, state)
        assertEquals(
            "GNSS measurement states new this run: 0x0 left out: 2 of 3, median 12 dB-Hz, 0x80c0 tracked: 1 of 3, median 26 dB-Hz",
            log.onSignals(listOf(signal(0x80c0, 26f), signal(0, 12f), signal(0, 12f)))
        )
        assertNull(log.onSignals(listOf(signal(0, 14f), signal(0x80c0, 30f))))
        assertEquals("GNSS measurement states new this run: 0x4f tracked: 1 of 2, median 35 dB-Hz", log.onSignals(listOf(signal(0x4f, 35f), signal(0, 12f))))
    }

    @Test
    fun aFallHiddenByUnlockedSearchLevelsIsConfirmedOnceTheyAreLeftOut() {
        // The S21FE at 17:38 on 2027-01-02: the status fell 15 dB; the receiver keeps reporting each signal, but the
        // fallen ones without code lock at a 12 dB-Hz search level: only those measured at 22 or more show 10 dB.
        fun measurements(fallen: Boolean) = l1.map {
            MeasuredSignal(1, it.id - 1000, 1.57542e9f, if (fallen) 12f else it.cn0DbHz - 15f, if (fallen) 0x0 else 0x1)
        }
        val all = { fallen: Boolean -> measurements(fallen).associate { m -> SkySignal(skySatelliteId(1, m.svid), 1575) to m.cn0DbHz } }
        val unfiltered = (0..65).map { s -> sky(s, if (s < 60) l1 else lose(15f), measured = all(s >= 60)) }
        assertTrue(GpsOnlyJammingJudge.judge(unfiltered)!!.isReceiverSteady)
        val tracked = (0..65).map { s -> sky(s, if (s < 60) l1 else lose(15f), measured = trackedLevels(measurements(s >= 60))) }
        assertTrue(!GpsOnlyJammingJudge.judge(tracked)!!.isReceiverSteady)
    }
}
