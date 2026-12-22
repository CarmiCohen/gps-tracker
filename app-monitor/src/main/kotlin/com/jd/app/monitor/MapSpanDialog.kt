package com.jd.app.monitor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.jd.core.ui.textResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

/**
 * The map's SPAN (ISSUE-DEC3.1-O197): how much of the trails is drawn, and which trails (O198). The span is a number
 * of hours or days, or a one-tap choice; the trails are two checkboxes (ISSUE-DEC6.0-O202). Each valid change applies
 * at once; nothing is deleted, unlike CLEAR.
 */
@Composable
fun MapSpanDialog(choice: MapSpanChoice, onChoice: (MapSpanChoice) -> Unit, onDismiss: () -> Unit) {
    val initialDays = choice.spanHours != null && choice.spanHours % 24 == 0
    var days by remember { mutableStateOf(initialDays) }
    var count by remember {
        mutableStateOf(choice.spanHours?.let { if (initialDays) (it / 24).toString() else it.toString() }.orEmpty())
    }
    val entered = spanHoursOf(count, days)

    fun apply(newCount: String, newDays: Boolean) {
        count = newCount
        days = newDays
        choice.withEntry(newCount, newDays)?.let(onChoice)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.span_title)) },
        text = {
            // Scrolls: the choices do not fit a landscape screen or a large font.
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.span_draw_last), style = MaterialTheme.typography.titleSmall)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = count,
                        onValueChange = { text -> apply(text.filter { it.isDigit() }.take(3), days) },
                        modifier = Modifier.width(96.dp).testTag("spanCount"),
                        singleLine = true,
                        placeholder = { Text(stringResource(R.string.span_all)) },
                        isError = count.isNotEmpty() && entered == null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                    FilterChip(selected = !days, onClick = { apply(count, false) }, label = { Text(stringResource(R.string.span_hours)) },
                        modifier = Modifier.padding(start = 8.dp))
                    FilterChip(selected = days, onClick = { apply(count, true) }, label = { Text(stringResource(R.string.span_days)) },
                        modifier = Modifier.padding(start = 8.dp))
                }
                if (count.isNotEmpty() && entered == null) {
                    Text(textResource(R.string.span_enter_range, MAP_SPAN_MAX_COUNT), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error)
                }
                val texts = com.jd.core.ui.rememberTexts()
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MAP_SPAN_QUICK_HOURS.forEach { hours ->
                        FilterChip(selected = choice.spanHours == hours, label = { Text(spanLabel(hours, texts)) }, onClick = {
                            apply(if (hours % 24 == 0) (hours / 24).toString() else hours.toString(), hours % 24 == 0)
                        })
                    }
                    FilterChip(selected = choice.spanHours == null, label = { Text(stringResource(R.string.span_all)) }, onClick = {
                        count = ""
                        onChoice(choice.copy(spanHours = null))
                    })
                }
                Text(stringResource(R.string.span_trails_to_show), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
                CheckRow(stringResource(R.string.span_sensor_trail), choice.showSensor) { onChoice(choice.copy(showSensor = it)) }
                CheckRow(stringResource(R.string.span_own_trail), choice.showOwn) { onChoice(choice.copy(showOwn = it)) }
                if (!choice.showSensor && !choice.showOwn) {
                    Text(stringResource(R.string.span_nothing), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error)
                }
                Text(stringResource(R.string.span_display_only), style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.span_done)) } }
    )
}

@Composable
private fun CheckRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(value = checked, role = Role.Checkbox, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Text(label, modifier = Modifier.padding(start = 8.dp))
    }
}
