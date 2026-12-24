package com.jd.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jd.core.shared.InfoLine
import com.jd.core.shared.InfoScreenState
import com.jd.core.shared.InfoSection
import com.jd.core.shared.InfoTone
import com.jd.core.shared.SatelliteReading
import com.jd.core.shared.constellationName
import java.util.Locale

/**
 * The menu's Info screen of both apps (ISSUE-NOV10.8-O84 part 2): the detailed, live state of the phones in titled
 * sections, warnings in amber or red, old values in gray. The Satellites line opens the satellite list;
 * [onSatelliteListShown] tells when it opens and closes, as the Monitor asks for it only then (ISSUE-NOV15.5-O99 part 1).
 */
@Composable
fun DeviceInfoOverlay(
    title: String,
    state: InfoScreenState,
    onClose: () -> Unit,
    onSatelliteListShown: (Boolean) -> Unit = {},
    pageLinks: PageLinks? = null
) {
    var showSatellites by rememberSaveable { mutableStateOf(false) }
    val currentOnShown by rememberUpdatedState(onSatelliteListShown)
    DisposableEffect(showSatellites) {
        currentOnShown(showSatellites)
        onDispose { if (showSatellites) currentOnShown(false) }
    }
    if (showSatellites) SatelliteListDialog(state.satellites, state.isSatelliteListPending, onClose = { showSatellites = false })
    val texts = rememberTexts()

    // The screen follows the app's language (ISSUE-NOV25.22-O152); each text takes its direction from its letters.
    Surface(modifier = Modifier.fillMaxSize(), color = Slate900, contentColor = Color.White) {
        Column(modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 4.dp)) {
            OverlayHeader(title = title, color = LocalAppColor.current, onClose = onClose, fontSize = 18.sp, pageLinks = pageLinks, page = MenuPage.INFO)
            state.noteText?.let { Text(it.display(texts), color = BrandGold, fontSize = 12.sp, style = ContentDirection, modifier = Modifier.padding(bottom = 4.dp)) }
            LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
                state.sections.forEach { section ->
                    item(key = "title:${section.title}") { SectionTitle(section, texts) }
                    items(section.lines, key = { "${section.title}:${it.label}" }) { line ->
                        InfoLineRow(line, isStale = section.isStale, texts = texts, onOpenSatellites = { showSatellites = true })
                    }
                }
            }
        }
    }
}

/** A value such as "4.2 V" or "32.6, 35.3" (no letters) reads left to right on a right-to-left screen, a Hebrew one right to left. */
private val ContentDirection = TextStyle(textDirection = TextDirection.ContentOrLtr)

@Composable
private fun SectionTitle(section: InfoSection, texts: Texts) {
    val title = section.titleText.display(texts)
    Text(
        if (section.isStale) textResource(R.string.info_section_old, title) else title,
        color = if (section.isStale) Slate500 else sourceColor(section.owner), // The phone it describes (ISSUE-DEC24.2-O291).
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold,
        style = ContentDirection,
        modifier = Modifier.padding(top = 10.dp, bottom = 2.dp)
    )
}

@Composable
internal fun InfoLineRow(line: InfoLine, isStale: Boolean, texts: Texts, onOpenSatellites: () -> Unit) {
    val opens = line.opensSatellites
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 1.dp)
            .background(Color.White.copy(alpha = if (opens) 0.08f else 0.03f))
            .then(if (opens) Modifier.clickable(onClick = onOpenSatellites) else Modifier)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.Top
    ) {
        // The short label keeps its own width on one line; the value takes the rest and wraps if needed (ISSUE-NOV25.25-O160).
        Text(line.labelText.display(texts), color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp, maxLines = 1, softWrap = false, style = ContentDirection, modifier = Modifier.padding(end = 8.dp))
        val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        val chevron = if (rtl) "  ‹" else "  ›"
        Text(
            line.valueText.display(texts) + if (opens) chevron else "",
            style = ContentDirection,
            color = if (isStale) Slate500 else toneColor(line.tone),
            fontSize = 12.sp,
            fontWeight = if (line.tone == InfoTone.WARN || line.tone == InfoTone.BAD) FontWeight.Bold else FontWeight.Normal,
            // At the screen's end whatever the value's own direction (TextAlign.End follows the text's).
            textAlign = if (rtl) TextAlign.Left else TextAlign.Right,
            modifier = Modifier.weight(1f)
        )
    }
}

/** The satellites in view, those used in the fix first, strongest first, as in the pre-split GNSS detail. */
@Composable
private fun SatelliteListDialog(satellites: List<SatelliteReading>, isPending: Boolean, onClose: () -> Unit) {
    val sorted = remember(satellites) { satellites.sortedWith(compareByDescending<SatelliteReading> { it.usedInFix }.thenByDescending { it.cn0DbHz }) }
    AlertDialog(
        onDismissRequest = onClose,
        title = {
            Text(
                if (isPending) androidx.compose.ui.res.stringResource(R.string.satellites_title)
                else textResource(R.string.satellites_count, satellites.count { it.usedInFix }, satellites.size)
            )
        },
        text = {
            if (isPending) {
                Text(androidx.compose.ui.res.stringResource(R.string.satellites_waiting))
            } else if (sorted.isEmpty()) {
                Text(androidx.compose.ui.res.stringResource(R.string.satellites_none))
            } else {
                // The satellite table's columns of numbers keep their left-to-right order.
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                        items(sorted, key = { "${it.constellation}_${it.svid}" }) { sat ->
                            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                                Text("%3d".format(Locale.US, sat.svid), fontFamily = FontFamily.Monospace, fontSize = 12.sp, modifier = Modifier.width(36.dp))
                                Text(constellationName(sat.constellation), fontSize = 12.sp, modifier = Modifier.weight(1f))
                                Text("%.1f dB-Hz".format(Locale.US, sat.cn0DbHz), fontFamily = FontFamily.Monospace, fontSize = 12.sp, modifier = Modifier.width(88.dp))
                                Text(
                                    if (sat.usedInFix) androidx.compose.ui.res.stringResource(R.string.satellites_used) else "",
                                    color = StatusGreen,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.width(40.dp)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(androidx.compose.ui.res.stringResource(R.string.close)) } }
    )
}

private fun toneColor(tone: InfoTone): Color = when (tone) {
    InfoTone.NORMAL -> Color.White
    InfoTone.GOOD -> StatusGreen
    InfoTone.WARN -> BrandGold
    InfoTone.BAD -> Rose500
}
