package com.jd.core.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jd.core.shared.AlarmStyle
import com.jd.core.shared.AlertSettings
import com.jd.core.shared.TrafficPlan
import com.jd.core.shared.lightLimitLabel
import com.jd.core.shared.noiseLimitLabel
import com.jd.core.shared.tamperLimitLabel
import com.jd.core.shared.tiltLimitLabel
import com.jd.core.shared.vibrationLimitLabel

/**
 * Revived Alarming & Alert Setup Overlays (R747 Locality Authority & R872 Stealth)
 */

/**
 * Under the Sensor's switches on the Monitor: they and the sliders are sent to the Sensor (ISSUE-NOV10.8-O83); every
 * sensor is always used (ISSUE-NOV25.9-O140), and a switched-off one is inhibited here (ISSUE-DEC6.1-O205).
 */
const val SENSOR_SETTINGS_SENT_NOTE =
    "Sent to the Sensor: every sensor is always used; a switched-off one raises no alarm here (only an Events line) but counts for Tamper Suspected. The sliders set the limits."

/** Under the relay traffic meter's heading (ISSUE-NOV27.1-O166). */
const val TRAFFIC_PLAN_NOTE =
    "Sent to the Sensor, which keeps the month: a WARNING event and an ALARM event when the relay's traffic reaches these shares of the host's monthly limit."

/** Under the Siren and Red alert screen boxes (ISSUE-DEC6.1-O204, O205). */
const val MASTER_CONTROLS_NOTE =
    "Siren: the siren sounds for alarms. Red alert screen: alarms pop up full-screen; otherwise only the notification shows them. A switch below turned off inhibits its alarm: no siren, no red alert, only an Events line."

/** Under the Tamper Suspected switch (ISSUE-NOV25.9-O140). */
const val TAMPER_SCORE_NOTE =
    "Within 3 min each sensor kind scores 1 point, repeated alerts 1, the Sensor going offline right after them 2. One siren per incident, again only when it grows."

/** The Monitor's Alerts & Sensors page; the Sensor shows its part read-only (ISSUE-NOV10.8-O83). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlertManagementOverlay(
    draftAlertSettings: AlertSettings,
    onUpdateAlertSettings: (AlertSettings) -> Unit,
    onClose: () -> Unit,
    /** The Sensor's learned sit examples and the requests about them (ISSUE-NOV26.0-O163 part 2). */
    sitExamples: com.jd.core.shared.SitExampleReport? = null,
    onSitLearn: (com.jd.core.shared.SitLearnRequest) -> Unit = {},
    /** Opened from the after-drive question: the SEAT PLACEMENT screen at once, and its Back closes both (O163 part 1). */
    startOnPlacements: Boolean = false,
    /** The teach page's answers and taps (ISSUE-DEC1.6-O188); null hides TEACH. */
    teachEvents: List<com.jd.core.shared.EventEntry> = emptyList(),
    onSeatTeach: ((com.jd.core.shared.SeatTeachRequest, (Boolean) -> Unit) -> Unit)? = null,
    /** The teach page's Remove beside each answer (ISSUE-DEC1.6-O188); null hides it. */
    onSeatVerdict: ((com.jd.core.shared.SeatVerdictRequest, (Boolean) -> Unit) -> Unit)? = null
) {
    // The SEAT PLACEMENT screen opens over this page; its Back returns here (ISSUE-NOV26.0-O163).
    var showPlacements by rememberSaveable { mutableStateOf(startOnPlacements) }
    if (showPlacements) {
        SeatPlacementOverlay(
            settings = draftAlertSettings,
            onUpdateAlertSettings = onUpdateAlertSettings,
            onClose = { if (startOnPlacements) onClose() else showPlacements = false },
            sitExamples = sitExamples,
            onSitLearn = onSitLearn,
            teachEvents = teachEvents,
            onSeatTeach = onSeatTeach,
            onSeatVerdict = onSeatVerdict
        )
        return
    }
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
            OverlayHeader(title = "ALERTS & SENSORS SETUP", color = MonitorBrown, onClose = onClose)
            // Quick Batch Action Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("BULK CONTROLS", color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp)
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
                        Text("ALL ON", fontSize = 11.sp)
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
                        Text("RESET ALL", fontSize = 11.sp, color = StatusRed)
                    }
                }
            }
            // Siren and pop-up apart: either may be off while every alarm is still raised (ISSUE-DEC6.1-O204).
            Text("MASTER CONTROLS", color = BrandGold, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            AlarmCheckbox("Siren", !draftAlertSettings.globalMute) {
                onUpdateAlertSettings(draftAlertSettings.copy(globalMute = !it))
            }
            AlarmCheckbox("Red alert screen", draftAlertSettings.alertScreen) {
                onUpdateAlertSettings(draftAlertSettings.copy(alertScreen = it))
            }
            Text(
                MASTER_CONTROLS_NOTE,
                color = Slate500, fontSize = 10.sp, modifier = Modifier.padding(start = 2.dp)
            )
            // Section 1: Communication & Link
            Text("COMMUNICATION & LINK ALARMS", color = StatusRed, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            AlarmToggle("Local Internet Offline", draftAlertSettings.localInternet) {
                onUpdateAlertSettings(draftAlertSettings.copy(localInternet = it))
            }
            AlarmToggle("Relay Server Disconnected", draftAlertSettings.relayConnection) {
                onUpdateAlertSettings(draftAlertSettings.copy(relayConnection = it))
            }
            AlarmToggle("Peer Connection Offline", draftAlertSettings.serverConnection) {
                onUpdateAlertSettings(draftAlertSettings.copy(serverConnection = it))
            }
            AlarmToggle("GNSS Signal Loss", draftAlertSettings.signalLoss) {
                onUpdateAlertSettings(draftAlertSettings.copy(signalLoss = it))
            }
            AlarmToggle("Jammer / GPS Jump Detection", draftAlertSettings.jammerDetection) {
                onUpdateAlertSettings(draftAlertSettings.copy(jammerDetection = it))
            }
            // Section 2: Location & Geofence
            Text("LOCATION & GEOFENCE ALARMS", color = MonitorBrown, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            AlarmToggle("Geofence Boundary Breach", draftAlertSettings.distance) {
                onUpdateAlertSettings(draftAlertSettings.copy(distance = it))
            }
            AlarmToggle("GPS Telemetry Stall", draftAlertSettings.gpsStalling) {
                onUpdateAlertSettings(draftAlertSettings.copy(gpsStalling = it))
            }
            AlarmToggle("Long Telemetry Time Gap", draftAlertSettings.longTimeGap) {
                onUpdateAlertSettings(draftAlertSettings.copy(longTimeGap = it))
            }
            // Section 3: Power & Device Health
            Text("POWER & DEVICE HEALTH ALARMS", color = BrandGold, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            AlarmToggle("Power Disconnected / Unplugged", draftAlertSettings.power) {
                onUpdateAlertSettings(draftAlertSettings.copy(power = it))
            }
            AlarmToggle("Low Battery Level (<20%)", draftAlertSettings.lowBattery) {
                onUpdateAlertSettings(draftAlertSettings.copy(lowBattery = it))
            }
            AlarmToggle("Steep Battery Discharge", draftAlertSettings.batteryHealth) {
                onUpdateAlertSettings(draftAlertSettings.copy(batteryHealth = it))
            }
            AlarmToggle("High Device Temperature (>46°C)", draftAlertSettings.highTemperature) {
                onUpdateAlertSettings(draftAlertSettings.copy(highTemperature = it))
            }
            // Section 4: System Storage & Integrity
            Text("SYSTEM INTEGRITY ALARMS", color = StatusOrange, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            AlarmToggle("System Storage Space Low", draftAlertSettings.systemStorageLow) {
                onUpdateAlertSettings(draftAlertSettings.copy(systemStorageLow = it))
            }
            // The relay traffic meter's plan, kept by the Sensor (ISSUE-NOV27.1-O166).
            Text("RELAY TRAFFIC METER", color = StatusOrange, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text(TRAFFIC_PLAN_NOTE, color = Slate500, fontSize = 10.sp, modifier = Modifier.padding(start = 2.dp))
            val plan = draftAlertSettings.trafficPlan
            fun commit(changed: TrafficPlan) { if (changed.isValid) onUpdateAlertSettings(draftAlertSettings.copy(trafficPlan = changed)) }
            PlanNumberField("Monthly limit (MB)", plan.limitMb) { commit(plan.copy(limitMb = it)) }
            PlanNumberField("Month starts on day", plan.resetDay) { commit(plan.copy(resetDay = it)) }
            PlanNumberField("Warning at (%)", plan.warnPercent) { commit(plan.copy(warnPercent = it)) }
            PlanNumberField("Alarm at (%)", plan.alarmPercent) { commit(plan.copy(alarmPercent = it)) }
            // Section 5: the combined evidence of the Sensor's detections (ISSUE-NOV25.9-O140)
            Text("TAMPER SUSPICION", color = StatusRed, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            AlarmToggle("Tamper Suspected (combined evidence)", draftAlertSettings.tamperSuspicion) {
                onUpdateAlertSettings(draftAlertSettings.copy(tamperSuspicion = it))
            }
            if (draftAlertSettings.tamperSuspicion) {
                SensitivitySlider(
                    label = "Tamper Score Threshold",
                    value = draftAlertSettings.tamperSensitivity,
                    limitLabel = ::tamperLimitLabel,
                    onValueCommitted = { onUpdateAlertSettings(draftAlertSettings.copy(tamperSensitivity = it)) }
                )
            }
            Text(TAMPER_SCORE_NOTE, color = Slate500, fontSize = 10.sp, modifier = Modifier.padding(start = 2.dp))
            // Section 6: Sentinel Hardware Sensors; the limits apply also to a silent sensor (ISSUE-NOV25.9-O140).
            Text("SENTINEL HARDWARE MOTION SENSORS", color = StatusGreen, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text(
                SENSOR_SETTINGS_SENT_NOTE,
                color = Slate500, fontSize = 10.sp, modifier = Modifier.padding(start = 2.dp)
            )
            // First: the most important Sensor alarm (ISSUE-NOV25.22-O150).
            AlarmToggle("Sit / Seat Occupied Sensor", draftAlertSettings.sitAlert) {
                onUpdateAlertSettings(draftAlertSettings.copy(sitAlert = it))
            }
            Text(
                placementLinkText(draftAlertSettings),
                color = BrandGold, fontSize = 13.sp,
                modifier = Modifier.fillMaxWidth().clickable { showPlacements = true }.padding(start = 12.dp, top = 4.dp, bottom = 10.dp)
            )
            AlarmToggle("Tamper / Vibration Sensor", draftAlertSettings.tamperAlert) {
                onUpdateAlertSettings(draftAlertSettings.copy(tamperAlert = it))
            }
            SensitivitySlider(
                label = "Vibration Sensitivity Threshold",
                value = draftAlertSettings.vibrationSensitivity,
                limitLabel = ::vibrationLimitLabel,
                onValueCommitted = { onUpdateAlertSettings(draftAlertSettings.copy(vibrationSensitivity = it)) }
            )
            AlarmToggle("Tilt Angle Detection Sensor", draftAlertSettings.tiltAlert) {
                onUpdateAlertSettings(draftAlertSettings.copy(tiltAlert = it))
            }
            SensitivitySlider(
                label = "Tilt Sensitivity Threshold",
                value = draftAlertSettings.tiltSensitivity,
                limitLabel = ::tiltLimitLabel,
                onValueCommitted = { onUpdateAlertSettings(draftAlertSettings.copy(tiltSensitivity = it)) }
            )

            // The microphone has its own choice, for privacy; Android opens it after a restart only after a tap.
            AlarmToggle("Use Microphone (Noise Detection)", draftAlertSettings.useMicrophone) {
                onUpdateAlertSettings(draftAlertSettings.copy(useMicrophone = it))
            }
            AlarmToggle("Acoustic / Microphone Noise Sensor", draftAlertSettings.acousticAlert) {
                onUpdateAlertSettings(draftAlertSettings.copy(acousticAlert = it))
            }
            if (draftAlertSettings.useMicrophone) {
                SensitivitySlider(
                    label = "Noise Sensitivity Threshold",
                    value = draftAlertSettings.noiseSensitivity,
                    limitLabel = ::noiseLimitLabel,
                    onValueCommitted = { onUpdateAlertSettings(draftAlertSettings.copy(noiseSensitivity = it)) }
                )
            }
            AlarmToggle("Ambient Light Sensor", draftAlertSettings.lightAlert) {
                onUpdateAlertSettings(draftAlertSettings.copy(lightAlert = it))
            }
            SensitivitySlider(
                label = "Light Sensitivity Threshold",
                value = draftAlertSettings.lightSensitivity,
                limitLabel = ::lightLimitLabel,
                onValueCommitted = { onUpdateAlertSettings(draftAlertSettings.copy(lightSensitivity = it)) }
            )
            AlarmToggle("Lift / Height Change Sensor", draftAlertSettings.liftAlert) {
                onUpdateAlertSettings(draftAlertSettings.copy(liftAlert = it))
            }

            Spacer(Modifier.height(32.dp))
        }
    }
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
            OverlayHeader(title = "SIREN & AUDIO SETUP", color = StatusOrange, onClose = onClose)
            // Test Siren Audio Section
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Test Audio Output", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Button(
                    onClick = onTestSiren,
                    colors = ButtonDefaults.buttonColors(containerColor = if (isSirenPlaying) StatusRed else StatusGreen)
                ) {
                    Text(if (isSirenPlaying) "STOP SIREN TEST" else "TEST SIREN AUDIO")
                }
            }
            // Siren Type Choice Chips
            Text("SIREN SOUND WAVE TYPE", color = BrandGold, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                sirenOptions.forEach { type ->
                    FilterChip(
                        selected = draftAlertSettings.sirenType == type,
                        onClick = { onUpdateAlertSettings(draftAlertSettings.copy(sirenType = type)) },
                        label = { Text(type) }
                    )
                }
            }
            // Audio Behaviors
            Text("AUDIO & SIREN BEHAVIORS", color = MonitorBrown, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            AlarmToggle("Enable Device Haptic Vibration", draftAlertSettings.vibrationEnabled) {
                onUpdateAlertSettings(draftAlertSettings.copy(vibrationEnabled = it))
            }
            AlarmToggle("Override System Do Not Disturb / Silent Mode", draftAlertSettings.overrideSilence) {
                onUpdateAlertSettings(draftAlertSettings.copy(overrideSilence = it))
            }
            AlarmToggle("Force Maximum Hardware Audio Volume", draftAlertSettings.useMaxVolume) {
                onUpdateAlertSettings(draftAlertSettings.copy(overrideSilence = true, useMaxVolume = it))
            }
            // Volume Mode & Custom Slider
            Text("VOLUME CONTROL MODE", color = MonitorBrown, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                FilterChip(
                    selected = !draftAlertSettings.useCustomVolume,
                    onClick = { onUpdateAlertSettings(draftAlertSettings.copy(useCustomVolume = false)) },
                    // One-word labels: "System Stream" plus "Custom Volume" still cut "Custom Volume" on the
                    // S21FE's large font (ISSUE-NOV25.11-O141, Nov25.15); the heading names the volume.
                    label = { Text("System", maxLines = 1, softWrap = false) }
                )
                FilterChip(
                    selected = draftAlertSettings.useCustomVolume,
                    onClick = { onUpdateAlertSettings(draftAlertSettings.copy(useCustomVolume = true)) },
                    label = { Text("Custom", maxLines = 1, softWrap = false) }
                )
            }

            if (draftAlertSettings.useCustomVolume) {
                Text("CUSTOM SIREN VOLUME", color = StatusRed, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Slider(
                    value = draftAlertSettings.alarmVolume,
                    onValueChange = onUpdateAlarmVolume,
                    valueRange = 0f..1f,
                    modifier = Modifier.padding(horizontal = 8.dp),
                    colors = SliderDefaults.colors(thumbColor = StatusRed, activeTrackColor = StatusRed)
                )
                Text(
                    "Volume: ${(draftAlertSettings.alarmVolume * 100).toInt()}% ${if (draftAlertSettings.useMaxVolume) "(Max Overridden)" else ""}",
                    color = Slate500, fontSize = 11.sp
                )
            } else {
                Text("Using system alarm stream volume levels.", color = Slate500, fontSize = 11.sp)
            }

            // One style per alarm group (ISSUE-NOV22.10-O138)
            AlarmStyleSection("STATE ALARMS", "Connection, power, battery, temperature, GPS", draftAlertSettings.stateStyle) {
                onUpdateAlertSettings(draftAlertSettings.copy(stateStyle = it))
            }
            AlarmStyleSection("EVENT ALARMS", "Sit, motion, noise, light, GPS jump, geofence", draftAlertSettings.eventStyle) {
                onUpdateAlertSettings(draftAlertSettings.copy(eventStyle = it))
            }

            Spacer(Modifier.height(32.dp))
        }
    }
}

/** One alarm group's style: sound, vibration and its share of the siren volume (ISSUE-NOV22.10-O138). */
@Composable
private fun AlarmStyleSection(title: String, members: String, style: AlarmStyle, onChange: (AlarmStyle) -> Unit) {
    Text(title, color = MonitorBrown, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    Text(members, color = Slate500, fontSize = 11.sp)
    AlarmToggle("Sound", style.sound) { onChange(style.copy(sound = it)) }
    AlarmToggle("Vibration", style.vibrate) { onChange(style.copy(vibrate = it)) }
    if (style.sound) {
        Slider(
            value = style.volume,
            onValueChange = { onChange(style.copy(volume = it)) },
            valueRange = 0.1f..1f,
            modifier = Modifier.padding(horizontal = 8.dp),
            colors = SliderDefaults.colors(thumbColor = StatusOrange, activeTrackColor = StatusOrange)
        )
        Text("Share of the siren volume: ${(style.volume * 100).toInt()}%", color = Slate500, fontSize = 11.sp)
    }
}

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

/** A master control as a checkbox, set apart from the per-alarm switches (ISSUE-DEC6.1-O204). */
@Composable
fun AlarmCheckbox(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = CheckboxDefaults.colors(checkedColor = StatusGreen, checkmarkColor = Color.Black, uncheckedColor = Slate500)
        )
        Text(text = label, color = Color.White, fontSize = 13.sp)
    }
}

@Composable
fun AlarmToggle(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, color = Color.White, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = StatusGreen, checkedTrackColor = MonitorBrown)
        )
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
        Text(text = "$label: alert above ${limitLabel(position)}", color = Slate500, fontSize = 11.sp)
        Slider(
            value = position,
            onValueChange = { position = it },
            onValueChangeFinished = { if (position != value) onValueCommitted(position) },
            valueRange = 0.1f..1.0f,
            modifier = Modifier.fillMaxWidth(),
            colors = SliderDefaults.colors(thumbColor = MonitorBrown, activeTrackColor = MonitorBrown)
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(SENSITIVITY_LESS_END, color = Slate500, fontSize = 10.sp)
            Text(SENSITIVITY_MORE_END, color = Slate500, fontSize = 10.sp)
        }
    }
}

/** The start of a sensitivity slider (left, or right on a right-to-left phone): the highest limit. */
const val SENSITIVITY_LESS_END = "Less sensitive"

/** The end of a sensitivity slider: the lowest limit. */
const val SENSITIVITY_MORE_END = "More sensitive"
