package com.jd.app.monitor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jd.core.shared.UserText
import com.jd.core.shared.UserTextArg
import com.jd.core.shared.UserTextKey
import com.jd.core.shared.userText
import com.jd.core.ui.StatusRed
import com.jd.core.ui.Texts
import com.jd.core.ui.display
import com.jd.core.ui.rememberTexts
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * "Tracker T1 tilted since 14:03:12", or "... (cleared)" once an event alarm's condition no longer holds; by key
 * (ISSUE-NOV25.22-O152), a tracker's title naming its ID in its own pattern.
 */
fun Alarm.descriptionText(trackerId: String?): UserText {
    val since = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(raisedAtMs))
    val named = trackerId?.let { id -> type.namedTitleKey()?.let { userText(it, id) } }
    val title = named?.let { UserTextArg.of(it) } ?: UserTextArg.of(type.titleKey)
    return userText(if (isActive) UserTextKey.ALARM_SINCE else UserTextKey.ALARM_SINCE_CLEARED, title, since)
}

fun Alarm.description(trackerId: String?, texts: Texts): String = descriptionText(trackerId).display(texts)

/** The title with the tracker's ID, for the titles naming the tracker. */
private fun AlarmType.namedTitleKey(): UserTextKey? = when (this) {
    AlarmType.TRACKER_FORCED_OFFLINE -> UserTextKey.NAMED_TRACKER_FORCED_OFFLINE
    AlarmType.TRACKER_OFFLINE -> UserTextKey.NAMED_TRACKER_OFFLINE
    AlarmType.POWER_DISCONNECTED -> UserTextKey.NAMED_POWER_DISCONNECTED
    AlarmType.LOW_BATTERY -> UserTextKey.NAMED_LOW_BATTERY
    AlarmType.HIGH_TEMPERATURE -> UserTextKey.NAMED_HIGH_TEMPERATURE
    AlarmType.GPS_SIGNAL_LOSS -> UserTextKey.NAMED_GPS_SIGNAL_LOSS
    AlarmType.JAMMING_SUSPECTED -> UserTextKey.NAMED_JAMMING_SUSPECTED
    AlarmType.SIT_ALERT -> UserTextKey.NAMED_SIT_ALERT
    AlarmType.GPS_JUMP -> UserTextKey.NAMED_GPS_JUMP
    AlarmType.ACOUSTIC_ALERT -> UserTextKey.NAMED_ACOUSTIC_ALERT
    AlarmType.LIGHT_ALERT -> UserTextKey.NAMED_LIGHT_ALERT
    AlarmType.TILT_ALERT -> UserTextKey.NAMED_TILT_ALERT
    AlarmType.LIFT_ALERT -> UserTextKey.NAMED_LIFT_ALERT
    AlarmType.VIBRATION_ALERT -> UserTextKey.NAMED_VIBRATION_ALERT
    AlarmType.NOISE_DETECTION_OFF -> UserTextKey.NAMED_NOISE_DETECTION_OFF
    AlarmType.TAMPER_SUSPECTED, AlarmType.RELAY_DISCONNECTED, AlarmType.LOCAL_INTERNET_OFFLINE, AlarmType.GEOFENCE_BREACH -> null
}

/**
 * The full-screen alarm. It stays until [onAcknowledge]; [onSilence] only stops the siren, so the alarms can be
 * read first. It scrolls, so the buttons stay reachable with many alarms or in landscape (ISSUE-DEC1.6-O188).
 */
@Composable
fun AlarmAlertScreen(pending: List<Alarm>, trackerId: String?, onAcknowledge: () -> Unit, onSilence: () -> Unit = {}) {
    val texts = rememberTexts()
    Surface(modifier = Modifier.fillMaxSize(), color = StatusRed) {
        // Centred while it fits, scrolled when it does not.
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(stringResource(R.string.alarm_title), style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold, color = Color.White)
            Spacer(Modifier.height(24.dp))
            pending.forEach { alarm ->
                Text(
                    alarm.description(trackerId, texts),
                    color = Color.White,
                    fontSize = 18.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(vertical = 4.dp)
                )
            }
            Spacer(Modifier.height(32.dp))
            OutlinedButton(
                onClick = onSilence,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                border = BorderStroke(1.dp, Color.White),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.alarm_silence), fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = onAcknowledge,
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = StatusRed),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.alarm_acknowledge), fontWeight = FontWeight.Bold)
            }
        }
        }
    }
}
