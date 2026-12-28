package com.jd.core.shared

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

/** ISSUE-DEC27.16-O352 (16): a replaced loop ends before its successor ticks; a repeated start keeps a healthy loop. */
class TickOrchestratorTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val orchestrator = TickOrchestrator()

    @After
    fun tearDown() {
        orchestrator.cancelAll()
        scope.cancel()
    }

    @Test
    fun `a replacing loop ticks only after the replaced tick has ended`() = runBlocking {
        val oldInTick = CompletableDeferred<Unit>()
        val releaseOld = CompletableDeferred<Unit>()
        val oldEnded = AtomicInteger(0)
        val overlaps = AtomicInteger(0)
        val newTicks = AtomicInteger(0)
        orchestrator.launchPeriodicLoop("loop", scope, { 10L }) {
            // A tick that cancellation cannot interrupt, like blocking work.
            withContext(NonCancellable) {
                oldInTick.complete(Unit)
                releaseOld.await()
                oldEnded.set(1)
            }
        }
        withTimeout(2_000) { oldInTick.await() }

        orchestrator.launchPeriodicLoop("loop", scope, { 10L }) {
            if (oldEnded.get() == 0) overlaps.incrementAndGet()
            newTicks.incrementAndGet()
        }
        delay(200)
        assertEquals("the new loop waited for the old tick", 0, newTicks.get())

        releaseOld.complete(Unit)
        withTimeout(2_000) { while (newTicks.get() == 0) delay(5) }
        assertEquals(0, overlaps.get())
    }

    @Test
    fun `a chain of replacements still waits for the first loop`() = runBlocking {
        val inTick = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val firstEnded = AtomicInteger(0)
        val overlaps = AtomicInteger(0)
        val lastTicks = AtomicInteger(0)
        orchestrator.launchPeriodicLoop("loop", scope, { 10L }) {
            withContext(NonCancellable) {
                inTick.complete(Unit)
                release.await()
                firstEnded.set(1)
            }
        }
        withTimeout(2_000) { inTick.await() }
        orchestrator.launchPeriodicLoop("loop", scope, { 10L }) { overlaps.incrementAndGet() }
        delay(50)
        orchestrator.launchPeriodicLoop("loop", scope, { 10L }) {
            if (firstEnded.get() == 0) overlaps.incrementAndGet()
            lastTicks.incrementAndGet()
        }
        delay(200)
        assertEquals(0, lastTicks.get())

        release.complete(Unit)
        withTimeout(2_000) { while (lastTicks.get() == 0) delay(5) }
        assertEquals("neither the middle nor the last loop ran beside the first", 0, overlaps.get())
    }

    @Test
    fun `a start request without replace keeps a running loop`() = runBlocking {
        val firstTicks = AtomicInteger(0)
        val secondTicks = AtomicInteger(0)
        val first = orchestrator.launchPeriodicLoop("loop", scope, { 10L }) { firstTicks.incrementAndGet() }
        withTimeout(2_000) { while (firstTicks.get() == 0) delay(5) }

        val second = orchestrator.launchPeriodicLoop("loop", scope, { 10L }, replaceRunning = false) {
            secondTicks.incrementAndGet()
        }
        val before = firstTicks.get()
        delay(150)
        assertSame(first, second)
        assertTrue(first.isActive)
        assertTrue("the kept loop goes on ticking", firstTicks.get() > before)
        assertEquals(0, secondTicks.get())
    }

    @Test
    fun `a start request without replace starts a stopped loop`() = runBlocking {
        val first = orchestrator.launchPeriodicLoop("loop", scope, { 10L }) { }
        first.cancel()
        first.join()
        val ticks = AtomicInteger(0)
        val second = orchestrator.launchPeriodicLoop("loop", scope, { 10L }, replaceRunning = false) {
            ticks.incrementAndGet()
        }
        withTimeout(2_000) { while (ticks.get() == 0) delay(5) }
        assertNotSame(first, second)
        assertFalse(first.isActive)
    }
}
