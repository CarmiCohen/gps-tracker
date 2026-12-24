package com.jd.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jd.core.shared.DuplicateSensorNotice

/** The test tag of [DuplicateSensorBanner]. */
const val DUPLICATE_SENSOR_BANNER_TAG = "duplicate_sensor_banner"

/**
 * The red banner both apps show while two phones are connected as one Sensor (ISSUE-DEC15.4-O243); [actionLabel] and
 * [onAction], if given, lead to where the user fixes it.
 */
@Composable
fun DuplicateSensorBanner(
    notice: DuplicateSensorNotice,
    detail: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: () -> Unit = {}
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(Color(0xFFC62828))
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag(DUPLICATE_SENSOR_BANNER_TAG),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                textResource(R.string.duplicate_sensor_banner_title, notice.phones, notice.sensorId),
                color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp
            )
            Text(detail, color = Color.White, fontSize = 13.sp)
        }
        if (actionLabel != null) {
            Button(
                onClick = onAction,
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFFC62828))
            ) { Text(actionLabel) }
        }
    }
}
