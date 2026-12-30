package com.jd.core.network

import com.jd.core.shared.LocationUpdate
import java.util.concurrent.ConcurrentLinkedDeque
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * SignalingQueue: the Sensor's bounded queue of rows not yet sent.
 * Atomic size, critical rows kept when full, duplicates dropped, rows marked as buffered; a lock guards the
 * queue and a failed flush is put back in order by pushFront (ISSUE-NOV6.0-O24).
 * Criticality comes from [LocationUpdate.isCritical], not from the status text.
 */
class SignalingQueue(private val maxCapacity: Int = 5000) {
    private val queue = ConcurrentLinkedDeque<LocationUpdate>()
    private val currentSize = AtomicInteger(0)
    private val seenSequenceIds = HashSet<Long>()
    private val lock = ReentrantLock()

    /**
     * Offers a new update to the queue, kept as a buffered copy (ISSUE-DEC28.16-O364). If full, drops the oldest non-critical update.
     */
    fun offer(offered: LocationUpdate) = lock.withLock {
        val update = offered.copy(isBuffered = true)

        // Sequence deduplication for ordinary updates
        if (update.sequenceId > 0 && !update.isCritical) {
            if (seenSequenceIds.contains(update.sequenceId)) {
                return@withLock // Ignore duplicate during partition buffering
            }
            seenSequenceIds.add(update.sequenceId)
        }

        if (currentSize.get() >= maxCapacity) {
            val removed = dropOldestNonCriticalLocked()
            if (removed) currentSize.decrementAndGet()
        }
        
        if (currentSize.get() < maxCapacity) {
            queue.offerLast(update)
            currentSize.incrementAndGet()
        }
    }

    /**
     * Pushes a batch of failed updates back to the front of the queue in their original order. When full, the oldest
     * ordinary rows go, the batch's own first: a critical one takes an ordinary row's place (ISSUE-DEC27.16-O352).
     * Returns how many were dropped.
     */
    fun pushFront(updates: List<LocationUpdate>): Int = lock.withLock {
        var dropped = 0
        // Push in reverse order so updates[0] ends up at the very front of queue
        for (failed in updates.asReversed()) {
            val update = failed.copy(isBuffered = true)
            if (currentSize.get() >= maxCapacity) {
                if (!update.isCritical || !dropOldestNonCriticalLocked(allowCritical = false)) {
                    dropped++
                    continue
                }
                currentSize.decrementAndGet()
            }
            if (update.sequenceId > 0 && !update.isCritical) {
                seenSequenceIds.add(update.sequenceId)
            }
            queue.offerFirst(update)
            currentSize.incrementAndGet()
        }
        dropped
    }

    private fun dropOldestNonCriticalLocked(allowCritical: Boolean = true): Boolean {
        val it = queue.iterator()
        while (it.hasNext()) {
            val next = it.next()
            if (!next.isCritical) {
                seenSequenceIds.remove(next.sequenceId)
                it.remove()
                return true
            }
        }
        if (!allowCritical) return false
        val polled = queue.pollFirst()
        if (polled != null) {
            seenSequenceIds.remove(polled.sequenceId)
        }
        return polled != null
    }

    /**
     * Returns a batch of updates for transmission.
     */
    fun pollBatch(batchSize: Int = 50): List<LocationUpdate> = lock.withLock {
        val batch = mutableListOf<LocationUpdate>()
        repeat(batchSize) {
            queue.pollFirst()?.let { update ->
                seenSequenceIds.remove(update.sequenceId)
                batch.add(update)
                currentSize.decrementAndGet()
            }
        }
        return batch
    }

    fun size(): Int = currentSize.get()
    
    fun clear() = lock.withLock {
        queue.clear()
        seenSequenceIds.clear()
        currentSize.set(0)
    }
}
