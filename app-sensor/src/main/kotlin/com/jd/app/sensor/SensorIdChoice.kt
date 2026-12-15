package com.jd.app.sensor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.jd.core.shared.ForensicIdentity

internal const val SENSOR_ID_CHOICE_TAG = "sensor_id_choice"

/** The text of the first screen's explanation. */
internal const val SENSOR_ID_CHOICE_TEXT =
    "The Monitor follows a Sensor by its ID, so use an ID no other Sensor uses; the first Sensor is usually 'T'. " +
        "This Sensor sends nothing until you start it. A Sensor reinstalled on this phone can take its old setup " +
        "from a settings file instead."

/**
 * The first screen of a new Sensor (ISSUE-DEC13.5-O237): it sends nothing until its user chose its ID here, or
 * imported a settings file, so a second Sensor never joins the relay as the first one's `T`.
 */
@Composable
internal fun SensorIdChoiceScreen(onStart: (String) -> Unit, onImportSettings: () -> Unit) {
    var text by rememberSaveable { mutableStateOf(ForensicIdentity.DEFAULT_TRACKER_ID) }
    var confirmImport by rememberSaveable { mutableStateOf(false) }
    if (confirmImport) {
        com.jd.core.ui.ImportSettingsDialog(
            onConfirm = {
                confirmImport = false
                onImportSettings()
            },
            onDismiss = { confirmImport = false }
        )
    }
    val valid = ForensicIdentity.isValid(text.trim())

    Surface(Modifier.fillMaxSize().testTag(SENSOR_ID_CHOICE_TAG), color = MaterialTheme.colorScheme.background) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight).padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text("New Sensor", style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.height(16.dp))
                Text(SENSOR_ID_CHOICE_TEXT)
                Spacer(Modifier.height(16.dp))
                TextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Sensor ID") },
                    isError = !valid,
                    supportingText = { if (!valid) Text("The ID cannot be blank") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = { onStart(text.trim()) },
                    enabled = valid,
                    modifier = Modifier.fillMaxWidth().padding(top = 16.dp)
                ) {
                    Text("Start as This ID")
                }
                OutlinedButton(
                    onClick = { confirmImport = true },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                ) {
                    Text("Import Settings from File")
                }
            }
        }
    }
}
