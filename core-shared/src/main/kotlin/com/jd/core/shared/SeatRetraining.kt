package com.jd.core.shared

import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Retraining on the Sensor from the taught examples (ISSUE-DEC1.6-O188): the recorded takes pushed from the PC plus
 * the examples taught on the Monitor ([SeatTeach]) train new label models. These replace the current ones only when
 * they find the takes' sits and stand-ups at least as well, so a wrongly taught example cannot make the alarm worse.
 */
object SeatRetraining {
    /** The answer event's kind. */
    const val KIND = "SEAT_RETRAIN"

    /** Next to the model: the recorded takes ([TAKES_DIR]) and the model before the last change ([PREVIOUS_MODEL_FILE]). */
    const val TAKES_DIR = "takes"
    const val PREVIOUS_MODEL_FILE = "seat_model.previous.json"

    /** The Monitor's teach-page commands ([SeatTeachRequest.command]). */
    const val RETRAIN = "retrain"
    const val UNDO = "undo"
    /** Deletes every taught and judged example (ISSUE-DEC9.6-O221): a re-recorded seat starts afresh. */
    const val CLEAR = "clear"

    /** The annotated takes in [dir] (`*.csv`, by name); a malformed one throws [IllegalArgumentException]. */
    fun loadTakes(dir: File): List<MotionRecording> =
        (dir.listFiles { f -> f.isFile && f.extension == "csv" } ?: emptyArray())
            .sortedBy { it.name }
            .map { FeatureCsv.parse(it.nameWithoutExtension, it.readText(Charsets.UTF_8)) }
            .filter { it.annotation.isNotEmpty() }

    /**
     * A taught example as a take of its one label, its context rows left to the background; null when the tap found
     * no movement (or calm) to teach.
     */
    fun asTake(id: String, example: TaughtExample): MotionRecording? =
        if (!example.found || example.rows.isEmpty()) null
        else MotionRecording(id, emptyMap(), example.rows, listOf(example.label))

    /**
     * The decoded labels in order, unknown stretches left out. A quiet state interrupted by an unknown stretch is
     * still one state, so its repeats merge; two movements stay two (two knocks).
     */
    fun foundLabels(spans: List<LabelSpan>): List<MotionLabel> {
        val result = ArrayList<MotionLabel>()
        spans.mapNotNull { it.label }.forEach { label ->
            if (label !in SequenceTrainer.QUIET_LABELS || result.lastOrNull() != label) result += label
        }
        return result
    }

    /**
     * The sits and stand-ups only, what the alarm depends on: a take is right when they are found exactly, none missed
     * and none extra, whatever the labels that keep the seat's state (a shift, a knock, a bag).
     */
    fun seatChanges(labels: List<MotionLabel>): List<MotionLabel> =
        labels.filter { it == MotionLabel.SIT || it == MotionLabel.STAND_UP }

    /** How many [takes] [model] decodes with their seat changes right, each from the state its first label implies. */
    fun seatChangesRight(model: SeatModel, takes: List<MotionRecording>): Int = takes.count { take ->
        val spans = model.decode(take.samples, SeatOccupancy.before(take.annotation.first()))
        seatChanges(foundLabels(spans)) == seatChanges(take.annotation)
    }

    /**
     * Whether [model] decodes a taught example ([asTake]) as taught (ISSUE-DEC9.6-O226), from the seat state its label
     * implies: a movement found as that one movement and no other, a quiet state found with no movement in it.
     */
    fun decodesAsTaught(model: SeatModel, example: MotionRecording): Boolean {
        val label = example.annotation.single()
        val found = foundLabels(model.decode(example.samples, SeatOccupancy.before(label)))
        val movements = found.filter { it !in SequenceTrainer.QUIET_LABELS }
        return if (label in SequenceTrainer.QUIET_LABELS) movements.isEmpty() && label in found else movements == listOf(label)
    }

    /** `taught examples decoded as taught N/M`, and the labels of those that were not. */
    fun taughtAgreement(model: SeatModel, taught: List<MotionRecording>): String {
        val missed = taught.filterNot { decodesAsTaught(model, it) }
        val text = "taught examples decoded as taught ${taught.size - missed.size}/${taught.size}"
        return if (missed.isEmpty()) text
        else "$text (not: ${missed.joinToString(", ") { it.annotation.single().name.lowercase(Locale.US).replace('_', ' ') }})"
    }

    /** [modelText]: the new model's file when [accepted]; [message]: the answer event's text. */
    class Outcome(val accepted: Boolean, val message: String, val modelText: String? = null)

    /**
     * Trains on [takes] plus [examples] (id and example) and checks the result against [currentText], the model file in
     * use (null or unreadable: none). The seat's position stays the current file's, else the takes' own.
     */
    fun retrain(takes: List<MotionRecording>, examples: List<Pair<String, TaughtExample>>, currentText: String?): Outcome {
        if (takes.isEmpty()) return Outcome(false, "Retrain refused: no recorded takes on the Sensor to check a new model against")
        val taught = examples.mapNotNull { (id, example) -> asTake(id, example) }
        if (taught.isEmpty()) return Outcome(false, "Retrain refused: no taught example with its movement found")
        val current = currentText?.let { text -> runCatching { SeatModelFile.decode(text) }.getOrNull() }
        val position = currentText?.let { text -> runCatching { SeatModelFile.decodePosition(text) }.getOrNull() }
            ?: SeatPosition.fromRecordings(takes)
        val model = SequenceTrainer.train(takes + taught).model
        val newRight = seatChangesRight(model, takes)
        val currentRight = current?.let { seatChangesRight(it, takes) }
        val counts = String.format(Locale.US, "seat changes right in %d/%d takes", newRight, takes.size)
        val before = currentRight?.let { "${it}/${takes.size} before" } ?: "no model before"
        val agreement = taughtAgreement(model, taught)
        if (currentRight != null && newRight < currentRight) {
            return Outcome(false, "Retrain rejected: $counts, $currentRight/${takes.size} with the current model, which is kept; new model: $agreement")
        }
        val text = SeatModelFile.encode(model, position = position)
        return Outcome(true, "Retrained with ${taught.size} taught ${if (taught.size == 1) "example" else "examples"}: $counts ($before); $agreement", text)
    }
}

/**
 * The model file in use and the one before the last change (ISSUE-DEC1.6-O188), so a retrain can be undone. Each file
 * is written whole beside its place and then renamed, so a crash leaves the old or the new one, not half of either.
 */
class SeatModelHistory(private val current: File, private val previous: File) {
    /** Both files as they were before the last [install], for [revertInstall]; null after any other change. */
    private var beforeInstall: Pair<String?, String?>? = null

    fun currentText(): String? = current.takeIf { it.isFile }?.readText(Charsets.UTF_8)

    private fun previousText(): String? = previous.takeIf { it.isFile }?.readText(Charsets.UTF_8)

    /** [text] becomes the model in use; the one it replaces, if any, becomes the previous one. */
    @Synchronized
    fun install(text: String) {
        current.parentFile?.mkdirs()
        val now = currentText()
        beforeInstall = now to previousText()
        now?.let { write(previous, it) }
        write(current, text)
    }

    /**
     * Puts both files back as they were before the last [install] (a model that failed to load), so the true previous
     * model stays the one undo goes back to. False when there is nothing to revert.
     */
    @Synchronized
    fun revertInstall(): Boolean {
        val (now, before) = beforeInstall ?: return false
        beforeInstall = null
        if (now != null) write(current, now) else current.delete()
        if (before != null) write(previous, before) else previous.delete()
        return true
    }

    /** Swaps the model in use with the previous one (undo twice: redo); false when there is no previous one. */
    @Synchronized
    fun undo(): Boolean {
        val before = previousText() ?: return false
        beforeInstall = null
        val now = currentText()
        write(current, before)
        if (now != null) write(previous, now) else previous.delete()
        return true
    }

    /** Deletes the model in use and the previous one (ISSUE-DEC9.6-O221): after an unload no undo brings one back. */
    @Synchronized
    fun deleteAll() {
        beforeInstall = null
        current.delete()
        previous.delete()
    }

    private fun write(file: File, text: String) {
        val temp = File(file.parentFile, "${file.name}.tmp")
        temp.writeText(text, Charsets.UTF_8)
        if (!temp.renameTo(file)) {
            file.delete()
            check(temp.renameTo(file)) { "cannot write ${file.name}" }
        }
    }
}

/**
 * The Sensor's retrain and undo (ISSUE-DEC1.6-O188): every command gets exactly one answer ([answer]: the event to the
 * Monitors, whose teach page waits for it), and a model that fails to load leaves the files and the decoder as they
 * were. [load] loads the model file in use, the seat's state kept, and returns the error (null when loaded); a failed
 * load leaves the running decoder untouched. [lock] guards the files and the decoder together.
 */
class SeatModelCommands(
    private val history: SeatModelHistory,
    private val lock: Any,
    private val load: () -> String?,
    private val answer: (String) -> Unit
) {
    private val retraining = AtomicBoolean(false)

    /** Runs [train] (slow: call it in the background) unless a retrain is running already. Returns the answer. */
    fun retrain(train: () -> SeatRetraining.Outcome): String {
        if (!retraining.compareAndSet(false, true)) return answered(BUSY)
        try {
            var message = try {
                val outcome = train()
                if (outcome.accepted) install(outcome.modelText!!)?.let { "Retrain failed: $it; the model in use is kept" } ?: outcome.message
                else outcome.message
            } catch (e: Exception) {
                "Retrain failed: ${e.message}"
            }
            if (message.startsWith("Retrained")) message += "; undo on the teach page"
            return answered(message)
        } finally {
            retraining.set(false)
        }
    }

    /** Swaps the model in use with the one before it (a second undo redoes) and loads it. Returns the answer. */
    fun undo(): String = answered(synchronized(lock) {
        when {
            !history.undo() -> NO_PREVIOUS
            else -> load()?.let { error ->
                history.undo()
                "Retrain undo failed: $error; the model in use is kept"
            } ?: UNDONE
        }
    })

    private fun install(text: String): String? = synchronized(lock) {
        history.install(text)
        load()?.also { history.revertInstall() }
    }

    private fun answered(message: String): String = message.also(answer)

    companion object {
        const val BUSY = "Retrain not started: one is running; its answer comes when it ends"
        const val NO_PREVIOUS = "Undo refused: no previous model to go back to"
        const val UNDONE = "Retrain undone: the model before it is in use again"
    }
}
