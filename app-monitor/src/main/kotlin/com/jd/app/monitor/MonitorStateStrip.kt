package com.jd.app.monitor

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jd.core.shared.EventEntry
import com.jd.core.shared.EventLevel
import com.jd.core.shared.EventSource
import com.jd.core.ui.CappedFontScale

/** How a chip of the map's state strip is drawn (ISSUE-DEC1.2-O185). */
enum class ChipStyle { ALARM, NEW_EVENT, SITTING, MOVING, RECENT, MORE }

data class StateChip(val label: String, val style: ChipStyle)

/** The chips shown; any more are counted in one `+N` chip. */
const val STATE_STRIP_MAX_CHIPS = 3

/** An event alarm stays on the strip, dimmed, this long after it was raised. */
const val RECENT_EVENT_MS = 2 * 60_000L

const val STATE_STRIP_TAG = "state_strip"

/** The strip's gap from the map's right edge, past the 44 dp settings toggle and its 12 dp margin. */
val STATE_STRIP_END_GAP = 64.dp

/** The chip of a jamming suspicion, also of a silence or GPS loss right after both signals fell (ISSUE-DEC1.2-O184). */
const val JAMMED_CHIP = "JAMMED?"

/** The alarms a jammer explains: their chip reads [JAMMED_CHIP] while [AlarmBook.isJammingSuspected]. */
private val JAMMABLE = setOf(AlarmType.TRACKER_OFFLINE, AlarmType.TRACKER_FORCED_OFFLINE, AlarmType.GPS_SIGNAL_LOSS)

/** The chip's short word for an alarm type. */
val AlarmType.chipLabel: String
    get() = when (this) {
        AlarmType.TRACKER_FORCED_OFFLINE -> "FORCED OFF"
        AlarmType.TAMPER_SUSPECTED -> "TAMPER"
        AlarmType.TRACKER_OFFLINE -> "OFFLINE"
        AlarmType.POWER_DISCONNECTED -> "POWER OFF"
        AlarmType.LOW_BATTERY -> "BATT LOW"
        AlarmType.HIGH_TEMPERATURE -> "HOT"
        AlarmType.RELAY_DISCONNECTED -> "RELAY OFF"
        AlarmType.LOCAL_INTERNET_OFFLINE -> "NO NET"
        AlarmType.GPS_SIGNAL_LOSS -> "NO GPS"
        AlarmType.JAMMING_SUSPECTED -> JAMMED_CHIP
        AlarmType.SIT_ALERT -> "SIT"
        AlarmType.GPS_JUMP -> "JUMP"
        AlarmType.GEOFENCE_BREACH -> "FENCE"
        AlarmType.ACOUSTIC_ALERT -> "NOISE"
        AlarmType.LIGHT_ALERT -> "LIGHT"
        AlarmType.TILT_ALERT -> "TILT"
        AlarmType.LIFT_ALERT -> "LIFT"
        AlarmType.VIBRATION_ALERT -> "VIBRATION"
        AlarmType.NOISE_DETECTION_OFF -> "MIC OFF"
    }

/**
 * The map's state chips, most important first (ISSUE-DEC1.2-O185): the state alarms holding, in priority order; the
 * event alarms not yet acknowledged; `SITTING 12m` while an acknowledged sit holds; `MOVING` while the Sensor is heard
 * moving; then the event alarms of the last [RECENT_EVENT_MS], newest first, read from the Events log because an
 * acknowledged event leaves the alarm book. At most [STATE_STRIP_MAX_CHIPS], then `+N`. With both signals just fallen,
 * offline and GPS loss show one `JAMMED?` (ISSUE-DEC1.2-O184), none beside a pending jamming alarm's own. A recent
 * event alarm raised before [seenAtMs], the strip's last tap that opened Events, is seen and hidden (ISSUE-DEC19.0-O255).
 */
fun stateChips(book: AlarmBook, events: List<EventEntry>, isMoving: Boolean, nowMs: Long, seenAtMs: Long = 0L): List<StateChip> {
    val newEvents = book.alarms.filter { it.type.isEvent && !it.isAcknowledged }.sortedBy { it.type.ordinal }
    val sit = book.alarms.firstOrNull { it.type == AlarmType.SIT_ALERT && it.isActive && it.isAcknowledged }
    val shownTypes = newEvents.map { it.type }.toSet() + listOfNotNull(sit?.type)
    val all = buildList {
        val stateLabels = book.alarms.filter { !it.type.isEvent && it.isActive }.sortedBy { it.type.ordinal }
            .map { if (book.isJammingSuspected && it.type in JAMMABLE) JAMMED_CHIP else it.type.chipLabel }
        val alreadyJammed = newEvents.any { it.type == AlarmType.JAMMING_SUSPECTED }
        stateLabels.distinct().filter { !(alreadyJammed && it == JAMMED_CHIP) }
            .forEach { add(StateChip(it, ChipStyle.ALARM)) }
        newEvents.forEach { add(StateChip(it.type.chipLabel, ChipStyle.NEW_EVENT)) }
        sit?.let { add(StateChip("SITTING ${(nowMs - it.raisedAtMs).coerceAtLeast(0) / 60_000}m", ChipStyle.SITTING)) }
        if (isMoving) add(StateChip("MOVING", ChipStyle.MOVING))
        recentEventAlarms(events, nowMs, seenAtMs).filter { it !in shownTypes }
            .forEach { add(StateChip(it.chipLabel, ChipStyle.RECENT)) }
    }
    return if (all.size <= STATE_STRIP_MAX_CHIPS) all
    else all.take(STATE_STRIP_MAX_CHIPS) + StateChip("+${all.size - STATE_STRIP_MAX_CHIPS}", ChipStyle.MORE)
}

/** Where a tap on the strip leads. */
enum class StripTap { ALARM_SCREEN, EVENTS }

/**
 * An unacknowledged alarm opens the red alarm screen, so it can be acknowledged in the app even with the Red alert
 * screen box off; otherwise the Events list explains the chips left (ISSUE-DEC17.7-O251).
 */
fun stripTapTarget(book: AlarmBook): StripTap = if (book.pending.isNotEmpty()) StripTap.ALARM_SCREEN else StripTap.EVENTS

/** The event alarms this Monitor raised in the last [RECENT_EVENT_MS] and after [seenAtMs], newest first, each type once. */
private fun recentEventAlarms(events: List<EventEntry>, nowMs: Long, seenAtMs: Long): List<AlarmType> =
    events.asSequence()
        .filter { it.source == EventSource.MONITOR && it.level == EventLevel.ALARM && nowMs - it.timestampMs in 0..RECENT_EVENT_MS }
        .filter { it.timestampMs > seenAtMs }
        .sortedByDescending { it.timestampMs }
        .mapNotNull { event -> event.alarmType()?.takeIf { it.isEvent } }
        .distinct()
        .toList()

/** The strip itself: one row of chips on a dark translucent band; a tap leads to [stripTapTarget]. */
@Composable
fun StateStrip(chips: List<StateChip>, onTap: () -> Unit, modifier: Modifier = Modifier) {
    if (chips.isEmpty()) return
    val pulse = rememberInfiniteTransition(label = "ChipPulse")
    val pulseAlpha by pulse.animateFloat(
        initialValue = 0.5f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(animation = tween(800), repeatMode = RepeatMode.Reverse),
        label = "ChipPulseAlpha"
    )
    CappedFontScale {
        Row(
            modifier = modifier
                .testTag(STATE_STRIP_TAG)
                .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                .clickable(onClick = onTap)
                .padding(horizontal = 4.dp, vertical = 3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            chips.forEach { chip ->
                val pulsing = chip.style == ChipStyle.NEW_EVENT || chip.style == ChipStyle.MOVING
                Box(
                    modifier = Modifier
                        .alpha(if (pulsing) pulseAlpha else 1f)
                        .background(chip.style.background, RoundedCornerShape(4.dp))
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                ) {
                    Text(chip.label, color = chip.style.textColor, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

private val ChipStyle.background: Color
    get() = when (this) {
        ChipStyle.ALARM, ChipStyle.NEW_EVENT -> com.jd.core.ui.StatusRed
        ChipStyle.SITTING -> com.jd.core.ui.StatusOrange
        ChipStyle.MOVING -> com.jd.core.ui.SensorGreen
        ChipStyle.RECENT -> Color.DarkGray
        ChipStyle.MORE -> Color.Transparent
    }

private val ChipStyle.textColor: Color
    get() = when (this) {
        ChipStyle.RECENT -> Color.LightGray
        ChipStyle.SITTING -> Color.Black
        else -> Color.White
    }
