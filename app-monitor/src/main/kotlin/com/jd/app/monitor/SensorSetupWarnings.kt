package com.jd.app.monitor

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jd.core.shared.AlertSettings
import com.jd.core.shared.SensorSetupItem
import com.jd.core.shared.SensorSetupReport
import com.jd.core.shared.UserText
import com.jd.core.ui.Texts
import com.jd.core.ui.display

/**
 * What the Monitor user must fix on the Sensor phone, one line each, from the Sensor's setup [report]
 * (ISSUE-NOV10.8-O83 part 2); empty while no report has arrived. A microphone problem is no warning while `Use
 * microphone` is off here: the Sensor keeps its microphone closed then (ISSUE-NOV25.9-O140). Likewise a missing light
 * sensor while the light alarm is (ISSUE-NOV22.4-O130).
 */
fun sensorSetupWarnings(report: SensorSetupReport?, settings: AlertSettings, texts: Texts): List<String> {
    report ?: return emptyList()
    val isNoiseOn = settings.useMicrophone
    return report.missing.filter { isNoiseOn || it != SensorSetupItem.MICROPHONE }
        .map { texts.get(R.string.sensor_setup_item_missing, it.labelText(report.language).display(texts)) } +
        report.faults.filter { (isNoiseOn || !it.isMicrophone) && (settings.lightAlert || !it.isLight) }.map { UserText(it.textKey).display(texts) }
}

/** The warning line under the Monitor's status lines. */
fun sensorSetupLineText(warningCount: Int, texts: Texts): String =
    if (warningCount == 1) texts.get(R.string.sensor_setup_line_one) else texts.get(R.string.sensor_setup_line_many, warningCount)

/** The Sensor phone line of the Monitor Setup dialog. */
fun sensorSetupStatusText(report: SensorSetupReport?, warningCount: Int, texts: Texts): String = when {
    report == null -> texts.get(R.string.sensor_setup_status_unreported)
    warningCount == 0 -> texts.get(R.string.sensor_setup_status_complete)
    else -> texts.get(R.string.sensor_setup_status_to_fix, warningCount)
}

/**
 * The detection settings line of the Monitor Setup dialog (ISSUE-NOV15.2-O97): whether the Sensor applies the
 * revision this Monitor holds ([AlertSettings.sensorRevision]).
 */
fun sensorBehaviourStatusText(report: SensorSetupReport?, sensorRevision: Long, texts: Texts): String = texts.get(
    when {
        report == null -> R.string.sensor_behaviour_unreported
        report.behaviourRevision == sensorRevision -> R.string.sensor_behaviour_applied
        report.behaviourRevision > sensorRevision -> R.string.sensor_behaviour_newer
        else -> R.string.sensor_behaviour_not_applied
    }
)

/** Shown under the status lines while the Sensor phone lacks something; a tap lists what. */
@Composable
fun SensorSetupWarningLine(warningCount: Int, onClick: () -> Unit) {
    Surface(color = SETUP_WARNING_COLOR, contentColor = Color.Black, modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.Warning, contentDescription = null, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                text = sensorSetupLineText(warningCount, com.jd.core.ui.rememberTexts()),
                fontSize = com.jd.core.ui.cappedTextSize(11.sp),
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                modifier = Modifier.weight(1f)
            )
            Text(androidx.compose.ui.res.stringResource(R.string.sensor_setup_details), fontSize = com.jd.core.ui.cappedTextSize(10.sp), fontWeight = FontWeight.Bold)
        }
    }
}

/** The list behind [SensorSetupWarningLine]. Android lets these be granted only on the Sensor phone itself. */
@Composable
fun SensorSetupWarningDialog(warnings: List<String>, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(androidx.compose.ui.res.stringResource(R.string.sensor_setup_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                warnings.forEach { Text("- $it") }
                Text(androidx.compose.ui.res.stringResource(R.string.sensor_setup_fix), fontWeight = FontWeight.Bold)
            }
        },
        confirmButton = { Button(onClick = onClose) { Text(androidx.compose.ui.res.stringResource(com.jd.core.ui.R.string.close)) } }
    )
}

private val SETUP_WARNING_COLOR = com.jd.core.ui.BrandGold
