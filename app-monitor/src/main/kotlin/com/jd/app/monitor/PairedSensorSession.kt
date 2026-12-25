package com.jd.app.monitor

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * Runs [session] for the paired Sensor and starts it again from the beginning whenever another Sensor is paired, such as
 * by a settings import while the session runs (ISSUE-DEC24.20-O312); none runs while unpaired. [onLeft] gets the Sensor
 * the session stopped following, after its session has ended, so what belonged to it can be dropped.
 */
internal suspend fun followPairedSensor(
    targetIds: Flow<String?>,
    onLeft: suspend (String) -> Unit,
    session: suspend (String) -> Unit
) {
    var followed: String? = null
    targetIds.distinctUntilChanged().collectLatest { targetId ->
        followed?.let { onLeft(it) }
        followed = targetId
        if (targetId != null) session(targetId)
    }
}
