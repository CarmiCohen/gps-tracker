package com.jd.core.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jd.core.shared.EventEntry
import com.jd.core.shared.MotionLabel
import com.jd.core.shared.SeatFeedback
import com.jd.core.shared.SeatSpanEvent
import com.jd.core.shared.SeatVerdictRequest
import com.jd.core.shared.isSeatExample
import com.jd.core.shared.seatSpanLabel

/** Sends a verdict or removal; the callback tells whether it went out (false: unpaired or offline). */
typealias SeatVerdictSender = (SeatVerdictRequest, (Boolean) -> Unit) -> Unit

/** Under a seat decoder event's buttons (ISSUE-DEC1.6-O188). */
const val SEAT_VERDICT_NOTE = "Right or wrong, the Sensor keeps this movement as an example for the seat's next retrain."

/**
 * The seat feedback of an event's details (ISSUE-DEC1.6-O188): a seat decoder's span gets Right and Wrong (pick the
 * right label), an answer that keeps an example gets Remove; [feedback] tells what the Sensor already answered.
 * Nothing for other events.
 */
@Composable
fun SeatEventActions(event: EventEntry, feedback: SeatFeedback, onVerdict: SeatVerdictSender) {
    val spanLabel = event.seatSpanLabel()
    when {
        spanLabel != null -> SpanVerdict(event, spanLabel, feedback, onVerdict)
        event.isSeatExample() || feedback.isRemoved(event.id) -> RemoveExample(event, feedback, onVerdict)
    }
}

@Composable
private fun SpanVerdict(event: EventEntry, label: MotionLabel, feedback: SeatFeedback, onVerdict: SeatVerdictSender) {
    var state by remember(event.id) { mutableStateOf<String?>(null) }
    var choosing by remember(event.id) { mutableStateOf(false) }
    val send: (MotionLabel) -> Unit = { right ->
        choosing = false
        state = "sending"
        onVerdict(SeatVerdictRequest.judge(event.id, right)) { ok ->
            state = if (ok) "sent; the Sensor's answer comes in the list" else "not sent: offline"
        }
    }
    Column {
        Text(SEAT_VERDICT_NOTE, color = Slate500, fontSize = 11.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { send(label) }) { Text("Right", color = StatusGreen) }
            Box {
                OutlinedButton(onClick = { choosing = true }) { Text("Wrong, it was...", color = BrandGold) }
                DropdownMenu(expanded = choosing, onDismissRequest = { choosing = false }) {
                    MotionLabel.entries.filter { it != label }.forEach { right ->
                        DropdownMenuItem(text = { Text(SeatSpanEvent.labelText(right)) }, onClick = { send(right) })
                    }
                }
            }
        }
        state?.let { Text(it, color = if (it.startsWith("not sent")) StatusRed else Slate500, fontSize = 12.sp) }
        feedback.verdictOn(event.id)?.let { Text("Sensor: ${it.message}", color = StatusGreen, fontSize = 12.sp) }
    }
}

/** Remove for an answer that keeps an example, after a confirmation; or what became of the example. */
@Composable
fun RemoveExample(answer: EventEntry, feedback: SeatFeedback, onVerdict: SeatVerdictSender) {
    var state by remember(answer.id) { mutableStateOf<String?>(null) }
    var confirming by remember(answer.id) { mutableStateOf(false) }
    when {
        feedback.isRemoved(answer.id) -> Text("Example removed", color = Slate500, fontSize = 12.sp)
        feedback.isCleared(answer) -> Text("Example cleared with all the others", color = Slate500, fontSize = 12.sp)
        !feedback.isKept(answer) -> Text("Replaced by a later verdict on the same movement", color = Slate500, fontSize = 12.sp)
        else -> Column {
            TextButton(onClick = { confirming = true }, contentPadding = PaddingValues(horizontal = 0.dp)) {
                Text("Remove this example", color = StatusRed, fontSize = 12.sp)
            }
            state?.let { Text(it, color = if (it.startsWith("not sent")) StatusRed else Slate500, fontSize = 12.sp) }
        }
    }
    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("Remove this example?") },
            text = { Text("The Sensor deletes it, so the next retrain leaves it out. This cannot be undone.") },
            confirmButton = {
                Button(
                    onClick = {
                        confirming = false
                        state = "sending"
                        onVerdict(SeatVerdictRequest.remove(answer.id)) { ok -> state = if (ok) "sent" else "not sent: offline" }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StatusRed)
                ) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text("Cancel") } }
        )
    }
}
