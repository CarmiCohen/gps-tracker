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
