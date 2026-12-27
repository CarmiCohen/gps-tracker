package com.jd.core.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jd.core.shared.AlertKind
import com.jd.core.shared.AlertSettings
import com.jd.core.shared.TrafficPlan
import com.jd.core.shared.activePlacement
import com.jd.core.shared.lightLimitLabel
import com.jd.core.shared.noiseLimitLabel
import com.jd.core.shared.tamperLimitText
import com.jd.core.shared.tiltLimitLabel
import com.jd.core.shared.vibrationLimitLabel

/**
 * Revived Alarming & Alert Setup Overlays (R747 Locality Authority & R872 Stealth)
 */

/** The Monitor's Alerts & Sensors page; the Sensor shows its part read-only (ISSUE-NOV10.8-O83). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlertManagementOverlay(
    draftAlertSettings: AlertSettings,
    onUpdateAlertSettings: (AlertSettings) -> Unit,
    onClose: () -> Unit,
    /** Opened from the after-drive question: the SEAT PLACEMENT screen at once, and its Back closes both (O163 part 1). */
    startOnPlacements: Boolean = false,
    /** The teach page's answers and taps (ISSUE-DEC1.6-O188); null hides TEACH. */
    teachEvents: List<com.jd.core.shared.EventEntry> = emptyList(),
    onSeatTeach: ((com.jd.core.shared.SeatTeachRequest, (Boolean) -> Unit) -> Unit)? = null,
    /** The teach page's Remove beside each answer (ISSUE-DEC1.6-O188); null hides it. */
    onSeatVerdict: ((com.jd.core.shared.SeatVerdictRequest, (Boolean) -> Unit) -> Unit)? = null,
    /** Opens the ALARM page, where the Siren and Red alert screen boxes are (ISSUE-DEC27.12-O348); null: no link. */
    onOpenAlarmPage: (() -> Unit)? = null
) {
    // The SEAT PLACEMENT screen opens over this page; its Back returns here (ISSUE-NOV26.0-O163).
    var showPlacements by rememberSaveable { mutableStateOf(startOnPlacements) }
    if (showPlacements) {
        SeatPlacementOverlay(
            settings = draftAlertSettings,
            onUpdateAlertSettings = onUpdateAlertSettings,
            onClose = { if (startOnPlacements) onClose() else showPlacements = false },
            teachEvents = teachEvents,
            onSeatTeach = onSeatTeach,
            onSeatVerdict = onSeatVerdict
        )
        return
    }
    val texts = rememberTexts()
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Slate900
    ) {
        Column(
            modifier = Modifier
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            OverlayHeader(title = stringResource(R.string.alerts_title), color = LocalAppColor.current, onClose = onClose)
            // Quick Batch Action Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(R.string.alerts_bulk_controls), color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            onUpdateAlertSettings(
                                draftAlertSettings.copy(
                                    localInternet = true, serverConnection = true, relayConnection = true,
                                    jammerDetection = true, signalLoss = true, gpsStalling = true,
                                    distance = true, power = true, lowBattery = true, batteryHealth = true,
                                    highTemperature = true, longTimeGap = true, tamperAlert = true,
                                    tiltAlert = true, acousticAlert = true, liftAlert = true, lightAlert = true,
                                    sitAlert = true, systemStorageLow = true, tamperSuspicion = true
                                )
                            )
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(stringResource(R.string.alerts_all_on), fontSize = 11.sp)
                    }
                    OutlinedButton(
                        onClick = {
                            onUpdateAlertSettings(
                                draftAlertSettings.copy(
                                    localInternet = false, serverConnection = false, relayConnection = false,
                                    jammerDetection = false, signalLoss = false, gpsStalling = false,
                                    distance = false, power = false, lowBattery = false, batteryHealth = false,
                                    highTemperature = false, longTimeGap = false, tamperAlert = false,
                                    tiltAlert = false, acousticAlert = false, liftAlert = false, lightAlert = false,
                                    sitAlert = false, systemStorageLow = false, tamperSuspicion = false
                                )
                            )
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(stringResource(R.string.alerts_reset_all), fontSize = 11.sp, color = StatusRed)
                    }
                }
            }
            // The Siren and Red alert screen boxes live on the ALARM page; here only a line when one is off (ISSUE-DEC27.12-O348).
            val outputsOff = alarmOutputsOff(draftAlertSettings)
            if (outputsOff.isNotEmpty()) {
                val names = outputsOff.map { stringResource(it) }.joinToString(", ")
                Text(
                    textResource(R.string.alerts_outputs_off, names),
                    color = StatusOrange, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.fillMaxWidth()
                        .let { if (onOpenAlarmPage != null) it.clickable(onClick = onOpenAlarmPage) else it }
                        .padding(vertical = 6.dp)
                )
            }
            Text(
                stringResource(R.string.alerts_rows_note),
                color = Slate500, fontSize = 10.sp, modifier = Modifier.padding(start = 2.dp)
            )
            val settings = draftAlertSettings
            // Section 1: Communication & Link
            AlarmSectionHeading(stringResource(R.string.alerts_heading_link), StatusRed)
            AlarmRow(stringResource(R.string.alerts_local_internet), AlertKind.LOCAL_INTERNET, settings, onUpdateAlertSettings) {
                settings.copy(localInternet = it)
            }
            AlarmRow(stringResource(R.string.alerts_relay_connection), AlertKind.RELAY_CONNECTION, settings, onUpdateAlertSettings) {
                settings.copy(relayConnection = it)
            }
            AlarmRow(stringResource(R.string.alerts_peer_connection), AlertKind.PEER_CONNECTION, settings, onUpdateAlertSettings) {
                settings.copy(serverConnection = it)
            }
            AlarmRow(stringResource(R.string.alerts_signal_loss), AlertKind.SIGNAL_LOSS, settings, onUpdateAlertSettings) {
                settings.copy(signalLoss = it)
            }
            AlarmRow(stringResource(R.string.alerts_jammer), AlertKind.JAMMER, settings, onUpdateAlertSettings) {
                settings.copy(jammerDetection = it)
            }
            // Section 2: Location & Geofence
            AlarmSectionHeading(stringResource(R.string.alerts_heading_location), LocalAppColor.current)
            AlarmRow(stringResource(R.string.alerts_geofence), AlertKind.GEOFENCE, settings, onUpdateAlertSettings) {
                settings.copy(distance = it)
            }
            AlarmToggle(stringResource(R.string.alerts_gps_stall), draftAlertSettings.gpsStalling) {
                onUpdateAlertSettings(draftAlertSettings.copy(gpsStalling = it))
            }
            AlarmToggle(stringResource(R.string.alerts_time_gap), draftAlertSettings.longTimeGap) {
                onUpdateAlertSettings(draftAlertSettings.copy(longTimeGap = it))
            }
            // Section 3: Power & Device Health
            AlarmSectionHeading(stringResource(R.string.alerts_heading_power), BrandGold)
            AlarmRow(stringResource(R.string.alerts_power), AlertKind.POWER, settings, onUpdateAlertSettings) {
                settings.copy(power = it)
            }
            AlarmRow(stringResource(R.string.alerts_low_battery), AlertKind.LOW_BATTERY, settings, onUpdateAlertSettings) {
                settings.copy(lowBattery = it)
            }
            AlarmToggle(stringResource(R.string.alerts_battery_health), draftAlertSettings.batteryHealth) {
                onUpdateAlertSettings(draftAlertSettings.copy(batteryHealth = it))
            }
            AlarmRow(stringResource(R.string.alerts_high_temperature), AlertKind.HIGH_TEMPERATURE, settings, onUpdateAlertSettings) {
                settings.copy(highTemperature = it)
            }
            // Section 4: System Storage & Integrity
            Text(stringResource(R.string.alerts_heading_integrity), color = StatusOrange, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            AlarmToggle(stringResource(R.string.alerts_storage_low), draftAlertSettings.systemStorageLow) {
                onUpdateAlertSettings(draftAlertSettings.copy(systemStorageLow = it))
            }
            // The relay traffic meter's plan, kept by the Sensor (ISSUE-NOV27.1-O166).
            Text(stringResource(R.string.alerts_heading_traffic), color = StatusOrange, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.alerts_traffic_note), color = Slate500, fontSize = 10.sp, modifier = Modifier.padding(start = 2.dp))
            val plan = draftAlertSettings.trafficPlan
            fun commit(changed: TrafficPlan) { if (changed.isValid) onUpdateAlertSettings(draftAlertSettings.copy(trafficPlan = changed)) }
            PlanNumberField(stringResource(R.string.alerts_traffic_limit), plan.limitMb) { commit(plan.copy(limitMb = it)) }
            PlanNumberField(stringResource(R.string.alerts_traffic_reset_day), plan.resetDay) { commit(plan.copy(resetDay = it)) }
            PlanNumberField(stringResource(R.string.alerts_traffic_warning), plan.warnPercent) { commit(plan.copy(warnPercent = it)) }
            PlanNumberField(stringResource(R.string.alerts_traffic_alarm), plan.alarmPercent) { commit(plan.copy(alarmPercent = it)) }
            // Section 5: the combined evidence of the Sensor's detections (ISSUE-NOV25.9-O140)
            AlarmSectionHeading(stringResource(R.string.alerts_heading_tamper_suspicion), StatusRed)
            AlarmRow(stringResource(R.string.alerts_tamper_suspected), AlertKind.TAMPER_SUSPICION, settings, onUpdateAlertSettings) {
                settings.copy(tamperSuspicion = it)
            }
            if (draftAlertSettings.tamperSuspicion) {
                SensitivitySlider(
                    label = stringResource(R.string.alerts_tamper_threshold),
                    value = draftAlertSettings.tamperSensitivity,
                    limitLabel = { tamperLimitText(it).display(texts) },
                    onValueCommitted = { onUpdateAlertSettings(draftAlertSettings.copy(tamperSensitivity = it)) }
                )
            }
            Text(stringResource(R.string.alerts_tamper_note), color = Slate500, fontSize = 10.sp, modifier = Modifier.padding(start = 2.dp))
            // Section 6: Sentinel Hardware Sensors; the limits apply also to a silent sensor (ISSUE-NOV25.9-O140).
            AlarmSectionHeading(stringResource(R.string.alerts_heading_sensors), StatusGreen)
            Text(
                stringResource(R.string.alerts_sensors_note),
                color = Slate500, fontSize = 10.sp, modifier = Modifier.padding(start = 2.dp)
            )
            // First: the most important Sensor alarm (ISSUE-NOV25.22-O150).
            AlarmRow(stringResource(R.string.alerts_sit), AlertKind.SIT, settings, onUpdateAlertSettings) {
                settings.copy(sitAlert = it)
            }
            Text(
                textResource(R.string.placement_link, draftAlertSettings.activePlacement().label),
                color = BrandGold, fontSize = 13.sp,
                modifier = Modifier.fillMaxWidth().clickable { showPlacements = true }.padding(start = 12.dp, top = 4.dp, bottom = 10.dp)
            )
            AlarmRow(stringResource(R.string.alerts_vibration), AlertKind.VIBRATION, settings, onUpdateAlertSettings) {
                settings.copy(tamperAlert = it)
            }
            SensitivitySlider(
                label = stringResource(R.string.alerts_vibration_threshold),
                value = draftAlertSettings.vibrationSensitivity,
                limitLabel = ::vibrationLimitLabel,
                onValueCommitted = { onUpdateAlertSettings(draftAlertSettings.copy(vibrationSensitivity = it)) }
            )
            AlarmRow(stringResource(R.string.alerts_tilt), AlertKind.TILT, settings, onUpdateAlertSettings) {
                settings.copy(tiltAlert = it)
            }
            SensitivitySlider(
                label = stringResource(R.string.alerts_tilt_threshold),
                value = draftAlertSettings.tiltSensitivity,
                limitLabel = ::tiltLimitLabel,
                onValueCommitted = { onUpdateAlertSettings(draftAlertSettings.copy(tiltSensitivity = it)) }
            )

            MicrophoneSettings(draftAlertSettings, onUpdateAlertSettings)
            AlarmRow(stringResource(R.string.alerts_light), AlertKind.LIGHT, settings, onUpdateAlertSettings) {
                settings.copy(lightAlert = it)
            }
            SensitivitySlider(
                label = stringResource(R.string.alerts_light_threshold),
                value = draftAlertSettings.lightSensitivity,
                limitLabel = ::lightLimitLabel,
                onValueCommitted = { onUpdateAlertSettings(draftAlertSettings.copy(lightSensitivity = it)) }
            )
            AlarmRow(stringResource(R.string.alerts_lift), AlertKind.LIFT, settings, onUpdateAlertSettings) {
                settings.copy(liftAlert = it)
            }

            Spacer(Modifier.height(32.dp))
        }
    }
}

/** The ALARM page's outputs that are off, as their labels, for the Alerts page's line (ISSUE-DEC27.12-O348). */
fun alarmOutputsOff(settings: AlertSettings): List<Int> = buildList {
    if (settings.globalMute) add(R.string.alerts_siren)
    if (!settings.alertScreen) add(R.string.alerts_red_alert_screen)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlarmSoundOverlay(
    draftAlertSettings: AlertSettings,
    isSirenPlaying: Boolean,
    onUpdateAlertSettings: (AlertSettings) -> Unit,
    onUpdateAlarmVolume: (Float) -> Unit,
    onTestSiren: () -> Unit,
    onClose: () -> Unit
) {
    // The stored siren types; their labels come from resources.
    val sirenOptions = listOf("Siren", "Chimes", "Pulse")
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Slate900
    ) {
        Column(
            modifier = Modifier
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            OverlayHeader(title = stringResource(R.string.sound_title), color = StatusOrange, onClose = onClose)
            // How an alarm reaches the user: siren and pop-up apart, either may be off while every alarm is still raised
            // (ISSUE-DEC6.1-O204); here beside the siren's other settings (ISSUE-DEC27.12-O348).
            Text(stringResource(R.string.alerts_master_controls), color = BrandGold, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            AlarmToggle(stringResource(R.string.alerts_siren), !draftAlertSettings.globalMute) {
                onUpdateAlertSettings(draftAlertSettings.copy(globalMute = !it))
            }
            AlarmToggle(stringResource(R.string.alerts_red_alert_screen), draftAlertSettings.alertScreen) {
                onUpdateAlertSettings(draftAlertSettings.copy(alertScreen = it))
            }
            Text(
                stringResource(R.string.alerts_master_note),
                color = Slate500, fontSize = 10.sp, modifier = Modifier.padding(start = 2.dp)
            )
            // Test Siren Audio Section
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(stringResource(R.string.sound_test_output), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Button(
                    onClick = onTestSiren,
                    colors = ButtonDefaults.buttonColors(containerColor = if (isSirenPlaying) StatusRed else StatusGreen)
                ) {
                    Text(stringResource(if (isSirenPlaying) R.string.sound_stop_test else R.string.sound_test))
                }
            }
            // Siren Type Choice Chips
            Text(stringResource(R.string.sound_heading_type), color = BrandGold, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                sirenOptions.forEach { type ->
                    FilterChip(
                        selected = draftAlertSettings.sirenType == type,
                        onClick = { onUpdateAlertSettings(draftAlertSettings.copy(sirenType = type)) },
                        label = { Text(stringResource(sirenTypeLabel(type))) }
                    )
                }
            }
            // Audio Behaviors
            Text(stringResource(R.string.sound_heading_behaviors), color = LocalAppColor.current, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            AlarmToggle(stringResource(R.string.sound_vibration), draftAlertSettings.vibrationEnabled) {
                onUpdateAlertSettings(draftAlertSettings.copy(vibrationEnabled = it))
            }
            AlarmToggle(stringResource(R.string.sound_override_silence), draftAlertSettings.overrideSilence) {
                onUpdateAlertSettings(draftAlertSettings.copy(overrideSilence = it))
            }
            AlarmToggle(stringResource(R.string.sound_max_volume), draftAlertSettings.useMaxVolume) {
                onUpdateAlertSettings(draftAlertSettings.copy(overrideSilence = true, useMaxVolume = it))
            }
            // Volume Mode & Custom Slider
            Text(stringResource(R.string.sound_heading_volume_mode), color = LocalAppColor.current, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                FilterChip(
                    selected = !draftAlertSettings.useCustomVolume,
                    onClick = { onUpdateAlertSettings(draftAlertSettings.copy(useCustomVolume = false)) },
                    // One-word labels: two words were cut on a large font (ISSUE-NOV25.11-O141); the heading names the volume.
                    label = { Text(stringResource(R.string.sound_volume_system), maxLines = 1, softWrap = false) }
                )
                FilterChip(
                    selected = draftAlertSettings.useCustomVolume,
                    onClick = { onUpdateAlertSettings(draftAlertSettings.copy(useCustomVolume = true)) },
                    label = { Text(stringResource(R.string.sound_volume_custom), maxLines = 1, softWrap = false) }
                )
            }

            if (draftAlertSettings.useCustomVolume) {
                Text(stringResource(R.string.sound_heading_custom_volume), color = StatusRed, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Slider(
                    value = draftAlertSettings.alarmVolume,
                    onValueChange = onUpdateAlarmVolume,
                    valueRange = 0f..1f,
                    modifier = Modifier.padding(horizontal = 8.dp),
                    colors = SliderDefaults.colors(thumbColor = StatusRed, activeTrackColor = StatusRed)
                )
                Text(
                    stringResource(
                        R.string.sound_volume_value, (draftAlertSettings.alarmVolume * 100).toInt(),
                        if (draftAlertSettings.useMaxVolume) stringResource(R.string.sound_max_overridden) else ""
                    ),
                    color = Slate500, fontSize = 11.sp
                )
            } else {
                Text(stringResource(R.string.sound_system_volume_note), color = Slate500, fontSize = 11.sp)
            }


            Spacer(Modifier.height(32.dp))
        }
    }
}

/** A section's title with the Siren and Vibrate columns of its [AlarmRow]s (ISSUE-DEC23.9-O278). */
@Composable
private fun AlarmSectionHeading(title: String, color: Color) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
        Text(title, color = color, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        AlarmColumnTitle(stringResource(R.string.alerts_column_siren))
        AlarmColumnTitle(stringResource(R.string.alerts_column_vibrate))
    }
}

@Composable
private fun AlarmColumnTitle(text: String) {
    Text(
        text, color = Slate500, fontSize = 10.sp, maxLines = 1, softWrap = false,
        textAlign = TextAlign.Center, modifier = Modifier.width(ALARM_COLUMN_WIDTH)
    )
}

private val ALARM_COLUMN_WIDTH = 48.dp

/**
 * One alarm: its switch as a checkbox, and its own Siren and Vibrate boxes (ISSUE-DEC23.9-O278); those are greyed while
 * the alarm cannot sound: its box cleared, the master Siren off, or [enabled] false; Vibrate also without haptic vibration.
 */
@Composable
internal fun AlarmRow(
    label: String,
    kind: AlertKind,
    settings: AlertSettings,
    onUpdateAlertSettings: (AlertSettings) -> Unit,
    enabled: Boolean = true,
    switched: (Boolean) -> AlertSettings
) {
    val style = settings.styleOf(kind)
    val canSound = enabled && settings.isOn(kind) && !settings.globalMute
    AlarmToggle(label, settings.isOn(kind), enabled = enabled, onCheckedChange = { onUpdateAlertSettings(switched(it)) }, trailing = {
        AlarmColumnBox(
            checked = style.sound, enabled = canSound, tag = "alarm_siren_${kind.name}",
            onCheckedChange = { onUpdateAlertSettings(settings.withStyle(kind, style.copy(sound = it))) }
        )
        AlarmColumnBox(
            checked = style.vibrate, enabled = canSound && settings.vibrationEnabled, tag = "alarm_vibrate_${kind.name}",
            onCheckedChange = { onUpdateAlertSettings(settings.withStyle(kind, style.copy(vibrate = it))) }
        )
    })
}

@Composable
private fun AlarmColumnBox(checked: Boolean, enabled: Boolean, tag: String, onCheckedChange: (Boolean) -> Unit) {
    Box(modifier = Modifier.width(ALARM_COLUMN_WIDTH), contentAlignment = Alignment.Center) {
        Checkbox(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            modifier = Modifier.testTag(tag),
            colors = alarmCheckboxColors()
        )
    }
}

@Composable
private fun alarmCheckboxColors() =
    CheckboxDefaults.colors(checkedColor = StatusGreen, checkmarkColor = Color.Black, uncheckedColor = Slate500)

/** A whole-number setting; [onCommit] gets each number typed, and saves only a valid plan. */
@Composable
private fun PlanNumberField(label: String, value: Int, onCommit: (Int) -> Unit) {
    var text by remember(value) { mutableStateOf(value.toString()) }
    OutlinedTextField(
        value = text,
        onValueChange = { typed ->
            text = typed.filter(Char::isDigit).take(7)
            text.toIntOrNull()?.let(onCommit)
        },
        label = { Text(label, fontSize = 11.sp) },
        singleLine = true,
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, bottom = 4.dp)
    )
}

/**
 * The microphone has its own choice, for privacy; Android opens it after a restart only after a tap.
 * Without the microphone the Sensor cannot hear noise, so the noise alert is greyed and keeps its value (ISSUE-DEC23.6-O273).
 */
@Composable
internal fun MicrophoneSettings(draftAlertSettings: AlertSettings, onUpdateAlertSettings: (AlertSettings) -> Unit) {
    AlarmToggle(stringResource(R.string.alerts_use_microphone), draftAlertSettings.useMicrophone) {
        onUpdateAlertSettings(draftAlertSettings.copy(useMicrophone = it))
    }
    AlarmRow(
        stringResource(R.string.alerts_noise), AlertKind.NOISE, draftAlertSettings, onUpdateAlertSettings,
        enabled = draftAlertSettings.useMicrophone
    ) { draftAlertSettings.copy(acousticAlert = it) }
    if (draftAlertSettings.useMicrophone) {
        SensitivitySlider(
            label = stringResource(R.string.alerts_noise_threshold),
            value = draftAlertSettings.noiseSensitivity,
            limitLabel = ::noiseLimitLabel,
            onValueCommitted = { onUpdateAlertSettings(draftAlertSettings.copy(noiseSensitivity = it)) }
        )
    }
}

/** An on/off setting as a checkbox before its label, the whole row tappable (ISSUE-DEC23.9-O278); [trailing] after it. */
@Composable
fun AlarmToggle(
    label: String,
    checked: Boolean,
    enabled: Boolean = true,
    trailing: @Composable RowScope.() -> Unit = {},
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = onCheckedChange),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(checked = checked, onCheckedChange = null, enabled = enabled, modifier = Modifier.padding(12.dp), colors = alarmCheckboxColors())
            Text(text = label, color = if (enabled) Color.White else Slate500, fontSize = 13.sp, modifier = Modifier.padding(vertical = 4.dp))
        }
        trailing()
    }
}

/**
 * Shows the limit the Sensor applies, not a percentage, and names both ends (ISSUE-NOV9.4-O67). The end labels sit in
 * a Row, which follows the layout direction like the Slider, so on a right-to-left phone they mirror together with it.
 * While dragging, the position lives only in this composable (the label follows it); [onValueCommitted] runs once,
 * when the finger lifts, so a drag saves the settings and moves the Sensor's limit once (ISSUE-NOV9.4-O68).
 */
@Composable
fun SensitivitySlider(
    label: String,
    value: Float,
    limitLabel: (Float) -> String,
    onValueCommitted: (Float) -> Unit
) {
    var position by remember(value) { mutableFloatStateOf(value) }
    Column(modifier = Modifier.fillMaxWidth().padding(start = 12.dp, bottom = 8.dp)) {
        Text(text = textResource(R.string.slider_alert_above, label, limitLabel(position)), color = Slate500, fontSize = 11.sp)
        Slider(
            value = position,
            onValueChange = { position = it },
            onValueChangeFinished = { if (position != value) onValueCommitted(position) },
            valueRange = 0.1f..1.0f,
            modifier = Modifier.fillMaxWidth(),
            colors = SliderDefaults.colors(thumbColor = LocalAppColor.current, activeTrackColor = LocalAppColor.current)
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(stringResource(R.string.slider_less_sensitive), color = Slate500, fontSize = 10.sp)
            Text(stringResource(R.string.slider_more_sensitive), color = Slate500, fontSize = 10.sp)
        }
    }
}

/** The label of a stored siren type (ISSUE-NOV25.22-O152). */
fun sirenTypeLabel(type: String): Int = when (type) {
    "Chimes" -> R.string.sound_type_chimes
    "Pulse" -> R.string.sound_type_pulse
    else -> R.string.sound_type_siren
}
