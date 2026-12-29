package com.jd.core.network

import org.json.JSONObject

/** The push tokens of Sensor [sensorId]'s Monitors, as the relay holds them (ISSUE-DEC27.16-O352 (5)). */
data class SensorPushTokens(val sensorId: String, val tokens: List<String>)

/**
 * The relay's `push_tokens` notice, sent to a Sensor's sockets only, at its join and at each change of the room's list
 * (ISSUE-DEC27.16-O352 (5)): `id` the Sensor ID, `tokens` the Monitors' push tokens. The Sensor names them again in its
 * join as `pushTokens`.
 */
internal object PushTokensWire {
    const val TYPE = "push_tokens"
    const val JOIN_KEY = "pushTokens"

    /** The notice, or null for another type, a missing ID or no token list. */
    fun decode(data: JSONObject): SensorPushTokens? {
        if (data.optString("type") != TYPE) return null
        val id = data.optString("id").takeIf { it.isNotBlank() } ?: return null
        val array = data.optJSONArray("tokens") ?: return null
        val tokens = (0 until array.length()).mapNotNull { array.opt(it) as? String }.filter { it.isNotEmpty() }
        return SensorPushTokens(id, tokens.distinct())
    }
}
