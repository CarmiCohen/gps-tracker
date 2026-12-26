package com.jd.core.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import com.jd.core.shared.DefaultNetworkSwitch
import com.jd.core.shared.EventLevel
import com.jd.core.shared.EventLog
import com.jd.core.shared.SystemLogger
import com.jd.core.shared.UserTextKey
import com.jd.core.shared.networkChangeText

/** The Events kind of a network by its transport. */
fun networkKindKey(capabilities: NetworkCapabilities): UserTextKey = when {
    capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> UserTextKey.NETWORK_WIFI
    capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> UserTextKey.NETWORK_MOBILE
    capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> UserTextKey.NETWORK_ETHERNET
    else -> UserTextKey.NETWORK_OTHER
}

/**
 * Follows the phone's default network while registered (ISSUE-DEC26.2-O327): on each switch or loss it renews
 * [client]'s transport and writes an info line to [eventLog]. [onNewDefault] gets each new default network's
 * capabilities, the first one included. Callbacks come on ConnectivityManager's own thread; [unregister] when the
 * session ends.
 */
class DefaultNetworkWatch(
    context: Context,
    private val client: SignalingClient,
    private val eventLog: EventLog,
    private val onNewDefault: (NetworkCapabilities) -> Unit = {}
) {
    private val manager = context.getSystemService(ConnectivityManager::class.java)
    private val switch = DefaultNetworkSwitch<Network, UserTextKey>()

    private val callback = object : ConnectivityManager.NetworkCallback() {
        // A default network's transport is known here, right after onAvailable; its signal changes call this often.
        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
            val isNew = switch.isNew(network)
            switch.onDefault(network, networkKindKey(capabilities))?.let(::onChange)
            if (isNew) onNewDefault(capabilities)
        }

        override fun onLost(network: Network) {
            switch.onLost(network)?.let(::onChange)
        }
    }

    private fun onChange(change: com.jd.core.shared.NetworkChange<UserTextKey>) {
        eventLog.record(EventLevel.INFO, networkChangeText(change))
        client.renewTransport()
    }

    fun register() {
        try {
            manager?.registerDefaultNetworkCallback(callback)
        } catch (e: RuntimeException) {
            SystemLogger.w("Signaling", "Default network not watched: ${e.message}")
        }
    }

    fun unregister() {
        try {
            manager?.unregisterNetworkCallback(callback)
        } catch (_: IllegalArgumentException) {
            // Never registered.
        }
    }
}
