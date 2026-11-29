package com.jd.core.network

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.transformLatest
import org.json.JSONObject

/** A Monitor's word that its app is or is not on its phone's screen (SIMP-NOV22.8-S2), as the Sensor receives it. */
data class MonitorView(val monitorId: String, val isForeground: Boolean)

/** How often a connected Monitor repeats its view, so a Sensor that reconnected or missed one learns it again. */
const val MONITOR_VIEW_REFRESH_MS = 30_000L

/** How long the Sensor trusts a Monitor's "foreground": over two refreshes, so a killed Monitor stops counting. */
const val MONITOR_VIEW_LEASE_MS = 75_000L

/** The `monitor_view` settings message, Monitor -> Sensor (SIMP-NOV22.8-S2). */
internal object MonitorViewWire {
    const val TYPE = "monitor_view"
    private const val FOREGROUND = "fg"

    fun encode(targetId: String, isForeground: Boolean): JSONObject = JSONObject().apply {
        put("id", targetId)
        put("type", TYPE)
        put(FOREGROUND, isForeground)
    }

    /** Whether the Monitor is in the foreground, or null for another type or a malformed message. */
    fun decode(data: JSONObject): Boolean? =
        if (data.optString("type") == TYPE && data.has(FOREGROUND)) data.optBoolean(FOREGROUND) else null
}

/**
 * The views a Monitor sends (SIMP-NOV22.8-S2): its foreground state at each change and at each connection, and again
 * every [refreshMs] while connected; nothing while disconnected.
 */
@OptIn(ExperimentalCoroutinesApi::class)
fun monitorViewReports(
    isForeground: Flow<Boolean>,
    isConnected: Flow<Boolean>,
    refreshMs: Long = MONITOR_VIEW_REFRESH_MS
): Flow<Boolean> =
    combine(isForeground.distinctUntilChanged(), isConnected.distinctUntilChanged()) { foreground, connected -> foreground to connected }
        .transformLatest { (foreground, connected) ->
            if (!connected) return@transformLatest
            while (true) {
                emit(foreground)
                delay(refreshMs)
            }
        }
