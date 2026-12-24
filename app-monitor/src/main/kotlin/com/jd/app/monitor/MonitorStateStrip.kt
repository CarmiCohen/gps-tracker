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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jd.core.shared.ChaseCommand
import com.jd.core.shared.EventEntry
import com.jd.core.shared.EventLevel
import com.jd.core.shared.EventSource
import androidx.annotation.StringRes
import com.jd.core.ui.CappedFontScale
import com.jd.core.ui.ChoiceRow
import com.jd.core.ui.Texts

/** How a chip of the map's state strip is drawn (ISSUE-DEC1.2-O185). */
enum class ChipStyle { ALARM, NEW_EVENT, CHASE, CHASE_IDLE, SITTING, MOVING, RECENT }

/** The chips a tap opens the chase command on, not the strip's own target (ISSUE-DEC22.7-O264 stage 2). */
val ChipStyle.isChase: Boolean get() = this == ChipStyle.CHASE || this == ChipStyle.CHASE_IDLE

const val CHASE_CHIP_TAG = "chase_chip"
const val CHASE_DIALOG_TAG = "chase_dialog"

data class StateChip(val label: String, val style: ChipStyle)

/** An event alarm stays on the strip, dimmed, this long after it was raised. */
const val RECENT_EVENT_MS = 2 * 60_000L

const val STATE_STRIP_TAG = "state_strip"

/** The strip's gap from the map's right edge, past the 44 dp settings toggle and its 12 dp margin. */
val STATE_STRIP_END_GAP = 64.dp

/** The alarms a jammer explains: their chip reads `JAMMED?` while [AlarmBook.isJammingSuspected] (ISSUE-DEC1.2-O184). */
private val JAMMABLE = setOf(AlarmType.TRACKER_OFFLINE, AlarmType.TRACKER_FORCED_OFFLINE, AlarmType.GPS_SIGNAL_LOSS)

/** The chip's short word for an alarm type. */
@get:StringRes
val AlarmType.chipLabel: Int
    get() = when (this) {
        AlarmType.TRACKER_FORCED_OFFLINE -> R.string.chip_forced_off
        AlarmType.TAMPER_SUSPECTED -> R.string.chip_tamper
        AlarmType.TRACKER_OFFLINE -> R.string.chip_offline
        AlarmType.POWER_DISCONNECTED -> R.string.chip_power_off
        AlarmType.LOW_BATTERY -> R.string.chip_batt_low
        AlarmType.HIGH_TEMPERATURE -> R.string.chip_hot
        AlarmType.RELAY_DISCONNECTED -> R.string.chip_relay_off
        AlarmType.LOCAL_INTERNET_OFFLINE -> R.string.chip_no_net
        AlarmType.GPS_SIGNAL_LOSS -> R.string.chip_no_gps
        AlarmType.JAMMING_SUSPECTED -> R.string.chip_jammed
        AlarmType.SIT_ALERT -> R.string.chip_sit
        AlarmType.GPS_JUMP -> R.string.chip_jump
        AlarmType.GEOFENCE_BREACH -> R.string.chip_fence
        AlarmType.ACOUSTIC_ALERT -> R.string.chip_noise
        AlarmType.LIGHT_ALERT -> R.string.chip_light
        AlarmType.TILT_ALERT -> R.string.chip_tilt
        AlarmType.LIFT_ALERT -> R.string.chip_lift
        AlarmType.VIBRATION_ALERT -> R.string.chip_vibration
        AlarmType.NOISE_DETECTION_OFF -> R.string.chip_mic_off
    }

/**
 * The map's state chips, most important first (ISSUE-DEC1.2-O185): the state alarms holding, in priority order; the
 * event alarms not yet acknowledged; `CHASE` while the Sensor runs only its location ([isChaseMode], ISSUE-DEC22.7-O264),
 * else during a breach ([isHomeBreached]) `AUTO CHASE`, or `CHASE OFF` while the Monitor forced it off ([chaseCommand]);
 * `SITTING 12m` while an acknowledged sit holds; `MOVING` while the Sensor is heard
 * moving; then the event alarms of the last [RECENT_EVENT_MS], newest first, read from the Events log because an
 * acknowledged event leaves the alarm book. All are shown: the strip wraps onto more lines (ISSUE-DEC22.7-O264). With both signals just fallen,
 * offline and GPS loss show one `JAMMED?` (ISSUE-DEC1.2-O184), none beside a pending jamming alarm's own. A recent
 * event alarm raised before [seenAtMs], the strip's last tap that opened Events, is seen and hidden (ISSUE-DEC19.0-O255).
 */
fun stateChips(
    book: AlarmBook,
    events: List<EventEntry>,
    isMoving: Boolean,
    nowMs: Long,
    texts: Texts,
    seenAtMs: Long = 0L,
    isChaseMode: Boolean = false,
    isHomeBreached: Boolean = false,
    chaseCommand: ChaseCommand = ChaseCommand.AUTO
): List<StateChip> {
    val newEvents = book.alarms.filter { it.type.isEvent && !it.isAcknowledged }.sortedBy { it.type.ordinal }
    val sit = book.alarms.firstOrNull { it.type == AlarmType.SIT_ALERT && it.isActive && it.isAcknowledged }
    val shownTypes = newEvents.map { it.type }.toSet() + listOfNotNull(sit?.type)
    return buildList {
        val stateLabels = book.alarms.filter { !it.type.isEvent && it.isActive }.sortedBy { it.type.ordinal }
            .map { if (book.isJammingSuspected && it.type in JAMMABLE) AlarmType.JAMMING_SUSPECTED.chipLabel else it.type.chipLabel }
        val alreadyJammed = newEvents.any { it.type == AlarmType.JAMMING_SUSPECTED }
        stateLabels.distinct().filter { !(alreadyJammed && it == AlarmType.JAMMING_SUSPECTED.chipLabel) }
            .forEach { add(StateChip(texts.get(it), ChipStyle.ALARM)) }
        newEvents.forEach { add(StateChip(texts.get(it.type.chipLabel), ChipStyle.NEW_EVENT)) }
        when {
            isChaseMode -> add(StateChip(texts.get(R.string.chip_chase), ChipStyle.CHASE))
            isHomeBreached -> add(
                StateChip(texts.get(if (chaseCommand == ChaseCommand.OFF) R.string.chip_chase_off else R.string.chip_chase_auto), ChipStyle.CHASE_IDLE)
            )
        }
        sit?.let { add(StateChip(texts.get(R.string.chip_sitting, (nowMs - it.raisedAtMs).coerceAtLeast(0) / 60_000), ChipStyle.SITTING)) }
        if (isMoving) add(StateChip(texts.get(R.string.chip_moving), ChipStyle.MOVING))
        recentEventAlarms(events, nowMs, seenAtMs).filter { it !in shownTypes }
            .forEach { add(StateChip(texts.get(it.chipLabel), ChipStyle.RECENT)) }
    }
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

/**
 * The strip itself: every chip on a dark translucent band, wrapping onto more lines when they do not fit, so none is
 * hidden (ISSUE-DEC22.7-O264); a tap leads to [stripTapTarget], on a chase chip to [onChaseTap].
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun StateStrip(chips: List<StateChip>, onTap: () -> Unit, modifier: Modifier = Modifier, onChaseTap: () -> Unit = {}) {
    if (chips.isEmpty()) return
    val pulse = rememberInfiniteTransition(label = "ChipPulse")
    val pulseAlpha by pulse.animateFloat(
        initialValue = 0.5f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(animation = tween(800), repeatMode = RepeatMode.Reverse),
        label = "ChipPulseAlpha"
    )
    CappedFontScale {
        androidx.compose.foundation.layout.FlowRow(
            modifier = modifier
                .testTag(STATE_STRIP_TAG)
                .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                .clickable(onClick = onTap)
                .padding(horizontal = 4.dp, vertical = 3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            chips.forEach { chip ->
                val pulsing = chip.style == ChipStyle.NEW_EVENT || chip.style == ChipStyle.MOVING
                Box(
                    modifier = Modifier
                        .then(if (chip.style.isChase) Modifier.testTag(CHASE_CHIP_TAG).clickable(onClick = onChaseTap) else Modifier)
                        .alpha(if (pulsing) pulseAlpha else 1f)
                        .background(chip.style.background, RoundedCornerShape(4.dp))
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                ) {
                    Text(chip.label, color = chip.style.textColor, fontSize = com.jd.core.ui.cappedTextSize(11.sp), fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

/**
 * The chase command (ISSUE-DEC22.7-O264 stage 2): Automatic, On or Off for the followed Sensor, [current] the one its
 * rows report; picking one sends it and closes the dialog. The Sensor takes it only outside its home area.
 */
@Composable
fun ChaseDialog(current: ChaseCommand, onChoose: (ChaseCommand) -> Unit, onDismiss: () -> Unit) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag(CHASE_DIALOG_TAG),
        title = { Text(androidx.compose.ui.res.stringResource(R.string.chase_title)) },
        text = {
            androidx.compose.foundation.layout.Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(androidx.compose.ui.res.stringResource(R.string.chase_text))
                androidx.compose.foundation.layout.Column(Modifier.selectableGroup()) {
                    ChaseCommand.entries.forEach { option ->
                        ChoiceRow(androidx.compose.ui.res.stringResource(option.label), option == current) { onChoose(option) }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) {
                Text(androidx.compose.ui.res.stringResource(com.jd.core.ui.R.string.cancel))
            }
        }
    )
}

@get:StringRes
private val ChaseCommand.label: Int
    get() = when (this) {
        ChaseCommand.AUTO -> R.string.chase_auto
        ChaseCommand.ON -> R.string.chase_on
        ChaseCommand.OFF -> R.string.chase_off
    }

private val ChipStyle.background: Color
    get() = when (this) {
        ChipStyle.ALARM, ChipStyle.NEW_EVENT -> com.jd.core.ui.StatusRed
        ChipStyle.CHASE -> com.jd.core.ui.BrandGold
        ChipStyle.CHASE_IDLE -> Color.DarkGray
        ChipStyle.SITTING -> com.jd.core.ui.StatusOrange
        ChipStyle.MOVING -> com.jd.core.ui.SensorGreen
        ChipStyle.RECENT -> Color.DarkGray
    }

private val ChipStyle.textColor: Color
    get() = when (this) {
        ChipStyle.RECENT -> Color.LightGray
        ChipStyle.CHASE_IDLE -> com.jd.core.ui.BrandGold
        ChipStyle.SITTING, ChipStyle.CHASE -> Color.Black
        else -> Color.White
    }
