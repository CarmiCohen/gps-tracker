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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.jd.core.ui.appListName
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jd.core.shared.DEFAULT_SEAT_PLACEMENT
import com.jd.core.shared.SeatType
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
 * "Sensor T1 tilted since 14:03:12", or "... at 14:03:12 (event ended)" once an event alarm's condition no longer
 * holds (ISSUE-DEC22.6-O262); by key (ISSUE-NOV25.22-O152), a tracker's title naming its ID in its own pattern. The
 * sit alarm names the kind of [seat] the Sensor is placed on; what the Sensor measured follows after a colon.
 */
fun Alarm.descriptionText(trackerId: String?, seat: SeatType = DEFAULT_SEAT_PLACEMENT.type): UserText {
    // A level alarm since its condition began on the Sensor, not since this Monitor raised it (ISSUE-DEC27.12-O349).
    val time = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(sinceMs))
    val named = trackerId?.let { id ->
        type.namedTitleKey()?.let { key -> if (type == AlarmType.SIT_ALERT) userText(key, id, seat.kindKey) else userText(key, id) }
    }
    val title = named?.let { UserTextArg.of(it) } ?: UserTextArg.of(type.titleKey)
    val key = when {
        since?.isWhileOffline == true -> UserTextKey.ALARM_WHILE_OFFLINE // Raised when the backlog came (ISSUE-DEC27.16-O353).
        !isActive -> UserTextKey.ALARM_AT_ENDED
        since?.isFromSensorStart == true -> UserTextKey.ALARM_SINCE_SENSOR_START
        else -> UserTextKey.ALARM_SINCE
    }
    val description = userText(key, title, time)
    // What the Sensor measured, such as a lift's height (ISSUE-DEC26.3-O332).
    return detail?.let { userText(UserTextKey.ALARM_WITH_DETAIL, description, it) } ?: description
}

fun Alarm.description(trackerId: String?, texts: Texts, seat: SeatType = DEFAULT_SEAT_PLACEMENT.type): String =
    descriptionText(trackerId, seat).display(texts)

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

@Composable
private fun AcknowledgeButton(label: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = StatusRed),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(label, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
    }
}

/** The tag of the alarm screen's app name, for tests. */
const val ALARM_APP_NAME_TAG = "alarm_app_name"

/**
 * The full-screen alarm. It stays until [onAcknowledge]; [onSilence] only stops the siren, so the alarms can be
 * read first. It scrolls, so the buttons stay reachable with many alarms or in landscape (ISSUE-DEC1.6-O188).
 * Shown over another app, it offers two acknowledgements (ISSUE-DEC24.10-O302): [onAcknowledge] goes back to what
 * was shown before, [onAcknowledgeAndOpen] opens the Monitor; null in the Monitor itself, which has one.
 */
@Composable
fun AlarmAlertScreen(
    pending: List<Alarm>,
    trackerId: String?,
    onAcknowledge: () -> Unit,
    onSilence: () -> Unit = {},
    onAcknowledgeAndOpen: (() -> Unit)? = null,
    seat: SeatType = DEFAULT_SEAT_PLACEMENT.type
) {
    val texts = rememberTexts()
    Surface(modifier = Modifier.fillMaxSize(), color = StatusRed) {
        // Centred while it fits, scrolled when it does not.
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(stringResource(R.string.alarm_title), style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold, color = Color.White)
            // The app's launcher name tells which Monitor copy alarms (ISSUE-DEC22.6-O262).
            val context = LocalContext.current
            Text(
                remember(context) { appListName(context) },
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
                modifier = Modifier.testTag(ALARM_APP_NAME_TAG)
            )
            Spacer(Modifier.height(24.dp))
            pending.forEach { alarm ->
                Text(
                    alarm.description(trackerId, texts, seat),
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
            AcknowledgeButton(stringResource(if (onAcknowledgeAndOpen == null) R.string.alarm_acknowledge else R.string.alarm_acknowledge_back), onAcknowledge)
            if (onAcknowledgeAndOpen != null) {
                Spacer(Modifier.height(12.dp))
                AcknowledgeButton(stringResource(R.string.alarm_acknowledge_open), onAcknowledgeAndOpen)
            }
        }
        }
    }
}
