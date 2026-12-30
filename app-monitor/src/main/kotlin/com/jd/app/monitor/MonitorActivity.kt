package com.jd.app.monitor

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jd.core.network.ForensicIdentityManager
import com.jd.core.shared.ForensicIdentity
import com.jd.core.shared.SETTINGS_FOLDER
import com.jd.core.shared.activePlacement
import com.jd.core.ui.RevolutionTheme
import com.jd.core.ui.display
import com.jd.core.ui.enableAppEdgeToEdge
import com.jd.core.ui.texts
import dagger.hilt.android.AndroidEntryPoint
import org.osmdroid.config.Configuration
import javax.inject.Inject

/**
 * MonitorActivity: The primary UI for the Monitor (Watcher): the pairing screen, then the map screen
 * ([MonitorScreen]) under the alarm screen, wired to [MonitorViewModel].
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
        viewModel.fixes.refreshPermission()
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
                val relayUrl by viewModel.setup.relayUrl.collectAsStateWithLifecycle()
                val trail by viewModel.map.trail.collectAsStateWithLifecycle()
                val localTrail by viewModel.map.localTrail.collectAsStateWithLifecycle()
                val sensorPosition by viewModel.map.sensorPosition.collectAsStateWithLifecycle()
                val sensorMarkerLook by viewModel.map.sensorMarkerLook.collectAsStateWithLifecycle()
                val localMarkerLook by viewModel.map.localMarkerLook.collectAsStateWithLifecycle()
                val mapSpan by viewModel.map.mapSpan.collectAsStateWithLifecycle()
                val localHudState by viewModel.hud.local.collectAsStateWithLifecycle()
                val remoteHudState by viewModel.hud.remote.collectAsStateWithLifecycle()
                val localPosition by viewModel.map.localPosition.collectAsStateWithLifecycle()
                val locationPermissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestMultiplePermissions()
                ) { viewModel.fixes.refreshPermission() }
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
                val files = viewModel.files
                val saveSettingsFile = com.jd.core.ui.rememberGpsTrackerSaver(SETTINGS_FILE_MIME_TYPE, SETTINGS_FOLDER, files::exportSettings)
                val importLauncher = rememberLauncherForActivityResult(
                    com.jd.core.ui.OpenInGpsTrackerFolder(SETTINGS_FOLDER)
                ) { uri -> uri?.let(files::importSettings) }
                val saveTrailsFile = com.jd.core.ui.rememberGpsTrackerSaver(SETTINGS_FILE_MIME_TYPE, onSaved = files::saveTrails)
                val loadTrailsLauncher = rememberLauncherForActivityResult(
                    com.jd.core.ui.OpenInGpsTrackerFolder()
                ) { uri -> uri?.let(files::loadTrails) }
                // The daily trail archive's folder and the map's view of saved days (ISSUE-NOV25.22-O145).
                val archiveFolder by files.archiveFolder.collectAsStateWithLifecycle()
                val viewedDays by files.viewedDays.collectAsStateWithLifecycle()
                val archiveFolderLauncher = rememberLauncherForActivityResult(PickArchiveFolder()) { uri -> uri?.let(files::setArchiveFolder) }
                val dayFilesLauncher = rememberLauncherForActivityResult(PickDayFiles(PickDayFiles.folderDocument(archiveFolder))) { uris ->
                    if (uris.isNotEmpty()) files.viewDayFiles(uris)
                }
                val importSettings = remember(importLauncher) { { importLauncher.launch(arrayOf("*/*")) } } // The content is checked on reading.
                LaunchedEffect(Unit) {
                    files.transferMessages.collect {
                        android.widget.Toast.makeText(context, it.display(context.texts()), android.widget.Toast.LENGTH_LONG).show()
                    }
                }
                LaunchedEffect(Unit) {
                    files.dayFileProblems.collect { problems ->
                        dayFilesNotShownText(problems, context.texts())?.let {
                            android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_LONG).show()
                        }
                    }
                }

                val alerts = viewModel.alerts
                val alertSettings by alerts.alertSettings.collectAsStateWithLifecycle()
                val isSirenPlaying by alerts.isSirenPlaying.collectAsStateWithLifecycle()
                val alarmBook by alerts.alarms.collectAsStateWithLifecycle()
                val geofence by viewModel.map.geofence.collectAsStateWithLifecycle()
                val sensorSetup by alerts.sensorSetup.collectAsStateWithLifecycle()
                val duplicateSensor by viewModel.duplicateSensor.collectAsStateWithLifecycle()
                val driveQuestion by alerts.driveQuestionShown.collectAsStateWithLifecycle()
                val events by viewModel.events.entries.collectAsStateWithLifecycle()

                // A location grant starts the running session again from the screen, so it gains the location type (ISSUE-NOV27.2-O170).
                val hasLocationPermission by viewModel.fixes.hasLocationPermission.collectAsStateWithLifecycle()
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

                // The screen's actions, built once: they only reach the ViewModel, the pickers and the session service.
                val setup = viewModel.setup
                val map = viewModel.map
                val setupActions = remember(context, saveSettingsFile, importSettings, archiveFolderLauncher) {
                    MonitorSetupActions(
                        onReset = {
                            setup.clearTargetId()
                            context.stopService(Intent(context, MonitorSessionService::class.java))
                        },
                        onUpdateRelayUrl = setup::updateRelayUrl,
                        onUpdateMonitorId = setup::updateMonitorId,
                        onClearHomePoints = map::clearHomePoints,
                        onResetStats = setup::resetOperationalStatistics,
                        onFullInit = {
                            setup.triggerFullSystemReinitialization()
                            context.stopService(Intent(context, MonitorSessionService::class.java))
                        },
                        onBatterySetupOpened = ownGnss::requestBackgroundCheck,
                        onExportSettings = { saveSettingsFile(files.exportFileName()) },
                        onImportSettings = importSettings,
                        onPickArchiveFolder = { archiveFolderLauncher.launch(null) }
                    )
                }
                val mapActions = remember(saveTrailsFile, loadTrailsLauncher, dayFilesLauncher) {
                    MonitorMapActions(
                        onAddHomePoint = map::addHomePoint,
                        onRemoveHomePoint = map::removeHomePoint,
                        onSetGeofenceRadius = map::setGeofenceRadius,
                        onSaveTrails = { saveTrailsFile(files.suggestedTrailFileName()) },
                        onLoadTrails = { loadTrailsLauncher.launch(arrayOf("*/*")) }, // The content is checked on reading.
                        countTrailClear = map::countTrailClear,
                        onClearTrails = map::clearTrails,
                        onSetMapSpan = map::setMapSpan,
                        onViewDays = { dayFilesLauncher.launch(arrayOf("*/*")) }, // The content is checked on reading.
                        onCloseDayView = files::closeDayView,
                        onSpanDialog = { open -> if (open) map.mapSpanDialogOpened() else map.mapSpanDialogClosed() }
                    )
                }
                val alertActions = remember {
                    MonitorAlertActions(
                        onUpdateAlertSettings = alerts::updateAlertSettings,
                        onUpdateAlarmVolume = alerts::updateAlarmVolume,
                        onTestSiren = alerts::testSirenAudio,
                        onDriveQuestionAnswered = alerts::dismissDriveQuestion,
                        onSeatTeach = alerts::sendSeatTeach,
                        onSeatVerdict = alerts::sendSeatVerdict
                    )
                }
                val eventActions = remember {
                    MonitorEventActions(
                        onClearEvents = viewModel.events::clearEvents,
                        onShowGraphsAt = viewModel.pages::showGraphsAt,
                        onChaseCommand = viewModel.events::sendChaseCommand,
                        onStripTap = viewModel.events::recordStripTap,
                        onChaseChipTap = viewModel.events::recordChaseChipTap
                    )
                }

                if (pairing == null) {
                    // The stored pairing is not read yet; drawing the pairing screen here would flash it.
                } else if (trackerId == null) {
                    PairingWizard(
                        relayUrl = relayUrl,
                        monitorId = monitorId,
                        onPair = setup::setTargetId,
                        onUpdateRelayUrl = setup::updateRelayUrl,
                        onImportSettings = importSettings
                    )
                } else MapUnderAlarm(
                    // With the Red alert screen box unchecked, the alarm notification opens it (ISSUE-DEC6.1-O204).
                    isAlarmShown = alarmBook.pending.isNotEmpty() && alarmBook.isAlertScreenOn,
                    alarm = {
                        AlarmAlertScreen(
                            alarmBook.pending, trackerId, onAcknowledge = alerts::acknowledgeAlarms, onSilence = alerts::silenceSiren,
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
                        setup = MonitorSetupState(trackerId, monitorId, relayUrl, archiveFolder?.let(::archiveFolderName)),
                        localHudState = localHudState,
                        remoteHudState = remoteHudState,
                        setupActions = setupActions,
                        map = MonitorMapState(
                            localPosition = localPosition,
                            trail = trail,
                            localTrail = localTrail,
                            sensorPosition = sensorPosition,
                            sensorMarkerLook = sensorMarkerLook,
                            localMarkerLook = localMarkerLook,
                            geofence = geofence,
                            mapSpan = mapSpan,
                            viewedDays = viewedDays
                        ),
                        mapActions = mapActions,
                        alerts = MonitorAlertState(alertSettings, isSirenPlaying, sensorSetup, driveQuestion),
                        alertActions = alertActions,
                        events = MonitorEventsState(events, alarmBook, alarmBook.conditions),
                        eventActions = eventActions,
                        infoOverlay = { onClose, pageLinks -> MonitorInfoScreen(viewModel.pages, onClose, pageLinks) },
                        graphsOverlay = { onClose, pageLinks -> MonitorGraphsScreen(viewModel.pages, onClose, pageLinks) }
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
