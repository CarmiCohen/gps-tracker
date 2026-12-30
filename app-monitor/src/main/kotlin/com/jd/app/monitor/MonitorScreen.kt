package com.jd.app.monitor

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.jd.core.shared.withActivePlacement
import com.jd.core.ui.EVENTS_STATE_KEY
import com.jd.core.ui.HudState
import com.jd.core.ui.HudStatusBar
import com.jd.core.ui.MaxTextSize
import com.jd.core.ui.cappedTextSize
import com.jd.core.ui.getAppVersionName
import com.jd.core.ui.hudColumns
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView

/**
 * The paired Monitor's screen: the menu line, the two HUD lines and the map, with its pages and dialogs over it.
 * Its inputs come grouped by feature (ISSUE-DEC27.16-O352 (19)).
 */
@Composable
fun MonitorScreen(
    setup: MonitorSetupState,
    localHudState: HudState = HudState(),
    remoteHudState: HudState = HudState(),
    setupActions: MonitorSetupActions = MonitorSetupActions(),
    map: MonitorMapState = MonitorMapState(),
    mapActions: MonitorMapActions = MonitorMapActions(),
    alerts: MonitorAlertState = MonitorAlertState(),
    alertActions: MonitorAlertActions = MonitorAlertActions(),
    events: MonitorEventsState = MonitorEventsState(),
    eventActions: MonitorEventActions = MonitorEventActions(),
    /** The detailed Info screen (ISSUE-NOV10.8-O84 part 2), given its close action and the header's page icons. */
    infoOverlay: @Composable (onClose: () -> Unit, pageLinks: com.jd.core.ui.PageLinks) -> Unit = { _, _ -> },
    /** The Graphs screen (ISSUE-NOV10.8-O84 part 3), given its close action and the header's page icons. */
    graphsOverlay: @Composable (onClose: () -> Unit, pageLinks: com.jd.core.ui.PageLinks) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val alertSettings = alerts.alertSettings
    val geofence = map.geofence
    val viewedDays = map.viewedDays
    // Phone Setup item 1 (ISSUE-NOV29.36-O176): the request opens this app's Location permission page.
    val backgroundLocationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    // The map opens clean, its buttons behind the wheel (ISSUE-DEC22.6-O262).
    var isMapButtonsVisible by rememberSaveable { mutableStateOf(false) }
    // The FENCE button shows or hides the geofence circles (ISSUE-NOV17.7-O108); editing Home Points always shows them.
    var isFenceVisible by rememberSaveable { mutableStateOf(true) }
    // Jump and OUT markers each have a show/hide button (ISSUE-NOV25.22-O149).
    var isJumpsVisible by rememberSaveable { mutableStateOf(true) }
    var isBreachesVisible by rememberSaveable { mutableStateOf(true) }
    // The pages over the map, Back closing the top one (ISSUE-DEC23.16-O271).
    val pages = com.jd.core.ui.rememberPageStack<MonitorPage>()
    // What the Sensor phone lacks, as the Sensor reports it (ISSUE-NOV10.8-O83 part 2).
    val setupTexts = com.jd.core.ui.rememberTexts()
    val setupWarnings = remember(alerts.sensorSetup, alertSettings.useMicrophone, setupTexts) {
        sensorSetupWarnings(alerts.sensorSetup, alertSettings, setupTexts)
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
    // Declared here, before the pages' early returns, so an edit survives a page opened over the dialog.
    val setupEdits = rememberSetupEdits(setup)
    var followMode by rememberSaveable { mutableStateOf(MapFollowMode.AUTO) }
    // Every control that unpairs asks first; only the dialog's confirm button runs the pending action
    // (Chapter 127; full re-initialization also unpairs, ISSUE-NOV8.2-O46).
    var pendingUnpair by rememberSaveable { mutableStateOf<UnpairAction?>(null) }
    // Home Point editing (ISSUE-NOV8.13-O51): a map tap adds a point; a tapped point or its list row (ISSUE-NOV10.8-O85)
    // asks before it is removed.
    var isEditingHome by rememberSaveable { mutableStateOf(false) }
    // The home radius has its own panel and map button (ISSUE-DEC2.9-O193); one panel open at a time.
    var isEditingRadius by rememberSaveable { mutableStateOf(false) }
    var pendingHomeRemoval by rememberSaveable { mutableStateOf<Int?>(null) }
    val currentOnAddHomePoint by rememberUpdatedState(mapActions.onAddHomePoint)
    var isClearTrailsPending by rememberSaveable { mutableStateOf(false) }
    var isSpanDialogOpen by rememberSaveable { mutableStateOf(false) }

    if (isSpanDialogOpen) {
        MapSpanDialog(choice = map.mapSpan, onChoice = mapActions.onSetMapSpan, onDismiss = {
            isSpanDialogOpen = false
            mapActions.onSpanDialog(false)
        })
    }

    if (isClearTrailsPending) {
        TrailClearDialog(
            countRows = mapActions.countTrailClear,
            onClear = { choice ->
                isClearTrailsPending = false
                mapActions.onClearTrails(choice)
            },
            onDismiss = { isClearTrailsPending = false }
        )
    }

    pendingHomeRemoval?.let { index ->
        HomePointRemoveDialog(
            index,
            onRemove = {
                pendingHomeRemoval = null
                mapActions.onRemoveHomePoint(index)
            },
            onDismiss = { pendingHomeRemoval = null }
        )
    }

    if (showSetupWarnings) {
        // A list that became empty closes itself, and does not reopen with the next warning.
        if (setupWarnings.isEmpty()) SideEffect { showSetupWarnings = false }
        else SensorSetupWarningDialog(setupWarnings, onClose = { showSetupWarnings = false })
    }

    pendingUnpair?.let { action ->
        UnpairConfirmDialog(
            setup.trackerId,
            action,
            onConfirm = {
                pendingUnpair = null
                when (action) {
                    UnpairAction.UNPAIR -> setupActions.onReset()
                    UnpairAction.FULL_REINITIALIZATION -> setupActions.onFullInit()
                }
            },
            onDismiss = { pendingUnpair = null }
        )
    }

    // The pages' header icons: the map closes every page, another page opens over the current one, so Back returns
    // to it (ISSUE-DEC23.16-O271); Setup is the map's dialog.
    val currentOnShowGraphsAt by rememberUpdatedState(eventActions.onShowGraphsAt)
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
            val eventList = events.events
            val spans = remember(eventList) { com.jd.core.shared.eventSpans(eventList) } // ISSUE-DEC23.19-O284
            com.jd.core.ui.EventLogOverlay(
                events = eventList,
                showSource = true,
                detailIds = remember(eventList) { sensorEventIds(eventList) + spans.detailIds }, // ISSUE-DEC23.18-O283, O284
                summaries = remember(eventList, events.activeAlarms) { spans.summaries + finishedAlarmTexts(eventList, events.activeAlarms) }, // SIMP-NOV25.0-S1, O284
                initialFilter = eventsFilter,
                onSeatVerdict = alertActions.onSeatVerdict,
                onClear = eventActions.onClearEvents,
                onClose = closePage,
                onShowGraphs = { timeMs ->
                    eventActions.onShowGraphsAt(timeMs)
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
            onUpdateAlertSettings = alertActions.onUpdateAlertSettings,
            onClose = { showPlacementsOverlay = false },
            startOnPlacements = true,
            teachEvents = events.events,
            onSeatTeach = alertActions.onSeatTeach,
            onSeatVerdict = alertActions.onSeatVerdict
        )
        return
    }

    alerts.driveQuestion?.let { drive ->
        com.jd.core.ui.DriveQuestionDialog(
            settings = alertSettings,
            parkedSinceText = clockText(drive.parkedSinceMs),
            onChoose = { placement ->
                alertActions.onDriveQuestionAnswered()
                alertActions.onUpdateAlertSettings(alertSettings.withActivePlacement(placement.id))
            },
            onOpenPlacements = {
                alertActions.onDriveQuestionAnswered()
                showPlacementsOverlay = true
            },
            onKeep = alertActions.onDriveQuestionAnswered
        )
    }

    if (pages.top == MonitorPage.ALERTS) {
        com.jd.core.ui.AlertManagementOverlay(
            draftAlertSettings = alertSettings,
            onUpdateAlertSettings = alertActions.onUpdateAlertSettings,
            onClose = closePage,
            teachEvents = events.events,
            onSeatTeach = alertActions.onSeatTeach,
            onSeatVerdict = alertActions.onSeatVerdict,
            onOpenAlarmPage = { pages.open(MonitorPage.SOUND) }
        )
        return
    }

    if (pages.top == MonitorPage.SOUND) {
        com.jd.core.ui.AlarmSoundOverlay(
            draftAlertSettings = alertSettings,
            isSirenPlaying = alerts.isSirenPlaying,
            onUpdateAlertSettings = alertActions.onUpdateAlertSettings,
            onUpdateAlarmVolume = alertActions.onUpdateAlarmVolume,
            onTestSiren = alertActions.onTestSiren,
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
                setupActions.onBatterySetupOpened()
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
            onClearHomePoints = setupActions.onClearHomePoints,
            onExportSettings = setupActions.onExportSettings,
            onImportSettings = setupActions.onImportSettings,
            onResetStats = setupActions.onResetStats,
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
    // The overlays are built once and kept, each row updating only what it changes (ISSUE-DEC27.16-O352 (18)).
    val currentIsEditingHome by rememberUpdatedState(isEditingHome)
    val mapLayers = remember(mapView) {
        MapOverlayLayers(
            mapView,
            onMapTap = { p ->
                if (currentIsEditingHome) currentOnAddHomePoint(p.latitude, p.longitude)
                currentIsEditingHome
            },
            onHomeMarkerTap = { index, marker -> if (currentIsEditingHome) pendingHomeRemoval = index else marker.showInfoWindow() }
        )
    }
    var hasZoomed by remember(mapView) { mutableStateOf(false) }
    // The map centers once per start or return to the foreground, not on every new position, so the user can pan
    // freely. SENSOR and LOCAL still center on demand.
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
    val trail = map.trail
    val localTrail = map.localTrail
    val isViewingDays = viewedDays.isNotEmpty()
    val viewedSensorRows = remember(viewedDays) { viewedDays.flatMap { day -> day.rows.filterNot { it.isLocalUser } } }
    val drawnTrail = if (isViewingDays) viewedSensorRows else trail
    val drawnSensorPosition = if (isViewingDays) null else map.sensorPosition
    val drawnLocalPosition = if (isViewingDays) null else map.localPosition
    // The Monitor phone's own trail in pieces too: its 1200 m cell fixes and fixes hours apart drew spikes (ISSUE-NOV26.29-O164).
    val localSegments = remember(localTrail, viewedDays) {
        if (isViewingDays) viewedDays.flatMap { day -> trailSegments(day.rows.filter { it.isLocalUser }) } else trailSegments(localTrail)
    }
    val breaches = remember(drawnTrail) { geofenceBreaches(drawnTrail) }
    val reminders = remember(events.events, drawnTrail) { breachReminders(events.events, drawnTrail) }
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
    val sensorMarkerLook = map.sensorMarkerLook
    val localMarkerLook = map.localMarkerLook
    LaunchedEffect(mapLayers, breaches, reminders, jumps, localSegments, drawnLocalPosition, sensorPieces, drawnSensorPosition, geofence,
        isEditingHome, isEditingRadius, isFenceVisible, isJumpsVisible, isBreachesVisible, sensorMarkerLook, localMarkerLook) {
        mapLayers.show(
            mapLayerInput(
                geofence, isFenceShown = isFenceVisible || isEditingHome || isEditingRadius, isBreachesVisible, isJumpsVisible,
                breaches, reminders, jumps, localSegments, drawnLocalPosition, localMarkerLook, MONITOR_MARKER_COLOR, sensorPieces,
                drawnSensorPosition, sensorMarkerLook
            )
        )
    }

    // In landscape the map's short height keeps its text small (ISSUE-DEC24.10-O303).
    val isLandscape = LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    MaxTextSize(MAP_LANDSCAPE_MAX_TEXT_SP, enabled = isLandscape) {
    Scaffold(
        topBar = {
            Column(modifier = Modifier.fillMaxWidth()) {
                MonitorMenuBar(
                    onSetup = { pages.open(MonitorPage.SETUP) },
                    onEvents = {
                        eventsFilter = com.jd.core.shared.EventFilter.MAIN
                        pages.open(MonitorPage.EVENTS)
                    },
                    onInfo = { pages.open(MonitorPage.INFO) },
                    onGraphs = {
                        eventActions.onShowGraphsAt(null)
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
            val alarmBook = events.alarmBook
            val chips = remember(
                alarmBook, events.events, remoteHudState.trackerState, remoteHudState.isPeerActive, remoteHudState.isChaseMode,
                remoteHudState.isHomeBreached, remoteHudState.chaseCommand, stripNowMs, stripSeenAtMs, texts
            ) {
                stateChips(
                    alarmBook, events.events, remoteHudState.isPeerActive && remoteHudState.trackerState == "MOVING", stripNowMs, texts, stripSeenAtMs,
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
                        eventActions.onChaseCommand(command) { sent ->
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
                    eventActions.onStripTap(chips, target)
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
                    chips.firstOrNull { it.style.isChase }?.let { eventActions.onChaseChipTap(it.label) }
                    showChaseDialog = true
                })
            }

            if (isViewingDays) {
                BackHandler(onBack = mapActions.onCloseDayView)
                MapBottomPanel(isMapButtonsVisible) { placement ->
                    ViewedDaysBar(days = viewedDays, onAdd = mapActions.onViewDays, onClose = mapActions.onCloseDayView, modifier = placement)
                }
            } else if (map.sensorPosition == null) {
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
                            map.sensorPosition?.let { mapView.controller.setCenter(GeoPoint(it.lat, it.lng)) }
                        }, color = com.jd.core.ui.SensorGreen, selected = followMode == MapFollowMode.TRACKER)
                        MapButton.LOCAL -> MapToolButton(icon = Icons.Default.Person, label = stringResource(R.string.map_local), onClick = {
                            followMode = MapFollowMode.VIEWER
                            map.localPosition?.let { mapView.controller.setCenter(GeoPoint(it.lat, it.lng)) }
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
                            label = map.mapSpan.buttonLabel(com.jd.core.ui.rememberTexts()),
                            symbol = "◷",
                            onClick = {
                                isSpanDialogOpen = true
                                mapActions.onSpanDialog(true)
                            },
                            color = com.jd.core.ui.SensorGreen,
                            selected = map.mapSpan.isActive
                        )
                        MapButton.DAYS -> MapToolButton(
                            label = stringResource(R.string.map_days),
                            symbol = "▦",
                            onClick = mapActions.onViewDays,
                            color = Color(VIEW_DAY_COLORS[0]),
                            selected = isViewingDays
                        )
                        MapButton.LOAD -> MapToolButton(icon = TrailLoadIcon, label = stringResource(R.string.map_load), onClick = mapActions.onLoadTrails, color = com.jd.core.ui.SensorGreen)
                        MapButton.SAVE -> MapToolButton(icon = TrailSaveIcon, label = stringResource(R.string.map_save), onClick = mapActions.onSaveTrails, color = Color(0xFF6366F1))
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
                        onSetRadius = mapActions.onSetGeofenceRadius,
                        onDone = { isEditingRadius = false },
                        modifier = placement
                    )
                }
            }
        }
    }
    }

    if (pages.top == MonitorPage.SETUP) {
        MonitorSetupDialog(
            pages = pages,
            pageLinks = pageLinks,
            setup = setup,
            edits = setupEdits,
            actions = setupActions,
            alerts = alerts,
            setupWarningCount = setupWarnings.size,
            onUnpair = { pendingUnpair = UnpairAction.UNPAIR }
        )
    }
}

@Composable
fun MonitorMenuBar(
    onSetup: () -> Unit,
    onEvents: () -> Unit,
    onInfo: () -> Unit,
    onGraphs: () -> Unit
) {
    // One setup icon: unpairing is the Setup dialog's UNPAIR button (ISSUE-NOV17.7-O109). No close X
    // (ISSUE-NOV25.22-O151): Back on the map sends the app to the background (ISSUE-NOV10.8-O76).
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
            // Every icon gets an equal share of the width beside the label, all of it tappable.
            val share = Modifier.weight(1f)
            com.jd.core.ui.MenuBarIcon(Icons.Default.Build, stringResource(com.jd.core.ui.R.string.menu_setup), com.jd.core.ui.MonitorPurple, onSetup, share)
            com.jd.core.ui.MenuBarIcon(Icons.AutoMirrored.Filled.List, stringResource(com.jd.core.ui.R.string.menu_events), com.jd.core.ui.BrandGold, onEvents, share)
            com.jd.core.ui.MenuBarIcon(Icons.Default.Info, stringResource(com.jd.core.ui.R.string.menu_info), com.jd.core.ui.InfoBlue, onInfo, share)
            com.jd.core.ui.MenuBarIcon(com.jd.core.ui.GraphsIcon, stringResource(com.jd.core.ui.R.string.menu_graphs), com.jd.core.ui.GraphsBrown, onGraphs, share)
            // MOVING is a chip of the map's state strip (ISSUE-DEC1.2-O185).
        }
    }
}
