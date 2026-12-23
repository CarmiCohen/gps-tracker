package com.jd.app.sensor

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.core.app.ActivityCompat
import com.jd.core.ui.findActivity
import com.jd.core.ui.permissionNeedsAppInfo
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import com.jd.core.ui.EVENTS_STATE_KEY
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jd.core.ui.HudState
import com.jd.core.ui.HudStatusBar
import com.jd.core.ui.RevolutionTheme
import com.jd.core.ui.enableAppEdgeToEdge
import com.jd.core.ui.StatusRed
import com.jd.core.ui.getAppVersionName
import com.jd.core.shared.SystemLogger
import com.jd.core.shared.ForensicIdentity
import com.jd.core.shared.RelayConfig
import com.jd.core.network.ForensicIdentityManager
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * AdminActivity: The "Admin Console" for the Sensor.
 * Updated Nov4.26: Added menu upper line with setup button and settings controls.
 */
@AndroidEntryPoint
class AdminActivity : ComponentActivity() {

    @Inject
    lateinit var identityManager: ForensicIdentityManager

    private val viewModel: SensorViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Opening the app, or bringing it back to the front, starts a stopped Sensor at once, behind the "System Idle"
        // screen, without the unlock tap (ISSUE-NOV12.6-O92, ISSUE-NOV18.0-O115); not after a rotation.
        lifecycle.addObserver(
            ServiceStartOnOpen(
                freshLaunch = savedInstanceState == null,
                canStart = { hasRequiredSensorPermissions(this) },
                start = {
                    SystemLogger.i("AdminActivity", "App opened: starting SensorService")
                    startSensorService(this)
                }
            )
        )
        enableAppEdgeToEdge()
        setContent {
            RevolutionTheme {
                // Back never closes the Sensor: screens deeper in register their own handlers (composed later,
                // so they win); at the top level the app only goes to the background.
                BackHandler { moveTaskToBack(true) }
                val trackerId by identityManager.selfId.collectAsStateWithLifecycle(initialValue = "LOADING...")
                val relayUrl by viewModel.relayUrl.collectAsStateWithLifecycle()
                val lastMonitorId by viewModel.lastMonitorId.collectAsStateWithLifecycle()
                val hudState by viewModel.hudState.collectAsStateWithLifecycle()
                val isServiceRunning by viewModel.isServiceRunning.collectAsStateWithLifecycle()
                val serviceUptimeText by viewModel.serviceUptimeText.collectAsStateWithLifecycle()
                val refusedAccess by viewModel.refusedAccess.collectAsStateWithLifecycle()
                val duplicateSensor by viewModel.duplicateSensor.collectAsStateWithLifecycle()
                val scope = rememberCoroutineScope()
                val context = LocalContext.current
                var initialAutoStartTriggered by rememberSaveable { mutableStateOf(false) }

                // The settings file (ISSUE-NOV10.8-O80) is saved straight to Download/GPS-Tracker/Settings
                // (ISSUE-DEC16.6-O248) by the one core-ui saver (SIMP-NOV19.3-S1).
                val saveSettingsFile = com.jd.core.ui.rememberGpsTrackerSaver(SETTINGS_FILE_MIME_TYPE, com.jd.core.shared.SETTINGS_FOLDER, viewModel::exportSettings)
                val importLauncher = rememberLauncherForActivityResult(
                    com.jd.core.ui.OpenInGpsTrackerFolder(com.jd.core.shared.SETTINGS_FOLDER)
                ) { uri -> uri?.let(viewModel::importSettings) }
                val exportSettings: () -> Unit = { saveSettingsFile(viewModel.exportFileName()) }
                LaunchedEffect(Unit) {
                    viewModel.transferMessages.collect { android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_LONG).show() }
                }

                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    var isLocked by rememberSaveable { mutableStateOf(true) }
                    var showSettings by rememberSaveable { mutableStateOf(false) }
                    var showAlertsOverlay by rememberSaveable { mutableStateOf(false) }
                    var showPhoneSetupOverlay by rememberSaveable { mutableStateOf(false) }
                    var showCleanSetupOverlay by rememberSaveable { mutableStateOf(false) }
                    var showEventsOverlay by rememberSaveable { mutableStateOf(false) }
                    var showInfoOverlay by rememberSaveable { mutableStateOf(false) }
                    var showGraphsOverlay by rememberSaveable { mutableStateOf(false) }
                    // The Events list keeps its period and selection while the Graphs of an event cover it
                    // (ISSUE-NOV15.6-O100 part 4); closing the list forgets them.
                    val overlayStates = rememberSaveableStateHolder()
                    val closeEvents = {
                        showEventsOverlay = false
                        overlayStates.removeState(EVENTS_STATE_KEY)
                    }
                    var showSetupDialog by rememberSaveable { mutableStateOf(false) }
                    // The pages' header icons: the page tapped replaces the open ones; Setup is the console's dialog.
                    val pageLinks = remember {
                        com.jd.core.ui.PageLinks(isMap = false, setupTint = com.jd.core.ui.SensorGreen) { page ->
                            showInfoOverlay = false
                            showGraphsOverlay = false
                            closeEvents()
                            when (page) {
                                com.jd.core.ui.MenuPage.MAIN -> Unit
                                com.jd.core.ui.MenuPage.SETUP -> showSetupDialog = true
                                com.jd.core.ui.MenuPage.EVENTS -> showEventsOverlay = true
                                com.jd.core.ui.MenuPage.INFO -> showInfoOverlay = true
                                com.jd.core.ui.MenuPage.GRAPHS -> {
                                    viewModel.showGraphsAt(null)
                                    showGraphsOverlay = true
                                }
                            }
                        }
                    }

                    val sensorBehaviour by viewModel.sensorBehaviour.collectAsStateWithLifecycle()
                    // Shown on the idle screen and the console, not over an overlay's header (ISSUE-DEC15.4-O243).
                    val duplicateBanner: @Composable () -> Unit = {
                        duplicateSensor?.let { notice ->
                            com.jd.core.ui.DuplicateSensorBanner(
                                notice = notice,
                                detail = "Their rows mix. Give this phone its own ID, or stop the other phone's Sensor.",
                                actionLabel = "Change ID",
                                onAction = {
                                    isLocked = false
                                    showSettings = true
                                }
                            )
                        }
                    }

                    if (isLocked) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clickable { isLocked = false },
                            contentAlignment = Alignment.Center
                        ) {
                            Text("System Idle", color = idleTextColor(MaterialTheme.colorScheme.onBackground))
                            Box(Modifier.align(Alignment.TopCenter)) { duplicateBanner() }
                        }
                    } else if (trackerId == ForensicIdentity.PENDING_ID) {
                        // A new Sensor sends nothing until its user chose its ID (ISSUE-DEC13.5-O237).
                        SensorIdChoiceScreen(
                            onStart = { id -> scope.launch { identityManager.setSelfId(id) } },
                            onImportSettings = { importLauncher.launch(arrayOf("*/*")) }
                        )
                    } else {
                        PermissionGuard {
                            // Needed when the permissions were granted only now; otherwise onCreate already started it.
                            LaunchedEffect(isServiceRunning) {
                                if (!initialAutoStartTriggered) {
                                    initialAutoStartTriggered = true
                                    if (!isServiceRunning) {
                                        SystemLogger.i("AdminActivity", "Auto-starting SensorService on launch...")
                                        startSensorService(context)
                                    }
                                }
                            }
                            // A service started at boot may be refused location and the microphone until the app is in the
                            // foreground: a start command from here lets it take both (ISSUE-NOV8.103-O60).
                            LaunchedEffect(isServiceRunning, refusedAccess) {
                                if (isServiceRunning && refusedAccess.isAny) {
                                    SystemLogger.i("AdminActivity", "App opened: letting SensorService take location and microphone")
                                    startSensorService(context)
                                }
                            }
                            // Each overlay's OverlayHeader handles Back: it closes the overlay (SIMP-NOV10.8-S1).
                            if (showInfoOverlay) {
                                val infoScreen by viewModel.infoScreen.collectAsStateWithLifecycle()
                                com.jd.core.ui.DeviceInfoOverlay(
                                    title = "SENSOR INFO",
                                    state = infoScreen,
                                    onClose = { showInfoOverlay = false },
                                    pageLinks = pageLinks
                                )
                            } else if (showGraphsOverlay) {
                                val graphScreen by viewModel.graphScreen.collectAsStateWithLifecycle()
                                val graphPeriod by viewModel.graphPeriod.collectAsStateWithLifecycle()
                                com.jd.core.ui.GraphsOverlay(
                                    title = "SENSOR GRAPHS",
                                    state = graphScreen,
                                    period = graphPeriod,
                                    onPeriod = viewModel::setGraphPeriod,
                                    onClose = { showGraphsOverlay = false },
                                    onNow = { viewModel.showGraphsAt(null) },
                                    pageLinks = pageLinks
                                )
                            } else if (showEventsOverlay) {
                                val events by viewModel.events.collectAsStateWithLifecycle()
                                overlayStates.SaveableStateProvider(EVENTS_STATE_KEY) {
                                    com.jd.core.ui.EventLogOverlay(
                                        events = events,
                                        showSource = false,
                                        onClear = viewModel::clearEvents,
                                        onClose = closeEvents,
                                        onShowGraphs = { timeMs ->
                                            viewModel.showGraphsAt(timeMs)
                                            showGraphsOverlay = true
                                        },
                                        pageLinks = pageLinks
                                    )
                                }
                            } else if (showAlertsOverlay) {
                                // Read-only: the Monitor sets the detection settings (ISSUE-NOV10.8-O83).
                                SensorBehaviourOverlay(
                                    behaviour = sensorBehaviour,
                                    onClose = { showAlertsOverlay = false }
                                )
                            } else if (showPhoneSetupOverlay) {
                                // The Sensor's own page: only what the Sensor needs, with live status (ISSUE-NOV10.8-O81).
                                SensorPhoneSetupOverlay(
                                    isServiceRunning = isServiceRunning,
                                    onClose = { showPhoneSetupOverlay = false }
                                )
                            } else if (showCleanSetupOverlay) {
                                com.jd.core.ui.CleanSetupOverlay(
                                    onResetStats = { viewModel.resetOperationalStatistics() },
                                    onFullInit = { viewModel.triggerFullSystemReinitialization() },
                                    onExportSettings = exportSettings,
                                    onImportSettings = { importLauncher.launch(arrayOf("*/*")) }, // The content is checked on reading.
                                    onClose = { showCleanSetupOverlay = false }
                                )
                            } else if (showSettings) {
                                SettingsOverlay(
                                    currentRelayUrl = relayUrl,
                                    onOpenAlertsSetup = { showAlertsOverlay = true },
                                    onOpenPhoneSetup = { showPhoneSetupOverlay = true },
                                    onOpenCleanSetup = { showCleanSetupOverlay = true },
                                    onClose = { showSettings = false },
                                    onLoadDefaults = { 
                                        scope.launch {
                                            identityManager.resetIdentity(ForensicIdentity.PREFIX_SENSOR)
                                        }
                                    },
                                    onSetCustomId = { customId ->
                                        scope.launch {
                                            identityManager.setSelfId(customId)
                                        }
                                    },
                                    onUpdateRelayUrl = { newUrl ->
                                        viewModel.updateRelayUrl(newUrl)
                                    }
                                )
                            } else Column(Modifier.fillMaxSize()) {
                                duplicateBanner()
                                SensorAdminConsole(
                                    hudState = hudState,
                                    isServiceRunning = isServiceRunning,
                                    serviceUptimeText = serviceUptimeText,
                                    trackerId = trackerId,
                                    lastMonitorId = lastMonitorId,
                                    relayUrl = relayUrl,
                                    onSettingsClick = { showSettings = true },
                                    onEventsClick = { showEventsOverlay = true },
                                    onInfoClick = { showInfoOverlay = true },
                                    onGraphsClick = {
                                        viewModel.showGraphsAt(null)
                                        showGraphsOverlay = true
                                    },
                                    onOpenPhoneSetup = { showPhoneSetupOverlay = true },
                                    showSetupDialog = showSetupDialog,
                                    onSetupDialog = { showSetupDialog = it }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

}

/** The type the file picker gives the exported settings file. */
const val SETTINGS_FILE_MIME_TYPE = "application/json"

/**
 * The locked screen's "System Idle": quiet, yet readable in a dark or light theme (ISSUE-DEC22.6-O262), so the text
 * color follows the theme's and is only dimmed.
 */
fun idleTextColor(onBackground: Color): Color = onBackground.copy(alpha = IDLE_TEXT_ALPHA)

const val IDLE_TEXT_ALPHA = 0.6f

/** Starts [SensorService], or sends a running one a new start command. */
fun startSensorService(context: android.content.Context) {
    val intent = Intent(context, SensorService::class.java)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        context.startForegroundService(intent)
    } else {
        context.startService(intent)
    }
}

/**
 * Asked together with the required permissions, but not required: without it the Sensor runs without noise
 * detection and its Info screen shows Microphone "Audio Denied" (ISSUE-NOV5.2-O11 Group 4).
 */
internal const val OPTIONAL_MICROPHONE_PERMISSION = Manifest.permission.RECORD_AUDIO

/**
 * Asked only on the Phone Setup page, and only on a phone whose light sensor can read 0 without measuring: the front
 * camera's exposure then tells darkness from a saturated sensor (ISSUE-DEC1.3-O187). Without it the last light is held.
 */
internal const val OPTIONAL_CAMERA_PERMISSION = Manifest.permission.CAMERA

/**
 * "Allow all the time" location: asked on its own after the required permissions (Android 11+ shows it only in the
 * app's location settings), but not required. With it, a Sensor restarted after a reboot tracks at once; without it,
 * tracking waits for a tap on its notification (ISSUE-NOV8.103-O60, user decision 2026-11-09). Before Android 10 every
 * location grant includes the background.
 */
@android.annotation.SuppressLint("InlinedApi") // A string constant, read only from Android 10 on.
internal fun hasBackgroundLocation(context: android.content.Context, sdkInt: Int = Build.VERSION.SDK_INT): Boolean =
    sdkInt < Build.VERSION_CODES.Q ||
        context.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED

internal fun getRequiredSensorPermissions(sdkInt: Int = Build.VERSION.SDK_INT): List<String> {
    return mutableListOf(
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.ACCESS_NETWORK_STATE
    ).apply {
        if (sdkInt >= Build.VERSION_CODES.TIRAMISU) {
            add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            add(Manifest.permission.FOREGROUND_SERVICE_LOCATION)
        }
    }
}

internal fun checkSensorPermissions(
    context: android.content.Context,
    permissions: List<String>,
    checker: (android.content.Context, String) -> Int = { ctx, perm -> ctx.checkSelfPermission(perm) }
): Boolean {
    return permissions.all {
        checker(context, it) == PackageManager.PERMISSION_GRANTED
    }
}

/**
 * The one check before any start of [SensorService]: the app, [BootReceiver] and the service itself use the same list,
 * so a receiver can no longer start a service that then stops itself (ISSUE-NOV12.6-O92).
 */
internal fun hasRequiredSensorPermissions(context: android.content.Context): Boolean =
    checkSensorPermissions(context, getRequiredSensorPermissions())

/**
 * After the guard's request: a required permission still refused with no rationale to show means Android no longer asks
 * for it, so the request showed nothing and only App info can grant it (ISSUE-DEC13.4-O236).
 */
internal fun guardNeedsAppInfo(stillRefused: List<String>, showRationale: (String) -> Boolean): Boolean =
    stillRefused.any { permissionNeedsAppInfo(granted = false, showRationale = showRationale(it)) }

/** The guard's names for the required permissions still missing (ISSUE-DEC13.4-O236). */
internal fun guardMissingLabels(missing: List<String>): List<String> = missing.map {
    when (it) {
        Manifest.permission.ACCESS_FINE_LOCATION -> "Precise location"
        Manifest.permission.POST_NOTIFICATIONS -> "Notifications"
        else -> it.substringAfterLast('.')
    }
}

@Composable
fun PermissionGuard(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val requiredPermissions = remember { getRequiredSensorPermissions() }
    fun refused() = requiredPermissions.filter { context.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }

    var stillRefused by remember { mutableStateOf(refused()) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                stillRefused = refused()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        stillRefused = refused()
        // A request Android no longer shows returns at once refused: then App info (ISSUE-DEC13.4-O236).
        val activity = context.findActivity()
        if (activity != null && guardNeedsAppInfo(stillRefused) { ActivityCompat.shouldShowRequestPermissionRationale(activity, it) }) {
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
        }
    }

    if (stillRefused.isNotEmpty()) {
        val missing = guardMissingLabels(stillRefused)
        Column(
            modifier = Modifier.fillMaxSize().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text("Permissions Required", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(12.dp))
            Text("Missing: ${missing.joinToString()}")
            Spacer(Modifier.height(8.dp))
            // The page names in the phone's system language (ISSUE-NOV25.22-O152).
            val names = com.jd.core.ui.rememberSettingsNames()
            Text(
                "Tap the button and allow each question. If Android no longer asks, App info opens: tap " +
                    "'${com.jd.core.ui.appInfoPermissionsRow(android.os.Build.MANUFACTURER, names)}'; " +
                    "under '${names[com.jd.core.shared.SettingsName.LOCATION]}' choose '${names[com.jd.core.shared.SettingsName.ALLOW_ALL_THE_TIME]}' " +
                    "and turn on '${names[com.jd.core.shared.SettingsName.USE_PRECISE_LOCATION]}'; " +
                    "allow '${names[com.jd.core.shared.SettingsName.NOTIFICATIONS]}'; then press Back until you return here."
            )
            Spacer(Modifier.height(16.dp))
            Button(onClick = { launcher.launch((requiredPermissions + OPTIONAL_MICROPHONE_PERMISSION).toTypedArray()) }) {
                Text("Grant Permissions")
            }
        }
    } else {
        content()
    }
}

@Composable
fun SettingsOverlay(
    currentRelayUrl: String,
    onOpenAlertsSetup: () -> Unit,
    onOpenPhoneSetup: () -> Unit,
    onOpenCleanSetup: () -> Unit,
    onClose: () -> Unit,
    onLoadDefaults: () -> Unit,
    onSetCustomId: (String) -> Unit,
    onUpdateRelayUrl: (String) -> Unit
) {
    var customId by rememberSaveable { mutableStateOf("") }
    var isError by rememberSaveable { mutableStateOf(false) }
    var relayUrlInput by rememberSaveable(currentRelayUrl) { mutableStateOf(currentRelayUrl) }
    var isRelayUrlError by rememberSaveable { mutableStateOf(false) }
    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(16.dp)
    ) {
        com.jd.core.ui.OverlayHeader(
            title = "CONFIGURATION",
            color = androidx.compose.material3.LocalContentColor.current,
            onClose = onClose,
            fontSize = MaterialTheme.typography.headlineSmall.fontSize
        )
        Spacer(modifier = Modifier.height(16.dp))

        // The Sensor makes no sound, so it has no siren page (ISSUE-NOV10.8-O82).
        Text("Alarming Setup", style = MaterialTheme.typography.titleMedium)
        Spacer(modifier = Modifier.height(8.dp))
        Button(
            onClick = onOpenAlertsSetup,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("DETECTION SETTINGS")
        }

        Spacer(modifier = Modifier.height(16.dp))
        Text("Device & Maintenance Setup", style = MaterialTheme.typography.titleMedium)
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onOpenPhoneSetup,
                modifier = Modifier.weight(1f)
            ) {
                Text("PHONE SETUP")
            }
            Button(
                onClick = onOpenCleanSetup,
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(containerColor = com.jd.core.ui.StatusRed)
            ) {
                Text("MAINTENANCE")
            }
        }

        Spacer(modifier = Modifier.height(20.dp))
        HorizontalDivider()
        Spacer(modifier = Modifier.height(20.dp))

        Text("Relay Server URL Setup", style = MaterialTheme.typography.titleMedium)
        Spacer(modifier = Modifier.height(8.dp))
        TextField(
            value = relayUrlInput,
            onValueChange = {
                relayUrlInput = it
                isRelayUrlError = it.isNotBlank() && !RelayConfig.isValid(it)
            },
            label = { Text("Relay URL") },
            isError = isRelayUrlError,
            supportingText = {
                if (isRelayUrlError) {
                    Text("Enter a full address starting with http://, https://, ws://, or wss://")
                }
            },
            modifier = Modifier.fillMaxWidth()
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = {
                    if (!isRelayUrlError && relayUrlInput.isNotBlank()) {
                        onUpdateRelayUrl(relayUrlInput.trim())
                    }
                },
                enabled = relayUrlInput.isNotBlank() && !isRelayUrlError,
                modifier = Modifier.weight(1f)
            ) {
                Text("APPLY RELAY URL")
            }
            OutlinedButton(
                onClick = {
                    val defaultUrl = RelayConfig.DEFAULT_URL
                    relayUrlInput = defaultUrl
                    onUpdateRelayUrl(defaultUrl)
                },
                modifier = Modifier.weight(1f)
            ) {
                Text("RESET DEFAULT")
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
        HorizontalDivider()
        Spacer(modifier = Modifier.height(24.dp))
        
        Text("Manual Device ID Setup", style = MaterialTheme.typography.titleMedium)
        Spacer(modifier = Modifier.height(8.dp))
        TextField(
            value = customId,
            onValueChange = { 
                customId = it
                isError = it.isNotEmpty() && !ForensicIdentity.isValid(it)
            },
            label = { Text("Enter Custom ID (Any non-blank chars)") },
            isError = isError,
            supportingText = {
                if (isError) {
                    Text("Device ID cannot be blank")
                }
            },
            modifier = Modifier.fillMaxWidth()
        )
        Button(
            onClick = {
                if (!isError && customId.isNotBlank()) {
                    onSetCustomId(customId)
                    onClose()
                }
            },
            enabled = customId.isNotBlank() && !isError,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
        ) {
            Text("APPLY CUSTOM ID")
        }

        Spacer(modifier = Modifier.height(32.dp))
        Button(
            onClick = { 
                onLoadDefaults()
                onClose()
            },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = StatusRed)
        ) {
            Text("LOAD FACTORY DEFAULTS")
        }
    }
}

@Composable
fun SensorAdminConsole(
    hudState: HudState,
    isServiceRunning: Boolean,
    serviceUptimeText: String,
    trackerId: String,
    /** The ID of the Monitor heard last, null while none was (ISSUE-NOV22.7-O135). */
    lastMonitorId: String?,
    relayUrl: String,
    onSettingsClick: () -> Unit,
    onEventsClick: () -> Unit,
    onInfoClick: () -> Unit,
    onGraphsClick: () -> Unit,
    onOpenPhoneSetup: () -> Unit,
    /** The Setup dialog, held by the caller so the pages' Setup icon opens it too. */
    showSetupDialog: Boolean,
    onSetupDialog: (Boolean) -> Unit
) {
    val context = LocalContext.current
    var showStopConfirmDialog by rememberSaveable { mutableStateOf(false) }
    val setupStatus by rememberSensorSetupStatus() // Live: the user may change it in the system settings.
    val isAllowedAllTheTime = setupStatus.backgroundLocation
    val setupMissing = setupStatus.missingCount(remember { sensorSetupItems() })

    Column {
        // Menu Upper Line: Setup, Events, Info and Graphs. No close X since ISSUE-NOV25.22-O151: Back sends the app to the
        // background, as the X did (ISSUE-NOV10.8-O76).
        // Events since ISSUE-NOV10.8-O84 Nov15.4, the detailed Info since Nov15.5, the Graphs since Nov15.6. The Sensor has
        // no map (user decision, 2026-11-12).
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
                // The Setup wrench in each app's own color: green here, purple on the Monitor (ISSUE-DEC16.6-O249).
                com.jd.core.ui.MenuBarIcon(Icons.Default.Build, "Setup", com.jd.core.ui.SensorGreen, { onSetupDialog(true) }, share)
                // One setup icon (ISSUE-NOV17.7-O109): the Settings screen opens from the Setup dialog's SETTINGS button.
                com.jd.core.ui.MenuBarIcon(Icons.AutoMirrored.Filled.List, "Events", com.jd.core.ui.BrandGold, onEventsClick, share)
                com.jd.core.ui.MenuBarIcon(Icons.Default.Info, "Info", com.jd.core.ui.InfoBlue, onInfoClick, share)
                com.jd.core.ui.MenuBarIcon(com.jd.core.ui.GraphsIcon, "Graphs", com.jd.core.ui.GraphsBrown, onGraphsClick, share)
                // This Sensor's STATIONARY / MOVING replaces the `SENSOR: T` header (Nov19.3); always whole (Nov19.5).
                com.jd.core.ui.SensorMotionLabel(trackerState = hudState.trackerState, active = true)
            }
        }

        HudStatusBar(hudState = hudState)
        
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "SENSOR ADMIN",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )

            Text(text = "ID: ${trackerId.take(12)}...", fontSize = 12.sp, color = Color.Gray)
            Text(text = "Relay URL: $relayUrl", fontSize = 12.sp, color = Color.Gray)
            Text(text = "Version: ${getAppVersionName(context)}", fontSize = 12.sp, color = Color.Gray)

            Spacer(modifier = Modifier.height(16.dp))

            // One line for all grants; the Phone Setup page holds the buttons (ISSUE-NOV10.8-O81).
            Button(
                onClick = onOpenPhoneSetup,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (setupMissing == 0) com.jd.core.ui.SensorGreen else com.jd.core.ui.BrandGold
                )
            ) {
                Text(phoneSetupLineText(setupMissing))
            }

            // The microphone and motion states are on the Info screen only (SIMP-NOV15.5-S1); this location line stays,
            // as Info does not show it.
            Text(
                text = backgroundLocationStatusText(isAllowedAllTheTime),
                fontSize = 12.sp,
                color = if (isAllowedAllTheTime) com.jd.core.ui.SensorGreen else com.jd.core.ui.BrandGold
            )

            Card(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (isServiceRunning) Color(0xFF0F291E) else Color(0xFF2C1518)
                )
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isServiceRunning) "SERVICE: RUNNING" else "SERVICE: STOPPED",
                            fontWeight = FontWeight.Bold,
                            color = if (isServiceRunning) com.jd.core.ui.SensorGreen else StatusRed,
                            fontSize = 14.sp
                        )
                        Text(
                            text = if (isServiceRunning) "Uptime: $serviceUptimeText" else "Background sensing paused",
                            fontSize = 12.sp,
                            color = Color.LightGray
                        )
                    }
                    if (isServiceRunning) {
                        Button(
                            onClick = { showStopConfirmDialog = true },
                            colors = ButtonDefaults.buttonColors(containerColor = StatusRed)
                        ) {
                            Text("STOP SERVICE")
                        }
                    } else {
                        Button(
                            onClick = { startSensorService(context) },
                            colors = ButtonDefaults.buttonColors(containerColor = com.jd.core.ui.SensorGreen)
                        ) {
                            Text("START SERVICE")
                        }
                    }
                }
            }
        }
    }

    if (showStopConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showStopConfirmDialog = false },
            title = { Text("Stop Sensor Service") },
            text = {
                Text("Are you sure you want to stop background sensing? The Sensor will stop collecting and transmitting location telemetry until the phone restarts, the app is updated, or the Sensor app is opened again.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showStopConfirmDialog = false
                        val stopIntent = Intent(context, SensorService::class.java).apply {
                            action = SensorService.ACTION_STOP_SERVICE
                        }
                        context.startService(stopIntent)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StatusRed)
                ) {
                    Text("STOP SERVICE")
                }
            },
            dismissButton = {
                TextButton(onClick = { showStopConfirmDialog = false }) {
                    Text("CANCEL")
                }
            }
        )
    }

    if (showSetupDialog) {
        AlertDialog(
            onDismissRequest = { onSetupDialog(false) },
            title = { Text("Sensor Setup") }, // The detailed Info has its own screen (ISSUE-NOV10.8-O84 part 2).
            text = {
                // IDs, URL and version only: every state is on the Info screen, its one place (SIMP-NOV15.5-S1).
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Sensor Device ID: $trackerId")
                    Text("Last Monitor ID: ${lastMonitorId ?: "none heard yet"}") // ISSUE-NOV22.7-O135
                    Text("Relay URL: $relayUrl")
                    Text("App Version: ${getAppVersionName(context)}")
                }
            },
            confirmButton = {
                Button(onClick = { onSetupDialog(false) }) {
                    Text("Close")
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        onSetupDialog(false)
                        onInfoClick()
                    }) {
                        Text("INFO")
                    }
                    TextButton(onClick = {
                        onSetupDialog(false)
                        onSettingsClick()
                    }) {
                        Text("SETTINGS")
                    }
                }
            }
        )
    }
}
