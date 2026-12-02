package com.jd.app.monitor

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jd.core.shared.GeofenceConfig
import kotlin.math.roundToInt

/**
 * The home radius typed as text (ISSUE-DEC2.9-O193): whole metres, an optional "m", a decimal point or comma.
 * Out-of-range values are pulled to the nearest limit, as [GeofenceConfig.withRadius] does; null when not a number.
 */
internal fun parseRadiusInput(text: String): Double? {
    val number = text.trim().removeSuffix("m").removeSuffix("M").trim().replace(',', '.')
    if (number.isEmpty() || !number.matches(Regex("""\d+(\.\d*)?|\.\d+"""))) return null
    val meters = number.toDoubleOrNull() ?: return null
    return meters.roundToInt().toDouble().coerceIn(GeofenceConfig.MIN_RADIUS_METERS, GeofenceConfig.MAX_RADIUS_METERS)
}

/**
 * The home radius badge, apart from the home point count (ISSUE-DEC2.9-O193); a tap opens [RadiusInputDialog].
 */
@Composable
fun RadiusBadge(radiusMeters: Int, onSetRadius: (Double) -> Unit, modifier: Modifier = Modifier) {
    var isEditing by rememberSaveable { mutableStateOf(false) }
    Text(
        "RADIUS $radiusMeters m",
        fontWeight = FontWeight.Bold,
        color = com.jd.core.ui.SensorGreen,
        fontSize = 13.sp,
        modifier = modifier
            .border(1.dp, com.jd.core.ui.SensorGreen, RoundedCornerShape(8.dp))
            .clickable { isEditing = true }
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .semantics { contentDescription = "Home radius $radiusMeters m, tap to type" }
    )
    if (isEditing) {
        RadiusInputDialog(
            radiusMeters = radiusMeters,
            onConfirm = { isEditing = false; onSetRadius(it) },
            onDismiss = { isEditing = false }
        )
    }
}

/** A number field for the home radius; OK and the keyboard's Done store it, only when it is a number. */
@Composable
internal fun RadiusInputDialog(radiusMeters: Int, onConfirm: (Double) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(radiusMeters.toString()) }
    val parsed = parseRadiusInput(text)
    val min = GeofenceConfig.MIN_RADIUS_METERS.toInt()
    val max = GeofenceConfig.MAX_RADIUS_METERS.toInt()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Home radius") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                label = { Text("Metres ($min to $max)") },
                isError = parsed == null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { parsed?.let(onConfirm) })
            )
        },
        confirmButton = { TextButton(onClick = { parsed?.let(onConfirm) }, enabled = parsed != null) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
