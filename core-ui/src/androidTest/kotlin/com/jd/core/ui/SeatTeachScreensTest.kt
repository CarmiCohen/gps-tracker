package com.jd.core.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jd.core.shared.EventEntry
import com.jd.core.shared.EventLevel
import com.jd.core.shared.EventSource
import com.jd.core.shared.MotionLabel
import com.jd.core.shared.SeatFeedback
import com.jd.core.shared.SeatPlacement
import com.jd.core.shared.SeatRetraining
import com.jd.core.shared.SeatSpanEvent
import com.jd.core.shared.SeatTeach
import com.jd.core.shared.SeatTeachRequest
import com.jd.core.shared.SeatType
import com.jd.core.shared.SeatVerdict
import com.jd.core.shared.SeatVerdictRequest
import com.jd.core.shared.UserText
import com.jd.core.shared.seatSpanKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * ISSUE-DEC9.6-O225: the Monitor's teach page ([SeatTeachOverlay]) and the seat feedback under an event
 * ([SeatEventActions]): what each button sends, what the page shows of the sending and of the Sensor's answers.
 * The page's texts come from the resources, so the test holds in the phone's language (ISSUE-DEC23.6-O275).
 */
@RunWith(AndroidJUnit4::class)
class SeatTeachScreensTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val sent = mutableListOf<SeatTeachRequest>()
    private val verdicts = mutableListOf<SeatVerdictRequest>()
    private var online = true
    private val texts = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext.texts()
    private fun t(id: Int, vararg args: Any) = texts.get(id, *args)
    private fun labelText(label: MotionLabel) = UserText(SeatSpanEvent.labelKey(label)).display(texts)

    private val teach: (SeatTeachRequest, (Boolean) -> Unit) -> Unit = { request, done -> sent += request; done(online) }
    private val verdict: SeatVerdictSender = { request, done -> verdicts += request; done(online) }

    private fun event(id: String, atMs: Long, message: String, kind: String?) =
        EventEntry(id, atMs, EventSource.SENSOR, EventLevel.INFO, message, kind = kind)

    private fun showPage(events: List<EventEntry> = emptyList()) = composeRule.setContent {
        RevolutionTheme { SeatTeachOverlay(PLACEMENT, events, teach, onClose = {}, onVerdict = verdict) }
    }

    @Test
    fun theOpenPageTellsTheSensorAndEachTapGoesOutWithItsLabel() {
        showPage()
        composeRule.waitForIdle()
        assertEquals(SeatTeachRequest(PLACEMENT.id, teaching = true), sent.first())

        composeRule.onNodeWithText(SeatTeach.buttonText(MotionLabel.SIT)).performScrollTo().performClick()
        val tap = sent.last()
        assertEquals(MotionLabel.SIT, tap.motionLabel())
        assertEquals(PLACEMENT.id, tap.placementId)
        assertEquals(tap.tapMs, tap.sentMs)
        composeRule.onNodeWithText("${SeatTeach.buttonText(MotionLabel.SIT)}, ${t(R.string.teach_sent)}", substring = true).assertExists()
        composeRule.onAllNodesWithText(texts.get(R.string.teach_no_answer)).assertCountEquals(2)

        online = false
        composeRule.onNodeWithText(SeatTeach.buttonText(MotionLabel.EMPTY)).performScrollTo().performClick()
        assertEquals(MotionLabel.EMPTY, sent.last().motionLabel())
        composeRule.onNodeWithText("${SeatTeach.buttonText(MotionLabel.EMPTY)}, ${t(R.string.teach_not_sent)}", substring = true).assertExists()
    }

    @Test
    fun theClosedPageTellsTheSensorOnce() {
        var shown by mutableStateOf(true)
        composeRule.setContent { RevolutionTheme { if (shown) SeatTeachOverlay(PLACEMENT, emptyList(), teach, onClose = {}) } }
        composeRule.waitForIdle()
        shown = false
        composeRule.waitForIdle()
        assertEquals(SeatTeachRequest(PLACEMENT.id, teaching = false), sent.last())
        assertEquals(1, sent.count { !it.teaching })
    }

    @Test
    fun retrainAndUndoGoOutAtOnceClearOnlyAfterItsConfirmation() {
        showPage()
        composeRule.onNodeWithText(t(R.string.teach_retrain)).performScrollTo().performClick()
        assertEquals(SeatTeachRequest.command(PLACEMENT.id, SeatRetraining.RETRAIN), sent.last())
        composeRule.onNodeWithText(t(R.string.teach_command_sent, "Retrain")).assertExists()
        composeRule.onNodeWithText(t(R.string.teach_undo)).performScrollTo().performClick()
        assertEquals(SeatTeachRequest.command(PLACEMENT.id, SeatRetraining.UNDO), sent.last())

        composeRule.onNodeWithText(t(R.string.teach_clear)).performScrollTo().performClick()
        composeRule.onNodeWithText(texts.get(R.string.teach_clear_note)).assertExists()
        composeRule.onNodeWithText(t(R.string.cancel)).performClick()
        assertEquals(SeatRetraining.UNDO, sent.last { it.command != null }.command)

        composeRule.onNodeWithText(t(R.string.teach_clear)).performScrollTo().performClick()
        composeRule.onNodeWithText(t(R.string.clear)).performClick()
        assertEquals(SeatTeachRequest.command(PLACEMENT.id, SeatRetraining.CLEAR), sent.last())
        composeRule.onNodeWithText(t(R.string.teach_command_sent, "Clear")).assertExists()
    }

    @Test
    fun theSensorsAnswersSinceThePageOpenedAreListedATaughtOneRemovable() {
        val nowMs = System.currentTimeMillis()
        showPage(
            listOf(
                event("t0", nowMs - 60_000L, "Taught: knock, from before the page", SeatTeach.kind(MotionLabel.KNOCK)),
                event("t1", nowMs + 1_000L, "Taught: sit, movement 1.2 s", SeatTeach.kind(MotionLabel.SIT)),
                event("r1", nowMs + 2_000L, "Retrained with 1 taught example", SeatRetraining.KIND),
                event("x1", nowMs + 3_000L, "Sit alert (checking)", null)
            )
        )
        composeRule.onNodeWithText("from before the page", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("Sit alert", substring = true).assertDoesNotExist()
        // The newest answer under the buttons and in the list; the taught one in the list only.
        composeRule.onAllNodesWithText("Retrained with 1 taught example", substring = true).assertCountEquals(2)
        composeRule.onAllNodesWithText("Taught: sit, movement 1.2 s", substring = true).assertCountEquals(1)

        composeRule.onAllNodesWithText(t(R.string.verdict_remove)).assertCountEquals(1)
        composeRule.onNodeWithText(t(R.string.verdict_remove)).performScrollTo().performClick()
        composeRule.onNodeWithText(t(R.string.remove)).performClick()
        assertEquals(listOf(SeatVerdictRequest.remove("t1")), verdicts)
    }

    @Test
    fun aSpanEventIsConfirmedOrCorrectedWithTheLabelPicked() {
        val span = event("s1", System.currentTimeMillis(), "Seat decoder: sit", seatSpanKind(MotionLabel.SIT))
        composeRule.setContent { RevolutionTheme { SeatEventActions(span, SeatFeedback(listOf(span)), verdict) } }
        composeRule.onNodeWithText(texts.get(R.string.verdict_note)).assertExists()

        composeRule.onNodeWithText(t(R.string.verdict_right)).performClick()
        assertEquals(SeatVerdictRequest.judge("s1", MotionLabel.SIT), verdicts.last())
        composeRule.onNodeWithText(t(R.string.verdict_sent)).assertExists()

        composeRule.onNodeWithText(t(R.string.verdict_wrong)).performClick()
        composeRule.onNodeWithText(labelText(MotionLabel.SIT)).assertDoesNotExist()
        online = false
        composeRule.onNodeWithText(labelText(MotionLabel.KNOCK)).performClick()
        assertEquals(SeatVerdictRequest.judge("s1", MotionLabel.KNOCK), verdicts.last())
        composeRule.onNodeWithText(t(R.string.teach_not_sent)).assertExists()
    }

    @Test
    fun eachAnswerShowsWhatBecameOfItsExample() {
        val nowMs = System.currentTimeMillis()
        val span = event("s1", nowMs, "Seat decoder: sit", seatSpanKind(MotionLabel.SIT))
        val replaced = event("v1", nowMs + 1_000L, "Corrected: sit to knock", SeatVerdict.kind(MotionLabel.KNOCK, "s1"))
        val newest = event("v2", nowMs + 2_000L, "Corrected: sit to shift", SeatVerdict.kind(MotionLabel.SHIFT, "s1"))
        val kept = event("t1", nowMs + 3_000L, "Taught: knock", SeatTeach.kind(MotionLabel.KNOCK))
        val removed = event("t2", nowMs + 4_000L, "Taught: sit", SeatTeach.kind(MotionLabel.SIT))
        val removal = event("m1", nowMs + 5_000L, "Example removed", SeatVerdict.removedKind("t2"))
        val other = event("o1", nowMs + 6_000L, "Tilt alert", null)
        val events = listOf(span, replaced, newest, kept, removed, removal, other)
        val feedback = SeatFeedback(events)
        composeRule.setContent {
            RevolutionTheme {
                Column { listOf(span, replaced, kept, removed, other).forEach { SeatEventActions(it, feedback, verdict) } }
            }
        }
        composeRule.onNodeWithText(t(R.string.verdict_sensor_answer, "Corrected: sit to shift")).assertExists()
        composeRule.onNodeWithText(t(R.string.verdict_replaced)).assertExists()
        composeRule.onNodeWithText(t(R.string.verdict_removed)).assertExists()
        composeRule.onAllNodesWithText(t(R.string.verdict_remove)).assertCountEquals(1)
        composeRule.onAllNodesWithText(t(R.string.verdict_right)).assertCountEquals(1)

        composeRule.onNodeWithText(t(R.string.verdict_remove)).performClick()
        composeRule.onNodeWithText(t(R.string.cancel)).performClick()
        assertTrue("Cancel sends nothing", verdicts.isEmpty())
    }

    @Test
    fun anExampleDatedBeforeAClearingShowsAsCleared() {
        val nowMs = System.currentTimeMillis()
        val taught = event("t1", nowMs, "Taught: sit", SeatTeach.kind(MotionLabel.SIT))
        val cleared = event("c1", nowMs + 1_000L, SeatVerdict.clearedMessage(1).english()!!, SeatVerdict.CLEARED_KIND)
        composeRule.setContent { RevolutionTheme { SeatEventActions(taught, SeatFeedback(listOf(taught, cleared)), verdict) } }
        composeRule.onNodeWithText(t(R.string.verdict_cleared)).assertExists()
        composeRule.onNodeWithText(t(R.string.verdict_remove)).assertDoesNotExist()
    }

    private companion object {
        val PLACEMENT = SeatPlacement(7L, "Chair", SeatType.CHAIR)
    }
}
