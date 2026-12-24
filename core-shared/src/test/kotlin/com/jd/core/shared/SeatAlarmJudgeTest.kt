package com.jd.core.shared

import com.jd.core.shared.SeatAlarmJudge.Action
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** ISSUE-DEC1.6-O188: the seat decoder decides the sit alarm while it knows the seat; the fixed rules otherwise. */
class SeatAlarmJudgeTest {

    private val judge = SeatAlarmJudge()

    private fun span(label: MotionLabel?, startMs: Long, endMs: Long, before: Boolean? = false) =
        LiveSpan(label, startMs, endMs, 1.5, null, carriedBefore = before)

    private fun open(label: MotionLabel?, startMs: Long, endMs: Long) = ProvisionalSpan(label, startMs, endMs)

    /** The alarms by their English detail and time; the texts are by key (ISSUE-DEC23.2-O272). */
    private fun List<Action>.alarms() = filterIsInstance<Action.Alarm>().map { alarm(it.detail.english(), it.atMs) }
    private fun List<Action>.events() = filterIsInstance<Action.Note>().filter { it.isEvent }.map { it.text.message() }
    private fun List<Action>.notes() = filterIsInstance<Action.Note>().map { it.text.message() }
    private fun alarm(detail: String, atMs: Long) = detail to atMs

    private fun step(
        settled: List<LiveSpan> = emptyList(), provisional: List<ProvisionalSpan> = emptyList(), nowMs: Long = 12_000,
        inCharge: Boolean = true, isSeated: Boolean = false
    ) = judge.onStep(settled, provisional, nowMs, inCharge, isSeated)

    /** A fixed sit check from 10 s to 11.5 s, handed over by the motion thread. */
    private fun fixedSit() = judge.onFixedSit(10_000, 11_500, UserTextArg.of("first move down"))

    @Test
    fun aFixedSitWaitsForTheDecoder() {
        assertTrue(fixedSit().alarms().isEmpty())
        assertTrue(step().alarms().isEmpty())
        assertEquals(1, judge.waiting)
    }

    @Test
    fun theUnsettledDecodingAgreeingAlarmsAtOnceAndTheSettledSitNotAgain() {
        fixedSit()
        val out = step(provisional = listOf(open(MotionLabel.SIT, 10_100, 11_200), open(MotionLabel.STILL_SEATED, 11_200, 12_500)), nowMs = 12_500)
        assertEquals(listOf(alarm("first move down; the seat decoder agrees", 11_500)), out.alarms())
        val later = step(settled = listOf(span(MotionLabel.SIT, 10_100, 11_200)), nowMs = 16_500, isSeated = true)
        assertEquals(emptyList<Any>(), later.alarms() + later.events())
        assertEquals(0, judge.waiting)
    }

    @Test
    fun anUnsettledKnockDoesNotAlarm() {
        fixedSit()
        assertTrue(step(provisional = listOf(open(MotionLabel.KNOCK, 10_100, 10_600))).alarms().isEmpty())
    }

    @Test
    fun anEarlyAlarmTheDecoderLaterSettlesAsAKnockIsAnEvent() {
        fixedSit()
        step(provisional = listOf(open(MotionLabel.SIT, 10_100, 11_200)))
        val later = step(settled = listOf(span(MotionLabel.KNOCK, 10_100, 10_600)), nowMs = 16_500, isSeated = true)
        assertTrue(later.alarms().isEmpty())
        assertEquals(listOf("Sit alert sent early; the seat decoder settled the movement as knock: first move down"), later.events())
    }

    @Test
    fun aSettledSitAlarms() {
        fixedSit()
        val out = step(settled = listOf(span(MotionLabel.EMPTY, 0, 10_100), span(MotionLabel.SIT, 10_100, 11_200)), nowMs = 16_500)
        assertEquals(listOf(alarm("first move down; the seat decoder: sit", 11_500)), out.alarms())
        assertEquals(0, judge.waiting)
    }

    @Test
    fun aSettledKnockDropsTheFixedSit() {
        fixedSit()
        val out = step(settled = listOf(span(MotionLabel.KNOCK, 10_100, 10_600)), nowMs = 16_000)
        assertTrue(out.alarms().isEmpty())
        assertEquals(listOf("Sit not alarmed: the seat decoder found knock: first move down"), out.events())
        assertEquals(0, judge.waiting)
        assertTrue("Not alarmed later either", step(nowMs = 40_000).alarms().isEmpty())
    }

    @Test
    fun aSettledUnknownMovementLetsTheFixedRuleAlarm() {
        fixedSit()
        val out = step(settled = listOf(span(null, 10_100, 11_000)), nowMs = 16_000)
        assertEquals(listOf(alarm("first move down; the seat decoder: unknown movement", 11_500)), out.alarms())
    }

    @Test
    fun aQuietSeatOverTheWholeCheckDropsItButAQuietSpanEndingInsideItDoesNot() {
        fixedSit()
        assertTrue(step(settled = listOf(span(MotionLabel.EMPTY, 0, 10_050))).let { it.alarms().isEmpty() && it.events().isEmpty() })
        assertEquals(1, judge.waiting)
        val out = step(settled = listOf(span(MotionLabel.EMPTY, 10_050, 20_000)), nowMs = 25_000)
        assertTrue(out.alarms().isEmpty())
        assertEquals(listOf("Sit not alarmed: the seat decoder found empty: first move down"), out.events())
    }

    @Test
    fun nothingDecisiveInTimeLetsTheFixedRuleAlarm() {
        fixedSit()
        assertTrue(step(nowMs = 11_500 + SEAT_ALARM_WAIT_MS - 100).alarms().isEmpty())
        val out = step(nowMs = 11_500 + SEAT_ALARM_WAIT_MS)
        assertEquals(listOf(alarm("first move down; the seat decoder did not settle it within 15 s", 11_500)), out.alarms())
        assertEquals(0, judge.waiting)
    }

    @Test
    fun theDecoderNoLongerInChargeLetsTheFixedRuleAlarm() {
        fixedSit()
        val out = step(inCharge = false)
        assertEquals(listOf(alarm("first move down; the seat decoder stopped judging the seat", 11_500)), out.alarms())
    }

    @Test
    fun releaseAlarmsEverySitStillWaitingButNotOneSentEarly() {
        fixedSit()
        step(provisional = listOf(open(MotionLabel.SIT, 10_100, 11_200)))
        judge.onFixedSit(30_000, 31_000, UserTextArg.of("second"))
        assertEquals(listOf(alarm("second; the seat decoder stopped judging the seat", 31_000)), judge.release().alarms())
        assertEquals(0, judge.waiting)
    }

    @Test
    fun aSitTheDecoderFindsOnASeatItKnewEmptyAlarmsWithoutAFixedSit() {
        val out = step(settled = listOf(span(MotionLabel.SIT, 30_000, 32_000, before = false)), nowMs = 37_000)
        assertEquals(listOf(alarm("seat decoder: sit 2.0 s, score +1.5", 32_000)), out.alarms())
    }

    @Test
    fun aDecoderSitWithTheSeatUnknownLeavesItToTheFixedRules() {
        val out = step(settled = listOf(span(MotionLabel.SIT, 30_000, 32_000, before = null)), nowMs = 37_000)
        assertTrue(out.alarms().isEmpty())
        assertTrue(out.notes().toString(), out.notes().single().endsWith("with the seat's state unknown: the fixed rules decide"))
    }

    @Test
    fun noSecondAlarmInsideTheSittingPeriod() {
        val out = step(settled = listOf(span(MotionLabel.SIT, 30_000, 32_000)), nowMs = 37_000, isSeated = true)
        assertTrue(out.alarms().isEmpty())
        assertTrue(out.notes().toString(), out.notes().single().startsWith("Sit inside the sitting period, no new alert"))
    }

    @Test
    fun aStandUpFromASeatItKnewOccupiedEndsThePeriod() {
        val standUp = span(MotionLabel.STAND_UP, 40_000, 41_500, before = true)
        assertEquals(listOf<Action>(Action.EndPeriod(40_000)), step(settled = listOf(standUp), nowMs = 47_000, isSeated = true))
        assertEquals("No period open", emptyList<Action>(), step(settled = listOf(standUp), nowMs = 47_000, isSeated = false))
        val unknown = span(MotionLabel.STAND_UP, 40_000, 41_500, before = null)
        assertEquals("The seat unknown: the fixed rules decide", emptyList<Action>(), step(settled = listOf(unknown), nowMs = 47_000, isSeated = true))
    }

    @Test
    fun aSitAndAStandUpSettledInOneStepOpenAndEndThePeriod() {
        val out = step(
            settled = listOf(span(MotionLabel.SIT, 30_000, 32_000, before = false), span(MotionLabel.STAND_UP, 40_000, 41_500, before = true)),
            nowMs = 47_000
        )
        assertEquals(listOf(alarm("seat decoder: sit 2.0 s, score +1.5", 32_000)), out.alarms())
        assertEquals(listOf(Action.EndPeriod(40_000)), out.filterIsInstance<Action.EndPeriod>())
        assertTrue("The alarm before the end", out.indexOfFirst { it is Action.Alarm } < out.indexOfFirst { it is Action.EndPeriod })
    }

    @Test
    fun twoFixedSitsOverOneSettledSitAlarmOnce() {
        fixedSit()
        judge.onFixedSit(13_000, 14_000, UserTextArg.of("again"))
        val out = step(settled = listOf(span(MotionLabel.SIT, 10_100, 13_800)), nowMs = 19_000)
        assertEquals(1, out.alarms().size)
        assertTrue(out.notes().toString(), out.notes().any { it.startsWith("Sit inside the sitting period, no new alert: again") })
        assertEquals(0, judge.waiting)
    }
}
