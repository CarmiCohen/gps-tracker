package com.jd.core.network

import com.jd.core.shared.SeatTeachRequest
import kotlinx.serialization.json.Json
import org.json.JSONObject
import timber.log.Timber

/** Unknown fields are skipped, so a newer peer's additions do not break an older reader. */
private val teachJson = Json { ignoreUnknownKeys = true }

/**
 * A Monitor's teach page to the Sensor of room `id` (ISSUE-DEC1.6-O188): a tapped label or the page open or closed,
 * inside the relay's generic settings_update / settings_relay event, so the relay needs no change and a Sensor before
 * Dec9.1 ignores it. `req` is the [SeatTeachRequest] as JSON text.
 */
internal object SeatTeachWire {
    const val TYPE = "seat_teach"

    fun encode(targetId: String, request: SeatTeachRequest): JSONObject = JSONObject().apply {
        put("id", targetId)
        put("type", TYPE)
        put("req", teachJson.encodeToString(request))
    }

    /** Returns null for another settings type or a malformed payload. */
    fun decode(data: JSONObject): SeatTeachRequest? {
        if (data.optString("type") != TYPE) return null
        return try {
            teachJson.decodeFromString<SeatTeachRequest>(data.getString("req"))
        } catch (e: Exception) {
            Timber.e(e, "Failed to parse seat_teach settings_relay")
            null
        }
    }
}
