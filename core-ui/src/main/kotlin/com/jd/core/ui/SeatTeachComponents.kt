package com.jd.core.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.jd.core.shared.EventEntry
import com.jd.core.shared.MotionLabel
import com.jd.core.shared.SeatPlacement
import com.jd.core.shared.SeatTeach
import com.jd.core.shared.SeatRetraining
import com.jd.core.shared.SeatTeachRequest
import com.jd.core.shared.SeatFeedback
import com.jd.core.shared.isSeatExamplesCleared
import com.jd.core.shared.isSeatRetrainAnswer
import com.jd.core.shared.removedSeatExampleId
import com.jd.core.shared.runSeatTeachHeartbeat
import com.jd.core.shared.seatTeachLabel
import kotlinx.coroutines.flow.map
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Under the teach page's title (ISSUE-DEC1.6-O188). */
val SEAT_TEACH_NOTE =
    "Tap what happens at the seat as it happens. The Sensor takes the movement nearest the tap (within ${SeatTeach.SNAP_MS / 1000} s) " +
        "as an example for this seat. Sit and vibration alarms are held while this page is open."

/** Above the retrain buttons (ISSUE-DEC1.6-O188). */
const val SEAT_RETRAIN_NOTE =
    "Retrain teaches the seat's model the examples tapped so far. The Sensor uses the new model only if it finds the " +
        "recorded sits and stand-ups at least as well as the model in use; undo goes back to the model before."

/** The clear confirmation's text (ISSUE-DEC9.6-O221). */
const val SEAT_CLEAR_NOTE =
    "The Sensor deletes every example taught or judged for this seat, as after re-recording it. The model in use stays; " +
        "the next retrain uses the recorded takes only. This cannot be undone."

/** Under the answers when none came: a Sensor before Dec9.1 does not answer. */
const val SEAT_TEACH_NO_ANSWER = "No answer yet: the Sensor answers about 10 s after a tap; none at all means it is offline or older than Dec9.1."

/** A tap as the page lists it: [sent] null while sending. */
private data class SentTap(val atMs: Long, val label: MotionLabel, val sent: Boolean?)

/**
 * The teach page of [placement] (ISSUE-DEC1.6-O188): one button per label sends the tap with its time ([onTeach], whose
 * callback tells whether it went out); open and seen (the Monitor in front, its screen on), it tells the Sensor every
 * [SeatTeach.HEARTBEAT_MS] so the Sensor holds its sit and vibration alerts; closed or out of sight it says so. The Sensor's answers are its `Taught:` events since the page opened;
 * with [onVerdict] each taught one can be removed (a wrong tap).
 */
@Composable
fun SeatTeachOverlay(
    placement: SeatPlacement,
    events: List<EventEntry>,
    onTeach: (SeatTeachRequest, (Boolean) -> Unit) -> Unit,
    onClose: () -> Unit,
    onVerdict: SeatVerdictSender? = null
) {
    val openedAtMs by rememberSaveable { mutableLongStateOf(System.currentTimeMillis()) }
    val taps = remember { mutableStateListOf<SentTap>() }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(placement.id, lifecycle) {
        runSeatTeachHeartbeat(
            lifecycle.currentStateFlow.map { it.isAtLeast(Lifecycle.State.STARTED) },
            send = { teaching -> onTeach(SeatTeachRequest(placement.id, teaching = teaching)) {} }
        )
    }
    val answers = remember(events, openedAtMs) {
        // An answer is dated at its tap, which may be up to the snap before the page's own clock says it opened.
        events.filter {
            (it.seatTeachLabel() != null || it.isSeatRetrainAnswer() || it.removedSeatExampleId() != null || it.isSeatExamplesCleared()) &&
                it.timestampMs >= openedAtMs - SeatTeach.SNAP_MS
        }.sortedByDescending { it.timestampMs }
    }
    val feedback = remember(events) { SeatFeedback(events) }
    val tap: (MotionLabel) -> Unit = { label ->
        val atMs = System.currentTimeMillis()
        taps.add(0, SentTap(atMs, label, null))
        onTeach(SeatTeachRequest.tap(placement.id, label, atMs, atMs)) { ok ->
            val i = taps.indexOfFirst { it.atMs == atMs && it.label == label }
            if (i >= 0) taps[i] = taps[i].copy(sent = ok)
        }
    }

    var commandState by remember { mutableStateOf<String?>(null) }
    val command: (String) -> Unit = { name ->
        commandState = "${name.replaceFirstChar { it.uppercase() }}: sending"
        onTeach(SeatTeachRequest.command(placement.id, name)) { ok ->
            commandState = if (ok) "${name.replaceFirstChar { it.uppercase() }}: sent; the answer comes below" else "not sent: offline"
        }
    }

    // ISSUE-DEC9.6-O221: after re-recording the seat its old examples no longer fit.
    var confirmingClear by remember { mutableStateOf(false) }
    if (confirmingClear) {
        AlertDialog(
            onDismissRequest = { confirmingClear = false },
            title = { Text("Clear all taught examples?") },
            text = { Text(SEAT_CLEAR_NOTE) },
            confirmButton = {
                Button(
                    onClick = { confirmingClear = false; command(SeatRetraining.CLEAR) },
                    colors = ButtonDefaults.buttonColors(containerColor = StatusRed)
                ) { Text("Clear") }
            },
            dismissButton = { TextButton(onClick = { confirmingClear = false }) { Text("Cancel") } }
        )
    }

    Surface(modifier = Modifier.fillMaxSize(), color = Slate900) {
        Column(modifier = Modifier.padding(16.dp).verticalScroll(rememberScrollState())) {
            OverlayHeader(title = "TEACH: ${placement.name}", color = MonitorPurple, onClose = onClose)
            Spacer(Modifier.height(8.dp))
            Text(SEAT_TEACH_NOTE, color = Slate500, fontSize = 11.sp)
            Spacer(Modifier.height(12.dp))
            Text("Movements", color = BrandGold, fontWeight = FontWeight.Bold)
            // One button per line: the S21FE's large font (ISSUE-NOV25.11-O141).
            SeatTeach.MOVEMENTS.forEach { TeachButton(it, tap) }
            Spacer(Modifier.height(8.dp))
            Text("The seat now", color = BrandGold, fontWeight = FontWeight.Bold)
            SeatTeach.QUIET.forEach { TeachButton(it, tap) }
            // ISSUE-DEC10.2-O230: the answer to a tap in sight of the buttons; the full list stays below.
            val latest = seatTeachLatestAnswer(answers, tapped = taps.isNotEmpty())
            Text(latest, color = if (answers.isEmpty()) Slate500 else StatusGreen, fontSize = 12.sp)
            Spacer(Modifier.height(8.dp))
            Text("Learning", color = BrandGold, fontWeight = FontWeight.Bold)
            Text(SEAT_RETRAIN_NOTE, color = Slate500, fontSize = 11.sp)
            CommandButton("Retrain from the taught examples") { command(SeatRetraining.RETRAIN) }
            CommandButton("Undo the last retrain") { command(SeatRetraining.UNDO) }
            CommandButton("Clear all taught examples") { confirmingClear = true }
            commandState?.let { Text(it, color = if (it.startsWith("not sent")) StatusRed else Slate500, fontSize = 12.sp) }
            Spacer(Modifier.height(12.dp))
            Text("Sensor's answers", color = BrandGold, fontWeight = FontWeight.Bold)
            if (answers.isEmpty()) Text(if (taps.isEmpty()) "None yet." else SEAT_TEACH_NO_ANSWER, color = Slate500, fontSize = 12.sp)
            answers.forEach { answer ->
                Text("${clock(answer.timestampMs)}  ${answer.message}", color = StatusGreen, fontSize = 12.sp)
                if (onVerdict != null && answer.seatTeachLabel() != null) RemoveExample(answer, feedback, onVerdict)
            }
            Spacer(Modifier.height(12.dp))
            Text("Taps", color = BrandGold, fontWeight = FontWeight.Bold)
            if (taps.isEmpty()) Text("None yet.", color = Slate500, fontSize = 12.sp)
            taps.forEach { t ->
                val state = when (t.sent) { null -> "sending"; true -> "sent"; false -> "not sent: offline" }
                Text(
                    "${clock(t.atMs)}  ${SeatTeach.buttonText(t.label)}, $state",
                    color = if (t.sent == false) StatusRed else Slate500, fontSize = 12.sp
                )
            }
            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
private fun TeachButton(label: MotionLabel, onTap: (MotionLabel) -> Unit) {
    Button(
        onClick = { onTap(label) },
        colors = ButtonDefaults.buttonColors(containerColor = MonitorPurple),
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)
    ) { Text(SeatTeach.buttonText(label)) }
}

@Composable
private fun CommandButton(text: String, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) { Text(text, color = BrandGold) }
}

/** The line under the teach buttons: the newest of [answers] (newest first), else what to expect. */
internal fun seatTeachLatestAnswer(answers: List<EventEntry>, tapped: Boolean): String =
    answers.firstOrNull()?.let { "Latest answer: ${clock(it.timestampMs)}  ${it.message}" }
        ?: if (tapped) SEAT_TEACH_NO_ANSWER else "Latest answer: none yet."

private fun clock(ms: Long): String = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(ms))
