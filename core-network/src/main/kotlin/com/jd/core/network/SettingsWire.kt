package com.jd.core.network

import com.jd.core.shared.GeofenceConfig
import com.jd.core.shared.RelayTrafficReport
import com.jd.core.shared.SensorBehaviour
import com.jd.core.shared.SensorEventBatch
import com.jd.core.shared.SensorGraphBatch
import com.jd.core.shared.SensorInfo
import com.jd.core.shared.SensorSetupReport
import org.json.JSONObject

/** One message of the relay's generic settings_update / settings_relay event, as [SettingsWire.decode] reads it. */
sealed interface SettingsMessage {
    /** The Monitor's Home Points for the Sensor (ISSUE-NOV8.13-O51). */
    data class Geofence(val config: GeofenceConfig) : SettingsMessage

    /** The Monitor's detection settings for the Sensor (ISSUE-NOV10.8-O83). */
    data class Behaviour(val behaviour: SensorBehaviour) : SettingsMessage

    /** The Sensor's phone setup report (ISSUE-NOV10.8-O83 part 2). */
    data class Setup(val report: SensorSetupReport) : SettingsMessage

    /** The Sensor's newest events (ISSUE-NOV10.8-O84). */
    data class Events(val batch: SensorEventBatch) : SettingsMessage

    /** A Monitor asking for the Sensor's events newer than [afterMs] (ISSUE-NOV15.4-O98 part 4). */
    data class EventsRequest(val afterMs: Long) : SettingsMessage

    /** The Sensor's detailed Info (ISSUE-NOV10.8-O84 part 2). */
    data class Info(val info: SensorInfo) : SettingsMessage

    /** A Monitor's Info screen asking for the Info, with the satellite list when [withSatellites]. */
    data class InfoRequest(val withSatellites: Boolean) : SettingsMessage

    /** A Monitor's Graphs screen asking for samples (ISSUE-NOV10.8-O84 part 3). */
    data class GraphRequest(val request: com.jd.core.shared.GraphRequest) : SettingsMessage

    /** The Sensor's graph samples (ISSUE-NOV10.8-O84 part 3). */
    data class GraphSamples(val batch: SensorGraphBatch) : SettingsMessage

    /** A Monitor's teach page: a tapped label, or the page open or closed (ISSUE-DEC1.6-O188). */
    data class SeatTeach(val request: com.jd.core.shared.SeatTeachRequest) : SettingsMessage

    /** A Monitor's verdict on a seat event, or a removed example (ISSUE-DEC1.6-O188). */
    data class SeatVerdict(val request: com.jd.core.shared.SeatVerdictRequest) : SettingsMessage

    /** A Monitor's app is or is not on its phone's screen (SIMP-NOV22.8-S2). */
    data class View(val isForeground: Boolean) : SettingsMessage

    /** A Monitor's chase command (ISSUE-DEC22.7-O264 stage 2). */
    data class Chase(val command: com.jd.core.shared.ChaseCommand) : SettingsMessage

    /** The relay's traffic totals, sent by the relay itself to the Sensor (ISSUE-NOV27.1-O166). */
    data class RelayTraffic(val report: RelayTrafficReport) : SettingsMessage

    /** The relay's word that two phones joined as one Sensor (ISSUE-DEC15.4-O243). */
    data class DuplicateSensor(val notice: com.jd.core.shared.DuplicateSensorNotice) : SettingsMessage

    /** The relay's silence notice, sent to a Monitor at its join while the Sensor stays silent (ISSUE-DEC24.0-O288). */
    data class Silence(val silence: SensorSilence) : SettingsMessage

    /** The relay's list of the Monitors' push tokens, sent to the Sensor only (ISSUE-DEC27.16-O352 (5)). */
    data class PushTokens(val tokens: SensorPushTokens) : SettingsMessage

    /** The Sensor's new ID, sent to its old room before it leaves it (ISSUE-JAN1.2-O386). */
    data class Renamed(val rename: com.jd.core.shared.SensorRename) : SettingsMessage

    /** The relay's start time, sent by the relay to each phone at its join (ISSUE-JAN1.7-O387). */
    data class RelayStart(val startedAtMs: Long) : SettingsMessage
}

/** The relay's `relay_start` notice (ISSUE-JAN1.7-O387): `start` the relay's start time, the same at every join of one run. */
internal object RelayStartWire {
    const val TYPE = "relay_start"

    fun decode(data: JSONObject): Long? = data.optLong("start", 0L).takeIf { it > 0L }
}

/**
 * The Sensor's `sensor_renamed` message (ISSUE-JAN1.2-O386): `id` the old ID, whose room the relay forwards it to, `to`
 * the new one. The relay forwards it like any settings message, so it needs no relay change.
 */
internal object SensorRenameWire {
    const val TYPE = "sensor_renamed"

    fun encode(rename: com.jd.core.shared.SensorRename): JSONObject = JSONObject().apply {
        put("id", rename.fromId)
        put("type", TYPE)
        put("to", rename.toId)
        put("ts", rename.atMs)
    }

    fun decode(data: JSONObject): com.jd.core.shared.SensorRename? =
        com.jd.core.shared.SensorRename.between(data.optString("id"), data.optString("to"), data.optLong("ts", 0L))
}

/**
 * The relay's `duplicate_sensor` notice (ISSUE-DEC15.4-O243): `id` the Sensor ID, `phones` how many installs are joined
 * as it; one or none clears the warning.
 */
internal object DuplicateSensorWire {
    const val TYPE = "duplicate_sensor"

    fun decode(data: JSONObject): com.jd.core.shared.DuplicateSensorNotice? {
        val id = data.optString("id").takeIf { it.isNotBlank() } ?: return null
        if (!data.has("phones")) return null
        val phones = data.optInt("phones", -1).takeIf { it >= 0 } ?: return null
        return com.jd.core.shared.DuplicateSensorNotice(id, phones)
    }

    /** The pushed copy of the notice (ISSUE-DEC15.6-O244); null unless it is a readable `duplicate_sensor`. */
    fun decodeText(text: String): com.jd.core.shared.DuplicateSensorNotice? {
        val data = runCatching { JSONObject(text) }.getOrNull() ?: return null
        return if (data.optString("type") == TYPE) decode(data) else null
    }
}

/**
 * The relay's traffic totals since its start (ISSUE-NOV27.1-O166), sent by the relay to the Sensor's sockets only:
 * `start` the relay's start time, `in` and `out` bytes, `kinds` in plus out bytes per message kind.
 */
internal object RelayTrafficWire {
    const val TYPE = "relay_traffic"

    fun decode(data: JSONObject): RelayTrafficReport? {
        if (data.optString("type") != TYPE) return null
        return try {
            val kinds = data.optJSONObject("kinds")
            RelayTrafficReport(
                startedAtMs = data.getLong("start"),
                inBytes = data.getLong("in"),
                outBytes = data.getLong("out"),
                kinds = kinds?.keys()?.asSequence()?.associateWith { kinds.getLong(it) } ?: emptyMap()
            )
        } catch (_: Exception) {
            null
        }
    }
}

/**
 * The single decoder of the settings event (SIMP-NOV15.3-S1): it reads `type` once and hands the payload to the one
 * wire object that owns it, so a message is decoded once, not by every wire object in turn. Each wire object still
 * returns null for a type that is not its own, which keeps [SensorSetupWire.decodeText] safe for pushed text.
 */
object SettingsWire {
    /** Null for a type this version does not know (from a newer peer) or a malformed payload. */
    fun decode(data: JSONObject): SettingsMessage? = when (data.optString("type")) {
        GeofenceWire.TYPE -> GeofenceWire.decode(data)?.let(SettingsMessage::Geofence)
        SensorBehaviourWire.TYPE -> SensorBehaviourWire.decode(data)?.let(SettingsMessage::Behaviour)
        SensorSetupWire.TYPE -> SensorSetupWire.decode(data)?.let(SettingsMessage::Setup)
        SensorEventsWire.TYPE -> SensorEventsWire.decode(data)?.let(SettingsMessage::Events)
        EventsRequestWire.TYPE -> EventsRequestWire.decode(data)?.let(SettingsMessage::EventsRequest)
        SensorInfoWire.TYPE -> SensorInfoWire.decode(data)?.let(SettingsMessage::Info)
        InfoRequestWire.TYPE -> InfoRequestWire.decode(data)?.let(SettingsMessage::InfoRequest)
        GraphRequestWire.TYPE -> GraphRequestWire.decode(data)?.let(SettingsMessage::GraphRequest)
        GraphSamplesWire.TYPE -> GraphSamplesWire.decode(data)?.let(SettingsMessage::GraphSamples)
        SeatTeachWire.TYPE -> SeatTeachWire.decode(data)?.let(SettingsMessage::SeatTeach)
        SeatVerdictWire.TYPE -> SeatVerdictWire.decode(data)?.let(SettingsMessage::SeatVerdict)
        MonitorViewWire.TYPE -> MonitorViewWire.decode(data)?.let(SettingsMessage::View)
        ChaseCommandWire.TYPE -> ChaseCommandWire.decode(data)?.let(SettingsMessage::Chase)
        RelayTrafficWire.TYPE -> RelayTrafficWire.decode(data)?.let(SettingsMessage::RelayTraffic)
        DuplicateSensorWire.TYPE -> DuplicateSensorWire.decode(data)?.let(SettingsMessage::DuplicateSensor)
        SensorSilenceWire.TYPE -> SensorSilenceWire.decode(data)?.let(SettingsMessage::Silence)
        PushTokensWire.TYPE -> PushTokensWire.decode(data)?.let(SettingsMessage::PushTokens)
        SensorRenameWire.TYPE -> SensorRenameWire.decode(data)?.let(SettingsMessage::Renamed)
        RelayStartWire.TYPE -> RelayStartWire.decode(data)?.let(SettingsMessage::RelayStart)
        else -> null
    }

    /** The key of the sending Monitor's own ID in each message a Monitor sends to its Sensor (ISSUE-NOV22.7-O135). */
    const val FROM = "from"

    /** [payload], a Monitor's message to its Sensor, with the Monitor's own [monitorId] (ISSUE-NOV22.7-O135). */
    fun fromMonitor(payload: JSONObject, monitorId: String?): JSONObject = payload.apply { monitorId?.let { put(FROM, it) } }

    /**
     * The ID of the Monitor that sent [message], read from its payload [data] (ISSUE-NOV22.7-O135); null for a Sensor's
     * message, and for one from a Monitor before Nov22.7, which sends no ID.
     */
    fun monitorIdOf(data: JSONObject, message: SettingsMessage?): String? = when (message) {
        is SettingsMessage.Geofence, is SettingsMessage.Behaviour, is SettingsMessage.EventsRequest,
        is SettingsMessage.InfoRequest, is SettingsMessage.GraphRequest,
        is SettingsMessage.SeatTeach, is SettingsMessage.SeatVerdict,
        is SettingsMessage.View, is SettingsMessage.Chase -> data.optString(FROM).takeIf { it.isNotBlank() }
        else -> null
    }
}
