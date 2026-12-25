package com.jd.app.sensor

import com.jd.core.shared.SensorBehaviour

/**
 * What the Sensor does with a detection set a Monitor sent: [stored] when it replaced the one in use, and [shareBack],
 * the set in use, when the Monitor sent an older one, so all Monitors alarm by one shared set (ISSUE-DEC23.20-O287).
 */
internal data class SensorBehaviourIntake(val stored: Boolean, val shareBack: SensorBehaviour?)

/**
 * Saves [received] through [save], which returns the set kept, and decides the reply. The same revision is never sent
 * back, so two phones holding one set do not answer each other (ISSUE-DEC23.20-O287).
 */
internal suspend fun takeSensorBehaviour(
    received: SensorBehaviour,
    save: suspend (SensorBehaviour) -> SensorBehaviour
): SensorBehaviourIntake {
    val kept = save(received)
    return SensorBehaviourIntake(stored = kept === received, shareBack = kept.takeIf { it.supersedes(received) })
}
