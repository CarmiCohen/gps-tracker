package com.jd.app.monitor

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The test tag of the saved days bar. */
const val VIEWED_DAYS_BAR_TAG = "viewed_days_bar"

/**
 * The bar of the map's view of saved days (ISSUE-NOV25.22-O145): `Viewing: Nov25, Nov26`, each day in its line's
 * colour; ADD opens more days, CLOSE returns to the live map.
 */
@Composable
fun ViewedDaysBar(days: List<ViewedDay>, onAdd: () -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
    Surface(modifier = modifier.testTag(VIEWED_DAYS_BAR_TAG), shape = RoundedCornerShape(8.dp), color = Color.White.copy(alpha = 0.92f), shadowElevation = 4.dp) {
        // The days' line above the buttons: beside the map's left button column the bar is narrow, and on one line
        // with the buttons "Viewing:" broke.
        Column(modifier = Modifier.padding(start = 10.dp, end = 2.dp, top = 6.dp)) {
            val viewing = stringResource(R.string.days_viewing)
            Text(
                text = buildAnnotatedString {
                    append(viewing)
                    days.forEachIndexed { i, day ->
                        if (i > 0) append(", ")
                        withStyle(SpanStyle(color = Color(VIEW_DAY_COLORS[i % VIEW_DAY_COLORS.size]), fontWeight = FontWeight.Bold)) { append(day.label) }
                    }
                },
                color = Color.DarkGray,
                fontSize = com.jd.core.ui.cappedTextSize(13.sp)
            )
            Row(modifier = Modifier.align(Alignment.End)) {
                TextButton(onClick = onAdd) { Text(stringResource(R.string.days_add), fontSize = com.jd.core.ui.cappedTextSize(12.sp)) }
                TextButton(onClick = onClose) { Text(stringResource(R.string.days_close), fontSize = com.jd.core.ui.cappedTextSize(12.sp)) }
            }
        }
    }
}
