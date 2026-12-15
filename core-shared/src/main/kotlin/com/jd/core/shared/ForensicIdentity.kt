package com.jd.core.shared

import java.util.UUID

/**
 * ForensicIdentity: Standardized identity generation for Tracker and Viewer (Point 25).
 * Centralizes the 64-char salted SHA-256 hashing logic.
 */
object ForensicIdentity {
    
    /**
     * Standardized prefix for forensic identifiers to distinguish between roles.
     */
    const val PREFIX_SENSOR = "SNS"
    const val PREFIX_MONITOR = "MON"

    /**
     * Standardized default forensic identifiers (Nov4.0).
     */
    const val DEFAULT_TRACKER_ID = "T"
    const val DEFAULT_MONITOR_ID = "V"

    /**
     * Returns the default identifier for the given role prefix.
     */
    fun getDefaultId(rolePrefix: String): String {
        return if (rolePrefix == PREFIX_SENSOR) DEFAULT_TRACKER_ID else DEFAULT_MONITOR_ID
    }

    /**
     * Generates a stable identity from a raw hardware ID and a persistent salt.
     */
    fun create(rawId: String, salt: String): String {
        return CryptoUtils.hashIdentity(rawId, salt)
    }
    
    fun generateSalt(): String = UUID.randomUUID().toString()

    /** What the identity store reads before an ID is set. */
    const val PENDING_ID = "PENDING_IDENTITY"

    /**
     * Validates that an ID is not blank (allows any sequence of characters including a single character) and is not
     * the store's placeholder: a new Sensor sends nothing until its user chose an ID, so it never joins the relay as
     * another Sensor's `T` (ISSUE-DEC13.5-O237).
     */
    fun isValid(id: String): Boolean {
        return id.isNotBlank() && id != PENDING_ID
    }

    /**
     * Why [monitorId] cannot be the Monitor's own ID while it is paired with [trackerId] (null: not paired), or null
     * when it can (ISSUE-NOV22.7-O135). The two must differ: the Monitor stores its own trail under its ID beside the
     * Sensor's rows, and the relay names a room after each ID. The pairing screen asks the same of a new Tracker ID.
     */
    fun monitorIdProblem(monitorId: String, trackerId: String?): String? = when {
        monitorId.isBlank() -> "The Monitor ID cannot be blank"
        trackerId != null && monitorId.trim() == trackerId.trim() -> "The Monitor ID and the Tracker ID must differ"
        else -> null
    }
}
