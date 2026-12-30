package com.jd.app.sensor

import com.jd.core.shared.GeofenceConfig
import com.jd.core.shared.HomePoint
import com.jd.core.shared.RestMark
import com.jd.core.shared.RowStatus
import com.jd.core.shared.UserTextKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** ISSUE-DEC27.16-O352 (19): the home area and movement check moved out of SensorService, judged one fix at a time. */
class HomeAreaWatchTest {

    private val area = GeofenceConfig(points = listOf(HomePoint(32.0, 35.0)), radiusMeters = 50.0, revision = 1L)

    /** A fix [northM] metres north of home at [atS] seconds, accuracy 5 m. */
    private fun fix(northM: Double, atS: Long) = HomeFix(32.0 + northM / 111_000.0, 35.0, 5f, -1f, atS * 1_000_000_000L)

    private fun watch() = HomeAreaWatch().apply { setArea(area) }

    private val moving = generateSequence(RestMark(samples = 10, motions = 0)) { RestMark(it.samples + 10, it.motions + 1) }.iterator()

    @Test
    fun leavingHomeWhileMovingIsABreachUntilHomeAgain() {
        val watch = watch()
        assertNull(watch.judge(fix(0.0, 0), moving.next()).breach)

        val away = watch.judge(fix(333.0, 100), moving.next())
        assertEquals(RowStatus.GEOFENCE_BREACH, away.breach?.status)
        assertEquals(true, away.breachChangedTo)
        assertTrue(watch.isBreached)

        val stillAway = watch.judge(fix(340.0, 105), moving.next())
        assertNull("One breach per exit", stillAway.breach)
        assertNull(stillAway.breachChangedTo)

        val back = watch.judge(fix(0.0, 300), moving.next())
        assertTrue(back.isBreachEnded)
        assertEquals(false, back.breachChangedTo)
        assertEquals(listOf(UserTextKey.HOME_AGAIN.name), back.events.map { it.key })
        assertFalse(watch.isBreached)
    }

    @Test
    fun anExitFeltAtRestIsHeldBack() {
        val watch = watch()
        watch.judge(fix(0.0, 0), RestMark(samples = 10, motions = 3))
        val outside = watch.judge(fix(333.0, 100), RestMark(samples = 20, motions = 3))
        assertNull(outside.breach)
        assertEquals(listOf(UserTextKey.OUTSIDE_AT_REST.name), outside.events.map { it.key })
        assertFalse(watch.isBreached)
    }

    @Test
    fun aChangedAreaStartsWithoutATransition() {
        val watch = watch()
        watch.judge(fix(0.0, 0), moving.next())
        watch.setArea(area.copy(points = listOf(HomePoint(33.0, 35.0)), revision = 2L))
        val judged = watch.judge(fix(5.0, 10), moving.next())
        assertNull("Away when the new area begins: no breach", judged.breach)
        assertFalse(watch.isBreached)
        assertEquals(area.copy(points = listOf(HomePoint(33.0, 35.0)), revision = 2L), watch.currentArea)
    }

    @Test
    fun aRestoredBreachEndsAtTheFirstFixHome() {
        val watch = watch().apply { restore(isBreached = true) }
        assertTrue(watch.isBreached)
        val home = watch.judge(fix(0.0, 0), moving.next())
        assertTrue(home.isBreachEnded)
        assertEquals(false, home.breachChangedTo)
    }

    @Test
    fun aJumpedFixIsKeptFromTheHomeArea() {
        val watch = watch()
        watch.judge(fix(0.0, 0), moving.next())
        val jumped = watch.judge(fix(5_000.0, 5), moving.next()) // 1 km/s
        assertTrue(jumped.verdict?.status != com.jd.core.shared.SentinelLogic.SentinelStatus.VALID)
        assertNull("The home area does not judge a jumped fix", jumped.breach)
        assertFalse(watch.isBreached)
    }
}
