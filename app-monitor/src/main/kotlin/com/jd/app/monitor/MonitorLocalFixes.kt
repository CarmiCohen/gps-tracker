package com.jd.app.monitor

import com.jd.core.ui.FixReading
import com.jd.core.ui.isSatelliteFix
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** This phone's own location: the permission, its fixes and its satellite fixes (ISSUE-DEC27.16-O352 (19)). */
@OptIn(ExperimentalCoroutinesApi::class)
class MonitorLocalFixes(
    scope: CoroutineScope,
    private val locationSource: MonitorLocationSource,
    private val ownGnss: OwnGnss
) {

    private val _hasLocationPermission = MutableStateFlow(locationSource.hasPermission())

    /** A new grant restarts the session with the location type, for the own trail (ISSUE-NOV27.2-O170). */
    val hasLocationPermission: StateFlow<Boolean> = _hasLocationPermission.asStateFlow()

    val fix: StateFlow<LocalFix?> = hasLocationPermission
        .flatMapLatest { granted -> if (granted) locationSource.fixes() else emptyFlow() }
        .stateIn(scope, SharingStarted.WhileSubscribed(5000), null)

    val position: StateFlow<MapPosition?> = fix
        .map { it?.position }
        .stateIn(scope, SharingStarted.WhileSubscribed(5000), null)

    /** When this Monitor's GNSS chip last reported a satellite fix (`isSatelliteFix`), for its GPS LED and dot. */
    val lastSatelliteFixMs: StateFlow<Long?> = hasLocationPermission
        .flatMapLatest { granted -> if (granted) locationSource.gnssStatus() else emptyFlow() }
        .filter { isSatelliteFix(it.used) }
        .map { System.currentTimeMillis() }
        .stateIn(scope, SharingStarted.WhileSubscribed(5000), null)

    /** The reading this phone's HUD line and Info tell for [fix] (ISSUE-DEC31.0-O379): see [ownShownFix]. */
    fun shownReading(fix: LocalFix?): FixReading? = ownShownFix(fix?.reading, ownGnss.latestFix())

    fun refreshPermission() {
        _hasLocationPermission.value = locationSource.hasPermission()
    }
}
