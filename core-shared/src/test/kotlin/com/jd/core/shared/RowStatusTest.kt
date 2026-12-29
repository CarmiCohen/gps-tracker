package com.jd.core.shared

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** ISSUE-DEC27.16-O352 (24): a row's status is a named value in the code and its unchanged code at the edges. */
class RowStatusTest {

    @Test
    fun theWireCodesAreTheOnesStoredRowsAndOtherVersionsUse() {
        assertEquals(
            listOf(
                "VALID", "NO_FIX", "GPS_SIGNAL_LOSS", "JUMP", "OUTLIER", "STALLED", "TAMPER", "GEOFENCE_BREACH",
                "ACOUSTIC_ALERT", "TILT_ALERT", "LIFT_ALERT", "SIT_ALERT", "VIBRATION_ALERT", "LIGHT_ALERT", "JAMMING_ALERT"
            ),
            RowStatus.known.map { it.code }
        )
    }

    @Test
    fun aStoredCodeReadsAsItsNamedValue() {
        RowStatus.known.forEach { assertEquals(it.code, it, RowStatus.fromWire(it.code)) }
        assertEquals("A row without a status", RowStatus.VALID, RowStatus.fromWire(""))
    }

    @Test
    fun anUnknownCodeIsKeptAsItCame() {
        val unknown = RowStatus.fromWire("GEOFENCE_EXIT")
        assertEquals("GEOFENCE_EXIT", unknown.code)
        assertEquals("GEOFENCE_EXIT", unknown.toString())
        assertTrue(unknown !in RowStatus.known)
        assertFalse(unknown.isOrdinary)
        assertFalse(unknown.isJump)
        assertFalse(unknown.isNoFix)
    }

    @Test
    fun theKindsOfStatus() {
        assertEquals(listOf(RowStatus.VALID, RowStatus.NO_FIX), RowStatus.known.filter { it.isOrdinary })
        assertEquals(listOf(RowStatus.JUMP, RowStatus.OUTLIER), RowStatus.known.filter { it.isJump })
        assertEquals(listOf(RowStatus.NO_FIX, RowStatus.GPS_SIGNAL_LOSS), RowStatus.known.filter { it.isNoFix })
    }

    @Test
    fun aMovementVerdictKeepsItsName() {
        SentinelLogic.SentinelStatus.entries.forEach { assertEquals(it.name, RowStatus.of(it).code) }
    }

    @Test
    fun aSerializedRowCarriesTheCodeAndReadsAnyCodeBack() {
        val json = Json { ignoreUnknownKeys = true }
        val text = json.encodeToString(LocationUpdate.serializer(), LocationUpdate(status = RowStatus.LIFT_ALERT))
        assertTrue(text, "\"status\":\"LIFT_ALERT\"" in text)
        assertEquals(RowStatus.LIFT_ALERT, json.decodeFromString(LocationUpdate.serializer(), text).status)
        assertEquals("OLD_KIND", json.decodeFromString(LocationUpdate.serializer(), """{"status":"OLD_KIND"}""").status.code)
        assertEquals(RowStatus.VALID, json.decodeFromString(LocationUpdate.serializer(), "{}").status)
    }
}
