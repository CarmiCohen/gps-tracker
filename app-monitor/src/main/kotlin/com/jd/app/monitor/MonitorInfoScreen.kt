package com.jd.app.monitor

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jd.core.shared.InfoScreenState
import com.jd.core.shared.LinkStats
import com.jd.core.shared.LocationUpdate
import com.jd.core.shared.PhoneState
import com.jd.core.shared.ReceivedSensorInfo
import com.jd.core.shared.SENSOR_INFO_STALE_MS
import com.jd.core.shared.SpatialMath
import com.jd.core.shared.UserText
import com.jd.core.shared.UserTextKey
import com.jd.core.shared.userText
import com.jd.core.shared.durationText
import com.jd.core.shared.hasPosition
import com.jd.core.shared.monitorPhoneSection
import com.jd.core.shared.newestRowSection
import com.jd.core.shared.satelliteSummary
import com.jd.core.shared.sensorInfoSections
import com.jd.core.ui.DeviceInfoOverlay
import com.jd.core.ui.FixReading
import com.jd.core.ui.PageLinks

/** The Monitor's Info screen (ISSUE-NOV10.8-O84 part 2); open, it asks the Sensor for its Info. */
@Composable
fun MonitorInfoScreen(pages: MonitorPages, onClose: () -> Unit, pageLinks: PageLinks? = null) {
    val state by pages.infoScreen.collectAsStateWithLifecycle()
    DeviceInfoOverlay(title = stringResource(R.string.info_title), state = state, onClose = onClose, onSatelliteListShown = pages::setSatelliteListOpen, pageLinks = pageLinks)
}

/** The Monitor's Graphs screen (ISSUE-NOV10.8-O84 part 3); open, it asks the Sensor for its newer samples. */
@Composable
fun MonitorGraphsScreen(pages: MonitorPages, onClose: () -> Unit, pageLinks: PageLinks? = null) {
    val state by pages.graphScreen.collectAsStateWithLifecycle()
    com.jd.core.ui.GraphsOverlay(
        title = stringResource(R.string.graphs_title),
        state = state,
        onPeriod = pages::setGraphPeriod,
        onClose = onClose,
        onNow = { pages.showGraphsAt(null) },
        onWindow = pages::changeGraphWindow,
        pageLinks = pageLinks
    )
}

/**
 * The fix this phone's GPS line tells (ISSUE-DEC31.0-O379): the newer of the location fix, which waits for 10 m of
 * movement, and the GNSS chip's own fix ([OwnGnss]), which keeps coming at rest.
 */
fun ownShownFix(local: FixReading?, gnss: FixReading?): FixReading? = listOfNotNull(local, gnss).maxByOrNull { it.timeMs }

/**
 * What the Monitor's Info screen shows (user decisions 2026-11-15): the Sensor's own Info when one came (gray when it
 * is older than [SENSOR_INFO_STALE_MS]), else the Sensor's newest row, then a short section about this phone: its GPS
 * line from [shownFix] ([ownShownFix]), its distance to the Sensor from [localFix]'s position.
 */
fun monitorInfoScreen(
    received: ReceivedSensorInfo?,
    newestRow: LocationUpdate?,
    link: LinkStats,
    localFix: LocalFix?,
    shownFix: FixReading?,
    phone: PhoneState,
    monitorId: String,
    version: String,
    nowMs: Long
): InfoScreenState {
    val info = received?.info
    val sensorPosition = when {
        info != null && info.fixTimeMs > 0L -> MapPosition(info.lat, info.lng)
        newestRow != null && newestRow.hasPosition() -> MapPosition(newestRow.lat, newestRow.lng)
        else -> null
    }
    val distance = if (sensorPosition != null && localFix != null) {
        SpatialMath.calculateDistance(localFix.position.lat, localFix.position.lng, sensorPosition.lat, sensorPosition.lng)
    } else null
    val own = monitorPhoneSection(
        link = link,
        fixAccuracyM = shownFix?.accuracyMeters,
        fixAgeMs = shownFix?.timeMs?.let { nowMs - it },
        distanceToSensorM = distance,
        phone = phone,
        monitorId = monitorId,
        version = version,
        nowMs = nowMs
    )
    return when {
        received != null -> {
            val ageMs = nowMs - received.receivedAtMs
            val isStale = ageMs > SENSOR_INFO_STALE_MS
            InfoScreenState(
                sections = sensorInfoSections(received.info, isStale, isOnMonitor = true) + own,
                satellites = received.info.satellites,
                isSatelliteListPending = received.info.satellites.isEmpty() && received.info.satelliteSummary().inView > 0,
                noteText = if (isStale) userText(UserTextKey.INFO_NOTE_SENSOR_INFO_OLD, durationText(ageMs)) else null
            )
        }
        newestRow != null -> InfoScreenState(
            sections = listOf(newestRowSection(newestRow, nowMs, isStale = nowMs - newestRow.timestamp > SENSOR_INFO_STALE_MS), own),
            noteText = UserText(UserTextKey.INFO_NOTE_WAITING)
        )
        else -> InfoScreenState(sections = listOf(own), noteText = UserText(UserTextKey.INFO_NOTE_NO_SENSOR_DATA))
    }
}
