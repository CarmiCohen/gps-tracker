package com.jd.app.sensor

/**
 * Holds back the work that needs the phone's first unlock since its start (ISSUE-DEC24.20-O313): the Sensor starts
 * before it, but external storage (the seat's models, the recordings) opens only after it. [whenUnlocked] runs its
 * action at once when open, otherwise at [onUnlocked]; each action runs once, on the caller's thread.
 */
class UnlockGate {
    private val pending = mutableListOf<() -> Unit>()
    private var unlocked = false

    val isUnlocked: Boolean get() = synchronized(this) { unlocked }

    fun whenUnlocked(action: () -> Unit) {
        val runNow = synchronized(this) {
            if (!unlocked) pending += action
            unlocked
        }
        if (runNow) action()
    }

    /** The phone was unlocked, or found unlocked; later calls do nothing. */
    fun onUnlocked() {
        val actions = synchronized(this) {
            if (unlocked) return
            unlocked = true
            pending.toList().also { pending.clear() }
        }
        actions.forEach { it() }
    }
}
