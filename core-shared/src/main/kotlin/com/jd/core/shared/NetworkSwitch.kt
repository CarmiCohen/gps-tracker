package com.jd.core.shared

/** A change of the phone's default network: [from] null after a loss, [to] null for a loss (ISSUE-DEC26.2-O327). */
data class NetworkChange<K : Any>(val from: K?, val to: K?)

/**
 * Tells when the phone's default network is no longer the one the relay socket was opened on (ISSUE-DEC26.2-O327):
 * another network became the default, or the default was lost. The first network seen is the socket's own, so it is
 * no change. A network is told by its handle [N]; [K] is its kind, for the Events line.
 */
class DefaultNetworkSwitch<N : Any, K : Any> {
    private var current: N? = null
    private var currentKind: K? = null
    private var isKnown = false

    /** Whether [network] is not the default seen last. */
    @Synchronized
    fun isNew(network: N): Boolean = !isKnown || network != current

    /** [network] of [kind] is the default now; a change when it replaces another one or follows a loss. */
    @Synchronized
    fun onDefault(network: N, kind: K): NetworkChange<K>? {
        if (isKnown && network == current) return null
        val change = if (isKnown) NetworkChange(currentKind, kind) else null
        current = network
        currentKind = kind
        isKnown = true
        return change
    }

    /** [network] was lost; a change when it was the default. */
    @Synchronized
    fun onLost(network: N): NetworkChange<K>? {
        if (network != current) return null
        val change = NetworkChange(currentKind, null)
        current = null
        currentKind = null
        return change
    }
}

/**
 * Whether the phone's default network has internet, kept from the default-network callbacks instead of a poll
 * (ISSUE-DEC28.12-O362). A network is told by its handle [N]; a loss or block of any other network changes nothing.
 * Each call returns the state after it.
 */
class DefaultNetworkInternet<N : Any> {
    private var current: N? = null
    private var hasInternet = false
    private var isBlocked = false

    @get:Synchronized
    val isAvailable: Boolean get() = current != null && hasInternet && !isBlocked

    /** [network] is the default now, with or without the internet capability. */
    @Synchronized
    fun onCapabilities(network: N, internet: Boolean): Boolean {
        if (network != current) isBlocked = false
        current = network
        hasInternet = internet
        return isAvailable
    }

    /** The system blocks or unblocks [network] for this app, as in Doze or Data Saver. */
    @Synchronized
    fun onBlocked(network: N, blocked: Boolean): Boolean {
        if (network == current) isBlocked = blocked
        return isAvailable
    }

    @Synchronized
    fun onLost(network: N): Boolean {
        if (network == current) {
            current = null
            hasInternet = false
            isBlocked = false
        }
        return isAvailable
    }
}

/** The Events line of a network change (ISSUE-DEC26.2-O327): `Network: Wi-Fi to Mobile`, `Network lost: Wi-Fi`, `Network back: Mobile`. */
fun networkChangeText(change: NetworkChange<UserTextKey>): UserText {
    val from = change.from
    val to = change.to
    return when {
        to == null -> userText(UserTextKey.NETWORK_LOST, UserTextArg.of(from ?: UserTextKey.NETWORK_OTHER))
        from == null -> userText(UserTextKey.NETWORK_BACK, UserTextArg.of(to))
        else -> userText(UserTextKey.NETWORK_SWITCHED, UserTextArg.of(from), UserTextArg.of(to))
    }
}
