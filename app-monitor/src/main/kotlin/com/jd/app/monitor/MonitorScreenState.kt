package com.jd.app.monitor

import androidx.compose.runtime.Immutable
import com.jd.core.shared.AlertSettings
import com.jd.core.shared.ChaseCommand
import com.jd.core.shared.EventEntry
import com.jd.core.shared.GeofenceConfig
import com.jd.core.shared.SeatTeachRequest
import com.jd.core.shared.SeatVerdictRequest
import com.jd.core.shared.SensorSetupReport

// MonitorScreen's inputs grouped by feature, each a state and its actions (ISSUE-DEC27.16-O352 (19)).

/** The pairing's identities, the relay and the trail archive's folder, as Setup shows them. */
@Immutable
data class MonitorSetupState(
    val trackerId: String,
    val monitorId: String,
    val relayUrl: String,
    /** The daily trail archive's folder as shown, null while none is picked (ISSUE-NOV25.22-O145). */
    val archiveFolder: String? = null
)

/** Setup's and Maintenance's actions. */
class MonitorSetupActions(
    /** Unpairs; runs only from the confirmation dialog (ISSUE-NOV5.2-O15). */
    val onReset: () -> Unit = {},
    val onUpdateRelayUrl: (String) -> Unit = {},
    /** Sets this Monitor's own ID from the Setup dialog (ISSUE-NOV22.7-O135). */
    val onUpdateMonitorId: (String) -> Unit = {},
    val onClearHomePoints: () -> Unit = {},
    val onResetStats: () -> Unit = {},
    /** Full re-initialization; it unpairs too, so it asks first (ISSUE-NOV8.2-O46). */
    val onFullInit: () -> Unit = {},
    /** Phone Setup's battery button tapped: the user may lift the background restriction (ISSUE-DEC26.5-O341). */
    val onBatterySetupOpened: () -> Unit = {},
    /** The settings file's file pickers (ISSUE-NOV10.8-O80). */
    val onExportSettings: () -> Unit = {},
    val onImportSettings: () -> Unit = {},
    val onPickArchiveFolder: () -> Unit = {}
)

/** What the map draws. */
@Immutable
data class MonitorMapState(
    val localPosition: MapPosition? = null,
    val trail: List<TrailEntity> = emptyList(),
    val localTrail: List<TrailEntity> = emptyList(),
    /** The Sensor's marker, from its whole stored trail: [trail] is cut to the map's SPAN (ISSUE-DEC3.3-O198). */
    val sensorPosition: MapPosition? = newestKnownPosition(trail),
    /** Gray with a label once the position is old (ISSUE-DEC13.1-O233). */
    val sensorMarkerLook: MarkerLook = MarkerLook(),
    val localMarkerLook: MarkerLook = MarkerLook(),
    val geofence: GeofenceConfig = GeofenceConfig(),
    /** The map's SPAN: how much of the trails is drawn (ISSUE-DEC3.1-O197). */
    val mapSpan: MapSpanChoice = MapSpanChoice(),
    /** The saved days shown instead of the live trails (ISSUE-NOV25.22-O145). */
    val viewedDays: List<ViewedDay> = emptyList()
)

/** The map's actions: the home area, the trails' files and clear, SPAN and the saved days. */
class MonitorMapActions(
    val onAddHomePoint: (lat: Double, lng: Double) -> Unit = { _, _ -> },
    val onRemoveHomePoint: (index: Int) -> Unit = {},
    val onSetGeofenceRadius: (meters: Double) -> Unit = {},
    /** The trail file pickers and clear (ISSUE-NOV17.7-O107), the clear with a kept span (ISSUE-NOV27.1-O167). */
    val onSaveTrails: () -> Unit = {},
    val onLoadTrails: () -> Unit = {},
    val countTrailClear: suspend (TrailClearChoice) -> TrailClearCount = { TrailClearCount(0, 0) },
    val onClearTrails: (TrailClearChoice) -> Unit = {},
    val onSetMapSpan: (MapSpanChoice) -> Unit = {},
    /** The saved days' picker and CLOSE (ISSUE-NOV25.22-O145). */
    val onViewDays: () -> Unit = {},
    val onCloseDayView: () -> Unit = {},
    /** The SPAN dialog's open and close, recorded as events (ISSUE-DEC27.10-O345). */
    val onSpanDialog: (open: Boolean) -> Unit = {}
)

/** The alert settings, the siren, the Sensor's setup report and the after-drive question. */
@Immutable
data class MonitorAlertState(
    val alertSettings: AlertSettings = AlertSettings(),
    val isSirenPlaying: Boolean = false,
    val sensorSetup: SensorSetupReport? = null,
    /** The after-drive question, null when none waits (ISSUE-NOV26.0-O163 part 1). */
    val driveQuestion: DriveEnd? = null
)

/** The alert pages' actions. */
class MonitorAlertActions(
    val onUpdateAlertSettings: (AlertSettings) -> Unit = {},
    val onUpdateAlarmVolume: (Float) -> Unit = {},
    val onTestSiren: () -> Unit = {},
    val onDriveQuestionAnswered: () -> Unit = {},
    /** The teach page's sending (ISSUE-DEC1.6-O188); null hides TEACH. */
    val onSeatTeach: ((SeatTeachRequest, (Boolean) -> Unit) -> Unit)? = null,
    /** A verdict on a seat event or a removed example (ISSUE-DEC1.6-O188); null hides the buttons. */
    val onSeatVerdict: ((SeatVerdictRequest, (Boolean) -> Unit) -> Unit)? = null
)

/** The events and the alarms, for the Events list and the map's state strip (ISSUE-DEC1.2-O185). */
@Immutable
data class MonitorEventsState(
    val events: List<EventEntry> = emptyList(),
    val alarmBook: AlarmBook = AlarmBook(),
    /** The alarms whose condition still holds, marked `still active` in the Events list (ISSUE-NOV25.22-O147). */
    val activeAlarms: Set<AlarmType> = alarmBook.conditions
)

/** The Events list's, the state strip's and the chase's actions. */
class MonitorEventActions(
    val onClearEvents: () -> Unit = {},
    /** Sets the time the Graphs open around: an event's, or null for now (ISSUE-NOV15.6-O100 part 4). */
    val onShowGraphsAt: (timeMs: Long?) -> Unit = {},
    /** The chase command to the followed Sensor (ISSUE-DEC22.7-O264 stage 2) and whether it went out. */
    val onChaseCommand: (ChaseCommand, (Boolean) -> Unit) -> Unit = { _, sent -> sent(false) },
    /** The user's taps recorded as events (ISSUE-DEC27.10-O345): the state strip and the chase chip. */
    val onStripTap: (List<StateChip>, StripTap) -> Unit = { _, _ -> },
    val onChaseChipTap: (String) -> Unit = {}
)
