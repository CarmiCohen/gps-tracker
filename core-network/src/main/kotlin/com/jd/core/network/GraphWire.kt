package com.jd.core.network

import com.jd.core.shared.GraphRequest
import com.jd.core.shared.GraphSample
import com.jd.core.shared.SensorGraphBatch
import com.jd.core.shared.decodeGraphSamples
import com.jd.core.shared.decodeGraphSamplesCompressed
import com.jd.core.shared.encodeGraphSamples
import com.jd.core.shared.encodeGraphSamplesCompressed
import org.json.JSONObject
import timber.log.Timber

/**
 * A Monitor's Graphs screen asking the Sensor of room `id` for its samples newer than `after`, the newest one the
 * Monitor holds on the Sensor's clock (ISSUE-NOV10.8-O84 part 3). Like the Info request it rides the relay's generic
 * settings_update / settings_relay event, so the relay needs no change. `gz` asks for the compressed answer
 * (ISSUE-NOV15.6-O100 part 1); `sec_after`, sent while a short period is shown, also asks for the per-second samples
 * newer than it (ISSUE-NOV30.1-O180).
 */
internal object GraphRequestWire {
    const val TYPE = "graph_request"

    fun encode(targetId: String, afterMs: Long, secondsAfterMs: Long? = null): JSONObject = JSONObject().apply {
        put("id", targetId)
        put("type", TYPE)
        put("after", afterMs)
        put("gz", true)
        secondsAfterMs?.let { put("sec_after", it) }
    }

    /** The request, or null for another settings type. */
    fun decode(data: JSONObject): GraphRequest? =
        if (data.optString("type") == TYPE) {
            GraphRequest(
                afterMs = data.optLong("after", 0L),
                compressed = data.optBoolean("gz", false),
                secondsAfterMs = if (data.has("sec_after")) data.optLong("sec_after", 0L) else null
            )
        } else {
            null
        }
}

/**
 * The Sensor's samples for its Monitors (ISSUE-NOV10.8-O84 part 3), at most
 * [com.jd.core.shared.GRAPH_SAMPLES_PER_MESSAGE] a message, far below the relay's 1 MB message limit; `id` is the
 * Sensor's own ID, and the samples are either `samples`, JSON text with one array each, or, when the Monitor asked for
 * it, `gz`, the same text gzipped in Base64 (ISSUE-NOV15.6-O100 part 1). `sec` marks the per-second samples of the
 * short periods (ISSUE-NOV30.1-O180).
 */
internal object GraphSamplesWire {
    const val TYPE = "graph_samples"

    fun encode(sensorId: String, samples: List<GraphSample>, compressed: Boolean = false, isSeconds: Boolean = false): JSONObject = JSONObject().apply {
        put("id", sensorId)
        put("type", TYPE)
        if (compressed) put("gz", encodeGraphSamplesCompressed(samples)) else put("samples", encodeGraphSamples(samples))
        if (isSeconds) put("sec", true)
    }

    /** Returns null for another settings type or a malformed payload; a malformed sample alone is skipped. */
    fun decode(data: JSONObject): SensorGraphBatch? {
        if (data.optString("type") != TYPE) return null
        return try {
            val samples = if (data.has("gz")) decodeGraphSamplesCompressed(data.getString("gz")) else decodeGraphSamples(data.getString("samples"))
            SensorGraphBatch(trackerId = data.getString("id"), samples = samples, isSeconds = data.optBoolean("sec", false))
        } catch (e: Exception) {
            Timber.e(e, "Failed to parse graph_samples settings_relay")
            null
        }
    }
}
