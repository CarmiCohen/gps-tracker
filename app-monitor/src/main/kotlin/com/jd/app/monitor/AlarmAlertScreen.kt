package com.jd.app.monitor

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jd.core.ui.StatusRed
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** "Tracker tilted since 14:03:12", or "... (cleared)" once an event alarm's condition no longer holds. */
fun Alarm.description(trackerId: String?): String {
    val since = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(raisedAtMs))
    val tracker = trackerId?.let { " $it" } ?: ""
    return "${type.title.replaceFirst("Tracker", "Tracker$tracker")} since $since${if (isActive) "" else " (cleared)"}"
}

/**
 * The full-screen alarm. It stays until [onAcknowledge]; [onSilence] only stops the siren, so the alarms can be
 * read first.
 */
@Composable
fun AlarmAlertScreen(pending: List<Alarm>, trackerId: String?, onAcknowledge: () -> Unit, onSilence: () -> Unit = {}) {
    Surface(modifier = Modifier.fillMaxSize(), color = StatusRed) {
        Column(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text("ALARM", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold, color = Color.White)
            Spacer(Modifier.height(24.dp))
            pending.forEach { alarm ->
                Text(
                    alarm.description(trackerId),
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
                Text("SILENCE SIREN", fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = onAcknowledge,
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = StatusRed),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("ACKNOWLEDGE ALARM", fontWeight = FontWeight.Bold)
            }
        }
    }
}
