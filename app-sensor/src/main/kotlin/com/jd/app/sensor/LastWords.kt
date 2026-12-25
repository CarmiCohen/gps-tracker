package com.jd.app.sensor

import android.content.Intent
import com.jd.core.shared.SilenceCause

/** The SIM broadcast Android still sends; hidden from the SDK, so named here. */
const val ACTION_SIM_STATE_CHANGED = "android.intent.action.SIM_STATE_CHANGED"
private const val EXTRA_SIM_STATE = "ss"
private const val SIM_STATE_ABSENT = "ABSENT"
// The broadcast's slot: SubscriptionManager.EXTRA_SLOT_INDEX (in the SDK from API 30), and the older hidden key.
private const val EXTRA_SLOT_INDEX = "android.telephony.extra.SLOT_INDEX"
private const val EXTRA_SLOT = "slot"

/** A SIM slot not known. */
const val NO_SLOT = -1
private const val MAX_SLOT = 15

/** The system broadcasts that may come right before the Sensor is cut off (ISSUE-NOV22.10-O137). */
val LAST_WORD_ACTIONS = listOf(Intent.ACTION_SHUTDOWN, Intent.ACTION_AIRPLANE_MODE_CHANGED, ACTION_SIM_STATE_CHANGED)

/** [slot] when it names a SIM slot, else [NO_SLOT] (Android's invalid and default-slot values). */
fun slotOrUnknown(slot: Int): Int = if (slot in 0..MAX_SLOT) slot else NO_SLOT

/**
 * The SIM carrying the Sensor's data, from the default network (ISSUE-DEC25.9-O322). A pulled SIM cuts the data
 * before Android announces it, so the network last made the default counts, not the one now: the cellular slot
 * stays after that network is lost, until another network becomes the default.
 */
class DataPathWatch {
    /** Null: the last default network was not cellular; [NO_SLOT]: cellular on a slot not known. */
    @Volatile var cellularSlot: Int? = null
        private set

    fun onDefaultNetwork(isCellular: Boolean, slot: Int) {
        cellularSlot = if (isCellular) slotOrUnknown(slot) else null
    }
}

/** The SIM in [simSlot] carried the Sensor's data; a slot not known on either side matches (ISSUE-DEC25.9-O322). */
fun carriedData(cellularSlot: Int?, simSlot: Int): Boolean =
    cellularSlot != null && (cellularSlot == NO_SLOT || simSlot == NO_SLOT || cellularSlot == simSlot)

/**
 * The last word a system broadcast calls for, or null (ISSUE-NOV22.10-O137). [isAirplaneModeOn], [simState] and
 * [simSlot] are the broadcast's extras; a removed SIM only cuts the Sensor off when it carried its data
 * ([cellularSlot], from [DataPathWatch]; ISSUE-DEC25.9-O322).
 */
fun lastWordFor(
    action: String?,
    isAirplaneModeOn: Boolean,
    simState: String?,
    simSlot: Int,
    cellularSlot: Int?,
    batteryLevel: Int?,
    isPluggedIn: Boolean
): SilenceCause? = when (action) {
    Intent.ACTION_SHUTDOWN -> SilenceCause.ofShutdown(batteryLevel, isPluggedIn)
    Intent.ACTION_AIRPLANE_MODE_CHANGED -> SilenceCause.AIRPLANE_MODE.takeIf { isAirplaneModeOn }
    ACTION_SIM_STATE_CHANGED ->
        SilenceCause.SIM_REMOVED.takeIf { simState == SIM_STATE_ABSENT && carriedData(cellularSlot, slotOrUnknown(simSlot)) }
    else -> null
}

/** [lastWordFor] with the extras read from [intent]. */
fun lastWordFor(intent: Intent, cellularSlot: Int?, batteryLevel: Int?, isPluggedIn: Boolean): SilenceCause? =
    lastWordFor(
        action = intent.action,
        isAirplaneModeOn = intent.getBooleanExtra("state", false),
        simState = intent.getStringExtra(EXTRA_SIM_STATE),
        simSlot = intent.getIntExtra(EXTRA_SLOT_INDEX, intent.getIntExtra(EXTRA_SLOT, NO_SLOT)),
        cellularSlot = cellularSlot,
        batteryLevel = batteryLevel,
        isPluggedIn = isPluggedIn
    )
