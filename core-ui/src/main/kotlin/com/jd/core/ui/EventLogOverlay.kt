package com.jd.core.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.annotation.StringRes
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.jd.core.shared.EventEntry
import com.jd.core.shared.EventFilter
import com.jd.core.shared.EventLevel
import com.jd.core.shared.EventSource
import com.jd.core.shared.SeatFeedback
import com.jd.core.shared.UserText
import com.jd.core.shared.eventListTime
import com.jd.core.shared.eventLogText
import com.jd.core.shared.shown
import kotlinx.coroutines.delay
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The menu's Events list of both apps (ISSUE-NOV10.8-O84): the whole log of [events] (7 days), newest first, with no
 * period to choose (ISSUE-DEC24.4-O294), through one filter of three, Alarms (red), Main and All ([EventFilter], ISSUE-NOV25.25-O156), Export through the share sheet, and
 * Clear after a confirmation. [showSource] is the Monitor's, whose list also holds the Sensor's events: those are
 * written in green, and a Sensor checkbox lists all of them or none, whatever the filter (ISSUE-DEC27.11-O346). A selected event's details
 * open the Graphs around its time with [onShowGraphs] (ISSUE-NOV15.6-O100 part 4). The events of [detailIds] are listed
 * only under All, like the DETAIL ones (ISSUE-NOV23.4-O139). Under Alarms and Main an event of [summaries] is shown, and
 * exported, with that text instead of its own (SIMP-NOV25.0-S1: one row per finished alarm). On a screen wider than
 * tall the header and filters form a side column beside the list (ISSUE-NOV25.25-O156).
 */
@Composable
fun EventLogOverlay(
    events: List<EventEntry>,
    showSource: Boolean,
    onClear: () -> Unit,
    onClose: () -> Unit,
    onShowGraphs: (timeMs: Long) -> Unit = {},
    detailIds: Set<String> = emptySet(),
    summaries: Map<String, UserText> = emptyMap(),
    /** The filter the list opens with; the Monitor's state strip opens it on Alarms (ISSUE-DEC1.2-O185). */
    initialFilter: EventFilter = EventFilter.MAIN,
    /** The Monitor's verdicts on the Sensor's seat events and removals of its examples (ISSUE-DEC1.6-O188); null: none. */
    onSeatVerdict: SeatVerdictSender? = null,
    pageLinks: PageLinks? = null
) {
    val context = LocalContext.current
    var filter by rememberSaveable { mutableStateOf(initialFilter) }
    // The Monitor opens the list without the Sensor's own events; the Sensor checkbox adds them (ISSUE-JAN2.7-O396).
    var sensorShown by rememberSaveable { mutableStateOf(false) }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var isConfirmingClear by rememberSaveable { mutableStateOf(false) }
    val nowMs by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(NOW_REFRESH_MS)
            value = System.currentTimeMillis()
        }
    }
    val texts = rememberTexts()
    // Each event's text in the phone's language where it has one by key (ISSUE-NOV25.22-O152), as listed and exported.
    val listed = remember(events, filter, detailIds, summaries, texts, sensorShown, showSource) {
        events.shown(filter, detailIds, sensorShown.takeIf { showSource }).map { event ->
            val summary = summaries[event.id]?.takeIf { filter != EventFilter.ALL }
            event.copy(message = summary?.let { it.shown(texts) ?: it.english() } ?: event.shownText(texts))
        }
    }
    val selected = listed.find { it.id == selectedId }
    val seatFeedback = remember(events) { SeatFeedback(events) }

    // The list keeps its first row by key, so newer rows would land above the screen (ISSUE-DEC25.7-O319): while the
    // user has not scrolled away from the top it follows the newest row, and a filter change opens at the newest.
    val listState = rememberLazyListState()
    var followsNewest by rememberSaveable { mutableStateOf(true) }
    LaunchedEffect(listState) {
        // Decided when a scroll ends: a row arriving moves the first row without a scroll and changes nothing.
        snapshotFlow { listState.isScrollInProgress }.collect { scrolling ->
            if (!scrolling) followsNewest = listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0
        }
    }
    val chooseFilter = { chosen: EventFilter ->
        if (chosen != filter) {
            filter = chosen
            followsNewest = true
        }
    }
    val toggleSensor = {
        sensorShown = !sensorShown
        followsNewest = true
    }
    val newestId = listed.firstOrNull()?.id
    LaunchedEffect(newestId, filter, sensorShown, followsNewest) {
        if (followsNewest && newestId != null && !listState.isScrollInProgress) listState.scrollToItem(0)
    }

    if (isConfirmingClear) {
        AlertDialog(
            onDismissRequest = { isConfirmingClear = false },
            title = { Text(stringResource(R.string.events_clear_title)) },
            text = { Text(stringResource(R.string.events_clear_text)) },
            confirmButton = {
                Button(
                    onClick = {
                        isConfirmingClear = false
                        selectedId = null
                        onClear()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StatusRed)
                ) { Text(stringResource(R.string.clear)) }
            },
            dismissButton = { TextButton(onClick = { isConfirmingClear = false }) { Text(stringResource(R.string.cancel)) } }
        )
    }

    // The list follows the app's language, right to left in Hebrew (ISSUE-NOV25.22-O152).
    Surface(modifier = Modifier.fillMaxSize(), color = Slate900, contentColor = Color.White) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 4.dp)) {
            val isLandscape = maxWidth > maxHeight
            val actions: @Composable RowScope.() -> Unit = {
                IconButton(onClick = { shareEvents(context, listed.reversed()) }, enabled = listed.isNotEmpty()) {
                    Icon(Icons.Default.Share, contentDescription = stringResource(R.string.events_export), tint = if (listed.isNotEmpty()) Color.White else Slate500)
                }
                IconButton(onClick = { isConfirmingClear = true }, enabled = events.isNotEmpty()) {
                    Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.clear), tint = if (events.isNotEmpty()) Rose500 else Slate500)
                }
            }
            // Composed before the details, so Back closes the details first, then the list (ISSUE-NOV25.22-O151).
            val header = @Composable { headerActions: @Composable RowScope.() -> Unit ->
                OverlayHeader(
                    title = stringResource(R.string.events_title),
                    color = LocalAppColor.current,
                    onClose = onClose,
                    fontSize = 18.sp,
                    subtitle = pluralStringResource(R.plurals.events_count, listed.size, listed.size),
                    pageLinks = if (isLandscape) null else pageLinks,
                    page = MenuPage.EVENTS,
                    actions = headerActions
                )
            }
            val list = @Composable { modifier: Modifier ->
                Box(modifier = modifier) {
                    if (listed.isEmpty()) {
                        Text(stringResource(if (filter == EventFilter.ALARMS) R.string.events_none_alarms else R.string.events_none), color = Slate500, modifier = Modifier.align(Alignment.Center))
                    } else {
                        LazyColumn(modifier = Modifier.fillMaxSize().testTag(EVENTS_LIST_TAG), state = listState) {
                            items(listed, key = { it.id }) { event ->
                                EventRow(
                                    event = event,
                                    time = eventListTime(event.timestampMs, nowMs),
                                    showSource = showSource,
                                    isSelected = event.id == selectedId,
                                    onClick = { selectedId = if (event.id == selectedId) null else event.id }
                                )
                            }
                        }
                    }
                }
            }
            val detail = @Composable {
                selected?.let { event ->
                    EventDetail(event, onClose = { selectedId = null }, onShowGraphs = { onShowGraphs(event.timestampMs) }) {
                        if (onSeatVerdict != null && event.source == EventSource.SENSOR) SeatEventActions(event, seatFeedback, onSeatVerdict)
                    }
                }
            }
            if (isLandscape) {
                Row(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier.width(SIDE_COLUMN_WIDTH).fillMaxHeight().verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        header {} // The narrow column has no room for the buttons and icons beside the title.
                        pageLinks?.let { Row { PageLinkIcons(it, MenuPage.EVENTS) } }
                        Row(content = actions)
                        Spacer(Modifier.height(4.dp))
                        if (showSource) SensorChoice(sensorShown, onToggle = toggleSensor)
                        EventFilter.entries.forEach { option ->
                            FilterChoice(option, filter, Modifier.fillMaxWidth(), onChoose = chooseFilter)
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        list(Modifier.weight(1f).fillMaxWidth())
                        detail()
                    }
                }
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    header(actions)
                    // The filters at the line's end, the left in a right-to-left language.
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (showSource) SensorChoice(sensorShown, onToggle = toggleSensor)
                        EventFilter.entries.forEach { option -> FilterChoice(option, filter, onChoose = chooseFilter) }
                    }
                    Spacer(Modifier.height(6.dp))
                    list(Modifier.weight(1f).fillMaxWidth())
                    detail()
                }
            }
        }
    }
}

/** One of the three filters, highlighted when chosen; all three look alike (ISSUE-DEC24.10-O300). */
@Composable
internal fun FilterChoice(option: EventFilter, chosen: EventFilter, modifier: Modifier = Modifier, onChoose: (EventFilter) -> Unit) {
    EventChip(
        stringResource(filterLabel(option)),
        isOn = option == chosen,
        modifier = modifier,
        onClick = { onChoose(option) }
    )
}

/** The Monitor's Sensor checkbox, in the Sensor's green (ISSUE-DEC27.11-O346). */
@Composable
private fun SensorChoice(isOn: Boolean, onToggle: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.clickable(onClick = onToggle).testTag(SENSOR_CHECKBOX_TAG).padding(end = 4.dp)
    ) {
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
            Checkbox(
                checked = isOn,
                onCheckedChange = null,
                colors = CheckboxDefaults.colors(checkedColor = SensorGreen, uncheckedColor = SensorGreen, checkmarkColor = Slate900),
                modifier = Modifier.padding(4.dp)
            )
        }
        Text(stringResource(sourceLabel(EventSource.SENSOR)), color = SensorGreen, fontSize = 12.sp, maxLines = 1, softWrap = false)
    }
}

@Composable
private fun EventRow(event: EventEntry, time: String, showSource: Boolean, isSelected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (isSelected) Color.White.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.03f))
            .clickable(onClick = onClick)
            // Rows without a gap between them (ISSUE-NOV25.25-O156; 1 dp apart and 3 dp inside before).
            .padding(horizontal = 4.dp, vertical = 1.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(time, color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp, fontFamily = FontFamily.Monospace)
        Spacer(Modifier.width(6.dp))
        Text(
            event.message,
            color = rowColor(event, showSource),
            fontSize = 12.sp,
            fontWeight = if (event.level == EventLevel.ALARM || event.level == EventLevel.WARNING) FontWeight.Bold else FontWeight.Normal,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun EventDetail(event: EventEntry, onClose: () -> Unit, onShowGraphs: () -> Unit, actions: @Composable () -> Unit = {}) {
    // Composed after the list's header, so Back closes the details first, then the list (ISSUE-NOV25.22-O151).
    BackHandler(onBack = onClose)
    Card(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        colors = CardDefaults.cardColors(containerColor = Color.Black.copy(alpha = 0.6f), contentColor = Color.White)
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date(event.timestampMs)),
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace
            )
            Text(textResource(R.string.events_source_level, stringResource(sourceLabel(event.source)), stringResource(levelLabel(event.level))), color = levelColor(event.level), fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Text(event.message, fontSize = 13.sp)
            TextButton(onClick = onShowGraphs, contentPadding = PaddingValues(horizontal = 0.dp)) {
                Icon(GraphsIcon, contentDescription = null, tint = LocalAppColor.current, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.events_graphs_at_time), color = LocalAppColor.current, fontSize = 12.sp)
            }
            actions()
        }
    }
}

/**
 * A filter chip of the Events list, also the Graphs' period chips (ISSUE-NOV10.8-O84 part 3), in the app's colour
 * (ISSUE-DEC24.2-O291).
 */
@Composable
internal fun EventChip(label: String, isOn: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    val color = LocalAppColor.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .background(if (isOn) color.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.05f), shape)
            .border(1.dp, if (isOn) color else Color.White.copy(alpha = 0.15f), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 7.dp, vertical = 6.dp)
    ) {
        // A label never wraps: a squeezed chip showed "More" as M / or / e on the S21FE (ISSUE-NOV25.12-O142).
        // Its direction from its letters: a right-to-left screen showed the period "24 h" as "h 24" (ISSUE-NOV25.22-O152).
        Text(
            label,
            color = if (isOn) color else Color.White.copy(alpha = 0.7f),
            fontSize = 12.sp,
            style = LocalTextStyle.current.copy(textDirection = TextDirection.ContentOrLtr),
            maxLines = 1,
            softWrap = false
        )
    }
}

private fun levelColor(level: EventLevel): Color = when (level) {
    EventLevel.ALARM -> Rose500
    EventLevel.WARNING -> BrandGold
    EventLevel.INFO -> Color.White
    EventLevel.DETAIL -> Slate500
}

/** A row's text colour: on the Monitor a Sensor event is green, its details dimmer (ISSUE-DEC27.11-O346). */
internal fun rowColor(event: EventEntry, showSource: Boolean): Color = when {
    !showSource || event.source != EventSource.SENSOR -> levelColor(event.level)
    event.level == EventLevel.DETAIL -> SensorGreen.copy(alpha = 0.6f)
    else -> SensorGreen
}

internal fun sourceColor(source: EventSource): Color = when (source) {
    EventSource.MONITOR -> MonitorPurple
    EventSource.SENSOR -> SensorGreen
}

/**
 * Writes [events], oldest first, to a text file in the app's cache and opens the share sheet for it, so the user can
 * save or send it. The file goes through a FileProvider, as a list of 7 days can exceed what an Intent may carry.
 */
private fun shareEvents(context: Context, events: List<EventEntry>) {
    try {
        val directory = File(context.cacheDir, EXPORT_DIRECTORY).apply { mkdirs() }
        directory.listFiles()?.forEach { it.delete() } // Only the newest export is kept.
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val file = File(directory, "events-$stamp.txt").apply { writeText(eventLogText(events)) }
        val uri = FileProvider.getUriForFile(context, context.packageName + EXPORT_AUTHORITY_SUFFIX, file)
        val send = Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.events_export_subject))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(send, context.getString(R.string.events_export_chooser)))
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, R.string.events_export_no_app, Toast.LENGTH_LONG).show()
    } catch (e: Exception) {
        Toast.makeText(context, context.texts().get(R.string.events_export_failed, e.message.orEmpty()), Toast.LENGTH_LONG).show()
    }
}

/**
 * The key under which an app's `SaveableStateHolder` keeps the Events list's filter and selection while the Graphs of
 * an event cover it (ISSUE-NOV15.6-O100 part 4).
 */
const val EVENTS_STATE_KEY = "events"

/** The Events list itself, for the phone tests. */
const val EVENTS_LIST_TAG = "events_list"

/** The Monitor's Sensor checkbox, for the phone tests. */
const val SENSOR_CHECKBOX_TAG = "events_sensor_checkbox"

/** The shown names of the filters, phones and levels; the exported file keeps the English ones (ISSUE-NOV25.22-O152). */
@StringRes
internal fun filterLabel(filter: EventFilter): Int = when (filter) {
    EventFilter.ALARMS -> R.string.events_filter_alarms
    EventFilter.MAIN -> R.string.events_filter_main
    EventFilter.ALL -> R.string.events_filter_all
}

@StringRes
internal fun sourceLabel(source: EventSource): Int = when (source) {
    EventSource.MONITOR -> R.string.events_source_monitor
    EventSource.SENSOR -> R.string.events_source_sensor
}

@StringRes
internal fun levelLabel(level: EventLevel): Int = when (level) {
    EventLevel.ALARM -> R.string.events_level_alarm
    EventLevel.WARNING -> R.string.events_level_warning
    EventLevel.INFO -> R.string.events_level_info
    EventLevel.DETAIL -> R.string.events_level_detail
}

private const val NOW_REFRESH_MS = 30_000L

/**
 * The landscape side column's width of the Events list and the Graphs (ISSUE-NOV25.25-O156, O161): two period chips a
 * row, the S21FE's large font included.
 */
internal val SIDE_COLUMN_WIDTH = 150.dp

private const val EXPORT_DIRECTORY = "event_exports"

/** Matches the provider in this module's manifest. */
private const val EXPORT_AUTHORITY_SUFFIX = ".events"
