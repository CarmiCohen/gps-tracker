package com.jd.app.monitor

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import com.jd.core.ui.textResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/**
 * The home radius typed as text (ISSUE-DEC2.9-O193): whole metres from 0 up with no upper limit, an optional "m",
 * a decimal point or comma (rounded); null when not a number.
 */
internal fun parseRadiusInput(text: String): Double? {
    val number = text.trim().removeSuffix("m").removeSuffix("M").trim().replace(',', '.')
    if (!number.matches(Regex("""\d+(\.\d*)?|\.\d+"""))) return null
    val meters = number.toDoubleOrNull()?.takeIf { it.isFinite() && it < Int.MAX_VALUE } ?: return null
    return meters.roundToInt().toDouble()
}

/**
 * The home radius panel, a badge of its own beside the Home Point panel and opened by its own map button
 * (ISSUE-DEC2.9-O193): the current radius, and a number field stored by SET or the keyboard's Done.
 */
@Composable
fun HomeRadiusEditor(
    radiusMeters: Double,
    onSetRadius: (Double) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier
) {
    var text by rememberSaveable(radiusMeters) { mutableStateOf(radiusMeters.roundToInt().toString()) }
    val parsed = parseRadiusInput(text)
    val store = { parsed?.let(onSetRadius); Unit }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = Color.Black.copy(alpha = 0.85f),
        contentColor = Color.White
    ) {
        // The title, the field and DONE each on a line of their own: beside the map's left button column the panel
        // is narrow, and on one line they broke their words.
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
            Text(
                textResource(R.string.radius_value, radiusMeters.roundToInt()),
                fontWeight = FontWeight.Bold,
                color = com.jd.core.ui.SensorGreen,
                fontSize = com.jd.core.ui.cappedTextSize(13.sp),
                modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    textStyle = androidx.compose.material3.LocalTextStyle.current.let { it.copy(fontSize = com.jd.core.ui.cappedTextSize(it.fontSize)) },
                    label = { Text(stringResource(R.string.radius_metres)) },
                    isError = parsed == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { store() }),
                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White),
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                TextButton(onClick = store, enabled = parsed != null) { Text(stringResource(R.string.radius_set), fontSize = com.jd.core.ui.cappedTextSize(14.sp)) }
            }
            TextButton(onClick = onDone, modifier = Modifier.align(Alignment.End)) { Text(stringResource(R.string.home_edit_done), fontSize = com.jd.core.ui.cappedTextSize(14.sp)) }
        }
    }
}
