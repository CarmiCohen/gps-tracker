package com.jd.core.shared

import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.max

/**
 * TickOrchestrator: named periodic loops on monotonic time, with preemption and a last-tick heartbeat
 * for the watchdog.
 */
class TickOrchestrator {
    private val managedJobs = ConcurrentHashMap<String, Job>()
    private val preemptionSignals = ConcurrentHashMap<String, Channel<Unit>>()
    private val lastTickNanos = ConcurrentHashMap<String, AtomicLong>()

    /**
     * Launches a periodic loop with preemption support (ISSUE-DEC27.16-O352 (16)).
     * A running loop of the same name is replaced if [replaceRunning], otherwise kept and returned, so a
     * repeated start request does not restart a healthy loop. A replaced loop is cancelled and the new
     * one starts its first tick only after the old one has ended: two ticks of one name never overlap.
     */
    @Synchronized
    fun launchPeriodicLoop(
        name: String,
        scope: CoroutineScope,
        intervalProvider: () -> Long,
        replaceRunning: Boolean = true,
        block: suspend CoroutineScope.() -> Unit
    ): Job {
        val previous = managedJobs[name]
        if (!replaceRunning && previous?.isActive == true) return previous
        previous?.cancel()
        val signal = Channel<Unit>(capacity = Channel.CONFLATED)
        preemptionSignals[name] = signal
        lastTickNanos[name] = AtomicLong(System.nanoTime())

        val job = scope.launch {
            // Waited for even if this loop is replaced in turn, so a chain of replacements stays in order.
            if (previous != null) withContext(NonCancellable) { previous.join() }
            while (isActive) {
                val startTimeNanos = System.nanoTime()
                lastTickNanos[name]?.set(startTimeNanos)
                
                block()
                
                val elapsedMs = (System.nanoTime() - startTimeNanos) / 1_000_000
                val nextInterval = intervalProvider()
                val remaining = max(10L, nextInterval - elapsedMs)
                
                withTimeoutOrNull(remaining) {
                    signal.receive()
                }
            }
        }
        managedJobs[name] = job
        return job
    }

    /**
     * Returns the time since the last tick in nanoseconds for a specific loop.
     * Returns -1 if the loop is not running.
     */
    fun getNanosecondsSinceLastTick(name: String): Long {
        val lastTick = lastTickNanos[name]?.get() ?: return -1L
        return System.nanoTime() - lastTick
    }

    fun preemptLoop(name: String) {
        preemptionSignals[name]?.trySend(Unit)
    }

    @Synchronized
    fun cancelAll() {
        managedJobs.values.forEach { it.cancel() }
        managedJobs.clear()
        preemptionSignals.clear()
        lastTickNanos.clear()
    }
}
