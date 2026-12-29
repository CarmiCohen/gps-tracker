package com.jd.core.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** ISSUE-NOV25.9-O140: the Monitor's tamper score, one count per kind within 3 min, one finding per incident. */
class TamperSuspicionTest {

    private val limit = tamperLimitForSensitivity(DEFAULT_TAMPER_SENSITIVITY)

    @Test
    fun `each kind counts once, Home Points and GPS jumps not at all`() {
        val watch = TamperWatch()
            .onRow(RowStatus.VIBRATION_ALERT, 0L)
            .onRow(RowStatus.VIBRATION_ALERT, 1_000L)
            .onRow(RowStatus.GEOFENCE_BREACH, 2_000L)
            .onRow(RowStatus.JUMP, 3_000L)
        assertEquals(listOf(TamperEvidence.VIBRATION), watch.evidence(3_000L))
        assertEquals(1, watch.score(3_000L))
    }

    @Test
    fun `the default limit needs two kinds`() {
        assertEquals(1, limit)
        val one = TamperWatch().onRow(RowStatus.SIT_ALERT, 0L)
        assertNull(one.evaluate(0L, limit).second)
        val finding = one.onRow(RowStatus.VIBRATION_ALERT, 1_000L).evaluate(1_000L, limit).second
        assertEquals(listOf(TamperEvidence.SIT, TamperEvidence.VIBRATION), finding?.evidence)
        assertEquals("Tamper evidence within 3 min: sit, vibration", finding?.text?.english())
        assertEquals(UserTextKey.TAMPER_EVIDENCE.name, finding?.text?.key)
    }

    /** ISSUE-DEC26.2-O328: the Sensor's cool-down is per kind and shorter than the window, so repeats are no new kind. */
    @Test
    fun `repeats of one kind are one kind`() {
        assertTrue(ALERT_COOL_DOWN_MS < TAMPER_WINDOW_MS)
        val noise = TamperWatch()
            .onRow(NOISE_KIND, 0L)
            .onRow(NOISE_KIND, ALERT_COOL_DOWN_MS)
            .onRow(NOISE_KIND, 2 * ALERT_COOL_DOWN_MS)
        assertEquals(listOf(TamperEvidence.NOISE), noise.evidence(2 * ALERT_COOL_DOWN_MS))
        assertNull("One noise source alone", noise.evaluate(2 * ALERT_COOL_DOWN_MS, limit).second)
    }

    @Test
    fun `going offline counts only right after other evidence`() {
        assertTrue(TamperWatch().onLink(true, 0L).evidence(0L).isEmpty())
        val after = TamperWatch().onRow(RowStatus.LIFT_ALERT, 0L).onLink(true, 36_000L)
        assertEquals(listOf(TamperEvidence.LIFT, TamperEvidence.OFFLINE), after.evidence(36_000L))
        assertEquals(3, after.score(36_000L))
        val before = TamperWatch().onLink(true, 0L).onLink(false, 10_000L).onRow(RowStatus.LIFT_ALERT, 20_000L)
        assertEquals("Offline before the evidence", listOf(TamperEvidence.LIFT), before.evidence(20_000L))
    }

    @Test
    fun `one finding per incident, again only when the score grows`() {
        val two = TamperWatch().onRow(RowStatus.SIT_ALERT, 0L).onRow(RowStatus.VIBRATION_ALERT, 0L)
        val (started, first) = two.evaluate(0L, limit)
        assertNotNull(first)
        val (held, none) = started.onRow(RowStatus.VIBRATION_ALERT, 5_000L).evaluate(5_000L, limit)
        assertNull("Same score", none)
        val (_, grown) = held.onRow(RowStatus.TILT_ALERT, 6_000L).evaluate(6_000L, limit)
        assertEquals(3, grown?.evidence?.size)
    }

    @Test
    fun `an incident ends once its evidence expires, and the next one is found again`() {
        val (started, _) = TamperWatch().onRow(RowStatus.SIT_ALERT, 0L).onRow(NOISE_KIND, 0L).evaluate(0L, limit)
        val (ended, none) = started.evaluate(TAMPER_WINDOW_MS, limit)
        assertNull(none)
        assertNull(ended.incidentScore)
        assertTrue("Expired evidence is dropped", ended.seenAtMs.isEmpty())
        val again = ended.onRow(RowStatus.SIT_ALERT, TAMPER_WINDOW_MS).onRow(RowStatus.LIGHT_ALERT, TAMPER_WINDOW_MS)
        assertNotNull(again.evaluate(TAMPER_WINDOW_MS, limit).second)
    }

    @Test
    fun `the slider sets the limit`() {
        assertEquals(2, tamperLimitForSensitivity(0.1f))
        assertEquals(1, tamperLimitForSensitivity(0.5f))
        assertEquals(0, tamperLimitForSensitivity(1.0f))
        assertEquals("1 point", tamperLimitText(0.5f).english())
        assertEquals("2 points", tamperLimitText(0.1f).english())
        assertNotNull("Most sensitive: one kind", TamperWatch().onRow(RowStatus.TILT_ALERT, 0L).evaluate(0L, 0).second)
    }

    private companion object {
        val NOISE_KIND = RowStatus.ACOUSTIC_ALERT
    }
}
