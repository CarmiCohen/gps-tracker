package com.jd.app.monitor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * The map's SPAN (ISSUE-DEC3.1-O197): how much of the trails is drawn, and which trails (O198). Each tap applies at once;
 * nothing is deleted, unlike CLEAR.
 */
@Composable
fun MapSpanDialog(choice: MapSpanChoice, onChoice: (MapSpanChoice) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Trail span") },
        text = {
            // Scrolls: nine choices do not fit a landscape screen or a large font.
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Draw the last", style = MaterialTheme.typography.titleSmall)
                Column(Modifier.selectableGroup()) {
                    MapSpan.entries.forEach { option ->
                        ChoiceRow(option.label, option == choice.span) { onChoice(choice.copy(span = option)) }
                    }
                }
                Text("Trails to show", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
                Column(Modifier.selectableGroup()) {
                    TrailScope.entries.forEach { option ->
                        ChoiceRow(option.showLabel, option == choice.scope) { onChoice(choice.copy(scope = option)) }
                    }
                }
                Text("Display only: no row is deleted.", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } }
    )
}
