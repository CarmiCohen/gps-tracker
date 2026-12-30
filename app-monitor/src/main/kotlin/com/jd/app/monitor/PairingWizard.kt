package com.jd.app.monitor

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jd.core.shared.ForensicIdentity
import com.jd.core.shared.RelayConfig
import com.jd.core.ui.getAppVersionName
import com.jd.core.ui.textResource

/** The pairing screen's test tag. */
const val PAIRING_SCREEN_TAG = "pairing_screen"

/** The first screen of an unpaired Monitor: the Sensor's ID, the relay address and the settings file's import. */
@Composable
fun PairingWizard(
    relayUrl: String,
    /** This Monitor's own ID, which the Tracker ID must differ from (ISSUE-NOV22.7-O135). */
    monitorId: String,
    onPair: (String) -> Unit,
    onUpdateRelayUrl: (String) -> Unit,
    /** A reinstalled Monitor opens here, so the settings file is imported from here too (ISSUE-NOV10.8-O80). */
    onImportSettings: () -> Unit = {}
) {
    val idState = com.jd.core.ui.rememberIdentifierState(ForensicIdentity.DEFAULT_TRACKER_ID)
    val text = idState.text.toString()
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
    val pairingProblem = when {
        text.isEmpty() -> null
        !ForensicIdentity.isValid(text) -> stringResource(R.string.pairing_id_blank)
        ForensicIdentity.monitorIdProblem(monitorId, text) != null -> textResource(R.string.pairing_id_is_own, monitorId)
        else -> null
    }
    val relayUrlState = com.jd.core.ui.rememberIdentifierState(relayUrl, relayUrl)
    val relayUrlInput = relayUrlState.text.toString()
    var showRelayConfig by rememberSaveable { mutableStateOf(false) }
    val isRelayUrlValid = RelayConfig.isValid(relayUrlInput)

    // The theme's background and its content colour, so the plain texts read on it (ISSUE-DEC2.2-O190).
    Surface(Modifier.fillMaxSize().testTag(PAIRING_SCREEN_TAG), color = MaterialTheme.colorScheme.background) {
    // Centred while it fits, scrolled once the keyboard or the relay fields make it taller (ISSUE-DEC2.0-O189).
    BoxWithConstraints(Modifier.fillMaxSize()) {
    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight).padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(stringResource(R.string.pairing_welcome), style = MaterialTheme.typography.headlineMedium)
        Spacer(modifier = Modifier.height(16.dp))

        com.jd.core.ui.IdentifierTextField(
            state = idState,
            label = stringResource(R.string.pairing_enter_id),
            isError = pairingProblem != null,
            supportingText = pairingProblem,
            modifier = Modifier.fillMaxWidth()
        )

        Button(
            onClick = { if (pairingProblem == null && text.isNotEmpty()) onPair(text) },
            enabled = pairingProblem == null && text.isNotEmpty(),
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp)
        ) {
            Text(stringResource(R.string.pairing_pair))
        }

        Spacer(modifier = Modifier.height(16.dp))

        TextButton(onClick = { showRelayConfig = !showRelayConfig }) {
            Text(if (showRelayConfig) stringResource(R.string.pairing_hide_relay) else textResource(R.string.relay_url_value, relayUrl))
        }

        if (showRelayConfig) {
            Column(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                com.jd.core.ui.IdentifierTextField(
                    state = relayUrlState,
                    label = stringResource(R.string.pairing_relay_label),
                    isError = !isRelayUrlValid,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { onUpdateRelayUrl(relayUrlInput.trim()) },
                        enabled = isRelayUrlValid,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(stringResource(R.string.pairing_save_url))
                    }
                    OutlinedButton(
                        onClick = {
                            val defaultUrl = RelayConfig.DEFAULT_URL
                            relayUrlState.setTextAndPlaceCursorAtEnd(defaultUrl)
                            onUpdateRelayUrl(defaultUrl)
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(stringResource(R.string.pairing_reset_default))
                    }
                }
            }
        }

        OutlinedButton(
            onClick = { confirmImport = true },
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
        ) {
            Text(stringResource(com.jd.core.ui.R.string.clean_import))
        }

        Spacer(modifier = Modifier.height(24.dp))
        Text(text = textResource(R.string.pairing_version, getAppVersionName(LocalContext.current)), fontSize = 12.sp, color = Color.Gray)
    }
    }
    }
}
