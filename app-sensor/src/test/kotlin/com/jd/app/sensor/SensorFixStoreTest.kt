package com.jd.app.sensor

import com.jd.core.ui.FixReading
import com.jd.core.ui.withLocalReadings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Chapter 232.1: the store keeps the time of the last satellite fix for the GPS LED, and a stop clears it (Nov19.5). */
class SensorFixStoreTest {

    @Test
    fun theLastSatelliteFixIsKeptUntilTheServiceStops() {
        val store = SensorFixStore()
        assertNull(store.satelliteFixTimeMs.value)

        store.markSatelliteFix(1_000L)
        store.publish(FixReading(timeMs = 900L, accuracyMeters = 5f, speedMps = null))
        assertEquals(1_000L, store.satelliteFixTimeMs.value)

        store.clear()
        assertNull(store.satelliteFixTimeMs.value)
        assertNull(store.fix.value)
    }

    /** ISSUE-DEC22.7-O264 limit 4: chase mode's slower fixes keep their speed on the HUD as long as they are current. */
    @Test
    fun theHudKeepsAChaseFixSpeedForTheStoreWindowAndAStopRestoresTheNormalOne() {
        val store = SensorFixStore()
        assertEquals(com.jd.core.ui.FIX_CURRENT_MS, store.currentMs.value)
        val chaseWindow = com.jd.core.shared.ChaseMode.chaseFixCurrentMs(30_000L)
        store.setCurrentMs(chaseWindow)

        val fix = FixReading(timeMs = 0L, accuracyMeters = 5f, speedMps = 10f)
        val battery = com.jd.core.ui.BatteryReading(level = 40, isCharging = false, tempCelsius = null)
        fun speedAt(ageMs: Long) = com.jd.core.ui.HudState().withLocalReadings(fix, battery, ageMs, store.currentMs.value).speedKmh
        assertEquals(36f, speedAt(25_000L)!!, 0.01f)
        assertNull("Gone once the fix is no longer current", speedAt(chaseWindow))

        store.clear()
        assertEquals(com.jd.core.ui.FIX_CURRENT_MS, store.currentMs.value)
        assertNull(speedAt(25_000L))
    }
}
