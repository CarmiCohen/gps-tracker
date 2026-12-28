package com.jd.core.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import com.jd.core.shared.DefaultNetworkInternet
import com.jd.core.shared.SystemLogger
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * Whether the phone's default network has internet, told by the default-network callback while collected
 * (ISSUE-DEC28.12-O362): no poll. [initial] is read before the callback is registered; the callback then reports the
 * current default at once, if there is one.
 */
fun internetAvailableFlow(context: Context, initial: () -> Boolean): Flow<Boolean> = callbackFlow {
    trySend(initial())
    val manager = context.getSystemService(ConnectivityManager::class.java)
    val state = DefaultNetworkInternet<Network>()
    val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
            trySend(state.onCapabilities(network, capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)))
        }

        override fun onBlockedStatusChanged(network: Network, blocked: Boolean) {
            trySend(state.onBlocked(network, blocked))
        }

        override fun onLost(network: Network) {
            trySend(state.onLost(network))
        }
    }
    val isRegistered = try {
        manager?.registerDefaultNetworkCallback(callback)
        manager != null
    } catch (e: RuntimeException) {
        SystemLogger.w("Network", "Internet state not watched: ${e.message}")
        false
    }
    awaitClose {
        if (isRegistered) runCatching { manager?.unregisterNetworkCallback(callback) }
    }
}.buffer(Channel.CONFLATED).distinctUntilChanged()
