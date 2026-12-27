package com.jd.app.monitor

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.GnssMeasurementsEvent
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.core.location.GnssStatusCompat
import androidx.core.location.LocationRequestCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.location.LocationListenerCompat
import com.jd.core.shared.GnssSummary
import com.jd.core.shared.SatelliteReading
import com.jd.core.shared.gnssSummary
import com.jd.core.ui.FixReading
import com.jd.core.ui.toFixReading
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import javax.inject.Inject

/**
 * Streams the Monitor device's own fixes, starting from the freshest last-known fix.
 * Callers must hold a location permission before collecting [fixes]. Open for `OwnTrailRecordingTest`, which feeds
 * [OwnTrailRecorder] its own fixes: a mock GPS provider would reach every app on the test phone, the Sensor too.
 */
open class MonitorLocationSource @Inject constructor(
    @param:ApplicationContext private val context: Context
) {
    open fun hasPermission(): Boolean = LOCATION_PERMISSIONS.any {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }

    /** `Allow all the time` (ISSUE-NOV29.36-O176); below Android 10 any location grant is one. */
    open fun hasBackgroundPermission(): Boolean =
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q) hasPermission()
        else ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    open fun fixes(): Flow<LocalFix> = callbackFlow {
        val locationManager = context.getSystemService(LocationManager::class.java)
        val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .filter { it in locationManager.allProviders }

        var currentBest: Location? = null

        providers.mapNotNull { locationManager.getLastKnownLocation(it) }
            .sortedBy { it.time }
            .forEach { loc ->
                if (isBetterLocation(loc, currentBest)) {
                    currentBest = loc
                    trySend(loc.toLocalFix())
                }
            }

        val listener = LocationListenerCompat { location ->
            if (isBetterLocation(location, currentBest)) {
                currentBest = location
                trySend(location.toLocalFix())
            }
        }
        providers.forEach {
            locationManager.requestLocationUpdates(
                it, UPDATE_INTERVAL_MS, UPDATE_DISTANCE_M, listener, Looper.getMainLooper()
            )
        }
        awaitClose { locationManager.removeUpdates(listener) }
    }

    /**
     * The GNSS chip's satellites, at each of its status reports (about once a second while GPS runs for [fixes]), none
     * when it stops. For the GPS LED (Nov19.5) and the Monitor's own GNSS graphs (ISSUE-DEC23.8-O277): unlike the fixes,
     * which wait for 10 m of movement, the reports keep coming on a Monitor standing still. Emits nothing without fine
     * location (GNSS status needs it).
     */
    fun gnssStatus(): Flow<GnssSummary> = callbackFlow {
        val locationManager = context.getSystemService(LocationManager::class.java)
        val callback = object : GnssStatusCompat.Callback() {
            override fun onSatelliteStatusChanged(status: GnssStatusCompat) {
                trySend(gnssSummary((0 until status.satelliteCount).map { SatelliteReading(status.getSvid(it), status.getConstellationType(it), status.getCn0DbHz(it), status.usedInFix(it)) }))
            }

            override fun onStopped() {
                trySend(gnssSummary(emptyList()))
            }
        }
        val isRegistered = try {
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED &&
                LocationManagerCompat.registerGnssStatusCallback(locationManager, ContextCompat.getMainExecutor(context), callback)
        } catch (e: SecurityException) {
            false
        }
        awaitClose { if (isRegistered) LocationManagerCompat.unregisterGnssStatusCallback(locationManager, callback) }
    }

    /**
     * How many satellites each of the chip's measurements events holds, for [GnssStatusKeeper] (ISSUE-DEC26.5-O341):
     * measurements while the status stays silent tell that the phone withholds it. Emits nothing without fine location
     * or where the chip gives no measurements.
     */
    fun gnssMeasurementCounts(): Flow<Int> = callbackFlow {
        val locationManager = context.getSystemService(LocationManager::class.java)
        val callback = object : GnssMeasurementsEvent.Callback() {
            override fun onGnssMeasurementsReceived(event: GnssMeasurementsEvent) {
                trySend(event.measurements.size)
            }
        }
        val isRegistered = try {
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED &&
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    locationManager.registerGnssMeasurementsCallback(ContextCompat.getMainExecutor(context), callback)
                } else {
                    @Suppress("DEPRECATION")
                    locationManager.registerGnssMeasurementsCallback(callback, Handler(Looper.getMainLooper()))
                }
        } catch (e: SecurityException) {
            false
        }
        awaitClose { if (isRegistered) locationManager.unregisterGnssMeasurementsCallback(callback) }
    }

    /**
     * The GNSS chip's own fixes, also on a Monitor standing still, for the accuracy of its GNSS graph
     * (ISSUE-DEC23.8-O277): [fixes] wait for 10 m of movement and may be network fixes. Emits nothing without fine
     * location. The chip already runs for [fixes], so this request adds no GPS time.
     */
    @SuppressLint("MissingPermission")
    fun gnssFixes(): Flow<FixReading> = callbackFlow {
        val locationManager = context.getSystemService(LocationManager::class.java)
        val listener = LocationListenerCompat { trySend(it.toFixReading()) }
        val isRegistered = try {
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED &&
                LocationManager.GPS_PROVIDER in locationManager.allProviders &&
                run {
                    LocationManagerCompat.requestLocationUpdates(
                        locationManager, LocationManager.GPS_PROVIDER, GNSS_GRAPH_REQUEST, ContextCompat.getMainExecutor(context), listener
                    )
                    true
                }
        } catch (e: SecurityException) {
            false
        }
        awaitClose { if (isRegistered) LocationManagerCompat.removeUpdates(locationManager, listener) }
    }

    private fun Location.toLocalFix() = LocalFix(MapPosition(latitude, longitude), toFixReading())

    companion object {
        val LOCATION_PERMISSIONS = arrayOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        private const val UPDATE_INTERVAL_MS = 10_000L
        private const val UPDATE_DISTANCE_M = 10f
        const val TWO_MINUTES_MS = 120_000L

        /** [gnssFixes]: every fix of the chip, standing still too, at the trail's pace. */
        val GNSS_GRAPH_REQUEST: LocationRequestCompat = LocationRequestCompat.Builder(UPDATE_INTERVAL_MS)
            .setMinUpdateDistanceMeters(0f)
            .setQuality(LocationRequestCompat.QUALITY_HIGH_ACCURACY)
            .build()

        /**
         * Determines whether a new [location] fix is better than the [currentBestLocation].
         * Prevents a coarse Network fix from replacing a fresh, more accurate GPS fix (ISSUE-NOV6.1-O28).
         */
        fun isBetterLocation(location: Location, currentBestLocation: Location?): Boolean {
            if (currentBestLocation == null) return true

            val timeDeltaMs = if (location.elapsedRealtimeNanos > 0L && currentBestLocation.elapsedRealtimeNanos > 0L) {
                (location.elapsedRealtimeNanos - currentBestLocation.elapsedRealtimeNanos) / 1_000_000L
            } else {
                location.time - currentBestLocation.time
            }

            val isSignificantlyNewer = timeDeltaMs > TWO_MINUTES_MS
            val isSignificantlyOlder = timeDeltaMs < -TWO_MINUTES_MS
            val isNewer = timeDeltaMs > 0

            if (isSignificantlyNewer) return true
            if (isSignificantlyOlder) return false

            val locationAccuracy = if (location.hasAccuracy()) location.accuracy else Float.MAX_VALUE
            val currentAccuracy = if (currentBestLocation.hasAccuracy()) currentBestLocation.accuracy else Float.MAX_VALUE
            val accuracyDelta = (locationAccuracy - currentAccuracy).toInt()

            val isMoreAccurate = accuracyDelta < 0
            val isLessAccurate = accuracyDelta > 0
            val isSignificantlyLessAccurate = accuracyDelta > 200

            val isFromSameProvider = location.provider == currentBestLocation.provider

            return when {
                isMoreAccurate -> true
                isNewer && !isLessAccurate -> true
                isNewer && !isSignificantlyLessAccurate && isFromSameProvider -> true
                else -> false
            }
        }
    }
}
