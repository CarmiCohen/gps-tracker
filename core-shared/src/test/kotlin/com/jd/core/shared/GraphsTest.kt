package com.jd.core.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Chapter 192 (ISSUE-NOV10.8-O84 part 3, Nov15.6): what the Graphs screens show of the samples. */
class GraphsTest {

    private val nowMs = 1_800_000_000_000L

    private fun sample(ageMinutes: Int, vararg readings: Pair<GraphField, Number?>) =
        GraphSample.of(nowMs - ageMinutes * GRAPH_SAMPLE_INTERVAL_MS, readings.toMap())

    @Test
    fun `a graph has one point a minute up to 360`() {
        assertEquals(60, graphPointCount(ViewPeriod.HOUR.durationMs))
        assertEquals(210, graphPointCount(210 * GRAPH_SAMPLE_INTERVAL_MS))
        assertEquals(360, graphPointCount(ViewPeriod.SIX_HOURS.durationMs))
        assertEquals(360, graphPointCount(ViewPeriod.DAY.durationMs))
        assertEquals(360, graphPointCount(ViewPeriod.WEEK.durationMs))
    }

    @Test
    fun `peaks stay peaks, the rest is averaged, and a point without samples is empty`() {
        val samples = listOf(
            sample(10, GraphField.VIBRATION_G to 0.2, GraphField.BATTERY_PERCENT to 80),
            sample(9, GraphField.VIBRATION_G to 0.9, GraphField.BATTERY_PERCENT to 70),
            sample(1, GraphField.VIBRATION_G to 0.1)
        )
        val startMs = nowMs - 12 * GRAPH_SAMPLE_INTERVAL_MS
        // Four points of 3 minutes: the samples 10 and 9 minutes old share the first point.
        val vibration = graphPoints(samples, GraphField.VIBRATION_G, startMs, nowMs, 4)
        assertEquals(listOf(0.9f, null, null, 0.1f), vibration)
        val battery = graphPoints(samples, GraphField.BATTERY_PERCENT, startMs, nowMs, 4)
        assertEquals(75f, battery[0]!!, 0.001f)
        assertNull("A sample without the field leaves its point empty", battery[3])
    }

    @Test
    fun `a sample at the start is outside, one a little after the end still counts`() {
        val samples = listOf(sample(60, GraphField.LATENCY_MS to 100), sample(-1, GraphField.LATENCY_MS to 300))
        val points = graphPoints(samples, GraphField.LATENCY_MS, nowMs - 3_600_000L, nowMs, 60)
        assertNull("The sample at the start covers the minute before it", points.first())
        assertEquals("A Sensor clock a minute ahead still shows its newest sample", 300f, points.last())
        assertTrue(graphPoints(samples, GraphField.LATENCY_MS, nowMs, nowMs, 60).isEmpty())
    }

    @Test
    fun `a panel's scale keeps its floor and ceiling and says the newest value and range`() {
        val samples = listOf(
            sample(3, GraphField.BATTERY_PERCENT to 64, GraphField.CHARGING to 0),
            sample(2, GraphField.BATTERY_PERCENT to 66, GraphField.CHARGING to 1),
            sample(1, GraphField.BATTERY_PERCENT to 65, GraphField.CHARGING to 1)
        )
        val battery = sensorGraphSections().single { it.title == "PHONE HEALTH" }.panels.first()
        val panel = graphPanel(battery, samples, nowMs - 3_600_000L, nowMs, 60)
        assertEquals(0f, panel.minY)
        assertEquals(100f, panel.maxY)
        // ISSUE-DEC22.10-O267: the unit is in the title only.
        assertEquals("Newest 65 · range 64 to 66", panel.summary)
        // A sample covers the minute before its time: 3, 2 and 1 minutes old are points 56, 57 and 58 of 60.
        assertEquals(listOf(false, true, true, false), panel.bands.single().points.subList(56, 60))
        assertTrue(panel.hasData)

        val noise = sensorGraphSections().single { it.title == "MOTION" }.panels.single { it.title == "Noise" }
        val quiet = graphPanel(noise, listOf(sample(1, GraphField.NOISE_DBFS to -70)), nowMs - 3_600_000L, nowMs, 60)
        assertEquals("A flat line still gets a scale", -70f, quiet.minY)
        assertEquals(-69f, quiet.maxY)
        val empty = graphPanel(noise, emptyList(), nowMs - 3_600_000L, nowMs, 60)
        assertFalse(empty.hasData)
        assertEquals("No data in this period", empty.summary)
    }

    @Test
    fun `vibration, tilt, noise and light are drawn with their limits`() {
        val motion = sensorGraphSections().single { it.title == "MOTION" }
        // Light: ISSUE-NOV22.4-O130; Lift: ISSUE-DEC26.0-O326; Barometer height: ISSUE-JAN1.0-O381.
        assertEquals(listOf("Vibration", "Tilt", "Lift", "Barometer height", "Noise", "Light"), motion.panels.map { it.title })
        assertEquals(GraphField.LIGHT_LUX, motion.panels[5].lines.first().field)
        assertEquals(GraphField.VIBRATION_LIMIT_G, motion.panels[0].lines.single { it.tone == GraphTone.LIMIT }.field)
        assertEquals(GraphField.TILT_LIMIT_DEG, motion.panels[1].lines.single { it.tone == GraphTone.LIMIT }.field)
        assertEquals(GraphField.LIFT_LIMIT_CM, motion.panels[2].lines.single { it.tone == GraphTone.LIMIT }.field)
        assertEquals(GraphField.BARO_LIMIT_M, motion.panels[3].lines.single { it.tone == GraphTone.LIMIT }.field)
        // ISSUE-NOV25.22-O144
        assertEquals(GraphField.NOISE_LIMIT_DBFS, motion.panels[4].lines.single { it.tone == GraphTone.LIMIT }.field)
        assertEquals(GraphField.LIGHT_LIMIT_LUX, motion.panels[5].lines.single { it.tone == GraphTone.LIMIT }.field)
    }

    /** ISSUE-JAN1.0-O381: the barometer panel only for a Sensor with a barometer, on the Monitor too, in m with the lift alerts. */
    @Test
    fun `the barometer panel shows only when the Sensor has a barometer`() {
        val spec = monitorGraphSections().single { it.title == "SENSOR - MOTION" }
        val startMs = nowMs - 3_600_000L
        val without = graphSection(spec, listOf(sample(1, GraphField.VIBRATION_G to 0.1)), startMs, nowMs, 60)
        assertFalse(without.panels.any { it.title == "Barometer height" })
        val samples = listOf(
            sample(3, GraphField.PRESSURE_HPA to 1013.2, GraphField.BARO_LIMIT_M to 0.8),
            sample(2, GraphField.PRESSURE_HPA to 1013.2, GraphField.BARO_RISE_M to 0.35, GraphField.BARO_LIMIT_M to 0.8),
            sample(1, GraphField.PRESSURE_HPA to 1013.1, GraphField.BARO_RISE_M to -0.9, GraphField.BARO_LIMIT_M to 0.8, GraphField.LIFT_ALERTS to 1)
        )
        val baro = graphSection(spec, samples, startMs, nowMs, 60).panels.single { it.title == "Barometer height" }
        assertEquals("m", baro.unit)
        assertEquals(listOf(null, 0.35f, -0.9f), baro.lines.first().points.subList(56, 59))
        assertTrue(baro.bands.single().points[58])
        assertTrue("Down stays in view: ${baro.minY}", baro.minY <= -0.9f)
    }

    /** ISSUE-DEC26.0-O326: the lift panel, on the Monitor too, by the minute and by the second. */
    @Test
    fun `the lift panel keeps a point's height farthest from rest, marks the lift alerts and has seconds`() {
        val lift = monitorGraphSections().single { it.title == "SENSOR - MOTION" }.panels.single { it.title == "Lift" }
        assertEquals("cm", lift.unit)
        assertTrue(lift.hasSeconds)
        val samples = listOf(
            sample(3, GraphField.LIFT_HEIGHT_CM to 12, GraphField.LIFT_LIMIT_CM to 20, GraphField.LIFT_ALERTS to 0),
            sample(2, GraphField.LIFT_HEIGHT_CM to -31, GraphField.LIFT_LIMIT_CM to 20, GraphField.LIFT_ALERTS to 0),
            sample(1, GraphField.LIFT_HEIGHT_CM to 37, GraphField.LIFT_LIMIT_CM to 20, GraphField.LIFT_ALERTS to 1)
        )
        val startMs = nowMs - 4 * GRAPH_SAMPLE_INTERVAL_MS
        // Two points of 2 minutes: 12 and -31 share the first.
        val panel = graphPanel(lift, samples, startMs, nowMs, 2)
        assertEquals(listOf(-31f, 37f), panel.lines.first().points)
        assertEquals(listOf(false, true), panel.bands.single().points)
        assertTrue("Down stays in view: ${panel.minY}", panel.minY <= -31f)
    }

    @Test
    fun `an older Sensor's samples without a limit draw no limit line, and the scale holds a limit above the peaks`() {
        val noise = sensorGraphSections().single { it.title == "MOTION" }.panels.single { it.title == "Noise" }
        val old = graphPanel(noise, listOf(sample(1, GraphField.NOISE_DBFS to -70)), nowMs - 3_600_000L, nowMs, 60)
        assertTrue(old.lines.single { it.label == "Limit" }.points.all { it == null })
        val new = graphPanel(
            noise, listOf(sample(1, GraphField.NOISE_DBFS to -70, GraphField.NOISE_LIMIT_DBFS to -42)), nowMs - 3_600_000L, nowMs, 60
        )
        assertEquals(listOf(-42f), new.lines.single { it.label == "Limit" }.points.filterNotNull())
        // ISSUE-DEC23.7-O276: the scale's top is the limit itself.
        assertEquals(-42f, new.maxY)
        assertEquals("Newest -70.0 · range -70.0", new.summary)
    }

    @Test
    fun `a spike above the usual values leaves the scale to them, the summary keeps its range and a limit stays in view`() {
        // ISSUE-DEC22.10-O267: the S21FE's Latency, 200 to 600 ms with one 9555 ms minute.
        val latencySamples = (2..60).map { sample(it, GraphField.LATENCY_MS to 200 + it * 6) } + sample(1, GraphField.LATENCY_MS to 9555)
        val latency = sensorGraphSections().single { it.title == "CONNECTION" }.panels.single { it.title == "Latency" }
        val panel = graphPanel(latency, latencySamples, nowMs - 3_600_000L, nowMs, 60)
        assertEquals("The 95th percentile's minute is the top", 0f to 548f, panel.minY to panel.maxY)
        assertEquals("Newest 9555 · range 212 to 9555", panel.summary)

        val light = sensorGraphSections().single { it.title == "MOTION" }.panels.single { it.title == "Light" }
        val bright = (2..60).map { sample(it, GraphField.LIGHT_LUX to 50, GraphField.LIGHT_LIMIT_LUX to 1500) } +
            sample(1, GraphField.LIGHT_LUX to 200_000, GraphField.LIGHT_LIMIT_LUX to 1500)
        assertEquals("The limit line stays in view", 1500f, graphPanel(light, bright, nowMs - 3_600_000L, nowMs, 60).maxY)
    }

    @Test
    fun `the scale's labels are round values inside it`() {
        val battery = sensorGraphSections().single { it.title == "PHONE HEALTH" }.panels.first()
        assertEquals(listOf(0f, 50f, 100f), graphPanel(battery, listOf(sample(1, GraphField.BATTERY_PERCENT to 64)), nowMs - 3_600_000L, nowMs, 60).ticks)
        val noise = sensorGraphSections().single { it.title == "MOTION" }.panels.single { it.title == "Noise" }
        val panel = graphPanel(
            noise, listOf(sample(2, GraphField.NOISE_DBFS to -70), sample(1, GraphField.NOISE_DBFS to -40)), nowMs - 3_600_000L, nowMs, 60
        )
        assertEquals("-70 to -40 fills the height (ISSUE-DEC23.7-O276)", -70f to -40f, panel.minY to panel.maxY)
        assertEquals(listOf(-60f, -40f), panel.ticks)
    }

    @Test
    fun `a line's value at the cursor is its point there, written with the field's digits`() {
        // ISSUE-DEC23.7-O276
        val noise = sensorGraphSections().single { it.title == "MOTION" }.panels.single { it.title == "Noise" }
        val line = graphPanel(noise, listOf(sample(1, GraphField.NOISE_DBFS to -70)), nowMs - 3_600_000L, nowMs, 60).lines.first()
        assertEquals("The newest point, the minute before now", -70f, line.valueAt(58.5f / 60))
        assertEquals("-70.0", line.valueText(line.valueAt(58.5f / 60)!!))
        assertEquals("A gap has no value", null, line.valueAt(0.5f))
        assertEquals("The right edge is the last point", line.points.last(), line.valueAt(1f))
        val battery = sensorGraphSections().single { it.title == "PHONE HEALTH" }.panels.first()
        val percent = graphPanel(battery, listOf(sample(1, GraphField.BATTERY_PERCENT to 64)), nowMs - 3_600_000L, nowMs, 60).lines.first()
        assertEquals("64", percent.valueText(64f))
    }

    @Test
    fun `every screen carries the period it was built for, so its axis has a handful of ticks`() {
        // ISSUE-DEC22.10-O268: the axis follows the state's own period, never the chip just tapped.
        val utc: (Long) -> Int = { 0 }
        ViewPeriod.entries.forEach { period ->
            listOf(null, nowMs - ViewPeriod.WEEK.durationMs).forEach { focus ->
                val sensor = sensorGraphScreen(emptyList(), period, nowMs, focusMs = focus)
                val monitor = monitorGraphScreen(emptyList(), emptyList(), period, nowMs, focusMs = focus)
                listOf(sensor, monitor).forEach { screen ->
                    assertEquals(period.durationMs, screen.window.spanMs)
                    assertEquals(period.durationMs, screen.endMs - screen.startMs)
                    assertTrue("$period, focus $focus: ${screen.ticks(utc).size} ticks", screen.ticks(utc).size in 1..8)
                }
            }
        }
        assertTrue("The empty state before the first build has none", GraphScreenState().ticks(utc).isEmpty())
    }

    @Test
    fun `the Sensor's screen has the agreed sections, connection first and the rows held offline last`() {
        val screen = sensorGraphScreen(listOf(sample(1, GraphField.VIBRATION_G to 0.1)), ViewPeriod.DAY, nowMs)
        assertEquals(listOf("CONNECTION", "MOTION", "GNSS", "PHONE HEALTH", "OTHER"), screen.sections.map { it.title })
        assertEquals(listOf("Rows held offline"), screen.sections.last().panels.map { it.title })
        assertEquals(nowMs - ViewPeriod.DAY.durationMs, screen.startMs)
        assertNull(screen.note)
        assertTrue(sensorGraphScreen(emptyList(), ViewPeriod.DAY, nowMs).note!!.startsWith("No samples yet"))
    }

    @Test
    fun `the Monitor shows the connection, the Sensor's graphs, both phones' GNSS and health, the rows last, and says when the Sensor's are old`() {
        val sensor = listOf(sample(10, GraphField.VIBRATION_G to 0.1))
        val own = listOf(sample(1, GraphField.ROWS_LIVE to 6, GraphField.ROWS_MISSING to 0))
        val screen = monitorGraphScreen(sensor, own, ViewPeriod.HOUR, nowMs)
        assertEquals(listOf("CONNECTION", "SENSOR - MOTION", "GNSS", "PHONE HEALTH", "OTHER"), screen.sections.map { it.title })
        assertEquals("Newest Sensor sample 10 min 0 s ago", screen.note)
        assertEquals(listOf("Relay link up", "Latency"), screen.sections.single { it.title == "CONNECTION" }.panels.map { it.title })
        val other = screen.sections.single { it.title == "OTHER" }
        assertEquals(listOf("Rows held offline", "Sensor rows"), other.panels.map { it.title })
        assertTrue(other.panels.single { it.title == "Sensor rows" }.hasData)
        assertNull(monitorGraphScreen(listOf(sample(1, GraphField.VIBRATION_G to 0.1)), own, ViewPeriod.HOUR, nowMs).note)
        assertTrue(monitorGraphScreen(emptyList(), own, ViewPeriod.HOUR, nowMs).note!!.startsWith("No Sensor samples yet"))
    }

    /** ISSUE-JAN2.6-O395: the connection first with its strip, the home distance heading the motion, sitting and the rows last. */
    @Test
    fun `the Graphs list puts the connection first and sitting with the rows last`() {
        fun GraphListEntry.name() = when (this) {
            is GraphListEntry.Heading -> section.title
            is GraphListEntry.Strip -> "strip"
            is GraphListEntry.HomeDistance -> "home"
            is GraphListEntry.Sitting -> "sitting"
            is GraphListEntry.Panel -> panel.title
        }
        val samples = listOf(sample(1, GraphField.VIBRATION_G to 0.1))
        val monitorScreen = monitorGraphScreen(samples, emptyList(), ViewPeriod.HOUR, nowMs)
        val monitor = monitorScreen.listEntries().map { it.name() }
        assertEquals(listOf("CONNECTION", "strip", "Relay link up", "Latency", "SENSOR - MOTION", "home", "Vibration"), monitor.take(7))
        assertEquals(listOf("OTHER", "sitting", "Rows held offline", "Sensor rows"), monitor.takeLast(4))
        assertEquals("Each graph once", monitor.size, monitor.toSet().size)

        val sensor = sensorGraphScreen(samples, ViewPeriod.HOUR, nowMs).listEntries().map { it.name() }
        assertEquals(listOf("CONNECTION", "Relay link up", "Latency", "MOTION", "home", "Vibration"), sensor.take(6))
        assertEquals(listOf("OTHER", "sitting", "Rows held offline"), sensor.takeLast(3))

        // A section with nothing to show has no heading; a lead without its section still shows, last.
        val orphan = GraphScreenState(
            sections = listOf(GraphSection(UserText(UserTextKey.GRAPHS_GNSS), emptyList())),
            homeDistance = monitorScreen.homeDistance
        )
        assertEquals(listOf("home"), orphan.listEntries().map { it.name() })
    }

    // Chapter 199 (ISSUE-NOV15.6-O100 parts 3 and 4, Nov16.8): why a gap, and the graphs of an event's time.

    private fun event(ageMinutes: Int, message: String, source: EventSource = EventSource.SENSOR, kind: String? = null) =
        EventEntry("e$ageMinutes-$message", nowMs - ageMinutes * GRAPH_SAMPLE_INTERVAL_MS, source, EventLevel.WARNING, message, kind = kind)

    private fun started(ageMinutes: Int, version: String) =
        event(ageMinutes, "$SERVICE_STARTED (version $version)", kind = SERVICE_STARTED_KIND)

    private fun stopped(ageMinutes: Int, reason: String? = null, source: EventSource = EventSource.SENSOR) =
        event(ageMinutes, reason?.let { "$SERVICE_STOPPED: $it" } ?: SERVICE_STOPPED, source, SERVICE_STOPPED_KIND)

    private val minute = GRAPH_SAMPLE_INTERVAL_MS

    @Test
    fun `a service stop lasts to the next start, or to now while none came`() {
        val events = listOf(
            started(50, "Nov16.7"),
            stopped(40, "app updated"),
            stopped(38), // The same stop, reported again: still the first one.
            started(30, "Nov16.8"),
            stopped(25, source = EventSource.MONITOR), // Not the Sensor's: ignored.
            stopped(10)
        )
        val stops = serviceStops(events, nowMs - 3_600_000L, nowMs, nowMs)
        assertEquals(
            listOf(
                ServiceStop(nowMs - 40 * minute, nowMs - 30 * minute, plainText("app updated"), isOngoing = false),
                ServiceStop(nowMs - 10 * minute, nowMs, UserText(UserTextKey.GRAPHS_STOPPED_ON_SENSOR), isOngoing = true)
            ),
            stops
        )
        assertTrue("A start without a stop before it is no stop", serviceStops(events.take(1), nowMs - 3_600_000L, nowMs, nowMs).isEmpty())
        assertEquals(
            "Only the stops overlapping the period",
            listOf(stops.first()),
            serviceStops(events, nowMs - 45 * minute, nowMs - 35 * minute, nowMs)
        )
        val format: (Long) -> String = { "${(nowMs - it) / minute}m" }
        assertEquals("40m for 10 min 0 s: app updated", stops[0].describe(format))
        assertEquals("10m until now: stopped on the Sensor phone", stops[1].describe(format))
    }

    @Test
    fun `the Graphs' texts go by key, a stop's reason by its event's key`() {
        // ISSUE-NOV25.22-O152.
        val events = listOf(
            event(50, "x", kind = SERVICE_STOPPED_KIND).copy(text = userText(UserTextKey.SERVICE_STOPPED_BECAUSE, UserTextKey.EXIT_CRASH)),
            started(40, "Dec21.2"),
            event(30, SERVICE_STOPPED, kind = SERVICE_STOPPED_KIND).copy(text = UserText(UserTextKey.SERVICE_STOPPED_EVENT))
        )
        val stops = serviceStops(events, nowMs - 60 * minute, nowMs, nowMs)
        assertEquals(listOf(UserText(UserTextKey.EXIT_CRASH), UserText(UserTextKey.GRAPHS_STOPPED_ON_SENSOR)), stops.map { it.reasonText })
        assertEquals(
            userText(UserTextKey.GRAPHS_STOP_FOR, "t", "10 min 0 s", UserText(UserTextKey.EXIT_CRASH)),
            stops[0].describeText { "t" }
        )
        assertEquals(UserTextKey.GRAPHS_STOP_UNTIL_NOW.name, stops[1].describeText { "t" }.key)

        val monitor = monitorGraphScreen(listOf(sample(1, GraphField.BATTERY_PERCENT to 65)), emptyList(), ViewPeriod.HOUR, nowMs)
        assertEquals(userText(UserTextKey.GRAPHS_SENSOR_SECTION, UserTextKey.GRAPHS_MOTION), monitor.sections[1].titleText)
        assertEquals(UserText(UserTextKey.GRAPHS_OTHER), monitor.sections.last().titleText)
        val battery = monitor.sections.single { it.titleText == UserText(UserTextKey.GRAPHS_PHONE_HEALTH) }.panels.first()
        assertEquals(UserText(UserTextKey.GRAPHS_BATTERY), battery.titleText)
        assertEquals(listOf(UserText(UserTextKey.GRAPHS_SENSOR_LINE), UserText(UserTextKey.GRAPHS_MONITOR_LINE)), battery.lines.map { it.labelText })
        assertEquals(
            listOf(UserText(UserTextKey.GRAPHS_CHARGING), UserText(UserTextKey.GRAPHS_CHARGING)),
            battery.bands.map { it.labelText }
        )
        assertEquals(
            userText(
                UserTextKey.GRAPHS_PHONE_SUMMARIES,
                userText(UserTextKey.GRAPHS_NEWEST, "65", plainText("65")),
                UserText(UserTextKey.GRAPHS_NO_DATA_IN_PERIOD)
            ),
            battery.summaryText
        )
        assertEquals(UserText(UserTextKey.GRAPHS_NOTE_NO_SENSOR_SAMPLES), monitorGraphScreen(emptyList(), emptyList(), ViewPeriod.HOUR, nowMs).noteText)
    }

    @Test
    fun `a stop is shaded in the Sensor's graphs only, cut at the period's ends`() {
        val stop = ServiceStop(nowMs - 70 * minute, nowMs - 30 * minute, plainText("app crashed"), isOngoing = false)
        assertEquals(listOf(GraphSpan(0f, 0.5f)), stoppedSpans(listOf(stop), nowMs - 60 * minute, nowMs))
        assertTrue(stoppedSpans(listOf(stop), nowMs - 20 * minute, nowMs).isEmpty())

        val events = listOf(stopped(45, "app crashed"), started(15, "Nov16.8"))
        val sensor = sensorGraphScreen(emptyList(), ViewPeriod.HOUR, nowMs, events)
        assertEquals(listOf("app crashed"), sensor.serviceStops.map { it.reason })
        assertTrue(sensor.sections.all { it.stoppedSpans == listOf(GraphSpan(0.25f, 0.75f)) })
        val monitor = monitorGraphScreen(emptyList(), emptyList(), ViewPeriod.HOUR, nowMs, events)
        // Every Monitor section holds a Sensor line since the graphs of both phones (ISSUE-DEC22.7-O266).
        assertTrue(monitor.sections.all { it.stoppedSpans == listOf(GraphSpan(0.25f, 0.75f)) })
    }

    @Test
    fun `the Monitor's graphs of both phones draw each phone from its own samples, in its colour, with a charging band each`() {
        // ISSUE-DEC22.7-O266.
        val sensor = listOf(sample(2, GraphField.BATTERY_PERCENT to 40, GraphField.CHARGING to 1, GraphField.TEMPERATURE_C to 30, GraphField.LATENCY_MS to 300))
        val own = listOf(sample(1, GraphField.BATTERY_PERCENT to 90, GraphField.CHARGING to 0, GraphField.TEMPERATURE_C to 25, GraphField.LATENCY_MS to 120))
        val screen = monitorGraphScreen(sensor, own, ViewPeriod.HOUR, nowMs)
        fun panel(section: String, title: String) = screen.sections.single { it.title == section }.panels.single { it.title == title }
        val battery = panel("PHONE HEALTH", "Battery")
        assertEquals(listOf(GraphTone.SENSOR, GraphTone.MONITOR), battery.lines.map { it.tone })
        assertEquals(listOf(40f), battery.lines[0].points.filterNotNull())
        assertEquals(listOf(90f), battery.lines[1].points.filterNotNull())
        assertEquals(listOf(GraphTone.SENSOR, GraphTone.MONITOR), battery.bands.map { it.tone })
        assertEquals("The Sensor's band: charging 2 minutes ago", listOf(true, false), battery.bands[0].points.subList(57, 59))
        assertTrue("The Monitor's band: not charging", battery.bands[1].points.none { it })
        assertEquals("Sensor: Newest 40 · range 40\nMonitor: Newest 90 · range 90", battery.summary)
        assertEquals(listOf(listOf(30f), listOf(25f)), panel("PHONE HEALTH", "Temperature").lines.map { it.points.filterNotNull() })
        val latency = panel("CONNECTION", "Latency")
        assertEquals(listOf(listOf(300f), listOf(120f)), latency.lines.map { it.points.filterNotNull() })
        assertEquals("The scale holds both phones' lines", 300f, latency.maxY)
        assertEquals("Not the same measure: the Sensor's own", 1, panel("OTHER", "Rows held offline").lines.size)

        // The Sensor app's own graphs stay one phone's.
        val own2 = sensorGraphScreen(sensor, ViewPeriod.HOUR, nowMs).sections.single { it.title == "PHONE HEALTH" }.panels.first()
        assertEquals(listOf(GraphTone.MAIN), own2.lines.map { it.tone })
        assertEquals(listOf(GraphTone.MAIN), own2.bands.map { it.tone })
    }

    @Test
    fun `the Monitor's one-phone graphs draw their main line in that phone's colour, the others unchanged`() {
        // ISSUE-DEC22.7-O266: purple means the Monitor, so the Sensor's own graphs are green, Sensor rows purple.
        val screen = monitorGraphScreen(emptyList(), emptyList(), ViewPeriod.HOUR, nowMs)
        val sensorOnly = screen.sections.single { it.title == "SENSOR - MOTION" }.panels
        assertTrue(sensorOnly.isNotEmpty())
        sensorOnly.forEach { panel ->
            assertEquals(panel.title, GraphTone.SENSOR, panel.lines.first().tone)
            assertTrue(panel.title, panel.lines.drop(1).all { it.tone == GraphTone.SECOND || it.tone == GraphTone.LIMIT })
        }
        val rows = screen.sections.single { it.title == "OTHER" }.panels
        assertEquals(listOf(GraphTone.SENSOR), rows.single { it.title == "Rows held offline" }.lines.map { it.tone })
        assertEquals(
            listOf(GraphTone.MONITOR, GraphTone.SECOND, GraphTone.LIMIT),
            rows.single { it.title == "Sensor rows" }.lines.map { it.tone }
        )
        // The Sensor app's own graphs keep the main colour.
        assertTrue(sensorGraphScreen(emptyList(), ViewPeriod.HOUR, nowMs).sections.all { section -> section.panels.all { it.lines.first().tone == GraphTone.MAIN } })
    }

    @Test
    fun `the Monitor's GNSS graphs show both phones, each phone's satellites in a graph of its own`() {
        // ISSUE-DEC23.8-O277: accuracy and signal combined; the satellites keep used and in view, so one graph per phone.
        val sensor = listOf(sample(5, GraphField.ACCURACY_M to 4, GraphField.SATS_USED to 20, GraphField.SATS_IN_VIEW to 40, GraphField.SIGNAL_DBHZ to 30))
        val own = listOf(sample(5, GraphField.ACCURACY_M to 12, GraphField.SATS_USED to 8, GraphField.SATS_IN_VIEW to 25, GraphField.SIGNAL_DBHZ to 22))
        val gnss = monitorGraphScreen(sensor, own, ViewPeriod.HOUR, nowMs).sections.single { it.titleText == UserText(UserTextKey.GRAPHS_GNSS) }
        assertEquals(listOf("Accuracy", "Sensor satellites", "Monitor satellites", "Mean signal"), gnss.panels.map { it.title })
        fun GraphPanel.values() = lines.map { it.points.filterNotNull() }

        val (accuracy, sensorSats, monitorSats, signal) = gnss.panels
        assertEquals(listOf(GraphTone.SENSOR, GraphTone.MONITOR), accuracy.lines.map { it.tone })
        assertEquals(listOf(listOf(4f), listOf(12f)), accuracy.values())
        assertEquals(listOf(listOf(30f), listOf(22f)), signal.values())
        assertEquals(listOf(GraphTone.SENSOR, GraphTone.SECOND), sensorSats.lines.map { it.tone })
        assertEquals(listOf(listOf(20f), listOf(40f)), sensorSats.values())
        assertEquals(listOf(GraphTone.MONITOR, GraphTone.SECOND), monitorSats.lines.map { it.tone })
        assertEquals(listOf(listOf(8f), listOf(25f)), monitorSats.values())
        assertEquals(listOf(UserText(UserTextKey.GRAPHS_USED), UserText(UserTextKey.GRAPHS_IN_VIEW)), monitorSats.lines.map { it.labelText })

        // The Sensor app keeps its three GNSS graphs.
        val sensorApp = sensorGraphScreen(sensor, ViewPeriod.HOUR, nowMs).sections.single { it.titleText == UserText(UserTextKey.GRAPHS_GNSS) }
        assertEquals(listOf("Accuracy", "Satellites", "Mean signal"), sensorApp.panels.map { it.title })
        assertEquals(listOf(listOf(20f), listOf(40f)), sensorApp.panels[1].values())
    }

    @Test
    fun `the graphs of an event are centred on its time, but never run past now`() {
        assertEquals(GraphWindow(ViewPeriod.HOUR.durationMs), presetGraphWindow(ViewPeriod.HOUR, nowMs))
        assertEquals(nowMs - 90 * minute, presetGraphWindow(ViewPeriod.HOUR, nowMs, nowMs - 120 * minute).endAt(nowMs))
        assertTrue(presetGraphWindow(ViewPeriod.HOUR, nowMs, nowMs - 10 * minute).isLive)

        val focusMs = nowMs - 120 * minute
        val screen = sensorGraphScreen(listOf(sample(120, GraphField.VIBRATION_G to 0.8)), ViewPeriod.HOUR, nowMs, focusMs = focusMs)
        assertEquals(nowMs - 150 * minute, screen.startMs)
        assertEquals(nowMs - 90 * minute, screen.endMs)
        assertEquals(0.5f, screen.focusFraction!!, 0.0001f)
        assertTrue("The event's minute is drawn", screen.sections.single { it.title == "MOTION" }.panels.first().hasData)
        assertEquals(focusMs, monitorGraphScreen(emptyList(), emptyList(), ViewPeriod.HOUR, nowMs, focusMs = focusMs).focusMs)
        assertNull(sensorGraphScreen(emptyList(), ViewPeriod.HOUR, nowMs).focusFraction)
    }

    // ISSUE-DEC23.7-O276: the graphs' cursor is kept as a time, drawn at its share of the period.

    @Test
    fun `the cursor's time and its place in the period map onto each other and stay inside the period`() {
        val screen = GraphScreenState(startMs = nowMs - 7 * 24 * 60 * minute, endMs = nowMs)
        val timeMs = screen.timeAt(0.3f)
        assertEquals(0.3f, screen.fractionOf(timeMs)!!, 0.0001f)
        assertEquals(screen.startMs, screen.timeAt(-0.2f))
        assertEquals(screen.endMs, screen.timeAt(1.5f))
        assertEquals(1f, screen.fractionOf(nowMs)!!, 0f)
        assertNull("A time outside the period has no place", screen.fractionOf(nowMs + 1))
        assertNull("An empty period has no place", GraphScreenState(startMs = nowMs, endMs = nowMs).fractionOf(nowMs))
    }

    // Chapter 202 (ISSUE-NOV15.6-O100 part 7, Nov17.2): only the paired Sensor's stops, and all of them in its samples.

    @Test
    fun `a re-paired Monitor shades only the paired Sensor's stops`() {
        val events = listOf(
            stopped(50, "app crashed").copy(trackerId = "OLD"),
            started(45, "Nov17.1").copy(trackerId = "OLD"),
            stopped(30, "app updated").copy(trackerId = "T"),
            started(25, "Nov17.2").copy(trackerId = "T"),
            stopped(15, "received before Nov17.2"), // Not marked: still counted.
            started(10, "Nov17.2")
        )
        val periodStart = nowMs - 3_600_000L
        assertEquals(listOf("app updated", "received before Nov17.2"), serviceStops(events, periodStart, nowMs, nowMs, "T").map { it.reason })
        assertEquals("Unpaired, or on the Sensor itself: every stop", 3, serviceStops(events, periodStart, nowMs, nowMs).size)
        val screen = monitorGraphScreen(emptyList(), emptyList(), ViewPeriod.HOUR, nowMs, events, trackerId = "T")
        assertEquals(listOf("app updated", "received before Nov17.2"), screen.serviceStops.map { it.reason })
    }

    @Test
    fun `the Sensor sends the starts and stops among the samples asked for`() {
        val events = listOf(
            started(300, "Nov17.0"),
            event(290, "Relay connected"),
            started(200, "Nov17.1"),
            stopped(120, "reason unknown (after this, exact time unknown)"), // Learned at the next start.
            started(60, "Nov17.2"),
            event(30, "Relay connected")
        )
        fun ages(afterAgeMinutes: Int) = events.serviceLifecycleSince(nowMs - afterAgeMinutes * minute).map { (nowMs - it.timestampMs) / minute }
        assertEquals("A first sync: every start and stop", listOf(300L, 200L, 120L, 60L), events.serviceLifecycleSince(0L).map { (nowMs - it.timestampMs) / minute })
        assertEquals("The run going on at the newest sample held, then its stop dated before that sample", listOf(120L, 60L), ages(100))
        assertEquals(listOf(120L, 60L), ages(150))
        assertTrue("Nothing while the run that began before the request goes on", ages(50).isEmpty())
    }

    // SIMP-NOV23.4-S1, SIMP-NOV23.9-S1: the kind alone tells a start or stop, whatever its wording.

    @Test
    fun `a start or stop is known by its kind only, one without a kind is neither`() {
        val events = listOf(
            event(55, "$SERVICE_STOPPED: app crashed"), // No kind: no stop, whatever its wording.
            event(50, "Service down", kind = SERVICE_STOPPED_KIND),
            event(40, "Service up again", kind = SERVICE_STARTED_KIND),
            event(30, "Service down", kind = SERVICE_STOPPED_KIND),
            event(25, "$SERVICE_STARTED, but of another kind", kind = "TILT_ALERT"), // Its kind decides: no start.
            event(22, "$SERVICE_STARTED (version Nov23.8)"), // No kind: no start.
            event(20, "Service up", kind = SERVICE_STARTED_KIND)
        )
        val stops = serviceStops(events, nowMs - 3_600_000L, nowMs, nowMs)
        assertEquals(listOf(50L to 40L, 30L to 20L), stops.map { (nowMs - it.startMs) / minute to (nowMs - it.endMs) / minute })
        assertEquals(listOf(50L, 40L, 30L, 20L), events.serviceLifecycleSince(0L).map { (nowMs - it.timestampMs) / minute })
    }

    // ISSUE-NOV25.22-O146: the connection strip.

    @Test
    fun `the strip is connected only with both links up and no rows missing, unknown without the Monitor's sample or after the newest Sensor's`() {
        val own = listOf(
            sample(5, GraphField.LINK_UP_PERCENT to 100, GraphField.ROWS_MISSING to 0),
            sample(4, GraphField.LINK_UP_PERCENT to 100, GraphField.ROWS_MISSING to 0),
            sample(3, GraphField.LINK_UP_PERCENT to 100, GraphField.ROWS_MISSING to 2),
            sample(2, GraphField.LINK_UP_PERCENT to 100, GraphField.ROWS_MISSING to 0),
            sample(1, GraphField.LINK_UP_PERCENT to 100, GraphField.ROWS_MISSING to 0)
        )
        val sensor = listOf(
            sample(5, GraphField.LINK_UP_PERCENT to 100),
            sample(3, GraphField.LINK_UP_PERCENT to 100),
            sample(2, GraphField.LINK_UP_PERCENT to 60)
        )
        val strip = connectionStrip(sensor, own, nowMs - 6 * minute, nowMs, 6)
        assertEquals(
            listOf(
                LinkPoint.CONNECTED,
                LinkPoint.NOT_CONNECTED, // The Sensor sent no sample.
                LinkPoint.NOT_CONNECTED, // Rows missing.
                LinkPoint.NOT_CONNECTED, // The Sensor's link partly down.
                null, // After the newest Sensor sample: may still come.
                null // No Monitor sample.
            ),
            strip.points
        )
        assertEquals("Connected 25% of the known time", strip.summary)
    }

    @Test
    fun `the Monitor's own link partly down breaks the strip, and the Sensor's screen has none`() {
        val own = listOf(sample(1, GraphField.LINK_UP_PERCENT to 80))
        val sensor = listOf(sample(1, GraphField.LINK_UP_PERCENT to 100))
        assertEquals(listOf(LinkPoint.NOT_CONNECTED), connectionStrip(sensor, own, nowMs - 2 * minute, nowMs - minute, 1).points)
        assertEquals("No data in this period", connectionStrip(emptyList(), emptyList(), nowMs - minute, nowMs, 1).summary)
        assertNull(sensorGraphScreen(sensor, ViewPeriod.HOUR, nowMs).connectionStrip)
        assertEquals(60, monitorGraphScreen(sensor, own, ViewPeriod.HOUR, nowMs).connectionStrip!!.points.size)
    }

    // ISSUE-DEC6.3-O207: the times the Monitor did not run.

    private fun ownSamples(vararg ages: Int) = ages.map { sample(it, GraphField.LINK_UP_PERCENT to 100) }

    private fun ages(periods: List<MonitorOff>) = periods.map { (nowMs - it.startMs) / minute to (nowMs - it.endMs) / minute }

    @Test
    fun `the Monitor is off where none of its minute samples covers the time`() {
        // Samples cover 50 to 45, 40 to 35 and 20 to 18 minutes ago.
        val own = ownSamples(49, 48, 47, 46, 45, 39, 38, 37, 36, 35, 19, 18)
        assertEquals(
            listOf(60L to 50L, 45L to 40L, 35L to 20L, 18L to 2L),
            ages(monitorOffPeriods(own, nowMs - 60 * minute, nowMs, nowMs))
        )
        assertTrue("A sample every minute leaves no gap", monitorOffPeriods(ownSamples(3, 2, 1), nowMs - 4 * minute, nowMs, nowMs).isEmpty())
    }

    @Test
    fun `a sample that may still come is not off, a period in the past is off to its end`() {
        assertTrue("The newest sample two minutes ago", monitorOffPeriods(ownSamples(2), nowMs - 3 * minute, nowMs, nowMs).isEmpty())
        assertEquals("A minute's sample two minutes late", listOf(3L to 2L), ages(monitorOffPeriods(ownSamples(3), nowMs - 4 * minute, nowMs, nowMs)))
        assertEquals(listOf(10L to 2L), ages(monitorOffPeriods(ownSamples(10), nowMs - 11 * minute, nowMs, nowMs)))
        assertEquals(
            "A period centred on an older event",
            listOf(25L to 20L),
            ages(monitorOffPeriods(ownSamples(29, 28, 27, 26, 25), nowMs - 30 * minute, nowMs - 20 * minute, nowMs))
        )
        assertEquals(listOf(GraphSpan(0f, 0.5f)), monitorOffSpans(listOf(MonitorOff(nowMs - 90 * minute, nowMs - 30 * minute)), nowMs - 60 * minute, nowMs))
    }

    @Test
    fun `the Monitor's screen shades its off time in every graph and tells it once, the Sensor's has none`() {
        val own = (30 downTo 1).flatMap { ownSamples(it) }
        val screen = monitorGraphScreen(emptyList(), own, ViewPeriod.HOUR, nowMs)
        assertEquals(29 * minute, screen.monitorOffMs)
        assertEquals(1, screen.monitorOffSpans.size)
        assertEquals(0f, screen.monitorOffSpans.single().start)
        assertEquals(29f / 60f, screen.monitorOffSpans.single().end, 0.0001f)
        // ISSUE-DEC22.7-O265: the off time is in the notes (monitorOffMs), not repeated in the strip's summary.
        assertEquals("No data in this period", screen.connectionStrip!!.summary)
        assertNull("The off time is not known in the strip's points", screen.connectionStrip.points.first())

        val sensor = sensorGraphScreen(emptyList(), ViewPeriod.HOUR, nowMs)
        assertTrue(sensor.monitorOffSpans.isEmpty())
        assertEquals(0L, sensor.monitorOffMs)
    }
}
