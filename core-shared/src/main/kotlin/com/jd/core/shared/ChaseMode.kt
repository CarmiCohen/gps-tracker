package com.jd.core.shared

/** The Monitor's chase command (ISSUE-DEC22.7-O264 stage 2): the automatic rule, or chase mode forced on or off. */
enum class ChaseCommand { AUTO, ON, OFF }

/**
 * Chase mode (ISSUE-DEC22.7-O264): during a home-area breach, on a battery below [CHASE_ENTRY_BATTERY_PERCENT] and
 * without outside power, the Sensor keeps only its location, the theft alarm and the battery warning. Its fix and row
 * interval grows as the battery drops ([chaseIntervalMs]). It ends when the breach ends (home again) or the phone gets
 * power; an unknown battery level starts none. The Monitor's [command] forces it on or off during a breach only; home
 * again it is [ChaseCommand.AUTO] once more. The sensing loop alone calls [update]; [isOn] and [command] may be read
 * anywhere.
 */
class ChaseMode {
    @Volatile
    var isOn: Boolean = false
        private set

    @Volatile
    var command: ChaseCommand = ChaseCommand.AUTO
        private set

    enum class Change { STARTED, ENDED_HOME, ENDED_POWER, ENDED_BY_MONITOR }

    /** What a received command did: taken, or ignored because the Sensor is in its home area. */
    enum class CommandResult { TAKEN, AT_HOME }

    /**
     * Reads one tick's state with the Monitor's [newCommand] received since the last tick, if any; the change it
     * makes, or null. [commandResult] tells what that command did.
     */
    fun update(isBreached: Boolean, batteryPercent: Int?, hasPower: Boolean, newCommand: ChaseCommand? = null): Change? {
        commandResult = newCommand?.let { if (isBreached) CommandResult.TAKEN else CommandResult.AT_HOME }
        command = when {
            !isBreached -> ChaseCommand.AUTO
            newCommand != null -> newCommand
            else -> command
        }
        val shouldRun = isBreached && when (command) {
            ChaseCommand.ON -> true
            ChaseCommand.OFF -> false
            ChaseCommand.AUTO -> !hasPower && batteryPercent != null && batteryPercent < CHASE_ENTRY_BATTERY_PERCENT
        }
        if (shouldRun == isOn) return null
        isOn = shouldRun
        return when {
            shouldRun -> Change.STARTED
            !isBreached -> Change.ENDED_HOME
            commandResult == CommandResult.TAKEN -> Change.ENDED_BY_MONITOR
            else -> Change.ENDED_POWER
        }
    }

    /** What the command given to the last [update] did; null when it had none. */
    var commandResult: CommandResult? = null
        private set

    companion object {
        const val CHASE_ENTRY_BATTERY_PERCENT = 90

        /** Below the relay's 35 s silence limit, so held rows never make the Sensor look silent. */
        const val CHASE_BATCH_MS = 30_000L

        /** The fix and row interval: 5 s down to 50 %, 15 s down to 20 %, 30 s below. */
        fun chaseIntervalMs(batteryPercent: Int?): Long = when {
            batteryPercent == null || batteryPercent >= 50 -> 5_000L
            batteryPercent >= 20 -> 15_000L
            else -> 30_000L
        }

        /** How long a fix stays current in chase mode: one interval and a margin for the fix's own delay. */
        fun chaseFixCurrentMs(intervalMs: Long): Long = intervalMs + 5_000L
    }
}

/**
 * Holds chase mode's rows, so the radio wakes once per batch, not once per row (ISSUE-DEC22.7-O264). A batch goes when
 * the next row would come later than [limitMs] after the last batch, or with an alarm row, which goes at once.
 */
class ChaseRowBatch(private val limitMs: Long = ChaseMode.CHASE_BATCH_MS) {
    private val held = mutableListOf<LocationUpdate>()
    private var lastSentMs: Long? = null

    /** Holds [row] (an owned copy), taken at [nowMs] (monotonic); the rows to send now, oldest first, or none. */
    fun offer(row: LocationUpdate, nowMs: Long, intervalMs: Long): List<LocationUpdate> {
        held += row
        val last = lastSentMs
        if (!row.isCritical && last != null && nowMs - last + intervalMs <= limitMs) return emptyList()
        lastSentMs = nowMs
        return take()
    }

    /** The rows still held, oldest first, for the end of chase mode; the next chase sends its first row at once. */
    fun drain(): List<LocationUpdate> {
        lastSentMs = null
        return take()
    }

    private fun take(): List<LocationUpdate> = held.toList().also { held.clear() }
}
