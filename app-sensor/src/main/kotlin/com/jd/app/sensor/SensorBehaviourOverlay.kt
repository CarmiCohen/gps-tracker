package com.jd.app.sensor

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jd.core.shared.SensorBehaviour
import com.jd.core.shared.UserText
import com.jd.core.shared.UserTextKey
import com.jd.core.shared.userText
import com.jd.core.shared.lightLimitLabel
import com.jd.core.shared.noiseLimitLabel
import com.jd.core.shared.tiltLimitLabel
import com.jd.core.shared.vibrationLimitLabel
import com.jd.core.ui.BrandGold
import com.jd.core.ui.OverlayHeader
import com.jd.core.ui.Slate500
import com.jd.core.ui.Slate900
import com.jd.core.ui.StatusGreen

/** The line under the Sensor's read-only detection page (ISSUE-NOV10.8-O83). */
const val SENSOR_BEHAVIOUR_SET_ON_MONITOR_NOTE = "Set on the Monitor (Alerts & Sensors Setup) and received by relay."

/** Shown until the first message from the Monitor: the Sensor still uses its own earlier limits, or the defaults. */
const val SENSOR_BEHAVIOUR_NOT_RECEIVED_NOTE = "Not received from the Monitor yet: the Sensor uses its earlier limits."

/**
 * One line of the read-only page, for example `Tilt: Alarm, alert above 15°` or `Tilt: Inhibited, alert above 15°`:
 * every kind is detected (ISSUE-NOV25.9-O140), and the Monitor's switch raises its alarm or inhibits it (ISSUE-DEC6.1-O205).
 */
fun sensorBehaviourLines(behaviour: SensorBehaviour): List<String> = sensorBehaviourTexts(behaviour).map { it.message() }

/** [sensorBehaviourLines] by key, for the event the Monitors show in their language (ISSUE-NOV25.22-O152). */
fun sensorBehaviourTexts(behaviour: SensorBehaviour): List<UserText> = listOf(
    // ISSUE-NOV25.22-O150; the placement chosen on the Monitor (ISSUE-NOV26.0-O163).
    userText(UserTextKey.BEHAVIOUR_SIT, sirenText(behaviour.sitAlert), behaviour.placement.labelArg),
    behaviourLine(UserTextKey.BEHAVIOUR_VIBRATION, behaviour.vibrationAlert, vibrationLimitLabel(behaviour.vibrationSensitivity)),
    behaviourLine(UserTextKey.BEHAVIOUR_TILT, behaviour.tiltAlert, tiltLimitLabel(behaviour.tiltSensitivity)),
    if (behaviour.useMicrophone) {
        behaviourLine(UserTextKey.BEHAVIOUR_NOISE, behaviour.noiseAlert, userText(UserTextKey.BEHAVIOUR_OVER_BACKGROUND, noiseLimitLabel(behaviour.noiseSensitivity)))
    } else UserText(UserTextKey.BEHAVIOUR_NO_MICROPHONE),
    behaviourLine(UserTextKey.BEHAVIOUR_LIGHT, behaviour.lightAlert, userText(UserTextKey.BEHAVIOUR_TIMES_BACKGROUND, lightLimitLabel(behaviour.lightSensitivity))),
    userText(UserTextKey.BEHAVIOUR_LIFT, sirenText(behaviour.liftAlert))
)

private fun sirenText(isOn: Boolean): UserTextKey = if (isOn) UserTextKey.BEHAVIOUR_ALARM else UserTextKey.BEHAVIOUR_INHIBITED

private fun behaviourLine(name: UserTextKey, isOn: Boolean, limit: Any): UserText = userText(UserTextKey.BEHAVIOUR_LIMIT, name, sirenText(isOn), limit)

/** The Sensor's detection settings, read-only: the Monitor sets them (ISSUE-NOV10.8-O83, user decision 2026-11-15). */
@Composable
internal fun SensorBehaviourOverlay(behaviour: SensorBehaviour, onClose: () -> Unit) {
    Surface(modifier = Modifier.fillMaxSize(), color = Slate900) {
        Column(
            modifier = Modifier.padding(16.dp).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.Start
        ) {
            OverlayHeader(title = "DETECTION SETTINGS", color = BrandGold, onClose = onClose)
            Spacer(Modifier.height(12.dp))
            sensorBehaviourLines(behaviour).forEach { line ->
                Text(line, color = Color.White, fontSize = 15.sp, modifier = Modifier.padding(vertical = 6.dp))
            }
            Spacer(Modifier.height(16.dp))
            Text(SENSOR_BEHAVIOUR_SET_ON_MONITOR_NOTE, color = StatusGreen, fontSize = 12.sp)
            if (behaviour.revision == 0L) {
                Spacer(Modifier.height(4.dp))
                Text(SENSOR_BEHAVIOUR_NOT_RECEIVED_NOTE, color = Slate500, fontSize = 12.sp)
            }
        }
    }
}
