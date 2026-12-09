package com.jd.core.network

import com.jd.core.shared.SeatVerdictRequest
import kotlinx.serialization.json.Json
import org.json.JSONObject
import timber.log.Timber

/** Unknown fields are skipped, so a newer peer's additions do not break an older reader. */
private val verdictJson = Json { ignoreUnknownKeys = true }

/**
 * A Monitor's verdict on a seat event, or a removed example, to the Sensor of room `id` (ISSUE-DEC1.6-O188), inside
 * the relay's generic settings_update / settings_relay event. A type of its own, so a Sensor before Dec9.3 ignores it
 * instead of reading it as a teach tap. `req` is the [SeatVerdictRequest] as JSON text.
 */
internal object SeatVerdictWire {
    const val TYPE = "seat_verdict"

    fun encode(targetId: String, request: SeatVerdictRequest): JSONObject = JSONObject().apply {
        put("id", targetId)
        put("type", TYPE)
        put("req", verdictJson.encodeToString(request))
    }

    /** Returns null for another settings type or a malformed payload. */
    fun decode(data: JSONObject): SeatVerdictRequest? {
        if (data.optString("type") != TYPE) return null
        return try {
            verdictJson.decodeFromString<SeatVerdictRequest>(data.getString("req"))
        } catch (e: Exception) {
            Timber.e(e, "Failed to parse seat_verdict settings_relay")
            null
        }
    }
}
