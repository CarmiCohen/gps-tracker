package com.jd.app.monitor

import android.content.Context
import com.jd.core.network.ForensicIdentityManager
import com.jd.core.shared.EventLog
import com.jd.core.shared.GeofenceConfig
import com.jd.core.shared.HomePoint
import com.jd.core.shared.USER_ACTION_LEVEL
import com.jd.core.shared.UserTextKey
import com.jd.core.shared.atUiRate
import com.jd.core.shared.userText
import com.jd.core.ui.texts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * The map's data and its edits (ISSUE-DEC27.16-O352 (19)): the span, both trails, both markers, the Home Points and
 * the trail CLEAR.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MonitorMapFeed(
    private val scope: CoroutineScope,
    private val context: Context,
    private val repository: MonitorRepository,
    identityManager: ForensicIdentityManager,
    private val dataStore: MonitorDataStore,
    private val eventLog: EventLog,
    private val pairing: StateFlow<Pairing?>,
    telemetry: MonitorTelemetry,
    fixes: MonitorLocalFixes
) {
    /** The map's SPAN choice (ISSUE-DEC3.1-O197). */
    val mapSpan: StateFlow<MapSpanChoice> = dataStore.mapSpan.stateIn(scope, SharingStarted.Eagerly, MapSpanChoice())

    // The span the SPAN dialog opened with and its last choice, kept here across a rotation; the save may not be in yet.
    private var openedMapSpan: MapSpanChoice? = null
    private var pickedMapSpan: MapSpanChoice? = null

    fun setMapSpan(choice: MapSpanChoice) {
        pickedMapSpan = choice
        scope.launch { dataStore.saveMapSpan(choice) }
    }

    fun mapSpanDialogOpened() {
        openedMapSpan = mapSpan.value
        pickedMapSpan = null
    }

    /** The SPAN dialog closed: its outcome is an event (ISSUE-DEC27.10-O345). */
    fun mapSpanDialogClosed() {
        val opened = openedMapSpan
        val picked = pickedMapSpan
        if (opened != null && picked != null) mapSpanEvent(opened, picked)?.let { eventLog.record(it) }
        openedMapSpan = null
        pickedMapSpan = null
    }

    private val spanTicks = flow {
        while (true) {
            emit(Unit)
            delay(MAP_SPAN_TICK_MS)
        }
    }

    /** Only the rows within the map's span, for this phone's trail ([own]) or the Sensor's (ISSUE-DEC3.1-O197). */
    private fun Flow<List<TrailEntity>>.withinMapSpan(own: Boolean): Flow<List<TrailEntity>> =
        combine(this, mapSpan, spanTicks) { rows, choice, _ -> choice.drawn(rows, own, System.currentTimeMillis()) }

    /** The Sensor's stored trail, newest first, before the map's span. */
    private val storedTrail: SharedFlow<List<TrailEntity>> = identityManager.targetId
        .filterNotNull()
        .flatMapLatest { id -> repository.getMapTrail(id) }
        .shareIn(scope, SharingStarted.WhileSubscribed(5000), replay = 1)

    /** The Sensor's marker: its newest known position whatever the span (ISSUE-DEC3.3-O198). */
    val sensorPosition: StateFlow<MapPosition?> = storedTrail
        .map { newestKnownPosition(it) }
        .distinctUntilChanged()
        .stateIn(scope, SharingStarted.WhileSubscribed(5000), null)

    val trail: StateFlow<List<TrailEntity>> = storedTrail
        .withinMapSpan(own = false)
        .atUiRate()
        .stateIn(scope, SharingStarted.WhileSubscribed(5000), emptyList())

    val localTrail: StateFlow<List<TrailEntity>> = identityManager.selfId
        .filter(OwnTrailRecorder::isRealMonitorId)
        .flatMapLatest { id -> repository.getMapTrail(id) }
        .withinMapSpan(own = true)
        .atUiRate()
        .stateIn(scope, SharingStarted.WhileSubscribed(5000), emptyList())

    val localPosition: StateFlow<MapPosition?> = fixes.position

    /** The Sensor's dot: last heard from its newest row, stored or just received, so it survives a Monitor restart (ISSUE-DEC13.1-O233). */
    val sensorMarkerLook: StateFlow<MarkerLook> = combine(
        storedTrail.map { rows -> rows.firstOrNull()?.timestamp },
        telemetry.atUiRate,
        telemetry.heardTimes,
        identityManager.targetId,
        telemetry.ticker
    ) { storedTs, latest, heard, target, now ->
        sensorMarkerLook(lastHeardAtMs(heard, target, listOfNotNull(storedTs, latest?.timestamp).maxOrNull()), now, context.texts())
    }
        .distinctUntilChanged()
        .stateIn(scope, SharingStarted.WhileSubscribed(5000), MarkerLook())

    /** This phone's dot, by the age of its last satellite fix, the GPS LED's rule (ISSUE-DEC13.1-O233). */
    val localMarkerLook: StateFlow<MarkerLook> = combine(fixes.lastSatelliteFixMs, telemetry.ticker) { fixMs, now ->
        monitorMarkerLook(fixMs?.let { (now - it).coerceAtLeast(0L) }, context.texts())
    }
        .distinctUntilChanged()
        .stateIn(scope, SharingStarted.WhileSubscribed(5000), MarkerLook())

    /** The user's Home Points and radius, enforced by the tracker (ISSUE-NOV8.13-O51). */
    val geofence: StateFlow<GeofenceConfig> = dataStore.geofence
        .stateIn(scope, SharingStarted.WhileSubscribed(5000), GeofenceConfig())

    fun addHomePoint(lat: Double, lng: Double) {
        scope.launch { dataStore.editGeofence { it.withPoint(HomePoint(lat, lng)) } }
        eventLog.record(USER_ACTION_LEVEL, userText(UserTextKey.HOME_POINT_ADDED)) // ISSUE-NOV23.4-O139
    }

    fun removeHomePoint(index: Int) {
        scope.launch { dataStore.editGeofence { it.withoutPoint(index) } }
        eventLog.record(USER_ACTION_LEVEL, userText(UserTextKey.HOME_POINT_REMOVED, index + 1))
    }

    fun setGeofenceRadius(meters: Double) {
        scope.launch {
            val (before, after) = dataStore.editGeofence { it.withRadius(meters) }
            radiusChangeEvent(before, after)?.let { eventLog.record(it) }
        }
    }

    /**
     * Removes every Home Point, which the tracker receives as an empty geofence (ISSUE-NOV7.1-O35, ISSUE-NOV8.13-O51).
     * Alarm settings stay as they are, so Home Points added later raise breach alarms again.
     */
    fun clearHomePoints() {
        scope.launch { dataStore.editGeofence { it.cleared() } }
        eventLog.record(USER_ACTION_LEVEL, userText(UserTextKey.HOME_POINTS_ALL_REMOVED))
    }

    /** What the map CLEAR dialog's [choice] would delete (ISSUE-NOV27.1-O167). */
    suspend fun countTrailClear(choice: TrailClearChoice): TrailClearCount = repository.countTrailClear(choice)

    /**
     * The map's CLEAR: the stored rows of [choice] go, and the Sensor's older rows stay away (ISSUE-NOV17.7-O107,
     * ISSUE-NOV27.1-O167); Events names the kept span and the rows deleted.
     */
    fun clearTrails(choice: TrailClearChoice) {
        scope.launch {
            val deleted = repository.clearTrail(pairing.value?.trackerId, choice)
            eventLog.record(USER_ACTION_LEVEL, choice.eventText(deleted))
        }
    }
}
