package com.jd.app.monitor

import com.jd.core.shared.GeofenceConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The home radius typed as text (ISSUE-DEC2.9-O193). */
class RadiusInputTest {

    private fun parsed(text: String): Double = parseRadiusInput(text) ?: Double.NaN

    @Test
    fun wholeMetresAreTakenAsTyped() {
        assertEquals(155.0, parsed("155"), 0.0)
        assertEquals(155.0, parsed("  155 m "), 0.0)
        assertEquals(155.0, parsed("155M"), 0.0)
    }

    @Test
    fun decimalsRoundToWholeMetres() {
        assertEquals(121.0, parsed("120.6"), 0.0)
        assertEquals(121.0, parsed("120,6"), 0.0)
    }

    @Test
    fun anyDistanceFromZeroUpIsTaken() {
        assertEquals(0.0, parsed("0"), 0.0)
        assertEquals(5.0, parsed("5"), 0.0)
        assertEquals(25_000.0, parsed("25000"), 0.0)
        assertEquals(GeofenceConfig.MIN_RADIUS_METERS, parsed("0.2"), 0.0)
    }

    @Test
    fun notANumberIsRejected() {
        listOf("", "   ", "m", "abc", "-100", "1e3", "12.3.4", "100 km", "99999999999").forEach {
            assertNull("\"$it\"", parseRadiusInput(it))
        }
    }
}
