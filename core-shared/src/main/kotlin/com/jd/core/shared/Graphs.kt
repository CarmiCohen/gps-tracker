package com.jd.core.shared

import java.util.Locale
import kotlin.math.abs

/**
 * What the menu's Graphs screen shows (ISSUE-NOV10.8-O84 part 3, user decisions 2026-11-15): Sensor motion (vibration
 * and tilt with their limits, noise, light since ISSUE-NOV22.4-O130), GNSS (accuracy, satellites, mean signal), Connection (relay link, latency, rows
 * held offline) and Phone health (battery with charging, temperature), each over the chosen [ViewPeriod]; a Monitor
 * adds its own GNSS and connection (relay link, latency, the Sensor's rows live, backfilled and missing). Built here, drawn by
 * core-ui's `GraphsOverlay`.
 */

/** The colour role of a graph line; core-ui chooses the colour. [SENSOR] and [MONITOR]: a phone's line in a graph of both (ISSUE-DEC22.7-O266). */
enum class GraphTone { MAIN, SECOND, LIMIT, SENSOR, MONITOR }

/** Whose samples a line or band is drawn from: on a Monitor its graphs of both phones take its own for [MONITOR]. */
enum class GraphSource { SENSOR, MONITOR }

data class GraphLineSpec(
    val field: GraphField,
    val label: UserTextKey,
    val tone: GraphTone = GraphTone.MAIN,
    val source: GraphSource = GraphSource.SENSOR
)

/** A shaded background where [field] is above 0 (charging). */
data class GraphBandSpec(
    val field: GraphField,
    val label: UserTextKey,
    val tone: GraphTone = GraphTone.MAIN,
    val source: GraphSource = GraphSource.SENSOR
)

/**
 * One graph: its [lines] share the unit and the vertical scale, which runs from [floor] and to [ceiling] when given and
 * otherwise follows the values. Each of [bands] shades the background where its field is above 0.
 */
data class GraphPanelSpec(
    val titleKey: UserTextKey,
    /** A symbol, as the HUD's units: not translated. */
    val unit: String,
    val lines: List<GraphLineSpec>,
    val bands: List<GraphBandSpec> = emptyList(),
    val floor: Float? = null,
    val ceiling: Float? = null,
    /** In the short periods drawn from the per-second samples, one point a second (ISSUE-NOV30.1-O180). */
    val hasSeconds: Boolean = false,
    /** Shown only when a sample of the history holds this field: the Sensor has the hardware (ISSUE-JAN1.0-O381). */
    val shownWith: GraphField? = null
) {
    val title: String get() = titleKey.english
}

/** The texts of the Graphs are [UserText]s shown in the phone's language (ISSUE-NOV25.22-O152); the plain properties are their English. */
data class GraphSectionSpec(val titleText: UserText, val panels: List<GraphPanelSpec>, val leads: List<GraphLead> = emptyList()) {
    val title: String get() = titleText.message()
}

/** A screen-wide graph drawn at the head of the section that lists it, before its panels (ISSUE-JAN2.6-O395). */
enum class GraphLead { CONNECTION_STRIP, HOME_DISTANCE, SITTING }

/** A line's value at each point of the period, oldest first; null where no sample fell. [decimals]: its values' digits. */
data class GraphLine(val labelText: UserText, val tone: GraphTone, val points: List<Float?>, val decimals: Int = 1) {
    val label: String get() = labelText.message()

    /** The value of the point at [fraction] of the period's width (the cursor's, ISSUE-DEC23.7-O276), null in a gap. */
    fun valueAt(fraction: Float): Float? {
        if (points.isEmpty()) return null
        return points[(fraction * points.size).toInt().coerceIn(0, points.lastIndex)]
    }

    /** [value] written as the line's values are. */
    fun valueText(value: Float): String = "%.${decimals}f".format(Locale.US, value)
}

/** Where a background band is shaded, one entry per point. */
data class GraphBand(val labelText: UserText, val tone: GraphTone, val points: List<Boolean>)

data class GraphPanel(
    val titleText: UserText,
    val unit: String,
    val lines: List<GraphLine>,
    /** Several bands share the graph's height, one above the other without a gap (ISSUE-DEC22.7-O266). */
    val bands: List<GraphBand>,
    val minY: Float,
    val maxY: Float,
    /** The first line's newest value and its range over the period, or a note that there is none; in a graph of both phones each phone's. */
    val summaryText: UserText,
    /** The scale's round labels inside [minY]..[maxY], with a grid line each (ISSUE-DEC23.7-O276). */
    val ticks: List<Float> = graphTicks(minY, maxY)
) {
    val title: String get() = titleText.message()
    val summary: String get() = summaryText.message()

    val hasData: Boolean get() = lines.any { line -> line.points.any { it != null } }
}

/** A part of the period as shares of its width, from 0 (the start) to 1 (the end). */
data class GraphSpan(val start: Float, val end: Float)

/** A section's graphs; [stoppedSpans] are the times the Sensor's service did not run, shaded in each of its graphs. */
data class GraphSection(
    val titleText: UserText,
    val panels: List<GraphPanel>,
    val stoppedSpans: List<GraphSpan> = emptyList(),
    val leads: List<GraphLead> = emptyList()
) {
    val title: String get() = titleText.message()
}

/** One entry of the Graphs screen's scrolling list (ISSUE-JAN2.6-O395). */
sealed interface GraphListEntry {
    data class Heading(val section: GraphSection) : GraphListEntry
    data class Strip(val strip: ConnectionStrip) : GraphListEntry
    data class HomeDistance(val panel: GraphPanel) : GraphListEntry
    data class Sitting(val panel: SittingPanel) : GraphListEntry
    data class Panel(val section: GraphSection, val panel: GraphPanel) : GraphListEntry
}

/**
 * A time the Sensor's service did not run, so it took no samples (ISSUE-NOV15.6-O100 part 3): from a stop event to the
 * next start event on the Sensor's clock, or to now while [isOngoing]. [reasonText] is the stop event's own reason.
 */
data class ServiceStop(val startMs: Long, val endMs: Long, val reasonText: UserText, val isOngoing: Boolean) {
    val reason: String get() = reasonText.message()

    /** The stop for the Graphs' list: its start written by [timeText], how long it lasted, and its reason. */
    fun describeText(timeText: (Long) -> String): UserText =
        if (isOngoing) userText(UserTextKey.GRAPHS_STOP_UNTIL_NOW, timeText(startMs), reasonText)
        else userText(UserTextKey.GRAPHS_STOP_FOR, timeText(startMs), durationText(endMs - startMs), reasonText)

    fun describe(timeText: (Long) -> String): String = describeText(timeText).message()
}

/**
 * The Graphs screen: the period from [startMs] to [endMs], its sections, and a [note] above them when there is one.
 * [focusMs] is the event time the period is centred on (ISSUE-NOV15.6-O100 part 4), null for the period ending now;
 * [serviceStops] are the Sensor's service stops within the period, oldest first.
 */
data class GraphScreenState(
    val startMs: Long = 0L,
    val endMs: Long = 0L,
    val sections: List<GraphSection> = emptyList(),
    val noteText: UserText? = null,
    val focusMs: Long? = null,
    val serviceStops: List<ServiceStop> = emptyList(),
    /** The Monitor's link to the Sensor at each point; null on the Sensor's own screen (ISSUE-NOV25.22-O146). */
    val connectionStrip: ConnectionStrip? = null,
    /** The times this Monitor did not run, shaded in every graph and the strip; empty on the Sensor's screen (ISSUE-DEC6.3-O207). */
    val monitorOffSpans: List<GraphSpan> = emptyList(),
    /** How long this Monitor did not run within the period. */
    val monitorOffMs: Long = 0L,
    /** This Monitor's times without a real-time connection to its Sensor, oldest first; for the Summary (ISSUE-DEC29.2-O368). */
    val sensorOutages: List<SensorOutage> = emptyList(),
    /** The Sensor's seat (ISSUE-NOV30.1-O180), at the head of the OTHER section (ISSUE-JAN2.6-O395). */
    val sitting: SittingPanel? = null,
    /** The Sensor's distance from the home points (ISSUE-NOV30.1-O180), at the head of the motion section (ISSUE-JAN2.6-O395). */
    val homeDistance: GraphPanel? = null,
    /** The Sensor's service stops, shaded in [sitting] and [homeDistance]. */
    val sensorStoppedSpans: List<GraphSpan> = emptyList(),
    /**
     * The window [startMs]..[endMs] was built for (ISSUE-DEC24.2-O292). The time axis takes its tick step from this
     * state's own span, never from the window just chosen on screen: that one changes a frame or more before this state
     * is rebuilt, and its step over the old span made tens of thousands of tick labels (ISSUE-DEC22.10-O268).
     */
    val window: GraphWindow = GraphWindow()
) {
    val note: String? get() = noteText?.message()

    /** The time axis ticks of this state's own span; [offsetMs] gives the phone's UTC offset at a time. */
    fun ticks(offsetMs: (Long) -> Int = { java.util.TimeZone.getDefault().getOffset(it) }): List<GraphTick> =
        graphTicks(startMs, endMs, offsetMs)

    /** Where [focusMs] falls in the period, as a share of its width; null without one or outside the period. */
    val focusFraction: Float?
        get() = focusMs?.let(::fractionOf)

    /** Where [timeMs] falls in the period, as a share of its width; null outside the period. */
    fun fractionOf(timeMs: Long): Float? =
        timeMs.takeIf { endMs > startMs && it in startMs..endMs }?.let { ((it - startMs).toDouble() / (endMs - startMs)).toFloat() }

    /** The time at [fraction] of the period's width, kept inside the period: the graphs' cursor (ISSUE-DEC23.7-O276). */
    fun timeAt(fraction: Float): Long = startMs + ((endMs - startMs) * fraction.coerceIn(0f, 1f).toDouble()).toLong()

    /**
     * The scrolling list in its order (ISSUE-JAN2.6-O395): each section's heading, its leads, then its panels; a section
     * with nothing to show is left out, and a lead whose section is missing comes last, so no graph is lost.
     */
    fun listEntries(): List<GraphListEntry> = buildList {
        val placed = mutableSetOf<GraphLead>()
        fun leadEntry(lead: GraphLead): GraphListEntry? = when (lead) {
            GraphLead.CONNECTION_STRIP -> connectionStrip?.let(GraphListEntry::Strip)
            GraphLead.HOME_DISTANCE -> homeDistance?.let(GraphListEntry::HomeDistance)
            GraphLead.SITTING -> sitting?.let(GraphListEntry::Sitting)
        }
        sections.forEach { section ->
            val leads = section.leads.filter { it !in placed }.mapNotNull { lead -> leadEntry(lead)?.also { placed += lead } }
            if (leads.isEmpty() && section.panels.isEmpty()) return@forEach
            add(GraphListEntry.Heading(section))
            addAll(leads)
            section.panels.forEach { add(GraphListEntry.Panel(section, it)) }
        }
        GraphLead.entries.filter { it !in placed }.forEach { lead -> leadEntry(lead)?.let(::add) }
    }
}

/**
 * The Sitting panel (ISSUE-NOV30.1-O180): the seat at each point (null where unknown), where sitting periods began and
 * ended, and the breathing band across the gravity against its limit. Under the fixed rules' seat (what alarms), the
 * seat decoder's ([decoder], with its sits and stand-ups, ISSUE-DEC1.6-O188), so the two can be compared.
 */
data class SittingPanel(
    val states: List<SitGraphState?>,
    val starts: List<Boolean>,
    val ends: List<Boolean>,
    val breath: GraphPanel,
    val summaryText: UserText,
    val decoder: List<SeatGraphState?> = emptyList(),
    val decoderSits: List<Boolean> = emptyList(),
    val decoderStandUps: List<Boolean> = emptyList()
) {
    val summary: String get() = summaryText.message()
    val hasDecoder: Boolean get() = decoder.any { it != null }
}

val sittingBreathSpec = GraphPanelSpec(
    UserTextKey.GRAPHS_SITTING,
    "mg",
    listOf(
        GraphLineSpec(GraphField.BREATH_ACROSS_MG, UserTextKey.GRAPHS_BREATHING_BAND),
        GraphLineSpec(GraphField.BREATH_ACROSS_LIMIT_MG, UserTextKey.GRAPHS_MOVEMENT_LIMIT, GraphTone.LIMIT)
    ),
    floor = 0f
)

val homeDistanceSpec = GraphPanelSpec(
    UserTextKey.GRAPHS_HOME_DISTANCE,
    "m",
    listOf(
        GraphLineSpec(GraphField.HOME_DISTANCE_M, UserTextKey.GRAPHS_FARTHEST_FIX),
        GraphLineSpec(GraphField.HOME_LIMIT_M, UserTextKey.GRAPHS_BREACH_LIMIT, GraphTone.LIMIT)
    ),
    floor = 0f
)

/** [breathSpec] lets a Monitor draw the breathing band in the Sensor's colour (ISSUE-DEC24.1-O290). */
fun sittingPanel(
    samples: List<GraphSample>,
    startMs: Long,
    endMs: Long,
    count: Int,
    breathSpec: GraphPanelSpec = sittingBreathSpec
): SittingPanel {
    val states = graphPoints(samples, GraphField.SIT_STATE, startMs, endMs, count).map { code ->
        code?.let { value -> SitGraphState.entries.firstOrNull { it.code == value.toInt() } }
    }
    val starts = graphPoints(samples, GraphField.SIT_STARTS, startMs, endMs, count).map { (it ?: 0f) > 0f }
    val ends = graphPoints(samples, GraphField.SIT_ENDS, startMs, endMs, count).map { (it ?: 0f) > 0f }
    val known = states.filterNotNull()
    val rules = if (known.isEmpty()) {
        UserText(UserTextKey.GRAPHS_NO_DATA_IN_PERIOD)
    } else {
        val seated = 100 * known.count { it != SitGraphState.EMPTY } / known.size
        userText(UserTextKey.GRAPHS_SEATED_SHARE, seated, starts.count { it })
    }
    fun seatPoints(field: GraphField) = graphPoints(samples, field, startMs, endMs, count, delayMs = SEAT_GRAPH_DELAY_MS)
    val decoder = seatPoints(GraphField.SEAT_DECODER_STATE).map { code ->
        code?.let { value -> SeatGraphState.entries.firstOrNull { it.code == value.toInt() } }
    }
    val decoderSits = seatPoints(GraphField.SEAT_DECODER_SITS).map { (it ?: 0f) > 0f }
    val decoderStandUps = seatPoints(GraphField.SEAT_DECODER_STAND_UPS).map { (it ?: 0f) > 0f }
    val decoded = decoder.filterNotNull().filter { it == SeatGraphState.EMPTY || it == SeatGraphState.OCCUPIED }
    val summary = if (decoded.isEmpty()) rules else {
        val occupied = 100 * decoded.count { it == SeatGraphState.OCCUPIED } / decoded.size
        userText(UserTextKey.GRAPHS_DECODER_SHARE, rules, occupied, decoderSits.count { it })
    }
    return SittingPanel(
        states, starts, ends, graphPanel(breathSpec, samples, startMs, endMs, count), summary,
        decoder, decoderSits, decoderStandUps
    )
}

/** One point of the [ConnectionStrip]: both links up and no rows missing, or not (ISSUE-NOV25.22-O146). */
enum class LinkPoint { CONNECTED, NOT_CONNECTED }

/**
 * A time this Monitor had no real-time connection with its Sensor (ISSUE-DEC29.2-O368): from its `Sensor offline` event,
 * dated at the last thing received, to the next `Sensor online`, or to [endMs] = now while [isOngoing]. The Events
 * line, the strip and the Summary all tell this one span.
 */
data class SensorOutage(val startMs: Long, val endMs: Long, val isOngoing: Boolean) {
    fun describeText(timeText: (Long) -> String): UserText =
        if (isOngoing) userText(UserTextKey.GRAPHS_OUTAGE_UNTIL_NOW, timeText(startMs))
        else userText(UserTextKey.GRAPHS_OUTAGE_FOR, timeText(startMs), durationText(endMs - startMs))
}

/**
 * This Monitor's outages overlapping [startMs]..[endMs], oldest first (ISSUE-DEC29.2-O368). An offline event still open
 * at a pairing change ends there, as a new pairing starts over; one still open at the newest event lasts to [nowMs].
 */
fun sensorOutages(events: List<EventEntry>, startMs: Long, endMs: Long, nowMs: Long): List<SensorOutage> {
    val outages = ArrayList<SensorOutage>()
    var open: EventEntry? = null
    events.filter { it.source == EventSource.MONITOR }.sortedBy { it.timestampMs }.forEach { event ->
        when (event.text?.key) {
            UserTextKey.SENSOR_OFFLINE.name -> if (open == null) open = event
            UserTextKey.SENSOR_ONLINE.name, UserTextKey.PAIRED_WITH.name, UserTextKey.UNPAIRED_FROM.name -> open?.let {
                outages += SensorOutage(it.timestampMs, maxOf(event.timestampMs, it.timestampMs), isOngoing = false)
                open = null
            }
        }
    }
    open?.let { outages += SensorOutage(it.timestampMs, maxOf(nowMs, it.timestampMs), isOngoing = true) }
    return outages.filter { it.endMs > startMs && it.startMs < endMs }
}

/** The Monitor-to-Sensor connection over the period, one entry per point, null where it is not known. */
data class ConnectionStrip(val points: List<LinkPoint?>, val summaryText: UserText) {
    val summary: String get() = summaryText.message()
}

/**
 * The connection strip (ISSUE-NOV25.22-O146): a point is [LinkPoint.CONNECTED] when the Monitor's own relay link and
 * the Sensor's were up all of it and no Sensor rows were missing, otherwise [LinkPoint.NOT_CONNECTED]. A point without
 * the Monitor's sample is unknown; so is one without a Sensor sample after the newest received, since those samples
 * may still come. Before it, a point without a Sensor sample means the Sensor sent none, so it was not connected.
 * A point that overlaps one of [outages] is not connected whatever the samples say (ISSUE-DEC29.2-O368): a link that
 * stays open while nothing arrives counts as up in them.
 */
fun connectionStrip(
    sensorSamples: List<GraphSample>,
    ownSamples: List<GraphSample>,
    startMs: Long,
    endMs: Long,
    count: Int,
    outages: List<SensorOutage> = emptyList()
): ConnectionStrip {
    val own = graphPoints(ownSamples, GraphField.LINK_UP_PERCENT, startMs, endMs, count)
    val missing = graphPoints(ownSamples, GraphField.ROWS_MISSING, startMs, endMs, count)
    val sensor = graphPoints(sensorSamples, GraphField.LINK_UP_PERCENT, startMs, endMs, count)
    val newestSensorMs = sensorSamples.maxOfOrNull { it.timeMs } ?: Long.MIN_VALUE
    val width = if (count > 0) (endMs - startMs).toDouble() / count else 0.0
    val points = own.indices.map { i ->
        val ownUp = own[i] ?: return@map null
        val sensorUp = sensor[i]
        val pointStartMs = startMs + (i * width).toLong()
        val pointEndMs = startMs + ((i + 1) * width).toLong()
        when {
            outages.any { it.startMs < pointEndMs && it.endMs > pointStartMs } -> LinkPoint.NOT_CONNECTED
            sensorUp == null && startMs + (i * width).toLong() >= newestSensorMs -> null
            ownUp >= 100f && sensorUp != null && sensorUp >= 100f && (missing[i] ?: 0f) == 0f -> LinkPoint.CONNECTED
            else -> LinkPoint.NOT_CONNECTED
        }
    }
    val known = points.filterNotNull()
    val summary = if (known.isEmpty()) {
        UserText(UserTextKey.GRAPHS_NO_DATA_IN_PERIOD)
    } else {
        val percent = 100 * known.count { it == LinkPoint.CONNECTED } / known.size
        userText(UserTextKey.GRAPHS_CONNECTED_SHARE, percent)
    }
    return ConnectionStrip(points, summary)
}

/**
 * The Sensor's service stops that overlap the period from [startMs] to [endMs] (ISSUE-NOV15.6-O100 part 3), from its
 * [SERVICE_STOPPED] and [SERVICE_STARTED] events, oldest first: each stop lasts to the next start, or to [nowMs] when
 * none came yet. A second stop before the next start (a clean stop that Android's exit record reported again) belongs
 * to the first. Only the Sensor's events count, so a Monitor's own events are ignored; with a [trackerId] (a Monitor's
 * paired Sensor) the events received from another Sensor are ignored too (ISSUE-NOV15.6-O100 part 7, Nov17.2).
 */
fun serviceStops(events: List<EventEntry>, startMs: Long, endMs: Long, nowMs: Long, trackerId: String? = null): List<ServiceStop> {
    val stops = ArrayList<ServiceStop>()
    var open: EventEntry? = null
    val sensorEvents = events.filter {
        it.source == EventSource.SENSOR && (trackerId == null || it.trackerId == null || it.trackerId == trackerId)
    }
    sensorEvents.sortedBy { it.timestampMs }.forEach { event ->
        when {
            event.isServiceStop() -> if (open == null) open = event
            event.isServiceStart() -> open?.let { stop ->
                stops += ServiceStop(stop.timestampMs, event.timestampMs, stopReason(stop), isOngoing = false)
                open = null
            }
        }
    }
    open?.let { stops += ServiceStop(it.timestampMs, maxOf(nowMs, it.timestampMs), stopReason(it), isOngoing = true) }
    return stops.filter { it.endMs > startMs && it.startMs < endMs }
}

/**
 * The reason of a stop event: Android's when recorded after the fact, else a stop through the service's own end. By the
 * event's key where it has one; an event without one by its English message.
 */
private fun stopReason(event: EventEntry): UserText {
    val text = event.text
    if (text?.key == UserTextKey.SERVICE_STOPPED_EVENT.name) return UserText(UserTextKey.GRAPHS_STOPPED_ON_SENSOR)
    if (text != null && text.key == UserTextKey.SERVICE_STOPPED_BECAUSE.name) {
        text.args.firstOrNull()?.let { return it.text ?: plainText(it.english()) }
    }
    val reason = event.message.removePrefix(SERVICE_STOPPED).removePrefix(":").trim()
    return if (reason.isEmpty()) UserText(UserTextKey.GRAPHS_STOPPED_ON_SENSOR) else plainText(reason)
}

/** The [stops] as parts of the period from [startMs] to [endMs], cut at its ends. */
fun stoppedSpans(stops: List<ServiceStop>, startMs: Long, endMs: Long): List<GraphSpan> {
    if (endMs <= startMs) return emptyList()
    val width = (endMs - startMs).toFloat()
    return stops.map { GraphSpan(((it.startMs - startMs) / width).coerceIn(0f, 1f), ((it.endMs - startMs) / width).coerceIn(0f, 1f)) }
        .filter { it.end > it.start }
}

/** A time this Monitor did not run (ISSUE-DEC6.3-O207). */
data class MonitorOff(val startMs: Long, val endMs: Long)

/** A Monitor's sample is taken at each whole minute, so it may come up to this long after the minute it covers. */
const val MONITOR_SAMPLE_GRACE_MS = 2 * GRAPH_SAMPLE_INTERVAL_MS

/**
 * The times within the period this Monitor did not run (ISSUE-DEC6.3-O207): its session service samples its own link
 * at each whole minute while it runs, each sample covering the minute before it, and it records no start or stop of its
 * own, so a part no sample covers is a time it was off. The last [MONITOR_SAMPLE_GRACE_MS] before [nowMs] after its
 * newest sample are left out, since their sample may still come.
 */
fun monitorOffPeriods(ownSamples: List<GraphSample>, startMs: Long, endMs: Long, nowMs: Long): List<MonitorOff> {
    val newestMs = ownSamples.maxOfOrNull { it.timeMs } ?: Long.MIN_VALUE
    val limitMs = minOf(endMs, maxOf(newestMs, nowMs - MONITOR_SAMPLE_GRACE_MS))
    if (limitMs <= startMs) return emptyList()
    val off = ArrayList<MonitorOff>()
    var coveredUntilMs = startMs
    ownSamples.map { it.timeMs }.filter { it > startMs && it - GRAPH_SAMPLE_INTERVAL_MS < limitMs }.sorted().forEach { timeMs ->
        val fromMs = timeMs - GRAPH_SAMPLE_INTERVAL_MS
        if (fromMs > coveredUntilMs) off += MonitorOff(coveredUntilMs, fromMs)
        coveredUntilMs = maxOf(coveredUntilMs, timeMs)
    }
    if (coveredUntilMs < limitMs) off += MonitorOff(coveredUntilMs, limitMs)
    return off
}

/** The [periods] as parts of the period from [startMs] to [endMs], cut at its ends. */
fun monitorOffSpans(periods: List<MonitorOff>, startMs: Long, endMs: Long): List<GraphSpan> {
    if (endMs <= startMs) return emptyList()
    val width = (endMs - startMs).toFloat()
    return periods.map { GraphSpan(((it.startMs - startMs) / width).coerceIn(0f, 1f), ((it.endMs - startMs) / width).coerceIn(0f, 1f)) }
        .filter { it.end > it.start }
}

/** A graph has at most this many points, so a week is drawn as fast as an hour. */
const val MAX_GRAPH_POINTS = 360

/** One point a minute up to [MAX_GRAPH_POINTS]: 1 for a minute, 60 for an hour, 210 for 3.5 h, 360 for 6 hours and more. */
fun graphPointCount(spanMs: Long): Int =
    (spanMs / GRAPH_SAMPLE_INTERVAL_MS).toInt().coerceIn(1, MAX_GRAPH_POINTS)

/** A short window's per-second panels: one point a second (ISSUE-NOV30.1-O180). */
fun graphSecondCount(spanMs: Long): Int = (spanMs / GRAPH_SECOND_INTERVAL_MS).toInt().coerceIn(1, MAX_GRAPH_POINTS)

/**
 * [field]'s value at each of [count] equal points from [startMs] to [endMs], combined by the field's [GraphAggregate];
 * null where no sample fell. A sample covers the [intervalMs] before its time; one up to [intervalMs] after [endMs]
 * still counts, since a Monitor's clock may lag the Sensor's. [delayMs]: the field describes that long before its
 * sample's time ([SEAT_GRAPH_DELAY_MS]).
 */
fun graphPoints(
    samples: List<GraphSample>,
    field: GraphField,
    startMs: Long,
    endMs: Long,
    count: Int,
    intervalMs: Long = GRAPH_SAMPLE_INTERVAL_MS,
    delayMs: Long = 0L
): List<Float?> {
    if (count <= 0 || endMs <= startMs) return emptyList()
    val width = (endMs - startMs).toDouble() / count
    val sums = DoubleArray(count)
    val counts = IntArray(count)
    val peaks = DoubleArray(count) { Double.NEGATIVE_INFINITY }
    val extremes = DoubleArray(count)
    for (sample in samples) {
        val timeMs = sample.timeMs - delayMs
        if (timeMs <= startMs || timeMs > endMs + intervalMs) continue
        val value = sample[field]?.toDouble() ?: continue
        val index = ((timeMs - startMs - 1) / width).toInt().coerceIn(0, count - 1)
        sums[index] += value
        counts[index]++
        if (value > peaks[index]) peaks[index] = value
        if (abs(value) > abs(extremes[index])) extremes[index] = value
    }
    return List(count) { i ->
        when {
            counts[i] == 0 -> null
            field.aggregate == GraphAggregate.MAX -> peaks[i].toFloat()
            field.aggregate == GraphAggregate.EXTREME -> extremes[i].toFloat()
            else -> (sums[i] / counts[i]).toFloat()
        }
    }
}

/** A peak line and its limit. */
private fun peakAndLimit(peak: GraphField, limit: GraphField) =
    listOf(GraphLineSpec(peak, UserTextKey.GRAPHS_PEAK), GraphLineSpec(limit, UserTextKey.GRAPHS_LIMIT, GraphTone.LIMIT))

private val relayLinkUpSpec =
    GraphPanelSpec(UserTextKey.GRAPHS_RELAY_LINK_UP, "%", listOf(GraphLineSpec(GraphField.LINK_UP_PERCENT, UserTextKey.GRAPHS_UP)), floor = 0f, ceiling = 100f)

private val latencySpec =
    GraphPanelSpec(UserTextKey.GRAPHS_LATENCY, "ms", listOf(GraphLineSpec(GraphField.LATENCY_MS, UserTextKey.GRAPHS_ROUND_TRIP)), floor = 0f)

private val rowsOfflineSpec =
    GraphPanelSpec(UserTextKey.GRAPHS_ROWS_OFFLINE, "", listOf(GraphLineSpec(GraphField.QUEUED_ROWS, UserTextKey.GRAPHS_HELD)), floor = 0f)

private val batterySpec = GraphPanelSpec(
    UserTextKey.GRAPHS_BATTERY,
    "%",
    listOf(GraphLineSpec(GraphField.BATTERY_PERCENT, UserTextKey.GRAPHS_LEVEL)),
    listOf(GraphBandSpec(GraphField.CHARGING, UserTextKey.GRAPHS_CHARGING)),
    floor = 0f,
    ceiling = 100f
)

private val temperatureSpec =
    GraphPanelSpec(UserTextKey.GRAPHS_TEMPERATURE, "°C", listOf(GraphLineSpec(GraphField.TEMPERATURE_C, UserTextKey.GRAPHS_BATTERY)))

/** The paired Sensor's rows as the Monitor received them: the Monitor's own samples. */
private val sensorRowsSpec = GraphPanelSpec(
    UserTextKey.GRAPHS_SENSOR_ROWS,
    "",
    listOf(
        GraphLineSpec(GraphField.ROWS_LIVE, UserTextKey.GRAPHS_LIVE_A_MINUTE, source = GraphSource.MONITOR),
        GraphLineSpec(GraphField.ROWS_BACKFILLED, UserTextKey.GRAPHS_BACKFILLED_A_MINUTE, GraphTone.SECOND, GraphSource.MONITOR),
        GraphLineSpec(GraphField.ROWS_MISSING, UserTextKey.GRAPHS_MISSING, GraphTone.LIMIT, GraphSource.MONITOR)
    ),
    floor = 0f
)

/**
 * [spec]'s graph of both phones (ISSUE-DEC22.7-O266): its first line once from each phone, each in its phone's colour,
 * and each band (charging) once per phone, under the band's own label so the key names it once (ISSUE-DEC22.10-O267).
 */
private fun bothPhones(spec: GraphPanelSpec): GraphPanelSpec {
    val field = spec.lines.first().field
    return spec.copy(
        lines = listOf(
            GraphLineSpec(field, UserTextKey.GRAPHS_SENSOR_LINE, GraphTone.SENSOR, GraphSource.SENSOR),
            GraphLineSpec(field, UserTextKey.GRAPHS_MONITOR_LINE, GraphTone.MONITOR, GraphSource.MONITOR)
        ),
        bands = spec.bands.flatMap { band ->
            listOf(
                band.copy(tone = GraphTone.SENSOR, source = GraphSource.SENSOR),
                band.copy(tone = GraphTone.MONITOR, source = GraphSource.MONITOR)
            )
        }
    )
}

/** The Sensor app's own graphs: connection first, sitting and the rows held offline last (ISSUE-JAN2.6-O395). */
fun sensorGraphSections(): List<GraphSectionSpec> = listOf(
    GraphSectionSpec(UserText(UserTextKey.GRAPHS_CONNECTION), listOf(relayLinkUpSpec, latencySpec), listOf(GraphLead.CONNECTION_STRIP)),
    GraphSectionSpec(UserText(UserTextKey.GRAPHS_MOTION), motionPanels, listOf(GraphLead.HOME_DISTANCE)),
    GraphSectionSpec(UserText(UserTextKey.GRAPHS_GNSS), listOf(accuracySpec, satellitesSpec(UserTextKey.GRAPHS_SATELLITES), meanSignalSpec)),
    GraphSectionSpec(UserText(UserTextKey.GRAPHS_PHONE_HEALTH), listOf(batterySpec, temperatureSpec)),
    GraphSectionSpec(UserText(UserTextKey.GRAPHS_OTHER), listOf(rowsOfflineSpec), listOf(GraphLead.SITTING))
)

/** [spec] with its main lines in [tone], the colour of the one phone it shows on a Monitor (ISSUE-DEC22.7-O266). */
private fun ofPhone(spec: GraphPanelSpec, tone: GraphTone): GraphPanelSpec =
    spec.copy(lines = spec.lines.map { if (it.tone == GraphTone.MAIN) it.copy(tone = tone) else it })

/**
 * A Monitor's graphs: the connection of both phones, the Sensor's motion titled with the Sensor, then the GNSS and phone
 * health of both phones, and last sitting and the rows (ISSUE-JAN2.6-O395); the graphs measuring the same on both
 * combined, each graph's main line in its phone's colour (ISSUE-DEC22.7-O266). The satellites keep their two lines, used
 * and in view, so each phone has its own satellites graph (ISSUE-DEC23.8-O277).
 */
fun monitorGraphSections(): List<GraphSectionSpec> = listOf(
    GraphSectionSpec(
        UserText(UserTextKey.GRAPHS_CONNECTION),
        listOf(bothPhones(relayLinkUpSpec), bothPhones(latencySpec)),
        listOf(GraphLead.CONNECTION_STRIP)
    ),
    GraphSectionSpec(
        userText(UserTextKey.GRAPHS_SENSOR_SECTION, UserTextKey.GRAPHS_MOTION),
        motionPanels.map { ofPhone(it, GraphTone.SENSOR) },
        listOf(GraphLead.HOME_DISTANCE)
    ),
    GraphSectionSpec(
        UserText(UserTextKey.GRAPHS_GNSS),
        listOf(
            bothPhones(accuracySpec),
            ofPhone(satellitesSpec(UserTextKey.GRAPHS_SENSOR_SATELLITES), GraphTone.SENSOR),
            ofPhone(satellitesSpec(UserTextKey.GRAPHS_MONITOR_SATELLITES, GraphSource.MONITOR), GraphTone.MONITOR),
            bothPhones(meanSignalSpec)
        )
    ),
    GraphSectionSpec(UserText(UserTextKey.GRAPHS_PHONE_HEALTH), listOf(bothPhones(batterySpec), bothPhones(temperatureSpec))),
    GraphSectionSpec(
        UserText(UserTextKey.GRAPHS_OTHER),
        listOf(ofPhone(rowsOfflineSpec, GraphTone.SENSOR), ofPhone(sensorRowsSpec, GraphTone.MONITOR)),
        listOf(GraphLead.SITTING)
    )
)

/** Only a Sensor measures motion. */
private val motionPanels = listOf(
    GraphPanelSpec(UserTextKey.GRAPHS_VIBRATION, "g", peakAndLimit(GraphField.VIBRATION_G, GraphField.VIBRATION_LIMIT_G), floor = 0f),
    GraphPanelSpec(UserTextKey.GRAPHS_TILT, "°", peakAndLimit(GraphField.TILT_DEG, GraphField.TILT_LIMIT_DEG), floor = 0f),
    // ISSUE-DEC26.0-O326: the accelerometer's lift, for Sensors without a barometer; down is below 0.
    GraphPanelSpec(
        UserTextKey.GRAPHS_LIFT,
        "cm",
        peakAndLimit(GraphField.LIFT_HEIGHT_CM, GraphField.LIFT_LIMIT_CM),
        bands = listOf(GraphBandSpec(GraphField.LIFT_ALERTS, UserTextKey.GRAPHS_LIFT_ALERT)),
        floor = 0f,
        hasSeconds = true
    ),
    // ISSUE-JAN1.0-O381: the barometer's height above the level before, only on a Sensor with a barometer; down is below 0.
    GraphPanelSpec(
        UserTextKey.GRAPHS_BAROMETER,
        "m",
        peakAndLimit(GraphField.BARO_RISE_M, GraphField.BARO_LIMIT_M),
        bands = listOf(GraphBandSpec(GraphField.LIFT_ALERTS, UserTextKey.GRAPHS_LIFT_ALERT)),
        floor = 0f,
        shownWith = GraphField.PRESSURE_HPA
    ),
    GraphPanelSpec(UserTextKey.GRAPHS_NOISE, "dBFS", peakAndLimit(GraphField.NOISE_DBFS, GraphField.NOISE_LIMIT_DBFS), hasSeconds = true),
    GraphPanelSpec(UserTextKey.GRAPHS_LIGHT, "lx", peakAndLimit(GraphField.LIGHT_LUX, GraphField.LIGHT_LIMIT_LUX), floor = 0f, hasSeconds = true)
)

private val accuracySpec =
    GraphPanelSpec(UserTextKey.GRAPHS_ACCURACY, "m", listOf(GraphLineSpec(GraphField.ACCURACY_M, UserTextKey.GRAPHS_ACCURACY)), floor = 0f)

private fun satellitesSpec(title: UserTextKey, source: GraphSource = GraphSource.SENSOR) = GraphPanelSpec(
    title,
    "",
    listOf(
        GraphLineSpec(GraphField.SATS_USED, UserTextKey.GRAPHS_USED, source = source),
        GraphLineSpec(GraphField.SATS_IN_VIEW, UserTextKey.GRAPHS_IN_VIEW, GraphTone.SECOND, source)
    ),
    floor = 0f
)

private val meanSignalSpec =
    GraphPanelSpec(UserTextKey.GRAPHS_MEAN_SIGNAL, "dB-Hz", listOf(GraphLineSpec(GraphField.SIGNAL_DBHZ, UserTextKey.GRAPHS_USED_SATELLITES)), floor = 0f)

/** Per-second samples and their point count, for a short period's [GraphPanelSpec.hasSeconds] panels (ISSUE-NOV30.1-O180). */
data class GraphSeconds(val samples: List<GraphSample>, val count: Int)

/**
 * A section over [startMs]..[endMs]. With [seconds] (a short period) only its [GraphPanelSpec.hasSeconds] panels, a
 * point a second: the others would show a single minute point there.
 */
fun graphSection(
    spec: GraphSectionSpec,
    samples: List<GraphSample>,
    startMs: Long,
    endMs: Long,
    count: Int,
    stoppedSpans: List<GraphSpan> = emptyList(),
    seconds: GraphSeconds? = null,
    /** A Monitor's own samples, for the lines of [GraphSource.MONITOR]. */
    ownSamples: List<GraphSample> = emptyList()
): GraphSection = GraphSection(
    spec.titleText,
    if (seconds != null) {
        spec.panels.filter { it.hasSeconds }
            .map { graphPanel(it, seconds.samples, startMs, endMs, seconds.count, GRAPH_SECOND_INTERVAL_MS) }
    } else {
        spec.panels.filter { panel -> panel.shownWith?.let { field -> samples.any { it[field] != null } } ?: true }
            .map { graphPanel(it, samples, startMs, endMs, count, ownSamples = ownSamples) }
    },
    stoppedSpans,
    spec.leads
)

/** [samples] are the Sensor's, [ownSamples] a Monitor's own, each line and band drawn from its [GraphSource]'s. */
fun graphPanel(
    spec: GraphPanelSpec,
    samples: List<GraphSample>,
    startMs: Long,
    endMs: Long,
    count: Int,
    intervalMs: Long = GRAPH_SAMPLE_INTERVAL_MS,
    ownSamples: List<GraphSample> = emptyList()
): GraphPanel {
    fun from(source: GraphSource) = if (source == GraphSource.MONITOR) ownSamples else samples
    val lines = spec.lines.map {
        GraphLine(UserText(it.label), it.tone, graphPoints(from(it.source), it.field, startMs, endMs, count, intervalMs), it.field.decimals)
    }
    val values = lines.flatMap { line -> line.points.filterNotNull() }
    val low = listOfNotNull(spec.floor, values.minOrNull()).minOrNull() ?: 0f
    // The scale fits the usual values; limit lines and the ceiling stay in view (ISSUE-DEC22.10-O267).
    val (limits, measured) = lines.partition { it.tone == GraphTone.LIMIT }
    val fixedHigh = listOfNotNull(spec.ceiling, limits.flatMap { it.points.filterNotNull() }.maxOrNull()).maxOrNull()
    val scale = usualGraphScale(
        low, measured.flatMap { it.points.filterNotNull() }, fixedHigh, wholeSteps = spec.lines.all { it.field.decimals == 0 }
    )
    return GraphPanel(
        titleText = UserText(spec.titleKey),
        unit = spec.unit,
        lines = lines,
        bands = spec.bands.map { band ->
            GraphBand(UserText(band.label), band.tone, graphPoints(from(band.source), band.field, startMs, endMs, count, intervalMs).map { (it ?: 0f) > 0f })
        },
        minY = scale.minY,
        maxY = scale.maxY,
        summaryText = panelSummary(spec, lines),
        ticks = scale.ticks
    )
}

/** The first line's summary; in a graph of both phones each phone's, the Sensor's first (ISSUE-DEC22.7-O266). */
private fun panelSummary(spec: GraphPanelSpec, lines: List<GraphLine>): UserText =
    if (spec.lines.size == 2 && spec.lines.map { it.source }.toSet().size == 2) {
        userText(UserTextKey.GRAPHS_PHONE_SUMMARIES, lineSummary(spec.lines[0], lines[0]), lineSummary(spec.lines[1], lines[1]))
    } else {
        lineSummary(spec.lines.first(), lines.first())
    }

/** Plain numbers: the unit is in the panel's title, and repeated after each number it wrapped the line (ISSUE-DEC22.10-O267). */
private fun lineSummary(lineSpec: GraphLineSpec, line: GraphLine): UserText {
    val values = line.points.filterNotNull()
    if (values.isEmpty()) return UserText(UserTextKey.GRAPHS_NO_DATA_IN_PERIOD)
    val decimals = lineSpec.field.decimals
    fun text(value: Float) = "%.${decimals}f".format(Locale.US, value)
    val low = values.min()
    val high = values.max()
    val range = if (low == high) plainText(text(low)) else userText(UserTextKey.GRAPHS_RANGE, text(low), text(high))
    return userText(UserTextKey.GRAPHS_NEWEST, text(line.points.last { it != null }!!), range)
}

/** A preset [period] ending now, or with a [focusMs] around it (ISSUE-NOV15.6-O100 part 4). */
fun presetGraphWindow(period: ViewPeriod, nowMs: Long, focusMs: Long? = null): GraphWindow =
    if (focusMs == null) GraphWindow(period.durationMs) else GraphWindow.around(period, focusMs, nowMs)

fun sensorGraphScreen(
    samples: List<GraphSample>,
    period: ViewPeriod,
    nowMs: Long,
    events: List<EventEntry> = emptyList(),
    focusMs: Long? = null,
    secondSamples: List<GraphSample> = emptyList()
): GraphScreenState = sensorGraphScreen(samples, presetGraphWindow(period, nowMs, focusMs), nowMs, events, focusMs, secondSamples)

/**
 * The Sensor's own Graphs screen over [window] at [nowMs], [focusMs] the event time marked; its service stops are
 * taken from its [events].
 */
fun sensorGraphScreen(
    samples: List<GraphSample>,
    window: GraphWindow,
    nowMs: Long,
    events: List<EventEntry> = emptyList(),
    focusMs: Long? = null,
    secondSamples: List<GraphSample> = emptyList()
): GraphScreenState {
    val endMs = window.endAt(nowMs)
    val startMs = endMs - window.spanMs
    val count = graphPointCount(window.spanMs)
    val stops = serviceStops(events, startMs, endMs, nowMs)
    val spans = stoppedSpans(stops, startMs, endMs)
    val seconds = if (window.isShort) GraphSeconds(secondSamples, graphSecondCount(window.spanMs)) else null
    return GraphScreenState(
        startMs = startMs,
        endMs = endMs,
        sections = sensorGraphSections().map { graphSection(it, samples, startMs, endMs, count, spans, seconds) }
            .filter { it.panels.isNotEmpty() },
        // The minute-only panels are left out of the short windows, as the sections' (ISSUE-DEC16.6-O247).
        sitting = if (window.isShort) null else sittingPanel(samples, startMs, endMs, count),
        homeDistance = if (window.isShort) null else graphPanel(homeDistanceSpec, samples, startMs, endMs, count),
        sensorStoppedSpans = spans,
        noteText = if (samples.isEmpty()) UserText(UserTextKey.GRAPHS_NOTE_NO_SAMPLES) else null,
        focusMs = focusMs,
        serviceStops = stops,
        window = window
    )
}

fun monitorGraphScreen(
    sensorSamples: List<GraphSample>,
    ownSamples: List<GraphSample>,
    period: ViewPeriod,
    nowMs: Long,
    events: List<EventEntry> = emptyList(),
    focusMs: Long? = null,
    trackerId: String? = null,
    sensorSecondSamples: List<GraphSample> = emptyList()
): GraphScreenState = monitorGraphScreen(
    sensorSamples, ownSamples, presetGraphWindow(period, nowMs, focusMs), nowMs, events, focusMs, trackerId, sensorSecondSamples
)

/**
 * A Monitor's Graphs screen: the paired Sensor's samples it received ([sensorSamples]) and its own ([ownSamples]), over
 * [window] at [nowMs], [focusMs] the event time marked. The Sensor's service stops come from the events in this phone's
 * log ([events]) received from the paired Sensor [trackerId]: its newest ones, and with each answer of samples the
 * starts and stops among them (ISSUE-NOV15.6-O100 part 7). The note tells how old the newest Sensor sample is, since the
 * Sensor's samples arrive only while the screen is open and the Sensor is online.
 */
fun monitorGraphScreen(
    sensorSamples: List<GraphSample>,
    ownSamples: List<GraphSample>,
    window: GraphWindow,
    nowMs: Long,
    events: List<EventEntry> = emptyList(),
    focusMs: Long? = null,
    trackerId: String? = null,
    /** The Sensor's per-second samples received, for the short windows (ISSUE-NOV30.1-O180). */
    sensorSecondSamples: List<GraphSample> = emptyList()
): GraphScreenState {
    val endMs = window.endAt(nowMs)
    val startMs = endMs - window.spanMs
    val count = graphPointCount(window.spanMs)
    val newestSensorMs = sensorSamples.lastOrNull()?.timeMs
    val stops = serviceStops(events, startMs, endMs, nowMs, trackerId)
    val spans = stoppedSpans(stops, startMs, endMs)
    val monitorOff = monitorOffPeriods(ownSamples, startMs, endMs, nowMs)
    val monitorOffMs = monitorOff.sumOf { it.endMs - it.startMs }
    val outages = sensorOutages(events, startMs, endMs, nowMs)
    val strip = connectionStrip(sensorSamples, ownSamples, startMs, endMs, count, outages)
    val seconds = if (window.isShort) GraphSeconds(sensorSecondSamples, graphSecondCount(window.spanMs)) else null
    return GraphScreenState(
        startMs = startMs,
        endMs = endMs,
        sections = monitorGraphSections().map { graphSection(it, sensorSamples, startMs, endMs, count, spans, seconds, ownSamples) }
            .filter { it.panels.isNotEmpty() },
        // The minute-only panels are left out of the short windows, as the sections' (ISSUE-DEC16.6-O247).
        // Both panels show the Sensor's samples, so their main lines are in the Sensor's colour (ISSUE-DEC24.1-O290).
        sitting = if (window.isShort) null else sittingPanel(sensorSamples, startMs, endMs, count, ofPhone(sittingBreathSpec, GraphTone.SENSOR)),
        homeDistance = if (window.isShort) null else graphPanel(ofPhone(homeDistanceSpec, GraphTone.SENSOR), sensorSamples, startMs, endMs, count),
        sensorStoppedSpans = spans,
        noteText = when {
            newestSensorMs == null -> UserText(UserTextKey.GRAPHS_NOTE_NO_SENSOR_SAMPLES)
            nowMs - newestSensorMs > SENSOR_GRAPH_STALE_MS -> userText(UserTextKey.GRAPHS_NOTE_SENSOR_SAMPLE_OLD, durationText(nowMs - newestSensorMs))
            else -> null
        },
        focusMs = focusMs,
        serviceStops = stops,
        // The Monitor's off time is told once, in the screen's notes (ISSUE-DEC22.7-O265): in the strip's summary too it
        // made the line too long for a phone.
        connectionStrip = if (window.isShort) null else strip,
        monitorOffSpans = monitorOffSpans(monitorOff, startMs, endMs),
        monitorOffMs = monitorOffMs,
        sensorOutages = outages,
        window = window
    )
}

/** The Sensor samples once a minute and is asked once a minute, so its newest sample is old after this. */
const val SENSOR_GRAPH_STALE_MS = 3 * GRAPH_SAMPLE_INTERVAL_MS
