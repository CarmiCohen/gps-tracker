package com.jd.core.shared

import com.jd.core.shared.MotionLabel.EMPTY
import com.jd.core.shared.MotionLabel.KNOCK
import com.jd.core.shared.MotionLabel.SIT
import com.jd.core.shared.MotionLabel.STAND_UP
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** ISSUE-DEC1.6-O188, retraining on the Sensor: taught examples train a new model, checked against the takes, undoable. */
class SeatRetrainingTest {
    @get:Rule val folder = TemporaryFolder()

    private val takes = DryRunTakes.session1
    private val currentText = SeatModelFile.encode(SequenceTrainer.train(takes).model, position = SeatPosition(doubleArrayOf(0.0, 0.0, 1.0), 4.0))

    /** Each movement in [take] taught as [label], the way [SeatTeacher] keeps it: the movement with the settle context. */
    private fun taught(take: MotionRecording, label: MotionLabel): List<Pair<String, TaughtExample>> {
        val samples = take.samples
        val contextMs = MotionRowFeatures.SETTLE_ROWS * MotionRowFeatures.PERIOD_MS
        return MotionSegmenter.split(samples).filter { it.active }.mapIndexed { i, seg ->
            val startMs = samples[seg.startRow].timeMs
            val endMs = samples[seg.endRow - 1].timeMs + MotionRowFeatures.PERIOD_MS
            val rows = samples.filter { it.timeMs >= startMs - contextMs && it.timeMs < endMs + contextMs }
            "${take.name}-$i" to TaughtExample(1L, label, startMs, startMs, endMs, true, null, rows)
        }
    }

    @Test
    fun `right examples give a model used in place of the current one, the seat's position kept`() {
        val examples = taught(DryRunTakes.knockTake("T01", 501, listOf(0.7, 1.8)), KNOCK) +
            taught(DryRunTakes.sitTake("T02", 502, 1.2, 0.9), SIT).take(1)
        val outcome = SeatRetraining.retrain(takes, examples, currentText)
        assertTrue(outcome.message, outcome.accepted)
        assertTrue(outcome.message, outcome.message.startsWith("Retrained with 3 taught examples: seat changes right in 5/5 takes (5/5 before)"))
        assertTrue("O226: the taught examples' agreement", outcome.message.endsWith("; taught examples decoded as taught 3/3"))
        val text = outcome.modelText!!
        assertEquals(SeatModelFile.decode(currentText).labels.keys, SeatModelFile.decode(text).labels.keys)
        assertEquals(4.0, SeatModelFile.decodePosition(text)!!.limitDegrees, 1e-9)
    }

    @Test
    fun `wrong examples that break the takes' sits and stand-ups are rejected, the current model kept`() {
        // Every movement of a seated person (sit, shifts, stand-up) taught as a stand-up, checked on the hard takes.
        val hard = HardDryRunTakes.session1 + HardDryRunTakes.session2
        val hardText = SeatModelFile.encode(SequenceTrainer.train(hard).model)
        val wrong = (0 until 4).flatMap { i -> taught(DryRunTakes.shiftTake("S$i", 800L + i, 1.0, listOf(0.8, 1.3), 1.0), STAND_UP) }
        val outcome = SeatRetraining.retrain(hard, wrong, hardText)
        assertFalse(outcome.message, outcome.accepted)
        assertNull(outcome.modelText)
        assertTrue(
            outcome.message,
            Regex("Retrain rejected: seat changes right in \\d+/13 takes, 13/13 with the current model, which is kept; new model: taught examples decoded as taught \\d+/\\d+.*")
                .matches(outcome.message)
        )
    }

    @Test
    fun `wrong examples the seat's states keep harmless are not rejected`() {
        // Knocks on the empty seat taught as sits: a sit must be followed by an occupied seat, so the takes' knocks stay knocks.
        val wrong = (0 until 4).flatMap { i -> taught(DryRunTakes.knockTake("K$i", 700L + i, listOf(0.5, 1.0, 1.6)), SIT) }
        val outcome = SeatRetraining.retrain(takes, wrong, currentText)
        assertTrue(outcome.message, outcome.message.startsWith("Retrained with 12 taught examples: seat changes right in 5/5 takes (5/5 before)"))
    }

    /** ISSUE-DEC9.6-O226: the answer tells how many taught examples the model decodes as taught, and which not. */
    @Test
    fun `a taught example the model disagrees with is named`() {
        val model = SeatModelFile.decode(currentText)
        val knock = taught(DryRunTakes.knockTake("T01", 501, listOf(1.0)), KNOCK).single().second
        val asKnock = SeatRetraining.asTake("k", knock)!!
        val asSit = SeatRetraining.asTake("s", knock.copy(label = SIT))!!
        assertTrue(SeatRetraining.decodesAsTaught(model, asKnock))
        assertFalse("A knock taught as a sit stays a knock to a model trained without it", SeatRetraining.decodesAsTaught(model, asSit))
        assertEquals("taught examples decoded as taught 1/2 (not: sit)", SeatRetraining.taughtAgreement(model, listOf(asKnock, asSit)).english())
    }

    @Test
    fun `without a usable current model the new one is used`() {
        val examples = taught(DryRunTakes.knockTake("T01", 501, listOf(1.0)), KNOCK)
        for (current in listOf(null, "{}")) {
            val outcome = SeatRetraining.retrain(takes, examples, current)
            assertTrue(outcome.message, outcome.accepted)
            assertTrue(outcome.message, outcome.message.contains("(no model before); taught examples decoded as taught"))
        }
    }

    @Test
    fun `no takes to check against, or nothing found to teach, refuses`() {
        val examples = taught(DryRunTakes.knockTake("T01", 501, listOf(1.0)), KNOCK)
        val noTakes = SeatRetraining.retrain(emptyList(), examples, currentText)
        assertFalse(noTakes.accepted)
        assertTrue(noTakes.message, noTakes.message.startsWith("Retrain refused: no recorded takes"))

        val missed = TaughtExample(1L, SIT, 0L, 0L, 0L, false, null, examples.first().second.rows)
        val nothing = SeatRetraining.retrain(takes, listOf("x" to missed), currentText)
        assertFalse(nothing.accepted)
        assertTrue(nothing.message, nothing.message.startsWith("Retrain refused: no taught example"))
        assertNull(SeatRetraining.asTake("x", missed))
        assertEquals(listOf(KNOCK), SeatRetraining.asTake("y", examples.first().second)!!.annotation)
    }

    @Test
    fun `the takes on the phone are read like the PC's`() {
        val dir = folder.newFolder(SeatRetraining.TAKES_DIR)
        takes.forEach { take ->
            val csv = "# annotation=${take.annotation.joinToString(",")}\n" + FeatureBuffer.toCsv(take.samples, emptyMap())
            dir.resolve("${take.name}.csv").writeText(csv)
        }
        dir.resolve("note.txt").writeText("not a take")
        dir.resolve("Z01.csv").writeText(FeatureBuffer.toCsv(takes.first().samples, emptyMap()))
        val loaded = SeatRetraining.loadTakes(dir)
        assertEquals(takes.map { it.name }, loaded.map { it.name })
        assertEquals(takes.map { it.annotation }, loaded.map { it.annotation })
        assertEquals(emptyList<MotionRecording>(), SeatRetraining.loadTakes(dir.resolve("absent")))
    }

    @Test
    fun `the seat changes are scored per take from the state its first label implies`() {
        val model = SeatModelFile.decode(currentText)
        assertEquals(5, SeatRetraining.seatChangesRight(model, takes))
        assertEquals(listOf(EMPTY, KNOCK), SeatRetraining.foundLabels(listOf(LabelSpan(EMPTY, 0, 5, 1.0), LabelSpan(null, 5, 6, 0.0), LabelSpan(EMPTY, 6, 8, 1.0), LabelSpan(KNOCK, 8, 9, 1.0))))
    }

    @Test
    fun `install keeps the replaced model, undo swaps them back and forth`() {
        val dir = folder.newFolder("models")
        val current = dir.resolve("seat_model.json")
        val history = SeatModelHistory(current, dir.resolve(SeatRetraining.PREVIOUS_MODEL_FILE))
        assertNull(history.currentText())
        assertFalse("nothing to undo", history.undo())

        history.install("A")
        assertEquals("A", history.currentText())
        assertFalse("the first model replaces none", history.undo())
        history.install("B")
        assertEquals("B", history.currentText())
        assertTrue(history.undo())
        assertEquals("A", history.currentText())
        assertTrue("a second undo redoes", history.undo())
        assertEquals("B", history.currentText())

        current.delete() // unloaded on the phone
        assertTrue(history.undo())
        assertEquals("A", history.currentText())
        assertFalse(history.undo())
        assertNotNull(dir.listFiles()!!.singleOrNull { it.name == "seat_model.json" })
        assertEquals(listOf("seat_model.json"), dir.listFiles()!!.map { it.name })
    }

    /** ISSUE-DEC9.6-O221: an unload deletes both models, so a later undo brings none back. */
    @Test
    fun `deleting all leaves nothing to undo or revert`() {
        val dir = folder.newFolder("models")
        val history = SeatModelHistory(dir.resolve("seat_model.json"), dir.resolve(SeatRetraining.PREVIOUS_MODEL_FILE))
        history.install("A")
        history.install("B")
        history.deleteAll()
        assertNull(history.currentText())
        assertFalse(history.undo())
        assertFalse(history.revertInstall())
        assertTrue(dir.listFiles()!!.isEmpty())
    }

    /** Dec9.6 bug 3: a model that fails to load must not push the true previous model out of the undo slot. */
    @Test
    fun `reverting an install puts both files back as they were`() {
        val dir = folder.newFolder("models")
        val previous = dir.resolve(SeatRetraining.PREVIOUS_MODEL_FILE)
        val history = SeatModelHistory(dir.resolve("seat_model.json"), previous)
        assertFalse("nothing installed", history.revertInstall())
        history.install("A")
        history.install("B")
        history.install("broken")
        assertTrue(history.revertInstall())
        assertEquals("B", history.currentText())
        assertEquals("A", previous.readText())
        assertFalse("once only", history.revertInstall())
        history.install("first".also { dir.listFiles()!!.forEach { it.delete() } })
        assertTrue(history.revertInstall())
        assertNull("no model before", history.currentText())
        assertFalse(previous.exists())
        history.install("C"); history.install("D"); history.undo()
        assertFalse("an undo since: nothing to revert", history.revertInstall())
    }

    private class Commands(dir: java.io.File, loads: MutableList<Boolean>) {
        val history = SeatModelHistory(dir.resolve("seat_model.json"), dir.resolve(SeatRetraining.PREVIOUS_MODEL_FILE))
        val answers = ArrayList<UserText>()
        val commands = SeatModelCommands(history, Any(), load = { if (loads.removeAt(0)) null else "bad model" }, answer = { answers += it })

        fun undo(): String = commands.undo().english()!!

        fun retrain(train: () -> SeatRetraining.Outcome): String = commands.retrain(train).english()!!
    }

    private val accepted = userText(UserTextKey.RETRAINED_ONE, "counts", "before", "agreement")

    /** Dec9.6 bug 2: the teach page says the answer comes, so every command gets one. */
    @Test
    fun `undo without a previous model and a retrain while one runs are answered`() {
        val c = Commands(folder.newFolder("models"), mutableListOf())
        assertEquals(SeatModelCommands.NO_PREVIOUS, c.commands.undo())
        var inner: UserText? = null
        val outer = c.commands.retrain {
            inner = c.commands.retrain { error("not run") }
            SeatRetraining.Outcome(false, userText(UserTextKey.RETRAIN_NO_TAKES))
        }
        assertEquals(SeatModelCommands.BUSY, inner)
        assertEquals(userText(UserTextKey.RETRAIN_NO_TAKES), outer)
        assertEquals(listOf(SeatModelCommands.NO_PREVIOUS, SeatModelCommands.BUSY, outer), c.answers)
        assertEquals("free again", "Retrain failed: x", c.retrain { throw IllegalStateException("x") })
    }

    /** Dec9.6 bug 3: an accepted model that fails to load leaves the model in use and the undo slot as they were. */
    @Test
    fun `a retrained model that fails to load keeps the history, an undo that fails swaps back`() {
        val loads = mutableListOf(false)
        val c = Commands(folder.newFolder("models"), loads)
        c.history.install("A"); c.history.install("B")
        val answer = c.retrain { SeatRetraining.Outcome(true, accepted, "broken") }
        assertEquals("Retrain failed: bad model; the model in use is kept", answer)
        assertEquals("B", c.history.currentText())
        loads += true
        assertEquals(SeatModelCommands.UNDONE, c.commands.undo())
        assertEquals("the true previous model", "A", c.history.currentText())
        loads += false
        assertTrue(c.undo().startsWith("Retrain undo failed: bad model"))
        assertEquals("A", c.history.currentText())
        loads += true
        assertEquals(
            "Retrained with 1 taught example: counts (before); agreement; undo on the teach page",
            c.retrain { SeatRetraining.Outcome(true, accepted, "C") }
        )
        assertEquals("C", c.history.currentText())
        assertTrue(loads.isEmpty())
    }
}

/** The answer in English. */
private val SeatRetraining.Outcome.message: String get() = text.english()!!
