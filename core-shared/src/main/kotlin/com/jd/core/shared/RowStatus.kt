package com.jd.core.shared

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/**
 * What a Sensor row means (ISSUE-DEC27.16-O352 (24)): a named value in the code, its [code] only at the edges (the
 * wire's `status`, the forensic buffer, the Monitor's trail table, the settings file). A code no value names, from an
 * older stored row or a newer Sensor, is kept as it came, so it is stored and shown unchanged; only [fromWire] makes one.
 */
@JvmInline
@Serializable(with = RowStatusSerializer::class)
value class RowStatus private constructor(val code: String) {

    /** An ordinary row: no alarm, no jump. */
    val isOrdinary: Boolean get() = this == VALID || this == NO_FIX

    /** A JUMP or OUTLIER fix: a jump marker off the trail line, no alarm (ISSUE-DEC26.5-O338). */
    val isJump: Boolean get() = this == JUMP || this == OUTLIER

    /** The Sensor said it has no fix. */
    val isNoFix: Boolean get() = this == NO_FIX || this == GPS_SIGNAL_LOSS

    override fun toString(): String = code

    companion object {
        val VALID = RowStatus("VALID")
        val NO_FIX = RowStatus("NO_FIX")
        /** Read as no fix too, as the Monitor always has. */
        val GPS_SIGNAL_LOSS = RowStatus("GPS_SIGNAL_LOSS")
        val JUMP = RowStatus("JUMP")
        val OUTLIER = RowStatus("OUTLIER")
        val STALLED = RowStatus("STALLED")
        val TAMPER = RowStatus("TAMPER")
        /** The tracker left all Home Points (ISSUE-NOV8.13-O51). */
        val GEOFENCE_BREACH = RowStatus("GEOFENCE_BREACH")
        /** A sudden loud noise (ISSUE-NOV5.2-O11 Group 4). */
        val ACOUSTIC_ALERT = RowStatus("ACOUSTIC_ALERT")
        /** The resting tracker is tilted (ISSUE-NOV5.2-O11 Group 5). */
        val TILT_ALERT = RowStatus("TILT_ALERT")
        /** The resting tracker is lifted (ISSUE-NOV5.2-O11 Group 5). */
        val LIFT_ALERT = RowStatus("LIFT_ALERT")
        /** Someone sits on the seat the tracker rests on (ISSUE-NOV25.22-O150). */
        val SIT_ALERT = RowStatus("SIT_ALERT")
        /** The resting tracker is knocked or shaken (ISSUE-NOV5.2-O11 Group 7). */
        val VIBRATION_ALERT = RowStatus("VIBRATION_ALERT")
        /** The light at it rises suddenly (ISSUE-NOV22.4-O130). */
        val LIGHT_ALERT = RowStatus("LIGHT_ALERT")
        /** The Sensor judges its signals jammed (ISSUE-DEC1.2-O184). */
        val JAMMING_ALERT = RowStatus("JAMMING_ALERT")

        /** Every named value. */
        val known: List<RowStatus> = listOf(
            VALID, NO_FIX, GPS_SIGNAL_LOSS, JUMP, OUTLIER, STALLED, TAMPER, GEOFENCE_BREACH, ACOUSTIC_ALERT,
            TILT_ALERT, LIFT_ALERT, SIT_ALERT, VIBRATION_ALERT, LIGHT_ALERT, JAMMING_ALERT
        )

        /** The status of a stored or received [code]; an empty one, from a row without a status, is VALID. */
        fun fromWire(code: String): RowStatus = if (code.isEmpty()) VALID else RowStatus(code)

        /** The status of a movement check's verdict. */
        fun of(status: SentinelLogic.SentinelStatus): RowStatus = when (status) {
            SentinelLogic.SentinelStatus.VALID -> VALID
            SentinelLogic.SentinelStatus.JUMP -> JUMP
            SentinelLogic.SentinelStatus.STALLED -> STALLED
            SentinelLogic.SentinelStatus.TAMPER -> TAMPER
            SentinelLogic.SentinelStatus.OUTLIER -> OUTLIER
        }
    }
}

/** The status as its [RowStatus.code] string, so a stored row reads as before. */
object RowStatusSerializer : KSerializer<RowStatus> {
    override val descriptor = PrimitiveSerialDescriptor("com.jd.core.shared.RowStatus", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: RowStatus) = encoder.encodeString(value.code)
    override fun deserialize(decoder: Decoder): RowStatus = RowStatus.fromWire(decoder.decodeString())
}
