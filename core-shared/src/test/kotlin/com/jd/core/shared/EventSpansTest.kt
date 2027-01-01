package com.jd.core.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** ISSUE-DEC23.19-O284: a start and its end shown as one line, short spans and their ends only under All. */
class EventSpansTest {
    private fun event(
        id: String, atMs: Long, text: UserText, source: EventSource = EventSource.SENSOR, kind: String? = null, trackerId: String? = null
    ) = EventEntry(id, atMs, source, EventLevel.INFO, text.message(), trackerId = trackerId, kind = kind, text = text)

    private fun EventSpans.english(): Map<String, String?> = summaries.mapValues { it.value.english() }

    private fun spans(vararg events: EventEntry) = eventSpans(events.toList()) { "t$it" }

    @Test
    fun `a relay drop merges with its return, a short one is listed only under All`() {
        val spans = spans(
            event("lost-1", 0L, UserText(UserTextKey.RELAY_CONNECTION_LOST)),
            event("back-1", 29_000L, UserText(UserTextKey.RELAY_CONNECTED)),
            event("lost-2", 100_000L, UserText(UserTextKey.RELAY_CONNECTION_LOST)),
            event("back-2", 100_000L + 437_000L, UserText(UserTextKey.RELAY_CONNECTED)),
            event("lost-3", 1_000_000L, UserText(UserTextKey.RELAY_CONNECTION_LOST)),
            event("back-3", 1_000_000L + SPAN_LENGTH_SHOWN_MS, UserText(UserTextKey.RELAY_CONNECTED)),
            event("lost-4", 3_000_000L, UserText(UserTextKey.RELAY_CONNECTION_LOST)) // Not yet back: its own line.
        )
        assertEquals(
            mapOf(
                "lost-1" to "Relay connection lost, for 29 s",
                "lost-2" to "Relay connection lost, for 7 min 17 s",
                "lost-3" to "Relay connection lost, until t1900000"
            ),
            spans.english()
        )
        assertEquals(setOf("lost-1", "back-1", "back-2", "back-3"), spans.detailIds)
    }

    @Test
    fun `a reconnect that tells its cause ends the merged line, a short drop still only under All`() {
        val spans = spans(
            event("lost-1", 0L, UserText(UserTextKey.RELAY_CONNECTION_LOST)),
            event("back-1", 14_000L, UserText(UserTextKey.RELAY_CONNECTED_RESTARTED)),
            event("lost-2", 100_000L, UserText(UserTextKey.RELAY_CONNECTION_LOST)),
            event("back-2", 160_000L, UserText(UserTextKey.RELAY_CONNECTED_KEPT_RUNNING))
        )
        assertEquals(
            mapOf(
                "lost-1" to "Relay connection lost, for 14 s; Relay connected: the relay had restarted",
                "lost-2" to "Relay connection lost, for 1 min 0 s; Relay connected: the relay kept running"
            ),
            spans.english()
        )
        assertEquals(setOf("lost-1", "back-1", "back-2"), spans.detailIds)
    }

    @Test
    fun `a drop of exactly 30 s stays under Main, and so does any Sensor offline`() {
        val spans = spans(
            event("lost", 0L, UserText(UserTextKey.RELAY_CONNECTION_LOST)),
            event("back", SHORT_SPAN_MS, UserText(UserTextKey.RELAY_CONNECTED)),
            event("off", 100_000L, userText(UserTextKey.SENSOR_OFFLINE, 35), EventSource.MONITOR),
            event("on", 101_000L, UserText(UserTextKey.SENSOR_ONLINE), EventSource.MONITOR)
        )
        assertEquals(setOf("back", "on"), spans.detailIds)
        assertEquals("No real-time connection with the Sensor, for 1 s", spans.english()["off"])
    }

    @Test
    fun `each phone's spans are its own`() {
        val spans = spans(
            event("monitor-lost", 0L, UserText(UserTextKey.RELAY_CONNECTION_LOST), EventSource.MONITOR),
            event("sensor-back", 60_000L, UserText(UserTextKey.RELAY_CONNECTED), trackerId = "A"),
            event("other-lost", 70_000L, UserText(UserTextKey.RELAY_CONNECTION_LOST), trackerId = "B"),
            event("a-lost", 80_000L, UserText(UserTextKey.RELAY_CONNECTION_LOST), trackerId = "A")
        )
        assertTrue(spans.summaries.isEmpty())
        assertTrue(spans.detailIds.isEmpty())
    }

    @Test
    fun `a duplicate Sensor's span runs from its first warning to its clearing, by its ID`() {
        val spans = spans(
            event("two", 0L, userText(UserTextKey.DUPLICATE_SENSOR, 2, "X")),
            event("other", 10_000L, userText(UserTextKey.DUPLICATE_SENSOR, 2, "Y")),
            event("three", 20_000L, userText(UserTextKey.DUPLICATE_SENSOR, 3, "X")),
            event("cleared", 240_000L, userText(UserTextKey.DUPLICATE_SENSOR_CLEARED, "X"))
        )
        assertEquals(setOf("two"), spans.summaries.keys)
        assertTrue(spans.english().getValue("two")!!.endsWith("Manual Device ID Setup)., for 4 min 0 s"))
        assertEquals(setOf("three", "cleared"), spans.detailIds)
    }

    @Test
    fun `no Monitor and no GPS fix merge, short ones only under All`() {
        val spans = spans(
            event("alone", 0L, UserText(UserTextKey.NO_MONITOR_CONNECTED)),
            event("monitor", 130_000L, UserText(UserTextKey.MONITOR_CONNECTED)),
            event("no-fix", 200_000L, userText(UserTextKey.NO_GPS_FIX, 15)),
            event("fix", 210_000L, UserText(UserTextKey.GPS_FIX_AGAIN))
        )
        assertEquals("No Monitor connected, for 2 min 10 s", spans.english()["alone"])
        assertEquals("No current GPS fix (none, or older than 15 s), for 10 s", spans.english()["no-fix"])
        assertEquals(setOf("monitor", "no-fix", "fix"), spans.detailIds)
    }

    @Test
    fun `a lost satellite status merges with its return, listed under Main however short`() { // ISSUE-DEC26.5-O335
        val spans = spans(
            event("lost", 0L, userText(UserTextKey.GNSS_STATUS_LOST, 29)),
            event("back", 10_000L, userText(UserTextKey.GNSS_STATUS_BACK, 45))
        )
        assertEquals(
            "Satellite status lost while the chip measures 29 satellites: no satellite count and no satellite jamming check, for 10 s",
            spans.english()["lost"]
        )
        assertEquals(setOf("back"), spans.detailIds)
    }

    @Test
    fun `chase mode ends with its reason, its steps only under All`() {
        val spans = spans(
            event("on", 0L, userText(UserTextKey.CHASE_MODE_ON, 80, 5)),
            event("step", 60_000L, userText(UserTextKey.CHASE_MODE_STEP, 49, 15)),
            event("off", 720_000L, UserText(UserTextKey.CHASE_MODE_OFF_HOME))
        )
        assertEquals(
            "Chase mode on: battery 80 %, only the location runs, a fix every 5 s, for 12 min 0 s; " +
                "Chase mode off: home again, all detection runs",
            spans.english()["on"]
        )
        assertEquals(setOf("step", "off"), spans.detailIds)
    }

    @Test
    fun `a service stop merges with the next start, a start alone keeps its line`() {
        val spans = spans(
            event("first", 0L, userText(UserTextKey.SERVICE_STARTED_VERSION, "1"), kind = SERVICE_STARTED_KIND),
            event("stop", 100_000L, userText(UserTextKey.SERVICE_STOPPED_BECAUSE, UserText(UserTextKey.EXIT_CRASH)), kind = SERVICE_STOPPED_KIND),
            event("start", 100_000L + 20 * 60_000L, userText(UserTextKey.SERVICE_STARTED_VERSION, "2"), kind = SERVICE_STARTED_KIND)
        )
        assertEquals(
            mapOf("stop" to "Sensor service stopped: app crashed, until t1300000; Sensor service started (version 2)"),
            spans.english()
        )
        assertEquals(setOf("start"), spans.detailIds)
    }
}
