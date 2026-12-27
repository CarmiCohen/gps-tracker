package com.jd.app.monitor

import com.jd.core.shared.EventLevel
import com.jd.core.shared.EventRecorder
import com.jd.core.shared.GnssSummary
import com.jd.core.shared.UserText
import com.jd.core.shared.UserTextKey
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * ISSUE-DEC26.5-O341: the Monitor's own satellite status, withheld by the phone in the background, is registered anew,
 * told in the Events and judged for the Phone Setup's battery item, as on the Sensor (O335).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class GnssStatusKeeperTest {

    private class Phone(private val scope: TestScope, var storedWithheld: Boolean? = null) {
        val statusFlow = MutableSharedFlow<GnssSummary>()
        val measurementFlow = MutableSharedFlow<Int>()
        val screenInFront = MutableStateFlow(false)
        val events = mutableListOf<Pair<EventLevel, UserText>>()
        var statusRegistrations = 0
        var measurementRegistrations = 0
        var activeStatusRegistrations = 0
        val received = mutableListOf<GnssSummary>()

        val keeper = GnssStatusKeeper(
            statuses = { counted(statusFlow) { statusRegistrations++ } },
            measurementCounts = { measurementFlow.onStart { measurementRegistrations++ } },
            events = object : EventRecorder {
                override fun record(level: EventLevel, text: UserText, kind: String?, atMs: Long?): String {
                    events += level to text
                    return events.size.toString()
                }
            },
            loadWithheld = { storedWithheld ?: false },
            saveWithheld = { storedWithheld = it },
            nowMs = { scope.testScheduler.currentTime }
        )

        private fun counted(flow: Flow<GnssSummary>, onRegister: () -> Unit): Flow<GnssSummary> = flow
            .onStart { onRegister(); activeStatusRegistrations++ }
            .onCompletion { activeStatusRegistrations-- }

        fun start() = scope.launch { keeper.run(screenInFront) { received += it } }

        /** One measurements event a second for [seconds] s, the status silent. */
        suspend fun measureSilently(seconds: Int, count: Int = 20) {
            repeat(seconds) {
                measurementFlow.emit(count)
                scope.advanceTimeBy(1_000L)
                scope.runCurrent()
            }
        }

        suspend fun status(inView: Int) {
            statusFlow.emit(GnssSummary(inView / 2, inView, 30f))
            scope.runCurrent()
        }

        fun keys() = events.map { it.second.key }
    }

    @Test
    fun aDeliveredStatusReachesTheGraphsAndRaisesNoEvent() = runTest {
        val phone = Phone(this)
        val job = phone.start()
        runCurrent()
        phone.status(12)
        phone.measureSilently(5)
        phone.status(12)
        assertEquals(2, phone.received.size)
        assertEquals(emptyList<String>(), phone.keys())
        assertEquals(1, phone.statusRegistrations)
        job.cancel()
    }

    @Test
    fun aSilentStatusIsToldOnceAndRegisteredAnew() = runTest {
        val phone = Phone(this)
        val job = phone.start()
        runCurrent()
        phone.measureSilently(70)
        assertEquals(listOf(UserTextKey.GNSS_STATUS_LOST_MONITOR.name), phone.keys())
        assertEquals(EventLevel.WARNING, phone.events.single().first)
        assertEquals(2, phone.statusRegistrations)
        assertEquals(2, phone.measurementRegistrations)
        assertEquals(1, phone.activeStatusRegistrations) // The old registration was ended.
        // Still silent: again only after 5 min, and no second event.
        phone.measureSilently(200)
        assertEquals(2, phone.statusRegistrations)
        phone.measureSilently(120)
        assertEquals(3, phone.statusRegistrations)
        assertEquals(1, phone.events.size)
        job.cancel()
    }

    @Test
    fun theFirstStatusAfterALossIsToldAsBack() = runTest {
        val phone = Phone(this)
        val job = phone.start()
        runCurrent()
        phone.measureSilently(70)
        phone.status(14)
        assertEquals(listOf(UserTextKey.GNSS_STATUS_LOST_MONITOR.name, UserTextKey.GNSS_STATUS_BACK.name), phone.keys())
        assertEquals("14", phone.events.last().second.args.single().value)
        job.cancel()
    }

    @Test
    fun aStatusWithheldInTheBackgroundIsStoredForPhoneSetup() = runTest {
        // Started with no Monitor screen in this process: a registration in the background.
        val phone = Phone(this)
        val job = phone.start()
        runCurrent()
        phone.measureSilently(70)
        assertEquals(true, phone.storedWithheld)
        job.cancel()
    }

    @Test
    fun aStatusDeliveredInTheBackgroundClearsTheStoredVerdict() = runTest {
        val phone = Phone(this, storedWithheld = true)
        val job = phone.start()
        runCurrent()
        phone.status(10)
        assertEquals(false, phone.storedWithheld)
        job.cancel()
    }

    @Test
    fun aStatusRegisteredInFrontGivesNoVerdict() = runTest {
        val phone = Phone(this)
        phone.screenInFront.value = true
        val job = phone.start()
        runCurrent()
        advanceTimeBy(GnssStatusKeeper.SCREEN_FRONT_SETTLE_MS + 1)
        phone.measureSilently(70)
        assertNull(phone.storedWithheld)
        job.cancel()
    }

    @Test
    fun aScreenComingToTheFrontRegistersALostStatusAnewAfterItsSettle() = runTest {
        val phone = Phone(this)
        val job = phone.start()
        runCurrent()
        phone.measureSilently(70)
        assertEquals(2, phone.statusRegistrations)
        phone.screenInFront.value = true
        runCurrent()
        advanceTimeBy(GnssStatusKeeper.SCREEN_FRONT_SETTLE_MS - 100)
        runCurrent()
        assertEquals(2, phone.statusRegistrations)
        advanceTimeBy(200)
        runCurrent()
        assertEquals(3, phone.statusRegistrations)
        job.cancel()
    }

    @Test
    fun theBatteryButtonAsksForABackgroundCheckOnlyWhileTheStatusIsKnownWithheld() = runTest {
        val notWithheld = Phone(this, storedWithheld = false)
        var job = notWithheld.start()
        runCurrent()
        notWithheld.status(10)
        notWithheld.keeper.requestBackgroundCheck()
        notWithheld.measureSilently(2)
        assertEquals(1, notWithheld.statusRegistrations)
        job.cancel()

        val withheld = Phone(this, storedWithheld = true)
        withheld.screenInFront.value = true
        job = withheld.start()
        runCurrent()
        advanceTimeBy(GnssStatusKeeper.SCREEN_FRONT_SETTLE_MS + 1)
        withheld.status(10) // Delivered in front.
        withheld.keeper.requestBackgroundCheck()
        withheld.screenInFront.value = false // The user went to the battery setting.
        runCurrent()
        withheld.measureSilently(1)
        assertEquals(1, withheld.statusRegistrations) // Not yet settled in the background.
        withheld.status(10)
        advanceTimeBy(90_000L)
        runCurrent()
        withheld.measureSilently(1)
        assertEquals(2, withheld.statusRegistrations)
        job.cancel()
    }
}
