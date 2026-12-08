package com.jd.core.shared

import java.io.File
import java.util.Locale

/**
 * Offline evaluation of the annotated demonstrations in RECORDINGS/ (ISSUE-DEC1.6-O188), run by
 * TESTS/evaluate_recordings.ps1: training on all of them (poor fits shown for checking), then each one decoded by
 * the models of the others, its found labels compared in order with its annotation. The models trained on all of them
 * are written for the Sensor's live decoder ([SeatModelFile], TESTS/push_seat_model.ps1).
 */
object RecordingEvaluation {
    const val MODEL_FILE = "seat_model.json"

    /** [html]: every take's timeline ([TakeTimeline]); [model]: the models trained on all takes ([SeatModelFile]). */
    class Report(val summary: String, val poorFits: String, val text: String, val html: String = "", val model: String = "")

    fun load(dir: File): List<MotionRecording> =
        (dir.listFiles { f -> f.isFile && f.extension == "csv" } ?: emptyArray())
            .sortedBy { it.name }
            .map { FeatureCsv.parse(it.nameWithoutExtension, it.readText(Charsets.UTF_8)) }
            .filter { it.annotation.isNotEmpty() }

    fun evaluate(recordings: List<MotionRecording>, periodMs: Long = 100): Report {
        if (recordings.isEmpty()) return Report("No annotated recording", "", "")
        val full = SequenceTrainer.train(recordings)
        val text = StringBuilder()
        val poor = StringBuilder()
        full.recordings.forEach { a ->
            val missing = MotionRowFeatures.missingRows(a.recording.samples)
            val pause = if (missing > 0) String.format(Locale.US, "  SENSOR PAUSED %.1f s", missing * periodMs / 1000.0) else ""
            val block = "${a.recording.name}: ${a.recording.annotation.joinToString(",")}${if (a.poorFit) "  POOR FIT" else ""}$pause\n" +
                (a.spans?.let { MotionTimeline.format(it, periodMs) } ?: "  too short for these labels") + "\n\n"
            text.append(block)
            if (a.poorFit) poor.append(block)
        }
        var exact = 0; var seatRight = 0; var common = 0; var annotated = 0; var found = 0
        val foundSpans = arrayOfNulls<List<LabelSpan>>(recordings.size)
        val wrong = Array(recordings.size) { "" }
        if (recordings.size >= 2) {
            text.append("Leave one out:\n")
            recordings.indices.forEach { i ->
                val others = recordings.filterIndexed { j, _ -> j != i }
                val startOccupied = SeatOccupancy.before(recordings[i].annotation.first())
                val spans = SequenceTrainer.train(others).model.decode(recordings[i].samples, startOccupied)
                foundSpans[i] = spans
                val decoded = foundLabels(spans)
                val truth = recordings[i].annotation
                val match = commonInOrder(truth, decoded)
                if (decoded == truth) exact++ else wrong[i] = "  NOT EXACT"
                val seat = seatChanges(decoded) == seatChanges(truth)
                if (seat) seatRight++ else wrong[i] += "  SEAT WRONG"
                common += match; annotated += truth.size; found += decoded.size
                text.append("  ${recordings[i].name}: ${truth.joinToString(",")} -> ${decoded.joinToString(",").ifEmpty { "(nothing)" }}${if (seat) "" else "  SEAT WRONG"}\n")
            }
        }
        val aligned = full.recordings.associateBy { it.recording }
        val html = TakeTimeline.html(recordings.mapIndexed { i, r ->
            val a = aligned[r]
            val missing = MotionRowFeatures.missingRows(r.samples)
            val flags = (if (a == null || a.poorFit) "  POOR FIT" else "") +
                (if (missing > 0) "  SENSOR PAUSED" else "") + wrong[i]
            TakeTimeline.Take(r, a?.spans, foundSpans[i], flags.trim())
        }, periodMs)
        val poorCount = full.recordings.count { it.poorFit }
        val summary = if (recordings.size < 2) "${recordings.size} recording, poor fits $poorCount; leave-one-out needs 2 or more"
        else String.format(
            Locale.US, "%d recordings, poor fits %d; leave one out: exact %d/%d, found %.0f%% of the labels, %.0f%% of the found right; seat changes right in %d/%d",
            recordings.size, poorCount, exact, recordings.size, percent(common, annotated), percent(common, found), seatRight, recordings.size
        )
        return Report(summary, poor.toString(), "$summary\n\n$text", html, SeatModelFile.encode(full.model, periodMs, SeatPosition.fromRecordings(recordings)))
    }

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

    /** Longest common subsequence: the labels found in the annotated order. */
    fun commonInOrder(a: List<MotionLabel>, b: List<MotionLabel>): Int {
        val table = Array(a.size + 1) { IntArray(b.size + 1) }
        for (i in a.indices) for (j in b.indices)
            table[i + 1][j + 1] = if (a[i] == b[j]) table[i][j] + 1 else maxOf(table[i][j + 1], table[i + 1][j])
        return table[a.size][b.size]
    }

    private fun percent(part: Int, whole: Int) = if (whole == 0) 0.0 else 100.0 * part / whole
}

fun main(args: Array<String>) {
    val dir = File(args.firstOrNull() ?: "RECORDINGS")
    val report = RecordingEvaluation.evaluate(RecordingEvaluation.load(dir))
    if (dir.isDirectory) {
        File(dir, "evaluation.txt").writeText(report.text, Charsets.UTF_8)
        if (report.html.isNotEmpty()) File(dir, "timelines.html").writeText(report.html, Charsets.UTF_8)
        if (report.model.isNotEmpty()) File(dir, RecordingEvaluation.MODEL_FILE).writeText(report.model, Charsets.UTF_8)
    }
    if (report.poorFits.isNotEmpty()) print("Check these alignments:\n\n${report.poorFits}")
    println(report.summary)
}
