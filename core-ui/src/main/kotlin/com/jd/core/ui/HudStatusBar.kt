package com.jd.core.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextDirection

/**
 * HudStatusBar: Standardized HUD status bar composable for Monitor and Sensor apps.
 * Implements Requirement R960 (Upper Row Global Status Bar & LED Grouping).
 */
@Composable
fun HudStatusBar(
    hudState: HudState,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    columns: HudColumns = hudColumns(listOf(hudState)),
) {
    // Telemetry is positional, so it must not mirror or bidi-reorder under RTL system languages.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        CappedFontScale {
            ProvideTextStyle(if (compact) CompactHudTextStyle else HudTextStyle) {
                HudStatusBarContent(hudState, columns, modifier, verticalGap = if (compact) 1.dp else 2.dp)
            }
        }
    }
}

private val HudTextStyle = TextStyle(textDirection = TextDirection.Ltr)

// Text otherwise inherits bodyLarge's 24.sp lineHeight, which dominates the row height; relative to each text's own
// size, since the telemetry font varies with the free space.
private val CompactHudTextStyle = HudTextStyle.copy(
    lineHeight = 1.1.em,
    lineHeightStyle = LineHeightStyle(
        alignment = LineHeightStyle.Alignment.Center,
        trim = LineHeightStyle.Trim.Both
    )
)

/** The speed's color: gray when the caller dims it, white otherwise (SIMP-NOV19.5-S1). */
internal val HudState.speedColor: Color
    get() = if (isSpeedDimmed) Color.Gray else Color.White

@Composable
private fun HudStatusBarContent(
    hudState: HudState,
    columns: HudColumns,
    modifier: Modifier,
    verticalGap: Dp,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = Color.Black.copy(alpha = 0.90f),
        contentColor = Color.White
    ) {
        // One line per phone since Nov19.6: ID, LEDs, telemetry, speed (the Sensor's STATIONARY/MOVING is in the
        // menu bar since Nov19.3: SensorMotionLabel).
        // The fields grow into the free space up to this size (ISSUE-DEC1.1-O183), or a [MaxTextSize] (O303).
        HudLine(
            hudState,
            columns,
            maxFontSize = cappedTextSize(18.sp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp, vertical = verticalGap)
        )
    }
}

// Test tags of the HUD cells; each line has one of each.
const val HUD_TAG_ID = "hud_id"
const val HUD_TAG_BATTERY = "hud_battery"
const val HUD_TAG_CHARGE = "hud_charge"
const val HUD_TAG_TEMPERATURE = "hud_temperature"
const val HUD_TAG_ACCURACY = "hud_accuracy"
const val HUD_TAG_AGE = "hud_age"
const val HUD_TAG_SPEED = "hud_speed"

/**
 * The whole line in one bold font (ISSUE-DEC24.3-O293): the ID, the LEDs, the telemetry cells half a space apart (to
 * leave the numbers more room) at the line's end, and the speed. The font is the largest half-sp step from
 * [maxFontSize] down to [MIN_HUD_FONT_SP] at which the line's templates fit ([fitFontSp]): fitted to the templates,
 * not to the values, so lines of the same width get the same font and their cells stay in columns
 * (ISSUE-NOV25.25-O158). The ID is always shown whole (ISSUE-NOV18.9-O117).
 * (Compose's own `autoSize` fits each text alone, so it would not give the cells one font: SIMP-NOV19.6-S1.)
 */
@Composable
private fun HudLine(hudState: HudState, columns: HudColumns, maxFontSize: TextUnit, modifier: Modifier) {
    BoxWithConstraints(modifier = modifier) {
        val measurer = rememberTextMeasurer()
        val baseStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
        val maxWidthPx = constraints.maxWidth
        val fixedPx = with(LocalDensity.current) {
            (ID_GAP * 2 + SPEED_GAP + LED_PADDING * 2 * HUD_LED_SLOTS + LED_SPACING * (HUD_LED_SLOTS - 1)).roundToPx()
        }
        fun spaceWidthPx(size: TextUnit) = measurer.measure(" ", baseStyle.copy(fontSize = size)).size.width
        val fontSize = remember(maxWidthPx, baseStyle, fixedPx, columns) {
            val spaces = columns.telemetry.count { it == ' ' }
            fun widthPx(size: TextUnit): Int {
                val style = baseStyle.copy(fontSize = size)
                fun w(text: AnnotatedString) = measurer.measure(text, style, maxLines = 1, softWrap = false).size.width
                val telemetry = w(AnnotatedString(columns.telemetry)) - spaces * spaceWidthPx(size) / 2
                return fixedPx + w(AnnotatedString(columns.id)) + HUD_LED_SLOTS * w(AnnotatedString(LED_TEMPLATE)) +
                    telemetry + w(speedAnnotated(columns.speed))
            }
            fitFontSp(maxFontSize.value, MIN_HUD_FONT_SP, maxWidthPx) { widthPx(it.sp) }.sp
        }
        val gap = with(LocalDensity.current) { (spaceWidthPx(fontSize) / 2).toDp() }
        val color = Color.LightGray
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            HudCell(hudState.idText, columns.id, HUD_TAG_ID, Color.Gray, fontSize, alignment = Alignment.CenterStart)
            Spacer(Modifier.width(ID_GAP))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(LED_SPACING)
            ) {
                ledSlots(hudState.leds).forEach { led ->
                    if (led != null) StatusBadge(label = led.label, state = led.state, fontSize = fontSize)
                    else StatusBadge(LED_TEMPLATE, LedState.UNKNOWN, Modifier.alpha(0f).clearAndSetSemantics {}, fontSize)
                }
            }
            Spacer(Modifier.width(ID_GAP).weight(1f))
            HudCell(hudState.batteryText, HUD_BATTERY_TEMPLATE, HUD_TAG_BATTERY, color, fontSize)
            HudCell(hudState.chargeMark, CHARGE_MARK, HUD_TAG_CHARGE, color, fontSize, alignment = Alignment.CenterStart)
            Spacer(Modifier.width(gap))
            HudCell(hudState.temperatureText, HUD_TEMPERATURE_TEMPLATE, HUD_TAG_TEMPERATURE, color, fontSize)
            Spacer(Modifier.width(gap))
            HudCell(hudState.accuracyText, columns.accuracy, HUD_TAG_ACCURACY, color, fontSize)
            Spacer(Modifier.width(gap))
            HudCell(hudState.ageText, columns.age, HUD_TAG_AGE, color, fontSize)
            Spacer(Modifier.width(SPEED_GAP))
            HudCell(
                text = speedAnnotated(hudState.speedNumberText),
                template = speedAnnotated(columns.speed),
                tag = HUD_TAG_SPEED,
                color = hudState.speedColor,
                fontSize = fontSize,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

private const val MIN_HUD_FONT_SP = 6f
private val SPEED_GAP = 3.dp
private val ID_GAP = 2.dp
private val LED_SPACING = 1.dp
private val LED_PADDING = 1.dp
private const val LED_TEMPLATE = "INT"

/**
 * The largest half-sp step from [maxSp] down to [minSp] whose [widthAt] fits [maxWidthPx], or [minSp]. A monospace
 * text's width grows about in proportion to its size, so the first guess scales [maxSp] by the overflow and a step or
 * two corrects it: two or three measurements instead of one per step, which made a cold start's first frame take over
 * 0.5 s (ISSUE-DEC1.2-O186).
 */
internal fun fitFontSp(maxSp: Float, minSp: Float, maxWidthPx: Int, widthAt: (Float) -> Int): Float {
    val widthAtMax = widthAt(maxSp)
    if (widthAtMax <= maxWidthPx) return maxSp
    fun halfStep(sp: Float) = (Math.floor(sp * 2.0) / 2.0).toFloat().coerceIn(minSp, maxSp)
    var size = halfStep(maxSp * maxWidthPx / widthAtMax.coerceAtLeast(1))
    while (size > minSp && widthAt(size) > maxWidthPx) size -= 0.5f
    while (size + 0.5f < maxSp && widthAt(size + 0.5f) <= maxWidthPx) size += 0.5f
    return size.coerceAtLeast(minSp)
}

@Composable
private fun HudCell(
    text: String,
    template: String,
    tag: String,
    color: Color,
    fontSize: TextUnit,
    fontWeight: FontWeight = FontWeight.Bold,
    alignment: Alignment = Alignment.CenterEnd,
) = HudCell(AnnotatedString(text), AnnotatedString(template), tag, color, fontSize, fontWeight, alignment)

/**
 * One HUD field: an invisible [template] holds the cell's width, [text] is drawn over it at [alignment] (numbers at
 * the right, so their units line up). A text longer than the template widens the cell.
 */
@Composable
private fun HudCell(
    text: AnnotatedString,
    template: AnnotatedString,
    tag: String,
    color: Color,
    fontSize: TextUnit,
    fontWeight: FontWeight = FontWeight.Bold,
    alignment: Alignment = Alignment.CenterEnd,
) {
    Box(contentAlignment = alignment) {
        Text(
            text = template,
            modifier = Modifier.alpha(0f).clearAndSetSemantics {},
            fontSize = fontSize,
            fontWeight = fontWeight,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
            softWrap = false
        )
        Text(
            text = text,
            modifier = Modifier.testTag(tag),
            color = color,
            fontSize = fontSize,
            fontWeight = fontWeight,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
            softWrap = false
        )
    }
}

/** The speed with its unit in a tiny font (Nov19.6); the text stays `12.3 km/h` for tests and accessibility. */
private fun speedAnnotated(number: String): AnnotatedString = buildAnnotatedString {
    append(number)
    withStyle(SpanStyle(fontSize = 6.sp)) { append(" $SPEED_UNIT") }
}

/**
 * The Sensor's STATIONARY / MOVING in the menu bar of both apps, where the `MONITOR: V -> TRK: T` and `SENSOR: T`
 * headers were (Nov19.3). MOVING pulses between guillemets; gray when the Sensor is not heard ([active] false).
 */
@Composable
fun SensorMotionLabel(trackerState: String, active: Boolean, modifier: Modifier = Modifier) {
    val isMoving = trackerState == "MOVING"
    val pulse = rememberInfiniteTransition(label = "MotionPulse")
    val movingAlpha by pulse.animateFloat(
        initialValue = 0.5f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(animation = tween(800), repeatMode = RepeatMode.Reverse),
        label = "MovingAlpha"
    )
    Text(
        text = motionLabelText(trackerState, rememberTexts()),
        color = if (!active) Color.Gray else if (isMoving) SensorGreen.copy(alpha = movingAlpha) else SensorGreen,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        fontFamily = FontFamily.Monospace,
        maxLines = 1,
        softWrap = false,
        modifier = modifier
    )
}

/** The longest motion label, `STATIONARY`; every label is padded to it. */
const val MOTION_LABEL_CHARS = 10

/**
 * The label's text, MOVING between guillemets, centered in [MOTION_LABEL_CHARS] monospace characters: the menu bar
 * gives it its whole width (on the narrow S21FE it was cut to `STATION`, Nov19.5) and the icons beside it do not move
 * when the state changes. [trackerState] is the Sensor's state key; the word shown is this language's.
 */
fun motionLabelText(trackerState: String, texts: Texts): String {
    val text = when (trackerState) {
        "MOVING" -> texts.get(R.string.motion_moving)
        "STATIONARY" -> texts.get(R.string.motion_stationary)
        "PARKING" -> texts.get(R.string.motion_parking)
        else -> trackerState
    }
    val pad = (MOTION_LABEL_CHARS - text.length).coerceAtLeast(0)
    return " ".repeat(pad / 2) + text + " ".repeat(pad - pad / 2)
}

/** The color of a HUD LED in both apps: green OK, red not OK, gray no information (Nov19.5). */
fun ledColor(state: LedState): Color = when (state) {
    LedState.OK -> StatusGreen
    LedState.NOT_OK -> StatusRed
    LedState.UNKNOWN -> StatusGrey
}

@Composable
fun StatusBadge(
    label: String,
    state: LedState,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 8.sp,
) {
    val textColor = ledColor(state)
    val bgColor = textColor.copy(alpha = 0.2f)

    Box(
        modifier = modifier
            .background(bgColor, shape = RoundedCornerShape(2.dp))
            .padding(horizontal = LED_PADDING, vertical = 1.dp)
    ) {
        Text(
            text = label,
            color = textColor,
            fontSize = fontSize,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            maxLines = 1
        )
    }
}
