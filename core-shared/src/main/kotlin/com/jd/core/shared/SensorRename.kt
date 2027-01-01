package com.jd.core.shared

/**
 * A Sensor's own change of its ID, told to the Monitors of its old room before it leaves it, so they follow it instead
 * of reading the silence of the old ID as an outage (ISSUE-JAN1.2-O386). [atMs] is the Sensor's clock at the rename:
 * the Sensor was alive then, so a silence of [toId] whose last row is older is stale.
 */
data class SensorRename(val fromId: String, val toId: String, val atMs: Long = 0L) {
    companion object {
        /**
         * The rename when the Sensor joined as [previousId] and now joins as [nextId]; null for the first join (no
         * previous ID), an unchanged or invalid ID.
         */
        fun between(previousId: String?, nextId: String, atMs: Long = 0L): SensorRename? =
            if (previousId != null && previousId != nextId && ForensicIdentity.isValid(previousId) && ForensicIdentity.isValid(nextId)) {
                SensorRename(previousId, nextId, atMs)
            } else null
    }

    /** Whether a Monitor paired with [targetId] follows this rename. */
    fun concerns(targetId: String?): Boolean = targetId == fromId

    /**
     * Whether a silence of Sensor [trackerId] whose last row was taken at [lastSensorTimeMs] (the Sensor's clock) is
     * older than this rename to it: the relay may still hold such a silence when the new ID was in use before.
     */
    fun outdatesSilence(trackerId: String, lastSensorTimeMs: Long): Boolean = trackerId == toId && lastSensorTimeMs <= atMs
}
