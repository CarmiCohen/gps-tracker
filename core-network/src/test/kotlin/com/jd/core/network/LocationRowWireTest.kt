package com.jd.core.network

import com.jd.core.shared.LocationUpdate
import com.jd.core.shared.RowStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Chapter 203: live and backfilled rows share one encoder, and both carry satellites, signal and noise
 * (ISSUE-NOV15.5-O99 part 2). Only live rows carry `noiseOff` and `crit`. Chapter 207: battery, charging and
 * temperature travel on both, now that the forensic buffer keeps them (ISSUE-NOV17.3-O102). Chapter 244: the light
 * level travels on both as `lux` (SIMP-NOV22.4-S1). Chapter 247: the vibration travels on both as `vib`
 * (SIMP-NOV22.11-S1). Chapter 249: battery and temperature are left out while not known, and any temperature sent,
 * also -1 or below zero, is a reading (SIMP-NOV17.7-S1).
 */
@RunWith(RobolectricTestRunner::class)
class LocationRowWireTest {

    private fun row() = LocationUpdate(
        sequenceId = 42L, timestamp = 1_000L, lat = 32.1, lng = 34.8, status = RowStatus.VALID,
        satsUsed = 8, satsInView = 20, meanCn0DbHz = 33.5f, noiseDbfs = -60f, lightLux = 412.5f,
        batteryLevel = 57, isCharging = true, tempCelsius = 31.4f, vibrationG = 0.25f,
        isNoiseDetectionOff = true, isCritical = true
    )

    @Test
    fun backfilledRowCarriesSatellitesSignalAndNoise() {
        val decoded = LocationRowWire.decode(LocationRowWire.encode(row(), "S1", live = false))

        assertEquals("S1", decoded.deviceId)
        assertEquals(42L, decoded.sequenceId)
        assertEquals(8, decoded.satsUsed)
        assertEquals(20, decoded.satsInView)
        assertEquals(33.5f, decoded.meanCn0DbHz!!, 0.001f)
        assertEquals(-60f, decoded.noiseDbfs!!, 0.001f)
        assertEquals(57, decoded.batteryLevel)
        assertTrue(decoded.isCharging)
        assertEquals(31.4f, decoded.tempCelsius!!, 0.001f)
        assertEquals(412.5f, decoded.lightLux!!, 0.001f)
        assertEquals(0.25f, decoded.vibrationG, 0.001f)
    }

    /** ISSUE-DEC26.3-O332: an alarm row's measured detail travels by key on live rows only; a broken one is left out. */
    @Test
    fun theAlarmsDetailTravelsOnLiveRowsOnly() {
        val detail = com.jd.core.shared.userText(com.jd.core.shared.UserTextKey.LIFT_DETAIL_ACCELEROMETER, 34, 1.0)
        val alarm = row().copy(status = RowStatus.LIFT_ALERT, alertDetail = detail)
        assertEquals(detail, LocationRowWire.decode(LocationRowWire.encode(alarm, "S1", live = true)).alertDetail)
        assertFalse(LocationRowWire.encode(alarm, "S1", live = false).has("det"))
        assertFalse(LocationRowWire.encode(row(), "S1", live = true).has("det"))
        val broken = LocationRowWire.encode(alarm, "S1", live = true).put("det", org.json.JSONObject().put("args", 5))
        assertNull(LocationRowWire.decode(broken).alertDetail)
    }

    /** ISSUE-DEC26.3-O333: a live alarm row is read back as one, for its trace line by sequence; a backfilled row never. */
    @Test
    fun anAlarmRowIsKnownOnArrivalAndTracedBySequence() {
        val alarm = row().copy(status = RowStatus.LIFT_ALERT, sequenceId = 4711L, isCritical = true)
        assertTrue(LocationRowWire.decode(LocationRowWire.encode(alarm, "S1", live = true)).isCritical)
        assertFalse(LocationRowWire.decode(LocationRowWire.encode(alarm, "S1", live = false)).isCritical)
        assertFalse(LocationRowWire.decode(LocationRowWire.encode(row().copy(isCritical = false), "S1", live = true)).isCritical)
        assertEquals("Alarm row LIFT_ALERT seq 4711 sent", alarmRowLine(alarm, "sent"))
    }

    /** ISSUE-DEC27.16-O352 (24): the status travels as its code; a code no value names comes back unchanged, none is VALID. */
    @Test
    fun theStatusTravelsAsItsCode() {
        val alarm = LocationRowWire.encode(row().copy(status = RowStatus.JAMMING_ALERT), "S1", live = true)
        assertEquals("JAMMING_ALERT", alarm.getString("status"))
        assertEquals(RowStatus.JAMMING_ALERT, LocationRowWire.decode(alarm).status)
        assertEquals("NEW_KIND", LocationRowWire.decode(alarm.put("status", "NEW_KIND")).status.code)
        alarm.remove("status")
        assertEquals(RowStatus.VALID, LocationRowWire.decode(alarm).status)
    }

    /** ISSUE-DEC23.20-O285: only the relay marks its join replay; a Sensor's own row never carries the mark. */
    @Test
    fun theRelaysReplayMarkIsReadAndNeverSent() {
        val live = LocationRowWire.encode(row(), "S1", live = true)
        assertFalse(live.has("replay"))
        assertFalse(LocationRowWire.decode(live).isRelayReplay)
        assertTrue(LocationRowWire.decode(live.put("replay", true)).isRelayReplay)
    }

    @Test
    fun liveRowCarriesTheVibrationAsVib() {
        val live = LocationRowWire.encode(row(), "S1", live = true)
        assertEquals(0.25, live.getDouble("vib"), 0.001)
        assertEquals(0.25f, LocationRowWire.decode(live).vibrationG, 0.001f)
    }

    @Test
    fun onlyLiveRowsCarryNoiseOffAndCritical() {
        val backfill = LocationRowWire.encode(row(), "S1", live = false)
        assertFalse(backfill.has("noiseOff"))
        assertFalse(backfill.has("crit"))

        val live = LocationRowWire.encode(row(), "S1", live = true)
        assertTrue(live.getBoolean("noiseOff"))
        assertTrue(live.getBoolean("crit"))
    }

    /** ISSUE-DEC1.2-O184: the jamming check's signals travel on live rows only, left out while not known. */
    @Test
    fun liveRowsCarryTheJammingSignals() {
        val jammed = row().copy(gnssCn0DbHz = 0f, isCellNoService = true)
        val live = LocationRowWire.decode(LocationRowWire.encode(jammed, "S1", live = true))
        assertEquals(0f, live.gnssCn0DbHz!!, 0f)
        assertNull(live.cellDbm)
        assertTrue(live.isCellNoService)

        val clear = LocationRowWire.decode(LocationRowWire.encode(row().copy(gnssCn0DbHz = 31.5f, cellDbm = -87), "S1", live = true))
        assertEquals(31.5f, clear.gnssCn0DbHz!!, 0.001f)
        assertEquals(-87, clear.cellDbm)
        assertFalse(clear.isCellNoService)

        val backfill = LocationRowWire.encode(jammed, "S1", live = false)
        listOf("gnssCn0", "cellDbm", "cellNone").forEach { assertFalse(it, backfill.has(it)) }
        val unknown = LocationRowWire.encode(LocationUpdate(sequenceId = 1L), "S1", live = true)
        listOf("gnssCn0", "cellDbm", "cellNone").forEach { assertFalse(it, unknown.has(it)) }
        assertNull(LocationRowWire.decode(unknown).gnssCn0DbHz)
    }

    @Test
    fun unknownValuesAreLeftOutAndReadBackAsUnknown() {
        val encoded = LocationRowWire.encode(LocationUpdate(sequenceId = 1L), "S1", live = false)
        listOf("sats", "satsView", "snr", "noise", "lux", "batt", "temp").forEach { assertFalse(it, encoded.has(it)) }

        val decoded = LocationRowWire.decode(encoded)
        assertNull(decoded.batteryLevel)
        assertNull(decoded.tempCelsius)
        assertEquals(-1, decoded.satsUsed)
        assertEquals(-1, decoded.satsInView)
        assertNull(decoded.meanCn0DbHz)
        assertNull(decoded.noiseDbfs)
        assertNull(decoded.lightLux)
    }

    /** Chapter 249 (SIMP-NOV17.7-S1): a cold phone's -1 C and 0 C, and an empty battery, are readings, not unknown. */
    @Test
    fun freezingTemperatureAndEmptyBatteryAreReadings() {
        for (temp in listOf(-1f, 0f, -12.5f)) {
            val cold = row().copy(tempCelsius = temp, batteryLevel = 0)
            val decoded = LocationRowWire.decode(LocationRowWire.encode(cold, "S1", live = true))
            assertEquals(temp, decoded.tempCelsius!!, 0.001f)
            assertEquals(0, decoded.batteryLevel)
        }
    }

    /** Chapter 249: a Sensor before Nov23.1 sent `batt` -1 when not known; it reads back as not known. */
    @Test
    fun olderSensorsUnknownBatteryReadsAsUnknown() {
        val older = LocationRowWire.encode(row(), "S1", live = true).put("batt", -1)
        assertNull(LocationRowWire.decode(older).batteryLevel)
    }

    /** Chapter 214 (ISSUE-NOV17.15-O114): plugged in travels as `plg`; a row without it reads back as not known. */
    @Test
    fun pluggedInTravelsAndIsUnknownWhenLeftOut() {
        val held = row().copy(isCharging = false, isPluggedIn = true)
        val decoded = LocationRowWire.decode(LocationRowWire.encode(held, "S1", live = true))
        assertFalse(decoded.isCharging)
        assertEquals(true, decoded.isPluggedIn)

        val older = LocationRowWire.encode(row(), "S1", live = true)
        assertFalse(older.has("plg"))
        assertNull(LocationRowWire.decode(older).isPluggedIn)
    }

    /** ISSUE-NOV29.4-O173: the sitting period travels on live rows only, and is absent from older Sensors' rows. */
    @Test
    fun theSittingPeriodTravelsOnLiveRowsOnly() {
        val seated = LocationRowWire.decode(LocationRowWire.encode(row().copy(isSeated = true), "S1", live = true))
        assertTrue(seated.isSeated)
        assertNull(seated.sitForMs)

        val ended = row().copy(sitForMs = 720_000L, sitAgoMs = 120_000L)
        val decoded = LocationRowWire.decode(LocationRowWire.encode(ended, "S1", live = true))
        assertFalse(decoded.isSeated)
        assertEquals(720_000L, decoded.sitForMs)
        assertEquals(120_000L, decoded.sitAgoMs)

        val backfill = LocationRowWire.encode(ended.copy(isSeated = true), "S1", live = false)
        listOf("seated", "sitFor", "sitAgo").forEach { assertFalse(it, backfill.has(it)) }
        val older = LocationRowWire.decode(LocationRowWire.encode(row(), "S1", live = true))
        assertFalse(older.isSeated)
        assertNull(older.sitForMs)
        assertNull(older.sitAgoMs)
    }

    /** ISSUE-JAN1.11-O389: the felt rest travels on live rows only; an older Sensor's row reads as not at rest. */
    @Test
    fun theFeltRestTravelsOnLiveRowsOnly() {
        val resting = row().copy(isFeltAtRest = true)
        assertTrue(LocationRowWire.decode(LocationRowWire.encode(resting, "S1", live = true)).isFeltAtRest)
        assertFalse(LocationRowWire.encode(resting, "S1", live = false).has("rest"))
        val older = LocationRowWire.encode(row(), "S1", live = true)
        assertFalse(older.has("rest"))
        assertFalse(LocationRowWire.decode(older).isFeltAtRest)
    }
}
