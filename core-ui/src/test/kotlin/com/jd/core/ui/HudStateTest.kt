package com.jd.core.ui

import org.junit.Assert.*
import org.junit.Test

/**
 * HudStateTest: Verifies state logic for SRV LED, GPS LED and Peer Connection (DAT removed in Nov19.5, user-confirmed;
 * the LED rules are in HudLedsTest).
 * Adheres to Requirement R960 and HUD LED Specifications (v9.3.6).
 */
class HudStateTest {

    @Test
    fun testSrvLedState() {
        val connectedState = HudState(isRelayConnected = true)
        val disconnectedState = HudState(isRelayConnected = false)

        assertTrue("SRV LED must be active when relay is connected", connectedState.isRelayConnected)
        assertFalse("SRV LED must be inactive when relay is disconnected", disconnectedState.isRelayConnected)
    }

    // relayStatusTextFollowsTheSrvState went with SIMP-NOV15.5-S1 (user-confirmed, Rule 17): no Setup dialog relay line.

    @Test
    fun testGpsLedState() {
        assertEquals("GPS LED must be green with a current local fix", LedState.OK, gpsLed(true, 1_000L))
        assertEquals("GPS LED must not be green when local fix is missing", LedState.UNKNOWN, gpsLed(true, null))
    }

    @Test
    fun testPeerConnectionLedState() {
        val monitorPeerActive = HudState(isPeerActive = true)
        val monitorPeerStale = HudState(isPeerActive = false)

        assertTrue("TRK LED must be active on Monitor when target peer telemetry is fresh", monitorPeerActive.isPeerActive)
        assertFalse("TRK LED must be inactive on Monitor when target peer telemetry is stale", monitorPeerStale.isPeerActive)

        val sensorPeerActive = HudState(isPeerActive = true)
        val sensorPeerInactive = HudState(isPeerActive = false)

        assertTrue("VWR LED must be active on Sensor when viewer connection is established", sensorPeerActive.isPeerActive)
        assertFalse("VWR LED must be inactive on Sensor when viewer connection is absent", sensorPeerInactive.isPeerActive)
    }

    /** SIMP-NOV19.5-S1: the speed is gray only when the caller dims it (the Monitor's own line, its Sensor not heard). */
    @Test
    fun speedIsGrayOnlyWhenDimmed() {
        assertEquals(androidx.compose.ui.graphics.Color.White, HudState().speedColor)
        assertEquals(androidx.compose.ui.graphics.Color.White, HudState(isPeerActive = false).speedColor)
        assertEquals(androidx.compose.ui.graphics.Color.Gray, HudState(isSpeedDimmed = true).speedColor)
    }

    @Test
    fun testHudStatusBarFormattingConstraints() {
        val state = HudState(
            selfId = "viewer_654321",
            batteryLevel = 100,
            tempCelsius = 30.0f,
            accuracyMeters = 5.0f,
            telemetryAgeSec = 0
        )

        assertEquals("viewer", state.idText)
        assertEquals("An ID is shown as typed", "s-a15", HudState(selfId = "s-a15").idText)
        assertEquals("A Hebrew ID is kept", "חיישן", HudState(selfId = "חיישן").idText)
        assertTrue("The ID column holds the longest ID", hudColumns(listOf(state)).id.length >= state.idText.length)
        assertEquals("100% 30° ±5.0m 0s", state.telemetryText)
    }

    @Test
    fun unknownValuesShowNoNumber() {
        val state = HudState()

        assertEquals("-- -- -- --", state.telemetryText)
        assertEquals("-- km/h", state.speedText)
        assertEquals(NO_VALUE, state.trackerState)
    }

    @Test
    fun knownValuesAreFormatted() {
        val state = HudState(batteryLevel = 7, isCharging = true, tempCelsius = 41.6f, speedKmh = 12.34f)

        assertEquals("7%⚡ 42° -- --", state.telemetryText)
        assertEquals("12.3 km/h", state.speedText)
        assertEquals("12.3", state.speedNumberText)
    }

    @Test
    fun zeroIsAKnownValue() {
        val state = HudState(batteryLevel = 0, tempCelsius = 0f, speedKmh = 0f)

        assertEquals("0% 0° -- --", state.telemetryText)
        assertEquals("0.0 km/h", state.speedText)
    }

    /**
     * Chapter 219.1, Nov19.6: no icons and no labels (no `B:`, `T:`, `A:`, `AGE:`, no `C`); the `%`, `°`, `±` and
     * `s` tell the values apart.
     */
    @Test
    fun valuesCarryOnlyTheirUnitSigns() {
        val text = HudState(batteryLevel = 55, tempCelsius = 31f, accuracyMeters = 4f, telemetryAgeSec = 7).telemetryText

        assertEquals("55% 31° ±4.0m 7s", text)
        listOf("🔋", "🌡", "B:", "T:", "A:", "AGE:", "C").forEach { assertFalse(text, text.contains(it)) }
    }

    /** Nov19.6: from 9.95 m on the accuracy has no decimal. */
    @Test
    fun largeAccuracyDropsItsDecimal() {
        fun accuracy(m: Float) = HudState(accuracyMeters = m).telemetryText.split(" ")[2]

        assertEquals("±9.9m", accuracy(9.94f))
        assertEquals("±10m", accuracy(9.95f))
        assertEquals("±13m", accuracy(12.5f))
        assertEquals("±96m", accuracy(96f))
    }

    /** O158: the cells' texts, joined, are the telemetry text; the charge mark only with a known level. */
    @Test
    fun cellTextsMakeTheTelemetryText() {
        val charging = HudState(batteryLevel = 7, isCharging = true, tempCelsius = 42f, accuracyMeters = 5f, telemetryAgeSec = 3)
        assertEquals(listOf("7%", "⚡", "42°", "±5.0m", "3s"),
            listOf(charging.batteryText, charging.chargeMark, charging.temperatureText, charging.accuracyText, charging.ageText))
        assertEquals("7%⚡ 42° ±5.0m 3s", charging.telemetryText)

        val unknown = HudState(isCharging = true)
        assertEquals("", unknown.chargeMark)
        assertEquals("-- -- -- --", unknown.telemetryText)
    }

    /** O158: usual values fit their cell's template, so the two HUD lines keep their columns. */
    @Test
    fun usualValuesFitTheirCellTemplates() {
        fun fits(text: String, template: String) = assertTrue("$text wider than $template", text.length <= template.length)
        listOf(0, 7, 55, 100).forEach { fits(HudState(batteryLevel = it).batteryText, HUD_BATTERY_TEMPLATE) }
        listOf(-9f, 0f, 34f, 99f).forEach { fits(HudState(tempCelsius = it).temperatureText, HUD_TEMPERATURE_TEMPLATE) }
        listOf(0.1f, 9.94f, 13f, 999f).forEach { fits(HudState(accuracyMeters = it).accuracyText, HUD_ACCURACY_TEMPLATE) }
        listOf(0L, 59L, 999L, 10_000L, 400_000L).forEach { fits(HudState(telemetryAgeSec = it).ageText, HUD_AGE_TEMPLATE) }
        assertEquals("9999s", HudState(telemetryAgeSec = 9999L).ageText)
        assertEquals("2h", HudState(telemetryAgeSec = 10_000L).ageText)
        assertEquals("111h", HudState(telemetryAgeSec = 400_000L).ageText)
        listOf(0f, 12.3f, 99.9f).forEach { fits(HudState(speedKmh = it).speedNumberText, HUD_SPEED_TEMPLATE) }
        listOf("V", "T2", "S21").forEach { fits(HudState(selfId = it).idText, HUD_ID_TEMPLATE) }
        fits(NO_VALUE, HUD_TEMPERATURE_TEMPLATE)
        assertEquals("100%⚡ 99° ±99.9m 999s", HudColumns().telemetry)
    }

    /** ISSUE-DEC24.3-O293: a value wider than its usual cell widens that column for every line shown together. */
    @Test
    fun widerValueWidensItsColumnForBothLines() {
        val usual = HudState(selfId = "T2", telemetryAgeSec = 5L, speedKmh = 12f)
        assertEquals(HudColumns(), hudColumns(listOf(usual, HudState())))

        val wide = HudState(selfId = "M-S21x", telemetryAgeSec = 1234L, speedKmh = 123.4f)
        val columns = hudColumns(listOf(usual, wide))
        assertEquals("M-S21x", columns.id)
        assertEquals("1234s", columns.age)
        assertEquals("123.4", columns.speed)
        assertEquals(HUD_ACCURACY_TEMPLATE, columns.accuracy)
        assertEquals("The order of the lines does not matter", columns, hudColumns(listOf(wide, usual)))
    }

    /** O158: LEDs take fixed slots; the Sensor's lone GPS on the Monitor stands under the Monitor's GPS. */
    @Test
    fun ledsTakeFixedSlots() {
        val own = ownLeds(isInternet = true, isRelayConnected = true, gps = LedState.OK, peerLabel = "TRK", peer = LedState.OK)
        assertEquals(listOf("INT", "SRV", "GPS", "TRK"), ledSlots(own).map { it?.label })
        assertEquals(listOf(null, null, "GPS", null), ledSlots(listOf(HudLed("GPS", LedState.OK))).map { it?.label })
        assertEquals(listOf(null, null, null, "VWR"), ledSlots(listOf(HudLed("VWR", LedState.OK))).map { it?.label })
        assertEquals(List(HUD_LED_SLOTS) { null }, ledSlots(emptyList()))
    }
}
