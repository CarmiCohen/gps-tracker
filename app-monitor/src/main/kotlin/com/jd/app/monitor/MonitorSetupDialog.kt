package com.jd.app.monitor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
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

// The Monitor's Setup dialog and its unpair confirmation, apart from the map screen (ISSUE-DEC27.16-O352 (19)).

/** The Monitor's pages over the map; SETUP is its dialog, ALERTS to CLEAN the dialog's sub-pages (ISSUE-DEC23.16-O271). */
internal enum class MonitorPage { SETUP, ALERTS, SOUND, PHONE_SETUP, CLEAN, EVENTS, INFO, GRAPHS }

/** Setup's in-place edits of the Monitor ID and the relay URL, kept by the screen while pages open over the dialog. */
@Stable
internal class SetupEdits(
    isEditingMonitorId: MutableState<Boolean>,
    val monitorIdState: TextFieldState,
    isEditingRelayUrl: MutableState<Boolean>,
    val relayUrlState: TextFieldState
) {
    var isEditingMonitorId by isEditingMonitorId
    var isEditingRelayUrl by isEditingRelayUrl

    /** Ends both edits, the fields back to the stored values. */
    fun cancel(setup: MonitorSetupState) {
        isEditingRelayUrl = false
        isEditingMonitorId = false
        relayUrlState.setTextAndPlaceCursorAtEnd(setup.relayUrl)
        monitorIdState.setTextAndPlaceCursorAtEnd(setup.monitorId)
    }
}

@Composable
internal fun rememberSetupEdits(setup: MonitorSetupState): SetupEdits {
    val isEditingRelayUrl = rememberSaveable { mutableStateOf(false) }
    val relayUrlState = com.jd.core.ui.rememberIdentifierState(setup.relayUrl, setup.relayUrl)
    val isEditingMonitorId = rememberSaveable { mutableStateOf(false) }
    val monitorIdState = com.jd.core.ui.rememberIdentifierState(setup.monitorId, setup.monitorId)
    return remember(relayUrlState, monitorIdState) { SetupEdits(isEditingMonitorId, monitorIdState, isEditingRelayUrl, relayUrlState) }
}

/** The Setup dialog: the page buttons, the identities, the trail archive, the language and the status lines. */
@Composable
internal fun MonitorSetupDialog(
    pages: com.jd.core.ui.PageStack<MonitorPage>,
    pageLinks: com.jd.core.ui.PageLinks,
    setup: MonitorSetupState,
    edits: SetupEdits,
    actions: MonitorSetupActions,
    alerts: MonitorAlertState,
    setupWarningCount: Int,
    /** UNPAIR tapped: the caller asks before anything unpairs (ISSUE-NOV5.2-O15). */
    onUnpair: () -> Unit
) {
    val trackerId = setup.trackerId
    val monitorId = setup.monitorId
    val relayUrl = setup.relayUrl
    val archiveFolder = setup.archiveFolder
    AlertDialog(
        // No Close button: Back and a tap outside close it, as the overlays (ISSUE-NOV25.25-O157).
        onDismissRequest = {
            pages.back()
            edits.cancel(setup)
        },
        // In the Monitor's colour with the other pages' icons, as the pages' headers (ISSUE-DEC24.7-O297).
        title = { com.jd.core.ui.SetupDialogTitle(stringResource(R.string.setup_title), pageLinks) },
        text = {
            // Scrolls: on a small or large-font screen the dialog is taller than its room and clipped the last
            // button, UNPAIR (ISSUE-NOV18.9-O118).
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SetupPageButtons(pages)
                // The pairing identities in one framed group, each with its own action (ISSUE-NOV25.25-O157).
                SetupIdentityGroup {
                    // The Monitor's own ID is set here; the Sensor shows the one it heard last (ISSUE-NOV22.7-O135).
                    if (edits.isEditingMonitorId) {
                        val monitorIdInput = edits.monitorIdState.text.toString()
                        val problem = ForensicIdentity.monitorIdProblem(monitorIdInput, trackerId)
                        SetupEditField(
                            state = edits.monitorIdState,
                            label = stringResource(R.string.setup_edit_monitor_id),
                            problem = problem,
                            saveLabel = stringResource(R.string.setup_save_id),
                            onCancel = {
                                edits.monitorIdState.setTextAndPlaceCursorAtEnd(monitorId)
                                edits.isEditingMonitorId = false
                            },
                            onSave = {
                                actions.onUpdateMonitorId(monitorIdInput.trim())
                                edits.isEditingMonitorId = false
                            }
                        )
                    } else {
                        SetupIdentityRow(textResource(R.string.setup_monitor_id, monitorId), stringResource(R.string.setup_edit)) {
                            edits.monitorIdState.setTextAndPlaceCursorAtEnd(monitorId)
                            edits.isEditingMonitorId = true
                        }
                    }
                    // Unpairing asks first (ISSUE-NOV5.2-O15).
                    SetupIdentityRow(textResource(R.string.setup_sensor_id, trackerId), stringResource(R.string.setup_unpair), actionColor = com.jd.core.ui.StatusRed) {
                        pages.back()
                        onUnpair()
                    }
                    if (edits.isEditingRelayUrl) {
                        val relayUrlInput = edits.relayUrlState.text.toString()
                        SetupEditField(
                            state = edits.relayUrlState,
                            label = stringResource(R.string.setup_edit_relay_url),
                            problem = if (RelayConfig.isValid(relayUrlInput)) null else stringResource(R.string.setup_relay_url_invalid),
                            saveLabel = stringResource(com.jd.core.ui.R.string.save),
                            onCancel = {
                                edits.relayUrlState.setTextAndPlaceCursorAtEnd(relayUrl)
                                edits.isEditingRelayUrl = false
                            },
                            onSave = {
                                actions.onUpdateRelayUrl(relayUrlInput.trim())
                                edits.isEditingRelayUrl = false
                            }
                        )
                    } else {
                        SetupIdentityRow(textResource(R.string.relay_url_value, relayUrl), stringResource(R.string.setup_edit)) {
                            edits.relayUrlState.setTextAndPlaceCursorAtEnd(relayUrl)
                            edits.isEditingRelayUrl = true
                        }
                    }
                }
                // The daily trail archive saves nothing until its folder is picked (ISSUE-NOV25.22-O145).
                SetupIdentityGroup {
                    SetupIdentityRow(
                        textResource(R.string.setup_daily_trails, archiveFolder ?: stringResource(R.string.setup_daily_trails_not_saved)),
                        stringResource(if (archiveFolder == null) R.string.setup_choose else R.string.setup_change)
                    ) {
                        actions.onPickArchiveFolder()
                    }
                }
                // The app's language is Android's per-app language, chosen in the Monitor's own dialog (ISSUE-DEC21.6-O259).
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                    val context = LocalContext.current
                    val language = com.jd.core.ui.appLanguage(context)
                    var showLanguageDialog by rememberSaveable { mutableStateOf(false) }
                    SetupIdentityGroup {
                        SetupIdentityRow(
                            com.jd.core.ui.languageLineText(language),
                            stringResource(R.string.setup_change),
                            modifier = Modifier.testTag(com.jd.core.ui.LANGUAGE_ROW_TAG)
                        ) {
                            showLanguageDialog = true
                        }
                    }
                    if (showLanguageDialog) {
                        com.jd.core.ui.LanguageDialog(
                            current = language,
                            onChoose = {
                                showLanguageDialog = false
                                if (it != language) com.jd.core.ui.setAppLanguage(context, it)
                            },
                            onDismiss = { showLanguageDialog = false }
                        )
                    }
                }
                Text(textResource(R.string.setup_app_version, getAppVersionName(LocalContext.current)))
                // The relay state is on the Info screen and the SRV LED only (SIMP-NOV15.5-S1).
                Text(sensorSetupStatusText(alerts.sensorSetup, setupWarningCount, com.jd.core.ui.rememberTexts()))
                Text(sensorBehaviourStatusText(alerts.sensorSetup, alerts.alertSettings.sensorRevision, com.jd.core.ui.rememberTexts()))
            }
        },
        confirmButton = {}
    )
}

/** The Setup dialog's four page buttons, at its top so they are seen without scrolling (ISSUE-DEC24.5-O295). */
@Composable
private fun SetupPageButtons(pages: com.jd.core.ui.PageStack<MonitorPage>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { pages.open(MonitorPage.ALERTS) }, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.setup_alerts), fontSize = 10.sp)
            }
            Button(onClick = { pages.open(MonitorPage.SOUND) }, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.setup_siren), fontSize = 10.sp)
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { pages.open(MonitorPage.PHONE_SETUP) }, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.setup_phone), fontSize = 10.sp)
            }
            Button(
                onClick = { pages.open(MonitorPage.CLEAN) },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(containerColor = com.jd.core.ui.StatusRed)
            ) {
                Text(stringResource(R.string.setup_maintenance), fontSize = 10.sp)
            }
        }
    }
}

/** A framed group with a background for the Setup dialog's identities (ISSUE-NOV25.25-O157). */
@Composable
private fun SetupIdentityGroup(content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant, shape)
            .border(1.dp, MaterialTheme.colorScheme.outline, shape)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        content = content
    )
}

/** One identity line with its action button at the end; a long value wraps beside the button. */
@Composable
private fun SetupIdentityRow(
    text: String,
    action: String,
    modifier: Modifier = Modifier,
    actionColor: Color? = null,
    onAction: () -> Unit
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(text, modifier = Modifier.weight(1f))
        Button(
            onClick = onAction,
            colors = if (actionColor != null) ButtonDefaults.buttonColors(containerColor = actionColor)
            else ButtonDefaults.buttonColors(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
        ) {
            Text(action, fontSize = 10.sp)
        }
    }
}

/** An identity being edited in place: the field, then Cancel and Save (Save only while [problem] is null). */
@Composable
private fun SetupEditField(
    state: TextFieldState,
    label: String,
    problem: String?,
    saveLabel: String,
    onCancel: () -> Unit,
    onSave: () -> Unit
) {
    com.jd.core.ui.IdentifierTextField(
        state = state,
        label = label,
        isError = problem != null,
        supportingText = problem,
        modifier = Modifier.fillMaxWidth()
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = onCancel) { Text(stringResource(com.jd.core.ui.R.string.cancel)) }
        Button(onClick = onSave, enabled = problem == null) { Text(saveLabel) }
    }
}

/** A Monitor action that unpairs the tracker, and what its confirmation dialog tells the user before it runs. */
internal enum class UnpairAction(val consequence: Int, val confirmLabel: Int) {
    UNPAIR(consequence = R.string.unpair_text, confirmLabel = R.string.unpair_button),
    FULL_REINITIALIZATION(consequence = R.string.reinit_text, confirmLabel = R.string.reinit_button)
}

/** Asks before [action] unpairs from [trackerId]; only its confirm button runs it (Chapter 127, ISSUE-NOV8.2-O46). */
@Composable
internal fun UnpairConfirmDialog(trackerId: String, action: UnpairAction, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(textResource(R.string.unpair_title, trackerId)) },
        text = { Text(stringResource(action.consequence)) },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = com.jd.core.ui.StatusRed)
            ) {
                Text(stringResource(action.confirmLabel))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(com.jd.core.ui.R.string.cancel))
            }
        }
    )
}
