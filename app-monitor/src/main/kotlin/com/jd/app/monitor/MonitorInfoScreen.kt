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
import com.jd.core.ui.PageLinks

/** The Monitor's Info screen (ISSUE-NOV10.8-O84 part 2); open, it asks the Sensor for its Info. */
@Composable
fun MonitorInfoScreen(viewModel: MonitorViewModel, onClose: () -> Unit, pageLinks: PageLinks? = null) {
    val state by viewModel.infoScreen.collectAsStateWithLifecycle()
    DeviceInfoOverlay(title = stringResource(R.string.info_title), state = state, onClose = onClose, onSatelliteListShown = viewModel::setSatelliteListOpen, pageLinks = pageLinks)
}

/** The Monitor's Graphs screen (ISSUE-NOV10.8-O84 part 3); open, it asks the Sensor for its newer samples. */
@Composable
fun MonitorGraphsScreen(viewModel: MonitorViewModel, onClose: () -> Unit, pageLinks: PageLinks? = null) {
    val state by viewModel.graphScreen.collectAsStateWithLifecycle()
    val period by viewModel.graphPeriod.collectAsStateWithLifecycle()
    com.jd.core.ui.GraphsOverlay(
        title = stringResource(R.string.graphs_title),
        state = state,
        period = period,
        onPeriod = viewModel::setGraphPeriod,
        onClose = onClose,
        onNow = { viewModel.showGraphsAt(null) },
        pageLinks = pageLinks
    )
}

/**
 * What the Monitor's Info screen shows (user decisions 2026-11-15): the Sensor's own Info when one came (gray when it
 * is older than [SENSOR_INFO_STALE_MS]), else the Sensor's newest row, then a short section about this phone.
 */
fun monitorInfoScreen(
    received: ReceivedSensorInfo?,
    newestRow: LocationUpdate?,
    link: LinkStats,
    localFix: LocalFix?,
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
        fixAccuracyM = localFix?.reading?.accuracyMeters,
        fixAgeMs = localFix?.reading?.timeMs?.let { nowMs - it },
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
