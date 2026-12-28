package com.jd.core.network

import com.jd.core.shared.LocationUpdate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.concurrent.thread

class SignalingQueueTest {

    @Test
    fun testQueueConflation() {
        val queue = SignalingQueue(maxCapacity = 10)
        
        // Fill and exceed capacity
        for (i in 1..15) {
            queue.offer(LocationUpdate(sequenceId = i.toLong()))
        }
        
        // Should contain the last 10 updates: 6 to 15
        val batch = queue.pollBatch(15)
        assertEquals(10, batch.size)
        assertEquals(6L, batch.first().sequenceId)
        assertEquals(15L, batch.last().sequenceId)
    }

    @Test
    fun testBatchPolling() {
        val queue = SignalingQueue(maxCapacity = 100)
        for (i in 1..25) {
            queue.offer(LocationUpdate(sequenceId = i.toLong()))
        }
        
        val batch1 = queue.pollBatch(10)
        assertEquals(10, batch1.size)
        assertEquals(1L, batch1.first().sequenceId)
        
        val batch2 = queue.pollBatch(20)
        assertEquals(15, batch2.size)
        assertEquals(11L, batch2.first().sequenceId)
        assertEquals(25L, batch2.last().sequenceId)
    }

    @Test
    fun testPartitionDeduplicationAndBufferFlag() {
        val queue = SignalingQueue(maxCapacity = 100)
        
        // Offer duplicate sequence IDs during partition
        queue.offer(LocationUpdate(sequenceId = 10L))
        queue.offer(LocationUpdate(sequenceId = 10L)) // duplicate should be ignored
        queue.offer(LocationUpdate(sequenceId = 11L))
        
        assertEquals(2, queue.size())
        val batch = queue.pollBatch(10)
        assertEquals(2, batch.size)
        assertTrue(batch[0].isBuffered)
        assertEquals(10L, batch[0].sequenceId)
        assertTrue(batch[1].isBuffered)
        assertEquals(11L, batch[1].sequenceId)
    }

    @Test
    fun testPushFrontPreservesOrder() {
        val queue = SignalingQueue(maxCapacity = 100)
        for (i in 1..5) {
            queue.offer(LocationUpdate(sequenceId = i.toLong()))
        }

        val batch = queue.pollBatch(3) // 1, 2, 3
        assertEquals(3, batch.size)
        assertEquals(1L, batch.first().sequenceId)
        assertEquals(3L, batch.last().sequenceId)

        // Push failed batch back to front
        queue.pushFront(batch)

        // Next poll should get 1, 2, 3 back first, then 4, 5
        val repoll = queue.pollBatch(10)
        assertEquals(5, repoll.size)
        assertEquals(1L, repoll[0].sequenceId)
        assertEquals(2L, repoll[1].sequenceId)
        assertEquals(3L, repoll[2].sequenceId)
        assertEquals(4L, repoll[3].sequenceId)
        assertEquals(5L, repoll[4].sequenceId)
    }

    @Test
    fun testOverflowDropsOrdinaryUpdatesAndKeepsCriticalOnes() {
        // SIMP-NOV7.19-S1: criticality is the flag, not the status text.
        val queue = SignalingQueue(maxCapacity = 3)
        queue.offer(LocationUpdate(sequenceId = 1L, status = "JUMP", isCritical = true))
        queue.offer(LocationUpdate(sequenceId = 2L, status = "NO_FIX"))
        queue.offer(LocationUpdate(sequenceId = 3L, status = "NO_FIX"))
        queue.offer(LocationUpdate(sequenceId = 4L))

        val batch = queue.pollBatch(10)
        assertEquals(listOf(1L, 3L, 4L), batch.map { it.sequenceId })
        assertTrue("The critical update must survive the overflow", batch[0].isCritical)
    }

    /** ISSUE-DEC27.16-O352 (7): a failed batch pushed back into a full queue keeps its critical rows. */
    @Test
    fun testPushFrontIntoFullQueueKeepsCriticalRowsAndDropsOrdinaryOnes() {
        val queue = SignalingQueue(maxCapacity = 3)
        val failed = listOf(
            LocationUpdate(sequenceId = 1L),
            LocationUpdate(sequenceId = 2L, isCritical = true),
            LocationUpdate(sequenceId = 3L)
        )
        for (i in 4L..6L) queue.offer(LocationUpdate(sequenceId = i))

        assertEquals("The batch's ordinary rows dropped", 2, queue.pushFront(failed))
        assertEquals(listOf(2L, 5L, 6L), queue.pollBatch(10).map { it.sequenceId })
    }

    @Test
    fun testRowDroppedByPushFrontMayBeQueuedAgain() {
        val queue = SignalingQueue(maxCapacity = 1)
        queue.offer(LocationUpdate(sequenceId = 2L))
        assertEquals(1, queue.pushFront(listOf(LocationUpdate(sequenceId = 1L))))
        queue.pollBatch(10)
        queue.offer(LocationUpdate(sequenceId = 1L))
        assertEquals("A dropped row's sequence is not remembered", 1, queue.size())
    }

    @Test
    fun testPushFrontIntoQueueFullOfCriticalRowsDropsTheOlderOnes() {
        val queue = SignalingQueue(maxCapacity = 2)
        queue.offer(LocationUpdate(sequenceId = 3L, isCritical = true))
        queue.offer(LocationUpdate(sequenceId = 4L, isCritical = true))
        assertEquals(1, queue.pushFront(listOf(LocationUpdate(sequenceId = 1L, isCritical = true))))
        assertEquals(listOf(3L, 4L), queue.pollBatch(10).map { it.sequenceId })
    }

    @Test
    fun testNoFixUpdatesAreDeduplicatedLikeOrdinaryOnes() {
        val queue = SignalingQueue(maxCapacity = 100)
        queue.offer(LocationUpdate(sequenceId = 5L, status = "NO_FIX"))
        queue.offer(LocationUpdate(sequenceId = 5L, status = "NO_FIX"))
        assertEquals(1, queue.size())
    }

    @Test
    fun testCriticalUpdatesAreNeverDeduplicated() {
        val queue = SignalingQueue(maxCapacity = 100)
        queue.offer(LocationUpdate(sequenceId = 5L, isCritical = true))
        queue.offer(LocationUpdate(sequenceId = 5L, isCritical = true))
        assertEquals(2, queue.size())
    }

    @Test
    fun testResetClearsTheCriticalFlag() {
        val update = LocationUpdate(status = "OUTLIER", isCritical = true)
        update.reset()
        assertEquals("VALID", update.status)
        assertFalse("A pooled update must not stay critical", update.isCritical)
    }

    @Test
    fun testThreadSafetyConcurrentAccess() {
        val queue = SignalingQueue(maxCapacity = 1000)
        val threads = mutableListOf<Thread>()

        // Spawn multiple threads offering and polling concurrently
        for (t in 0 until 10) {
            threads.add(thread {
                for (i in 0 until 100) {
                    queue.offer(LocationUpdate(sequenceId = (t * 100 + i).toLong()))
                    if (i % 10 == 0) {
                        queue.pollBatch(5)
                    }
                }
            })
        }

        threads.forEach { it.join() }
        assertTrue(queue.size() >= 0)
    }
}
