package com.jd.app.monitor

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.roundToInt
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.ui.platform.testTag
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import com.jd.core.ui.EVENTS_STATE_KEY
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import com.jd.core.shared.activePlacement
import androidx.compose.ui.semantics.semantics
import com.jd.core.ui.textResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jd.core.shared.SETTINGS_FOLDER
import com.jd.core.ui.CappedFontScale
import com.jd.core.ui.MaxTextSize
import com.jd.core.ui.cappedTextSize
import androidx.compose.ui.platform.LocalConfiguration
import com.jd.core.ui.HudState
import com.jd.core.ui.HudStatusBar
import com.jd.core.ui.hudColumns
import com.jd.core.ui.RevolutionTheme
import com.jd.core.ui.enableAppEdgeToEdge
import com.jd.core.ui.getAppVersionName
import com.jd.core.ui.display
import com.jd.core.ui.texts
import com.jd.core.shared.ForensicIdentity
import com.jd.core.shared.AlertSettings
import com.jd.core.shared.EventEntry
import com.jd.core.shared.GeofenceConfig
import com.jd.core.shared.RelayConfig
import com.jd.core.shared.SensorSetupReport
import com.jd.core.shared.withActivePlacement
import com.jd.core.network.ForensicIdentityManager
import javax.inject.Inject
import dagger.hilt.android.AndroidEntryPoint
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Polygon
import org.osmdroid.views.overlay.ScaleBarOverlay
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Polyline
import org.osmdroid.views.overlay.Marker

/**
 * MonitorActivity: The primary UI for the Monitor (Watcher).
 * Hardened with upper menu line, setup button, fixed SRV/GPS LEDs, map settings wheel, and map control buttons.
 */
@AndroidEntryPoint
class MonitorActivity : ComponentActivity() {

    private val viewModel: MonitorViewModel by viewModels()
    @Inject lateinit var identityManager: ForensicIdentityManager
    @Inject lateinit var screenTracker: MonitorScreenTracker
    @Inject lateinit var ownGnss: OwnGnss

    // Tells an alarm shown over the map that going back returns here (ISSUE-DEC24.11-O305).
    override fun onStart() {
        super.onStart()
        screenTracker.onMapStarted()
    }

    override fun onStop() {
        super.onStop()
        screenTracker.onMapStopped(screenOn = getSystemService(android.os.PowerManager::class.java)?.isInteractive != false)
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshLocationPermission()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        Configuration.getInstance().userAgentValue = packageName
        enableAppEdgeToEdge()

        setContent {
            RevolutionTheme(appColor = com.jd.core.ui.MonitorPurple) {
                // Back never closes the Monitor: screens deeper in register their own handlers (composed later,
                // so they win); at the top level the app only goes to the background.
                BackHandler { moveTaskToBack(true) }
                LaunchedEffect(Unit) {
                    identityManager.ensureIdentityGenerated(ForensicIdentity.PREFIX_MONITOR)
                }
                val pairing by viewModel.pairing.collectAsStateWithLifecycle()
                val trackerId = pairing?.trackerId
                // Null until the ID is read; the placeholder is only a screen text, never an ID (ISSUE-NOV25.22-O152).
                val storedMonitorId by viewModel.selfId.collectAsStateWithLifecycle(initialValue = null)
                val monitorId = storedMonitorId ?: stringResource(R.string.id_loading)
                val relayUrl by viewModel.relayUrl.collectAsStateWithLifecycle()
                val trail by viewModel.trail.collectAsStateWithLifecycle()
                val localTrail by viewModel.localTrail.collectAsStateWithLifecycle()
                val sensorPosition by viewModel.sensorPosition.collectAsStateWithLifecycle()
                val sensorMarkerLook by viewModel.sensorMarkerLook.collectAsStateWithLifecycle()
                val localMarkerLook by viewModel.localMarkerLook.collectAsStateWithLifecycle()
                val mapSpan by viewModel.mapSpan.collectAsStateWithLifecycle()
                val localHudState by viewModel.localHudState.collectAsStateWithLifecycle()
                val remoteHudState by viewModel.remoteHudState.collectAsStateWithLifecycle()
                val localPosition by viewModel.localPosition.collectAsStateWithLifecycle()
                val locationPermissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestMultiplePermissions()
                ) { viewModel.refreshLocationPermission() }
                LaunchedEffect(Unit) {
                    // Alarm notifications need the notification permission from Android 13.
                    val notificationPermission = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                        arrayOf(android.Manifest.permission.POST_NOTIFICATIONS)
                    } else emptyArray()
                    locationPermissionLauncher.launch(MonitorLocationSource.LOCATION_PERMISSIONS + notificationPermission)
                }
                val context = LocalContext.current

                // The settings file (ISSUE-NOV10.8-O80) is saved straight to Download/GPS-Tracker/Settings (ISSUE-DEC16.6-O248)
                // and the map's trail file (ISSUE-NOV17.7-O107) to Download/GPS-Tracker, by the one core-ui saver (SIMP-NOV19.3-S1).
                val saveSettingsFile = com.jd.core.ui.rememberGpsTrackerSaver(SETTINGS_FILE_MIME_TYPE, SETTINGS_FOLDER, viewModel::exportSettings)
                val importLauncher = rememberLauncherForActivityResult(
                    com.jd.core.ui.OpenInGpsTrackerFolder(SETTINGS_FOLDER)
                ) { uri -> uri?.let(viewModel::importSettings) }
                val exportSettings: () -> Unit = { saveSettingsFile(viewModel.exportFileName()) }
                val saveTrailsFile = com.jd.core.ui.rememberGpsTrackerSaver(SETTINGS_FILE_MIME_TYPE, onSaved = viewModel::saveTrails)
                val loadTrailsLauncher = rememberLauncherForActivityResult(
                    com.jd.core.ui.OpenInGpsTrackerFolder()
                ) { uri -> uri?.let(viewModel::loadTrails) }
                val saveTrails: () -> Unit = { saveTrailsFile(viewModel.suggestedTrailFileName()) }
                // The daily trail archive's folder and the map's view of saved days (ISSUE-NOV25.22-O145).
                val archiveFolder by viewModel.archiveFolder.collectAsStateWithLifecycle()
                val viewedDays by viewModel.viewedDays.collectAsStateWithLifecycle()
                val archiveFolderLauncher = rememberLauncherForActivityResult(PickArchiveFolder()) { uri -> uri?.let(viewModel::setArchiveFolder) }
                val dayFilesLauncher = rememberLauncherForActivityResult(PickDayFiles(PickDayFiles.folderDocument(archiveFolder))) { uris ->
                    if (uris.isNotEmpty()) viewModel.viewDayFiles(uris)
                }
                val importSettings = { importLauncher.launch(arrayOf("*/*")) } // The content is checked on reading.
                LaunchedEffect(Unit) {
                    viewModel.transferMessages.collect {
                        android.widget.Toast.makeText(context, it.display(context.texts()), android.widget.Toast.LENGTH_LONG).show()
                    }
                }
                LaunchedEffect(Unit) {
                    viewModel.dayFileProblems.collect { problems ->
                        dayFilesNotShownText(problems, context.texts())?.let {
                            android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_LONG).show()
                        }
                    }
                }

                val alertSettings by viewModel.alertSettings.collectAsStateWithLifecycle()
                val isSirenPlaying by viewModel.isSirenPlaying.collectAsStateWithLifecycle()
                val alarmBook by viewModel.alarms.collectAsStateWithLifecycle()
                val geofence by viewModel.geofence.collectAsStateWithLifecycle()
                val sensorSetup by viewModel.sensorSetup.collectAsStateWithLifecycle()
                val duplicateSensor by viewModel.duplicateSensor.collectAsStateWithLifecycle()
                val driveQuestion by viewModel.driveQuestionShown.collectAsStateWithLifecycle()
                val events by viewModel.events.collectAsStateWithLifecycle()

                // A location grant starts the running session again from the screen, so it gains the location type (ISSUE-NOV27.2-O170).
                val hasLocationPermission by viewModel.hasLocationPermission.collectAsStateWithLifecycle()
                LaunchedEffect(pairing, hasLocationPermission) {
                    val serviceIntent = Intent(context, MonitorSessionService::class.java)
                    when (sessionCommandFor(pairing)) {
                        SessionCommand.START ->
                            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                                context.startForegroundService(serviceIntent)
                            } else {
                                context.startService(serviceIntent)
                            }
                        SessionCommand.STOP -> context.stopService(serviceIntent)
                        null -> Unit
                    }
                }

                if (pairing == null) {
                    // The stored pairing is not read yet; drawing the pairing screen here would flash it.
                } else if (trackerId == null) {
                    PairingWizard(
                        relayUrl = relayUrl,
                        monitorId = monitorId,
                        onPair = { id -> viewModel.setTargetId(id) },
                        onUpdateRelayUrl = { url -> viewModel.updateRelayUrl(url) },
                        onImportSettings = importSettings
                    )
                } else MapUnderAlarm(
                    // With the Red alert screen box unchecked, the alarm notification opens it (ISSUE-DEC6.1-O204).
                    isAlarmShown = alarmBook.pending.isNotEmpty() && alarmBook.isAlertScreenOn,
                    alarm = {
                        AlarmAlertScreen(
                            alarmBook.pending, trackerId, onAcknowledge = viewModel::acknowledgeAlarms, onSilence = viewModel::silenceSiren,
                            seat = alertSettings.activePlacement().type
                        )
                    }
                ) { Column(Modifier.fillMaxSize()) {
                    // Above the map and its overlays, so it never covers an overlay's header (ISSUE-DEC15.4-O243).
                    duplicateSensor?.let { notice ->
                        com.jd.core.ui.DuplicateSensorBanner(
                            notice = notice,
                            detail = stringResource(R.string.duplicate_sensor_detail)
                        )
                    }
                    MonitorScreen(
                        localHudState = localHudState,
                        remoteHudState = remoteHudState,
                        localPosition = localPosition,
                        trackerId = trackerId,
                        monitorId = monitorId,
                        relayUrl = relayUrl,
                        trail = trail,
                        localTrail = localTrail,
                        sensorPosition = sensorPosition,
                        sensorMarkerLook = sensorMarkerLook,
                        localMarkerLook = localMarkerLook,
                        alertSettings = alertSettings,
                        isSirenPlaying = isSirenPlaying,
                        sensorSetup = sensorSetup,
                        onSeatTeach = viewModel::sendSeatTeach,
                        onChaseCommand = viewModel::sendChaseCommand,
                        onStripTap = viewModel::recordStripTap,
                        onChaseChipTap = viewModel::recordChaseChipTap,
                        onSpanDialog = { open -> if (open) viewModel.mapSpanDialogOpened() else viewModel.mapSpanDialogClosed() },
                        onSeatVerdict = viewModel::sendSeatVerdict,
                        driveQuestion = driveQuestion,
                        onDriveQuestionAnswered = viewModel::dismissDriveQuestion,
                        events = events,
                        activeAlarms = alarmBook.conditions,
                        alarmBook = alarmBook,
                        onClearEvents = viewModel::clearEvents,
                        infoOverlay = { onClose, pageLinks -> MonitorInfoScreen(viewModel, onClose, pageLinks) },
                        graphsOverlay = { onClose, pageLinks -> MonitorGraphsScreen(viewModel, onClose, pageLinks) },
                        onShowGraphsAt = viewModel::showGraphsAt,
                        onUpdateAlertSettings = { viewModel.updateAlertSettings(it) },
                        onUpdateAlarmVolume = { viewModel.updateAlarmVolume(it) },
                        onTestSiren = { viewModel.testSirenAudio() },
                        onBatterySetupOpened = ownGnss::requestBackgroundCheck,
                        onReset = { 
                            viewModel.clearTargetId()
                            context.stopService(Intent(context, MonitorSessionService::class.java))
                        },
                        onUpdateRelayUrl = { url -> viewModel.updateRelayUrl(url) },
                        onUpdateMonitorId = viewModel::updateMonitorId,
                        onClearHomePoints = viewModel::clearHomePoints,
                        geofence = geofence,
                        onAddHomePoint = viewModel::addHomePoint,
                        onRemoveHomePoint = viewModel::removeHomePoint,
                        onSetGeofenceRadius = viewModel::setGeofenceRadius,
                        onResetStats = { viewModel.resetOperationalStatistics() },
                        onFullInit = {
                            viewModel.triggerFullSystemReinitialization()
                            context.stopService(Intent(context, MonitorSessionService::class.java))
                        },
                        onExportSettings = exportSettings,
                        onImportSettings = importSettings,
                        onSaveTrails = saveTrails,
                        onLoadTrails = { loadTrailsLauncher.launch(arrayOf("*/*")) }, // The content is checked on reading.
                        countTrailClear = viewModel::countTrailClear,
                        onClearTrails = viewModel::clearTrails,
                        mapSpan = mapSpan,
                        onSetMapSpan = viewModel::setMapSpan,
                        viewedDays = viewedDays,
                        onViewDays = { dayFilesLauncher.launch(arrayOf("*/*")) }, // The content is checked on reading.
                        onCloseDayView = viewModel::closeDayView,
                        archiveFolder = archiveFolder?.let(::archiveFolderName),
                        onPickArchiveFolder = { archiveFolderLauncher.launch(null) }
                    )
                } }
            }
        }
    }
}

/**
 * The red alarm screen while [isAlarmShown], otherwise the map. The map's saved choices (buttons hidden, overlays open)
 * are kept while the alarm replaces it, so it returns as it was left (ISSUE-DEC19.0-O257).
 */
@Composable
fun MapUnderAlarm(isAlarmShown: Boolean, alarm: @Composable () -> Unit, map: @Composable () -> Unit) {
    val keeper = rememberSaveableStateHolder()
    if (isAlarmShown) alarm() else keeper.SaveableStateProvider("map") { map() }
}

/** The type the file picker gives the exported settings file. */
const val SETTINGS_FILE_MIME_TYPE = "application/json"

private const val WORLD_ZOOM = 3.0

/** The space between the map's control buttons. */
private val MAP_BUTTON_GAP = 8.dp
private val MAP_BUTTON_SIZE = 50.dp

/** The largest text on the map in landscape, in sp at the normal font size (ISSUE-DEC24.10-O303). */
internal const val MAP_LANDSCAPE_MAX_TEXT_SP = 10f
private val MAP_BUTTONS_START = 8.dp

/** The lower button rows' bottom padding: just above the version name and the scale bar. */
internal val MAP_LOWER_BUTTONS_BOTTOM = 32.dp

internal const val MAP_VERSION_LABEL_TAG = "mapVersionLabel"

/** Start padding of the map's bottom panels, clear of the upper button rows (ISSUE-DEC13.2-O235). */
private val MAP_PANEL_START =
    MAP_BUTTONS_START + MAP_BUTTON_SIZE * MAP_BUTTON_UPPER_MAX_PER_ROW + MAP_BUTTON_GAP * (MAP_BUTTON_UPPER_MAX_PER_ROW - 1) + 8.dp

/** Bottom padding of the map's bottom panels while the buttons show: above the lower button rows. */
private val MAP_PANEL_BOTTOM = MAP_LOWER_BUTTONS_BOTTOM +
    MAP_BUTTON_SIZE * MAP_BUTTON_LOWER_ROWS.size + MAP_BUTTON_GAP * (MAP_BUTTON_LOWER_ROWS.size - 1) + 8.dp

/**
 * A map bottom panel (HOME's and RADIUS' editors, the saved days bar) at its place: above the lower button rows and
 * clear of the upper ones while the buttons show, else full width above the version name and the scale bar. Its font
 * scale is capped like the buttons', so a large system font does not break its words.
 */
@Composable
internal fun BoxScope.MapBottomPanel(
    buttonsVisible: Boolean,
    content: @Composable (Modifier) -> Unit
) {
    CappedFontScale {
        content(
            Modifier.align(Alignment.BottomCenter).padding(
                start = if (buttonsVisible) MAP_PANEL_START else MAP_BUTTONS_START,
                end = 8.dp,
                bottom = if (buttonsVisible) MAP_PANEL_BOTTOM else MAP_LOWER_BUTTONS_BOTTOM
            )
        )
    }
}

/** The geofence circle's alphas (0-255): a faint fill and a half-transparent edge (ISSUE-NOV17.7-O108; were 40 and 255). */
internal const val FENCE_FILL_ALPHA = 20
internal const val FENCE_OUTLINE_ALPHA = 160

/** The scale bar's distance from the map's right and bottom edges, in pixels. */
internal const val SCALE_BAR_OFFSET_PX = 24
private const val DEVICE_ZOOM = 18.0

@Composable
fun PairingWizard(
    relayUrl: String,
    /** This Monitor's own ID, which the Tracker ID must differ from (ISSUE-NOV22.7-O135). */
    monitorId: String,
    onPair: (String) -> Unit,
    onUpdateRelayUrl: (String) -> Unit,
    /** A reinstalled Monitor opens here, so the settings file is imported from here too (ISSUE-NOV10.8-O80). */
    onImportSettings: () -> Unit = {}
) {
    var text by rememberSaveable { mutableStateOf(ForensicIdentity.DEFAULT_TRACKER_ID) }
    var confirmImport by rememberSaveable { mutableStateOf(false) }
    if (confirmImport) {
        com.jd.core.ui.ImportSettingsDialog(
            onConfirm = {
                confirmImport = false
                onImportSettings()
            },
            onDismiss = { confirmImport = false }
        )
    }
    val pairingProblem = when {
        text.isEmpty() -> null
        !ForensicIdentity.isValid(text) -> stringResource(R.string.pairing_id_blank)
        ForensicIdentity.monitorIdProblem(monitorId, text) != null -> textResource(R.string.pairing_id_is_own, monitorId)
        else -> null
    }
    var relayUrlInput by rememberSaveable(relayUrl) { mutableStateOf(relayUrl) }
    var showRelayConfig by rememberSaveable { mutableStateOf(false) }
    val isRelayUrlValid = RelayConfig.isValid(relayUrlInput)

    // The theme's background and its content colour, so the plain texts read on it (ISSUE-DEC2.2-O190).
    Surface(Modifier.fillMaxSize().testTag(PAIRING_SCREEN_TAG), color = MaterialTheme.colorScheme.background) {
    // Centred while it fits, scrolled once the keyboard or the relay fields make it taller (ISSUE-DEC2.0-O189).
    BoxWithConstraints(Modifier.fillMaxSize()) {
    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight).padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(stringResource(R.string.pairing_welcome), style = MaterialTheme.typography.headlineMedium)
        Spacer(modifier = Modifier.height(16.dp))
        
        TextField(
            value = text,
            onValueChange = { text = it },
            label = { Text(stringResource(R.string.pairing_enter_id)) },
            isError = pairingProblem != null,
            supportingText = { pairingProblem?.let { Text(it) } },
            modifier = Modifier.fillMaxWidth()
        )
        
        Button(
            onClick = { if (pairingProblem == null && text.isNotEmpty()) onPair(text) },
            enabled = pairingProblem == null && text.isNotEmpty(),
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp)
        ) {
            Text(stringResource(R.string.pairing_pair))
        }

        Spacer(modifier = Modifier.height(16.dp))
        
        TextButton(onClick = { showRelayConfig = !showRelayConfig }) {
            Text(if (showRelayConfig) stringResource(R.string.pairing_hide_relay) else textResource(R.string.relay_url_value, relayUrl))
        }

        if (showRelayConfig) {
            Column(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                TextField(
                    value = relayUrlInput,
                    onValueChange = { relayUrlInput = it },
                    label = { Text(stringResource(R.string.pairing_relay_label)) },
                    isError = !isRelayUrlValid,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { onUpdateRelayUrl(relayUrlInput.trim()) },
                        enabled = isRelayUrlValid,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(stringResource(R.string.pairing_save_url))
                    }
                    OutlinedButton(
                        onClick = {
                            val defaultUrl = RelayConfig.DEFAULT_URL
                            relayUrlInput = defaultUrl
                            onUpdateRelayUrl(defaultUrl)
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(stringResource(R.string.pairing_reset_default))
                    }
                }
            }
        }

        OutlinedButton(
            onClick = { confirmImport = true },
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
        ) {
            Text(stringResource(com.jd.core.ui.R.string.clean_import))
        }

        Spacer(modifier = Modifier.height(24.dp))
        Text(text = textResource(R.string.pairing_version, getAppVersionName(LocalContext.current)), fontSize = 12.sp, color = Color.Gray)
    }
    }
    }
}

/** The pairing screen's test tag. */
const val PAIRING_SCREEN_TAG = "pairing_screen"

@Composable
fun MonitorScreen(
    localHudState: HudState,
    remoteHudState: HudState,
    localPosition: MapPosition?,
    trackerId: String,
    monitorId: String, 
    relayUrl: String,
    trail: List<TrailEntity>,
    localTrail: List<TrailEntity>,
    /** The Sensor's marker, from its whole stored trail: [trail] is cut to the map's SPAN (ISSUE-DEC3.3-O198). */
    sensorPosition: MapPosition? = newestKnownPosition(trail),
    /** Gray with a label once the position is old (ISSUE-DEC13.1-O233). */
    sensorMarkerLook: MarkerLook = MarkerLook(),
    localMarkerLook: MarkerLook = MarkerLook(),
    alertSettings: AlertSettings,
    isSirenPlaying: Boolean,
    onUpdateAlertSettings: (AlertSettings) -> Unit,
    onUpdateAlarmVolume: (Float) -> Unit,
    onTestSiren: () -> Unit,
    onReset: () -> Unit,
    onUpdateRelayUrl: (String) -> Unit,
    /** Sets this Monitor's own ID from the Setup dialog (ISSUE-NOV22.7-O135). */
    onUpdateMonitorId: (String) -> Unit = {},
    onClearHomePoints: () -> Unit = {},
    geofence: GeofenceConfig = GeofenceConfig(),
    onAddHomePoint: (lat: Double, lng: Double) -> Unit = { _, _ -> },
    onRemoveHomePoint: (index: Int) -> Unit = {},
    onSetGeofenceRadius: (meters: Double) -> Unit = {},
    onResetStats: () -> Unit = {},
    onFullInit: () -> Unit = {},
    /** Phone Setup's battery button tapped: the user may lift the background restriction (ISSUE-DEC26.5-O341). */
    onBatterySetupOpened: () -> Unit = {},
    /** The settings file's file pickers (ISSUE-NOV10.8-O80). */
    onExportSettings: () -> Unit = {},
    onImportSettings: () -> Unit = {},
    /** The map's trail file pickers and clear (ISSUE-NOV17.7-O107), the clear with a kept span (ISSUE-NOV27.1-O167). */
    onSaveTrails: () -> Unit = {},
    onLoadTrails: () -> Unit = {},
    countTrailClear: suspend (TrailClearChoice) -> TrailClearCount = { TrailClearCount(0, 0) },
    onClearTrails: (TrailClearChoice) -> Unit = {},
    /** The map's SPAN: how much of the trails is drawn (ISSUE-DEC3.1-O197). */
    mapSpan: MapSpanChoice = MapSpanChoice(),
    onSetMapSpan: (MapSpanChoice) -> Unit = {},
    /** The saved days shown instead of the live trails, and their picker and CLOSE (ISSUE-NOV25.22-O145). */
    viewedDays: List<ViewedDay> = emptyList(),
    onViewDays: () -> Unit = {},
    onCloseDayView: () -> Unit = {},
    /** The daily trail archive's folder as shown, null while none is picked, and its picker (ISSUE-NOV25.22-O145). */
    archiveFolder: String? = null,
    onPickArchiveFolder: () -> Unit = {},
    sensorSetup: SensorSetupReport? = null,
    events: List<EventEntry> = emptyList(),
    /** The alarms whose condition still holds, marked `still active` in the Events list (ISSUE-NOV25.22-O147). */
    activeAlarms: Set<AlarmType> = emptySet(),
    /** The alarms for the map's state strip (ISSUE-DEC1.2-O185). */
    alarmBook: AlarmBook = AlarmBook(),
    onClearEvents: () -> Unit = {},
    /** The detailed Info screen (ISSUE-NOV10.8-O84 part 2), given its close action and the header's page icons. */
    infoOverlay: @Composable (onClose: () -> Unit, pageLinks: com.jd.core.ui.PageLinks) -> Unit = { _, _ -> },
    /** The Graphs screen (ISSUE-NOV10.8-O84 part 3), given its close action and the header's page icons. */
    graphsOverlay: @Composable (onClose: () -> Unit, pageLinks: com.jd.core.ui.PageLinks) -> Unit = { _, _ -> },
    /** Sets the time the Graphs open around: an event's, or null for now (ISSUE-NOV15.6-O100 part 4). */
    onShowGraphsAt: (timeMs: Long?) -> Unit = {},
    /** The teach page's sending (ISSUE-DEC1.6-O188); null hides TEACH. */
    onSeatTeach: ((com.jd.core.shared.SeatTeachRequest, (Boolean) -> Unit) -> Unit)? = null,
    /** A verdict on a seat event or a removed example (ISSUE-DEC1.6-O188); null hides the buttons. */
    onSeatVerdict: ((com.jd.core.shared.SeatVerdictRequest, (Boolean) -> Unit) -> Unit)? = null,
    /** The after-drive question, null when none waits, and its answer (ISSUE-NOV26.0-O163 part 1). */
    driveQuestion: DriveEnd? = null,
    onDriveQuestionAnswered: () -> Unit = {},
    /** The chase command to the followed Sensor (ISSUE-DEC22.7-O264 stage 2) and whether it went out. */
    onChaseCommand: (com.jd.core.shared.ChaseCommand, (Boolean) -> Unit) -> Unit = { _, sent -> sent(false) },
    /** The user's taps recorded as events (ISSUE-DEC27.10-O345): the state strip, the chase chip, the SPAN dialog's open and close. */
    onStripTap: (List<StateChip>, StripTap) -> Unit = { _, _ -> },
    onChaseChipTap: (String) -> Unit = {},
    onSpanDialog: (open: Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    // Phone Setup item 1 (ISSUE-NOV29.36-O176): the request opens this app's Location permission page.
    val backgroundLocationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    // The map opens clean, its buttons behind the wheel (ISSUE-DEC22.6-O262).
    var isMapButtonsVisible by rememberSaveable { mutableStateOf(false) }
    // The FENCE button shows or hides the geofence circles (ISSUE-NOV17.7-O108); editing Home Points always shows them.
    var isFenceVisible by rememberSaveable { mutableStateOf(true) }
    // Jump and OUT markers each have a show/hide button, as before the split (ISSUE-NOV25.22-O149).
    var isJumpsVisible by rememberSaveable { mutableStateOf(true) }
    var isBreachesVisible by rememberSaveable { mutableStateOf(true) }
    // The pages over the map, Back closing the top one (ISSUE-DEC23.16-O271).
    val pages = com.jd.core.ui.rememberPageStack<MonitorPage>()
    // What the Sensor phone lacks, as the Sensor reports it (ISSUE-NOV10.8-O83 part 2).
    val setupTexts = com.jd.core.ui.rememberTexts()
    val setupWarnings = remember(sensorSetup, alertSettings.useMicrophone, setupTexts) {
        sensorSetupWarnings(sensorSetup, alertSettings, setupTexts)
    }
    var showSetupWarnings by rememberSaveable { mutableStateOf(false) }
    // The after-drive question's SEAT PLACEMENT opens that screen alone (ISSUE-NOV26.0-O163 part 1).
    var showPlacementsOverlay by rememberSaveable { mutableStateOf(false) }
    // The state strip opens the list on Alarms, the menu bar on Main (ISSUE-DEC1.2-O185).
    var eventsFilter by rememberSaveable { mutableStateOf(com.jd.core.shared.EventFilter.MAIN) }
    // The Events list keeps its period and selection while pages over it cover it (ISSUE-NOV15.6-O100 part 4);
    // closing the list forgets them.
    val overlayStates = rememberSaveableStateHolder()
    val isEventsOpen = MonitorPage.EVENTS in pages
    LaunchedEffect(isEventsOpen) { if (!isEventsOpen) overlayStates.removeState(EVENTS_STATE_KEY) }
    var isEditingRelayUrl by rememberSaveable { mutableStateOf(false) }
    var relayUrlInput by rememberSaveable(relayUrl) { mutableStateOf(relayUrl) }
    var isEditingMonitorId by rememberSaveable { mutableStateOf(false) }
    var monitorIdInput by rememberSaveable(monitorId) { mutableStateOf(monitorId) }
    var followMode by rememberSaveable { mutableStateOf(MapFollowMode.AUTO) }
    // Every control that unpairs asks first; only the dialog's confirm button runs the pending action
    // (Chapter 127; full re-initialization also unpairs, ISSUE-NOV8.2-O46).
    var pendingUnpair by rememberSaveable { mutableStateOf<UnpairAction?>(null) }
    val requestUnpair = { pendingUnpair = UnpairAction.UNPAIR }
    // Home Point editing (ISSUE-NOV8.13-O51): a map tap adds a point; a tapped point or its list row (ISSUE-NOV10.8-O85)
    // asks before it is removed.
    var isEditingHome by rememberSaveable { mutableStateOf(false) }
    // The home radius has its own panel and map button (ISSUE-DEC2.9-O193); one panel open at a time.
    var isEditingRadius by rememberSaveable { mutableStateOf(false) }
    var pendingHomeRemoval by rememberSaveable { mutableStateOf<Int?>(null) }
    val currentOnAddHomePoint by rememberUpdatedState(onAddHomePoint)
    var isClearTrailsPending by rememberSaveable { mutableStateOf(false) }
    var isSpanDialogOpen by rememberSaveable { mutableStateOf(false) }

    if (isSpanDialogOpen) {
        MapSpanDialog(choice = mapSpan, onChoice = onSetMapSpan, onDismiss = {
            isSpanDialogOpen = false
            onSpanDialog(false)
        })
    }

    if (isClearTrailsPending) {
        TrailClearDialog(
            countRows = countTrailClear,
            onClear = { choice ->
                isClearTrailsPending = false
                onClearTrails(choice)
            },
            onDismiss = { isClearTrailsPending = false }
        )
    }

    pendingHomeRemoval?.let { index ->
        AlertDialog(
            onDismissRequest = { pendingHomeRemoval = null },
            title = { Text(textResource(R.string.home_remove_title, index + 1)) },
            text = { Text(stringResource(R.string.home_remove_text)) },
            confirmButton = {
                Button(
                    onClick = {
                        pendingHomeRemoval = null
                        onRemoveHomePoint(index)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = com.jd.core.ui.StatusRed)
                ) { Text(stringResource(com.jd.core.ui.R.string.remove)) }
            },
            dismissButton = { TextButton(onClick = { pendingHomeRemoval = null }) { Text(stringResource(com.jd.core.ui.R.string.cancel)) } }
        )
    }

    if (showSetupWarnings) {
        // A list that became empty closes itself, and does not reopen with the next warning.
        if (setupWarnings.isEmpty()) SideEffect { showSetupWarnings = false }
        else SensorSetupWarningDialog(setupWarnings, onClose = { showSetupWarnings = false })
    }

    pendingUnpair?.let { action ->
        AlertDialog(
            onDismissRequest = { pendingUnpair = null },
            title = { Text(textResource(R.string.unpair_title, trackerId)) },
            text = { Text(stringResource(action.consequence)) },
            confirmButton = {
                Button(
                    onClick = {
                        pendingUnpair = null
                        when (action) {
                            UnpairAction.UNPAIR -> onReset()
                            UnpairAction.FULL_REINITIALIZATION -> onFullInit()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = com.jd.core.ui.StatusRed)
                ) {
                    Text(stringResource(action.confirmLabel))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingUnpair = null }) {
                    Text(stringResource(com.jd.core.ui.R.string.cancel))
                }
            }
        )
    }

    // The pages' header icons: the map closes every page, another page opens over the current one, so Back returns
    // to it (ISSUE-DEC23.16-O271); Setup is the map's dialog.
    val currentOnShowGraphsAt by rememberUpdatedState(onShowGraphsAt)
    val pageLinks = remember {
        com.jd.core.ui.PageLinks(isMap = true, setupTint = com.jd.core.ui.MonitorPurple) { page ->
            when (page) {
                com.jd.core.ui.MenuPage.MAIN -> pages.clear()
                com.jd.core.ui.MenuPage.SETUP -> pages.open(MonitorPage.SETUP)
                com.jd.core.ui.MenuPage.EVENTS -> {
                    if (MonitorPage.EVENTS !in pages) eventsFilter = com.jd.core.shared.EventFilter.MAIN
                    pages.open(MonitorPage.EVENTS)
                }
                com.jd.core.ui.MenuPage.INFO -> pages.open(MonitorPage.INFO)
                com.jd.core.ui.MenuPage.GRAPHS -> {
                    currentOnShowGraphsAt(null)
                    pages.open(MonitorPage.GRAPHS)
                }
            }
        }
    }

    // Each overlay's OverlayHeader handles Back: it closes the top page (SIMP-NOV10.8-S1, ISSUE-DEC23.16-O271).
    val closePage = { pages.back() }
    if (pages.top == MonitorPage.INFO) {
        infoOverlay(closePage, pageLinks)
        return
    }

    if (pages.top == MonitorPage.GRAPHS) {
        graphsOverlay(closePage, pageLinks)
        return
    }

    if (pages.top == MonitorPage.EVENTS) {
        overlayStates.SaveableStateProvider(EVENTS_STATE_KEY) {
            val spans = remember(events) { com.jd.core.shared.eventSpans(events) } // ISSUE-DEC23.19-O284
            com.jd.core.ui.EventLogOverlay(
                events = events,
                showSource = true,
                detailIds = remember(events) { sensorEventIds(events) + spans.detailIds }, // ISSUE-DEC23.18-O283, O284
                summaries = remember(events, activeAlarms) { spans.summaries + finishedAlarmTexts(events, activeAlarms) }, // SIMP-NOV25.0-S1, O284
                initialFilter = eventsFilter,
                onSeatVerdict = onSeatVerdict,
                onClear = onClearEvents,
                onClose = closePage,
                onShowGraphs = { timeMs ->
                    onShowGraphsAt(timeMs)
                    pages.open(MonitorPage.GRAPHS)
                },
                pageLinks = pageLinks
            )
        }
        return
    }

    if (showPlacementsOverlay) {
        com.jd.core.ui.AlertManagementOverlay(
            draftAlertSettings = alertSettings,
            onUpdateAlertSettings = onUpdateAlertSettings,
            onClose = { showPlacementsOverlay = false },
            startOnPlacements = true,
            teachEvents = events,
            onSeatTeach = onSeatTeach,
            onSeatVerdict = onSeatVerdict
        )
        return
    }

    driveQuestion?.let { drive ->
        com.jd.core.ui.DriveQuestionDialog(
            settings = alertSettings,
            parkedSinceText = clockText(drive.parkedSinceMs),
            onChoose = { placement ->
                onDriveQuestionAnswered()
                onUpdateAlertSettings(alertSettings.withActivePlacement(placement.id))
            },
            onOpenPlacements = {
                onDriveQuestionAnswered()
                showPlacementsOverlay = true
            },
            onKeep = onDriveQuestionAnswered
        )
    }

    if (pages.top == MonitorPage.ALERTS) {
        com.jd.core.ui.AlertManagementOverlay(
            draftAlertSettings = alertSettings,
            onUpdateAlertSettings = onUpdateAlertSettings,
            onClose = closePage,
            teachEvents = events,
            onSeatTeach = onSeatTeach,
            onSeatVerdict = onSeatVerdict,
            onOpenAlarmPage = { pages.open(MonitorPage.SOUND) }
        )
        return
    }

    if (pages.top == MonitorPage.SOUND) {
        com.jd.core.ui.AlarmSoundOverlay(
            draftAlertSettings = alertSettings,
            isSirenPlaying = isSirenPlaying,
            onUpdateAlertSettings = onUpdateAlertSettings,
            onUpdateAlarmVolume = onUpdateAlarmVolume,
            onTestSiren = onTestSiren,
            onClose = closePage
        )
        return
    }

    if (pages.top == MonitorPage.PHONE_SETUP) {
        com.jd.core.ui.PhoneSetupOverlay(
            homePointsCount = geofence.points.size,
            onOpenLocationSettings = {
                fun granted(permission: String) =
                    androidx.core.content.ContextCompat.checkSelfPermission(context, permission) == android.content.pm.PackageManager.PERMISSION_GRANTED
                val action = com.jd.core.ui.locationSetupAction(
                    android.os.Build.VERSION.SDK_INT,
                    hasLocation = MonitorLocationSource.LOCATION_PERMISSIONS.any(::granted),
                    hasBackgroundLocation = granted(android.Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                )
                when (action) {
                    com.jd.core.ui.LocationSetupAction.ASK_ALL_THE_TIME -> backgroundLocationLauncher.launch(android.Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                    com.jd.core.ui.LocationSetupAction.APP_INFO -> context.openSetupScreen(MonitorSetupScreen.APP_INFO)
                }
            },
            onOpenBatterySettings = {
                onBatterySetupOpened()
                context.openSetupScreen(MonitorSetupScreen.BATTERY_UNRESTRICTED)
            },
            onOpenNotificationSettings = { context.openSetupScreen(MonitorSetupScreen.NOTIFICATIONS) },
            onOpenDndSettings = { context.openSetupScreen(MonitorSetupScreen.DND_ACCESS) },
            // The item is shown on Android 14+ only, where this page exists.
            onOpenFullScreenIntentSettings = { context.openSetupScreen(MonitorSetupScreen.FULL_SCREEN_INTENT) },
            onOpenMap = {
                pages.clear()
                isEditingHome = true
            },
            onOpenAppInfo = { context.openSetupScreen(MonitorSetupScreen.APP_INFO) },
            onOpenSamsungBattery = { context.openSetupScreen(MonitorSetupScreen.SAMSUNG_BATTERY) },
            onOpenOverlaySettings = { context.openSetupScreen(MonitorSetupScreen.OVERLAY) },
            onOpenMiuiOtherPermissions = { context.openSetupScreen(MonitorSetupScreen.MIUI_OTHER_PERMISSIONS) },
            onClose = closePage
        )
        return
    }

    if (pages.top == MonitorPage.CLEAN) {
        com.jd.core.ui.CleanSetupOverlay(
            onClearHomePoints = onClearHomePoints,
            onExportSettings = onExportSettings,
            onImportSettings = onImportSettings,
            onResetStats = onResetStats,
            onFullInit = { pendingUnpair = UnpairAction.FULL_REINITIALIZATION },
            onClose = closePage
        )
        return
    }

    val mapView = remember {
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            // The map has its own IN/OUT buttons; osmdroid's would cover the Home Point editor (ISSUE-NOV8.13-O51).
            zoomController.setVisibility(org.osmdroid.views.CustomZoomButtonsController.Visibility.NEVER)
            controller.setZoom(WORLD_ZOOM)
        }
    }
    // A metric scale at the bottom right (ISSUE-NOV17.0-O101, user decision 2026-11-17); the overlays are rebuilt
    // below, so it is added again each time.
    val scaleBar = remember(mapView) {
        ScaleBarOverlay(mapView).apply {
            setUnitsOfMeasure(ScaleBarOverlay.UnitsOfMeasure.metric)
            setAlignBottom(true)
            setAlignRight(true)
            setScaleBarOffset(SCALE_BAR_OFFSET_PX, SCALE_BAR_OFFSET_PX)
        }
    }
    var hasZoomed by remember(mapView) { mutableStateOf(false) }
    // The map centers once per start or return to the foreground, not on every new position, so the user can pan
    // freely (Nov22.5). SENSOR and LOCAL still center on demand; the menu's Map icon is gone (Nov22.5, user request).
    var needsCenter by remember(mapView) { mutableStateOf(true) }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_START) needsCenter = true
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    // Viewing saved days replaces the live trails and hides the live markers (ISSUE-NOV25.22-O145).
    val isViewingDays = viewedDays.isNotEmpty()
    val viewedSensorRows = remember(viewedDays) { viewedDays.flatMap { day -> day.rows.filterNot { it.isLocalUser } } }
    val drawnTrail = if (isViewingDays) viewedSensorRows else trail
    val drawnSensorPosition = if (isViewingDays) null else sensorPosition
    val drawnLocalPosition = if (isViewingDays) null else localPosition
    // The Monitor phone's own trail in pieces too: its 1200 m cell fixes and fixes hours apart drew spikes (ISSUE-NOV26.29-O164).
    val localSegments = remember(localTrail, viewedDays) {
        if (isViewingDays) viewedDays.flatMap { day -> trailSegments(day.rows.filter { it.isLocalUser }) } else trailSegments(localTrail)
    }
    val breaches = remember(drawnTrail) { geofenceBreaches(drawnTrail) }
    val reminders = remember(events, drawnTrail) { breachReminders(events, drawnTrail) }
    val jumps = remember(drawnTrail) { gpsJumps(drawnTrail) }
    // Each viewed day in its own colour.
    val sensorPieces = remember(trail, viewedDays) {
        if (isViewingDays) {
            viewedDays.flatMapIndexed { i, day ->
                val color = VIEW_DAY_COLORS[i % VIEW_DAY_COLORS.size]
                sensorTrailPieces(day.rows.filterNot { it.isLocalUser }).map { it to color }
            }
        } else {
            sensorTrailPieces(trail).map { it to SENSOR_MARKER_COLOR }
        }
    }
    val mapCenter = resolveMapCenter(followMode, remoteHudState.isPeerActive, drawnSensorPosition, drawnLocalPosition)

    // Opening days centers on the newest of them.
    LaunchedEffect(viewedDays.map { it.label }) {
        val last = viewedDays.lastOrNull()?.rows?.lastOrNull() ?: return@LaunchedEffect
        mapView.controller.setCenter(GeoPoint(last.lat, last.lng))
    }

    LaunchedEffect(needsCenter, mapCenter != null) {
        val step = pendingCentering(needsCenter, hasZoomed, mapCenter) ?: return@LaunchedEffect
        if (step.zoomIn) {
            mapView.controller.setZoom(DEVICE_ZOOM)
            hasZoomed = true
        }
        mapView.controller.setCenter(GeoPoint(step.center.lat, step.center.lng))
        needsCenter = false
    }

    // Overlays
    LaunchedEffect(remoteHudState.isPeerActive, drawnTrail, drawnSensorPosition, localSegments, drawnLocalPosition, sensorPieces, geofence,
        isEditingHome, isEditingRadius, isFenceVisible, isJumpsVisible, isBreachesVisible, reminders, sensorMarkerLook, localMarkerLook) {
        mapView.overlays.clear()
        mapView.overlays.add(scaleBar)

        // Bottom overlay: taps that no marker takes add a Home Point while editing.
        mapView.overlays.add(MapEventsOverlay(object : MapEventsReceiver {
            override fun singleTapConfirmedHelper(p: GeoPoint): Boolean {
                if (!isEditingHome) return false
                currentOnAddHomePoint(p.latitude, p.longitude)
                return true
            }
            override fun longPressHelper(p: GeoPoint): Boolean = false
        }))

        geofence.points.forEachIndexed { index, home ->
            val center = GeoPoint(home.lat, home.lng)
            // FENCE hides only the circle; the Home marker stays (ISSUE-NOV17.7-O108).
            if (isFenceVisible || isEditingHome || isEditingRadius) mapView.overlays.add(Polygon(mapView).apply {
                points = Polygon.pointsAsCircle(center, geofence.radiusMeters)
                // More transparent, so the map under the fence stays readable (ISSUE-NOV17.7-O108).
                fillPaint.color = com.jd.core.ui.SensorGreen.copy(alpha = FENCE_FILL_ALPHA / 255f).toArgb()
                outlinePaint.color = com.jd.core.ui.SensorGreen.copy(alpha = FENCE_OUTLINE_ALPHA / 255f).toArgb()
                outlinePaint.strokeWidth = 3f
                setOnClickListener { _, _, _ -> false } // Taps inside the circle still reach the map.
            })
            mapView.overlays.add(Marker(mapView).apply {
                position = center
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                icon = homeMarkerIcon(context)
                title = context.texts().get(R.string.marker_home, index + 1)
                setOnMarkerClickListener { marker, _ ->
                    if (isEditingHome) pendingHomeRemoval = index else marker.showInfoWindow()
                    true
                }
            })
        }

        // OUT markers: where the tracker reported leaving every Home Point.
        if (isBreachesVisible) breaches.forEach { breach ->
            addAccuracyCircle(mapView, breach, BREACH_CIRCLE_COLOR)
            mapView.overlays.add(Marker(mapView).apply {
                position = GeoPoint(breach.lat, breach.lng)
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                icon = breachMarkerIcon(context)
                title = context.getString(R.string.marker_breach)
                snippet = java.text.DateFormat.getDateTimeInstance().format(java.util.Date(breach.timestamp))
            })
        }
        // The 5-minute reminders of a held breach, where the tracker was at each (ISSUE-DEC6.4-O209); with the OUT markers.
        if (isBreachesVisible) reminders.forEach { reminder ->
            mapView.overlays.add(Marker(mapView).apply {
                position = GeoPoint(reminder.row.lat, reminder.row.lng)
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                icon = reminderMarkerIcon(context)
                title = context.getString(R.string.marker_still_outside)
                snippet = java.text.DateFormat.getDateTimeInstance().format(java.util.Date(reminder.atMs))
            })
        }

        // Jump markers: fixes the tracker marked JUMP or OUTLIER, kept off the trail line (ISSUE-NOV25.22-O149, O153).
        if (isJumpsVisible) jumps.forEach { jump ->
            addAccuracyCircle(mapView, jump, JUMP_CIRCLE_COLOR)
            mapView.overlays.add(Marker(mapView).apply {
                position = GeoPoint(jump.lat, jump.lng)
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                icon = jumpMarkerIcon(context)
                title = context.texts().get(R.string.marker_jump, jump.status)
                snippet = context.getString(
                    R.string.marker_jump_snippet,
                    java.text.DateFormat.getDateTimeInstance().format(java.util.Date(jump.timestamp)), jump.accuracy.toInt()
                )
            })
        }

        localSegments.forEach { segment ->
            mapView.overlays.add(Polyline().apply {
                setPoints(segment.map { GeoPoint(it.lat, it.lng) })
                outlinePaint.color = MONITOR_MARKER_COLOR
                outlinePaint.strokeWidth = 4f
            })
        }

        drawnLocalPosition?.let { pos ->
            val localMarker = Marker(mapView).apply {
                position = GeoPoint(pos.lat, pos.lng)
                placeDeviceIcon(deviceMarkerIcon(context, MONITOR_MARKER_COLOR, localMarkerLook))
                title = context.getString(R.string.marker_local)
            }
            mapView.overlays.add(localMarker)
        }

        // One line per piece, so jumps, coarse fixes and outages draw no straight lines (ISSUE-NOV25.22-O153); in the
        // Sensor's dot color (SIMP-NOV17.6-S1), red while out of the home area (ISSUE-DEC6.4-O209).
        sensorPieces.forEach { (piece, color) ->
            mapView.overlays.add(Polyline().apply {
                setPoints(piece.points.map { GeoPoint(it.lat, it.lng) })
                outlinePaint.color = if (piece.isOutsideHome) OUTSIDE_HOME_TRAIL_COLOR else color
                outlinePaint.strokeWidth = 5f
            })
        }

        drawnSensorPosition?.let { latest ->
            val marker = Marker(mapView).apply {
                position = GeoPoint(latest.lat, latest.lng)
                placeDeviceIcon(deviceMarkerIcon(context, SENSOR_MARKER_COLOR, sensorMarkerLook))
                title = context.getString(R.string.marker_tracker)
            }
            mapView.overlays.add(marker)
        }

        mapView.invalidate()
    }

    // In landscape the map's short height keeps its text small (ISSUE-DEC24.10-O303).
    val isLandscape = LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    MaxTextSize(MAP_LANDSCAPE_MAX_TEXT_SP, enabled = isLandscape) {
    Scaffold(
        topBar = {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Menu Upper Line (Header Bar with Setup, Settings, and Actions)
                MonitorMenuBar(
                    onSetup = { pages.open(MonitorPage.SETUP) },
                    onEvents = {
                        eventsFilter = com.jd.core.shared.EventFilter.MAIN
                        pages.open(MonitorPage.EVENTS)
                    },
                    onInfo = { pages.open(MonitorPage.INFO) },
                    onGraphs = {
                        onShowGraphsAt(null)
                        pages.open(MonitorPage.GRAPHS)
                    }
                )
                // Line 1: Local Device Status, line 2: Sensor / Tracker Status; one set of cell widths keeps their
                // fields in columns (ISSUE-DEC24.3-O293).
                val hudColumns = hudColumns(listOf(localHudState, remoteHudState))
                HudStatusBar(hudState = localHudState, compact = true, columns = hudColumns)
                HudStatusBar(hudState = remoteHudState, compact = true, columns = hudColumns)
                if (setupWarnings.isNotEmpty()) {
                    SensorSetupWarningLine(setupWarnings.size, onClick = { showSetupWarnings = true })
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier.fillMaxSize().padding(padding)
        ) {
            AndroidView(
                factory = { mapView },
                modifier = Modifier.fillMaxSize()
            )
            
            MapVersionLabel(
                getAppVersionName(LocalContext.current),
                Modifier.align(androidx.compose.ui.AbsoluteAlignment.BottomLeft)
            )

            // The most important states at the top of the map, clear of the settings toggle (ISSUE-DEC1.2-O185).
            val stripNowMs by produceState(System.currentTimeMillis()) {
                while (true) {
                    kotlinx.coroutines.delay(1_000)
                    value = System.currentTimeMillis()
                }
            }
            // The last strip tap that opened Events: the recent chips before it are seen (ISSUE-DEC19.0-O255).
            var stripSeenAtMs by rememberSaveable { mutableStateOf(0L) }
            val texts = com.jd.core.ui.rememberTexts()
            val chips = remember(
                alarmBook, events, remoteHudState.trackerState, remoteHudState.isPeerActive, remoteHudState.isChaseMode,
                remoteHudState.isHomeBreached, remoteHudState.chaseCommand, stripNowMs, stripSeenAtMs, texts
            ) {
                stateChips(
                    alarmBook, events, remoteHudState.isPeerActive && remoteHudState.trackerState == "MOVING", stripNowMs, texts, stripSeenAtMs,
                    isChaseMode = remoteHudState.isChaseMode,
                    isHomeBreached = remoteHudState.isHomeBreached,
                    chaseCommand = remoteHudState.chaseCommand
                )
            }
            var showChaseDialog by remember { mutableStateOf(false) }
            if (showChaseDialog) {
                val chaseContext = LocalContext.current
                val notSent = stringResource(R.string.chase_not_sent)
                ChaseDialog(
                    current = remoteHudState.chaseCommand,
                    onChoose = { command ->
                        showChaseDialog = false
                        onChaseCommand(command) { sent ->
                            if (!sent) android.widget.Toast.makeText(chaseContext, notSent, android.widget.Toast.LENGTH_SHORT).show()
                        }
                    },
                    onDismiss = { showChaseDialog = false }
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(start = 8.dp, end = STATE_STRIP_END_GAP, top = 8.dp)
            ) {
                val stripContext = LocalContext.current
                StateStrip(chips, onTap = {
                    val target = stripTapTarget(alarmBook)
                    onStripTap(chips, target)
                    when (target) {
                        // The alarm screen closes itself once acknowledged (ISSUE-DEC17.7-O251).
                        StripTap.ALARM_SCREEN -> stripContext.startActivity(Intent(stripContext, AlarmOverlayActivity::class.java))
                        StripTap.EVENTS -> {
                            stripSeenAtMs = System.currentTimeMillis()
                            eventsFilter = com.jd.core.shared.EventFilter.ALARMS
                            pages.open(MonitorPage.EVENTS)
                        }
                    }
                }, onChaseTap = {
                    chips.firstOrNull { it.style.isChase }?.let { onChaseChipTap(it.label) }
                    showChaseDialog = true
                })
            }

            if (isViewingDays) {
                BackHandler(onBack = onCloseDayView)
                MapBottomPanel(isMapButtonsVisible) { placement ->
                    ViewedDaysBar(days = viewedDays, onAdd = onViewDays, onClose = onCloseDayView, modifier = placement)
                }
            } else if (sensorPosition == null) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.map_waiting), color = Color.Gray, fontWeight = FontWeight.Medium, fontSize = cappedTextSize(LocalTextStyle.current.fontSize))
                }
            }

            // Map Settings Wheel (Toggle Button)
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = 12.dp, top = 12.dp)
            ) {
                MapSettingsToggle(
                    isMapButtonsVisible = isMapButtonsVisible,
                    onToggle = { isMapButtonsVisible = !isMapButtonsVisible }
                )
            }

            // Map control buttons; a button whose mode or layer is on is drawn filled (ISSUE-DEC13.2-O235).
            if (isMapButtonsVisible) {
                val mapButton: @Composable (MapButton) -> Unit = { button ->
                    when (button) {
                        MapButton.ZOOM_IN -> MapToolButton(icon = MapZoomIcons.ZoomIn, label = stringResource(R.string.map_in), onClick = { mapView.controller.zoomIn() }, color = com.jd.core.ui.MapToolBrown, showLabel = false)
                        MapButton.ZOOM_OUT -> MapToolButton(icon = MapZoomIcons.ZoomOut, label = stringResource(R.string.map_out), onClick = { mapView.controller.zoomOut() }, color = com.jd.core.ui.MapToolBrown, showLabel = false)
                        MapButton.SENSOR -> MapToolButton(icon = Icons.Default.Place, label = stringResource(R.string.map_sensor), onClick = {
                            followMode = MapFollowMode.TRACKER
                            sensorPosition?.let { mapView.controller.setCenter(GeoPoint(it.lat, it.lng)) }
                        }, color = com.jd.core.ui.SensorGreen, selected = followMode == MapFollowMode.TRACKER)
                        MapButton.LOCAL -> MapToolButton(icon = Icons.Default.Person, label = stringResource(R.string.map_local), onClick = {
                            followMode = MapFollowMode.VIEWER
                            localPosition?.let { mapView.controller.setCenter(GeoPoint(it.lat, it.lng)) }
                        }, color = com.jd.core.ui.MonitorPurple, selected = followMode == MapFollowMode.VIEWER)
                        MapButton.HOME -> MapToolButton(
                            icon = Icons.Default.Home,
                            label = stringResource(R.string.map_home),
                            onClick = { isEditingHome = !isEditingHome; isEditingRadius = false },
                            color = com.jd.core.ui.SensorGreen,
                            selected = isEditingHome
                        )
                        MapButton.RADIUS -> MapToolButton(
                            label = stringResource(R.string.map_radius),
                            symbol = "↔",
                            onClick = { isEditingRadius = !isEditingRadius; isEditingHome = false },
                            color = com.jd.core.ui.SensorGreen,
                            selected = isEditingRadius
                        )
                        MapButton.FENCE -> MapToolButton(
                            label = stringResource(R.string.map_fence),
                            symbol = "◯",
                            onClick = { isFenceVisible = !isFenceVisible },
                            color = com.jd.core.ui.SensorGreen,
                            selected = isFenceVisible
                        )
                        MapButton.JUMPS -> MapToolButton(
                            label = stringResource(R.string.map_jumps),
                            symbol = "□",
                            onClick = { isJumpsVisible = !isJumpsVisible },
                            color = Color.Magenta,
                            selected = isJumpsVisible
                        )
                        MapButton.OUTS -> MapToolButton(
                            label = stringResource(R.string.map_outs),
                            symbol = "●",
                            onClick = { isBreachesVisible = !isBreachesVisible },
                            color = Color.Red,
                            selected = isBreachesVisible
                        )
                        // Filled while a trail is shortened or hidden, so the map is not taken for a lost trail.
                        MapButton.SPAN -> MapToolButton(
                            label = mapSpan.buttonLabel(com.jd.core.ui.rememberTexts()),
                            symbol = "◷",
                            onClick = {
                                isSpanDialogOpen = true
                                onSpanDialog(true)
                            },
                            color = com.jd.core.ui.SensorGreen,
                            selected = mapSpan.isActive
                        )
                        MapButton.DAYS -> MapToolButton(
                            label = stringResource(R.string.map_days),
                            symbol = "▦",
                            onClick = onViewDays,
                            color = Color(VIEW_DAY_COLORS[0]),
                            selected = isViewingDays
                        )
                        MapButton.LOAD -> MapToolButton(icon = TrailLoadIcon, label = stringResource(R.string.map_load), onClick = onLoadTrails, color = com.jd.core.ui.SensorGreen)
                        MapButton.SAVE -> MapToolButton(icon = TrailSaveIcon, label = stringResource(R.string.map_save), onClick = onSaveTrails, color = Color(0xFF6366F1))
                        MapButton.CLEAR -> MapToolButton(icon = Icons.Default.Delete, label = stringResource(R.string.map_clear), onClick = { isClearTrailsPending = true }, color = com.jd.core.ui.Rose500)
                    }
                }
                // Zoom and centering at the start edge's middle; the home area, markers and trails at the bottom,
                // just above the version name and the scale (ISSUE-DEC6.2-O206).
                MapButtonRows(MAP_BUTTON_UPPER_ROWS, mapButton, Modifier.align(Alignment.CenterStart).padding(start = MAP_BUTTONS_START))
                MapButtonRows(
                    MAP_BUTTON_LOWER_ROWS,
                    mapButton,
                    Modifier.align(Alignment.BottomStart).padding(start = MAP_BUTTONS_START, bottom = MAP_LOWER_BUTTONS_BOTTOM)
                )
            }

            if (isEditingHome) {
                BackHandler { isEditingHome = false }
                MapBottomPanel(isMapButtonsVisible) { placement ->
                    HomePointEditor(
                        geofence = geofence,
                        onRemovePoint = { pendingHomeRemoval = it },
                        onDone = { isEditingHome = false },
                        modifier = placement
                    )
                }
            }
            if (isEditingRadius) {
                BackHandler { isEditingRadius = false }
                MapBottomPanel(isMapButtonsVisible) { placement ->
                    HomeRadiusEditor(
                        radiusMeters = geofence.radiusMeters,
                        onSetRadius = onSetGeofenceRadius,
                        onDone = { isEditingRadius = false },
                        modifier = placement
                    )
                }
            }
        }
    }
    }

    if (pages.top == MonitorPage.SETUP) {
        AlertDialog(
            // No Close button: Back and a tap outside close it, as the overlays (ISSUE-NOV25.25-O157).
            onDismissRequest = {
                pages.back()
                isEditingRelayUrl = false
                isEditingMonitorId = false
                relayUrlInput = relayUrl
                monitorIdInput = monitorId
            },
            // In the Monitor's colour with the other pages' icons, as the pages' headers (ISSUE-DEC24.7-O297).
            title = { com.jd.core.ui.SetupDialogTitle(stringResource(R.string.setup_title), pageLinks) },
            text = {
                // Scrolls: on a small or large-font screen the dialog is taller than its room and clipped the last
                // button, UNPAIR (ISSUE-NOV18.9-O118).
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SetupPageButtons(pages)
                    // The pairing identities in one framed group, each with its own action (ISSUE-NOV25.25-O157).
                    SetupIdentityGroup {
                        // The Monitor's own ID is set here; the Sensor shows the one it heard last (ISSUE-NOV22.7-O135).
                        if (isEditingMonitorId) {
                            val problem = ForensicIdentity.monitorIdProblem(monitorIdInput, trackerId)
                            SetupEditField(
                                value = monitorIdInput,
                                onValueChange = { monitorIdInput = it },
                                label = stringResource(R.string.setup_edit_monitor_id),
                                problem = problem,
                                saveLabel = stringResource(R.string.setup_save_id),
                                onCancel = {
                                    monitorIdInput = monitorId
                                    isEditingMonitorId = false
                                },
                                onSave = {
                                    onUpdateMonitorId(monitorIdInput.trim())
                                    isEditingMonitorId = false
                                }
                            )
                        } else {
                            SetupIdentityRow(textResource(R.string.setup_monitor_id, monitorId), stringResource(R.string.setup_edit)) {
                                monitorIdInput = monitorId
                                isEditingMonitorId = true
                            }
                        }
                        // Unpairing asks first (ISSUE-NOV5.2-O15).
                        SetupIdentityRow(textResource(R.string.setup_sensor_id, trackerId), stringResource(R.string.setup_unpair), actionColor = com.jd.core.ui.StatusRed) {
                            pages.back()
                            requestUnpair()
                        }
                        if (isEditingRelayUrl) {
                            SetupEditField(
                                value = relayUrlInput,
                                onValueChange = { relayUrlInput = it },
                                label = stringResource(R.string.setup_edit_relay_url),
                                problem = if (RelayConfig.isValid(relayUrlInput)) null else stringResource(R.string.setup_relay_url_invalid),
                                saveLabel = stringResource(com.jd.core.ui.R.string.save),
                                onCancel = {
                                    relayUrlInput = relayUrl
                                    isEditingRelayUrl = false
                                },
                                onSave = {
                                    onUpdateRelayUrl(relayUrlInput.trim())
                                    isEditingRelayUrl = false
                                }
                            )
                        } else {
                            SetupIdentityRow(textResource(R.string.relay_url_value, relayUrl), stringResource(R.string.setup_edit)) {
                                relayUrlInput = relayUrl
                                isEditingRelayUrl = true
                            }
                        }
                    }
                    // The daily trail archive saves nothing until its folder is picked (ISSUE-NOV25.22-O145).
                    SetupIdentityGroup {
                        SetupIdentityRow(
                            textResource(R.string.setup_daily_trails, archiveFolder ?: stringResource(R.string.setup_daily_trails_not_saved)),
                            stringResource(if (archiveFolder == null) R.string.setup_choose else R.string.setup_change)
                        ) {
                            onPickArchiveFolder()
                        }
                    }
                    // The app's language is Android's per-app language, chosen in the Monitor's own dialog (ISSUE-DEC21.6-O259).
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                        val context = LocalContext.current
                        val language = com.jd.core.ui.appLanguage(context)
                        var showLanguageDialog by rememberSaveable { mutableStateOf(false) }
                        SetupIdentityGroup {
                            SetupIdentityRow(
                                com.jd.core.ui.languageLineText(language),
                                stringResource(R.string.setup_change),
                                modifier = Modifier.testTag(com.jd.core.ui.LANGUAGE_ROW_TAG)
                            ) {
                                showLanguageDialog = true
                            }
                        }
                        if (showLanguageDialog) {
                            com.jd.core.ui.LanguageDialog(
                                current = language,
                                onChoose = {
                                    showLanguageDialog = false
                                    if (it != language) com.jd.core.ui.setAppLanguage(context, it)
                                },
                                onDismiss = { showLanguageDialog = false }
                            )
                        }
                    }
                    Text(textResource(R.string.setup_app_version, getAppVersionName(LocalContext.current)))
                    // The relay state is on the Info screen and the SRV LED only (SIMP-NOV15.5-S1).
                    Text(sensorSetupStatusText(sensorSetup, setupWarnings.size, com.jd.core.ui.rememberTexts()))
                    Text(sensorBehaviourStatusText(sensorSetup, alertSettings.sensorRevision, com.jd.core.ui.rememberTexts()))
                }
            },
            confirmButton = {}
        )
    }
}

/** The Setup dialog's four page buttons, at its top so they are seen without scrolling (ISSUE-DEC24.5-O295). */
@Composable
private fun SetupPageButtons(pages: com.jd.core.ui.PageStack<MonitorPage>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { pages.open(MonitorPage.ALERTS) }, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.setup_alerts), fontSize = 10.sp)
            }
            Button(onClick = { pages.open(MonitorPage.SOUND) }, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.setup_siren), fontSize = 10.sp)
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { pages.open(MonitorPage.PHONE_SETUP) }, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.setup_phone), fontSize = 10.sp)
            }
            Button(
                onClick = { pages.open(MonitorPage.CLEAN) },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(containerColor = com.jd.core.ui.StatusRed)
            ) {
                Text(stringResource(R.string.setup_maintenance), fontSize = 10.sp)
            }
        }
    }
}

/** The Monitor's pages over the map; SETUP is its dialog, ALERTS to CLEAN the dialog's sub-pages (ISSUE-DEC23.16-O271). */
internal enum class MonitorPage { SETUP, ALERTS, SOUND, PHONE_SETUP, CLEAN, EVENTS, INFO, GRAPHS }

/** A framed group with a background for the Setup dialog's identities (ISSUE-NOV25.25-O157). */
@Composable
private fun SetupIdentityGroup(content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant, shape)
            .border(1.dp, MaterialTheme.colorScheme.outline, shape)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        content = content
    )
}

/** One identity line with its action button at the end; a long value wraps beside the button. */
@Composable
private fun SetupIdentityRow(
    text: String,
    action: String,
    modifier: Modifier = Modifier,
    actionColor: Color? = null,
    onAction: () -> Unit
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(text, modifier = Modifier.weight(1f))
        Button(
            onClick = onAction,
            colors = if (actionColor != null) ButtonDefaults.buttonColors(containerColor = actionColor)
            else ButtonDefaults.buttonColors(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
        ) {
            Text(action, fontSize = 10.sp)
        }
    }
}

/** An identity being edited in place: the field, then Cancel and Save (Save only while [problem] is null). */
@Composable
private fun SetupEditField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    problem: String?,
    saveLabel: String,
    onCancel: () -> Unit,
    onSave: () -> Unit
) {
    TextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        isError = problem != null,
        supportingText = { problem?.let { Text(it) } },
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = onCancel) { Text(stringResource(com.jd.core.ui.R.string.cancel)) }
        Button(onClick = onSave, enabled = problem == null) { Text(saveLabel) }
    }
}

@Composable
fun MonitorMenuBar(
    onSetup: () -> Unit,
    onEvents: () -> Unit,
    onInfo: () -> Unit,
    onGraphs: () -> Unit
) {
    // Events since ISSUE-NOV10.8-O84 Nov15.4, the detailed Info since Nov15.5, the Graphs since Nov15.6. One setup icon: unpairing
    // is the Setup dialog's UNPAIR button, no longer a gear (ISSUE-NOV17.7-O109). No close X since ISSUE-NOV25.22-O151:
    // Back on the map sends the app to the background, as the X did (ISSUE-NOV10.8-O76).
    Surface(
        color = Color.Black.copy(alpha = 0.85f),
        contentColor = Color.White
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Every icon gets an equal share of the width beside the label, all of it tappable (Nov19.5, user request).
            val share = Modifier.weight(1f)
            com.jd.core.ui.MenuBarIcon(Icons.Default.Build, stringResource(com.jd.core.ui.R.string.menu_setup), com.jd.core.ui.MonitorPurple, onSetup, share)
            com.jd.core.ui.MenuBarIcon(Icons.AutoMirrored.Filled.List, stringResource(com.jd.core.ui.R.string.menu_events), com.jd.core.ui.BrandGold, onEvents, share)
            com.jd.core.ui.MenuBarIcon(Icons.Default.Info, stringResource(com.jd.core.ui.R.string.menu_info), com.jd.core.ui.InfoBlue, onInfo, share)
            com.jd.core.ui.MenuBarIcon(com.jd.core.ui.GraphsIcon, stringResource(com.jd.core.ui.R.string.menu_graphs), com.jd.core.ui.GraphsBrown, onGraphs, share)
            // MOVING is a chip of the map's state strip (ISSUE-DEC1.2-O185).
        }
    }
}

@Composable
fun MapSettingsToggle(isMapButtonsVisible: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    val brown = com.jd.core.ui.MapToolBrown
    val backgroundColor = if (isMapButtonsVisible) brown else Color.Transparent
    val contentColor = if (isMapButtonsVisible) Color.White else brown

    Box(
        modifier = modifier
            .size(44.dp)
            .background(backgroundColor, RoundedCornerShape(8.dp))
            .border(2.dp, brown, RoundedCornerShape(8.dp))
            .clickable { onToggle() },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = if (isMapButtonsVisible) Icons.Default.Close else Icons.Default.Settings,
            contentDescription = stringResource(R.string.map_toggle_controls),
            tint = contentColor,
            modifier = Modifier.size(26.dp)
        )
    }
}

/**
 * The version name at the map's bottom left, opposite the scale (ISSUE-NOV17.0-O101); left also on a right-to-left
 * phone, where the osmdroid scale stays at the right. Its bottom is level with the scale bar's, and its font scale is
 * capped and its line height tight, so a large system font keeps it below the lower button rows (Dec16.5).
 */
@Composable
internal fun MapVersionLabel(versionName: String, modifier: Modifier = Modifier) {
    val bottom = with(androidx.compose.ui.platform.LocalDensity.current) { SCALE_BAR_OFFSET_PX.toDp() }
    CappedFontScale {
        Text(
            text = versionName,
            fontSize = cappedTextSize(10.sp),
            lineHeight = 12.sp,
            color = Color.DarkGray,
            modifier = modifier
                .absolutePadding(left = 8.dp, bottom = bottom)
                .testTag(MAP_VERSION_LABEL_TAG)
                .background(Color.White.copy(alpha = 0.7f), RoundedCornerShape(4.dp))
                .padding(horizontal = 4.dp, vertical = 1.dp)
        )
    }
}

/** [rows] of map buttons, each drawn by [button]. */
@Composable
private fun MapButtonRows(rows: List<List<MapButton>>, button: @Composable (MapButton) -> Unit, modifier: Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(MAP_BUTTON_GAP)) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(MAP_BUTTON_GAP)) { row.forEach { button(it) } }
        }
    }
}

/**
 * A map button: transparent with an outline, so the map shows through; filled with [color] while [selected],
 * so the chosen mode or shown layer is visible (ISSUE-DEC13.2-O235). Without [showLabel] the icon alone is drawn, larger,
 * and [label] only describes it (the zoom buttons, ISSUE-DEC22.6-O262).
 */
@Composable
fun MapToolButton(
    icon: ImageVector? = null,
    symbol: String? = null,
    label: String,
    onClick: () -> Unit,
    color: Color,
    selected: Boolean = false,
    showLabel: Boolean = true
) {
    val outline = com.jd.core.ui.MapToolBrown
    val contentColor = if (selected) Color.White else color
    CappedFontScale {
        Box(
            modifier = Modifier
                .size(MAP_BUTTON_SIZE)
                .background(if (selected) color else Color.Transparent, RoundedCornerShape(8.dp))
                .border(1.dp, outline, RoundedCornerShape(8.dp))
                .selectable(selected = selected, onClick = onClick)
                .then(if (showLabel) Modifier else Modifier.semantics { contentDescription = label }),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val iconSize = if (showLabel) 24.dp else 34.dp
                // A symbol is the button's icon: it keeps its size in landscape (ISSUE-DEC24.10-O303).
                if (symbol != null) Text(symbol, color = contentColor, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.height(26.dp))
                else if (icon != null) Icon(icon, null, tint = contentColor, modifier = Modifier.size(iconSize))
                if (showLabel) Text(label, color = if (selected) Color.White else outline, fontSize = cappedTextSize(8.sp), fontWeight = FontWeight.Bold)
            }
        }
    }
}

/**
 * Home Point editing panel: how to edit, the point count, and a list of the points with a remove button each
 * (ISSUE-NOV10.8-O85); the radius has its own panel, [HomeRadiusEditor] (ISSUE-DEC2.9-O193).
 * [onRemovePoint] only asks; the caller's dialog confirms.
 */
@Composable
fun HomePointEditor(
    geofence: GeofenceConfig,
    onRemovePoint: (Int) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Dragged by its header line, so it can be moved off the part of the map being edited (Nov22.5).
    var dragOffset by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    // Compact, so the map stays usable for tapping points and the map controls stay uncovered.
    Surface(
        modifier = modifier
            .offset { androidx.compose.ui.unit.IntOffset(dragOffset.x.roundToInt(), dragOffset.y.roundToInt()) }
            .fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = Color.Black.copy(alpha = 0.85f),
        contentColor = Color.White
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.pointerInput(Unit) {
                    detectDragGestures { change, amount ->
                        change.consume()
                        dragOffset += amount
                    }
                }
            ) {
                Text(
                    textResource(R.string.home_edit_count, geofence.points.size),
                    fontWeight = FontWeight.Bold,
                    color = com.jd.core.ui.SensorGreen,
                    fontSize = cappedTextSize(13.sp),
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onDone) { Text(stringResource(R.string.home_edit_done), fontSize = cappedTextSize(14.sp)) }
            }
            Text(stringResource(R.string.home_edit_hint), fontSize = cappedTextSize(11.sp), color = Color.LightGray)
            // At most about three rows high, scrolling beyond, so the map above stays free for tapping.
            Column(
                modifier = Modifier
                    .heightIn(max = 96.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                geofence.points.forEachIndexed { index, point ->
                    // At least 32 dp, taller when the coordinates wrap on a narrow screen (ISSUE-NOV18.9-O119).
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 32.dp)) {
                        // Left to right always: in a right-to-left locale the bidi algorithm reorders the number
                        // and the coordinates (seen on the A15).
                        Text(
                            homePointLabel(index, point),
                            fontSize = cappedTextSize(12.sp),
                            style = LocalTextStyle.current.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { onRemovePoint(index) }, modifier = Modifier.size(32.dp)) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = textResource(R.string.home_remove_point, index + 1),
                                tint = com.jd.core.ui.StatusRed
                            )
                        }
                    }
                }
            }
        }
    }
}

/** A Home Point's list row text: its number, as on the map marker, and its coordinates to five decimals (about 1 m). */
internal fun homePointLabel(index: Int, point: com.jd.core.shared.HomePoint): String =
    String.format(java.util.Locale.US, "%d.  %.5f, %.5f", index + 1, point.lat, point.lng)

/** A red dot, so an OUT marker cannot be mistaken for the tracker or a Home Point marker. */
private fun breachMarkerIcon(context: android.content.Context): android.graphics.drawable.Drawable =
    android.graphics.drawable.ShapeDrawable(android.graphics.drawable.shapes.OvalShape()).apply {
        val sizePx = (18 * context.resources.displayMetrics.density).toInt()
        paint.color = android.graphics.Color.RED
        intrinsicWidth = sizePx
        intrinsicHeight = sizePx
    }

/** A hollow magenta square, as the jump marker before the split (ISSUE-NOV25.22-O149). */
private fun jumpMarkerIcon(context: android.content.Context): android.graphics.drawable.Drawable {
    val density = context.resources.displayMetrics.density
    val sizePx = (12 * density).toInt()
    val bitmap = android.graphics.Bitmap.createBitmap(sizePx, sizePx, android.graphics.Bitmap.Config.ARGB_8888)
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        style = android.graphics.Paint.Style.STROKE
        color = android.graphics.Color.MAGENTA
        strokeWidth = 2f * density
    }
    val off = paint.strokeWidth / 2f
    android.graphics.Canvas(bitmap).drawRect(off, off, sizePx - off, sizePx - off, paint)
    return android.graphics.drawable.BitmapDrawable(context.resources, bitmap)
}

/** A hollow red ring, smaller than the OUT dot: a breach reminder (ISSUE-DEC6.4-O209). */
private fun reminderMarkerIcon(context: android.content.Context): android.graphics.drawable.Drawable {
    val density = context.resources.displayMetrics.density
    val sizePx = (14 * density).toInt()
    val bitmap = android.graphics.Bitmap.createBitmap(sizePx, sizePx, android.graphics.Bitmap.Config.ARGB_8888)
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        style = android.graphics.Paint.Style.STROKE
        color = android.graphics.Color.RED
        strokeWidth = 3f * density
    }
    android.graphics.Canvas(bitmap).drawCircle(sizePx / 2f, sizePx / 2f, sizePx / 2f - paint.strokeWidth / 2f, paint)
    return android.graphics.drawable.BitmapDrawable(context.resources, bitmap)
}

/** The Sensor's trail while out of the home area (ISSUE-DEC6.4-O209, the user's choice: red). */
private val OUTSIDE_HOME_TRAIL_COLOR = android.graphics.Color.RED

private const val JUMP_CIRCLE_COLOR = 0x60FF00FF
private const val BREACH_CIRCLE_COLOR = 0x60FF0000

/** A marked row's accuracy circle, outline only, that lets taps through (ISSUE-NOV25.22-O149). */
private fun addAccuracyCircle(mapView: MapView, row: TrailEntity, color: Int) {
    if (row.accuracy <= 0f) return
    mapView.overlays.add(Polygon(mapView).apply {
        points = Polygon.pointsAsCircle(GeoPoint(row.lat, row.lng), row.accuracy.toDouble())
        fillPaint.color = 0
        outlinePaint.color = color
        outlinePaint.strokeWidth = 2f
        setOnClickListener { _, _, _ -> false }
    })
}

/** Device colors of the HUD (HudStatusBar): purple for the Monitor, green for the Sensor (ISSUE-NOV19.2-O123). */
internal val MONITOR_MARKER_COLOR = com.jd.core.ui.MonitorPurple.toArgb()
internal val SENSOR_MARKER_COLOR = com.jd.core.ui.SensorGreen.toArgb()

/** An old position's dot (ISSUE-DEC13.1-O233). */
internal val STALE_MARKER_COLOR = android.graphics.Color.rgb(158, 158, 158)

internal const val DEVICE_DOT_SIZE_DP = 24

/** A device's dot and where its center lies in the icon (fractions), the point that sits on the position. */
internal class DeviceMarkerIcon(val drawable: android.graphics.drawable.BitmapDrawable, val anchorU: Float, val anchorV: Float)

private fun Marker.placeDeviceIcon(device: DeviceMarkerIcon) {
    icon = device.drawable
    setAnchor(device.anchorU, device.anchorV)
}

/**
 * A device's location: a dot inside a white ring with a dark edge, readable on any map tile; in the device [color]
 * while current, gray with the [look]'s label under it once old (ISSUE-DEC13.1-O233).
 */
internal fun deviceMarkerIcon(context: android.content.Context, color: Int, look: MarkerLook = MarkerLook()): DeviceMarkerIcon {
    val density = context.resources.displayMetrics.density
    val dotPx = (DEVICE_DOT_SIZE_DP * density).toInt()
    val label = look.label?.takeIf { look.isStale }
    val textPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 12 * density
        typeface = android.graphics.Typeface.DEFAULT_BOLD
        textAlign = android.graphics.Paint.Align.CENTER
    }
    val haloPx = 3 * density
    val textWidth = label?.let { textPaint.measureText(it) + 2 * haloPx } ?: 0f
    val width = maxOf(dotPx, kotlin.math.ceil(textWidth).toInt())
    val metrics = textPaint.fontMetrics
    val textHeight = if (label != null) kotlin.math.ceil(metrics.descent - metrics.ascent + 2 * density).toInt() else 0
    val height = dotPx + textHeight
    val bitmap = android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bitmap)
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    val cx = width / 2f
    val r = dotPx / 2f
    paint.color = android.graphics.Color.argb(160, 0, 0, 0)
    canvas.drawCircle(cx, r, r, paint)
    paint.color = android.graphics.Color.WHITE
    canvas.drawCircle(cx, r, r - 1.5f * density, paint)
    paint.color = if (look.isStale) STALE_MARKER_COLOR else color
    canvas.drawCircle(cx, r, r - 4.5f * density, paint)
    if (label != null) {
        // Dark text in a white halo, readable on any tile.
        val baseline = dotPx + 2 * density - metrics.ascent
        textPaint.style = android.graphics.Paint.Style.STROKE
        textPaint.strokeWidth = haloPx
        textPaint.color = android.graphics.Color.WHITE
        canvas.drawText(label, cx, baseline, textPaint)
        textPaint.style = android.graphics.Paint.Style.FILL
        textPaint.color = android.graphics.Color.rgb(66, 66, 66)
        canvas.drawText(label, cx, baseline, textPaint)
    }
    return DeviceMarkerIcon(android.graphics.drawable.BitmapDrawable(context.resources, bitmap), 0.5f, r / height)
}

/** The Home Point square's side: half the 20 dp it had up to Nov18.0 (ISSUE-NOV17.7-O104). */
internal const val HOME_MARKER_SIZE_DP = 10

/** A green square, so a Home Point cannot be mistaken for the tracker's dot or an OUT dot. */
internal fun homeMarkerIcon(context: android.content.Context): android.graphics.drawable.Drawable =
    android.graphics.drawable.ShapeDrawable(android.graphics.drawable.shapes.RectShape()).apply {
        val sizePx = (HOME_MARKER_SIZE_DP * context.resources.displayMetrics.density).toInt()
        paint.color = com.jd.core.ui.SensorGreen.toArgb()
        intrinsicWidth = sizePx
        intrinsicHeight = sizePx
    }


/** A Monitor action that unpairs the tracker, and what its confirmation dialog tells the user before it runs. */
internal enum class UnpairAction(val consequence: Int, val confirmLabel: Int) {
    UNPAIR(consequence = R.string.unpair_text, confirmLabel = R.string.unpair_button),
    FULL_REINITIALIZATION(consequence = R.string.reinit_text, confirmLabel = R.string.reinit_button)
}
