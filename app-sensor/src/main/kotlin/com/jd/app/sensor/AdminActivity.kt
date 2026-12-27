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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.jd.core.ui.Texts
import com.jd.core.ui.display
import com.jd.core.ui.rememberTexts
import com.jd.core.ui.textResource
import com.jd.core.ui.texts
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

    @Inject
    lateinit var serviceStatus: SensorServiceStatus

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
        // A Sensor screen in front lifts a phone's background rule on the satellite status (ISSUE-DEC26.5-O335).
        lifecycle.addObserver(LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> serviceStatus.setScreenInFront(true)
                Lifecycle.Event.ON_STOP -> serviceStatus.setScreenInFront(false)
                else -> Unit
            }
        })
        enableAppEdgeToEdge()
        setContent {
            RevolutionTheme(appColor = com.jd.core.ui.SensorGreen) {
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
                    viewModel.transferMessages.collect {
                        android.widget.Toast.makeText(context, it.display(context.texts()), android.widget.Toast.LENGTH_LONG).show()
                    }
                }

                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    var isLocked by rememberSaveable { mutableStateOf(true) }
                    // The pages over the console, Back closing the top one (ISSUE-DEC23.16-O271).
                    val pages = com.jd.core.ui.rememberPageStack<SensorPage>()
                    val closePage = { pages.back() }
                    // The Events list keeps its period and selection while pages over it cover it
                    // (ISSUE-NOV15.6-O100 part 4); closing the list forgets them.
                    val overlayStates = rememberSaveableStateHolder()
                    val isEventsOpen = SensorPage.EVENTS in pages
                    LaunchedEffect(isEventsOpen) { if (!isEventsOpen) overlayStates.removeState(EVENTS_STATE_KEY) }
                    // The pages' header icons: Home closes every page, another page opens over the current one, so
                    // Back returns to it (ISSUE-DEC23.16-O271); Setup is the console's dialog.
                    val pageLinks = remember {
                        com.jd.core.ui.PageLinks(isMap = false, setupTint = com.jd.core.ui.SensorGreen) { page ->
                            when (page) {
                                com.jd.core.ui.MenuPage.MAIN -> pages.clear()
                                com.jd.core.ui.MenuPage.SETUP -> pages.open(SensorPage.SETUP)
                                com.jd.core.ui.MenuPage.EVENTS -> pages.open(SensorPage.EVENTS)
                                com.jd.core.ui.MenuPage.INFO -> pages.open(SensorPage.INFO)
                                com.jd.core.ui.MenuPage.GRAPHS -> {
                                    viewModel.showGraphsAt(null)
                                    pages.open(SensorPage.GRAPHS)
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
                                detail = stringResource(R.string.sensor_duplicate_detail),
                                actionLabel = stringResource(R.string.sensor_change_id),
                                onAction = {
                                    isLocked = false
                                    pages.open(SensorPage.SETTINGS)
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
                            // A neutral hint under it, naming no Sensor: the hidden phone tells a stranger nothing (ISSUE-DEC27.12-O347).
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                val idleColor = idleTextColor(MaterialTheme.colorScheme.onBackground)
                                Text(stringResource(R.string.sensor_idle), color = idleColor)
                                Text(stringResource(R.string.sensor_idle_hint), color = idleColor, style = MaterialTheme.typography.bodySmall)
                            }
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
                            // Each overlay's OverlayHeader handles Back: it closes the top page (SIMP-NOV10.8-S1, O271).
                            val top = pages.top
                            if (top == SensorPage.INFO) {
                                val infoScreen by viewModel.infoScreen.collectAsStateWithLifecycle()
                                com.jd.core.ui.DeviceInfoOverlay(
                                    title = stringResource(R.string.sensor_info_title),
                                    state = infoScreen,
                                    onClose = closePage,
                                    pageLinks = pageLinks
                                )
                            } else if (top == SensorPage.GRAPHS) {
                                val graphScreen by viewModel.graphScreen.collectAsStateWithLifecycle()
                                com.jd.core.ui.GraphsOverlay(
                                    title = stringResource(R.string.sensor_graphs_title),
                                    state = graphScreen,
                                    onPeriod = viewModel::setGraphPeriod,
                                    onClose = closePage,
                                    onNow = { viewModel.showGraphsAt(null) },
                                    onWindow = viewModel::changeGraphWindow,
                                    pageLinks = pageLinks
                                )
                            } else if (top == SensorPage.EVENTS) {
                                val events by viewModel.events.collectAsStateWithLifecycle()
                                // ISSUE-DEC23.19-O284: a start and its end as one line.
                                val spans = remember(events) { com.jd.core.shared.eventSpans(events) }
                                overlayStates.SaveableStateProvider(EVENTS_STATE_KEY) {
                                    com.jd.core.ui.EventLogOverlay(
                                        events = events,
                                        showSource = false,
                                        detailIds = spans.detailIds,
                                        summaries = spans.summaries,
                                        onClear = viewModel::clearEvents,
                                        onClose = closePage,
                                        onShowGraphs = { timeMs ->
                                            viewModel.showGraphsAt(timeMs)
                                            pages.open(SensorPage.GRAPHS)
                                        },
                                        pageLinks = pageLinks
                                    )
                                }
                            } else if (top == SensorPage.ALERTS) {
                                // Read-only: the Monitor sets the detection settings (ISSUE-NOV10.8-O83).
                                SensorBehaviourOverlay(
                                    behaviour = sensorBehaviour,
                                    onClose = closePage
                                )
                            } else if (top == SensorPage.PHONE_SETUP) {
                                // The Sensor's own page: only what the Sensor needs, with live status (ISSUE-NOV10.8-O81).
                                SensorPhoneSetupOverlay(
                                    isServiceRunning = isServiceRunning,
                                    onClose = closePage,
                                    onBatteryOpened = serviceStatus::requestBackgroundCheck
                                )
                            } else if (top == SensorPage.CLEAN) {
                                com.jd.core.ui.CleanSetupOverlay(
                                    onResetStats = { viewModel.resetOperationalStatistics() },
                                    onFullInit = { viewModel.triggerFullSystemReinitialization() },
                                    onExportSettings = exportSettings,
                                    onImportSettings = { importLauncher.launch(arrayOf("*/*")) }, // The content is checked on reading.
                                    onClose = closePage
                                )
                            } else if (top == SensorPage.SETTINGS) {
                                SettingsOverlay(
                                    currentRelayUrl = relayUrl,
                                    onOpenAlertsSetup = { pages.open(SensorPage.ALERTS) },
                                    onOpenPhoneSetup = { pages.open(SensorPage.PHONE_SETUP) },
                                    onOpenCleanSetup = { pages.open(SensorPage.CLEAN) },
                                    onClose = closePage,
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
                                    onSettingsClick = { pages.open(SensorPage.SETTINGS) },
                                    onEventsClick = { pages.open(SensorPage.EVENTS) },
                                    onInfoClick = { pages.open(SensorPage.INFO) },
                                    onGraphsClick = {
                                        viewModel.showGraphsAt(null)
                                        pages.open(SensorPage.GRAPHS)
                                    },
                                    onOpenPhoneSetup = { pages.open(SensorPage.PHONE_SETUP) },
                                    showSetupDialog = top == SensorPage.SETUP,
                                    onSetupDialog = { if (it) pages.open(SensorPage.SETUP) else pages.back() },
                                    pageLinks = pageLinks
                                )
                            }
                        }
                    }
                }
            }
        }
    }

}

/**
 * The Sensor's pages over its console; SETUP is the console's dialog, SETTINGS opened from it, ALERTS to CLEAN the
 * Settings' sub-pages (ISSUE-DEC23.16-O271).
 */
internal enum class SensorPage { SETUP, SETTINGS, ALERTS, PHONE_SETUP, CLEAN, EVENTS, INFO, GRAPHS }

/** The type the file picker gives the exported settings file. */
const val SETTINGS_FILE_MIME_TYPE = "application/json"

/**
 * The locked screen's "System Idle": quiet, yet readable in a dark or light theme (ISSUE-DEC22.6-O262), so the text
 * color follows the theme's and is only dimmed.
 */
fun idleTextColor(onBackground: Color): Color = onBackground.copy(alpha = IDLE_TEXT_ALPHA)

const val IDLE_TEXT_ALPHA = 0.6f

/** The console's ID line: the whole ID, or its first [ADMIN_ID_MAX_CHARS] and an ellipsis when cut (ISSUE-DEC25.7-O318). */
internal fun adminIdText(id: String): String =
    if (id.length <= ADMIN_ID_MAX_CHARS) id else id.take(ADMIN_ID_MAX_CHARS) + "…"

internal const val ADMIN_ID_MAX_CHARS = 12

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
internal fun guardMissingLabels(missing: List<String>, texts: Texts): List<String> = missing.map {
    when (it) {
        Manifest.permission.ACCESS_FINE_LOCATION -> texts.get(R.string.sensor_permission_precise_location)
        Manifest.permission.POST_NOTIFICATIONS -> texts.get(R.string.sensor_permission_notifications)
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
        val texts = rememberTexts()
        val missing = guardMissingLabels(stillRefused, texts)
        Column(
            modifier = Modifier.fillMaxSize().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(stringResource(R.string.sensor_permissions_title), style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(12.dp))
            Text(texts.get(R.string.sensor_permissions_missing, missing.joinToString()))
            Spacer(Modifier.height(8.dp))
            // The page names in the phone's system language (ISSUE-NOV25.22-O152).
            val names = com.jd.core.ui.rememberSettingsNames()
            Text(
                texts.get(
                    R.string.sensor_permissions_text,
                    com.jd.core.ui.appInfoPermissionsRow(android.os.Build.MANUFACTURER, names),
                    names[com.jd.core.shared.SettingsName.LOCATION],
                    names[com.jd.core.shared.SettingsName.ALLOW_ALL_THE_TIME],
                    names[com.jd.core.shared.SettingsName.USE_PRECISE_LOCATION],
                    names[com.jd.core.shared.SettingsName.NOTIFICATIONS]
                )
            )
            Spacer(Modifier.height(16.dp))
            Button(onClick = { launcher.launch((requiredPermissions + OPTIONAL_MICROPHONE_PERMISSION).toTypedArray()) }) {
                Text(stringResource(R.string.sensor_permissions_grant))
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
            title = stringResource(R.string.sensor_configuration_title),
            color = androidx.compose.material3.LocalContentColor.current,
            onClose = onClose,
            fontSize = MaterialTheme.typography.headlineSmall.fontSize
        )
        Spacer(modifier = Modifier.height(16.dp))

        // The Sensor makes no sound, so it has no siren page (ISSUE-NOV10.8-O82).
        Text(stringResource(R.string.sensor_alarming_setup), style = MaterialTheme.typography.titleMedium)
        Spacer(modifier = Modifier.height(8.dp))
        Button(
            onClick = onOpenAlertsSetup,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(stringResource(R.string.sensor_detection_settings))
        }

        Spacer(modifier = Modifier.height(16.dp))
        Text(stringResource(R.string.sensor_device_maintenance_setup), style = MaterialTheme.typography.titleMedium)
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onOpenPhoneSetup,
                modifier = Modifier.weight(1f)
            ) {
                Text(stringResource(R.string.sensor_phone_setup_button))
            }
            Button(
                onClick = onOpenCleanSetup,
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(containerColor = com.jd.core.ui.StatusRed)
            ) {
                Text(stringResource(R.string.sensor_maintenance_button))
            }
        }

        Spacer(modifier = Modifier.height(20.dp))
        HorizontalDivider()
        Spacer(modifier = Modifier.height(20.dp))

        Text(stringResource(R.string.sensor_relay_setup), style = MaterialTheme.typography.titleMedium)
        Spacer(modifier = Modifier.height(8.dp))
        TextField(
            value = relayUrlInput,
            onValueChange = {
                relayUrlInput = it
                isRelayUrlError = it.isNotBlank() && !RelayConfig.isValid(it)
            },
            label = { Text(stringResource(R.string.sensor_relay_url_label)) },
            isError = isRelayUrlError,
            supportingText = {
                if (isRelayUrlError) {
                    Text(stringResource(R.string.sensor_relay_url_invalid))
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
                Text(stringResource(R.string.sensor_apply_relay_url))
            }
            OutlinedButton(
                onClick = {
                    val defaultUrl = RelayConfig.DEFAULT_URL
                    relayUrlInput = defaultUrl
                    onUpdateRelayUrl(defaultUrl)
                },
                modifier = Modifier.weight(1f)
            ) {
                Text(stringResource(R.string.sensor_reset_default))
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
        HorizontalDivider()
        Spacer(modifier = Modifier.height(24.dp))
        
        Text(stringResource(R.string.sensor_manual_id_setup), style = MaterialTheme.typography.titleMedium)
        Spacer(modifier = Modifier.height(8.dp))
        TextField(
            value = customId,
            onValueChange = { 
                customId = it
                isError = it.isNotEmpty() && !ForensicIdentity.isValid(it)
            },
            label = { Text(stringResource(R.string.sensor_custom_id_label)) },
            isError = isError,
            supportingText = {
                if (isError) {
                    Text(stringResource(R.string.sensor_custom_id_blank))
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
            Text(stringResource(R.string.sensor_apply_custom_id))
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
            Text(stringResource(R.string.sensor_load_factory_defaults))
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
    onSetupDialog: (Boolean) -> Unit,
    /** The other pages' icons on the Setup dialog's title (ISSUE-DEC24.7-O297). */
    pageLinks: com.jd.core.ui.PageLinks
) {
    val context = LocalContext.current
    val texts = rememberTexts()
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
                com.jd.core.ui.MenuBarIcon(Icons.Default.Build, stringResource(com.jd.core.ui.R.string.menu_setup), com.jd.core.ui.SensorGreen, { onSetupDialog(true) }, share)
                // One setup icon (ISSUE-NOV17.7-O109): the Settings screen opens from the Setup dialog's SETTINGS button.
                com.jd.core.ui.MenuBarIcon(Icons.AutoMirrored.Filled.List, stringResource(com.jd.core.ui.R.string.menu_events), com.jd.core.ui.BrandGold, onEventsClick, share)
                com.jd.core.ui.MenuBarIcon(Icons.Default.Info, stringResource(com.jd.core.ui.R.string.menu_info), com.jd.core.ui.InfoBlue, onInfoClick, share)
                com.jd.core.ui.MenuBarIcon(com.jd.core.ui.GraphsIcon, stringResource(com.jd.core.ui.R.string.menu_graphs), com.jd.core.ui.GraphsBrown, onGraphsClick, share)
                // This Sensor's STATIONARY / MOVING replaces the `SENSOR: T` header (Nov19.3); always whole (Nov19.5).
                com.jd.core.ui.SensorMotionLabel(trackerState = hudState.trackerState, active = true)
            }
        }

        HudStatusBar(hudState = hudState)
        
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.sensor_admin_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )

            Text(text = textResource(R.string.sensor_admin_id, adminIdText(trackerId)), fontSize = 12.sp, color = Color.Gray)
            Text(text = textResource(R.string.sensor_relay_url_value, relayUrl), fontSize = 12.sp, color = Color.Gray)
            Text(text = textResource(R.string.sensor_version_value, getAppVersionName(context)), fontSize = 12.sp, color = Color.Gray)

            Spacer(modifier = Modifier.height(16.dp))

            // One line for all grants; the Phone Setup page holds the buttons (ISSUE-NOV10.8-O81).
            Button(
                onClick = onOpenPhoneSetup,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (setupMissing == 0) com.jd.core.ui.SensorGreen else com.jd.core.ui.BrandGold
                )
            ) {
                Text(phoneSetupLineText(setupMissing, texts))
            }

            // The microphone and motion states are on the Info screen only (SIMP-NOV15.5-S1); this location line stays,
            // as Info does not show it.
            Text(
                text = backgroundLocationStatusText(isAllowedAllTheTime, texts),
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
                            text = stringResource(if (isServiceRunning) R.string.sensor_service_running else R.string.sensor_service_stopped),
                            fontWeight = FontWeight.Bold,
                            color = if (isServiceRunning) com.jd.core.ui.SensorGreen else StatusRed,
                            fontSize = 14.sp
                        )
                        Text(
                            text = if (isServiceRunning) textResource(R.string.sensor_uptime, serviceUptimeText) else stringResource(R.string.sensor_sensing_paused),
                            fontSize = 12.sp,
                            color = Color.LightGray
                        )
                    }
                    if (isServiceRunning) {
                        Button(
                            onClick = { showStopConfirmDialog = true },
                            colors = ButtonDefaults.buttonColors(containerColor = StatusRed)
                        ) {
                            Text(stringResource(R.string.sensor_stop_service))
                        }
                    } else {
                        Button(
                            onClick = { startSensorService(context) },
                            colors = ButtonDefaults.buttonColors(containerColor = com.jd.core.ui.SensorGreen)
                        ) {
                            Text(stringResource(R.string.sensor_start_service))
                        }
                    }
                }
            }
        }
    }

    if (showStopConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showStopConfirmDialog = false },
            title = { Text(stringResource(R.string.sensor_stop_title)) },
            text = { Text(stringResource(R.string.sensor_stop_text)) },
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
                    Text(stringResource(R.string.sensor_stop_service))
                }
            },
            dismissButton = {
                TextButton(onClick = { showStopConfirmDialog = false }) {
                    Text(stringResource(R.string.sensor_cancel))
                }
            }
        )
    }

    if (showSetupDialog) {
        AlertDialog(
            onDismissRequest = { onSetupDialog(false) },
            // In the Sensor's colour with the other pages' icons, as the pages' headers (ISSUE-DEC24.7-O297).
            title = { com.jd.core.ui.SetupDialogTitle(stringResource(R.string.sensor_setup_title), pageLinks) },
            text = {
                // IDs, URL, version and language only: every state is on the Info screen, its one place (SIMP-NOV15.5-S1).
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(textResource(R.string.sensor_setup_device_id, trackerId))
                    Text(textResource(R.string.sensor_setup_last_monitor, lastMonitorId ?: stringResource(R.string.sensor_setup_no_monitor))) // ISSUE-NOV22.7-O135
                    Text(textResource(R.string.sensor_relay_url_value, relayUrl))
                    Text(textResource(R.string.sensor_setup_app_version, getAppVersionName(context)))
                    // The Sensor's own language, as on the Monitor (ISSUE-DEC23.2-O272).
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) SensorLanguageRow()
                }
            },
            confirmButton = {
                Button(onClick = { onSetupDialog(false) }) {
                    Text(stringResource(com.jd.core.ui.R.string.close))
                }
            },
            dismissButton = {
                // Settings opens over the dialog: Back returns to it (ISSUE-DEC23.16-O271). Info is the title's icon
                // (ISSUE-DEC24.8-O298).
                TextButton(onClick = onSettingsClick) {
                    Text(stringResource(R.string.sensor_setup_settings))
                }
            }
        )
    }
}

/**
 * The Setup dialog's language line (ISSUE-DEC23.2-O272): Android's per-app language, chosen in the same dialog as on
 * the Monitor; Android then recreates the screen in it.
 */
@androidx.annotation.RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun SensorLanguageRow() {
    val context = LocalContext.current
    val language = com.jd.core.ui.appLanguage(context)
    var showLanguageDialog by rememberSaveable { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth().testTag(com.jd.core.ui.LANGUAGE_ROW_TAG),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(com.jd.core.ui.languageLineText(language), modifier = Modifier.weight(1f))
        TextButton(onClick = { showLanguageDialog = true }) { Text(stringResource(R.string.sensor_setup_change)) }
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
